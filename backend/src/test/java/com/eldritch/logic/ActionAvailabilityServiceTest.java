package com.eldritch.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActionAvailabilityServiceTest {

    private final ActionAvailabilityService service = new ActionAvailabilityService();

    @Test
    void marksMoveDisabledWhenNoAdjacentDestinations() {
        var options = service.buildOptions(null, 0, false, false, true, true, 2, java.util.List.of());
        var move = options.stream().filter(o -> EhLogic.ACTION_MOVE.equals(o.getId())).findFirst().orElseThrow();
        assertFalse(move.isEnabled());
        assertTrue(move.getReasonIfDisabled().toLowerCase().contains("connected"));
    }

    @Test
    void marksSpecialDisabledWhenAlreadyUsed() {
        var options = service.buildOptions(null, 2, true, true, true, true, 2, java.util.List.of());
        var special = options.stream().filter(o -> EhLogic.ACTION_SPECIAL.equals(o.getId())).findFirst().orElseThrow();
        assertFalse(special.isEnabled());
    }

    @Test
    void enablesSpecialWhenConfiguredAndUnused() {
        var options = service.buildOptions(null, 1, true, false, true, true, 2, java.util.List.of());
        var special = options.stream().filter(o -> EhLogic.ACTION_SPECIAL.equals(o.getId())).findFirst().orElseThrow();
        assertTrue(special.isEnabled());
    }

    @Test
    void disablesActionAlreadyUsedThisTurn() {
        var options = service.buildOptions(null, 2, true, false, true, true, 1, java.util.List.of("REST"));
        var rest = options.stream().filter(o -> "REST".equals(o.getId())).findFirst().orElseThrow();
        assertFalse(rest.isEnabled());
    }
}

