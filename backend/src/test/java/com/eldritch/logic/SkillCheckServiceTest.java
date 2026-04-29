package com.eldritch.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkillCheckServiceTest {

    @Test
    void rollUsesAtLeastOneDie() {
        SkillCheckService service = new SkillCheckService();
        SkillCheckService.SkillCheckResult result = service.roll(0);
        assertEquals(1, result.diceCount());
        assertEquals(1, result.rolls().size());
    }

    @Test
    void resultValuesStayWithinD6Range() {
        SkillCheckService service = new SkillCheckService();
        SkillCheckService.SkillCheckResult result = service.roll(5);
        assertEquals(5, result.rolls().size());
        assertTrue(result.rolls().stream().allMatch(v -> v >= 1 && v <= 6));
    }
}

