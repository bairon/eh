package com.eldritch.logic;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    @Test
    void sessionSupportsFreeAndPaidRerolls() {
        SkillCheckService service = new SkillCheckService();
        Random rng = new Random(0);
        SkillCheckService.SkillCheckSession session = service.startSessionWithRuntime(
                "inv-1",
                "strength",
                3,
                null,
                1,
                null,
                rng
        );

        assertEquals(SkillCheckService.CheckPhase.REROLL_WINDOW, session.phase());
        assertEquals(0, session.freeRerollsLeft());
        assertEquals(1, session.paidClueRerollsLeft());

        service.rerollOne(session, 0, SkillCheckService.RerollSpendType.CLUE, new Random(1));
        assertEquals(0, session.paidClueRerollsLeft());
        assertEquals(SkillCheckService.CheckPhase.FINALIZED, session.phase());
    }

    @Test
    void rerollFailsWhenNoBudget() {
        SkillCheckService service = new SkillCheckService();
        SkillCheckService.SkillCheckSession session = service.startSessionWithRuntime(
                "inv-1",
                "will",
                2,
                null,
                0,
                null,
                new Random(0)
        );
        assertEquals(SkillCheckService.CheckPhase.FINALIZED, session.phase());
        assertThrows(IllegalStateException.class,
                () -> service.rerollOne(session, 0, SkillCheckService.RerollSpendType.CLUE, new Random(1)));
    }

    @Test
    void clueRerollAlwaysConsumesClueEvenOnFailure() {
        SkillCheckService service = new SkillCheckService();
        SkillCheckService.SkillCheckSession session = service.startSessionWithRuntime(
                "inv-1",
                "observation",
                1,
                null,
                1,
                null,
                new Random(0)
        );

        Random alwaysOne = new Random() {
            @Override
            public int nextInt(int bound) {
                return 0;
            }
        };
        service.rerollOne(session, 0, SkillCheckService.RerollSpendType.CLUE, alwaysOne);

        assertEquals(0, session.paidClueRerollsLeft());
        assertEquals(SkillCheckService.CheckPhase.FINALIZED, session.phase());
        assertEquals(0, session.successes());
    }
}

