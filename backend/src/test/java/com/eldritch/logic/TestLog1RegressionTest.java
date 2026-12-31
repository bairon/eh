package com.eldritch.logic;

import com.eldritch.ability.runtime.AbilityRuntime;
import com.eldritch.ancientone.AncientOneService;
import com.eldritch.game.*;
import com.eldritch.investigator.AgentInvestigatorLocationService;
import com.eldritch.investigator.InvestigatorService;
import com.eldritch.lobby.BotAgent;
import com.eldritch.lobby.EhAgent;
import com.eldritch.logic.player.GamePlayer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Регрессионные тесты по логу ручной партии {@code test/test-log1.txt}:
 * дублирование стартовых улик, мгновенное авто-решение azathoth_myst04, сырой ключ
 * interaction.encounter.phaseStarted, сокрытие итогов контакта, защита эпических монстров
 * в green_myth_11, замена побеждённого сыщика в соло до пробуждения Древнего и понятный
 * русский вывод.
 */
class TestLog1RegressionTest {

    private EhLogic createSoloAkachi(EhState state, String ancientOneId) {
        EhAgent a1 = new BotAgent("human-1", "Human");
        a1.setInvestigatorId("akachi");
        a1.setMaster(true);
        InvestigatorService investigatorService = new InvestigatorService();
        LocationService locationService = new LocationService();
        new AgentInvestigatorLocationService(investigatorService, locationService).applyStartingLocationFromInvestigator(a1);
        EhLogic logic = new EhLogic(
                null, state, List.of(a1),
                new AncientOneService(), new ArtifactService(), new AssetService(),
                new ClueService(), new ConditionService(), investigatorService,
                locationService, new MonsterService(), new MysteryService(),
                new MythosService(), new PortalService(), new SpellService());
        logic.setActionAvailabilityService(new ActionAvailabilityService());
        logic.setSkillCheckService(alwaysSixesSkillCheck());
        logic.setSearchContactService(new SearchContactService());
        logic.setSearchContactRuleService(new SearchContactRuleService());
        logic.setContactDeckService(new ContactDeckService());
        logic.setLocationContactRuleService(new LocationContactRuleService());
        logic.setCombatEncounterService(new CombatEncounterService(new MonsterService(), investigatorService, null, null, alwaysSixesSkillCheck()));
        logic.setMythosResolver(new MythosResolver(new MythosReferenceService()));
        logic.setMythosTextExecutor(new MythosTextExecutor());
        logic.setReckoningExecutor(new ReckoningExecutor());
        logic.setGameStartConfig(new GameStartConfig(ancientOneId, false));
        logic.init();
        return logic;
    }

    private static SkillCheckService alwaysSixesSkillCheck() {
        return new SkillCheckService() {
            @Override
            public SkillCheckResult rollWithConditionRules(String invId, String checkType, int diceCount,
                                                           java.util.Collection<String> activeConditions,
                                                           AbilityRuntime runtime, Random rng) {
                List<Integer> rolls = new ArrayList<>(Collections.nCopies(Math.max(1, diceCount), 6));
                return new SkillCheckResult(rolls.size(), rolls, rolls.size(), List.of(5, 6), List.of());
            }
        };
    }

    private static void enterEncounterPhaseSolo(EhLogic logic) {
        enterEncounterPhaseSolo(logic, null);
    }

    private static void enterEncounterPhaseSolo(EhLogic logic, String encounterLocationOverride) {
        // Run Action Phase in a city (istanbul) so PREPARE_FOR_TRAVEL is always legal, then optionally place agent for Encounter Phase.
        setSoloAgentLocation(logic, "istanbul");
        logic.setContactDeckService(new ContactDeckService() {
            @Override
            public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
                if ("europe".equals(deckKey)) {
                    return new ContactDraw("europe", "contact03", "assets/contact/europe/contact03.png");
                }
                return super.drawFromDeckKey(deckKey, rng);
            }
        });
        logic.decideNextStep();
        logic.applyAgentAnswer("human-1", "REST");
        logic.decideNextStep();
        logic.applyAgentAnswer("human-1", "PREPARE_FOR_TRAVEL");
        logic.applyAgentAnswer("human-1", "PREPARE_TICKET:ship");
        if (encounterLocationOverride != null && !encounterLocationOverride.isBlank()) {
            setSoloAgentLocation(logic, encounterLocationOverride);
        }
        logic.decideNextStep();
    }

    private static Mythos mythosCardById(String id) {
        MythosService ms = new MythosService();
        for (Mythos m : ms.getGreenMythos()) {
            if (id.equals(m.getId())) return m;
        }
        for (Mythos m : ms.getYellowMythos()) {
            if (id.equals(m.getId())) return m;
        }
        for (Mythos m : ms.getBlueMythos()) {
            if (id.equals(m.getId())) return m;
        }
        throw new IllegalArgumentException("Unknown mythos card: " + id);
    }

    @Test
    void startingClueIsNotDuplicatedOnBoardAndPickingUpClueIncreasesHandCount() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        EhDecision first = logic.decideNextStep();
        assertEquals(1, state.getInvestigators().size());

        // Akachi starts with clue15 in hand -> board must NOT spawn clue15!
        assertFalse(state.getVisibleClues().stream().anyMatch(c -> "clue15".equals(c.getId())),
                "starting clue15 in Akachi's hand must not also be placed on the board");

        // Place a different clue (clue01) at Akachi's starting location (location15) and research it -> hand clues must become 2
        String startLoc = String.valueOf(first.getInterraction().getContext().get("currentLocation"));
        state.setVisibleClues(new ArrayList<>(List.of(new Clue("clue01", startLoc, "", ""))));
        state.clearBoardMonsters();
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_12"))));

        logic.applyAgentAnswer("human-1", "REST");
        logic.applyAgentAnswer("human-1", "PREPARE_FOR_TRAVEL");
        EhDecision enc = logic.decideNextStep();
        assertTrue(enc.getInterraction().getOptions().contains(EhLogic.CONTACT_RESEARCH_CLUE));

        logic.setSearchContactService(new SearchContactService() {
            @Override
            public SearchContactDraw drawRandom(String deckFolder, Random rng) {
                return new SearchContactDraw("azathoth", "contact02", "assets/contact/search/azathoth/contact02.png");
            }
        });
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_RESEARCH_CLUE);

        // Verify Akachi now has 2 clues in hand (clue15 + clue01)!
        EhDecision next = logic.decideNextStep();
        @SuppressWarnings("unchecked")
        Map<String, Object> sheet = (Map<String, Object>) next.getInterraction().getContext().get(Interraction.CTX_INVESTIGATOR_CONSOLE);
        @SuppressWarnings("unchecked")
        List<String> clues = (List<String>) sheet.get("clues");
        assertEquals(2, clues.size(),
                "successful search contact must add a clue to hand even if starting clue was present, actual=" + clues
                        + " prompt=" + state.getLastPrompt() + " log=" + state.getGameLog());
    }

    @Test
    void azathothMyst04PlacesElderTokensOnBoardInsteadOfAutoSolvingInRoundOne() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");

        MysteryService ms = new MysteryService();
        Mystery myst04 = ms.getMysteries().stream()
                .filter(m -> "azathoth_myst04".equals(m.getId()))
                .findFirst().orElseThrow();

        // Force azathoth_myst04 as active mystery and run its onplay (spawn_elder_tokens_random:half_IC_count)
        logic.setActiveMysteryForTest(myst04.getId());
        logic.applyCurrentMysteryOnPlayForTest();

        assertEquals(0, state.getElderTokensOnCurrentMystery(),
                "azathoth_myst04 onplay must place Elder tokens on random board locations, NOT directly onto the mystery card");
        assertEquals(1, state.getMysteryTokenLocations().size(),
                "for 1 investigator, azathoth_myst04 must spawn 1 Elder token on a random board location");
        assertEquals(1, state.getActiveMysteryGoal(),
                "for 1 investigator, activeMysteryGoal must be halfInvestigatorCount(1) = 1, not 2");
        assertEquals(0, state.getActiveMysteryProgress());

        // Completing Mythos in Round 1 must NOT auto-solve azathoth_myst04!
        logic.applyAgentAnswer("human-1", "REST");
        logic.applyAgentAnswer("human-1", "PREPARE_FOR_TRAVEL");
        EhDecision enc = logic.decideNextStep();
        assertEquals("azathoth_myst04", state.getActiveMysteryId(), "mystery must still be azathoth_myst04 before Mythos");

        // Decline any optional mythos choice if paused
        logic.applyAgentAnswer(enc.getAgentId(), EhLogic.CONTACT_PASS);
        if (state.getCurrentPhase().equals("MYTHOS")) {
            EhDecision md = logic.decideNextStep();
            if (md.getInterraction().getOptions().contains(EhLogic.CANCEL)) {
                logic.applyAgentAnswer(md.getAgentId(), EhLogic.CANCEL);
            } else if (!md.getInterraction().getOptions().isEmpty()) {
                logic.applyAgentAnswer(md.getAgentId(), md.getInterraction().getOptions().get(0));
            }
        }
        assertEquals("azathoth_myst04", state.getActiveMysteryId(),
                "azathoth_myst04 must NOT auto-solve in Round 1 without player action! log=" + state.getGameLog());
        assertEquals(0, state.getMysteriesSolved());
    }

    @Test
    void prepareForTravelLocalizesPhaseStartedAndPreservesTicketMessage() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();

        // Akachi starts in location15 (ship-only city)
        logic.applyAgentAnswer("human-1", "REST");
        logic.applyAgentAnswer("human-1", "PREPARE_FOR_TRAVEL");

        assertFalse(state.getLastPrompt().contains("interaction.encounter.phaseStarted"),
                "raw i18n key must never leak into lastPrompt: " + state.getLastPrompt());
        assertTrue(state.getLastPrompt().contains("билет на корабль"),
                "PREPARE_FOR_TRAVEL outcome must be preserved when transitioning to Encounter Phase: " + state.getLastPrompt());
        assertNotNull(state.getLastOutcome());
        assertTrue(state.getLastOutcome().contains("билет на корабль"));
    }

    @Test
    void locationContactResultIsPreservedInContextAndMythosPromptIncludesCardEffect() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>()); // force CONTACT_LOCATION
        // Put green_myth_11 on top of Mythos deck so Round 1 Mythos pauses with PICK_MONSTER
        logic.setMythosDeckForTest(new ArrayList<>(List.of(
                mythosCardById("green_myth_11"),
                mythosCardById("yellow_myth_13")
        )));
        logic.spawnBoardMonster("sydney", "monster32", 1);

        logic.applyAgentAnswer("human-1", "REST");
        logic.applyAgentAnswer("human-1", "PREPARE_FOR_TRAVEL");
        EhDecision mythosChoice = drainUntilPhase(logic, "mythos_choice");
        assertEquals("mythos_choice", mythosChoice.getInterraction().getContext().get("phase"));
        String lastOutcome = String.valueOf(mythosChoice.getInterraction().getContext().get("lastOutcome"));
        assertFalse(lastOutcome.isBlank(), "location contact outcome must be preserved in lastOutcome");
        assertTrue(mythosChoice.getInterraction().getContext().get("mythosCardEffect").toString().contains("стойкость"),
                "mythosCardEffect must be provided to console");
        assertTrue(state.getLastPrompt().contains("Реки крови"),
                "lastPrompt for mythos choice must include Russian card title: " + state.getLastPrompt());
    }

    @Test
    void mythosPickMonsterProtectsEpicMonstersAndAllowsSoloReplacementBeforeAwakening() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisiblePortals(new ArrayList<>());
        state.setVisibleClues(new ArrayList<>());
        state.setDoom(2); // Azathoth has NOT awakened yet!

        // Place Akachi in istanbul (clear), Epic monster (monster01 Cthulhu) in arkham, normal monster (monster34, toughness 5) in sydney
        setSoloAgentLocation(logic, "istanbul");
        logic.spawnBoardMonster("arkham", "monster01", 1); // Epic!
        logic.spawnBoardMonster("sydney", "monster34", 1); // Normal, toughness 5
        assertEquals(2, state.getBoardMonsters().size());

        logic.setMythosDeckForTest(new ArrayList<>(List.of(
                mythosCardById("green_myth_11"),
                mythosCardById("yellow_myth_13")
        )));

        EhDecision act1 = logic.decideNextStep();
        assertTrue(act1.getInterraction().getOptions().contains("REST"));
        logic.applyAgentAnswer("human-1", "REST");
        logic.applyAgentAnswer("human-1", "PREPARE_FOR_TRAVEL");
        EhDecision pickMonsterDecision = drainUntilPhase(logic, "mythos_choice");
        List<String> opts = pickMonsterDecision.getInterraction().getOptions();
        assertEquals("mythos_choice", pickMonsterDecision.getInterraction().getContext().get("phase"));
        assertTrue(opts.contains("MYTHOS_PICK_MONSTER:monster34@sydney#1"), "normal monster should be offered: " + opts);
        assertFalse(opts.contains("MYTHOS_PICK_MONSTER:monster01@arkham#0"),
                "Epic monster MUST NOT be offered for discard in green_myth_11! opts=" + opts);

        // Verify Russian label warns about toughness=5 and HP loss
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> labels = (List<Map<String, Object>>) pickMonsterDecision.getInterraction().getContext().get("mythosOptionLabels");
        assertTrue(labels.stream().anyMatch(m -> m.get("label").toString().contains("стойкость 5")
                        && m.get("label").toString().contains("потеряете 5 здоровья")),
                "label must clearly warn about toughness 5 and health loss: " + labels);

        // Attempt to discard Epic monster directly -> must be rejected!
        logic.applyAgentAnswer("human-1", "MYTHOS_PICK_MONSTER:monster01@arkham#0");
        assertEquals(EhStatus.ONGOING, state.getStatus());
        assertTrue(state.getBoardMonsters().stream().anyMatch(m -> "monster01".equals(m.getDefinitionId())),
                "Epic monster must remain on board after rejected discard");

        // Now pick monster34 (toughness 5) -> Akachi drops from 5/5 to 0/5 HP (defeated!).
        // Since Azathoth has NOT awakened and free investigators exist, game MUST NOT end immediately!
        logic.applyAgentAnswer("human-1", "MYTHOS_PICK_MONSTER:monster34@sydney#1");
        assertEquals(EhStatus.ONGOING, state.getStatus(),
                "solo defeat before Ancient One Awakening must allow investigator replacement at end of Mythos, not instant defeat! prompt="
                        + state.getLastPrompt());

        EhDecision replaceDecision = logic.decideNextStep();
        assertEquals("replace_investigator", replaceDecision.getInterraction().getContext().get("phase"),
                "defeated solo player must be prompted to choose a replacement investigator, actual phase="
                        + replaceDecision.getInterraction().getContext().get("phase") + " opts="
                        + replaceDecision.getInterraction().getOptions());
        assertTrue(replaceDecision.getInterraction().getOptions().stream()
                .anyMatch(o -> o.startsWith(EhLogic.REPLACE_INVESTIGATOR_PREFIX)));

        // Pick a new investigator (e.g. mark) and verify game continues into Round 3 with clear log!
        String pickMark = EhLogic.REPLACE_INVESTIGATOR_PREFIX + "mark";
        assertTrue(replaceDecision.getInterraction().getOptions().contains(pickMark));
        logic.applyAgentAnswer("human-1", pickMark);

        assertEquals(EhStatus.ONGOING, state.getStatus());
        assertEquals("ACTIONS", state.getCurrentPhase());
        assertTrue(state.getGameLog().stream().anyMatch(l -> l.contains("побеждён") || l.contains("замен")),
                "game log must record defeat and replacement: " + state.getGameLog());
        assertTrue(state.getGameLog().stream().anyMatch(l -> l.contains("Марк Харриган") || l.contains("mark")),
                "game log must record replacement investigator: " + state.getGameLog());
    }

    @Test
    void acquireAssetDiscardReportsDiscardedAssetNameAndReserveDetailsInRussian() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());

        // Make sure asset31 is in reserve
        state.setReserveAssetIds(new ArrayList<>(List.of("asset31", "asset39", "asset23", "asset35")));
        EhDecision act = logic.decideNextStep();
        assertTrue(act.getInterraction().getOptions().contains("ACQUIRE_ASSET"), "opts=" + act.getInterraction().getOptions());
        logic.applyAgentAnswer("human-1", "ACQUIRE_ASSET");

        EhDecision acquireDecision = logic.decideNextStep();
        assertEquals("acquire_asset", acquireDecision.getInterraction().getContext().get("phase"));
        assertNotNull(acquireDecision.getInterraction().getContext().get("reserveDetails"));
        assertNotNull(acquireDecision.getInterraction().getContext().get("acquireOptionLabels"));

        logic.applyAgentAnswer("human-1", "ACQUIRE_DISCARD:asset31");
        assertTrue(state.getLastPrompt().contains("Кинжал душ") && state.getLastPrompt().contains("asset31"),
                "discarding asset31 must report its Russian name and id, actual=" + state.getLastPrompt());
        assertFalse(state.getLastPrompt().contains("without buying a card"),
                "prompt must be clear and Russian, not 'without buying a card'");
    }

    @Test
    void mysteryTokenContactSpendsCluesAndSolvesAzathothMyst04WithVisibleRussianAnnouncement() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "location16"); // city directly connected to tunguska

        Mystery myst04 = new MysteryService().getMysteries().stream()
                .filter(m -> "azathoth_myst04".equals(m.getId()))
                .findFirst().orElseThrow();
        logic.setActiveMysteryForTest(myst04.getId());
        state.setMysteryTokenLocations(new ArrayList<>(List.of("tunguska")));

        // Give Akachi 2 clues and deterministic harmless Mythos card so green_myth_17 doesn't grant a clue back
        getSoloAgent(logic).getClues().clear();
        getSoloAgent(logic).getClues().add("clue01");
        getSoloAgent(logic).getClues().add("clue02");
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));

        logic.decideNextStep();
        logic.applyAgentAnswer("human-1", "REST");
        logic.applyAgentAnswer("human-1", "MOVE");
        logic.applyAgentAnswer("human-1", "tunguska");
        EhDecision enc = logic.decideNextStep();
        assertTrue(enc.getInterraction().getOptions().contains(EhLogic.CONTACT_MYSTERY),
                "standing on mystery Elder token space must offer CONTACT_MYSTERY, opts=" + enc.getInterraction().getOptions());

        logic.applyAgentAnswer(enc.getAgentId(), EhLogic.CONTACT_MYSTERY);
        assertEquals(0, getSoloAgent(logic).getClues().size(),
                "must spend 2 clues for azathoth_myst04, actual=" + getSoloAgent(logic).getClues()
                        + " prompt=" + state.getLastPrompt() + " log=" + state.getGameLog());
        assertTrue(state.getGameLog().stream().anyMatch(l -> l.contains("перенесён на карту тайны")),
                "mystery contact must log moving Elder token onto the mystery card: " + state.getGameLog());

        // In solo mode, completing CONTACT_MYSTERY immediately runs Mythos -> azathoth_myst04 is solved & announced in Russian!
        drainUntilNextRoundOrFinish(logic, state);
        assertTrue(state.getMysteriesSolved() >= 1, "azathoth_myst04 must be solved after Mythos, log=" + state.getGameLog());
        assertNotEquals("azathoth_myst04", state.getActiveMysteryId(), "next mystery must become active");
        assertTrue(state.getGameLog().stream().anyMatch(l -> l.contains("Тайна разгадана") && l.contains("Истинное имя")),
                "solving mystery must log visible Russian announcement: " + state.getGameLog());
    }

    @Test
    void awakenedAncientOneSoloDefeatEndsImmediatelyWithRussianCause() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setAncientOneAwakened(true); // Ancient One HAS awakened!
        setSoloAgentLocation(logic, "istanbul");
        logic.spawnBoardMonster("sydney", "monster34", 1); // instanceId=monster34@sydney#0, toughness 5

        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("green_myth_11"))));
        logic.decideNextStep();
        logic.applyAgentAnswer("human-1", "REST");
        logic.applyAgentAnswer("human-1", "PREPARE_FOR_TRAVEL");

        // Drain any location-contact follow-up choices deterministically until Mythos choice arrives
        EhDecision mythosPick = null;
        for (int i = 0; i < 10; i++) {
            EhDecision d = logic.decideNextStep();
            if ("mythos_choice".equals(d.getInterraction().getContext().get("phase"))) {
                mythosPick = d;
                break;
            }
            List<String> opts = d.getInterraction().getOptions();
            String pick = opts.contains(EhLogic.CONTACT_PASS) ? EhLogic.CONTACT_PASS
                    : (opts.contains(EhLogic.CONTACT_LOCATION) ? EhLogic.CONTACT_LOCATION : opts.get(0));
            logic.applyAgentAnswer(d.getAgentId(), pick);
        }
        assertNotNull(mythosPick, "must reach green_myth_11 PICK_MONSTER prompt");

        String monsterOpt = mythosPick.getInterraction().getOptions().stream()
                .filter(o -> o.startsWith(EhLogic.MYTHOS_PICK_MONSTER_PREFIX))
                .findFirst().orElseThrow();
        logic.applyAgentAnswer("human-1", monsterOpt);
        assertEquals(EhStatus.FINISHED, state.getStatus(), "after Ancient One awakens, solo defeat must end the game immediately");
        assertEquals("defeat", state.getGameResult());
        assertTrue(state.getLastPrompt().contains("выбыли из игры после Пробуждения Древнего"),
                "defeat prompt must explain why in Russian, actual=" + state.getLastPrompt());
        assertTrue(state.getLastPrompt().contains("здоровье 0"),
                "defeat prompt must preserve exact cause of death, actual=" + state.getLastPrompt());
    }

    private static EhDecision drainUntilPhase(EhLogic logic, String targetPhase) {
        for (int i = 0; i < 12 && logic.inProgress(); i++) {
            EhDecision d = logic.decideNextStep();
            if (d.getType() != EhDecision.Type.WAIT_FOR_INPUT) {
                break;
            }
            if (targetPhase.equals(d.getInterraction().getContext().get("phase"))) {
                return d;
            }
            List<String> opts = d.getInterraction().getOptions();
            String pick = opts.contains(EhLogic.CONTACT_PASS) ? EhLogic.CONTACT_PASS
                    : (opts.contains(EhLogic.CONTACT_LOCATION) ? EhLogic.CONTACT_LOCATION
                    : (opts.contains(EhLogic.CONTACT_RESEARCH_CLUE) ? EhLogic.CONTACT_RESEARCH_CLUE
                    : (opts.contains(EhLogic.CANCEL) ? EhLogic.CANCEL : opts.get(0))));
            logic.applyAgentAnswer(d.getAgentId(), pick);
        }
        fail("Expected to reach phase " + targetPhase);
        return null;
    }

    private static EhDecision drainUntilNextRoundOrFinish(EhLogic logic, EhState state) {
        EhDecision last = null;
        for (int i = 0; i < 10 && logic.inProgress(); i++) {
            last = logic.decideNextStep();
            if (last.getType() != EhDecision.Type.WAIT_FOR_INPUT) {
                break;
            }
            String phase = String.valueOf(last.getInterraction().getContext().get("phase"));
            if ("action".equals(phase)) {
                return last;
            }
            List<String> opts = last.getInterraction().getOptions();
            String pick = opts.contains(EhLogic.CANCEL) ? EhLogic.CANCEL
                    : (opts.contains(EhLogic.MYTHOS_OPTIONAL_DECLINE) ? EhLogic.MYTHOS_OPTIONAL_DECLINE
                    : (opts.contains(EhLogic.KEEP_LEAD) ? EhLogic.KEEP_LEAD : opts.get(0)));
            logic.applyAgentAnswer(last.getAgentId(), pick);
        }
        return last;
    }

    private static EhAgent getSoloAgent(EhLogic logic) {
        try {
            var f = EhLogic.class.getDeclaredField("agents");
            f.setAccessible(true);
            @SuppressWarnings("unchecked")
            List<EhAgent> list = (List<EhAgent>) f.get(logic);
            return list.get(0);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static void setSoloAgentLocation(EhLogic logic, String loc) {
        getSoloAgent(logic).setLocation(loc);
    }

    private static SkillCheckService alwaysOnesSkillCheck() {
        return new SkillCheckService() {
            @Override
            public SkillCheckResult rollWithConditionRules(String invId, String checkType, int diceCount,
                                                           java.util.Collection<String> activeConditions,
                                                           AbilityRuntime runtime, Random rng) {
                List<Integer> rolls = new ArrayList<>(Collections.nCopies(Math.max(1, diceCount), 1));
                return new SkillCheckResult(rolls.size(), rolls, 0, List.of(5, 6), List.of());
            }
        };
    }

    // --- Playtest-2 (test/test-log1.txt) regression tests ---

    @Test
    void artifactForClueOnCommonContact05WildGrantsArtifactWithoutDarkPactAndUsesGenericOfferIds() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));
        // Akachi starts in location15, directly connected to location10 (wild space)
        logic.setContactDeckService(new ContactDeckService() {
            @Override
            public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
                return new ContactDraw("common", "contact05", "assets/contact/common/contact05.png");
            }
        });

        EhDecision act = logic.decideNextStep();
        assertEquals("action", act.getInterraction().getContext().get("phase"));
        int assetsBefore = getSoloAgent(logic).getAssets().size();
        int cluesBefore = getSoloAgent(logic).getClues().size();
        assertEquals(1, cluesBefore);

        // Move from location15 -> location10 (wild) + REST, exactly as in Playtest-2
        logic.applyAgentAnswer("human-1", "REST");
        logic.applyAgentAnswer("human-1", "MOVE");
        logic.applyAgentAnswer("human-1", "location10");
        EhDecision afterMove = logic.decideNextStep();
        if ("move_destination".equals(afterMove.getInterraction().getContext().get("phase"))) {
            // Complete move at location10 (do not continue along free uncharted leg)
            logic.applyAgentAnswer("human-1", EhLogic.CANCEL);
        }
        assertEquals("location10", getSoloAgent(logic).getLocation());
        EhDecision enc = logic.decideNextStep();
        assertEquals("encounter", enc.getInterraction().getContext().get("phase"));
        assertTrue(enc.getInterraction().getOptions().contains(EhLogic.CONTACT_LOCATION));
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);
        EhDecision offerDecision = logic.decideNextStep();

        assertEquals("search_contact_optional", offerDecision.getInterraction().getContext().get("phase"),
                "common/contact05 wild must offer spending 1 clue for 1 artifact");
        List<String> opts = offerDecision.getInterraction().getOptions();
        assertTrue(opts.contains(EhLogic.SEARCH_CONTACT_ACCEPT_OFFER),
                "non-Dark-Pact offer must use generic SEARCH_CONTACT_ACCEPT_OFFER, opts=" + opts);
        assertTrue(opts.contains(EhLogic.SEARCH_CONTACT_DECLINE_OFFER),
                "non-Dark-Pact offer must use generic SEARCH_CONTACT_DECLINE_OFFER, opts=" + opts);
        assertFalse(opts.contains(EhLogic.SEARCH_CONTACT_ACCEPT_DARK_PACT_TTKA),
                "common/contact05 must NOT offer hardcoded SEARCH_CONTACT_ACCEPT_DARK_PACT_TTKA");

        String prompt = state.getLastPrompt();
        assertFalse(prompt.contains("→"), "prompt must not contain Unicode arrow that mangles in PowerShell: " + prompt);
        assertEquals(prompt.indexOf("[Улики следователя:"), prompt.lastIndexOf("[Улики следователя:"),
                "prompt must not duplicate [Улики следователя: ...]: " + prompt);

        // Accept spending 1 clue for 1 artifact -> MUST grant artifact cleanly and NOT grant Dark Pact!
        logic.applyAgentAnswer("human-1", EhLogic.SEARCH_CONTACT_ACCEPT_OFFER);

        assertEquals(0, getSoloAgent(logic).getClues().size(), "1 clue must be spent");
        assertTrue(getSoloAgent(logic).getAssets().size() >= assetsBefore + 1,
                "artifact MUST be granted to investigator assets, actual=" + getSoloAgent(logic).getAssets()
                        + " prompt=" + state.getLastPrompt());
        assertFalse(getSoloAgent(logic).getConditionIds().stream().anyMatch(c -> "condition29".equals(c) || "condition21".equals(c)),
                "taking an artifact for a clue must NOT grant Dark Pact");
        assertTrue(state.getLastPrompt().contains("Получен артефакт:"),
                "prompt must confirm Russian artifact grant, actual=" + state.getLastPrompt());
        assertFalse(state.getLastPrompt().contains("already taken from the deck"),
                "double-removal bug must be fixed, actual=" + state.getLastPrompt());
    }

    @Test
    void artifactForClueOfferDoesNotConsumeClueWhenNoArtifactsRemainInDeck() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());

        logic.setContactDeckService(new ContactDeckService() {
            @Override
            public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
                return new ContactDraw("common", "contact05", "assets/contact/common/contact05.png");
            }
        });
        // Put ALL artifacts in Akachi's assets so no obtainable artifact remains in the deck
        ArtifactService as = new ArtifactService();
        List<String> allArtifactIds = new ArrayList<>(as.getArtifacts().stream().map(Artifact::getId).toList());
        getSoloAgent(logic).getAssets().addAll(allArtifactIds);
        int cluesBefore = getSoloAgent(logic).getClues().size();

        logic.decideNextStep();
        logic.applyAgentAnswer("human-1", "REST");
        logic.applyAgentAnswer("human-1", "MOVE");
        logic.applyAgentAnswer("human-1", "location10");
        EhDecision afterMove = logic.decideNextStep();
        if ("move_destination".equals(afterMove.getInterraction().getContext().get("phase"))) {
            logic.applyAgentAnswer("human-1", EhLogic.CANCEL);
        }
        EhDecision enc = logic.decideNextStep();
        assertEquals("encounter", enc.getInterraction().getContext().get("phase"));
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);
        EhDecision offerDecision = logic.decideNextStep();
        assertEquals("search_contact_optional", offerDecision.getInterraction().getContext().get("phase"));

        logic.applyAgentAnswer("human-1", EhLogic.SEARCH_CONTACT_ACCEPT_OFFER);
        assertEquals(cluesBefore, getSoloAgent(logic).getClues().size(),
                "clue must NOT be wasted when no artifact is available in the deck");
        assertTrue(state.getLastPrompt().contains("Нет доступных артефактов"),
                "prompt must explain why clue was not spent, actual=" + state.getLastPrompt());
    }

    @Test
    void debtCondition05ReckoningPromptsPlayerAndAdvancesExpeditionInsteadOfSilentlyGrantingDarkPact() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "london");

        // Give Akachi condition05 (Deal Closing / debt) and set yellow_myth_17 (has reckoning + remove_all_current_exp_contacts)
        getSoloAgent(logic).getConditionIds().clear();
        getSoloAgent(logic).getConditionIds().add("condition05");
        String expBefore = state.getCurrentExpeditionLocation();
        assertNotNull(expBefore);
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_17"))));

        logic.decideNextStep();
        logic.applyAgentAnswer("human-1", "REST");
        logic.applyAgentAnswer("human-1", "PREPARE_FOR_TRAVEL");
        logic.applyAgentAnswer("human-1", "PREPARE_TICKET:ship");

        EhDecision condChoice = drainUntilPhase(logic, "mythos_choice");
        List<String> opts = condChoice.getInterraction().getOptions();
        assertTrue(opts.contains("RECKONING_COND:increase_doom_1") && opts.contains("RECKONING_COND:gain_dark_pact"),
                "condition05 reckoning MUST prompt player between increase_doom_1 and gain_dark_pact, opts=" + opts);
        assertTrue(getSoloAgent(logic).getConditionIds().contains("condition05"),
                "condition05 must NOT be silently resolved before player decides");
        assertFalse(getSoloAgent(logic).getConditionIds().contains("condition29"),
                "Dark Pact must NOT be granted before player chooses");

        // Choose +1 doom instead of Dark Pact
        int doomBefore = state.getDoom();
        logic.applyAgentAnswer("human-1", "RECKONING_COND:increase_doom_1");

        assertFalse(getSoloAgent(logic).getConditionIds().contains("condition29"),
                "choosing increase_doom_1 must NOT grant Dark Pact");
        assertFalse(getSoloAgent(logic).getConditionIds().contains("condition05"),
                "condition05 must be discarded after reckoning");
        assertTrue(state.getDoom() >= Math.min(state.getMaxDoom(), doomBefore + 1),
                "doom must increase by at least 1");
        assertNotNull(state.getCurrentExpeditionLocation(),
                "remove_all_current_exp_contacts must advance expedition token, not wipe it to null");
        assertFalse(expBefore.equals(state.getCurrentExpeditionLocation()),
                "expedition token must advance to another expedition site, before=" + expBefore
                        + " after=" + state.getCurrentExpeditionLocation());
        assertTrue(state.getGameLog().stream().anyMatch(l -> l.contains("Расплата состояния")),
                "condition reckoning must be clearly logged in Russian, log=" + state.getGameLog());
    }

    @Test
    void debtCondition05ReckoningAcceptingDarkPactGrantsDarkPactAndDiscardsDebt() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "london");

        getSoloAgent(logic).getConditionIds().clear();
        getSoloAgent(logic).getConditionIds().add("condition05");
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_17"))));

        logic.decideNextStep();
        logic.applyAgentAnswer("human-1", "REST");
        logic.applyAgentAnswer("human-1", "PREPARE_FOR_TRAVEL");
        logic.applyAgentAnswer("human-1", "PREPARE_TICKET:ship");
        EhDecision condChoice = drainUntilPhase(logic, "mythos_choice");
        assertTrue(condChoice.getInterraction().getOptions().contains("RECKONING_COND:gain_dark_pact"));

        logic.applyAgentAnswer("human-1", "RECKONING_COND:gain_dark_pact");
        boolean hasDarkPact = getSoloAgent(logic).getConditionIds().stream()
                .anyMatch(c -> "condition21".equals(c) || "condition29".equals(c) || "condition30".equals(c));
        assertTrue(hasDarkPact,
                "explicitly choosing gain_dark_pact must grant Dark Pact, conditions=" + getSoloAgent(logic).getConditionIds());
        assertFalse(getSoloAgent(logic).getConditionIds().contains("condition05"),
                "condition05 must be discarded");
    }

    @Test
    void movementFromLondonToIstanbulExplainsTrainRequirementAndAllowsFreeUnchartedLegs() {
        // Case A: exact Playtest-2 endgame scenario — London with SHIP ticket -> Rome (free leg 1) -> Istanbul (train-only!)
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        setSoloAgentLocation(logic, "london");
        getSoloAgent(logic).getTickets().clear();
        getSoloAgent(logic).getTickets().add("ship");

        EhDecision act = logic.decideNextStep();
        assertEquals("action", act.getInterraction().getContext().get("phase"));
        logic.applyAgentAnswer("human-1", "MOVE");
        EhDecision leg1 = logic.decideNextStep();
        assertEquals("move_destination", leg1.getInterraction().getContext().get("phase"));
        logic.applyAgentAnswer("human-1", "rome");

        EhDecision leg2 = logic.decideNextStep();
        assertEquals("move_destination", leg2.getInterraction().getContext().get("phase"));
        List<String> leg2Opts = leg2.getInterraction().getOptions();
        assertFalse(leg2Opts.contains("istanbul"),
                "rome->istanbul is train-only and must not be selectable with only a ship ticket, opts=" + leg2Opts);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> moveLabels = (List<Map<String, Object>>) leg2.getInterraction().getContext().get("moveOptionLabels");
        assertTrue(moveLabels.stream().anyMatch(m -> "london".equals(m.get("id")) && String.valueOf(m.get("label")).contains("корабль")),
                "reachable ship stops must have Russian labels and route hints: " + moveLabels);
        @SuppressWarnings("unchecked")
        List<String> unreachable = (List<String>) leg2.getInterraction().getContext().get("unreachableMoveLabels");
        assertTrue(unreachable.stream().anyMatch(s -> s.contains("Стамбул") && s.contains("поезд")),
                "unreachableMoveLabels must explain why Istanbul requires a train ticket: " + unreachable);

        // Even if caller submits "istanbul" directly, engine must explain in Russian and update lastOutcome
        logic.applyAgentAnswer("human-1", "istanbul");
        assertTrue(state.getLastPrompt().contains("билет на поезд"),
                "rejected move must explain train ticket requirement in Russian: " + state.getLastPrompt());
        assertTrue(state.getLastOutcome().contains("билет на поезд"),
                "rejected move must update lastOutcome: " + state.getLastOutcome());

        // Case B: legal London -> Rome -> Istanbul WITH train ticket succeeds!
        EhState trainState = new EhState();
        EhLogic trainLogic = createSoloAkachi(trainState, "azathoth");
        trainState.clearBoardMonsters();
        trainState.setVisibleClues(new ArrayList<>());
        setSoloAgentLocation(trainLogic, "london");
        getSoloAgent(trainLogic).getTickets().clear();
        getSoloAgent(trainLogic).getTickets().add("train");

        trainLogic.decideNextStep();
        trainLogic.applyAgentAnswer("human-1", "MOVE");
        trainLogic.applyAgentAnswer("human-1", "rome");
        EhDecision tLeg2 = trainLogic.decideNextStep();
        assertTrue(tLeg2.getInterraction().getOptions().contains("istanbul"),
                "with a train ticket, Istanbul must be reachable on leg 2, opts=" + tLeg2.getInterraction().getOptions());
        trainLogic.applyAgentAnswer("human-1", "istanbul");
        assertEquals("istanbul", getSoloAgent(trainLogic).getLocation());
        assertTrue(getSoloAgent(trainLogic).getTickets().isEmpty(), "train ticket must be spent on leg 2");

        // Case C: uncharted wilderness connection (pyramids <-> africa) is FREE on leg 2+ even with 0 tickets!
        EhState wildState = new EhState();
        EhLogic wildLogic = createSoloAkachi(wildState, "azathoth");
        wildState.clearBoardMonsters();
        wildState.setVisibleClues(new ArrayList<>());
        setSoloAgentLocation(wildLogic, "rome");
        getSoloAgent(wildLogic).getTickets().clear(); // 0 tickets!

        wildLogic.decideNextStep();
        wildLogic.applyAgentAnswer("human-1", "MOVE");
        wildLogic.applyAgentAnswer("human-1", "pyramids"); // leg 1 free (rome->pyramids ship)
        EhDecision wLeg2 = wildLogic.decideNextStep();
        assertEquals("move_destination", wLeg2.getInterraction().getContext().get("phase"),
                "uncharted leg pyramids->africa must allow continuing travel even with 0 tickets");
        assertTrue(wLeg2.getInterraction().getOptions().contains("africa"),
                "uncharted wilderness connection to africa must be free and selectable, opts=" + wLeg2.getInterraction().getOptions());
        wildLogic.applyAgentAnswer("human-1", "africa");
        assertEquals("africa", getSoloAgent(wildLogic).getLocation());
        assertTrue(wildState.getLastPrompt().contains("бесплатно"),
                "uncharted free leg should be explained in Russian: " + wildState.getLastPrompt());
    }

    @Test
    void europeContact02RomeResolvesRussianTextImprovesWillAndReportsHealthSanityLoss() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "rome");
        // Inject LocationContactRuleService with MessageResolver whose locale is null (reproducing headless Spring bean!)
        logic.setLocationContactRuleService(new LocationContactRuleService(new com.eldritch.staticdata.MessageResolver()));
        logic.setContactDeckService(new ContactDeckService() {
            @Override
            public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
                return new ContactDraw("europe", "contact02", "assets/contact/europe/contact02.png");
            }
        });
        logic.setSkillCheckService(alwaysOnesSkillCheck()); // force failure on influence test

        int willBefore = getSoloAgent(logic).getBonusWill();
        logic.decideNextStep();
        logic.applyAgentAnswer("human-1", "REST");
        logic.applyAgentAnswer("human-1", "PREPARE_FOR_TRAVEL");
        logic.applyAgentAnswer("human-1", "PREPARE_TICKET:train");
        getSoloAgent(logic).getClues().clear();
        getSoloAgent(logic).setFocusTokens(0);
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);

        String prompt = state.getLastPrompt();
        assertTrue(prompt.contains("Улучшите волю"),
                "Rome europe/contact02 must show Russian text 'Улучшите волю', actual=" + prompt);
        assertFalse(prompt.contains("Improve strength"),
                "Rome europe/contact02 must NOT show English 'Improve strength', actual=" + prompt);
        assertFalse(prompt.contains("You dream that you are a wise and respected Roman quaestor"),
                "Rome europe/contact02 must NOT fall back to English prose, actual=" + prompt);
        assertTrue(prompt.contains("Улучшен навык воля (+1 куб.)"),
                "skill improve must use Russian skill name, actual=" + prompt);
        assertFalse(prompt.contains("Бонус к проверкам will"),
                "skill improve must not print English 'will', actual=" + prompt);
        assertTrue(prompt.contains("[Здоровье") && prompt.contains("[Рассудок"),
                "failed contact losing 1 HP and 1 Sanity must report both deltas in prompt, actual=" + prompt);
        assertEquals(willBefore + 1, getSoloAgent(logic).getBonusWill(),
                "Rome europe/contact02 preRoll must improve will");

        // Verify localized card bundles also corrected from strength -> will
        com.eldritch.staticdata.MessageResolver mr = new com.eldritch.staticdata.MessageResolver();
        String ruText = mr.resolve("card.europe.contact02.rome", java.util.Locale.forLanguageTag("ru"));
        String enText = mr.resolve("card.europe.contact02.rome", java.util.Locale.ENGLISH);
        assertTrue(ruText.contains("волю") && !ruText.contains("strength"), "cards_ru must say волю: " + ruText);
        assertTrue(enText.contains("Improve will") && !enText.contains("Improve strength"), "cards_en must say Improve will: " + enText);
    }

    @Test
    void russianLabelsMonsterNamesAndMysteryContactWithZeroCluesDoesNotConsumeEncounter() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "london");

        // 1. Russian action labels
        EhDecision act = logic.decideNextStep();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> actOpts = (List<Map<String, Object>>) act.getInterraction().getContext().get("actionOptions");
        assertTrue(actOpts.stream().anyMatch(m -> "MOVE".equals(m.get("id")) && "Перемещение".equals(m.get("label"))),
                "MOVE action label must be Russian: " + actOpts);
        assertTrue(actOpts.stream().anyMatch(m -> "REST".equals(m.get("id")) && String.valueOf(m.get("label")).startsWith("Отдых")),
                "REST action label must be Russian: " + actOpts);

        // 2. Russian monster names on board
        logic.spawnBoardMonster("arkham", "monster17", 1); // ghoul
        logic.spawnBoardMonster("rome", "monster39", 1);   // gug
        EhDecision act2 = logic.decideNextStep();
        @SuppressWarnings("unchecked")
        List<String> monstersOnBoard = (List<String>) act2.getInterraction().getContext().get("boardMonsterLabels");
        assertTrue(monstersOnBoard.stream().anyMatch(s -> s.startsWith("Гуль — в Аркхэме")),
                "Ghoul must be displayed in Russian with proper case: " + monstersOnBoard);
        assertTrue(monstersOnBoard.stream().anyMatch(s -> s.startsWith("Гуг — в Риме")),
                "Gug must be displayed in Russian with proper case: " + monstersOnBoard);

        // 3. Mystery contact with 0 clues warns in Russian and keeps Encounter Phase open
        Mystery myst04 = new MysteryService().getMysteries().stream()
                .filter(m -> "azathoth_myst04".equals(m.getId()))
                .findFirst().orElseThrow();
        logic.setActiveMysteryForTest(myst04.getId());
        state.setMysteryTokenLocations(new ArrayList<>(List.of("london")));
        getSoloAgent(logic).getClues().clear();

        logic.applyAgentAnswer("human-1", "REST");
        logic.applyAgentAnswer("human-1", "PREPARE_FOR_TRAVEL");
        logic.applyAgentAnswer("human-1", "PREPARE_TICKET:ship");
        EhDecision enc = logic.decideNextStep();
        assertEquals("encounter", enc.getInterraction().getContext().get("phase"));
        assertTrue(enc.getInterraction().getOptions().contains(EhLogic.CONTACT_MYSTERY),
                "CONTACT_MYSTERY should be listed with insufficient-clues hint");
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_MYSTERY);

        assertTrue(state.getLastPrompt().contains("нужно потратить 2 ул."),
                "mystery contact at 0 clues must explain requirement in Russian: " + state.getLastPrompt());
        EhDecision stillEncounter = logic.decideNextStep();
        assertEquals("encounter", stillEncounter.getInterraction().getContext().get("phase"),
                "attempting CONTACT_MYSTERY with 0 clues must NOT consume Encounter Phase, actual="
                        + stillEncounter.getInterraction().getContext().get("phase"));
    }

    @Test
    void pyramidsToIstanbulTrainRouteWorksBothDirectionsAndExplainsMissingTrainTicket() {
        // Case 1: Akachi in africa -> leg 1 to pyramids (free uncharted), holds train ticket -> leg 2 to istanbul succeeds!
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        setSoloAgentLocation(logic, "africa");
        getSoloAgent(logic).getTickets().clear();
        getSoloAgent(logic).getTickets().add("train");

        logic.decideNextStep();
        logic.applyAgentAnswer("human-1", "MOVE");
        logic.applyAgentAnswer("human-1", "pyramids");

        EhDecision leg2 = logic.decideNextStep();
        assertEquals("move_destination", leg2.getInterraction().getContext().get("phase"));
        assertTrue(leg2.getInterraction().getOptions().contains("istanbul"),
                "from Pyramids with a train ticket, Istanbul must be selectable by rail, opts=" + leg2.getInterraction().getOptions());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> moveLabels = (List<Map<String, Object>>) leg2.getInterraction().getContext().get("moveOptionLabels");
        assertTrue(moveLabels.stream().anyMatch(m -> "istanbul".equals(m.get("id")) && String.valueOf(m.get("label")).contains("поезд")),
                "Istanbul option from Pyramids must clearly indicate train route: " + moveLabels);

        logic.applyAgentAnswer("human-1", "istanbul");
        assertEquals("istanbul", getSoloAgent(logic).getLocation(), "Akachi must arrive in Istanbul from Pyramids");
        assertTrue(getSoloAgent(logic).getTickets().isEmpty(), "train ticket must be spent on pyramids->istanbul leg");

        // Case 2: Akachi in pyramids with 0 tickets -> Istanbul is listed in unreachableMoveLabels with train hint
        EhState noTicketState = new EhState();
        EhLogic noTicketLogic = createSoloAkachi(noTicketState, "azathoth");
        noTicketState.clearBoardMonsters();
        noTicketState.setVisibleClues(new ArrayList<>());
        setSoloAgentLocation(noTicketLogic, "africa");
        getSoloAgent(noTicketLogic).getTickets().clear();

        noTicketLogic.decideNextStep();
        noTicketLogic.applyAgentAnswer("human-1", "MOVE");
        noTicketLogic.applyAgentAnswer("human-1", "pyramids");
        EhDecision noTixLeg2 = noTicketLogic.decideNextStep();
        @SuppressWarnings("unchecked")
        List<String> unreachable = (List<String>) noTixLeg2.getInterraction().getContext().get("unreachableMoveLabels");
        assertTrue(unreachable.stream().anyMatch(s -> s.contains("Стамбул") && s.contains("поезд")),
                "from Pyramids without a train ticket, Istanbul must be shown as unreachable by train: " + unreachable);

        // Direct attempt without train ticket gives clear Russian message
        noTicketLogic.applyAgentAnswer("human-1", "istanbul");
        assertTrue(noTicketState.getLastPrompt().contains("билет на поезд"),
                "attempting pyramids->istanbul without train ticket must explain train requirement in Russian: "
                        + noTicketState.getLastPrompt());
    }

    @Test
    void numberedLocationNamesReserveLabelsAndMysteryTitleFormattingAreCleanInRussian() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());

        // Verify numbered board locations have distinct geographic Russian names (no "город (Сердце Африки, location15)")
        EhDecision act = logic.decideNextStep();
        @SuppressWarnings("unchecked")
        Map<String, Object> sheet = (Map<String, Object>) act.getInterraction().getContext().get(Interraction.CTX_INVESTIGATOR_CONSOLE);
        assertEquals("Южная Африка (location15)", sheet.get("locationName"),
                "location15 must have its own geographic name, not reuse Сердце Африки");

        // Verify reserve asset names don't duplicate "(assetXX) (assetXX, цена N)"
        state.setReserveAssetIds(new ArrayList<>(List.of("asset33", "asset34")));
        logic.applyAgentAnswer("human-1", "ACQUIRE_ASSET");
        EhDecision acq = logic.decideNextStep();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> reserve = (List<Map<String, Object>>) acq.getInterraction().getContext().get("reserveDetails");
        assertTrue(reserve.stream().anyMatch(m -> "Керосин".equals(m.get("name")) && "asset33".equals(m.get("id"))),
                "reserveDetails name should be clean short name without duplicated id: " + reserve);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> acqLabels = (List<Map<String, Object>>) acq.getInterraction().getContext().get("acquireOptionLabels");
        assertTrue(acqLabels.stream().noneMatch(m -> String.valueOf(m.get("label")).contains("(asset33) (asset33")),
                "acquireOptionLabels must not duplicate (asset33): " + acqLabels);
        assertTrue(reserve.stream().anyMatch(m -> "asset34".equals(m.get("id")) && String.valueOf(m.get("description")).contains("при победе над монстром")),
                "lodge_researcher (asset34) description should reflect its real bonus: " + reserve);

        // Verify omen track choice options have Russian labels (поз.1 (зелёное / комета) etc.) via azathoth/contact01 wild
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>(List.of(new Clue("clue01", "location10", "", ""))));
        logic.setSearchContactService(new SearchContactService() {
            @Override
            public SearchContactDraw drawRandom(String deckFolder, Random rng) {
                return new SearchContactDraw("azathoth", "contact01", "assets/contact/search/azathoth/contact01.png");
            }
        });
        logic.applyAgentAnswer("human-1", "ACQUIRE_ASSET_DONE");
        logic.applyAgentAnswer("human-1", "MOVE");
        logic.applyAgentAnswer("human-1", "location10");
        EhDecision afterMove = logic.decideNextStep();
        if ("move_destination".equals(afterMove.getInterraction().getContext().get("phase"))) {
            logic.applyAgentAnswer("human-1", EhLogic.CANCEL);
        }
        EhDecision enc = logic.decideNextStep();
        assertEquals("encounter", enc.getInterraction().getContext().get("phase"));
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_RESEARCH_CLUE);
        EhDecision omenChoice = logic.decideNextStep();
        assertEquals("omen_track_choice", omenChoice.getInterraction().getContext().get("phase"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> omenLabels = (List<Map<String, Object>>) omenChoice.getInterraction().getContext().get("optionLabels");
        assertTrue(omenLabels.stream().anyMatch(m -> "PICK_OMEN:0".equals(m.get("id")) && String.valueOf(m.get("label")).contains("зелёное")),
                "PICK_OMEN:0 must have Russian label: " + omenLabels);
    }

    @Test
    void boardCluesAndLocationSheetDoNotDuplicateLocationIds() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>(List.of(new Clue("clue01", "location20", "", ""))));

        EhDecision act = logic.decideNextStep();
        @SuppressWarnings("unchecked")
        List<String> clueLabels = (List<String>) act.getInterraction().getContext().get("visibleClueLabels");
        assertEquals(1, clueLabels.size());
        assertEquals("Юго-Восточная Азия (location20)", clueLabels.get(0),
                "visibleClueLabels must not duplicate (location20) (location20): " + clueLabels);
        assertFalse(clueLabels.get(0).contains("(location20) (location20)"),
                "must not contain duplicated location id");

        @SuppressWarnings("unchecked")
        Map<String, Object> sheet = (Map<String, Object>) act.getInterraction().getContext().get(Interraction.CTX_INVESTIGATOR_CONSOLE);
        assertEquals("location15", sheet.get("location"));
        assertEquals("Южная Африка (location15)", sheet.get("locationName"));
    }

    @Test
    void azathothAwakeningImmediatelyAnnouncesWorldDestroyedAndPreservesPrecedingOutcomes() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "location16");
        assertEquals(15, state.getMaxDoom(), "azathoth1.png starting doom is 15");
        assertEquals(1, state.getElderTokensOnGreenOmenSpace(), "azathoth1.png setup places 1 Elder token on green omen space");
        state.setDoom(state.getMaxDoom() - 1);
        // Put an active blue_myth_07 rumor that spawns monsters and jumps doom to max when >=4 monsters are on board
        state.getActiveMythosProcesses().add(new EhState.ActiveMythosProcess(
                "blue_myth_07", "blue", "spawn_monster&if_monsters_count_4_set_doom_0_then_discard",
                "spawn_monster&if_monsters_count_4_set_doom_0_then_discard", 0,
                "blue_myth_07", "location19", "Контакт слуха", "will", "", "", null, null));
        state.getRumorTokens().add(new EhState.RumorPlacement("location19", "blue_myth_07"));
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));

        // Resolve Action Phase -> Encounter -> CONTACT_LOCATION -> Mythos (Azathoth reckoning raises Doom to 15/15 -> Azathoth awakens -> «Мир уничтожен!»)
        enterEncounterPhaseSolo(logic);
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);

        assertTrue(state.isAncientOneAwakened(), "doom reaching maxDoom must awaken Azathoth");
        assertEquals(EhStatus.FINISHED, state.getStatus(), "azathoth2.png: Azathoth awakening immediately ends the game in defeat");
        assertEquals("defeat", state.getGameResult());
        assertTrue(state.getBoardMonsters().stream().noneMatch(m -> "monster23".equals(m.getDefinitionId())),
                "azathoth2.png: Azathoth awakening must NOT spawn epic_wind_walker");
        String prompt = state.getLastPrompt();
        String outcome = state.getLastOutcome();
        assertTrue(prompt.contains("Азатот пробудился!") && prompt.contains("Мир уничтожен!"),
                "prompt must announce Azathoth awakening and «Мир уничтожен!»: " + prompt);
        assertTrue(prompt.contains("Контакт в локации"), "awakening must preserve preceding contact outcome: " + prompt);
        assertTrue(prompt.contains("Миф «У каждого есть цена»"), "awakening must preserve preceding Mythos summary: " + prompt);
        assertTrue(outcome.contains("Мир уничтожен!") && outcome.contains("Контакт в локации"),
                "lastOutcome must preserve preceding contact outcome and «Мир уничтожен!»: " + outcome);
        assertFalse(prompt.contains("расплата Древнего: increase_doom:1"),
                "must not leak raw ancient one reckoning token: " + prompt);
    }

    @Test
    void azathothAwakeningPreservesPrecedingIstanbulContactAndMythosSummary() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "istanbul");
        state.setAncientOneAwakened(true);
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("blue_myth_08"))));

        enterEncounterPhaseSolo(logic);
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);

        assertEquals(EhStatus.FINISHED, state.getStatus());
        assertEquals("defeat", state.getGameResult());
        assertTrue(state.getLastPrompt().contains("Мир уничтожен!"), "must announce «Мир уничтожен!»: " + state.getLastPrompt());
        assertTrue(state.getLastPrompt().contains("Контакт в локации (успех) в Стамбуле"),
                "defeat must preserve preceding contact outcome with proper Russian case: " + state.getLastPrompt());
        assertTrue(state.getLastPrompt().contains("Столкновение миров"),
                "defeat must preserve preceding Mythos summary: " + state.getLastPrompt());
        assertFalse(state.getLastPrompt().contains("процесс Мифа: blue_myth_08"),
                "must not leak raw процесс Мифа: " + state.getLastPrompt());
    }

    @Test
    void azathothMyst01DoesNotGrantFreeElderTokenAndPromptsOptionalSpendTwoCluesOnSuccess() {
        // Case 1: only 1 clue -> passing observation must NOT place Elder token for free!
        EhState state1 = new EhState();
        EhLogic logic1 = createSoloAkachi(state1, "azathoth");
        state1.clearBoardMonsters();
        state1.setVisibleClues(new ArrayList<>());
        Mystery myst01 = new MysteryService().getMysteries().stream()
                .filter(m -> "azathoth_myst01".equals(m.getId())).findFirst().orElseThrow();
        logic1.setActiveMysteryForTest(myst01.getId());
        state1.setMysteryTokenLocations(new ArrayList<>(List.of("tunguska")));
        getSoloAgent(logic1).getClues().clear();
        getSoloAgent(logic1).getClues().add("clue01"); // only 1 clue!
        logic1.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));

        enterEncounterPhaseSolo(logic1, "tunguska");
        logic1.applyAgentAnswer("human-1", EhLogic.CONTACT_MYSTERY);
        assertEquals(0, state1.getElderTokensOnCurrentMystery(),
                "with 1 clue, azathoth_myst01 must NOT place Elder token for free!");
        assertEquals(List.of("tunguska"), state1.getMysteryTokenLocations(),
                "Elder token must remain on board when investigator has <2 clues");
        assertTrue(state1.getLastPrompt().contains("нужно потратить 2 улики"),
                "must explain 2 clues are needed to place Elder token: " + state1.getLastPrompt());

        // Case 2: 2 clues -> passing observation prompts accept/decline; accepting spends 2 clues and places token
        EhState state2 = new EhState();
        EhLogic logic2 = createSoloAkachi(state2, "azathoth");
        state2.clearBoardMonsters();
        state2.setVisibleClues(new ArrayList<>());
        logic2.setActiveMysteryForTest(myst01.getId());
        state2.setMysteryTokenLocations(new ArrayList<>(List.of("tunguska")));
        getSoloAgent(logic2).getClues().clear();
        getSoloAgent(logic2).getClues().add("clue01");
        getSoloAgent(logic2).getClues().add("clue02");
        logic2.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));

        enterEncounterPhaseSolo(logic2, "tunguska");
        EhDecision enc = logic2.decideNextStep();
        assertTrue(enc.getInterraction().getOptions().contains(EhLogic.CONTACT_MYSTERY));
        logic2.applyAgentAnswer("human-1", EhLogic.CONTACT_MYSTERY);
        EhDecision spendPrompt = logic2.decideNextStep();
        assertEquals("mystery_spend_clue_optional", spendPrompt.getInterraction().getContext().get("phase"));
        assertTrue(spendPrompt.getInterraction().getOptions().contains(EhLogic.MYSTERY_SPEND_CLUE_ACCEPT));
        assertTrue(spendPrompt.getInterraction().getOptions().contains(EhLogic.MYSTERY_SPEND_CLUE_DECLINE));

        logic2.applyAgentAnswer("human-1", EhLogic.MYSTERY_SPEND_CLUE_ACCEPT);
        assertTrue(getSoloAgent(logic2).getClues().isEmpty(), "accepting must spend 2 clues");
        assertTrue(state2.getMysteriesSolved() >= 1 && state2.getSolvedMysteryIds().contains("azathoth_myst01"),
                "accepting 2-clue Elder token on azathoth_myst01 must place token and solve solo mystery on Mythos completion, log="
                        + state2.getGameLog());
        assertTrue(state2.getGameLog().stream().anyMatch(l -> l.contains("Жетон Древних перенесён на карту тайны")),
                "must log Russian confirmation of Elder token moved onto mystery card: " + state2.getGameLog());
    }

    @Test
    void yellowMyth11SetOmenPromptsLeadInvestigatorAndLocalizesOutput() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        setSoloAgentLocation(logic, "istanbul");
        state.setCurrentOmenTrackIndex(0);
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_11"))));

        enterEncounterPhaseSolo(logic);
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);

        assertEquals("MYTHOS", state.getCurrentPhase());
        EhDecision omenChoice = logic.decideNextStep();
        assertEquals("PICK_OMEN", omenChoice.getInterraction().getContext().get("choiceKind"));
        assertTrue(omenChoice.getInterraction().getOptions().contains("MYTHOS_PICK_OMEN:2"),
                "must allow picking omen position 2: " + omenChoice.getInterraction().getOptions());
        assertFalse(omenChoice.getInterraction().getPrompt().contains("set_omen"), "prompt must not leak raw set_omen");

        logic.applyAgentAnswer("human-1", "MYTHOS_PICK_OMEN:2");
        assertEquals(2, state.getCurrentOmenTrackIndex(), "omen track must move to chosen position 2");
        assertTrue(state.getLastPrompt().contains("поз.3"), "must confirm chosen omen position in Russian: " + state.getLastPrompt());
        assertFalse(state.getLastPrompt().contains("set_omen"), "must not leak raw set_omen: " + state.getLastPrompt());
    }

    @Test
    void conditionReckoningShowsSkillTestOutcomeInRussian() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        setSoloAgentLocation(logic, "istanbul");
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));

        enterEncounterPhaseSolo(logic);
        // Add condition31 after REST so its action=rest doesn't randomly discard it before Mythos Reckoning
        getSoloAgent(logic).getConditionIds().clear();
        getSoloAgent(logic).getConditionIds().add("condition31"); // Внутренняя травма: reckoningtest=strength, reckoningfinal=discard
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);

        String prompt = state.getLastPrompt();
        assertTrue(prompt.contains("Внутренняя травма (condition31)"), "must mention condition31: " + prompt);
        assertTrue(prompt.contains("проверка силы"),
                "condition31 reckoning must display its strength skill test outcome: " + prompt);
        assertTrue(prompt.contains("пройдена") || prompt.contains("провалена"),
                "condition31 reckoning must display pass/fail result: " + prompt);

        // Also verify condition02 (Долг, reckoningtest=lore) displays Russian genitive "проверка знания"
        EhState stateDebt = new EhState();
        EhLogic logicDebt = createSoloAkachi(stateDebt, "azathoth");
        stateDebt.clearBoardMonsters();
        stateDebt.setVisibleClues(new ArrayList<>());
        setSoloAgentLocation(logicDebt, "istanbul");
        logicDebt.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));
        enterEncounterPhaseSolo(logicDebt);
        getSoloAgent(logicDebt).getConditionIds().clear();
        getSoloAgent(logicDebt).getConditionIds().add("condition02");
        logicDebt.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);
        String debtPrompt = stateDebt.getLastPrompt();
        assertTrue(debtPrompt.contains("Долг (condition02)") && debtPrompt.contains("проверка знания"),
                "condition02 reckoning must display Russian genitive проверка знания: " + debtPrompt);
    }

    @Test
    void greenMyth05PromptsGroupClueSpendChoiceInRussianWithoutRawTokens() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        setSoloAgentLocation(logic, "istanbul");
        getSoloAgent(logic).getClues().clear();
        getSoloAgent(logic).getClues().add("clue15");
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("green_myth_05"))));

        enterEncounterPhaseSolo(logic);
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);

        assertEquals("MYTHOS", state.getCurrentPhase());
        EhDecision selectDec = logic.decideNextStep();
        assertEquals("SELECT", selectDec.getInterraction().getContext().get("choiceKind"));
        assertTrue(selectDec.getInterraction().getOptions().contains("MYTHOS_SELECT:group_spend_half_IC_clues"));
        assertTrue(selectDec.getInterraction().getOptions().contains("MYTHOS_SELECT:play_reckoning_twice_for_mythos"));

        logic.applyAgentAnswer("human-1", "MYTHOS_SELECT:group_spend_half_IC_clues");
        assertTrue(getSoloAgent(logic).getClues().isEmpty(), "choosing group spend must spend 1 clue");
        assertFalse(state.getLastPrompt().contains("select:group_spend_half_IC_clues"),
                "must explain group clue spend in Russian without raw select token: " + state.getLastPrompt());
        assertTrue(state.getLastPrompt().contains("совместно потрачены улики"),
                "must describe who spent clues in Russian: " + state.getLastPrompt());
    }

    @Test
    void yellowMyth10MonsterAmbushLogsRussianCombatSummaryWithoutRawTestDieToken() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        setSoloAgentLocation(logic, "istanbul");
        // Run yellow_myth_10 directly via Mythos resolution bridge / deck; verify Russian formatting without raw tokens
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_10"))));
        // Force roll via secure random can be 1..6; verify no raw test_die:* leaks into lastPrompt in either case!
        enterEncounterPhaseSolo(logic);
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);
        assertFalse(state.getLastPrompt().contains("test_die:human-1="),
                "must never leak raw test_die token: " + state.getLastPrompt());
        assertTrue(state.getLastPrompt().contains("бросок кубика (Акачи Оньеле)"),
                "must format investigator die roll in Russian: " + state.getLastPrompt());
    }

    @Test
    void expeditionContactBranchedSecondSectionHasRussianProseNoRawFailAndRealInvestigatorName() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setCurrentExpeditionLocation("himalayas");
        logic.setSkillCheckService(new SkillCheckService() {
            @Override
            public SkillCheckResult rollWithConditionRules(String invId, String checkType, int diceCount,
                                                           java.util.Collection<String> activeConditions,
                                                           AbilityRuntime runtime, Random rng) {
                int val = "observation".equalsIgnoreCase(checkType) ? 6 : 1;
                List<Integer> rolls = new ArrayList<>(Collections.nCopies(Math.max(1, diceCount), val));
                int succ = val >= 5 ? rolls.size() : 0;
                return new SkillCheckResult(rolls.size(), rolls, succ, List.of(5, 6), List.of());
            }
        });
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));

        // 1. In pyramids while expedition is in himalayas -> CONTACT_LOCATION labeled clearly as expedition deck
        enterEncounterPhaseSolo(logic, "pyramids");
        logic.setContactDeckService(new ContactDeckService() {
            @Override
            public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
                return new ContactDraw("expedition:pyramids", "contact02", "assets/contact/expedition/pyramids/contact02.png");
            }
        });
        EhDecision enc = logic.decideNextStep();
        assertTrue(enc.getInterraction().getOptions().contains(EhLogic.CONTACT_LOCATION));
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);
        if (logic.decideNextStep().getInterraction().getOptions().contains(EhLogic.CONTACT_REROLL_ACCEPT_FAIL)) {
            logic.applyAgentAnswer("human-1", EhLogic.CONTACT_REROLL_ACCEPT_FAIL);
        }

        String prompt = state.getLastPrompt();
        assertFalse(prompt.contains("\"fail\""), "must not leak raw English \"fail\": " + prompt);
        assertFalse(prompt.contains("Human:"), "must not print raw Human nickname in health delta: " + prompt);
        assertTrue(prompt.contains("Акачи Оньеле"), "must display real investigator name: " + prompt);
        assertTrue(prompt.contains("в Пирамидах"), "must use proper Russian prepositional case в Пирамидах: " + prompt);
        assertTrue(prompt.contains("В пирамиде вы находите потайной проход"),
                "must include Russian card prose from cards_ru.properties: " + prompt);
        assertTrue(prompt.contains("На стене изображены карта мира"),
                "must include Russian section 2 prose when observation passed: " + prompt);

        // Also verify section 3 prose when observation fails (rolls 1 -> Нефрен-Ка)
        EhState state3 = new EhState();
        EhLogic logic3 = createSoloAkachi(state3, "azathoth");
        state3.clearBoardMonsters();
        state3.setVisibleClues(new ArrayList<>());
        state3.setCurrentExpeditionLocation("himalayas");
        logic3.setSkillCheckService(new SkillCheckService() {
            @Override
            public SkillCheckResult rollWithConditionRules(String invId, String checkType, int diceCount,
                                                           java.util.Collection<String> activeConditions,
                                                           AbilityRuntime runtime, Random rng) {
                List<Integer> rolls = new ArrayList<>(Collections.nCopies(Math.max(1, diceCount), 1));
                return new SkillCheckResult(rolls.size(), rolls, 0, List.of(5, 6), List.of());
            }
        });
        logic3.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));
        enterEncounterPhaseSolo(logic3, "pyramids");
        getSoloAgent(logic3).getClues().clear();
        getSoloAgent(logic3).setFocusTokens(0);
        logic3.setContactDeckService(new ContactDeckService() {
            @Override
            public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
                return new ContactDraw("expedition:pyramids", "contact02", "assets/contact/expedition/pyramids/contact02.png");
            }
        });
        logic3.decideNextStep();
        logic3.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);
        String prompt3 = state3.getLastPrompt();
        assertTrue(prompt3.contains("Нефрен-Ка"),
                "must include Russian section 3 prose from expedition_contacts.properties: " + prompt3);
        assertFalse(prompt3.contains("\"fail\""), "must not leak raw \"fail\" in section 3: " + prompt3);
    }

    @Test
    void standingOnCurrentExpeditionSpaceDoesNotOfferDuplicateLocationAndExpeditionOptions() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setCurrentExpeditionLocation("himalayas");

        enterEncounterPhaseSolo(logic, "himalayas");
        EhDecision enc = logic.decideNextStep();
        List<String> opts = enc.getInterraction().getOptions();
        assertTrue(opts.contains(EhLogic.CONTACT_EXPEDITION), "must offer CONTACT_EXPEDITION: " + opts);
        assertFalse(opts.contains(EhLogic.CONTACT_LOCATION),
                "must NOT offer duplicate CONTACT_LOCATION when current expedition is already on himalayas: " + opts);
    }

    @Test
    void prepareForTravelRespectsTwoTicketLimitAndExplainsRealDisabledReasonInCity() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        setSoloAgentLocation(logic, "istanbul");
        getSoloAgent(logic).getTickets().clear();
        getSoloAgent(logic).getTickets().add("train");
        getSoloAgent(logic).getTickets().add("ship");

        EhDecision act = logic.decideNextStep();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> actOpts = (List<Map<String, Object>>) act.getInterraction().getContext().get("actionOptions");
        Map<String, Object> prepOpt = actOpts.stream()
                .filter(m -> "PREPARE_FOR_TRAVEL".equals(m.get("id"))).findFirst().orElseThrow();
        assertEquals(Boolean.FALSE, prepOpt.get("enabled"), "PREPARE_FOR_TRAVEL must be disabled when holding 2 tickets");
        assertTrue(String.valueOf(prepOpt.get("reasonIfDisabled")).contains("максимальное количество билетов"),
                "disabled reason in city must explain 2-ticket cap instead of 'Доступно только в городе': " + prepOpt);

        logic.applyAgentAnswer("human-1", "PREPARE_FOR_TRAVEL");
        assertEquals(2, getSoloAgent(logic).getTickets().size(),
                "attempting PREPARE_FOR_TRAVEL with 2 tickets must not discard existing tickets");
        assertTrue(state.getLastPrompt().contains("максимум билетов (2)"),
                "must explain 2-ticket cap in Russian: " + state.getLastPrompt());
    }

    @Test
    void cardProseSkillWordsAndRussianGrammarHelpersAreClean() {
        String localized = EhLogic.localizeCardProseRu("Вы предлагаете им столько, сколько можете себе позволить (influence). Улучшите will (observation), затем strength и lore.");
        assertFalse(localized.contains("influence"), "must localize influence: " + localized);
        assertFalse(localized.contains("will"), "must localize will: " + localized);
        assertFalse(localized.contains("observation"), "must localize observation: " + localized);
        assertFalse(localized.contains("strength"), "must localize strength: " + localized);
        assertFalse(localized.contains("lore"), "must localize lore: " + localized);
        assertTrue(localized.contains("(влияние)") && localized.contains("Улучшите волю (наблюдение)"),
                "must produce accusative волю and Russian skill words: " + localized);
    }

    @Test
    void soloDefeatInEncounterResolvesOnlyOneMythosCardAndImmediatelyPromptsReplacement() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "arkham");
        // Put Gnoph-Keh in Arkham and drop Akachi to 1 HP so one Strength fail defeats her
        logic.spawnBoardMonster("arkham", "monster19", 1);
        getSoloAgent(logic).setCurrentHealth(1);
        getSoloAgent(logic).setCurrentSanity(4);
        // Seed 3 Mythos cards (including yellow_myth_12 which grants random ally to lead) to verify ONLY 1 is drawn!
        logic.setMythosDeckForTest(new ArrayList<>(List.of(
                mythosCardById("blue_myth_10"),
                mythosCardById("yellow_myth_12"),
                mythosCardById("yellow_myth_19"))));
        // Force all dice to roll 1 so Akachi fails both Will & Strength and is defeated in combat
        logic.setSkillCheckService(alwaysOnesSkillCheck());

        enterEncounterPhaseSolo(logic, "arkham");
        getSoloAgent(logic).setCurrentHealth(1); // set AFTER REST in enterEncounterPhaseSolo!
        getSoloAgent(logic).getClues().clear();
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_COMBAT_PENDING);
        String lowerPrompt = state.getLastPrompt().toLowerCase(java.util.Locale.ROOT);
        if (lowerPrompt.contains("проверка воли") || lowerPrompt.contains("воля")) {
            logic.applyAgentAnswer("human-1", InteractiveCombatEngine.OPT_CONTINUE_WILL);
        }
        lowerPrompt = state.getLastPrompt().toLowerCase(java.util.Locale.ROOT);
        if (lowerPrompt.contains("проверка силы") || lowerPrompt.contains("сила, броски")) {
            logic.applyAgentAnswer("human-1", InteractiveCombatEngine.OPT_CONTINUE_STRENGTH);
        }

        assertTrue(getSoloAgent(logic).isDefeated(),
                "Akachi must be defeated, hp=" + getSoloAgent(logic).getCurrentHealth()
                        + " assets=" + getSoloAgent(logic).getAssets()
                        + " clues=" + getSoloAgent(logic).getClues()
                        + " monsters=" + state.getBoardMonsters()
                        + " phase=" + state.getCurrentPhase()
                        + " prompt=" + state.getLastPrompt());
        assertEquals(2, state.getMythosDeckRemaining(),
                "solo defeat in Encounter Phase must draw EXACTLY 1 Mythos card (NOT 4 in a loop!), log=" + state.getGameLog());
        long defeatedTableLogs = state.getGameLog().stream()
                .filter(l -> l.contains("Все сыщики побеждены; переходим к фазе Мифа"))
                .count();
        assertTrue(defeatedTableLogs <= 1, "must not spam defeated-table transition message repeatedly: " + state.getGameLog());
        assertFalse(state.getLastPrompt().contains("Сыщик Human побеждён"),
                "defeat message must use investigator name, not raw Human: " + state.getLastPrompt());
        assertFalse(state.getLastPrompt().contains("перемещён в arkham"),
                "defeat message must decline location in Russian: " + state.getLastPrompt());
        assertTrue(state.getLastPrompt().contains("Акачи Оньеле") && state.getLastPrompt().contains("в Аркхэм"),
                "defeat message must name Акачи Оньеле and в Аркхэм: " + state.getLastPrompt());

        // Next step MUST immediately prompt investigator replacement (not draw another Mythos card!)
        EhDecision replaceDec = logic.decideNextStep();
        assertEquals("replace_investigator", replaceDec.getInterraction().getContext().get("phase"),
                "must immediately prompt investigator replacement after the single Mythos card");
        assertEquals(2, state.getMythosDeckRemaining(), "replacement prompt must not consume extra Mythos cards");
        assertTrue(getSoloAgent(logic).getAssets().isEmpty(),
                "defeated investigator must not show active assets on sheet");
    }

    @Test
    void defeatedLeadMythosAllyGoesToRetainedPossessionsNotActiveAssets() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        setSoloAgentLocation(logic, "arkham");
        InvestigatorLifecycleService.defeatInvestigator(
                getSoloAgent(logic), "health", state, List.of(getSoloAgent(logic)), new LocationService(), null, new StringBuilder());
        assertTrue(getSoloAgent(logic).getAssets().isEmpty());
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_12"))));

        // Trigger Mythos directly from defeated table -> yellow_myth_12 grants ally to defeated lead -> goes to retainedAssets, NOT active assets!
        EhDecision rep = logic.decideNextStep();
        assertTrue(getSoloAgent(logic).getAssets().isEmpty(),
                "Mythos ally granted while lead is defeated must not appear in active assets: " + getSoloAgent(logic).getAssets());
        assertFalse(getSoloAgent(logic).getRetainedAssets().isEmpty(),
                "Mythos ally granted while lead is defeated should be added to retainedAssets");
        assertEquals("replace_investigator", rep.getInterraction().getContext().get("phase"));
        @SuppressWarnings("unchecked")
        Map<String, Object> sheet = (Map<String, Object>) rep.getInterraction().getContext().get(Interraction.CTX_INVESTIGATOR_CONSOLE);
        assertTrue(((List<?>) sheet.get("assetNames")).isEmpty(), "defeated sheet must show no active assets");
        assertFalse(((List<?>) sheet.get("retainedAssetNames")).isEmpty(), "defeated sheet must show retainedAssetNames");
    }

    @Test
    void interactiveCombatPromptsAndRerollLabelsAreInRussianWithLocalizedMonsterName() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        setSoloAgentLocation(logic, "arkham");
        logic.spawnBoardMonster("arkham", "monster19", 1); // Гноф-ке
        getSoloAgent(logic).getClues().clear();
        getSoloAgent(logic).getClues().add("clue15");
        getSoloAgent(logic).getClues().add("clue08");
        logic.setSkillCheckService(alwaysOnesSkillCheck());

        enterEncounterPhaseSolo(logic, "arkham");
        EhDecision combatWill = logic.decideNextStep();
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_COMBAT_PENDING);
        combatWill = logic.decideNextStep();
        String willPrompt = state.getLastPrompt();
        assertTrue(willPrompt.contains("Гноф-ке"), "combat must use Russian monster name Гноф-ке: " + willPrompt);
        assertFalse(willPrompt.contains("Gnoph-Keh"), "combat must not leak English Gnoph-Keh: " + willPrompt);
        assertFalse(willPrompt.contains("Combat vs") || willPrompt.contains("Reroll or continue"),
                "combat prompt must be in Russian: " + willPrompt);
        assertTrue(willPrompt.contains("проверка воли"), "combat prompt must mention Russian проверка воли: " + willPrompt);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> willLabels = (List<Map<String, Object>>) combatWill.getInterraction().getContext().get("optionLabels");
        assertTrue(willLabels.stream().anyMatch(m -> String.valueOf(m.get("label")).contains("Продолжить бой")),
                "combat optionLabels must be in Russian: " + willLabels);
        assertTrue(willLabels.stream().anyMatch(m -> String.valueOf(m.get("label")).contains("Перебросить кубик #1")),
                "reroll optionLabels must describe die value in Russian: " + willLabels);

        // Continue Will -> Strength reroll prompt & survival summary in Russian
        logic.applyAgentAnswer("human-1", InteractiveCombatEngine.OPT_CONTINUE_WILL);
        String strPrompt = state.getLastPrompt();
        assertTrue(strPrompt.toLowerCase(java.util.Locale.ROOT).contains("проверка силы") && strPrompt.contains("потеря рассудка"),
                "combat strength prompt must be in Russian: " + strPrompt);
        assertFalse(strPrompt.contains("sanityLoss=") || strPrompt.contains("Strength rolled"),
                "must not leak English combat log tokens: " + strPrompt);

        logic.applyAgentAnswer("human-1", InteractiveCombatEngine.OPT_CONTINUE_STRENGTH);
        String afterStr = state.getLastPrompt();
        assertTrue(afterStr.contains("потеря здоровья") && afterStr.contains("осталось стойкости"),
                "combat outcome must be in Russian: " + afterStr);
        assertFalse(afterStr.contains("healthLoss=") || afterStr.contains("Monster survives"),
                "must not leak English combat outcome: " + afterStr);
    }

    @Test
    void mythosSelectOptionsAndAppliedSummariesAreLocalizedWithoutRawTokens() {
        // 1. yellow_myth_21: recover_health:2 | recover_sanity:2 | discard_any_monster_from_current_location
        EhState state1 = new EhState();
        EhLogic logic1 = createSoloAkachi(state1, "azathoth");
        state1.clearBoardMonsters();
        state1.setVisibleClues(new ArrayList<>());
        logic1.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_21"))));
        enterEncounterPhaseSolo(logic1, "istanbul");
        logic1.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);
        EhDecision sel21 = logic1.decideNextStep();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> labels21 = (List<Map<String, Object>>) sel21.getInterraction().getContext().get("mythosOptionLabels");
        assertTrue(labels21.stream().anyMatch(m -> String.valueOf(m.get("label")).contains("Восстановить 2 здоровья")),
                "recover_health:2 must be localized in Russian: " + labels21);
        assertTrue(labels21.stream().anyMatch(m -> String.valueOf(m.get("label")).contains("Восстановить 2 рассудка")),
                "recover_sanity:2 must be localized in Russian: " + labels21);
        assertTrue(labels21.stream().anyMatch(m -> String.valueOf(m.get("label")).contains("Сбросить монстра в своей локации")),
                "discard_any_monster_from_current_location must be localized in Russian: " + labels21);
        assertTrue(labels21.stream().noneMatch(m -> String.valueOf(m.get("label")).contains("recover_health:2")
                        || String.valueOf(m.get("label")).contains("recover_sanity:2")),
                "mythosOptionLabels must not leak raw DSL tokens: " + labels21);
        logic1.applyAgentAnswer("human-1", "MYTHOS_SELECT:discard_any_monster_from_current_location");
        assertFalse(state1.getLastPrompt().contains("discard any monster from current location"),
                "applied mythos select must not leak raw English text: " + state1.getLastPrompt());

        // 2. yellow_myth_19: lose_health:3 | delayed
        EhState state2 = new EhState();
        EhLogic logic2 = createSoloAkachi(state2, "azathoth");
        state2.clearBoardMonsters();
        state2.setVisibleClues(new ArrayList<>());
        logic2.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_19"))));
        enterEncounterPhaseSolo(logic2, "istanbul");
        logic2.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);
        EhDecision sel19 = logic2.decideNextStep();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> labels19 = (List<Map<String, Object>>) sel19.getInterraction().getContext().get("mythosOptionLabels");
        assertTrue(labels19.stream().anyMatch(m -> String.valueOf(m.get("label")).contains("Потерять 3 здоровья")),
                "lose_health:3 must be localized in Russian: " + labels19);
        assertTrue(labels19.stream().anyMatch(m -> String.valueOf(m.get("label")).contains("Стать задержанным")),
                "delayed must be localized in Russian: " + labels19);
        assertTrue(labels19.stream().noneMatch(m -> "lose_health:3".equals(m.get("label")) || "delayed".equals(m.get("label"))),
                "must not leak raw lose_health:3 / delayed: " + labels19);

        // 3. green_myth_15 (gain_cursed) & blue_myth_10 (spawn:epic_tick_tock_men:location21)
        EhState state3 = new EhState();
        EhLogic logic3 = createSoloAkachi(state3, "azathoth");
        state3.clearBoardMonsters();
        state3.setVisibleClues(new ArrayList<>());
        logic3.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("green_myth_15"))));
        enterEncounterPhaseSolo(logic3, "istanbul");
        logic3.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);
        String prompt15 = state3.getLastPrompt();
        assertFalse(prompt15.contains("discard_defeated_investigators_possessions")
                        || prompt15.contains("remove_defeated_investigators_from_play")
                        || prompt15.contains("gain_cursed:human-1"),
                "green_myth_15 must not leak raw internal tokens: " + prompt15);
        assertTrue(prompt15.contains("Акачи Оньеле получает Проклятие"),
                "green_myth_15 must announce gaining Curse in Russian: " + prompt15);

        EhState state4 = new EhState();
        EhLogic logic4 = createSoloAkachi(state4, "azathoth");
        state4.clearBoardMonsters();
        state4.setVisibleClues(new ArrayList<>());
        logic4.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("blue_myth_10"))));
        enterEncounterPhaseSolo(logic4, "istanbul");
        logic4.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);
        String prompt10 = state4.getLastPrompt();
        assertFalse(prompt10.contains("spawn:epic_tick_tock_men:location21"),
                "blue_myth_10 must not leak raw spawn token: " + prompt10);
        assertTrue(prompt10.contains("Люди-часы") && prompt10.contains("в Австралийской глуши (location21)"),
                "blue_myth_10 must announce epic monster spawn in Russian: " + prompt10);
    }

    @Test
    void discardingCursedViaSpecialActionDoesNotDuplicateGameLogLine() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        setSoloAgentLocation(logic, "istanbul");
        getSoloAgent(logic).getConditionIds().clear();
        getSoloAgent(logic).getConditionIds().add("condition17"); // Проклятие

        logic.decideNextStep();
        int beforeCount = state.getGameLog().size();
        logic.applyAgentAnswer("human-1", "SPECIAL_ACTION");
        assertFalse(getSoloAgent(logic).getConditionIds().contains("condition17"),
                "SPECIAL_ACTION must discard Cursed condition17, phase=" + state.getCurrentPhase() + " prompt=" + state.getLastPrompt());
        long discardLines = state.getGameLog().subList(beforeCount, state.getGameLog().size()).stream()
                .filter(l -> l.contains("Сброшено состояние Проклятие (condition17) действием."))
                .count();
        assertEquals(1L, discardLines, "condition discard action must log exactly once, log=" + state.getGameLog());
    }

    @Test
    void cancelledOmenTrackChoicePreservesPrecedingContactOutcomeAndLogsCancel() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        logic.setActiveMysteryForTest("azathoth_myst01");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>(List.of(new Clue("clue01", "location08", "", ""))));
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("green_myth_15"))));
        enterEncounterPhaseSolo(logic, "location08");
        logic.setSearchContactService(new SearchContactService() {
            @Override
            public SearchContactDraw drawRandom(String deckFolder, Random rng) {
                return new SearchContactDraw("azathoth", "contact03", "assets/contact/search/azathoth/contact03.png");
            }
        });
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_RESEARCH_CLUE);
        EhDecision omenChoice = logic.decideNextStep();
        assertEquals("omen_track_choice", omenChoice.getInterraction().getContext().get("phase"));
        String outcomeBeforeCancel = state.getLastOutcome();
        assertTrue(outcomeBeforeCancel.contains("Поисковый контакт"),
                "lastOutcome before CANCEL must contain contact outcome: " + outcomeBeforeCancel);

        // Cancel PICK_OMEN -> Mythos runs immediately, yet CANCEL must be logged and lastOutcome must preserve contact result!
        logic.applyAgentAnswer("human-1", EhLogic.CANCEL);
        assertTrue(state.getGameLog().stream().anyMatch(l -> l.contains("Выбор деления круга знамений отменён.")),
                "cancelled PICK_OMEN must be logged to gameLog, log=" + state.getGameLog());
        assertTrue(state.getLastOutcome().contains("Поисковый контакт"),
                "lastOutcome after CANCEL must preserve preceding contact outcome: " + state.getLastOutcome());
        assertTrue(state.getLastOutcome().contains("Выбор деления круга знамений отменён."),
                "lastOutcome after CANCEL must include cancel notice: " + state.getLastOutcome());
    }

    @Test
    void defeatedInvestigatorCannotPerformActionPhaseRestOrTravel() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        setSoloAgentLocation(logic, "istanbul");
        getSoloAgent(logic).setCurrentHealth(0);
        InvestigatorLifecycleService.defeatInvestigator(
                getSoloAgent(logic), "health", state, List.of(getSoloAgent(logic)), new LocationService(), null, new StringBuilder());
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_12"))));

        int doomBefore = state.getDoom();
        int ticketsShipBefore = state.getTicketsBankShip();
        // Even if a stray REST answer arrives during Action Phase, defeated Akachi must NOT heal or take actions
        logic.applyAgentAnswer("human-1", "REST");
        assertTrue(getSoloAgent(logic).isDefeated(), "defeated investigator must remain defeated after stray REST");
        assertEquals(0, getSoloAgent(logic).getCurrentHealth(), "defeated investigator must not heal via REST");
        assertEquals(ticketsShipBefore, state.getTicketsBankShip(), "defeated investigator must not receive travel tickets");
        assertTrue(state.getDoom() >= doomBefore);
        EhDecision next = logic.decideNextStep();
        assertEquals("replace_investigator", next.getInterraction().getContext().get("phase"));
    }

    @Test
    void cthulhuFrontReckoningAndEnteringElderTokenLocationAppliesDelayedAndSanityLoss() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "cthulhu");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        // Put Akachi in a sea location with no Elder token, then trigger Mythos Reckoning -> Cthulhu places Elder token there!
        setSoloAgentLocation(logic, "arkham");
        state.setElderTokensOnBoardLocations(new ArrayList<>(List.of("london")));
        getSoloAgent(logic).setCurrentSanity(5);
        getSoloAgent(logic).setDelayedToken(false);

        // Move Akachi from arkham -> london (london has an Elder token!) -> cthulhu1.png: loses 1 Sanity and becomes Delayed!
        logic.decideNextStep();
        logic.applyAgentAnswer("human-1", "MOVE");
        logic.applyAgentAnswer("human-1", "london");
        assertEquals("london", getSoloAgent(logic).getLocation());
        assertEquals(4, getSoloAgent(logic).getCurrentSanity(), "cthulhu1.png: entering Elder token location loses 1 Sanity");
        assertTrue(getSoloAgent(logic).isDelayedToken(), "cthulhu1.png: entering Elder token location makes investigator Delayed");
    }

    @Test
    void azathothOmenLandingOnGreenAddsDoomPerElderTokenAndCultistDefeatRule() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "arkham");
        // Azathoth starts with 1 Elder token on green omen space; put 3 there and advance Omen from index 3 -> 0 (green)!
        state.setElderTokensOnGreenOmenSpace(3);
        state.setCurrentOmenTrackIndex(3);
        logic.applyAdvanceOmenForTest();
        assertEquals(0, state.getCurrentOmenTrackIndex());
        assertEquals(3, state.getDoom(), "azathoth1.png: moving omen to green adds +1 Doom per Elder token on green space (3)");

        // Cultist combat vs Azathoth front: after Will check, loses 1 HP and immediately defeats the Cultist!
        getSoloAgent(logic).setCurrentHealth(5);
        logic.spawnBoardMonster("arkham", "monster06", 1); // cultist
        logic.setSkillCheckService(alwaysSixesSkillCheck());
        enterEncounterPhaseSolo(logic, "arkham");
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_COMBAT_PENDING);
        assertTrue(state.getBoardMonsters().isEmpty(), "azathoth1.png: cultist must be defeated immediately after Will check");
        assertEquals(4, getSoloAgent(logic).getCurrentHealth(), "azathoth1.png: cultist combat loses 1 HP after Will check");
    }

    @Test
    void blueMyth02RumorDefeatMidMythosPreservesDefeatReasonAndShowsActiveRumor() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "sydney");
        getSoloAgent(logic).getClues().clear();
        // Simulate blue_myth_02 («Паутина между мирами») active with 0 Elder tokens left -> next Mythos Reckoning triggers defeat!
        state.getActiveMythosProcesses().add(new EhState.ActiveMythosProcess(
                "blue_myth_02", "blue", "spawn:epic_spinner_of_webs:location09",
                "select(group_spend_half_IC_clues|discard_elder_token)", 0,
                null, null, null, null, null, "lost", "defeat:epic_spinner_of_webs", null));
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_17"))));

        // Verify board context displays the active rumor with Russian title and defeat warning
        EhDecision act = logic.decideNextStep();
        @SuppressWarnings("unchecked")
        List<String> rumorsRu = (List<String>) act.getInterraction().getContext().get("activeRumorSummariesRu");
        assertTrue(rumorsRu.stream().anyMatch(s -> s.contains("Паутина между мирами") && s.contains("поражение")),
                "board context must show active rumor blue_myth_02 with defeat warning: " + rumorsRu);

        // Resolve Action -> Contact -> Mythos (yellow_myth_17 has Reckoning -> blue_myth_02 fails -> defeat!)
        logic.applyAgentAnswer("human-1", "REST");
        logic.applyAgentAnswer("human-1", "PREPARE_FOR_TRAVEL");
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_PASS);

        assertEquals(EhStatus.FINISHED, state.getStatus(), "log=" + state.getGameLog());
        assertEquals("defeat", state.getGameResult());
        assertNotNull(state.getGameEndReasonRu(), "gameEndReasonRu must be preserved");
        assertTrue(state.getGameEndReasonRu().contains("Паутина между мирами") && state.getGameEndReasonRu().contains("сыщики проиграли"),
                "gameEndReasonRu must clearly explain rumor defeat in Russian: " + state.getGameEndReasonRu());
        assertTrue(state.getLastPrompt().contains("Паутина между мирами") && state.getLastPrompt().contains("сыщики проиграли"),
                "lastPrompt must NOT hide rumor defeat reason behind Mythos summary: " + state.getLastPrompt());
        assertFalse(state.getLastPrompt().contains("Mythos rumor failed")
                        || state.getLastPrompt().contains("ontokenends:lost:blue_myth_02")
                        || state.getLastPrompt().contains("reckoning:move_to_nearest_city")
                        || state.getLastPrompt().contains("each_investigator_in_location:exp_location_and_neighbors"),
                "lastPrompt must not leak raw English tokens: " + state.getLastPrompt());
    }

    @Test
    void rumorReckoningLogsElderTokenCountdownAndIsVisibleOnBoard() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "sydney");
        getSoloAgent(logic).getClues().clear();
        state.getActiveMythosProcesses().add(new EhState.ActiveMythosProcess(
                "blue_myth_02", "blue", "spawn:epic_spinner_of_webs:location09",
                "select(group_spend_half_IC_clues|discard_elder_token)", 2,
                null, null, null, null, null, "lost", "defeat:epic_spinner_of_webs", null));
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_17"))));

        enterEncounterPhaseSolo(logic, "sydney");
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_PASS);

        assertEquals(EhStatus.ONGOING, state.getStatus());
        assertEquals(1, state.getActiveMythosProcesses().get(0).getElderSignTokens(),
                "rumor blue_myth_02 must lose 1 Elder token on Reckoning (2 -> 1)");
        assertTrue(state.getLastPrompt().contains("Расплата слуха «Паутина между мирами»")
                        && state.getLastPrompt().contains("осталось на слухе: 1"),
                "Mythos output must clearly report rumor token countdown in Russian: " + state.getLastPrompt());
    }

    @Test
    void yellowMyth02DoesNotOfferDiscardBlessWhenNoInvestigatorHasBless() {
        // Case 1: no Blessing in hand -> must NOT pause with impossible discard:bless menu; applies -2 HP, -2 Sanity directly!
        EhState state1 = new EhState();
        EhLogic logic1 = createSoloAkachi(state1, "azathoth");
        state1.clearBoardMonsters();
        state1.setVisibleClues(new ArrayList<>());
        state1.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic1, "sydney");
        getSoloAgent(logic1).getConditionIds().clear();
        getSoloAgent(logic1).setCurrentHealth(5);
        getSoloAgent(logic1).setCurrentSanity(5);
        logic1.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_02"))));

        enterEncounterPhaseSolo(logic1, "sydney");
        logic1.applyAgentAnswer("human-1", EhLogic.CONTACT_PASS);

        assertEquals("ACTIONS", state1.getCurrentPhase(), "without Blessing, yellow_myth_02 must not pause for impossible choice");
        assertEquals(3, getSoloAgent(logic1).getCurrentHealth(), "must lose 2 health");
        assertEquals(3, getSoloAgent(logic1).getCurrentSanity(), "must lose 2 sanity");
        assertTrue(state1.getLastPrompt().contains("Пора отчаяния"), "card title must match yellow/myth02.png: " + state1.getLastPrompt());
        assertFalse(state1.getLastPrompt().contains("reckoning:lose_health:2")
                        || state1.getLastPrompt().contains("discard:bless")
                        || state1.getLastPrompt().contains("расплата состояния;"),
                "must not leak raw tokens or duplicate condition reckoning text: " + state1.getLastPrompt());

        // Case 2: Akachi HAS Blessing (condition22) -> pauses and offers both options!
        EhState state2 = new EhState();
        EhLogic logic2 = createSoloAkachi(state2, "azathoth");
        state2.clearBoardMonsters();
        state2.setVisibleClues(new ArrayList<>());
        state2.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic2, "sydney");
        getSoloAgent(logic2).getConditionIds().clear();
        getSoloAgent(logic2).getConditionIds().add("condition22"); // Благословение
        logic2.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_02"))));

        enterEncounterPhaseSolo(logic2, "sydney");
        logic2.applyAgentAnswer("human-1", EhLogic.CONTACT_PASS);
        EhDecision choice = logic2.decideNextStep();
        assertTrue(choice.getInterraction().getOptions().contains("MYTHOS_SELECT:discard:bless"),
                "when investigator has Blessing, discard:bless option must be offered: " + choice.getInterraction().getOptions());
    }

    @Test
    void darkPactTtkaHalotSearchOfferLogsReadableRussianOutcomeWithoutRawTokens() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>(List.of(new Clue("clue01", "location18", "", ""))));
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "location18");
        enterEncounterPhaseSolo(logic, "location18");
        logic.setSearchContactService(new SearchContactService() {
            @Override
            public SearchContactDraw drawRandom(String deckFolder, Random rng) {
                return new SearchContactDraw("azathoth", "contact05", "assets/contact/search/azathoth/contact05.png");
            }
        });
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_RESEARCH_CLUE);
        assertFalse(state.getLastPrompt().contains("[состояние: condition21]")
                        || state.getLastPrompt().contains("[артефакт: ttka_halot]"),
                "Dark Pact offer prompt must not leak raw id tokens: " + state.getLastPrompt());
        assertTrue(state.getLastPrompt().contains("Тёмный пакт") && state.getLastPrompt().contains("Т'тка Халот"),
                "Dark Pact offer prompt must name Russian condition and artifact: " + state.getLastPrompt());
        assertTrue(state.getGameLog().stream().anyMatch(l -> l.contains("Предложение контакта") && l.contains("Тёмный пакт")),
                "Dark Pact offer must be appended to gameLog so --- Что произошло --- is never blank: " + state.getGameLog());
    }

    @Test
    void skipRemainingActionsAvailableWhenOnlyMoveIsEnabledAndAdvancesToEncounterPhase() {
        // Exact Playtest-7 scenario (test-log1.txt L645-647): Akachi in wilderness (tunguska), REST already used -> ONLY MOVE enabled!
        for (String skipAnswer : List.of(EhLogic.SKIP_ACTIONS, EhLogic.CANCEL, "END_TURN")) {
            EhState state = new EhState();
            EhLogic logic = createSoloAkachi(state, "azathoth");
            state.clearBoardMonsters();
            state.setVisibleClues(new ArrayList<>());
            state.setVisiblePortals(new ArrayList<>());
            setSoloAgentLocation(logic, "tunguska");
            getSoloAgent(logic).setCurrentHealth(3);
            getSoloAgent(logic).setCurrentSanity(5);

            EhDecision first = logic.decideNextStep();
            assertTrue(first.getInterraction().getOptions().contains("REST"));
            logic.applyAgentAnswer("human-1", "REST");
            // Also block REST by putting a monster or verifying even when REST unavailable (only MOVE enabled):
            state.setMythosRestForbidden(true);
            EhDecision second = logic.decideNextStep();
            assertEquals(2, second.getInterraction().getOptions().size(),
                    "when only MOVE is enabled, SKIP_ACTIONS must be offered too: " + second.getInterraction().getOptions());
            assertTrue(second.getInterraction().getOptions().containsAll(List.of("MOVE", EhLogic.SKIP_ACTIONS)),
                    "options must contain both MOVE and SKIP_ACTIONS: " + second.getInterraction().getOptions());
            assertEquals("MOVE", second.getInterraction().getOptions().get(0),
                    "MOVE must remain first when available: " + second.getInterraction().getOptions());
            assertEquals(EhLogic.SKIP_ACTIONS, second.getInterraction().getOptions().get(second.getInterraction().getOptions().size() - 1),
                    "SKIP_ACTIONS must be offered at the end of Action Phase options: " + second.getInterraction().getOptions());
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> labels = (List<Map<String, Object>>) second.getInterraction().getContext().get("actionOptions");
            assertTrue(labels.stream().anyMatch(m -> EhLogic.SKIP_ACTIONS.equals(m.get("id")) && Boolean.TRUE.equals(m.get("enabled"))),
                    "SKIP_ACTIONS must be enabled in actionOptions: " + labels);

            logic.applyAgentAnswer("human-1", skipAnswer);
            assertEquals("ENCOUNTERS", state.getCurrentPhase(),
                    "answering " + skipAnswer + " in Action Phase must skip remaining actions and enter ENCOUNTERS");
            assertTrue(state.getLastPrompt().contains("пропустил оставшиеся действия"),
                    "must clearly report skipped actions in Russian: " + state.getLastPrompt());
        }
    }

    @Test
    void cancelFirstLegMoveReturnsToActionPhaseWithoutSpendingActionAndSetsOutcome() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "tunguska");

        logic.decideNextStep();
        logic.applyAgentAnswer("human-1", "MOVE");
        EhDecision dest = logic.decideNextStep();
        assertEquals("move_destination", dest.getInterraction().getContext().get("phase"));
        assertEquals(1, dest.getInterraction().getContext().get("moveLeg"));
        assertEquals(Boolean.FALSE, dest.getInterraction().getContext().get("requiresTicket"));

        logic.applyAgentAnswer("human-1", "CANCEL");
        assertEquals("Перемещение отменено.", state.getLastOutcome());
        EhDecision back = logic.decideNextStep();
        assertEquals("action", back.getInterraction().getContext().get("phase"));
        assertEquals(2, back.getInterraction().getContext().get("remainingActions"),
                "cancelling leg-1 move must not spend an action");
        assertTrue(back.getInterraction().getOptions().contains("MOVE"),
                "MOVE must still be available after cancelling leg-1 move: " + back.getInterraction().getOptions());
    }

    @Test
    void artifact14GlassOfMortlanAndGreenMyth17InfluenceCluesAreLocalizedInRussian() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        assertTrue(logic.resolveArtifactDisplayNameRu("artifact14").contains("Бокал Мортлана"),
                "artifact14 must be localized in Russian: " + logic.resolveArtifactDisplayNameRu("artifact14"));
        assertFalse(logic.resolveArtifactDisplayNameRu("artifact14").contains("glass_of_mortlan"),
                "artifact14 must not leak raw English name");

        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "istanbul");
        getSoloAgent(logic).setMaster(true);
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("green_myth_17"))));
        logic.setSkillCheckService(alwaysSixesSkillCheck());
        enterEncounterPhaseSolo(logic, "istanbul");
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_PASS);
        assertFalse(state.getLastPrompt().contains("test:influence:gain_clues:"),
                "green_myth_17 must not leak raw test:influence:gain_clues token: " + state.getLastPrompt());
        assertTrue(state.getLastPrompt().contains("проверка влияния") && state.getLastPrompt().contains("получено улик:"),
                "green_myth_17 must summarize influence test and gained clues in Russian: " + state.getLastPrompt());
    }

    @Test
    void blueMyth06EpidemieDisplaysWithoutBogusZeroElderTokensAndDeduplicatesRumorLog() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "istanbul");
        Mythos blue06 = new MythosService().getBlueMythos().stream()
                .filter(m -> "blue_myth_06".equals(m.getId())).findFirst().orElseThrow();
        assertEquals("Эпидемия", blue06.getName(), "blue/myth06.png title is Эпидемия");

        logic.setMythosDeckForTest(new ArrayList<>(List.of(blue06)));
        enterEncounterPhaseSolo(logic, "istanbul");
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_PASS);

        assertFalse(state.getLastPrompt().contains("слух в Индии (location17); слух"),
                "must not duplicate rumor placement in Mythos summary: " + state.getLastPrompt());
        EhDecision next = logic.decideNextStep();
        @SuppressWarnings("unchecked")
        List<String> rumorsRu = (List<String>) next.getInterraction().getContext().get("activeRumorSummariesRu");
        assertTrue(rumorsRu.stream().anyMatch(s -> s.contains("Эпидемия") && s.contains("Индия (location17)")),
                "active rumor summary must show Эпидемия and location17: " + rumorsRu);
        assertTrue(rumorsRu.stream().noneMatch(s -> s.contains("жетоны Древних: 0")),
                "blue_myth_06 has no Elder tokens and must not display bogus 'жетоны Древних: 0': " + rumorsRu);
    }

    @Test
    void blueMyth01ForbidsClosingGatesExplainsRumorReasonAndLocalizesReplacedRumor() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        setSoloAgentLocation(logic, "shanghai");
        state.setDoom(5);
        state.setVisiblePortals(new ArrayList<>(List.of(new Portal("shanghai", "gate04", "", "red"))));
        state.getActiveMythosProcesses().add(new EhState.ActiveMythosProcess(
                "blue_myth_01", "blue", "", "", 0,
                "non_closeable_gates", "location13", "location13", "observation", null, null, null, null));
        logic.refreshMythosRestrictionsForTest();
        assertTrue(state.isMythosGatesCloseForbidden(), "blue_myth_01 must enable gatesCloseForbidden");

        Mythos blue01 = new MythosService().getBlueMythos().stream()
                .filter(m -> "blue_myth_01".equals(m.getId())).findFirst().orElseThrow();
        assertEquals("Таинственное сияние", blue01.getName(), "blue/myth01.png title is Таинственное сияние");
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("blue_myth_03"))));
        logic.setSkillCheckService(alwaysSixesSkillCheck());
        logic.setContactDeckService(new ContactDeckService() {
            @Override
            public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
                return new ContactDraw("another", "contact08", "assets/contact/another/contact08.png");
            }
        });

        enterEncounterPhaseSolo(logic, "shanghai");
        EhDecision enc = logic.decideNextStep();
        assertEquals(Boolean.TRUE, enc.getInterraction().getContext().get("gatesCloseForbidden"),
                "console context must expose gatesCloseForbidden=true");
        @SuppressWarnings("unchecked")
        List<String> activeRumorsRu = (List<String>) enc.getInterraction().getContext().get("activeRumorSummariesRu");
        assertTrue(activeRumorsRu.stream().anyMatch(s -> s.contains("Таинственное сияние") && s.contains("врата нельзя закрывать")),
                "activeRumorSummariesRu must explicitly warn that gates cannot be closed: " + activeRumorsRu);

        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_OTHER_WORLD_GATE);
        String prompt = state.getLastPrompt();
        assertTrue(state.getVisiblePortals().stream().anyMatch(p -> "shanghai".equalsIgnoreCase(p.getCityId())),
                "Shanghai gate must remain open while blue_myth_01 forbids closing gates");
        assertFalse(prompt.contains("Нет врат для закрытия"),
                "must NOT lie 'Нет врат для закрытия' when gate IS present and blocked by rumor: " + prompt);
        assertTrue(prompt.contains("нельзя закрыть") && prompt.contains("Таинственное сияние") && prompt.contains("blue_myth_01"),
                "must explicitly explain that blue_myth_01 forbids closing the gate in Russian: " + prompt);
        assertFalse(prompt.contains("replaced_rumor:"),
                "must not leak raw replaced_rumor token when blue_myth_03 replaces blue_myth_01: " + prompt);
        assertTrue(prompt.contains("предыдущий слух") && prompt.contains("сброшен"),
                "must localize replaced_rumor in Russian: " + prompt);

        // After blue_myth_03 replaced blue_myth_01, gatesCloseForbidden is cleared -> closing Shanghai gate succeeds!
        assertFalse(state.isMythosGatesCloseForbidden(), "replacing blue_myth_01 with blue_myth_03 must lift gate-close ban");
    }

    @Test
    void mistsOfRlyehSpellCanBypassMonsterCombatInContactPhaseOnSuccessAndKeepsCombatOnFail() {
        // Case 1: Success with 1 success (back side 0-1 -> -1 HP, -1 Sanity) -> bypasses monster combat and resolves contact!
        {
            EhState state = new EhState();
            EhLogic logic = createSoloAkachi(state, "azathoth");
            state.clearBoardMonsters();
            state.setVisibleClues(new ArrayList<>());
            state.setVisiblePortals(new ArrayList<>());
            setSoloAgentLocation(logic, "shanghai");
            logic.spawnBoardMonster("shanghai", "monster05", 1); // Сияние извне (toughness 2)
            getSoloAgent(logic).getSpells().clear();
            getSoloAgent(logic).getSpells().add("spell10");
            logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));
            // 3 observation dice -> 1 six, 2 ones -> cast succeeds (1 >= 1), back side 0-1 triggers (-1 HP, -1 Sanity)
            logic.setSkillCheckService(scriptedSuccessSkillCheck(1));

            enterEncounterPhaseSolo(logic, "shanghai");
            logic.setContactDeckService(new ContactDeckService() {
                @Override
                public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
                    return new ContactDraw("asia", "contact01", "assets/contact/asia/contact01.png");
                }
            });
            EhDecision beforeCast = logic.decideNextStep();
            assertTrue(beforeCast.getInterraction().getOptions().contains(EhLogic.CAST_CONTACT_SPELL_PREFIX + "spell10"),
                    "holding spell10 with monster in location must offer CAST_CONTACT_SPELL:spell10: " + beforeCast.getInterraction().getOptions());

            int hpBefore = getSoloAgent(logic).getCurrentHealth();
            int sanBefore = getSoloAgent(logic).getCurrentSanity();
            logic.applyAgentAnswer("human-1", EhLogic.CAST_CONTACT_SPELL_PREFIX + "spell10");

            assertEquals(hpBefore - 1, getSoloAgent(logic).getCurrentHealth(),
                    "spell10b.png 0-1 successes must cost 1 Health");
            assertEquals(sanBefore - 1, getSoloAgent(logic).getCurrentSanity(),
                    "spell10b.png 0-1 successes must cost 1 Sanity");
            assertTrue(getSoloAgent(logic).getSpells().contains("spell10"),
                    "spell10 must remain in hand face-up after flipping back");

            EhDecision afterSuccess = logic.decideNextStep();
            assertEquals(Boolean.TRUE, afterSuccess.getInterraction().getContext().get("ignoringMonstersForContact"));
            assertTrue(afterSuccess.getInterraction().getOptions().contains(EhLogic.CONTACT_LOCATION),
                    "after Mists of R'lyeh success, must offer CONTACT_LOCATION directly: " + afterSuccess.getInterraction().getOptions());
            assertTrue(afterSuccess.getInterraction().getOptions().stream().noneMatch(o -> o.startsWith("FIGHT_MONSTER:")),
                    "must NOT require fighting monsters after Mists of R'lyeh success: " + afterSuccess.getInterraction().getOptions());
            assertFalse(afterSuccess.getInterraction().getOptions().contains(EhLogic.CAST_CONTACT_SPELL_PREFIX + "spell10"),
                    "must not offer casting the same contact spell twice in one encounter");

            // Choose CONTACT_LOCATION directly without combat; monster stays alive on board!
            logic.applyAgentAnswer("human-1", EhLogic.CONTACT_LOCATION);
            assertTrue(state.getBoardMonsters().stream().anyMatch(m -> "monster05@shanghai#0".equals(m.getInstanceId()) && !m.isDefeated()),
                    "bypassed monster monster05@shanghai#0 must remain alive on the board");
            assertFalse(state.getLastPrompt().contains("unknown action"), "must resolve contact cleanly");
        }

        // Case 2: Success with 2+ successes -> NO health/sanity penalty and can enter Other World Gate directly while monster present
        {
            EhState state = new EhState();
            EhLogic logic = createSoloAkachi(state, "azathoth");
            state.clearBoardMonsters();
            state.setVisibleClues(new ArrayList<>());
            setSoloAgentLocation(logic, "shanghai");
            logic.spawnBoardMonster("shanghai", "monster05", 1);
            state.setVisiblePortals(new ArrayList<>(List.of(new Portal("shanghai", "gate04", "", "red"))));
            getSoloAgent(logic).getSpells().clear();
            getSoloAgent(logic).getSpells().add("spell10");
            logic.setSkillCheckService(alwaysSixesSkillCheck());
            logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_12"))));

            enterEncounterPhaseSolo(logic, "shanghai");
            logic.setContactDeckService(new ContactDeckService() {
                @Override
                public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
                    return new ContactDraw("another", "contact02", "assets/contact/another/contact02.png");
                }
            });
            state.setVisiblePortals(new ArrayList<>(List.of(new Portal("shanghai", "gate04", "", "red"))));
            logic.spawnBoardMonster("shanghai", "monster05", 1);
            int hpBefore = getSoloAgent(logic).getCurrentHealth();
            int sanBefore = getSoloAgent(logic).getCurrentSanity();
            logic.applyAgentAnswer("human-1", EhLogic.CAST_CONTACT_SPELL_PREFIX + "spell10");
            assertEquals(hpBefore, getSoloAgent(logic).getCurrentHealth(), "2+ successes on spell10b has no HP penalty");
            assertEquals(sanBefore, getSoloAgent(logic).getCurrentSanity(), "2+ successes on spell10b has no Sanity penalty");

            EhDecision afterSuccess = logic.decideNextStep();
            assertTrue(afterSuccess.getInterraction().getOptions().contains(EhLogic.CONTACT_OTHER_WORLD_GATE));
            logic.applyAgentAnswer("human-1", EhLogic.CONTACT_OTHER_WORLD_GATE);
            assertTrue(state.getVisiblePortals().stream().noneMatch(p -> "shanghai".equalsIgnoreCase(p.getCityId())),
                    "must be able to enter and close Shanghai gate while monster was bypassed by Mists of R'lyeh, portals="
                            + state.getVisiblePortals());
            assertTrue(state.getBoardMonsters().stream().anyMatch(m -> "monster05@shanghai#0".equals(m.getInstanceId()) && !m.isDefeated()),
                    "bypassed monster monster05@shanghai#0 stays in Shanghai");
        }

        // Case 3: Fail with 0 successes -> loses 1 HP & 1 Sanity, must still fight monster, cannot recast same encounter
        {
            EhState state = new EhState();
            EhLogic logic = createSoloAkachi(state, "azathoth");
            state.clearBoardMonsters();
            state.setVisibleClues(new ArrayList<>());
            state.setVisiblePortals(new ArrayList<>());
            setSoloAgentLocation(logic, "shanghai");
            logic.spawnBoardMonster("shanghai", "monster05", 1);
            getSoloAgent(logic).getSpells().clear();
            getSoloAgent(logic).getSpells().add("spell10");
            logic.setSkillCheckService(alwaysOnesSkillCheck());

            enterEncounterPhaseSolo(logic, "shanghai");
            int hpBefore = getSoloAgent(logic).getCurrentHealth();
            int sanBefore = getSoloAgent(logic).getCurrentSanity();
            logic.applyAgentAnswer("human-1", EhLogic.CAST_CONTACT_SPELL_PREFIX + "spell10");

            assertEquals(hpBefore - 1, getSoloAgent(logic).getCurrentHealth());
            assertEquals(sanBefore - 1, getSoloAgent(logic).getCurrentSanity());
            EhDecision afterFail = logic.decideNextStep();
            assertFalse(Boolean.TRUE.equals(afterFail.getInterraction().getContext().get("ignoringMonstersForContact")));
            assertTrue(afterFail.getInterraction().getOptions().contains(EhLogic.CONTACT_COMBAT_PENDING)
                            || afterFail.getInterraction().getOptions().stream().anyMatch(o -> o.startsWith("FIGHT_MONSTER:")),
                    "failed Mists of R'lyeh must still require combat: " + afterFail.getInterraction().getOptions());
            assertFalse(afterFail.getInterraction().getOptions().contains(EhLogic.CAST_CONTACT_SPELL_PREFIX + "spell10"),
                    "must NOT offer casting spell10 a second time in the same encounter");
        }
    }

    @Test
    void clairvoyanceSpellAllowsResearchClueAtChosenLocationIgnoringMonsters() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "istanbul");
        logic.spawnBoardMonster("istanbul", "monster06", 1); // cultist at Akachi's location
        logic.spawnBoardMonster("arkham", "monster06", 1);   // cultist also guarding the clue in arkham
        state.setVisibleClues(new ArrayList<>(List.of(new Clue("clue01", "arkham", "", ""))));
        getSoloAgent(logic).getSpells().clear();
        getSoloAgent(logic).getSpells().add("spell01"); // Ясновидение
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));
        logic.setSkillCheckService(alwaysSixesSkillCheck());
        logic.setSearchContactService(new SearchContactService() {
            @Override
            public SearchContactDraw drawRandom(String deckFolder, Random rng) {
                return new SearchContactDraw("azathoth", "contact03", "assets/contact/search/azathoth/contact03.png");
            }
        });
        logic.setSearchContactRuleService(null); // use deterministic legacy path to verify clue removal cleanly

        enterEncounterPhaseSolo(logic, "istanbul");
        EhDecision enc = logic.decideNextStep();
        assertTrue(enc.getInterraction().getOptions().contains(EhLogic.CAST_CONTACT_SPELL_PREFIX + "spell01"),
                "holding spell01 with visible clue on board must offer CAST_CONTACT_SPELL:spell01: " + enc.getInterraction().getOptions());

        int cluesBefore = getSoloAgent(logic).getClues().size();
        logic.applyAgentAnswer("human-1", EhLogic.CAST_CONTACT_SPELL_PREFIX + "spell01");
        assertEquals(cluesBefore + 1, getSoloAgent(logic).getClues().size(),
                "spell01b.png 3+ successes must grant 1 clue");

        EhDecision pickLoc = logic.decideNextStep();
        assertEquals("contact_clairvoyance_choice", pickLoc.getInterraction().getContext().get("phase"));
        assertTrue(pickLoc.getInterraction().getOptions().contains(EhLogic.CONTACT_CLAIRVOYANCE_PREFIX + "arkham"));

        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_CLAIRVOYANCE_PREFIX + "arkham");
        assertEquals("istanbul", getSoloAgent(logic).getLocation(),
                "Clairvoyance must NOT physically move investigator's token");
        assertTrue(state.getBoardMonsters().stream().anyMatch(m -> "monster06@istanbul#0".equals(m.getInstanceId()) && !m.isDefeated()),
                "Clairvoyance must leave monster at investigator's location untouched");
        assertTrue(state.getBoardMonsters().stream().anyMatch(m -> "monster06@arkham#1".equals(m.getInstanceId()) && !m.isDefeated()),
                "Clairvoyance must leave monster at target clue location untouched");
        assertTrue(state.getLastPrompt().contains("Ясновидение"),
                "prompt must mention Clairvoyance result in Russian: " + state.getLastPrompt());
    }

    @Test
    void blueMyth05RumorMuPortalWorksWithoutGateAndSolvesOnCloseGate() {
        // Exact Playtest-8 scenario (test-log1.txt L14-33): Akachi at location02 (Pacific West), NO gates on board, blue_myth_05 active!
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>()); // ZERO open gates anywhere!
        setSoloAgentLocation(logic, "location02");
        state.getActiveMythosProcesses().add(new EhState.ActiveMythosProcess(
                "blue_myth_05", "blue", "", "discard_elder_token", 2,
                null, "location02", "location02:contact_another", null, null,
                "increase_doom:gates_count&discard", null, null));
        logic.refreshMythosRestrictionsForTest();
        logic.setSkillCheckService(alwaysSixesSkillCheck());
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_12"))));
        logic.setContactDeckService(new ContactDeckService() {
            @Override
            public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
                return new ContactDraw("another", "contact08", "assets/contact/another/contact08.png");
            }
        });

        enterEncounterPhaseSolo(logic, "location02");
        logic.setContactDeckService(new ContactDeckService() {
            @Override
            public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
                return new ContactDraw("another", "contact08", "assets/contact/another/contact08.png");
            }
        });
        EhDecision enc = logic.decideNextStep();
        assertTrue(enc.getInterraction().getOptions().contains(EhLogic.CONTACT_RUMOR_MYTHOS),
                "blue_myth_05 at location02 must offer CONTACT_RUMOR_MYTHOS: " + enc.getInterraction().getOptions());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> contactMeta = (List<Map<String, Object>>) enc.getInterraction().getContext().get("contactOptions");
        assertTrue(contactMeta.stream().anyMatch(m -> EhLogic.CONTACT_RUMOR_MYTHOS.equals(m.get("id"))
                        && String.valueOf(m.get("label")).contains("Расколотая реальность")
                        && String.valueOf(m.get("label")).contains("портал Му")),
                "rumor contact option label must be in Russian mentioning ancient Mu portal: " + contactMeta);

        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_RUMOR_MYTHOS);
        String prompt = state.getLastPrompt();
        assertTrue(state.getActiveMythosProcesses().isEmpty(),
                "blue_myth_05 must be solved when Mu portal Other World contact succeeds on close_gate even with 0 gates on board! prompt=" + prompt);
        assertFalse(prompt.contains("Rumor encounter at") || prompt.contains("no_gate"),
                "must NOT emit raw English or no_gate failure for blue_myth_05: " + prompt);
        assertTrue(prompt.contains("Вместо закрытия врат прекращён слух") && prompt.contains("Расколотая реальность"),
                "must report solving blue_myth_05 in Russian: " + prompt);
    }

    @Test
    void newRumorBlueMyth12ReplacesBlueMyth05SoOnlyOneRumorIsActive() {
        // Exact Playtest-8 scenario (test-log1.txt L14): blue_myth_05 active, then blue_myth_12 («Оседлавший Ветер») enters play!
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "istanbul");
        state.getActiveMythosProcesses().add(new EhState.ActiveMythosProcess(
                "blue_myth_05", "blue", "", "discard_elder_token", 2,
                null, "location02", "location02:contact_another", null, null,
                "increase_doom:gates_count&discard", null, null));
        logic.refreshMythosRestrictionsForTest();

        Mythos blue12 = new MythosService().getBlueMythos().stream()
                .filter(m -> "blue_myth_12".equals(m.getId())).findFirst().orElseThrow();
        assertEquals("Оседлавший Ветер", blue12.getName(), "blue/myth12.png title is Оседлавший Ветер");

        logic.setMythosDeckForTest(new ArrayList<>(List.of(blue12)));
        enterEncounterPhaseSolo(logic, "istanbul");
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_PASS);

        assertEquals(1, state.getActiveMythosProcesses().size(),
                "Rules Reference: at most ONE active rumor may be in play — blue_myth_12 must replace blue_myth_05, actual="
                        + state.getActiveMythosProcesses().stream().map(EhState.ActiveMythosProcess::getMythosCardId).toList());
        assertEquals("blue_myth_12", state.getActiveMythosProcesses().get(0).getMythosCardId());
        assertTrue(state.getLastPrompt().contains("предыдущий слух") && state.getLastPrompt().contains("сброшен"),
                "must report replacing previous rumor in Russian: " + state.getLastPrompt());
    }

    @Test
    void detainedConditionReckoningPromptsChoiceAndLogsSpentClueBeforeOmenChoice() {
        // Scenario A: Player has condition28 («Заключение») + 2 clues (clue15, clue26) + yellow_myth_11 («Знамение удачи»)!
        // Must prompt spend_clue vs test AND log spent clue immediately BEFORE PICK_OMEN choice, plus localize MYTHOS_PICK_OMEN:0..3!
        {
            EhState state = new EhState();
            EhLogic logic = createSoloAkachi(state, "azathoth");
            state.clearBoardMonsters();
            state.setVisibleClues(new ArrayList<>());
            state.setVisiblePortals(new ArrayList<>());
            setSoloAgentLocation(logic, "location02");
            getSoloAgent(logic).getClues().clear();
            getSoloAgent(logic).getClues().add("clue15");
            getSoloAgent(logic).getClues().add("clue26");
            getSoloAgent(logic).getConditionIds().clear();
            getSoloAgent(logic).getConditionIds().add("condition28");
            logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_11"))));

            enterEncounterPhaseSolo(logic, "location02");
            getSoloAgent(logic).getConditionIds().clear();
            getSoloAgent(logic).getConditionIds().add("condition28");
            getSoloAgent(logic).getClues().clear();
            getSoloAgent(logic).getClues().add("clue15");
            getSoloAgent(logic).getClues().add("clue26");
            logic.applyAgentAnswer("human-1", EhLogic.CONTACT_PASS);

            assertEquals("MYTHOS", state.getCurrentPhase());
            EhDecision detainedChoice = logic.decideNextStep();
            assertEquals("SELECT", detainedChoice.getInterraction().getContext().get("choiceKind"));
            assertTrue(detainedChoice.getInterraction().getOptions().contains("RECKONING_COND:spend_clue"));
            assertTrue(detainedChoice.getInterraction().getOptions().contains("RECKONING_COND:test"));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> detainedLabels = (List<Map<String, Object>>) detainedChoice.getInterraction().getContext().get("mythosOptionLabels");
            assertTrue(detainedLabels.stream().anyMatch(m -> "RECKONING_COND:spend_clue".equals(m.get("id"))
                            && String.valueOf(m.get("label")).contains("Потратить 1 улику")),
                    "detained spend_clue option must have Russian label: " + detainedLabels);

            logic.applyAgentAnswer("human-1", "RECKONING_COND:spend_clue");
            assertFalse(getSoloAgent(logic).getConditionIds().contains("condition28"), "Заключение must be discarded after spending clue");
            assertEquals(1, getSoloAgent(logic).getClues().size(), "1 clue must be spent");
            String spentClueId = getSoloAgent(logic).getClues().get(0).equals("clue15") ? "clue26" : "clue15";

            // Immediately on yellow_myth_11 PICK_OMEN screen, spent clue MUST already be visible in gameLog & lastOutcome!
            EhDecision omenChoice = logic.decideNextStep();
            assertEquals("PICK_OMEN", omenChoice.getInterraction().getContext().get("choiceKind"));
            assertTrue(state.getGameLog().stream().anyMatch(l -> l.contains(spentClueId) && l.contains("Заключение")),
                    "spent clue " + spentClueId + " must be logged BEFORE PICK_OMEN prompt: " + state.getGameLog());
            assertTrue(state.getLastOutcome().contains(spentClueId) && state.getLastOutcome().contains("до выбора"),
                    "lastOutcome before PICK_OMEN must show already-applied Mythos steps: " + state.getLastOutcome()
                            + " | log=" + state.getGameLog());
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> omenLabels = (List<Map<String, Object>>) omenChoice.getInterraction().getContext().get("mythosOptionLabels");
            assertTrue(omenLabels.stream().anyMatch(m -> "MYTHOS_PICK_OMEN:0".equals(m.get("id"))
                            && String.valueOf(m.get("label")).contains("зелёное")),
                    "MYTHOS_PICK_OMEN:0 must have Russian label: " + omenLabels);
            assertTrue(omenLabels.stream().anyMatch(m -> "CANCEL".equals(m.get("id"))
                            && String.valueOf(m.get("label")).contains("Оставить текущее знамение")),
                    "CANCEL on PICK_OMEN must clearly say keep current omen: " + omenLabels);
        }

        // Scenario B: Player chooses RECKONING_COND:test (keep clue!) instead of spending clue!
        {
            EhState state = new EhState();
            EhLogic logic = createSoloAkachi(state, "azathoth");
            state.clearBoardMonsters();
            state.setVisibleClues(new ArrayList<>());
            state.setVisiblePortals(new ArrayList<>());
            setSoloAgentLocation(logic, "location02");
            logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_11"))));
            logic.setSkillCheckService(alwaysSixesSkillCheck());

            enterEncounterPhaseSolo(logic, "location02");
            getSoloAgent(logic).getConditionIds().clear();
            getSoloAgent(logic).getConditionIds().add("condition28");
            getSoloAgent(logic).getClues().clear();
            getSoloAgent(logic).getClues().add("clue15");
            getSoloAgent(logic).getClues().add("clue26");
            logic.applyAgentAnswer("human-1", EhLogic.CONTACT_PASS);

            EhDecision detainedChoice = logic.decideNextStep();
            assertEquals("SELECT", detainedChoice.getInterraction().getContext().get("choiceKind"));
            logic.applyAgentAnswer("human-1", "RECKONING_COND:test");
            assertEquals(2, getSoloAgent(logic).getClues().size(),
                    "choosing test must NOT steal clue15/clue26, actual=" + getSoloAgent(logic).getClues());
            assertFalse(getSoloAgent(logic).getConditionIds().contains("condition28"));
        }
    }

    @Test
    void puzzleBoxOnRestPromptsAndOnObservationMinus2SuccessDiscardsBoxAndGrantsArtifact() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "location08");
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));
        logic.setSkillCheckService(alwaysSixesSkillCheck());

        logic.decideNextStep();
        GamePlayer akachi = getSoloAgent(logic);
        akachi.getAssets().clear();
        akachi.getArtifacts().clear();
        akachi.getAssets().add("asset21"); // Шкатулка с секретом (asset21.png)
        akachi.getConditionIds().clear();
        akachi.getConditionIds().add("condition24"); // Благословение must NOT enable bogus SPECIAL_ACTION!
        akachi.setCurrentHealth(3);
        akachi.setCurrentSanity(3);
        akachi.resetSkillBonuses();
        // Keep starting clue so REST is never randomly blocked by location18 (sea) search contact on entering Caribbean Sea
        if (akachi.getClues().isEmpty()) {
            akachi.getClues().add("clue15");
        }

        EhDecision actionDecision = logic.decideNextStep();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> actOpts = (List<Map<String, Object>>) actionDecision.getInterraction().getContext().get("actionOptions");
        assertTrue(actOpts.stream().noneMatch(o -> EhLogic.ACTION_SPECIAL.equals(o.get("id")) && Boolean.TRUE.equals(o.get("enabled"))),
                "Благословение (condition24) has no Action Phase special action: " + actOpts);
        assertTrue(actOpts.stream().anyMatch(o -> "REST".equals(o.get("id"))
                        && Boolean.TRUE.equals(o.get("enabled"))
                        && String.valueOf(o.get("label")).contains("Шкатулку с секретом")),
                "REST option label must hint at Шкатулка с секретом: " + actOpts);

        logic.applyAgentAnswer("human-1", "REST");
        assertEquals(4, akachi.getCurrentHealth(), "REST heals +1 Health");
        assertEquals(4, akachi.getCurrentSanity(), "REST heals +1 Sanity");
        assertTrue(akachi.getAssets().contains("asset21"), "puzzle box still held until choice resolved");

        EhDecision boxDecision = logic.decideNextStep();
        assertEquals("rest_puzzle_box", boxDecision.getInterraction().getContext().get("phase"));
        assertTrue(boxDecision.getInterraction().getOptions().contains(EhLogic.PUZZLE_BOX_OPEN));
        assertTrue(boxDecision.getInterraction().getOptions().contains(EhLogic.PUZZLE_BOX_SKIP));
        assertEquals(1, boxDecision.getInterraction().getContext().get("puzzleBoxPool"),
                "observation 3 - 2 = 1 die");

        logic.applyAgentAnswer("human-1", EhLogic.PUZZLE_BOX_OPEN);
        assertFalse(akachi.getAssets().contains("asset21"), "success must discard Шкатулка с секретом");
        List<String> gainedArtifacts = akachi.getAssets().stream().filter(a -> a.startsWith("artifact")).toList();
        assertEquals(1, gainedArtifacts.size(), "success must grant 1 artifact from deck");
        assertTrue(akachi.getArtifacts().containsAll(gainedArtifacts), "artifact must also be synced to agent.getArtifacts()");
        assertTrue(state.getLastPrompt().contains("Шкатулка с секретом сброшена")
                        && state.getLastPrompt().contains("Получен артефакт:"),
                "must report discard and gained artifact in Russian: " + state.getLastPrompt());
        assertFalse(state.isAncientOneAwakened(), "must still be round 5 action phase");
        EhDecision afterRest = logic.decideNextStep();
        assertEquals(1, afterRest.getInterraction().getContext().get("remainingActions"),
                "REST action must be completed after puzzle box resolution");
    }

    @Test
    void puzzleBoxOnRestObservationMinus2FailKeepsBoxAndCanSkipOpening() {
        // Scenario A: Observation - 2 fails (0 successes) -> box stays in hand, no artifact gained, REST completes.
        {
            EhState state = new EhState();
            EhLogic logic = createSoloAkachi(state, "azathoth");
            state.clearBoardMonsters();
            state.setVisibleClues(new ArrayList<>());
            state.setVisiblePortals(new ArrayList<>());
            setSoloAgentLocation(logic, "istanbul");
            logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));
            logic.setSkillCheckService(scriptedSuccessSkillCheck(0));

            logic.decideNextStep();
            GamePlayer akachi = getSoloAgent(logic);
            akachi.getAssets().clear();
            akachi.getAssets().add("asset21");
            akachi.setCurrentHealth(3);
            akachi.setCurrentSanity(3);
            akachi.resetSkillBonuses();
            akachi.addSkillBonus("observation", 1 - akachi.getBaseObservation()); // effective observation = 1 -> 1 - 2 = 1 die

            logic.decideNextStep();
            logic.applyAgentAnswer("human-1", "REST");
            EhDecision boxDecision = logic.decideNextStep();
            assertEquals("rest_puzzle_box", boxDecision.getInterraction().getContext().get("phase"));
            assertEquals(1, boxDecision.getInterraction().getContext().get("puzzleBoxPool"),
                    "Observation 1 - 2 must clamp to minimum 1 die");

            logic.applyAgentAnswer("human-1", EhLogic.PUZZLE_BOX_OPEN);
            // Akachi holds clues/focus -> offered reroll! Accept failure without rerolling.
            EhDecision rerollDecision = logic.decideNextStep();
            assertEquals("rest_puzzle_box_reroll", rerollDecision.getInterraction().getContext().get("phase"));
            assertTrue(rerollDecision.getInterraction().getOptions().contains(EhLogic.PUZZLE_BOX_ACCEPT_FAIL));
            logic.applyAgentAnswer("human-1", EhLogic.PUZZLE_BOX_ACCEPT_FAIL);
            assertTrue(akachi.getAssets().contains("asset21"), "failed check must keep Шкатулка с секретом");
            assertTrue(akachi.getArtifacts().isEmpty(), "failed check must not grant artifact");
            assertTrue(state.getLastPrompt().contains("провалена") && state.getLastPrompt().contains("остаётся у сыщика"),
                    "must report failed check in Russian: " + state.getLastPrompt());
            assertEquals(1, logic.decideNextStep().getInterraction().getContext().get("remainingActions"),
                    "REST completes even when puzzle box check fails");
        }

        // Scenario B: Player declines opening (PUZZLE_BOX_SKIP / CANCEL) -> box kept, REST completes without skipping actions!
        {
            EhState state = new EhState();
            EhLogic logic = createSoloAkachi(state, "azathoth");
            state.clearBoardMonsters();
            state.setVisibleClues(new ArrayList<>());
            state.setVisiblePortals(new ArrayList<>());
            setSoloAgentLocation(logic, "istanbul");
            logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));

            logic.decideNextStep();
            GamePlayer akachi = getSoloAgent(logic);
            akachi.getAssets().clear();
            akachi.getAssets().add("asset21");
            akachi.resetSkillBonuses();
            akachi.addSkillBonus("observation", 5 - akachi.getBaseObservation()); // effective observation = 5 -> 5 - 2 = 3 dice

            logic.decideNextStep();
            logic.applyAgentAnswer("human-1", "REST");
            EhDecision boxDecision = logic.decideNextStep();
            assertEquals(3, boxDecision.getInterraction().getContext().get("puzzleBoxPool"),
                    "Observation 5 - 2 = 3 dice");
            logic.applyAgentAnswer("human-1", "CANCEL");
            assertTrue(akachi.getAssets().contains("asset21"));
            assertTrue(state.getLastPrompt().contains("не открывалась"), "prompt=" + state.getLastPrompt());
            assertEquals(1, logic.decideNextStep().getInterraction().getContext().get("remainingActions"),
                    "CANCEL inside puzzle box rest dialog must finish REST, not skip remaining actions");
        }

        // Scenario C: Mythos forbids REST -> neither healing nor puzzle box triggers.
        {
            EhState state = new EhState();
            EhLogic logic = createSoloAkachi(state, "azathoth");
            state.clearBoardMonsters();
            setSoloAgentLocation(logic, "istanbul");
            logic.decideNextStep();
            GamePlayer akachi = getSoloAgent(logic);
            akachi.getAssets().clear();
            akachi.getAssets().add("asset21");
            akachi.setCurrentHealth(2);
            state.setMythosRestForbidden(true);
            logic.decideNextStep();
            logic.applyAgentAnswer("human-1", "REST");
            assertEquals(2, akachi.getCurrentHealth(), "forbidden REST must not heal");
            assertNotEquals("rest_puzzle_box", logic.decideNextStep().getInterraction().getContext().get("phase"),
                    "forbidden REST must not prompt puzzle box");
        }
    }

    @Test
    void kingJamesBibleOnRestRestoresAdditionalSanityAndYellowMyth02LogIsCleanRu() {
        // Part 1: asset20 (Библия короля Якова) grants +1 extra Sanity on REST
        {
            EhState state = new EhState();
            EhLogic logic = createSoloAkachi(state, "azathoth");
            state.clearBoardMonsters();
            state.setVisibleClues(new ArrayList<>());
            state.setVisiblePortals(new ArrayList<>());
            setSoloAgentLocation(logic, "istanbul");
            logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));

            logic.decideNextStep();
            GamePlayer akachi = getSoloAgent(logic);
            akachi.getAssets().clear();
            akachi.getAssets().add("asset20");
            akachi.setCurrentHealth(3);
            akachi.setCurrentSanity(2);
            logic.decideNextStep();
            logic.applyAgentAnswer("human-1", "REST");
            assertEquals(4, akachi.getCurrentHealth());
            assertEquals(4, akachi.getCurrentSanity(), "Библия короля Якова restores +1 additional Sanity on REST");
            assertTrue(state.getLastPrompt().contains("Библии короля Якова"),
                    "prompt must mention King James Bible bonus: " + state.getLastPrompt());
        }

        // Part 2: yellow_myth_02 + condition24 Reckoning produces clean Russian log without raw reckoning tokens or feminine agreement error
        {
            EhState state = new EhState();
            EhLogic logic = createSoloAkachi(state, "azathoth");
            state.clearBoardMonsters();
            state.setVisibleClues(new ArrayList<>());
            state.setVisiblePortals(new ArrayList<>());
            setSoloAgentLocation(logic, "istanbul");
            logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_02"))));

            enterEncounterPhaseSolo(logic, "istanbul");
            GamePlayer akachi = getSoloAgent(logic);
            akachi.getConditionIds().clear();
            akachi.getConditionIds().add("condition24");
            akachi.setCurrentHealth(5);
            akachi.setCurrentSanity(5);
            logic.applyAgentAnswer("human-1", EhLogic.CONTACT_PASS);
            // Akachi holds Благословение (condition24), so yellow_myth_02 asks MYTHOS_SELECT:discard:bless vs MYTHOS_SELECT:all_lose_health_sanity:2.
            EhDecision mythChoice = logic.decideNextStep();
            assertEquals("mythos_choice", mythChoice.getInterraction().getContext().get("phase"));
            assertTrue(mythChoice.getInterraction().getOptions().contains(EhLogic.MYTHOS_SELECT_PREFIX + "all_lose_health_sanity:2"),
                    "yellow_myth_02 must offer losing 2 HP & 2 Sanity: " + mythChoice.getInterraction().getOptions());
            logic.applyAgentAnswer("human-1", EhLogic.MYTHOS_SELECT_PREFIX + "all_lose_health_sanity:2");
            String text = state.getLastPrompt();
            assertTrue(text.contains("бросок кубика пройден (успехов: 1)") || text.contains("бросок кубика провален (успехов: 0)"),
                    "die roll agreement must be masculine: " + text);
            assertFalse(text.contains("бросок кубика пройдена") || text.contains("бросок кубика провалена"),
                    "must not say feminine 'бросок кубика пройдена'/'провалена': " + text);
            assertFalse(text.contains("reckoning:gain_health_sanity_2:"),
                    "must not leak raw reckoning token: " + text);
            int firstIdx = text.indexOf("все сыщики теряют 2 здоровья и 2 рассудка");
            int lastIdx = text.lastIndexOf("все сыщики теряют 2 здоровья и 2 рассудка");
            assertTrue(firstIdx >= 0 && firstIdx == lastIdx,
                    "must not duplicate 'все сыщики теряют 2 здоровья и 2 рассудка': " + text);
        }
    }

    @Test
    void otherWorldGateContact04OffersClueAndFocusRerollOnFailAndClueRerollClosesGate() {
        // Exact user scenario from test/test-log1.txt L88-95:
        // Akachi enters gate in Arkham, draws another/contact04 («Затерянная Каркоза»: lore-1), first roll fails [2,3,3],
        // holds 2 clues (clue15, clue27) & 1 focus -> MUST offer Clue/Focus reroll, and rerolling with clue27 -> 6 closes the gate!
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        state.setDoom(1); // closing gate lowers Doom 1 -> 0; after Mythos Omen (+1) Doom must be 1 (not 2)!
        setSoloAgentLocation(logic, "arkham");
        state.getVisiblePortals().add(new Portal("arkham", "", "", "red"));
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));

        enterEncounterPhaseSolo(logic, "arkham");
        getSoloAgent(logic).getClues().clear();
        getSoloAgent(logic).getClues().add("clue15");
        getSoloAgent(logic).getClues().add("clue27");
        getSoloAgent(logic).setFocusTokens(1);
        getSoloAgent(logic).getConditionIds().clear();
        logic.setContactDeckService(new ContactDeckService() {
            @Override
            public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
                return new ContactDraw("another", "contact04", "assets/contact/another/contact04.png");
            }
        });
        // Call 1 (initial lore-1, 3 dice) fails [2, 3, 3]; Call 2 (1-die reroll) rolls [6]!
        logic.setSkillCheckService(scriptedSequenceSkillCheck(List.of(2, 3, 3), List.of(6)));

        EhDecision enc = logic.decideNextStep();
        assertTrue(enc.getInterraction().getOptions().contains(EhLogic.CONTACT_OTHER_WORLD_GATE));
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_OTHER_WORLD_GATE);

        EhDecision rerollDecision = logic.decideNextStep();
        assertEquals("contact_skill_reroll", rerollDecision.getInterraction().getContext().get("phase"));
        assertEquals(List.of(2, 3, 3), rerollDecision.getInterraction().getContext().get("currentRolls"));
        assertTrue(rerollDecision.getInterraction().getOptions().contains(EhLogic.CONTACT_REROLL_CLUE_PREFIX + "2"),
                "must offer clue reroll on die #3: " + rerollDecision.getInterraction().getOptions());
        assertTrue(rerollDecision.getInterraction().getOptions().contains(EhLogic.CONTACT_REROLL_FOCUS_PREFIX + "0"),
                "must offer focus reroll on die #1: " + rerollDecision.getInterraction().getOptions());
        assertTrue(rerollDecision.getInterraction().getOptions().contains(EhLogic.CONTACT_REROLL_ACCEPT_FAIL));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> labels = (List<Map<String, Object>>) rerollDecision.getInterraction().getContext().get("optionLabels");
        assertTrue(labels.stream().anyMatch(m -> (EhLogic.CONTACT_REROLL_CLUE_PREFIX + "2").equals(m.get("id"))
                        && String.valueOf(m.get("label")).contains("Перебросить кубик #3")
                        && String.valueOf(m.get("label")).contains("улику")),
                "clue reroll label must be in Russian: " + labels);
        assertTrue(labels.stream().anyMatch(m -> (EhLogic.CONTACT_REROLL_FOCUS_PREFIX + "0").equals(m.get("id"))
                        && String.valueOf(m.get("label")).contains("фокус")),
                "focus reroll label must be in Russian: " + labels);

        // Spend clue27 to reroll die #3 -> rolls 6 -> succeeds, closes the gate, gains +2 clues from contact04!
        logic.applyAgentAnswer("human-1", EhLogic.CONTACT_REROLL_CLUE_PREFIX + "2");
        assertTrue(getSoloAgent(logic).getClues().contains("clue15"), "clue15 must remain in hand");
        assertTrue(state.getVisiblePortals().stream().noneMatch(p -> "arkham".equalsIgnoreCase(p.getCityId())),
                "rerolling to success on another/contact04 must close the gate in Arkham");
        assertEquals(1, state.getDoom(), "closing gate lowered Doom 1 -> 0 before Mythos Omen +1");
        String fullLog = String.join("\n", state.getGameLog());
        assertTrue(fullLog.contains("Контакт в Ином мире"),
                "must label Other World contact in Russian: " + fullLog);
        assertTrue(fullLog.contains("Переброс кубика #3 за улику (clue27): 3 -> 6"),
                "must log exact reroll with clue id: " + fullLog);
        assertTrue(fullLog.contains("Врата закрыты (безысходность -1)"),
                "must report closed gate in Russian: " + fullLog);
    }

    @Test
    void otherWorldGateContactSupportsMultipleClueRerollsFocusRerollAndAcceptFail() {
        // Scenario A: Two clues spent one by one until exhausted -> automatically resolves fail branch without stalling.
        {
            EhState state = new EhState();
            EhLogic logic = createSoloAkachi(state, "azathoth");
            state.clearBoardMonsters();
            state.setVisibleClues(new ArrayList<>());
            state.setVisiblePortals(new ArrayList<>());
            state.setDoom(5);
            setSoloAgentLocation(logic, "arkham");
            state.getVisiblePortals().add(new Portal("arkham", "", "", "red"));
            logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));

            enterEncounterPhaseSolo(logic, "arkham");
            getSoloAgent(logic).getClues().clear();
            getSoloAgent(logic).getClues().add("clue15");
            getSoloAgent(logic).getClues().add("clue27");
            getSoloAgent(logic).setFocusTokens(0);
            getSoloAgent(logic).getConditionIds().clear();
            logic.setContactDeckService(new ContactDeckService() {
                @Override
                public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
                    return new ContactDraw("another", "contact04", "assets/contact/another/contact04.png");
                }
            });
            // Call 1: lore-1 fails [2, 3, 3]; Call 2: reroll 1 -> 2 (fail); Call 3: reroll 2 -> 3 (out of clues -> auto fail);
            // Call 4: section 3 influence passes [6, 6]
            logic.setSkillCheckService(scriptedSequenceSkillCheck(
                    List.of(2, 3, 3), List.of(2), List.of(3), List.of(6, 6)));

            logic.decideNextStep();
            logic.applyAgentAnswer("human-1", EhLogic.CONTACT_OTHER_WORLD_GATE);
            assertEquals("contact_skill_reroll", logic.decideNextStep().getInterraction().getContext().get("phase"));

            // Reroll #1 with clue27 -> still fails, still has clue15 -> stays in contact_skill_reroll!
            logic.applyAgentAnswer("human-1", EhLogic.CONTACT_REROLL_CLUE_PREFIX + "0");
            assertEquals("contact_skill_reroll", logic.decideNextStep().getInterraction().getContext().get("phase"));
            assertEquals(1, getSoloAgent(logic).getClues().size());

            // Reroll #2 with clue15 -> out of clues -> automatically resolves section 3 (fail branch) and advances!
            logic.applyAgentAnswer("human-1", EhLogic.CONTACT_REROLL_CLUE_PREFIX + "1");
            assertTrue(getSoloAgent(logic).getClues().isEmpty(), "both clues spent");
            assertTrue(state.getVisiblePortals().stream().anyMatch(p -> "arkham".equalsIgnoreCase(p.getCityId())),
                    "gate stays open when rerolls still fail");
            assertTrue(state.getLastPrompt().contains("Переброс кубика #1 за улику (clue27)")
                            && state.getLastPrompt().contains("Переброс кубика #2 за улику (clue15)")
                            && state.getLastPrompt().contains("успех второй проверки"),
                    "must log both rerolls and section 3 result: " + state.getLastPrompt());
        }

        // Scenario B: Focus reroll succeeds when 0 clues and 1 focus held.
        {
            EhState state = new EhState();
            EhLogic logic = createSoloAkachi(state, "azathoth");
            state.clearBoardMonsters();
            state.setVisibleClues(new ArrayList<>());
            state.setVisiblePortals(new ArrayList<>());
            state.setDoom(5);
            setSoloAgentLocation(logic, "arkham");
            state.getVisiblePortals().add(new Portal("arkham", "", "", "red"));
            logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));

            enterEncounterPhaseSolo(logic, "arkham");
            getSoloAgent(logic).getClues().clear();
            getSoloAgent(logic).setFocusTokens(1);
            getSoloAgent(logic).getConditionIds().clear();
            logic.setContactDeckService(new ContactDeckService() {
                @Override
                public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
                    return new ContactDraw("another", "contact04", "assets/contact/another/contact04.png");
                }
            });
            logic.setSkillCheckService(scriptedSequenceSkillCheck(List.of(2, 3, 3), List.of(6)));

            logic.decideNextStep();
            logic.applyAgentAnswer("human-1", EhLogic.CONTACT_OTHER_WORLD_GATE);
            EhDecision reroll = logic.decideNextStep();
            assertEquals("contact_skill_reroll", reroll.getInterraction().getContext().get("phase"));
            assertTrue(reroll.getInterraction().getOptions().contains(EhLogic.CONTACT_REROLL_FOCUS_PREFIX + "1"));
            assertFalse(reroll.getInterraction().getOptions().contains(EhLogic.CONTACT_REROLL_CLUE_PREFIX + "1"),
                    "no clues -> no clue reroll options");

            logic.applyAgentAnswer("human-1", EhLogic.CONTACT_REROLL_FOCUS_PREFIX + "1");
            assertEquals(0, getSoloAgent(logic).getFocusTokens(), "focus token spent on reroll");
            String fullLog = String.join("\n", state.getGameLog());
            assertTrue(fullLog.contains("Переброс кубика #2 за фокус: 3 -> 6"),
                    "must log focus reroll in Russian: " + fullLog);
            assertTrue(fullLog.contains("Врата закрыты (безысходность -1)"),
                    "must report gate closed after focus reroll: " + fullLog);
        }

        // Scenario C: Player chooses CONTACT_REROLL_ACCEPT_FAIL (or timeout) -> clues/focus untouched, failure resolves & advances.
        {
            EhState state = new EhState();
            EhLogic logic = createSoloAkachi(state, "azathoth");
            state.clearBoardMonsters();
            state.setVisibleClues(new ArrayList<>());
            state.setVisiblePortals(new ArrayList<>());
            state.setDoom(5);
            setSoloAgentLocation(logic, "arkham");
            state.getVisiblePortals().add(new Portal("arkham", "", "", "red"));
            logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));

            enterEncounterPhaseSolo(logic, "arkham");
            getSoloAgent(logic).getClues().clear();
            getSoloAgent(logic).getClues().add("clue15");
            getSoloAgent(logic).setFocusTokens(1);
            getSoloAgent(logic).getConditionIds().clear();
            logic.setContactDeckService(new ContactDeckService() {
                @Override
                public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
                    return new ContactDraw("another", "contact04", "assets/contact/another/contact04.png");
                }
            });
            logic.setSkillCheckService(scriptedSequenceSkillCheck(List.of(2, 3, 3), List.of(5, 6)));

            logic.decideNextStep();
            logic.applyAgentAnswer("human-1", EhLogic.CONTACT_OTHER_WORLD_GATE);
            assertEquals("contact_skill_reroll", logic.decideNextStep().getInterraction().getContext().get("phase"));
            logic.applyAgentAnswer("human-1", EhLogic.CONTACT_REROLL_ACCEPT_FAIL);
            assertEquals(1, getSoloAgent(logic).getClues().size(), "accept fail must not spend clues");
            assertEquals(1, getSoloAgent(logic).getFocusTokens(), "accept fail must not spend focus");
            assertTrue(state.getLastPrompt().contains("успех второй проверки"),
                    "must proceed to section 3 after accepting failure: " + state.getLastPrompt());
            assertTrue(state.getGameLog().stream().anyMatch(l -> l.contains("yellow_myth_13")),
                    "must finish encounter and advance into Mythos phase: " + state.getGameLog());
        }
    }

    @Test
    void puzzleBoxOnRestOffersClueRerollOnFailAndSucceedsOnReroll() {
        EhState state = new EhState();
        EhLogic logic = createSoloAkachi(state, "azathoth");
        state.clearBoardMonsters();
        state.setVisibleClues(new ArrayList<>());
        state.setVisiblePortals(new ArrayList<>());
        setSoloAgentLocation(logic, "istanbul");
        logic.setMythosDeckForTest(new ArrayList<>(List.of(mythosCardById("yellow_myth_13"))));

        logic.decideNextStep();
        GamePlayer akachi = getSoloAgent(logic);
        akachi.getAssets().clear();
        akachi.getArtifacts().clear();
        akachi.getAssets().add("asset21");
        akachi.getClues().clear();
        akachi.getClues().add("clue15");
        akachi.setFocusTokens(0);
        akachi.resetSkillBonuses();

        // Call 1 (Observation - 2, 1 die) fails [2]; Call 2 (reroll 1 die) rolls [6]!
        logic.setSkillCheckService(scriptedSequenceSkillCheck(List.of(2), List.of(6)));

        logic.decideNextStep();
        logic.applyAgentAnswer("human-1", "REST");
        assertEquals("rest_puzzle_box", logic.decideNextStep().getInterraction().getContext().get("phase"));
        logic.applyAgentAnswer("human-1", EhLogic.PUZZLE_BOX_OPEN);

        EhDecision reroll = logic.decideNextStep();
        assertEquals("rest_puzzle_box_reroll", reroll.getInterraction().getContext().get("phase"));
        assertTrue(reroll.getInterraction().getOptions().contains(EhLogic.PUZZLE_BOX_REROLL_CLUE_PREFIX + "0"));

        logic.applyAgentAnswer("human-1", EhLogic.PUZZLE_BOX_REROLL_CLUE_PREFIX + "0");
        assertTrue(akachi.getClues().isEmpty(), "clue15 spent on puzzle box reroll");
        assertFalse(akachi.getAssets().contains("asset21"), "puzzle box discarded after reroll success");
        assertEquals(1, akachi.getArtifacts().size(), "artifact gained after reroll success");
        assertTrue(state.getLastPrompt().contains("Переброс кубика #1 за улику (clue15): 2 -> 6")
                        && state.getLastPrompt().contains("Получен артефакт:"),
                "must report reroll success and gained artifact: " + state.getLastPrompt());
    }

    @SafeVarargs
    private static SkillCheckService scriptedSequenceSkillCheck(List<Integer>... sequences) {
        return new SkillCheckService() {
            int call = 0;
            @Override
            public SkillCheckResult rollWithConditionRules(String invId, String checkType, int diceCount,
                                                           java.util.Collection<String> activeConditions,
                                                           AbilityRuntime runtime, Random rng) {
                List<Integer> seq = sequences[Math.min(call++, sequences.length - 1)];
                List<Integer> rolls = new ArrayList<>(seq);
                int succ = 0;
                for (int r : rolls) {
                    if (r >= 5) {
                        succ++;
                    }
                }
                return new SkillCheckResult(rolls.size(), rolls, succ, List.of(5, 6), List.of());
            }
        };
    }

    private static SkillCheckService scriptedSuccessSkillCheck(int successes) {
        return new SkillCheckService() {
            @Override
            public SkillCheckResult rollWithConditionRules(String invId, String checkType, int diceCount,
                                                           java.util.Collection<String> activeConditions,
                                                           AbilityRuntime runtime, Random rng) {
                int n = Math.max(1, diceCount);
                List<Integer> rolls = new ArrayList<>(Collections.nCopies(n, 1));
                int hit = Math.min(n, Math.max(0, successes));
                for (int i = 0; i < hit; i++) {
                    rolls.set(i, 6);
                }
                return new SkillCheckResult(n, rolls, hit, List.of(5, 6), List.of());
            }
        };
    }
}
