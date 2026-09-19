package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GAP-DELAYED: the {@code delayed} token (8 search cards, condition12/34/35, a common contact)
 * resolves to the «Заключение» state — cards whose {@code name=detained}.
 */
class ConditionServiceDelayedPoolTest {

    @Test
    void delayedPoolIsExactlyTheDetainedCards() {
        ConditionService svc = new ConditionService();
        List<String> ids = svc.getConditionIdsForDelayedSearchContact();
        assertFalse(ids.isEmpty(), "data must declare name=detained cards");
        assertEquals(List.of("condition26", "condition27", "condition28"), ids);
    }

    /**
     * The pool must not fall back to arbitrary {@code obstacle} cards: condition12/34/35 mention the
     * {@code delayed} token in their own reckoning text but are not the «Заключение» card.
     */
    @Test
    void delayedPoolExcludesUnrelatedObstacleConditions() {
        ConditionService svc = new ConditionService();
        List<String> ids = svc.getConditionIdsForDelayedSearchContact();
        assertFalse(ids.contains("condition12"), "condition12 must not be handed out as «Заключение»");
        assertTrue(ids.contains("condition26"));
    }
}