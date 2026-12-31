package com.eldritch.session;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "game_saves")
public class GameSaveSnapshotEntity {

    @Id
    private String id;

    @Column(nullable = false)
    private String lobbyId;

    @Column(nullable = false)
    private String ownerUserId;

    @Column(nullable = false)
    private String gameName;

    private String ancientOneId;

    private String status;

    private int roundNumber;

    private Instant savedAt;

    @Lob
    @Column(columnDefinition = "CLOB")
    private String stateJson;

    public GameSaveSnapshotEntity() {
    }

    public GameSaveSnapshotEntity(String id, String lobbyId, String ownerUserId, String gameName,
                                  String ancientOneId, String status, int roundNumber,
                                  Instant savedAt, String stateJson) {
        this.id = id;
        this.lobbyId = lobbyId;
        this.ownerUserId = ownerUserId;
        this.gameName = gameName;
        this.ancientOneId = ancientOneId;
        this.status = status;
        this.roundNumber = roundNumber;
        this.savedAt = savedAt;
        this.stateJson = stateJson;
    }

    public String getId() { return id; }
    public String getLobbyId() { return lobbyId; }
    public String getOwnerUserId() { return ownerUserId; }
    public String getGameName() { return gameName; }
    public String getAncientOneId() { return ancientOneId; }
    public String getStatus() { return status; }
    public int getRoundNumber() { return roundNumber; }
    public Instant getSavedAt() { return savedAt; }
    public String getStateJson() { return stateJson; }
}
