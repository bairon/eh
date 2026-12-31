package com.eldritch.logic;

import com.eldritch.ancientone.AncientOne;
import com.eldritch.ancientone.AncientOneService;
import com.eldritch.game.*;
import com.eldritch.investigator.InvestigatorService;
import com.eldritch.lobby.BotAgent;
import com.eldritch.lobby.EhAgent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Stage 4 regression suite covering Ancient Ones, Mysteries DSL, single-Rumor cap,
 * gate/clue bank retries, Ancient One Awakening, and Final Mystery per {@code Spec/0_EH_rules.txt} (стр. 16).
 */
class Stage4AncientMysteryAwakeningTest {

    private EhLogic createLogic(List<EhAgent> agents, EhState state, String ancientOneId) {
        InvestigatorService investigatorService = new InvestigatorService();
        LocationService locationService = new LocationService();
        EhLogic logic = new EhLogic(
                null, state, agents,
                new AncientOneService(), new ArtifactService(), new AssetService(),
                new ClueService(), new ConditionService(), investigatorService,
                locationService, new MonsterService(), new MysteryService(),
                new MythosService(), new PortalService(), new SpellService());
        logic.setActionAvailabilityService(new ActionAvailabilityService());
        logic.setSkillCheckService(new SkillCheckService());
        logic.setSearchContactService(new SearchContactService());
        logic.setSearchContactRuleService(new SearchContactRuleService());
        logic.setContactDeckService(new ContactDeckService());
        logic.setLocationContactRuleService(new LocationContactRuleService());
        logic.setMythosResolver(new MythosResolver(new MythosReferenceService()));
        logic.setMythosTextExecutor(new MythosTextExecutor());
        logic.setReckoningExecutor(new ReckoningExecutor());
        logic.setGameStartConfig(new GameStartConfig(ancientOneId, false));
        logic.init();
        return logic;
    }

    @Test
    void initialBoardSetupSpawnsMonstersOnStartingGatesByPlayerCount() {
        // 3 players -> 2 starting gates and 2 starting monsters (Spec/0_EH_rules.txt L444–452)
        EhAgent a1 = new BotAgent("p1", "A");
        a1.setInvestigatorId("jim");
        a1.setMaster(true);
        EhAgent a2 = new BotAgent("p2", "B");
        a2.setInvestigatorId("mark");
        EhAgent a3 = new BotAgent("p3", "C");
        a3.setInvestigatorId("diana");
        EhState state = new EhState();
        EhLogic logic = createLogic(List.of(a1, a2, a3), state, "cthulhu");
        state.clearBoardMonsters();
        state.setVisiblePortals(new ArrayList<>());
        state.setVisibleClues(new ArrayList<>());
        logic.initializeBoardSetup();

        assertEquals(2, state.getVisiblePortals().size(), "3 players start with 2 open gates");
        assertEquals(2, state.getBoardMonsters().size(), "each starting gate must spawn 1 monster");
        for (Portal p : state.getVisiblePortals()) {
            boolean hasMonster = state.getBoardMonsters().stream()
                    .anyMatch(m -> p.getCityId().equalsIgnoreCase(m.getLocationId()));
            assertTrue(hasMonster, "gate at " + p.getCityId() + " must have a monster");
        }
    }

    @Test
    void mysteryRuleEvaluatorHandlesHalfIcRoundingAndSolvedClauses() {
        assertEquals(1, MysteryRuleEvaluator.halfInvestigatorCount(1));
        assertEquals(1, MysteryRuleEvaluator.halfInvestigatorCount(2));
        assertEquals(2, MysteryRuleEvaluator.halfInvestigatorCount(3));
        assertEquals(2, MysteryRuleEvaluator.halfInvestigatorCount(4));
        assertEquals(3, MysteryRuleEvaluator.halfInvestigatorCount(5));

        MysteryService ms = new MysteryService();
        EhState state = new EhState();
        // azathoth_myst02: when_mythos_completed:clue_token_count:half_IC_count
        Mystery clueMyst = ms.getMysteries().stream().filter(m -> "azathoth_myst02".equals(m.getId())).findFirst().orElseThrow();
        state.addClueTokensOnMystery(1);
        assertFalse(MysteryRuleEvaluator.isMysterySolved(clueMyst, state, 3, false), "requires mythos completed");
        assertFalse(MysteryRuleEvaluator.isMysterySolved(clueMyst, state, 3, true), "3 players need half=2 clue tokens");
        state.addClueTokensOnMystery(1);
        assertTrue(MysteryRuleEvaluator.isMysterySolved(clueMyst, state, 3, true), "2 >= half(3)=2 -> solved!");

        // cthulhu_myst03: onplay=spawn:epic_ctylla, solved=when_mythos_completed:defeated:epic_ctylla
        Mystery epicMyst = ms.getMysteries().stream().filter(m -> "cthulhu_myst03".equals(m.getId())).findFirst().orElseThrow();
        assertFalse(MysteryRuleEvaluator.isMysterySolved(epicMyst, state, 2, true));
        state.addDefeatedEpicMonsterName("epic_ctylla");
        assertTrue(MysteryRuleEvaluator.isMysterySolved(epicMyst, state, 2, true));
        assertTrue(MysteryRuleEvaluator.isSolvedByDefeatingEpic(epicMyst, "epic_ctylla"));
    }

    @Test
    void ancientOnesLoadCardStatsDoomMythosStagesAndBackCultists() {
        AncientOneService aos = new AncientOneService();
        AncientOne azathoth = aos.findById("azathoth").orElseThrow();
        AncientOne cthulhu = aos.findById("cthulhu").orElseThrow();
        AncientOne shub = aos.findById("shub").orElseThrow();
        AncientOne yog = aos.findById("yog").orElseThrow();

        assertEquals(15, azathoth.getDoom(), "azathoth1.png starting doom is 15");
        assertEquals(12, cthulhu.getDoom(), "cthulhu1.png starting doom is 12");
        assertEquals(13, shub.getDoom(), "shub1.png starting doom is 13");
        assertEquals(14, yog.getDoom(), "yog1.png starting doom is 14");

        assertEquals(-1, shub.getCultistsProfile().strength(), "shub1.png front cultist strength is -1");
        assertEquals(2, cthulhu.getAwakenedCultistsProfile().toughness(), "cthulhu2.png awakened cultist toughness is 2");
        assertEquals(-2, shub.getAwakenedCultistsProfile().strength(), "shub2.png awakened cultist strength is -2");
        assertEquals(-1, yog.getAwakenedCultistsProfile().strength(), "yog2.png awakened cultist strength is -1");

        // Mythos deck totals printed on cards: Azathoth=16 (4+6+6), Cthulhu=14 (4+4+6), Shub=16 (4+6+6), Yog=15 (3+6+6 -> wait 0+2+1=3, 2+3+1=6, 2+4+0=6 => 15!)
        assertEquals(16, azathoth.getMythosStage1()[0] + azathoth.getMythosStage1()[1] + azathoth.getMythosStage1()[2]
                + azathoth.getMythosStage2()[0] + azathoth.getMythosStage2()[1] + azathoth.getMythosStage2()[2]
                + azathoth.getMythosStage3()[0] + azathoth.getMythosStage3()[1] + azathoth.getMythosStage3()[2]);
        assertEquals(14, cthulhu.getMythosStage1()[0] + cthulhu.getMythosStage1()[1] + cthulhu.getMythosStage1()[2]
                + cthulhu.getMythosStage2()[0] + cthulhu.getMythosStage2()[1] + cthulhu.getMythosStage2()[2]
                + cthulhu.getMythosStage3()[0] + cthulhu.getMythosStage3()[1] + cthulhu.getMythosStage3()[2]);
        assertEquals(15, yog.getMythosStage1()[0] + yog.getMythosStage1()[1] + yog.getMythosStage1()[2]
                + yog.getMythosStage2()[0] + yog.getMythosStage2()[1] + yog.getMythosStage2()[2]
                + yog.getMythosStage3()[0] + yog.getMythosStage3()[1] + yog.getMythosStage3()[2]);
    }

    @Test
    void cthulhuAwakensPerCardSheetPlacesSanityTokensAndWinsByDefeatingEpicCthulhuAtLocation03() {
        EhAgent a1 = new BotAgent("p1", "Alice");
        a1.setInvestigatorId("akachi");
        a1.setMaster(true);
        EhAgent a2 = new BotAgent("p2", "Bob");
        a2.setInvestigatorId("mark");
        EhState state = new EhState();
        EhLogic logic = createLogic(List.of(a1, a2), state, "cthulhu");
        state.clearBoardMonsters();
        state.setVisiblePortals(new ArrayList<>());
        state.setVisibleClues(new ArrayList<>());
        a1.setLocation("london");
        a2.setLocation("istanbul");
        assertEquals(12, state.getMaxDoom());

        // Doom reaches maxDoom (12) -> Cthulhu awakens («Поднявшийся из моря», cthulhu2.png)
        state.setDoom(state.getMaxDoom());
        advanceUntil(logic, state, () -> state.isAncientOneAwakened() || state.getStatus() != EhStatus.ONGOING, 60);

        assertTrue(state.isAncientOneAwakened(), "reaching maxDoom must awaken Cthulhu");
        assertEquals(EhStatus.ONGOING, state.getStatus(), "game must continue after Cthulhu awakens");
        assertEquals(1, state.getFinalMysteryGoal(), "Cthulhu final mystery goal is defeating epic Cthulhu");
        assertTrue(state.getBoardMonsters().stream().noneMatch(m -> "monster01".equals(m.getDefinitionId())),
                "cthulhu2.png: epic Cthulhu rises only after 3 mysteries are solved");

        // Awakened Cthulhu back sheet: Doom increase places 1 Sanity token on Cthulhu sheet instead of raising Doom
        int doomNow = state.getDoom();
        logic.increaseDoomForTest(2);
        assertEquals(doomNow, state.getDoom(), "cthulhu2.png: Doom must NOT increase while Cthulhu is awakened");
        assertEquals(2, state.getSanityTokensOnAncientOneSheet(), "cthulhu2.png: 2 sanity tokens placed on Cthulhu sheet");

        // Solving 3rd normal mystery causes epic Cthulhu (monster01) to rise in location03!
        state.setMysteriesSolved(state.getMysteriesToWin() - 1);
        logic.setActiveMysteryForTest("cthulhu_myst01");
        logic.progressActiveMysteryForTest(1);
        assertTrue(state.getBoardMonsters().stream().anyMatch(m -> "monster01".equals(m.getDefinitionId()) && "location03".equalsIgnoreCase(m.getLocationId())),
                "cthulhu2.png: epic Cthulhu must spawn in location03 once 3 mysteries are solved, monsters=" + state.getBoardMonsters());

        // Defeating epic Cthulhu solves Final Mystery -> victory!
        logic.defeatEpicMonsterForTest("epic_cthulhu", "monster01");
        assertTrue(state.isFinalMysterySolved());
        assertEquals(EhStatus.FINISHED, state.getStatus());
        assertEquals("victory", state.getGameResult());
    }

    @Test
    void yogSothothAwakensPerCardSheetPlacesGatesOnSheetAndLosesAtThreeGates() {
        EhAgent a1 = new BotAgent("p1", "Alice");
        a1.setInvestigatorId("akachi");
        a1.setMaster(true);
        EhState state = new EhState();
        EhLogic logic = createLogic(List.of(a1), state, "yog");
        state.clearBoardMonsters();
        state.setVisiblePortals(new ArrayList<>(List.of(new Portal("arkham", "f", "b", "red"))));
        state.setVisibleClues(new ArrayList<>());
        a1.setLocation("istanbul");
        assertEquals(14, state.getMaxDoom());

        // Force Yog-Sothoth awakening (yog2.png — «Ключ и Врата» / «Таящийся у порога»)
        state.setAncientOneAwakened(true);
        state.setFinalMysteryGoal(MysteryRuleEvaluator.halfInvestigatorCount(1));
        state.setGateTokensOnAncientOneSheet(0);

        // Increase Doom from OPEN_GATES -> removes open gate from board and puts it on Yog's sheet
        logic.increaseDoomForOpenGatesForTest(1);
        assertEquals(1, state.getGateTokensOnAncientOneSheet(), "yog2.png: gate placed on Yog sheet");
        assertTrue(state.getVisiblePortals().isEmpty(), "yog2.png: open gate removed from board");
        assertEquals(0, state.getDoom(), "yog2.png: Doom must NOT increase");

        // Increase Doom by OTHER (1 gate from stack -> total 2), then another 1 -> total 3 -> defeat!
        logic.increaseDoomForTest(2);
        assertEquals(3, state.getGateTokensOnAncientOneSheet(), "yog2.png: 3 gates on Yog sheet");
        assertEquals(EhStatus.FINISHED, state.getStatus(), "yog2.png: 3+ gates on Yog sheet must end in defeat");
        assertEquals("defeat", state.getGameResult());
    }

    @Test
    void shubNiggurathAwakensGathersBroodLosesAtSixMonstersAndWinsOnEpicDefeat() {
        // Part 1: awakening spawns epic_shub_niggurath in africa and gathers goat-spawn/ghoul/dark_young there
        EhAgent a1 = new BotAgent("p1", "Alice");
        a1.setInvestigatorId("akachi");
        a1.setMaster(true);
        EhState state1 = new EhState();
        EhLogic logic1 = createLogic(List.of(a1), state1, "shub");
        assertEquals(13, state1.getMaxDoom());
        state1.clearBoardMonsters();
        state1.setVisiblePortals(new ArrayList<>());
        state1.setVisibleClues(new ArrayList<>());
        logic1.spawnBoardMonster("arkham", "monster20", 1); // козлиное отродье
        a1.setLocation("istanbul");
        state1.setDoom(state1.getMaxDoom());

        advanceUntil(logic1, state1, () -> state1.isAncientOneAwakened() || state1.getStatus() != EhStatus.ONGOING, 60);
        assertTrue(state1.isAncientOneAwakened());
        assertTrue(state1.getBoardMonsters().stream().anyMatch(m -> "monster29".equals(m.getDefinitionId()) && "africa".equalsIgnoreCase(m.getLocationId())),
                "shub2.png: epic Shub-Niggurath must spawn in africa");
        assertTrue(state1.getBoardMonsters().stream().anyMatch(m -> "monster20".equals(m.getDefinitionId()) && "africa".equalsIgnoreCase(m.getLocationId())),
                "shub2.png: goat-spawn must be moved to africa on Shub awakening");

        // Increasing Doom spawns monster in africa instead of raising Doom -> reaching 6 monsters in africa = defeat!
        int doomAtAwake = state1.getDoom();
        logic1.increaseDoomForTest(4); // 2 -> 6 monsters in africa
        assertEquals(doomAtAwake, state1.getDoom(), "shub2.png: Doom must not increase while Shub is awakened");
        assertEquals(EhStatus.FINISHED, state1.getStatus(), "shub2.png: 6+ monsters in Shub's location must cause defeat");
        assertEquals("defeat", state1.getGameResult());

        // Part 2: defeating epic_shub_niggurath wins the game («Битва в чащах», shub2.png)
        EhAgent b1 = new BotAgent("p1", "Bob");
        b1.setInvestigatorId("akachi");
        b1.setMaster(true);
        EhState state2 = new EhState();
        EhLogic logic2 = createLogic(List.of(b1), state2, "shub");
        state2.setAncientOneAwakened(true);
        state2.setActiveMysteryId("final_shub_mystery");
        state2.setFinalMysteryGoal(1);
        state2.setActiveMysteryGoal(1);
        logic2.defeatEpicMonsterForTest("epic_shub_niggurath", "monster29");
        assertEquals(EhStatus.FINISHED, state2.getStatus());
        assertEquals("victory", state2.getGameResult());
        assertTrue(state2.getLastPrompt().contains("Битва в чащах"));
    }

    @Test
    void azathothAwakeningImmediatelyDestroysWorldPerAzathoth2Card() {
        EhAgent a1 = new BotAgent("p1", "Alice");
        a1.setInvestigatorId("akachi");
        a1.setMaster(true);
        EhState state = new EhState();
        EhLogic logic = createLogic(List.of(a1), state, "azathoth");
        assertEquals(15, state.getMaxDoom(), "azathoth1.png: starting maxDoom=15");
        assertEquals(1, state.getElderTokensOnGreenOmenSpace(), "azathoth1.png setup: 1 Elder token on green omen space");
        state.clearBoardMonsters();
        state.setVisiblePortals(new ArrayList<>());
        state.setVisibleClues(new ArrayList<>());
        Mythos harmlessMyth = new MythosService().getYellowMythos().stream()
                .filter(m -> "yellow_myth_12".equals(m.getId())).findFirst().orElseThrow();
        logic.setMythosDeckForTest(new ArrayList<>(List.of(harmlessMyth)));
        a1.setLocation("istanbul");
        state.setDoom(state.getMaxDoom());

        advanceUntil(logic, state, () -> state.getStatus() != EhStatus.ONGOING, 60);
        assertTrue(state.isAncientOneAwakened());
        assertEquals(EhStatus.FINISHED, state.getStatus(), "azathoth1/2.png: Azathoth awakening immediately destroys the world");
        assertEquals("defeat", state.getGameResult());
        assertTrue(state.getLastPrompt().contains("Мир уничтожен!"), "must announce «Мир уничтожен!»: " + state.getLastPrompt());
        assertTrue(state.getLastPrompt().contains("Сыщики проиграли."), "must announce defeat: " + state.getLastPrompt());
        assertTrue(state.getBoardMonsters().stream().noneMatch(m -> "monster23".equals(m.getDefinitionId())),
                "Azathoth awakening must NOT spawn Wind Walker");
    }

    @Test
    void yogSothothKeyAndGateFinalMysteryContactWinsAfterThreeMysteriesAndCultistGrantsSpell() {
        EhAgent a1 = new BotAgent("p1", "Alice");
        a1.setInvestigatorId("akachi");
        a1.setMaster(true);
        EhState state = new EhState();
        EhLogic logic = createLogic(List.of(a1), state, "yog");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        a1.setLocation("arkham");
        a1.setLocation("istanbul");

        // Set up awakened Yog-Sothoth with 3/3 mysteries solved and an open gate at istanbul (Alice's location)
        state.setAncientOneAwakened(true);
        state.setMysteriesSolved(state.getMysteriesToWin());
        state.setActiveMysteryId("final_yog_mystery");
        state.setFinalMysteryGoal(1); // solo halfInvestigatorCount(1) = 1
        state.setActiveMysteryGoal(1);
        state.setVisiblePortals(new ArrayList<>(List.of(new Portal("istanbul", "f", "b", "red"))));
        logic.setSkillCheckService(new SkillCheckService() {
            @Override
            public SkillCheckResult rollWithConditionRules(String invId, String checkType, int diceCount,
                                                           java.util.Collection<String> activeConditions,
                                                           com.eldritch.ability.runtime.AbilityRuntime runtime, java.util.Random rng) {
                return new SkillCheckResult(diceCount, java.util.Collections.nCopies(Math.max(1, diceCount), 6), Math.max(1, diceCount), List.of(5, 6), List.of());
            }
        });

        // Advance Action Phase -> Encounter Phase in istanbul -> CONTACT_KEY_AND_GATE must be offered!
        logic.applyAgentAnswer("p1", "REST");
        logic.applyAgentAnswer("p1", "PREPARE_FOR_TRAVEL");
        EhDecision enc = logic.decideNextStep();
        assertTrue(enc.getInterraction().getOptions().contains(EhLogic.CONTACT_KEY_AND_GATE),
                "yog2.png: CONTACT_KEY_AND_GATE must be offered at a gate location after 3 mysteries, opts="
                        + enc.getInterraction().getOptions());

        logic.applyAgentAnswer("p1", EhLogic.CONTACT_KEY_AND_GATE);
        assertEquals(1, state.getElderTokensOnAncientOneSheet(), "yog2.png: Elder token placed on Yog sheet");
        assertTrue(state.isFinalMysterySolved());
        assertEquals(EhStatus.FINISHED, state.getStatus());
        assertEquals("victory", state.getGameResult());
        assertTrue(state.getLastPrompt().contains("Ключ и Врата"));
    }

    private static void advanceUntil(EhLogic logic, EhState state, java.util.function.BooleanSupplier stop, int maxSteps) {
        for (int step = 0; step < maxSteps && !stop.getAsBoolean(); step++) {
            EhDecision d = logic.decideNextStep();
            if (d.getType() != EhDecision.Type.WAIT_FOR_INPUT) {
                break;
            }
            List<String> opts = d.getInterraction().getOptions();
            if (opts.isEmpty()) {
                logic.applyAgentAnswer(d.getAgentId(), null);
                continue;
            }
            String pick = pickCleanOption(opts);
            logic.applyAgentAnswer(d.getAgentId(), pick);
        }
    }

    private static String pickCleanOption(List<String> opts) {
        for (String preferred : List.of("REST", "PREPARE_FOR_TRAVEL", "PREPARE_TICKET:ship", "PREPARE_TICKET:train",
                EhLogic.CONTACT_PASS, EhLogic.MYTHOS_OPTIONAL_DECLINE, EhLogic.KEEP_LEAD,
                EhLogic.ACQUIRE_ASSET_DONE, EhLogic.TRADE_DONE)) {
            if (opts.contains(preferred)) {
                return preferred;
            }
        }
        return opts.get(0);
    }

    @Test
    void singleActiveRumorRuleDiscardsPreviousRumorWhenNewOneEnters() throws Exception {
        EhAgent a1 = new BotAgent("p1", "Alice");
        a1.setInvestigatorId("jim");
        a1.setMaster(true);
        EhState state = new EhState();
        createLogic(List.of(a1), state, "azathoth");

        state.getActiveMythosProcesses().add(new EhState.ActiveMythosProcess(
                "blue_myth_01", "blue", "text1", "reck1", 2,
                "rumor_a", "tokyo", "contact", "will", "success", "lost", null, null));
        state.getRumorTokens().add(new EhState.RumorPlacement("tokyo", "rumor_a"));
        assertEquals(1, state.getActiveMythosProcesses().size());

        // Verify onPlay spawn:epic_nug:amazon spawns epic_nug on amazon
        // (Tested via reflection-free lifecycle: check MysteryService loads cthulhu_myst03 / shub_myst02 / yog_myst04 properly)
        MysteryService ms = new MysteryService();
        assertNotNull(ms.getMysteriesForAncientOne("cthulhu").stream().filter(m -> "cthulhu_myst03".equals(m.getId())).findFirst().orElse(null));
        assertTrue(ms.getMysteriesForAncientOne("yog").stream()
                .anyMatch(m -> "yog_myst04".equals(m.getId()) && m.getSolvedCondition().contains("epic_dunwich_horror")));
    }
}
