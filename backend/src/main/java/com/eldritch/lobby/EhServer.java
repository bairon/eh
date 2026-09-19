package com.eldritch.lobby;

import com.eldritch.logic.EhLogic;
import com.eldritch.logic.EhDecision;
import com.eldritch.logic.EhState;
import com.eldritch.logic.EhStatus;
import com.eldritch.logic.GameStartConfig;
import com.eldritch.investigator.AgentInvestigatorLocationService;
import com.eldritch.logic.Interraction;
import com.eldritch.logic.player.GamePlayer;
import com.eldritch.logic.player.InvestigatorRuntime;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class EhServer implements InterractionListener {

    // Infrastructure
    private static final Logger logger = LogManager.getLogger(EhServer.class);
    private final SimpMessagingTemplate messagingTemplate;
    private Thread serverThread;

    //State
    private final String lobbyId;
    private EhLogic ehLogic;
    private final List<EhAgent> agents;
    private GamePlayer currentAgent;
    private int waitTimeout;
    private final int actionTimeoutMs;
    private final String defaultLocation;
    private final String defaultHomeCity;
    private final AgentInvestigatorLocationService agentInvestigatorLocationService;

    public EhServer(
            SimpMessagingTemplate messagingTemplate,
            String lobbyId,
            List<EhAgent> agents,
            int actionTimeoutMs,
            String defaultLocation,
            String defaultHomeCity,
            AgentInvestigatorLocationService agentInvestigatorLocationService) {
        this.messagingTemplate = messagingTemplate;
        this.lobbyId = lobbyId;
        this.agents = agents;
        this.actionTimeoutMs = actionTimeoutMs;
        this.defaultLocation = defaultLocation;
        this.defaultHomeCity = defaultHomeCity;
        this.agentInvestigatorLocationService = agentInvestigatorLocationService;
    }

    public synchronized EhAgent addAgent(EhAgent agent) {
        applyAgentDefaults(agent);
        agents.add(agent);
        return agent;
    }

    private void applyAgentDefaults(InvestigatorRuntime agent) {
        if (defaultLocation != null && !defaultLocation.isBlank()
                && (agent.getLocation() == null || agent.getLocation().isBlank())) {
            agent.setLocation(defaultLocation);
        }
        if (defaultHomeCity != null && !defaultHomeCity.isBlank()
                && (agent.getHomeCity() == null || agent.getHomeCity().isBlank())) {
            agent.setHomeCity(defaultHomeCity);
        }
    }

    /** Idempotent: подтянуть стартовую клетку из {@code investigators.properties} перед отправкой в WS. */
    private void ensureAgentBoardLocation(InvestigatorRuntime agent) {
        if (agent.getInvestigatorId() == null || agent.getInvestigatorId().isBlank()) {
            return;
        }
        agentInvestigatorLocationService.applyStartingLocationFromInvestigator(agent);
    }

    private static String strOrEmpty(String s) {
        return s == null || s.isBlank() ? "" : s;
    }

    public synchronized Optional<EhAgent> getAgent(String id) {
        return agents.stream().filter(agent -> agent.getId().equals(id)).findFirst();
    }
    public synchronized void removeAgent(String userId) {
        agents.removeIf(agent -> agent.getId().equals(userId));
        if (!agents.isEmpty()) {
            agents.getFirst().setMaster(true);
        }

    }

    public void startServer() {
        logger.info("Starting EH Server...");
        for (EhAgent a : agents) {
            ensureAgentBoardLocation(a);
        }
        ehLogic.init();
        publishGameInitialized();
        this.serverThread = new Thread(() -> {
            while (ehLogic.inProgress()) {
                try {
                    EhDecision decision = ehLogic.decideNextStep();
                    waitTimeout = processDecision(decision);
                    publishStateUpdate();
                    if (waitTimeout > 0) {
                        synchronized (this) {
                            wait(waitTimeout);
                        }
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (RuntimeException e) {
                    logger.error("EH server loop failed", e);
                    throw new RuntimeException(e);
                }
            }
            publishStateUpdate();
        });
        serverThread.start();
    }

    @Override
    public void onAnswerReceived(String playerId, String interactionId, String answer) {
        logger.info("Received answer from player {} interaction {} answer {}", playerId, interactionId, answer);
        if (currentAgent != null) {
            currentAgent.onAnswerReceived(playerId, interactionId, answer);
        }
    }

    public Optional<String> requestAgentAction(GamePlayer agent, Interraction interraction, int timeoutMs) {
        currentAgent = agent;
        publishInteraction(agent, interraction);

        CompletableFuture<String> answerFuture = agent.requestInteraction(interraction);

        try {
            String answer = answerFuture.get(timeoutMs, TimeUnit.MILLISECONDS);
            return Optional.ofNullable(answer);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (ExecutionException | TimeoutException e) {
            logger.warn("Agent action request failed for agent {}", agent.getPlayerId(), e);
            return Optional.empty();
        } finally {
            currentAgent = null;
        }
    }

    public synchronized List<EhAgent> getAgentsSnapshot() {
        return List.copyOf(agents);
    }

    private int processDecision(EhDecision decision) {
        if (decision == null) {
            return 0;
        }

        return switch (decision.getType()) {
            case WAIT_FOR_INPUT -> {
                Optional<EhAgent> agent = getAgent(decision.getAgentId());
                if (agent.isEmpty()) {
                    ehLogic.getState().setPendingInteraction(null);
                    ehLogic.applyAgentAnswer(decision.getAgentId(), null);
                    yield decision.getDelayMs();
                }
                Optional<String> answer = requestAgentAction(agent.get(), decision.getInterraction(), actionTimeoutMs);
                ehLogic.getState().setPendingInteraction(null);
                ehLogic.applyAgentAnswer(agent.get().getId(), answer.orElse(null));
                yield decision.getDelayMs();
            }
            case AUTO_PROGRESS -> decision.getDelayMs();
            case GAME_OVER -> 0;
        };
    }

    private void publishInteraction(GamePlayer agent, Interraction interaction) {
        ensureAgentBoardLocation(agent);
        EhState state = ehLogic.getState();
        state.setPendingInteraction(new EhState.PendingInteraction(
                agent.getId(),
                strOrEmpty(agent.getLocation()),
                strOrEmpty(agent.getHomeCity()),
                interaction.getInteractionId(),
                interaction.getTitle(),
                interaction.getPrompt(),
                interaction.getOptions(),
                interaction.getContext()
        ));
        Map<String, Object> payload = new HashMap<>();
        payload.put("type", "interaction_request");
        payload.put("agentId", agent.getId());
        payload.put("location", strOrEmpty(agent.getLocation()));
        payload.put("homeCity", strOrEmpty(agent.getHomeCity()));
        payload.put("interactionId", interaction.getInteractionId());
        payload.put("title", interaction.getTitle());
        payload.put("prompt", interaction.getPrompt());
        payload.put("options", interaction.getOptions());
        payload.put("context", interaction.getContext());

        messagingTemplate.convertAndSend("/topic/ehgame/" + lobbyId, payload);
    }

    private void publishStateUpdate() {
        EhState state = ehLogic.getState();
        Map<String, Object> payload = new HashMap<>();
        payload.put("type", "state_update");
        payload.put("roundNumber", state.getRoundNumber());
        payload.put("activeAgentId", state.getActiveAgentId());
        payload.put("lastPrompt", state.getLastPrompt());
        payload.put("lastSelectedAction", state.getLastSelectedAction());
        payload.put("status", state.getStatus() != null ? state.getStatus().name() : null);
        payload.put("gameResult", state.getGameResult());
        payload.put("ancientOneId", state.getAncientOneId());
        payload.put("doom", state.getDoom());
        payload.put("maxDoom", state.getMaxDoom());
        payload.put("mythosDeckRemaining", state.getMythosDeckRemaining());
        payload.put("mysteriesSolved", state.getMysteriesSolved());
        payload.put("mysteriesToWin", state.getMysteriesToWin());
        payload.put("currentOmen", state.getCurrentOmen());
        payload.put("currentOmenTrackIndex", state.getCurrentOmenTrackIndex());
        payload.put("lastMythosCardId", state.getLastMythosCardId());
        payload.put("lastMythosName", state.getLastMythosName());
        payload.put("lastMythosIntro", state.getLastMythosIntro());
        payload.put("lastMythosEffect", state.getLastMythosEffect());
        payload.put("activeMysteryId", state.getActiveMysteryId());
        payload.put("activeMysteryProgress", state.getActiveMysteryProgress());
        payload.put("activeMysteryGoal", state.getActiveMysteryGoal());
        payload.put("reserveAssetIds", state.getReserveAssetIds());
        payload.put("currentExpeditionLocation", state.getCurrentExpeditionLocation());
        payload.put("mysteryTokenLocations", state.getMysteryTokenLocations());
        payload.put("elderTokensOnCurrentMystery", state.getElderTokensOnCurrentMystery());
        // Elder tokens on the green division of the Omen track — the UI draws this count there.
        payload.put("elderTokensOnGreenOmenSpace", state.getElderTokensOnGreenOmenSpace());
        payload.put("elderSignTokensOnOmen", state.getElderTokensOnGreenOmenSpace());
        payload.put("lastSearchContactDeck", state.getLastSearchContactDeck());
        payload.put("lastSearchContactId", state.getLastSearchContactId());
        payload.put("lastSearchContactAssetPath", state.getLastSearchContactAssetPath());
        String pendingMove = ehLogic.getPendingMoveAgentId();
        payload.put("pendingMoveAgentId", pendingMove != null ? pendingMove : "");
        payload.put("pendingInteraction", state.getPendingInteraction());
        putAgentsOnPayload(payload);
        messagingTemplate.convertAndSend("/topic/ehgame/" + lobbyId, payload);
    }

    private void putAgentsOnPayload(Map<String, Object> payload) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (EhAgent a : agents) {
            ensureAgentBoardLocation(a);
            Map<String, Object> m = new HashMap<>();
            m.put("id", a.getId());
            m.put("nickname", strOrEmpty(a.getNickname()));
            m.put("location", strOrEmpty(a.getLocation()));
            m.put("homeCity", strOrEmpty(a.getHomeCity()));
            m.put("investigatorId", strOrEmpty(a.getInvestigatorId()));
            m.put("currentHealth", a.getCurrentHealth());
            m.put("maxHealth", a.getMaxHealth());
            m.put("currentSanity", a.getCurrentSanity());
            m.put("maxSanity", a.getMaxSanity());
            m.put("tickets", new ArrayList<>(a.getTickets()));
            m.put("clues", new ArrayList<>(a.getClues()));
            m.put("assets", new ArrayList<>(a.getAssets()));
            m.put("spells", new ArrayList<>(a.getSpells()));
            m.put("conditionIds", new ArrayList<>(a.getConditionIds()));
            out.add(m);
        }
        payload.put("agents", out);
    }

    private void publishGameInitialized() {
        EhState state = ehLogic.getState();
        Map<String, Object> payload = new HashMap<>();
        payload.put("type", "game_initialized");
        payload.put("roundNumber", state.getRoundNumber());
        payload.put("status", state.getStatus() != null ? state.getStatus().name() : null);
        payload.put("gameResult", state.getGameResult());
        payload.put("ancientOneId", state.getAncientOneId());
        payload.put("doom", state.getDoom());
        payload.put("maxDoom", state.getMaxDoom());
        payload.put("mythosDeckRemaining", state.getMythosDeckRemaining());
        payload.put("mysteriesSolved", state.getMysteriesSolved());
        payload.put("mysteriesToWin", state.getMysteriesToWin());
        payload.put("currentOmen", state.getCurrentOmen());
        payload.put("currentOmenTrackIndex", state.getCurrentOmenTrackIndex());
        payload.put("lastMythosCardId", state.getLastMythosCardId());
        payload.put("lastMythosName", state.getLastMythosName());
        payload.put("lastMythosIntro", state.getLastMythosIntro());
        payload.put("lastMythosEffect", state.getLastMythosEffect());
        payload.put("activeMysteryId", state.getActiveMysteryId());
        payload.put("activeMysteryProgress", state.getActiveMysteryProgress());
        payload.put("activeMysteryGoal", state.getActiveMysteryGoal());
        payload.put("reserveAssetIds", state.getReserveAssetIds());
        payload.put("currentExpeditionLocation", state.getCurrentExpeditionLocation());
        payload.put("mysteryTokenLocations", state.getMysteryTokenLocations());
        payload.put("elderTokensOnCurrentMystery", state.getElderTokensOnCurrentMystery());
        payload.put("elderTokensOnGreenOmenSpace", state.getElderTokensOnGreenOmenSpace());
        payload.put("elderSignTokensOnOmen", state.getElderTokensOnGreenOmenSpace());
        payload.put("lastSearchContactDeck", state.getLastSearchContactDeck());
        payload.put("lastSearchContactId", state.getLastSearchContactId());
        payload.put("lastSearchContactAssetPath", state.getLastSearchContactAssetPath());
        payload.put("portals", state.getVisiblePortals());
        payload.put("clues", state.getVisibleClues());
        payload.put("pendingInteraction", state.getPendingInteraction());
        putAgentsOnPayload(payload);
        messagingTemplate.convertAndSend("/topic/ehgame/" + lobbyId, payload);
    }

    public Map<String, Object> getCurrentState() {
        EhState state = ehLogic != null ? ehLogic.getState() : null;
        Map<String, Object> payload = new HashMap<>();
        payload.put("type", "state_update");
        if (state == null) {
            payload.put("status", EhStatus.LOBBY.name());
            payload.put("pendingMoveAgentId", "");
            payload.put("pendingInteraction", null);
            payload.put("agents", new ArrayList<>());
            return payload;
        }

        payload.put("roundNumber", state.getRoundNumber());
        payload.put("activeAgentId", state.getActiveAgentId());
        payload.put("lastPrompt", state.getLastPrompt());
        payload.put("lastSelectedAction", state.getLastSelectedAction());
        payload.put("status", state.getStatus() != null ? state.getStatus().name() : null);
        payload.put("gameResult", state.getGameResult());
        payload.put("ancientOneId", state.getAncientOneId());
        payload.put("doom", state.getDoom());
        payload.put("maxDoom", state.getMaxDoom());
        payload.put("mythosDeckRemaining", state.getMythosDeckRemaining());
        payload.put("mysteriesSolved", state.getMysteriesSolved());
        payload.put("mysteriesToWin", state.getMysteriesToWin());
        payload.put("currentOmen", state.getCurrentOmen());
        payload.put("currentOmenTrackIndex", state.getCurrentOmenTrackIndex());
        payload.put("lastMythosCardId", state.getLastMythosCardId());
        payload.put("lastMythosName", state.getLastMythosName());
        payload.put("lastMythosIntro", state.getLastMythosIntro());
        payload.put("lastMythosEffect", state.getLastMythosEffect());
        payload.put("activeMysteryId", state.getActiveMysteryId());
        payload.put("activeMysteryProgress", state.getActiveMysteryProgress());
        payload.put("activeMysteryGoal", state.getActiveMysteryGoal());
        payload.put("reserveAssetIds", state.getReserveAssetIds());
        payload.put("currentExpeditionLocation", state.getCurrentExpeditionLocation());
        payload.put("mysteryTokenLocations", state.getMysteryTokenLocations());
        payload.put("elderTokensOnCurrentMystery", state.getElderTokensOnCurrentMystery());
        payload.put("elderTokensOnGreenOmenSpace", state.getElderTokensOnGreenOmenSpace());
        payload.put("elderSignTokensOnOmen", state.getElderTokensOnGreenOmenSpace());
        payload.put("lastSearchContactDeck", state.getLastSearchContactDeck());
        payload.put("lastSearchContactId", state.getLastSearchContactId());
        payload.put("lastSearchContactAssetPath", state.getLastSearchContactAssetPath());
        payload.put("portals", state.getVisiblePortals());
        payload.put("clues", state.getVisibleClues());
        String pendingMove = ehLogic.getPendingMoveAgentId();
        payload.put("pendingMoveAgentId", pendingMove != null ? pendingMove : "");
        payload.put("pendingInteraction", state.getPendingInteraction());
        putAgentsOnPayload(payload);
        return payload;
    }

    public void restoreState(Map<String, Object> state) {

    }

    public void stopServer() {
        if (this.serverThread != null) {
            this.serverThread.interrupt();
        }
    }

    public boolean isFinished() {
        return ehLogic != null && ehLogic.isFinished();
    }

    public boolean isRunning() {
        return ehLogic != null && ehLogic.inProgress();
    }

    public boolean isStarted() {
        return ehLogic.inProgress();
    }

    public EhStatus getStatus() {
        return ehLogic.getState().getStatus();
    }

    public void setEhLogic(EhLogic ehLogic) {
        this.ehLogic = ehLogic;
    }

    public void configureGameStart(GameStartConfig config) {
        if (ehLogic != null) {
            ehLogic.setGameStartConfig(config);
        }
    }
}
