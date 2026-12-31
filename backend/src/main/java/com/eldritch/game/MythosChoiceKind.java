package com.eldritch.game;

/**
 * Player choice required while resolving mythos {@code text} DSL.
 */
public enum MythosChoiceKind {
    OPTIONAL,
    SELECT,
    PICK_GATE,
    PICK_MONSTER,
    PICK_INVESTIGATOR,
    PICK_OMEN
}
