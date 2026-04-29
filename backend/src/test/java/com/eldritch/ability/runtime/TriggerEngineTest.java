package com.eldritch.ability.runtime;

import com.eldritch.ability.combat.CombatSnapshot;
import com.eldritch.ability.event.EventTypes;
import com.eldritch.ability.event.SimpleDomainEvent;
import com.eldritch.ability.rule.AbilityRule;
import com.eldritch.ability.rule.EffectSpec;
import com.eldritch.ability.rule.TriggerSpec;
import com.eldritch.ability.runtime.executors.ModifyMonsterDamageExecutor;
import com.eldritch.ability.runtime.executors.ModifyMonsterHorrorExecutor;
import com.eldritch.ability.runtime.executors.ModifySkillPoolExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TriggerEngineTest {

    private EffectRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new EffectRegistry();
        registry.register(new ModifyMonsterHorrorExecutor());
        registry.register(new ModifyMonsterDamageExecutor());
        registry.register(new ModifySkillPoolExecutor());
    }

    @Test
    void matchesEventTypeAndAppliesEffect() {
        AbilityRule diana = rule(
                "diana.combat",
                EventTypes.COMBAT_HORROR_CALCULATE,
                Map.of("investigatorId", "diana"),
                effect("modify_monster_horror", "MIN", 1));

        TriggerEngine engine = new TriggerEngine(() -> List.of(diana), registry);

        CombatSnapshot snap = new CombatSnapshot("diana", "cultist", 3, 2, 1);
        engine.resolve(SimpleDomainEvent.builder(EventTypes.COMBAT_HORROR_CALCULATE)
                .attr("investigatorId", "diana")
                .attr("monsterId", "cultist")
                .attr("baseHorror", 3)
                .build(), snap);

        assertEquals(1, snap.getCurrentHorror());
        assertTrue(snap.getAppliedEffects().contains("diana.combat"));
    }

    @Test
    void doesNotMatchOtherInvestigator() {
        AbilityRule diana = rule(
                "diana.combat",
                EventTypes.COMBAT_HORROR_CALCULATE,
                Map.of("investigatorId", "diana"),
                effect("modify_monster_horror", "MIN", 1));

        TriggerEngine engine = new TriggerEngine(() -> List.of(diana), registry);

        CombatSnapshot snap = new CombatSnapshot("mark", "cultist", 3, 2, 1);
        engine.resolve(SimpleDomainEvent.builder(EventTypes.COMBAT_HORROR_CALCULATE)
                .attr("investigatorId", "mark")
                .attr("monsterId", "cultist")
                .build(), snap);

        assertEquals(3, snap.getCurrentHorror());
        assertFalse(snap.getAppliedEffects().contains("diana.combat"));
    }

    @Test
    void deterministicOrderingByPriorityThenId() {
        AbilityRule low = rule("aaa.first", EventTypes.COMBAT_HORROR_CALCULATE, Map.of(),
                effect("modify_monster_horror", "DELTA", 5));
        low.setPriority(10);
        AbilityRule high = rule("zzz.last", EventTypes.COMBAT_HORROR_CALCULATE, Map.of(),
                effect("modify_monster_horror", "SET_TO", 0));
        high.setPriority(100);

        TriggerEngine engine = new TriggerEngine(() -> List.of(high, low), registry);

        CombatSnapshot snap = new CombatSnapshot("anyone", "any", 1, 0, 0);
        engine.resolve(SimpleDomainEvent.builder(EventTypes.COMBAT_HORROR_CALCULATE)
                .attr("investigatorId", "anyone").build(), snap);

        // low priority (10) runs first: 1 + 5 = 6, then high priority (100) SET_TO 0
        assertEquals(0, snap.getCurrentHorror());
    }

    @Test
    void unknownOperationIsLoggedNotThrown() {
        AbilityRule bad = rule("oops.broken", EventTypes.ACTION_STARTED, Map.of(),
                effect("does_not_exist", "SET_TO", 1));

        TriggerEngine engine = new TriggerEngine(() -> List.of(bad), registry);
        // should not throw
        engine.resolve(SimpleDomainEvent.builder(EventTypes.ACTION_STARTED)
                .attr("investigatorId", "anyone").build());
    }

    @Test
    void modifySkillPoolIsTrackedOnContext() {
        AbilityRule mark = rule(
                "mark.combat",
                EventTypes.COMBAT_STARTED,
                Map.of("investigatorId", "mark"),
                effect("modify_skill_pool", "DELTA", 1, "strength"));

        TriggerEngine engine = new TriggerEngine(() -> List.of(mark), registry);

        ResolutionContext ctx = engine.resolve(SimpleDomainEvent.builder(EventTypes.COMBAT_STARTED)
                .attr("investigatorId", "mark").build());

        Number pool = (Number) ctx.attributes().get("skill_pool.strength");
        assertEquals(1, pool == null ? 0 : pool.intValue());
    }

    private static AbilityRule rule(String id, String eventType, Map<String, Object> conds, EffectSpec... effects) {
        AbilityRule r = new AbilityRule();
        r.setAbilityId(id);
        TriggerSpec t = new TriggerSpec(eventType, conds);
        r.setTriggers(List.of(t));
        r.setEffects(List.of(effects));
        return r;
    }

    private static EffectSpec effect(String op, String stacking, Object value) {
        EffectSpec e = new EffectSpec();
        e.setOperation(op);
        e.setStacking(stacking);
        e.setValue(value);
        return e;
    }

    private static EffectSpec effect(String op, String stacking, Object value, String target) {
        EffectSpec e = effect(op, stacking, value);
        e.setTarget(target);
        return e;
    }
}
