package com.eldritch.lobby;

import com.eldritch.logic.Interraction;

import java.security.SecureRandom;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class BotAgent extends EhAgent {
    private static final SecureRandom RANDOM = new SecureRandom();

    public BotAgent(String id, String nickname) {
        super(id);
        this.nickname = nickname;
    }

    @Override
    public CompletableFuture<String> requestInteraction(Interraction interaction) {
        List<String> options = interaction.getOptions();
        if (options == null || options.isEmpty()) {
            return CompletableFuture.completedFuture("");
        }
        // Prefer non-catastrophic option for condition reckoning choices (e.g. Debt: +1 doom over Dark Pact).
        for (String opt : options) {
            if (opt != null && opt.toUpperCase(java.util.Locale.ROOT).endsWith(":INCREASE_DOOM_1")) {
                return CompletableFuture.completedFuture(opt);
            }
        }
        String selected = options.get(RANDOM.nextInt(options.size()));
        return CompletableFuture.completedFuture(selected);
    }

    @Override
    public void onAnswerReceived(String playerId, String interactionId, String answer) {
        // Bot decisions are synchronous and local.
    }
}
