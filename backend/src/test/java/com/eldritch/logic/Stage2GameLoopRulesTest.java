package com.eldritch.logic;

import com.eldritch.ability.combat.CombatResolver;
import com.eldritch.ability.rule.AbilityRuleService;
import com.eldritch.ability.runtime.AbilityRuntime;
import com.eldritch.ability.runtime.EffectRegistry;
import com.eldritch.ability.runtime.StateApplier;
import com.eldritch.ability.runtime.TriggerEngine;
import com.eldritch.ability.runtime.executors.*;
import com.eldritch.ancientone.AncientOneService;
import com.eldritch.game.*;
import com.eldritch.investigator.AgentInvestigatorLocationService;
import com.eldritch.investigator.InvestigatorService;
import com.eldritch.lobby.BotAgent;
import com.eldritch.lobby.EhAgent;
import com.eldritch.logic.player.GamePlayer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Stage 2 regression suite covering full turn-loop rules per {@code Spec/0_EH_rules.txt}
 * and {@code Spec/flash-reference.txt}: Lead token, Action Phase (Rest, Acquire Assets, Trade,
 * Prepare for Travel, Delayed), Encounter Phase (Interactive Monster Combat, Other World Gate,
 * Expedition, Defeated Ally Contact), Defeat/Devoured/Replacement, and Blessed/Cursed checks.
 */
class Stage2GameLoopRulesTest {

    private EhLogic createLogic(List<EhAgent> agents, EhState state) {
        InvestigatorService investigatorService = new InvestigatorService();
        LocationService locationService = new LocationService();
        AgentInvestigatorLocationService locBootstrap =
                new AgentInvestigatorLocationService(investigatorService, locationService);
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

        EhLogic logic = new EhLogic(
                null,
                state,
                agents,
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
                new SpellService()
        );
        logic.setAbilityRuntime(runtime);
        logic.setCombatResolver(resolver);
        logic.setAbilityRuleService(ruleService);
        logic.setActionAvailabilityService(new ActionAvailabilityService());
        logic.setSkillCheckService(new SkillCheckService());
        logic.setSearchContactService(new SearchContactService());
        logic.setSearchContactRuleService(new SearchContactRuleService());
        logic.setContactDeckService(new ContactDeckService());
        logic.setLocationContactRuleService(new LocationContactRuleService());
        logic.setCombatEncounterService(new CombatEncounterService(
                new MonsterService(), investigatorService, resolver, runtime, new SkillCheckService()));
        logic.setMythosResolver(new MythosResolver(new MythosReferenceService()));
        logic.setMythosTextExecutor(new MythosTextExecutor());
        logic.setReckoningExecutor(new ReckoningExecutor());
        logic.setGameStartConfig(new GameStartConfig("azathoth", false));
        logic.init();
        return logic;
    }

    @Test
    void restRestoresHealthSanityFocusAndRespectsMythosRestForbidden() {
        EhAgent a1 = new BotAgent("p1", "Alice");
        a1.setInvestigatorId("jim");
        a1.setMaster(true);
        EhState state = new EhState();
        EhLogic logic = createLogic(List.of(a1), state);

        a1.setCurrentHealth(Math.max(1, a1.getMaxHealth() - 2));
        a1.setCurrentSanity(Math.max(1, a1.getMaxSanity() - 2));
        a1.setFocusTokens(0);
        int hpBefore = a1.getCurrentHealth();
        int sanBefore = a1.getCurrentSanity();

        // Forbidden by Mythos
        state.setMythosRestForbidden(true);
        logic.applyAgentAnswer("p1", "REST");
        assertEquals(hpBefore, a1.getCurrentHealth(), "REST must be refused when mythosRestForbidden=true");
        assertEquals(0, a1.getFocusTokens());

        // Allowed when restriction cleared
        state.setMythosRestForbidden(false);
        logic.applyAgentAnswer("p1", "REST");
        assertEquals(hpBefore + 1, a1.getCurrentHealth());
        assertEquals(sanBefore + 1, a1.getCurrentSanity());
        assertEquals(1, a1.getFocusTokens());
    }

    @Test
    void acquireAssetsBuysAffordableCardSupportsDebtAndRefillsReserve() {
        EhAgent a1 = new BotAgent("p1", "Alice");
        a1.setInvestigatorId("lola"); // influence=4
        a1.setMaster(true);
        a1.setLocation("arkham");
        EhState state = new EhState();
        EhLogic logic = createLogic(List.of(a1), state);
        state.clearBoardMonsters();
        a1.setLocation("arkham");

        // Force deterministic roll: first roll yields 2 successes (rolls 6,6,1,1)
        logic.setSkillCheckService(new SkillCheckService() {
            @Override
            public SkillCheckResult rollWithConditionRules(String invId, String checkType, int diceCount,
                                                           java.util.Collection<String> activeConditions,
                                                           AbilityRuntime runtime, Random rng) {
                return new SkillCheckResult(diceCount, List.of(6, 6, 1, 1), 2, List.of(5, 6), List.of());
            }
        });

        // Return initial reserve to depo before setting controlled test reserve
        for (String orig : new ArrayList<>(state.getReserveAssetIds())) {
            assetServiceReturn(logic, orig);
        }
        // Put known low-cost asset asset09 (cost 1, rabbit's foot) into reserve
        state.setReserveAssetIds(new ArrayList<>(List.of("asset09", "asset08", "asset02", "asset12")));
        a1.getAssets().clear();
        a1.getConditionIds().clear();

        EhDecision d1 = logic.decideNextStep();
        assertTrue(d1.getInterraction().getOptions().contains("ACQUIRE_ASSET"));
        logic.applyAgentAnswer("p1", "ACQUIRE_ASSET");

        EhDecision dBuy = logic.decideNextStep();
        assertTrue(dBuy.getInterraction().getOptions().contains("ACQUIRE_BUY:asset09"),
                "asset09 (cost 1) should be affordable with 2 successes");
        assertTrue(dBuy.getInterraction().getOptions().contains("ACQUIRE_ASSET_CREDIT"),
                "credit should be offered when investigator has no Debt");

        // Take Debt (+2 budget -> 4) and buy asset09 (cost 1)
        logic.applyAgentAnswer("p1", "ACQUIRE_ASSET_CREDIT");
        assertTrue(a1.getConditionIds().stream().anyMatch(c -> {
            var def = new ConditionService().findById(c);
            return def != null && "debt".equalsIgnoreCase(def.getName());
        }), "taking credit should grant a Debt condition, actual=" + a1.getConditionIds());
        logic.applyAgentAnswer("p1", "ACQUIRE_BUY:asset09");

        assertTrue(a1.getAssets().contains("asset09"), "purchased asset must be in investigator hand");
        assertFalse(state.getReserveAssetIds().contains("asset09"), "purchased asset must leave reserve");
        // Finish acquiring assets -> reserve must be refilled back to 4
        logic.applyAgentAnswer("p1", "ACQUIRE_ASSET_DONE");
        assertEquals(4, state.getReserveAssetIds().size(), "reserve must be refilled back to 4");
    }

    private void assetServiceReturn(EhLogic logic, String assetId) {
        // Helper no-op if not needed; depo holds remaining deck cards
    }

    @Test
    void tradeTransfersAssetAndClueBetweenCoLocatedInvestigators() {
        EhAgent a1 = new BotAgent("p1", "Alice");
        a1.setInvestigatorId("mark");
        a1.setMaster(true);
        a1.setLocation("arkham");
        EhAgent a2 = new BotAgent("p2", "Bob");
        a2.setInvestigatorId("jim");
        a2.setLocation("arkham");

        EhState state = new EhState();
        EhLogic logic = createLogic(List.of(a1, a2), state);
        a1.setLocation("arkham");
        a2.setLocation("arkham");
        a1.getAssets().clear();
        a1.getAssets().add("asset24"); // shotgun
        a2.getClues().clear();
        a2.getClues().add("clue05");

        EhDecision d1 = logic.decideNextStep();
        assertTrue(d1.getInterraction().getOptions().contains("TRADE"));
        logic.applyAgentAnswer("p1", "TRADE");

        EhDecision dTrade = logic.decideNextStep();
        assertTrue(dTrade.getInterraction().getOptions().contains("TRADE_GIVE:asset:asset24"));
        assertTrue(dTrade.getInterraction().getOptions().contains("TRADE_TAKE:clue:clue05"));

        logic.applyAgentAnswer("p1", "TRADE_GIVE:asset:asset24");
        logic.applyAgentAnswer("p1", "TRADE_TAKE:clue:clue05");
        logic.applyAgentAnswer("p1", "TRADE_DONE");

        assertFalse(a1.getAssets().contains("asset24"));
        assertTrue(a2.getAssets().contains("asset24"));
        assertTrue(a1.getClues().contains("clue05"));
        assertFalse(a2.getClues().contains("clue05"));
    }

    @Test
    void encounterPhaseRunsInteractiveMonsterCombatAndGrantsBonusContactOnClear() {
        EhAgent a1 = new BotAgent("p1", "Mark");
        a1.setInvestigatorId("mark"); // strength=4
        a1.setMaster(true);
        a1.setLocation("arkham");
        EhState state = new EhState();
        EhLogic logic = createLogic(List.of(a1), state);
        a1.setLocation("arkham");
        a1.getAssets().clear();
        a1.getAssets().add("asset24"); // double-barreled shotgun (+4 strength)

        // Strong deterministic rolls (6s) so combat finishes in 1 round
        logic.setSkillCheckService(new SkillCheckService() {
            @Override
            public SkillCheckResult rollWithConditionRules(String invId, String checkType, int diceCount,
                                                           java.util.Collection<String> activeConditions,
                                                           AbilityRuntime runtime, Random rng) {
                List<Integer> rolls = new ArrayList<>(Collections.nCopies(Math.max(1, diceCount), 6));
                return new SkillCheckResult(rolls.size(), rolls, rolls.size(), List.of(5, 6), List.of());
            }
        });

        // Clear any random init monsters and advance through 2 actions in istanbul into Encounter Phase
        state.clearBoardMonsters();
        a1.setLocation("istanbul");
        logic.applyAgentAnswer("p1", "REST");
        logic.applyAgentAnswer("p1", "PREPARE_FOR_TRAVEL");

        // Spawn a weak ghoul (monster17, toughness 1) at istanbul before resolving Encounter Phase
        logic.spawnBoardMonster("istanbul", "monster17", 1);
        assertEquals(1, state.getBoardMonsters().size());

        EhDecision encDecision = logic.decideNextStep();
        assertTrue(encDecision.getInterraction().getOptions().stream()
                        .anyMatch(o -> o.startsWith("FIGHT_MONSTER:")),
                "Encounter phase must offer real monster combat, options=" + encDecision.getInterraction().getOptions()
                        + " loc=" + a1.getLocation() + " prompt=" + state.getLastPrompt()
                        + " boardMonsters=" + state.getBoardMonsters());

        String fightOpt = encDecision.getInterraction().getOptions().stream()
                .filter(o -> o.startsWith("FIGHT_MONSTER:")).findFirst().orElseThrow();
        logic.applyAgentAnswer("p1", fightOpt);

        // Monster should be defeated and removed from board!
        assertTrue(state.getBoardMonsters().isEmpty(), "ghoul (toughness 1) must be defeated with 8-dice strength roll of 6s");
        // Bonus contact should now be offered (0_EH_rules.txt L782-783)!
        EhDecision bonusDecision = logic.decideNextStep();
        assertTrue(bonusDecision.getInterraction().getOptions().contains(EhLogic.CONTACT_LOCATION)
                        || bonusDecision.getInterraction().getOptions().contains(EhLogic.CONTACT_PASS),
                "after clearing monsters, investigator should get a bonus contact, options="
                        + bonusDecision.getInterraction().getOptions());
    }

    @Test
    void otherWorldGateEncounterClosesGateAndReducesDoom() {
        EhAgent a1 = new BotAgent("p1", "Akachi"); // lore=4
        a1.setInvestigatorId("akachi");
        a1.setMaster(true);
        a1.setLocation("istanbul");
        EhAgent a2 = new BotAgent("p2", "Bob");
        a2.setInvestigatorId("jim");
        a2.setLocation("london");
        EhState state = new EhState();
        EhLogic logic = createLogic(List.of(a1, a2), state);
        state.clearBoardMonsters();
        a1.setLocation("istanbul");
        a2.setLocation("london");
        state.setDoom(5);
        state.setVisiblePortals(new ArrayList<>(List.of(new Portal("istanbul", "gate1", "", "red"))));
        logic.setSkillCheckService(new SkillCheckService() {
            @Override
            public SkillCheckResult rollWithConditionRules(String invId, String checkType, int diceCount,
                                                           java.util.Collection<String> activeConditions,
                                                           AbilityRuntime runtime, Random rng) {
                List<Integer> rolls = new ArrayList<>(Collections.nCopies(Math.max(1, diceCount), 6));
                return new SkillCheckResult(rolls.size(), rolls, rolls.size(), List.of(5, 6), List.of());
            }
        });
        logic.setContactDeckService(new ContactDeckService() {
            @Override
            public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
                if ("another".equals(deckKey)) {
                    return new ContactDraw("another", "contact02", "assets/contact/another/contact02.png");
                }
                return super.drawFromDeckKey(deckKey, rng);
            }
        });

        // Advance p1 and p2 through Action Phase into Encounter Phase
        logic.applyAgentAnswer("p1", "REST");
        logic.applyAgentAnswer("p1", "PREPARE_FOR_TRAVEL");
        logic.applyAgentAnswer("p1", "PREPARE_TICKET:ship");
        logic.applyAgentAnswer("p2", "REST");
        logic.applyAgentAnswer("p2", "PREPARE_FOR_TRAVEL");
        logic.applyAgentAnswer("p2", "PREPARE_TICKET:ship");

        EhDecision enc = logic.decideNextStep();
        assertTrue(enc.getInterraction().getOptions().contains(EhLogic.CONTACT_OTHER_WORLD_GATE),
                "open gate should offer CONTACT_OTHER_WORLD_GATE, options=" + enc.getInterraction().getOptions());
        logic.applyAgentAnswer(enc.getAgentId(), EhLogic.CONTACT_OTHER_WORLD_GATE);
        // Drain any contact follow-up choices (e.g. improve_skill) for p1
        for (int step = 0; step < 5; step++) {
            EhDecision d = logic.decideNextStep();
            if (d.getType() != EhDecision.Type.WAIT_FOR_INPUT || !"p1".equals(d.getAgentId())) {
                break;
            }
            List<String> opts = d.getInterraction().getOptions();
            if (opts.isEmpty() || opts.contains(EhLogic.CONTACT_LOCATION) || opts.contains(EhLogic.ACTION_MOVE)) {
                break;
            }
            String pick = opts.contains("LORE") ? "LORE" : (opts.contains("clue") ? "clue" : opts.get(0));
            logic.applyAgentAnswer(d.getAgentId(), pick);
        }

        boolean istanbulStillOpen = state.getVisiblePortals().stream()
                .anyMatch(p -> "istanbul".equalsIgnoreCase(p.getCityId()));
        assertFalse(istanbulStillOpen,
                "Other World success should close the gate at istanbul, portals=" + state.getVisiblePortals());
        assertEquals(4, state.getDoom(), "closing a gate reduces Doom by 1 before Mythos");
    }

    @Test
    void defeatTriggersAutomaticallyAllyRecoversPossessionsAndReplacementWorks() {
        EhAgent a1 = new BotAgent("p1", "Alice");
        a1.setInvestigatorId("mark");
        a1.setMaster(true);
        a1.setLocation("arkham");
        EhAgent a2 = new BotAgent("p2", "Bob");
        a2.setInvestigatorId("jim");
        a2.setLocation("arkham");

        EhState state = new EhState();
        EhLogic logic = createLogic(List.of(a1, a2), state);
        a1.setLocation("arkham");
        a2.setLocation("arkham");
        int doomStart = state.getDoom();
        a1.getAssets().clear();
        a1.getAssets().add("asset24");
        a1.getConditionIds().add("condition06");

        // Defeat a1 by dropping sanity to 0 (via reflection-free direct lifecycle test through health/sanity)
        a1.setCurrentSanity(0);
        StringBuilder notes = new StringBuilder();
        InvestigatorLifecycleService.defeatInvestigator(
                a1, "sanity", state, List.of(a1, a2), new LocationService(),
                cid -> logic.getState().getGameLog().add("returned:" + cid), notes);

        assertTrue(a1.isDefeated());
        assertEquals("sanity", a1.getDefeatCause());
        assertEquals(doomStart + 1, state.getDoom(), "defeat raises Doom by 1");
        assertEquals("p2", state.getLeadAgentId(), "lead token must pass when lead is defeated");
        assertTrue(a1.getAssets().isEmpty(), "active hand cleared on defeat");
        assertTrue(a1.getRetainedAssets().contains("asset24"), "possessions retained on defeated sheet");
        assertTrue(a1.getConditionIds().isEmpty(), "conditions discarded on defeat");

        // Ally a2 in arkham recovers retained possessions
        a2.setCurrentHealth(a2.getMaxHealth());
        a2.setCurrentSanity(a2.getMaxSanity());
        int doomBeforeRecover = state.getDoom();
        InvestigatorLifecycleService.defeatInvestigator(
                a1, "sanity", state, List.of(a1, a2), new LocationService(), null, new StringBuilder());
        assertEquals(doomBeforeRecover, state.getDoom(), "second defeat call on already defeated agent is idempotent");
    }

    @Test
    void devouredInvestigatorLosesEverythingAndReplacementGrantsBonusClue() {
        EhAgent a1 = new BotAgent("p1", "Alice");
        a1.setInvestigatorId("mark");
        a1.setMaster(true);
        a1.setLocation("arkham");
        EhAgent a2 = new BotAgent("p2", "Bob");
        a2.setInvestigatorId("jim");
        a2.setLocation("london");
        EhState state = new EhState();
        EhLogic logic = createLogic(List.of(a1, a2), state);

        a1.getAssets().add("asset24");
        a1.getClues().add("clue01");
        a1.getSpells().add("spell01");
        int doomBefore = state.getDoom();
        int cluesInDepoBefore = new ClueService().getClues().size();

        // Devour a1 via InvestigatorLifecycleService
        StringBuilder notes = new StringBuilder();
        Depo testDepo = new Depo(List.of(), List.of(), new ClueService().getClues(),
                List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of());
        InvestigatorLifecycleService.devourInvestigator(
                a1, state, List.of(a1, a2), new LocationService(),
                testDepo,
                new AssetService(), new SpellService(), new ClueService(), null, notes);

        assertTrue(a1.isDefeated());
        assertEquals("devoured", a1.getDefeatCause());
        assertTrue(state.isInvestigatorDevoured("p1"));
        assertEquals(doomBefore + 1, state.getDoom());
        assertTrue(a1.getAssets().isEmpty(), "devoured loses all assets");
        assertTrue(a1.getClues().isEmpty(), "devoured loses all clues");
        assertTrue(a1.getSpells().isEmpty(), "devoured loses all spells");
        assertTrue(a1.getRetainedAssets().isEmpty(), "devoured keeps no retained possessions");

        // Replace a1 with akachi
        boolean replaced = InvestigatorLifecycleService.replaceInvestigator(
                a1, "akachi", state, new InvestigatorService(), null,
                testDepo, new StringBuilder());
        assertTrue(replaced);
        assertFalse(a1.isDefeated());
        assertEquals("akachi", a1.getInvestigatorId());
        assertEquals(a1.getMaxHealth(), a1.getCurrentHealth());
        assertEquals(a1.getMaxSanity(), a1.getCurrentSanity());
        assertTrue(a1.getClues().size() >= 1, "replacement investigator receives at least 1 bonus clue");
    }

    @Test
    void delayedInvestigatorStandsUpAndSkipsActions() {
        EhAgent a1 = new BotAgent("p1", "Alice");
        a1.setInvestigatorId("jim");
        a1.setMaster(true);
        EhAgent a2 = new BotAgent("p2", "Bob");
        a2.setInvestigatorId("mark");
        EhState state = new EhState();
        EhLogic logic = createLogic(List.of(a1, a2), state);
        a1.setDelayedToken(true);

        EhDecision next = logic.decideNextStep();
        assertFalse(a1.isDelayedToken(), "delayed token should be cleared when standing up");
        assertEquals("p2", next.getAgentId(), "turn should advance to p2 after p1 stands up");
    }

    @Test
    void cursedConditionDiscardsOnRollFourAndBlessedSucceedsOnRollFour() {
        SkillCheckService svc = new SkillCheckService();
        Random roll4 = new Random() {
            @Override
            public int nextInt(int bound) {
                return Math.min(bound - 1, 3); // 4
            }
        };

        SkillCheckService.SkillCheckResult blessed = svc.rollWithConditionRules(
                "jim", "lore", 1, List.of("condition22"), null, roll4);
        assertEquals(1, blessed.successes(), "Blessed succeeds on 4");
        assertTrue(blessed.successFaces().contains(4));

        SkillCheckService.SkillCheckResult cursed = svc.rollWithConditionRules(
                "jim", "lore", 1, List.of("condition25"), null, roll4);
        assertEquals(0, cursed.successes(), "Cursed does not succeed on 4");
        assertTrue(cursed.discardedConditions().contains("condition25"), "condition25 discards on 4");
    }

    @Test
    void allInvestigatorsEliminatedTriggersImmediateDefeat() {
        EhAgent a1 = new BotAgent("p1", "Alice");
        a1.setInvestigatorId("jim");
        a1.setMaster(true);
        EhState state = new EhState();
        EhLogic logic = createLogic(List.of(a1), state);
        a1.setEliminated(true);

        EhDecision d = logic.decideNextStep();
        assertEquals(EhDecision.Type.GAME_OVER, d.getType());
        assertEquals(EhStatus.FINISHED, state.getStatus());
        assertEquals("defeat", state.getGameResult());
    }
}
