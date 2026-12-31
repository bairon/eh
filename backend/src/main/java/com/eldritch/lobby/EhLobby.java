package com.eldritch.lobby;

import com.eldritch.logic.EhStatus;
import com.eldritch.logic.GameStartConfig;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public class EhLobby {
    private final String id;
    private final String gameName;
    private final Map<String, EhAgent> agents = new LinkedHashMap<>();
    private final EhServer server;
    private EhAgent lastJoined;
    private String ancientId;
    private boolean allowDuplicateInvestigators;

    public EhLobby(SimpMessagingTemplate messagingTemplate, EhServerFactory ehServerFactory, String gameName) {
        this.id = UUID.randomUUID().toString();  // Generate ID in constructor
        this.gameName = gameName;
        this.server = ehServerFactory.createServer(this.id);
    }

    // Remove setId() since ID is now final and set in constructor
    public String getId() {
        return id;
    }

    public EhServer getServer() {
        return server;
    }

    public synchronized EhAgent addAgent(EhAgent agent) {
        lastJoined = server.addAgent(agent);
        agents.put(lastJoined.getId(), lastJoined);
        return lastJoined;
    }


    public synchronized void removeAgent(String userId) {
        server.removeAgent(userId);
        agents.remove(userId);
    }

    public boolean isFull() {
        return server.isRunning();
    }
    public boolean isEmpty() {
        return agents.isEmpty();
    }

    public boolean hasHumanAgents() {
        return agents.values().stream().anyMatch(a -> a instanceof HumanAgent);
    }

    public boolean hasAgent(String id) {
        return agents.containsKey(id);
    }

    public EhAgent getAgent(String id) {
        return agents.get(id);
    }

    public String getGameName() {
        return gameName;
    }

    public String getAncientId() {
        return ancientId;
    }

    public void setAncientId(String ancientId) {
        this.ancientId = ancientId;
    }

    public boolean isAllowDuplicateInvestigators() {
        return allowDuplicateInvestigators;
    }

    public void setAllowDuplicateInvestigators(boolean allowDuplicateInvestigators) {
        this.allowDuplicateInvestigators = allowDuplicateInvestigators;
    }

    public synchronized void configure(String ancientId, Boolean allowDuplicateInvestigators) {
        if (ancientId != null && !ancientId.isBlank()) {
            this.ancientId = ancientId.trim();
        }
        if (allowDuplicateInvestigators != null) {
            this.allowDuplicateInvestigators = allowDuplicateInvestigators;
        }
    }

    public synchronized EhAgent addBotAgent(String nickname, String investigatorId) {
        if (server.isStarted()) {
            throw new IllegalStateException("Cannot add bot after game has started");
        }
        String botId = "bot-" + UUID.randomUUID().toString().substring(0, 8);
        String effectiveName = (nickname != null && !nickname.isBlank()) ? nickname.trim() : ("Bot " + (agents.size() + 1));
        BotAgent bot = new BotAgent(botId, effectiveName);
        if (investigatorId != null && !investigatorId.isBlank()) {
            bot.setInvestigatorId(investigatorId.trim());
        }
        return addAgent(bot);
    }

    public LobbyInfo info() {
        EhStatus status = EhStatus.LOBBY;
        if (server.isStarted()) {
            status = server.getStatus();
        }
        return new LobbyInfo(id,
                agents.values().stream()
                        .map(agent -> new AgentInfo(
                                agent.getId(),
                                agent.getNickname(),
                                agent.getInvestigatorId(),
                                agent.isMaster(),
                                agent.getLocation(),
                                agent.getHomeCity(),
                                agent.getCurrentHealth(),
                                agent.getMaxHealth(),
                                agent.getCurrentSanity(),
                                agent.getMaxSanity(),
                                agent.getTickets(),
                                agent.getClues(),
                                agent.getAssets(),
                                agent.getSpells()))
                        .toList(),
                ancientId,
                gameName, status);
    }

    public void terminate() {
        if (server != null) {
            server.stopServer();
        }
    }

    public void start() {
        server.configureGameStart(new GameStartConfig(ancientId, allowDuplicateInvestigators));
        server.startServer();
    }
}