package com.eldritch.lobby;

import com.eldritch.logic.Interraction;
import com.eldritch.user.UserData;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.concurrent.CompletableFuture;

public class HumanAgent extends EhAgent {
    private static final Logger logger = LogManager.getLogger(HumanAgent.class);

    private final UserData userData;

    private volatile CompletableFuture<String> pendingAnswer;
    private volatile String pendingInteractionId;

    public HumanAgent(UserData userData) {
        super(userData.getId());
        this.userData = userData;
    }

    @Override
    public synchronized CompletableFuture<String> requestInteraction(Interraction interaction) {
        CompletableFuture<String> future = new CompletableFuture<>();
        this.pendingAnswer = future;
        this.pendingInteractionId = interaction.getInteractionId();
        return future;
    }

    @Override
    public synchronized void onAnswerReceived(String id, String interactionId, String answer) {
        if (id != null
                && id.equals(this.id)
                && pendingAnswer != null
                && pendingInteractionId != null
                && pendingInteractionId.equals(interactionId)) {
            logger.info("Completing interaction {} for player {}", interactionId, id);
            CompletableFuture<String> future = this.pendingAnswer;
            this.pendingAnswer = null;
            this.pendingInteractionId = null;
            future.complete(answer);
        } else {
            logger.debug("Ignored answer: playerId={}, interactionId={}, pending={}", id, interactionId, pendingInteractionId);
        }
    }

    public UserData getUserData() {
        return userData;
    }

    @Override
    public String getNickname() {
        return userData.getNickname();
    }
}
