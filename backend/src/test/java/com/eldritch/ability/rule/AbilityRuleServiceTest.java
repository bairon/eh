package com.eldritch.ability.rule;

import com.eldritch.ability.runtime.EffectRegistry;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AbilityRuleServiceTest {

    private AbilityRuleService service;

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
        service = new AbilityRuleService(
                new ObjectMapper(),
                new PathMatchingResourcePatternResolver(),
                registry,
                "classpath*:ability-rules/**/*.json");
        service.load();
    }

    @Test
    void loadsBundledInvestigatorRules() {
        List<AbilityRule> active = service.activeRules();
        assertEquals(16, active.size(),
                "Expected one bundled rule per investigator, got " + active.size() + ": " + active);
    }

    @Test
    void manualSpecialActionsCanBeLookedUpByInvestigator() {
        List<AbilityRule> dianaManual = service.findManualActionRulesForInvestigator("diana");
        assertEquals(1, dianaManual.size());
        assertEquals("manual_action", dianaManual.get(0).getActivationType());
        assertEquals("DIANA_SPECIAL_EXPEL_CULTIST", dianaManual.get(0).getActionKey());
    }

    @Test
    void dianaRulePreservesShape() {
        AbilityRule diana = service.findById("diana.cult-deserter.combat");
        assertNotNull(diana, "Expected Diana rule to be loaded");
        assertEquals("diana", diana.getOwnerInvestigatorId());
        assertEquals(1, diana.getTriggers().size());
        assertEquals("combat.horror.calculate", diana.getTriggers().get(0).getEventType());
        assertEquals(1, diana.getEffects().size());
        assertEquals("modify_monster_horror", diana.getEffects().get(0).getOperation());
        assertEquals("MIN", diana.getEffects().get(0).getStacking());
    }

    @Test
    void validationRejectsUnsupportedEventType() {
        AbilityRule bad = new AbilityRule();
        bad.setAbilityId("test.bad-event");
        TriggerSpec t = new TriggerSpec("totally.fake.event", null);
        bad.setTriggers(List.of(t));
        EffectSpec e = new EffectSpec();
        e.setOperation("modify_monster_horror");
        e.setStacking("SET_TO");
        e.setValue(0);
        bad.setEffects(List.of(e));

        assertThrows(AbilityRuleValidationException.class, () -> service.validate(bad));
    }

    @Test
    void validationRejectsUnknownOperation() {
        AbilityRule bad = new AbilityRule();
        bad.setAbilityId("test.bad-op");
        TriggerSpec t = new TriggerSpec("combat.started", null);
        bad.setTriggers(List.of(t));
        EffectSpec e = new EffectSpec();
        e.setOperation("does_not_exist");
        bad.setEffects(List.of(e));

        assertThrows(AbilityRuleValidationException.class, () -> service.validate(bad));
    }
}
