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

    @Test
    void includesEnabledSkipActionsWhenActionsRemainAndMoveOnly() {
        var options = service.buildOptions(null, 2, false, false, false, false, false, false, false, false, false, 1, java.util.List.of("REST"));
        var enabled = options.stream().filter(ActionOption::isEnabled).map(ActionOption::getId).toList();
        assertTrue(enabled.contains(EhLogic.ACTION_MOVE) && enabled.contains(EhLogic.SKIP_ACTIONS),
                "when only MOVE is available, both MOVE and SKIP_ACTIONS must be enabled: " + enabled);
        assertTrue(enabled.indexOf(EhLogic.ACTION_MOVE) < enabled.indexOf(EhLogic.SKIP_ACTIONS),
                "MOVE must remain before SKIP_ACTIONS for ergonomics and REST API compatibility: " + enabled);
        var skip = options.stream().filter(o -> EhLogic.SKIP_ACTIONS.equals(o.getId())).findFirst().orElseThrow();
        assertTrue(skip.isEnabled(), "SKIP_ACTIONS must always be enabled when actions remain");
        var noRem = service.buildOptions(null, 2, false, false, false, false, false, false, false, false, false, 0, java.util.List.of());
        assertTrue(noRem.stream().noneMatch(o -> EhLogic.SKIP_ACTIONS.equals(o.getId())),
                "SKIP_ACTIONS must not be offered when 0 actions remain");
    }
}

