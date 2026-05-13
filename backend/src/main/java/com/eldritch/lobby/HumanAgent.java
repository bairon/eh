package com.eldritch.lobby;

import com.eldritch.logic.Interraction;
import com.eldritch.user.UserData;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.concurrent.CompletableFuture;

public class HumanAgent extends EhAgent {
    private static final Logger logger = LogManager.getLogger(HumanAgent.class);

    private final UserData userData;

    private CompletableFuture<String> pendingAnswer;
    private String pendingInteractionId;

    public HumanAgent(UserData  userData) {
        super(userData.getId());
        this.userData = userData;
    }

    @Override
    public CompletableFuture<String> requestInteraction(Interraction interaction) {
        this.pendingAnswer = new CompletableFuture<>();
        this.pendingInteractionId = interaction.getInteractionId();
        return pendingAnswer;
    }

    @Override
    public void onAnswerReceived(String id, String interactionId, String answer) {
        if (id.equals(this.id)
                && pendingAnswer != null
                && pendingInteractionId != null
                && pendingInteractionId.equals(interactionId)) {
            logger.info("Completing interaction {} for player {}", interactionId, id);
            pendingAnswer.complete(answer);
            pendingAnswer = null;
            pendingInteractionId = null;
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
