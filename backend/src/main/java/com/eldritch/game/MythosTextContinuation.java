package com.eldritch.game;

import java.util.List;

/**
 * Remaining mythos text to apply after a player choice is resolved.
 */
public record MythosTextContinuation(
        MythosTextPhase phase,
        List<String> remainingSegments,
        String remainingInlineExpr,
        MythosResumeAfter resumeAfter) {
}
