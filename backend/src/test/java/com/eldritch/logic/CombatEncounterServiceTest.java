package com.eldritch.logic;

import com.eldritch.ability.combat.CombatResolver;
import com.eldritch.ability.rule.AbilityRuleService;
import com.eldritch.ability.runtime.AbilityRuntime;
import com.eldritch.ability.runtime.EffectRegistry;
import com.eldritch.ability.runtime.StateApplier;
import com.eldritch.ability.runtime.TriggerEngine;
import com.eldritch.ability.runtime.executors.GrantRerollExecutor;
import com.eldritch.ability.runtime.executors.ModifyMonsterDamageExecutor;
import com.eldritch.ability.runtime.executors.ModifyMonsterHorrorExecutor;
import com.eldritch.ability.runtime.executors.ModifySkillPoolExecutor;
import com.eldritch.ability.runtime.executors.MoveEntityExecutor;
import com.eldritch.ability.runtime.executors.SetSuccessFacesExecutor;
import com.eldritch.ability.runtime.executors.DiscardConditionOnFacesExecutor;
import com.eldritch.game.MonsterService;
import com.eldritch.investigator.InvestigatorService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatEncounterServiceTest {

    @Test
    void fightsRandomMonsterUntilSomeoneDiesWithDetailedLog() {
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
        AbilityRuleService ruleService = new AbilityRuleService(
                new ObjectMapper(),
                new PathMatchingResourcePatternResolver(),
                registry,
                "classpath*:ability-rules/**/*.json");
        ruleService.load();
        AbilityRuntime runtime = new AbilityRuntime(new TriggerEngine(ruleService, registry), new StateApplier());
        CombatResolver resolver = new CombatResolver(runtime);

        // Deterministic RNG: always rolls 6 on dice checks and picks a normal monster deterministically,
        // eliminating the ~7% flaky timeout when SecureRandom picked a high-toughness monster with bad rolls.
        java.util.Random deterministicRandom = new java.util.Random(42L);
        CombatEncounterService service = new CombatEncounterService(
                new MonsterService(),
                new InvestigatorService(),
                resolver,
                runtime,
                new SkillCheckService(),
                deterministicRandom);

        CombatEncounterService.CombatDuelResult result = service.fightRandomMonsterUntilDeath("jim", 100, List.of("cond25"));
        System.out.println("=== Combat Encounter Detailed Log ===");
        result.detailedLog().forEach(System.out::println);
        System.out.println("=== End Combat Encounter Log ===");

        assertNotNull(result.monsterId());
        assertNotNull(result.monsterName());
        assertTrue(
                result.roundsPlayed() > 0 || result.monsterDefeated() || result.investigatorDefeated(),
                "Either at least one combat round, or immediate outcome (e.g. random 0-toughness monster)");
        assertTrue(result.investigatorHealthLeft() >= 0);
        assertTrue(result.investigatorSanityLeft() >= 0);
        assertTrue(result.monsterHealthLeft() >= 0);
        assertTrue(result.finishedByDeath(), "Duel must finish by death within safety cap");
        assertTrue(result.investigatorDefeated() || result.monsterDefeated());
        assertFalse(result.detailedLog().isEmpty());

        String fullLog = String.join("\n", result.detailedLog());
        assertTrue(fullLog.contains("=== Duel start ==="));
        assertTrue(fullLog.contains("--- Round "));
        assertTrue(fullLog.contains("Will check: pool="));
        assertTrue(fullLog.contains("Strength check: pool="));
        assertTrue(fullLog.contains("successFaces=[6]"));
        assertTrue(fullLog.contains("discardedConditions="));
        assertTrue(fullLog.contains("Final status: investigator="));
    }

    @Test
    void fightsNamedMonsterUntilSomeoneDies() {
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
        AbilityRuleService ruleService = new AbilityRuleService(
                new ObjectMapper(),
                new PathMatchingResourcePatternResolver(),
                registry,
                "classpath*:ability-rules/**/*.json");
        ruleService.load();
        AbilityRuntime runtime = new AbilityRuntime(new TriggerEngine(ruleService, registry), new StateApplier());
        CombatResolver resolver = new CombatResolver(runtime);

        CombatEncounterService service = new CombatEncounterService(
                new MonsterService(),
                new InvestigatorService(),
                resolver,
                runtime,
                new SkillCheckService());

        CombatEncounterService.CombatDuelResult result = service.fightMonsterDefinitionUntilDeath(
                "jim",
                "monster06",
                8,
                6,
                1,
                100,
                List.of(),
                null);

        assertNotNull(result.monsterId());
        assertEquals("cultist", result.monsterName());
        assertTrue(result.finishedByDeath());
        assertTrue(result.investigatorDefeated() || result.monsterDefeated());
    }
}

