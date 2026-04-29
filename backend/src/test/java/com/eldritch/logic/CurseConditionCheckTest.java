package com.eldritch.logic;

import com.eldritch.ability.rule.AbilityRuleService;
import com.eldritch.ability.runtime.AbilityRuntime;
import com.eldritch.ability.runtime.EffectRegistry;
import com.eldritch.ability.runtime.StateApplier;
import com.eldritch.ability.runtime.TriggerEngine;
import com.eldritch.ability.runtime.executors.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class CurseConditionCheckTest {

    @Test
    void curseMakesOnlySixSuccessfulAndDiscardsOnFourOrFive() {
        EffectRegistry registry = new EffectRegistry();
        registry.register(List.of(
                new ModifyMonsterHorrorExecutor(),
                new ModifyMonsterDamageExecutor(),
                new ModifySkillPoolExecutor(),
                new GrantRerollExecutor(),
                new MoveEntityExecutor(),
                new SetSuccessFacesExecutor(),
                new DiscardConditionOnFacesExecutor()
        ));
        AbilityRuleService rules = new AbilityRuleService(
                new ObjectMapper(),
                new PathMatchingResourcePatternResolver(),
                registry,
                "classpath*:ability-rules/**/*.json");
        rules.load();
        AbilityRuntime runtime = new AbilityRuntime(new TriggerEngine(rules, registry), new StateApplier());
        SkillCheckService service = new SkillCheckService();

        Random rngRoll4 = new FixedRollRandom(4);
        SkillCheckService.SkillCheckResult roll4 = service.rollWithRuntime(
                "jim", "will", 1, List.of("cond25"), runtime, rngRoll4);
        assertEquals(List.of(4), roll4.rolls());
        assertEquals(0, roll4.successes());
        assertTrue(roll4.successFaces().contains(6));
        assertFalse(roll4.successFaces().contains(5));
        assertTrue(roll4.discardedConditions().contains("cond25"));

        Random rngRoll6 = new FixedRollRandom(6);
        SkillCheckService.SkillCheckResult roll6 = service.rollWithRuntime(
                "jim", "will", 1, List.of("cond25"), runtime, rngRoll6);
        assertEquals(List.of(6), roll6.rolls());
        assertEquals(1, roll6.successes());
        assertFalse(roll6.discardedConditions().contains("cond25"));
    }

    private static final class FixedRollRandom extends Random {
        private final int fixedRoll;
        private FixedRollRandom(int fixedRoll) {
            this.fixedRoll = fixedRoll;
        }
        @Override
        public int nextInt(int bound) {
            return Math.max(0, Math.min(bound - 1, fixedRoll - 1));
        }
    }
}

