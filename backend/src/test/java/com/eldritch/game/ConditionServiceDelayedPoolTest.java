package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConditionServiceDelayedPoolTest {

    @Test
    void delayedPoolIncludesDetainedAndDelayedMechanic() {
        ConditionService svc = new ConditionService();
        List<String> ids = svc.getConditionIdsForDelayedSearchContact();
        assertFalse(ids.isEmpty());
        assertTrue(ids.contains("condition26"));
        assertTrue(ids.contains("condition12"));
    }
}
