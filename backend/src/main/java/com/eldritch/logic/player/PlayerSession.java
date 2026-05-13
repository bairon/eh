package com.eldritch.logic.player;

import com.eldritch.logic.Interraction;

import java.util.concurrent.CompletableFuture;

/**
 * I/O boundary for a seated player: how the engine asks for a choice.
 * Implementations may block (console), complete immediately (bot), or complete
 * later when a message arrives (web). The game engine depends only on this type.
 */
public interface PlayerSession {

    /** Stable player id in the lobby (same as {@link InvestigatorRuntime#getId()} for default seats). */
    String getPlayerId();

    CompletableFuture<String> requestInteraction(Interraction interaction);

    void onAnswerReceived(String playerId, String interactionId, String answer);
}
