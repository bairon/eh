package com.eldritch.session;

import com.eldritch.lobby.AgentInfo;
import com.eldritch.lobby.EhAgent;
import com.eldritch.lobby.EhLobby;
import com.eldritch.lobby.EhServer;
import com.eldritch.lobby.LobbyInfo;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

/**
 * Persists and restores lobby/game snapshots to the database (H2 via Spring Data JPA).
 */
@Service
public class GameSaveService {

    private static final Logger log = LoggerFactory.getLogger(GameSaveService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final GameSaveRepository repository;

    @Autowired
    public GameSaveService(GameSaveRepository repository) {
        this.repository = repository;
    }

    public GameSaveSnapshotEntity saveLobby(EhLobby lobby, String ownerUserId) {
        if (lobby == null) {
            throw new IllegalArgumentException("lobby is required");
        }
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("lobbyId", lobby.getId());
        snapshot.put("gameName", lobby.getGameName());
        snapshot.put("ancientId", lobby.getAncientId());
        LobbyInfo info = lobby.info();
        snapshot.put("status", info.getStatus() != null ? info.getStatus().name() : "LOBBY");
        snapshot.put("agents", info.getAgents());

        EhServer server = lobby.getServer();
        Map<String, Object> serverState = null;
        if (server != null) {
            serverState = server.getCurrentState();
            snapshot.put("serverState", serverState);
        }

        String ancientId = lobby.getAncientId();
        if ((ancientId == null || ancientId.isBlank()) && serverState != null && serverState.get("ancientOneId") instanceof String s) {
            ancientId = s;
        }
        String status = serverState != null && serverState.get("status") instanceof String st
                ? st
                : (info.getStatus() != null ? info.getStatus().name() : "LOBBY");
        int roundNumber = serverState != null && serverState.get("roundNumber") instanceof Number n
                ? n.intValue()
                : 0;

        String json;
        try {
            json = MAPPER.writeValueAsString(snapshot);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize lobby state", e);
        }

        String saveId = UUID.randomUUID().toString();
        String effectiveOwner = ownerUserId != null && !ownerUserId.isBlank() ? ownerUserId : "system";
        GameSaveSnapshotEntity entity = new GameSaveSnapshotEntity(
                saveId,
                lobby.getId(),
                effectiveOwner,
                lobby.getGameName(),
                ancientId,
                status,
                roundNumber,
                Instant.now(),
                json);
        GameSaveSnapshotEntity saved = repository.save(entity);
        log.info("Saved game lobby={} saveId={} status={} round={}", lobby.getId(), saveId, status, roundNumber);
        return saved;
    }

    public List<Map<String, Object>> listSaves(String ownerUserId) {
        List<GameSaveSnapshotEntity> list = (ownerUserId != null && !ownerUserId.isBlank())
                ? repository.findByOwnerUserIdOrderBySavedAtDesc(ownerUserId)
                : repository.findAll();
        List<Map<String, Object>> out = new ArrayList<>();
        for (GameSaveSnapshotEntity e : list) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("saveId", e.getId());
            row.put("lobbyId", e.getLobbyId());
            row.put("ownerUserId", e.getOwnerUserId());
            row.put("gameName", e.getGameName());
            row.put("ancientOneId", e.getAncientOneId());
            row.put("status", e.getStatus());
            row.put("roundNumber", e.getRoundNumber());
            row.put("savedAt", e.getSavedAt() != null ? e.getSavedAt().toString() : null);
            out.add(row);
        }
        return out;
    }

    public Optional<Map<String, Object>> loadSnapshot(String saveId) {
        if (saveId == null || saveId.isBlank()) {
            return Optional.empty();
        }
        return repository.findById(saveId.trim()).map(e -> {
            try {
                return MAPPER.readValue(e.getStateJson(), new TypeReference<Map<String, Object>>() {});
            } catch (Exception ex) {
                throw new IllegalStateException("Failed to deserialize save " + saveId, ex);
            }
        });
    }

    public boolean restoreIntoLobby(String saveId, EhLobby lobby) {
        if (saveId == null || saveId.isBlank() || lobby == null) {
            return false;
        }
        Optional<GameSaveSnapshotEntity> entityOpt = repository.findById(saveId.trim());
        if (entityOpt.isEmpty()) {
            return false;
        }
        GameSaveSnapshotEntity entity = entityOpt.get();
        if (entity.getAncientOneId() != null && !entity.getAncientOneId().isBlank()) {
            lobby.setAncientId(entity.getAncientOneId());
        }
        EhServer server = lobby.getServer();
        if (server != null && entity.getStateJson() != null) {
            try {
                Map<String, Object> snapshot = MAPPER.readValue(
                        entity.getStateJson(), new TypeReference<Map<String, Object>>() {});
                if (snapshot.get("serverState") instanceof Map<?, ?> serverStateRaw) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> serverState = (Map<String, Object>) serverStateRaw;
                    server.restoreState(serverState);
                }
            } catch (Exception ex) {
                log.warn("Failed to restore serverState for save {}: {}", saveId, ex.toString());
                return false;
            }
        }
        return true;
    }
}
