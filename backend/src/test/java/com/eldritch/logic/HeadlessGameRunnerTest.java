package com.eldritch.logic;

import com.eldritch.ability.combat.CombatResolver;
import com.eldritch.ability.rule.AbilityRuleService;
import com.eldritch.ability.runtime.AbilityRuntime;
import com.eldritch.ability.runtime.EffectRegistry;
import com.eldritch.ability.runtime.StateApplier;
import com.eldritch.ability.runtime.TriggerEngine;
import com.eldritch.ability.runtime.executors.DiscardConditionOnFacesExecutor;
import com.eldritch.ability.runtime.executors.GrantRerollExecutor;
import com.eldritch.ability.runtime.executors.ModifyMonsterDamageExecutor;
import com.eldritch.ability.runtime.executors.ModifyMonsterHorrorExecutor;
import com.eldritch.ability.runtime.executors.ModifySkillPoolExecutor;
import com.eldritch.ability.runtime.executors.MoveEntityExecutor;
import com.eldritch.ability.runtime.executors.SetSuccessFacesExecutor;
import com.eldritch.ancientone.AncientOneService;
import com.eldritch.game.ArtifactService;
import com.eldritch.game.AssetService;
import com.eldritch.game.ClueService;
import com.eldritch.game.ConditionService;
import com.eldritch.game.LocationService;
import com.eldritch.game.MonsterService;
import com.eldritch.game.MysteryService;
import com.eldritch.game.MythosReferenceService;
import com.eldritch.game.MythosResolver;
import com.eldritch.game.MythosService;
import com.eldritch.game.PortalService;
import com.eldritch.game.SearchContactRuleService;
import com.eldritch.game.SearchContactService;
import com.eldritch.game.ContactDeckService;
import com.eldritch.game.LocationContactRuleService;
import com.eldritch.game.SpellService;
import com.eldritch.investigator.AgentInvestigatorLocationService;
import com.eldritch.investigator.InvestigatorService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeadlessGameRunnerTest {

    @Test
    void botVsBotSimulationRunsSeveralStepsWithoutIllegalState() {
        HeadlessGameRunner runner = createRunner();

        HeadlessGameRunner.SimulationSummary summary = runner.runSimulation(
                HeadlessGameRunner.Mode.BOT_VS_BOT,
                60,
                false);

        assertTrue(summary.stepsPlayed() > 0);
        assertTrue(summary.stepsPlayed() <= 60);
        assertTrue(summary.roundNumber() >= 1);
        assertTrue(summary.status() == EhStatus.ONGOING || summary.status() == EhStatus.FINISHED);
    }

    @Test
    void botVsBotSimulationEventuallyFinishesByWinOrLoss() {
        HeadlessGameRunner runner = createRunner();

        HeadlessGameRunner.SimulationSummary summary = runner.runSimulation(
                HeadlessGameRunner.Mode.BOT_VS_BOT,
                500,
                false);

        assertEquals(EhStatus.FINISHED, summary.status());
        assertTrue(summary.roundNumber() >= 1);
        assertTrue(summary.stepsPlayed() > 0);
        assertNotNull(summary.gameResult());
        assertTrue(summary.gameResult().equals("victory") || summary.gameResult().equals("defeat"));
    }

    @Test
    void botVsBotCanStartWithEachAncientOneCardId() {
        HeadlessGameRunner runner = createRunner();
        for (String ancientId : List.of("azathoth", "cthulhu", "shub", "yog")) {
            HeadlessGameRunner.SimulationSummary summary = runner.runSimulation(
                    HeadlessGameRunner.Mode.BOT_VS_BOT,
                    30,
                    false,
                    ancientId);
            assertTrue(summary.stepsPlayed() > 0 && summary.stepsPlayed() <= 30,
                    "ancient=" + ancientId + " must run cleanly: " + summary);
            assertNotNull(summary.status());
        }
    }

    private static HeadlessGameRunner createRunner() {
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

        InvestigatorService investigatorService = new InvestigatorService();
        LocationService locationService = new LocationService();

        return new HeadlessGameRunner(
                new AncientOneService(),
                new ArtifactService(),
                new AssetService(),
                new ClueService(),
                new ConditionService(),
                investigatorService,
                locationService,
                new MonsterService(),
                new MysteryService(),
                new MythosService(),
                new PortalService(),
                new SpellService(),
                new AgentInvestigatorLocationService(investigatorService, locationService),
                runtime,
                resolver,
                ruleService,
                new ActionAvailabilityService(),
                new SkillCheckService(),
                new SearchContactService(),
                new SearchContactRuleService(),
                new ContactDeckService(),
                new LocationContactRuleService(),
                new CombatEncounterService(
                        new MonsterService(),
                        investigatorService,
                        resolver,
                        runtime,
                        new SkillCheckService()),
                new MythosResolver(new MythosReferenceService())
        );
    }
}

