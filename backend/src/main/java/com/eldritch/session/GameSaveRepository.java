package com.eldritch.session;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface GameSaveRepository extends JpaRepository<GameSaveSnapshotEntity, String> {
    List<GameSaveSnapshotEntity> findByOwnerUserIdOrderBySavedAtDesc(String ownerUserId);
    List<GameSaveSnapshotEntity> findByLobbyIdOrderBySavedAtDesc(String lobbyId);
}
