package com.eldritch.game;

/**
 * Which portion of a mythos card's {@code text} DSL to apply.
 */
public enum MythosTextPhase {
    /** Event card textual effect (full DSL minus {@code on_enter:} segments). */
    EVENT,
    /** Process card: effects that fire when the card enters play. */
    PROCESS_ON_ENTER,
    /** Process card: ongoing restrictions while the card remains in play. */
    PROCESS_ONGOING
}
