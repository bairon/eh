package com.eldritch.game;

import java.util.List;

/**
 * Active rumor encounter player choice (optional spend, select spend, clue vs close gate).
 */
public record RumorPendingChoice(
        RumorChoiceKind kind,
        String agentId,
        String innerExpr,
        List<String> selectOptions) {

    public static RumorPendingChoice optional(String agentId, String innerExpr) {
        return new RumorPendingChoice(RumorChoiceKind.OPTIONAL, agentId, innerExpr, List.of());
    }

    public static RumorPendingChoice select(String agentId, List<String> options) {
        return new RumorPendingChoice(RumorChoiceKind.SELECT, agentId, null, List.copyOf(options));
    }

    public static RumorPendingChoice clueOrCloseGate(String agentId) {
        return new RumorPendingChoice(RumorChoiceKind.CLUE_OR_CLOSE_GATE, agentId, null, List.of());
    }
}
