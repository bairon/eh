package com.eldritch.game;

import java.util.List;

/**
 * Active mythos player choice (optional, select, pick gate/monster/investigator).
 */
public record MythosPendingChoice(
        MythosChoiceKind kind,
        String agentId,
        String innerExpr,
        List<String> selectOptions,
        String afterPickInlineExpr,
        List<String> remainingSegments,
        MythosResumeAfter resumeAfter) {

    public static MythosPendingChoice optional(
            String agentId,
            String innerExpr,
            List<String> remainingSegments) {
        return new MythosPendingChoice(
                MythosChoiceKind.OPTIONAL,
                agentId,
                innerExpr,
                List.of(),
                null,
                remainingSegments,
                MythosResumeAfter.NONE);
    }

    public static MythosPendingChoice select(
            String agentId,
            List<String> options,
            List<String> remainingSegments) {
        return new MythosPendingChoice(
                MythosChoiceKind.SELECT,
                agentId,
                null,
                List.copyOf(options),
                null,
                remainingSegments,
                MythosResumeAfter.NONE);
    }

    public static MythosPendingChoice pickGate(String agentId, List<String> remainingSegments) {
        return new MythosPendingChoice(
                MythosChoiceKind.PICK_GATE,
                agentId,
                null,
                List.of(),
                null,
                remainingSegments,
                MythosResumeAfter.NONE);
    }

    public static MythosPendingChoice pickMonster(
            String agentId,
            String afterPickInlineExpr) {
        return new MythosPendingChoice(
                MythosChoiceKind.PICK_MONSTER,
                agentId,
                null,
                List.of(),
                afterPickInlineExpr,
                List.of(),
                MythosResumeAfter.NONE);
    }

    public static MythosPendingChoice pickInvestigatorDelayed(String leadAgentId) {
        return new MythosPendingChoice(
                MythosChoiceKind.PICK_INVESTIGATOR,
                leadAgentId,
                null,
                List.of(),
                null,
                List.of(),
                MythosResumeAfter.PROCESS_ONGOING_AND_PLACE);
    }

    public static MythosPendingChoice pickOmen(String leadAgentId, List<String> remainingSegments) {
        return new MythosPendingChoice(
                MythosChoiceKind.PICK_OMEN,
                leadAgentId,
                null,
                List.of("0", "1", "2", "3"),
                null,
                remainingSegments != null ? List.copyOf(remainingSegments) : List.of(),
                MythosResumeAfter.NONE);
    }
}
