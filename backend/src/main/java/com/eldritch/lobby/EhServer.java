package com.eldritch.lobby;

import com.eldritch.logic.EhLogic;
import com.eldritch.logic.EhDecision;
import com.eldritch.logic.EhState;
import com.eldritch.logic.EhStatus;
import com.eldritch.logic.Interraction;
import com.eldritch.quiz.QuizLobbyManager;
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
    private static final Logger logger = LogManager.getLogger(QuizLobbyManager.class);
    private final SimpMessagingTemplate messagingTemplate;
    private Thread serverThread;


    //State
    private final String lobbyId;
    private EhLogic ehLogic;
    private final List<EhAgent> agents;
    private EhAgent currentAgent;
    private int waitTimeout;
    private static final int ACTION_TIMEOUT_MS = 60_000;

    public EhServer(SimpMessagingTemplate messagingTemplate, String lobbyId, List<EhAgent> agents) {
        this.messagingTemplate = messagingTemplate;
        this.lobbyId = lobbyId;
        this.agents = agents;
    }

    public synchronized EhAgent addAgent(EhAgent agent) {
        agents.add(agent);
        return agent;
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

    public Optional<String> requestAgentAction(EhAgent agent, Interraction interraction, int timeoutMs) {
        currentAgent = agent;
        publishInteraction(agent, interraction);

        CompletableFuture<String> answerFuture = agent.interract(interraction);

        try {
            String answer = answerFuture.get(timeoutMs, TimeUnit.MILLISECONDS);
            return Optional.ofNullable(answer);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (ExecutionException | TimeoutException e) {
            logger.warn("Agent action request failed for agent {}", agent.getId(), e);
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
                    ehLogic.applyAgentAnswer(decision.getAgentId(), null);
                    yield decision.getDelayMs();
                }
                Optional<String> answer = requestAgentAction(agent.get(), decision.getInterraction(), ACTION_TIMEOUT_MS);
                ehLogic.applyAgentAnswer(agent.get().getId(), answer.orElse(null));
                yield decision.getDelayMs();
            }
            case AUTO_PROGRESS -> decision.getDelayMs();
            case GAME_OVER -> 0;
        };
    }

    private void publishInteraction(EhAgent agent, Interraction interaction) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("type", "interaction_request");
        payload.put("agentId", agent.getId());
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
        messagingTemplate.convertAndSend("/topic/ehgame/" + lobbyId, payload);
    }

    private void publishGameInitialized() {
        EhState state = ehLogic.getState();
        Map<String, Object> payload = new HashMap<>();
        payload.put("type", "game_initialized");
        payload.put("roundNumber", state.getRoundNumber());
        payload.put("status", state.getStatus() != null ? state.getStatus().name() : null);
        payload.put("portals", state.getVisiblePortals());
        payload.put("clues", state.getVisibleClues());
        messagingTemplate.convertAndSend("/topic/ehgame/" + lobbyId, payload);
    }

    public Map<String, Object> getCurrentState() {
        Map<String, Object> state = new HashMap<>();
        return state;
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
}
