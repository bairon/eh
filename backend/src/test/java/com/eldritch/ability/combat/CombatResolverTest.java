package com.eldritch.ability.combat;

import com.eldritch.ability.event.EventTypes;
import com.eldritch.ability.event.SimpleDomainEvent;
import com.eldritch.ability.rule.AbilityRuleService;
import com.eldritch.ability.runtime.AbilityRuntime;
import com.eldritch.ability.runtime.EffectRegistry;
import com.eldritch.ability.runtime.ResolutionContext;
import com.eldritch.ability.runtime.StateApplier;
import com.eldritch.ability.runtime.TriggerEngine;
import com.eldritch.ability.runtime.executors.GrantRerollExecutor;
import com.eldritch.ability.runtime.executors.ModifyMonsterDamageExecutor;
import com.eldritch.ability.runtime.executors.ModifyMonsterHorrorExecutor;
import com.eldritch.ability.runtime.executors.ModifySkillPoolExecutor;
import com.eldritch.ability.runtime.executors.MoveEntityExecutor;
import com.eldritch.ability.runtime.executors.SetSuccessFacesExecutor;
import com.eldritch.ability.runtime.executors.DiscardConditionOnFacesExecutor;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end smoke test for the runtime: real bundled JSON rules + real engine + real
 * resolver. Verifies that Diana actually clamps monster horror in combat resolution.
 */
class CombatResolverTest {

    private CombatResolver resolver;
    private AbilityRuntime runtime;

    @BeforeEach
    void setUp() {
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

        TriggerEngine engine = new TriggerEngine(rules, registry);
        runtime = new AbilityRuntime(engine, new StateApplier());
        resolver = new CombatResolver(runtime);
    }

    @Test
    void dianaReducesMonsterHorrorToOne() {
        CombatSnapshot snapshot = resolver.resolve("diana", "cultist", 4, 2, 3);
        assertEquals(1, snapshot.getCurrentHorror(), "Diana should clamp horror to 1");
        assertEquals(2, snapshot.getCurrentDamage(), "Damage should remain unchanged");
        assertTrue(snapshot.getAppliedEffects().contains("diana.cult-deserter.combat"));
    }

    @Test
    void otherInvestigatorIsUnaffected() {
        CombatSnapshot snapshot = resolver.resolve("akachi", "cultist", 4, 2, 3);
        assertEquals(4, snapshot.getCurrentHorror());
        assertEquals(2, snapshot.getCurrentDamage());
    }

    @Test
    void markGetsExtraStrengthDie() {
        ResolutionContext ctx = runtime.publish(SimpleDomainEvent.builder(EventTypes.COMBAT_STARTED)
                .attr("investigatorId", "mark")
                .build());
        Number pool = (Number) ctx.attributes().get("skill_pool.strength");
        assertEquals(1, pool == null ? 0 : pool.intValue());
    }

    @Test
    void jimGetsRerollAtCombatStart() {
        ResolutionContext ctx = runtime.publish(SimpleDomainEvent.builder(EventTypes.COMBAT_STARTED)
                .attr("investigatorId", "jim")
                .build());
        Number rerolls = (Number) ctx.attributes().get("rerolls");
        assertEquals(1, rerolls == null ? 0 : rerolls.intValue());
    }

    @Test
    void normanGetsLoreBonusOnActionStarted() {
        ResolutionContext ctx = resolver.resolveActionStarted("norman", "ACQUIRE_ASSET");
        Number pool = (Number) ctx.attributes().get("skill_pool.lore");
        assertEquals(1, pool == null ? 0 : pool.intValue());
    }

    @Test
    void charlieMoveProducesMoveEntitySideEffect() {
        ResolutionContext ctx = resolver.resolveActionCompleted("charlie", "MOVE");
        assertTrue(ctx.getSideEffects().stream().anyMatch(s -> "move_entity".equals(s.getOperation())),
                "Expected charlie ability to produce move_entity side effect: " + ctx.getSideEffects());
    }

    @Test
    void jacquelineManualSpecialGrantsTwoRerolls() {
        ResolutionContext ctx = runtime.publish(SimpleDomainEvent.builder(EventTypes.ACTION_SPECIAL_STARTED)
                .attr("investigatorId", "jacqueline")
                .attr("actionKey", "JACQUELINE_SPECIAL_VISION_FOCUS")
                .build());
        Number rerolls = (Number) ctx.attributes().get("rerolls");
        assertEquals(2, rerolls == null ? 0 : rerolls.intValue());
    }

    @Test
    void leoManualSpecialProducesMoveEntitySideEffect() {
        ResolutionContext ctx = runtime.publish(SimpleDomainEvent.builder(EventTypes.ACTION_SPECIAL_STARTED)
                .attr("investigatorId", "leo")
                .attr("actionKey", "LEO_SPECIAL_COMMAND_ORDER")
                .build());
        assertTrue(ctx.getSideEffects().stream().anyMatch(s -> "move_entity".equals(s.getOperation())));
    }
}
