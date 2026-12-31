package com.eldritch.game;

import com.eldritch.logic.BoardMonster;
import com.eldritch.logic.EhState;
import com.eldritch.logic.player.GamePlayer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReckoningExecutorTest {

    @Test
    void ancientOneReckoningIncreasesDoom() {
        RecordingOps ops = new RecordingOps();
        List<String> log = new ArrayList<>();
        new ReckoningExecutor().executeAncientOneReckoning("increase_doom:2", ops, log);
        assertEquals(2, ops.doomIncreased);
        assertTrue(log.stream().anyMatch(s -> s.contains("ancient_one:increase_doom")));
    }

    @Test
    void miGoReckoningMovesMonsterToClueLocationAndDiscardsIt() {
        RecordingOps ops = new RecordingOps();
        ops.nearestClueLocation = "london";
        List<String> log = new ArrayList<>();
        BoardMonster miGo = new BoardMonster("m1@arkham#0", "monster27", "arkham", 3);

        new ReckoningExecutor().executeMonsterReckoning(
                miGo,
                "move_to_nearest_location_with_clue_and_discard_clue",
                ops,
                log);

        assertEquals("london", miGo.getLocationId(), "the monster must move to the Clue");
        assertEquals("london", ops.discardedClueLocation, "that Clue must be discarded");
        assertTrue(log.stream().anyMatch(s -> s.contains("move_to_clue")),
                "the movement must be logged");
    }

    /** With no Clue anywhere the Reckoning is a no-op rather than a move to nowhere. */
    @Test
    void miGoReckoningWithoutAnyClueDoesNothing() {
        RecordingOps ops = new RecordingOps();
        ops.nearestClueLocation = null;
        List<String> log = new ArrayList<>();
        BoardMonster miGo = new BoardMonster("m1@arkham#0", "monster27", "arkham", 3);

        new ReckoningExecutor().executeMonsterReckoning(
                miGo,
                "move_to_nearest_location_with_clue_and_discard_clue",
                ops,
                log);

        assertEquals("arkham", miGo.getLocationId(), "the monster must stay put");
        assertNull(ops.discardedClueLocation, "no Clue may be discarded");
        assertTrue(log.stream().anyMatch(s -> s.contains("no_clue_location")));
    }

    /** The Shoggoth restores its own Health; both spellings of the token must reach that handler. */
    @Test
    void shoggothReckoningHealsTheMonsterNotTheInvestigator() {
        for (String token : List.of("monster_recover_health", "recover_health")) {
            RecordingOps ops = new RecordingOps();
            List<String> log = new ArrayList<>();
            BoardMonster shoggoth = new BoardMonster("m1@arkham#0", "monster32", "arkham", 4);

            new ReckoningExecutor().executeMonsterReckoning(shoggoth, token, ops, log);

            assertTrue(ops.monsterHealed, "the monster must be healed for token " + token);
            assertTrue(log.stream().anyMatch(s -> s.contains("recover_health")),
                    "the heal must be logged for token " + token);
        }
    }

    /**
     * Cthylla (monster08): the Reckoning reads «Глубоководный нападает из засады на ближайшего
     * сыщика», so a Deep One is spawned where Cthylla stands. Before this token was implemented the
     * entry was logged as {@code unsupported} and nothing happened at all.
     */
    @Test
    void cthyllaReckoningSpawnsADeepOneAtItsOwnLocation() {
        RecordingOps ops = new RecordingOps();
        List<String> log = new ArrayList<>();
        BoardMonster cthylla = new BoardMonster("m1@innsmouth#0", "monster08", "innsmouth", 4);

        new ReckoningExecutor().executeMonsterReckoning(
                cthylla, "ambush_nearest:deepwater", ops, log);

        assertEquals("monster13", ops.spawnedMonsterKey, "the Deep One is monster13");
        assertEquals("innsmouth", ops.spawnedAtLocation, "it spawns where Cthylla is");
        assertTrue(log.stream().noneMatch(s -> s.contains("unsupported")),
                "the token must be supported, not silently ignored");
    }

    /**
     * Nug (monster22): the Reckoning reads «Выложите 1 улику в эту локацию» — a Clue is placed on the
     * monster's location rather than the Ghoul that the entry used to spawn.
     */
    @Test
    void nugReckoningPlacesAClueOnItsOwnLocation() {
        RecordingOps ops = new RecordingOps();
        List<String> log = new ArrayList<>();
        BoardMonster nug = new BoardMonster("m1@dunwich#0", "monster22", "dunwich", 4);

        new ReckoningExecutor().executeMonsterReckoning(
                nug, "place_clue_at_monster_location", ops, log);

        // The double reports its monster location as "loc", so the Clue must land exactly there.
        assertEquals("loc", ops.placedClueLocation, "the Clue goes on Nug's location");
        assertNull(ops.spawnedMonsterKey, "no monster may be spawned by this Reckoning");
        assertTrue(log.stream().anyMatch(s -> s.contains("place_clue")),
                "the placement must be logged");
    }

    /**
     * Dunwich Horror (monster15): «Бросьте 1 кубик. Если результат меньше или равен [число сыщиков],
     * откройте 1 врата». With 4 investigators a roll of 4 opens a gate and a roll of 5 does not.
     */
    @Test
    void dunwichHorrorOpensAGateWhenTheRollDoesNotExceedInvestigators() {
        // Roll 4 against 4 investigators: 4 <= 4, so a gate opens.
        RecordingOps hit = new RecordingOps();
        hit.nextRoll = 4;
        hit.investigatorCount = 4;
        List<String> hitLog = new ArrayList<>();
        new ReckoningExecutor().executeMonsterReckoning(
                new BoardMonster("m1@dunwich#0", "monster15", "dunwich", 4),
                "test_die_le_investigators_count_then_open_gate", hit, hitLog);
        assertEquals("loc", hit.openedGateLocation, "a gate must open on a tie");
        assertTrue(hitLog.stream().noneMatch(s -> s.contains("unsupported")));

        // Roll 5 against 4 investigators: 5 > 4, so nothing happens.
        RecordingOps miss = new RecordingOps();
        miss.nextRoll = 5;
        miss.investigatorCount = 4;
        new ReckoningExecutor().executeMonsterReckoning(
                new BoardMonster("m1@dunwich#0", "monster15", "dunwich", 4),
                "test_die_le_investigators_count_then_open_gate", miss, new ArrayList<>());
        assertNull(miss.openedGateLocation, "no gate may open above the threshold");
    }

    @Test
    void monsterTestDie12IncreasesDoom() {
        RecordingOps ops = new RecordingOps();
        ops.nextRoll = 2;
        List<String> log = new ArrayList<>();
        BoardMonster monster = new BoardMonster("m1@loc#0", "monster12", "loc", 2);
        new ReckoningExecutor().executeMonsterReckoning(
                monster,
                "test_die_1_2_increase_doom_1",
                ops,
                log);
        assertEquals(1, ops.doomIncreased);
        assertTrue(log.stream().anyMatch(s -> s.contains("increase_doom")));
    }

    @Test
    void conditionReckoningFailureLosesSanity() {
        RecordingOps ops = new RecordingOps();
        ops.testSuccesses = 0;
        Condition condition = new Condition(
                "condition06",
                "paranoia",
                null,
                null,
                null,
                null,
                "will",
                null,
                "lose_sanity_2",
                "keep",
                null,
                null,
                null,
                null,
                "madness",
                "");
        List<String> log = new ArrayList<>();
        new ReckoningExecutor().executeConditionReckoning(ops.agent, condition, ops, log);
        assertEquals(2, ops.sanityLost);
    }

    /**
     * Regression: a bare choice separator ({@code "|"}) used to make
     * {@code executeConditionToken} recurse on itself until {@link StackOverflowError}, because
     * {@code firstChoice("|")} returns {@code "|"} (no progress).
     */
    @Test
    void bareChoiceSeparatorDoesNotRecurseForever() {
        RecordingOps ops = new RecordingOps();
        List<String> log = new ArrayList<>();
        new ReckoningExecutor().executeConditionReckoning(
                ops.agent, choiceCondition("condition99", "|"), ops, log);
        // Reaching this line is the assertion: no StackOverflowError. The separator resolves to
        // nothing, so no effect is applied.
        assertEquals(0, ops.sanityLost);
        assertEquals(0, ops.healthLost);
        assertFalse(ops.cluesDiscarded);
    }

    /** Both a leading and a trailing separator must be tolerated, and the inner token still runs. */
    @Test
    void leadingAndTrailingSeparatorsAreTolerated() {
        RecordingOps ops = new RecordingOps();
        new ReckoningExecutor().executeConditionReckoning(
                ops.agent, choiceCondition("condition98", "discard_all_clues|"), ops, new ArrayList<>());
        assertTrue(ops.cluesDiscarded, "the token before the trailing separator must resolve");
    }

    /**
     * Builds a condition whose only reckoning text is {@code reckoningchoice}.
     * Constructor order: id, name, action, basetest, basesuccess, basefailure, reckoningtest,
     * reckoningsuccess, reckoningfailure, reckoningfinal, debuff, buff, contact, reckoningchoice,
     * classification, description.
     */
    private static Condition choiceCondition(String id, String reckoningChoice) {
        return new Condition(
                id, "separator", null, null, null, null, null, null, null, null,
                null, null, null, reckoningChoice, "obstacle", "");
    }

    /** condition21 (Тёмная сделка) reckoningfailure=devoured must devour the investigator. */
    @Test
    void darkPactDevouredReckoningDevoursInvestigator() {
        RecordingOps ops = new RecordingOps();
        ops.testSuccesses = 0;
        Condition darkPact = new Condition(
                "condition21", "dark_pact", null, null, null, null,
                "die_2_3_4_5_6", null, "devoured", null,
                null, null, null, null, "pact", "");
        new ReckoningExecutor().executeConditionReckoning(ops.agent, darkPact, ops, new ArrayList<>());
        assertEquals(1, ops.devoured.size(), "dark pact failure must devour, not silently no-op");
        assertEquals("p1", ops.devoured.get(0));
    }

    @Test
    void detainedConditionReckoningLogsExactSpentClueId() {
        RecordingOps ops = new RecordingOps();
        ops.agent.getClues().add("clue15");
        ops.agent.getClues().add("clue26");
        Condition detained28 = new Condition(
                "condition28", "detained", null, null, null, null,
                "spend_clue|influence-1", null, "lose_health_2&lose_sanity_2", "discard",
                null, null, null, null, "obstacle", "");
        List<String> log = new ArrayList<>();
        new ReckoningExecutor().executeConditionReckoning(ops.agent, detained28, ops, log);
        assertTrue(ops.agent.getClues().contains("clue15") && !ops.agent.getClues().contains("clue26"));
        assertTrue(log.contains("reckoning:condition:condition28:spent_clue:clue26"),
                "must log exact spent clue id in reckoning: " + log);
    }

    /**
     * The «имущество» reckoning step (Spec/0_EH_rules.txt L873–874) must run without side effects while
     * {@code assets.properties} declares no {@code reckoning=} text, and must not throw.
     */
    @Test
    void assetReckoningStepIsSafeAndNoOpWithoutAssetReckoningText() {
        RecordingOps ops = new RecordingOps();
        List<String> log = new ArrayList<>();
        new ReckoningExecutor().executeAssetReckoning(
                ops.agent, List.of("asset01", "artifact02"), ops, log);
        assertTrue(log.isEmpty(), "no asset reckoning text in data yet, so nothing is logged");
        // Null / empty inputs must be tolerated.
        new ReckoningExecutor().executeAssetReckoning(ops.agent, List.of(), ops, log);
        new ReckoningExecutor().executeAssetReckoning(ops.agent, null, ops, log);
        new ReckoningExecutor().executeAssetReckoning(null, List.of("asset01"), ops, log);
        assertTrue(log.isEmpty());
    }


    @Test
    void processReckoningDiscardsAndFillsReserve() {
        RecordingOps ops = new RecordingOps();
        EhState.ActiveMythosProcess process = new EhState.ActiveMythosProcess(
                "green_myth_09",
                "green",
                "on_enter:discard_all_reserve&reserve_forbidden",
                "discard&fill_reserve:4_top_assets",
                0);
        List<String> log = new ArrayList<>();
        new ReckoningExecutor().executeProcessReckoning(
                process,
                "discard&fill_reserve:4_top_assets",
                ops,
                log);
        assertTrue(ops.processDiscarded);
        assertEquals(4, ops.reserveFilled);
    }

    @Test
    void conditionDieRangeReckoningTestsUseDieRollNotSkillCheck() {
        // Dark Pact (condition21): die_2_3_4_5_6 -> roll 1 fails (devoured), roll 2 passes (survives)
        Condition darkPact = new Condition(
                "condition21", "dark_pact", null, null, null, null,
                "die_2_3_4_5_6", null, "devoured", null,
                null, null, null, null, "pact", "");

        RecordingOps failOps = new RecordingOps();
        failOps.nextRoll = 1;
        new ReckoningExecutor().executeConditionReckoning(failOps.agent, darkPact, failOps, new ArrayList<>());
        assertEquals(List.of("p1"), failOps.devoured, "Dark Pact must fail on roll 1");

        RecordingOps passOps = new RecordingOps();
        passOps.nextRoll = 2;
        new ReckoningExecutor().executeConditionReckoning(passOps.agent, darkPact, passOps, new ArrayList<>());
        assertTrue(passOps.devoured.isEmpty(), "Dark Pact must pass on roll 2 without invoking skill test");

        // Blessing (condition22): die_3_4_5_6 -> roll 3 succeeds (discard_any_monster), roll 2 fails (discard)
        Condition bless = new Condition(
                "condition22", "bless", null, null, null, null,
                "die_3_4_5_6", "discard_any_monster", "discard", "keep",
                null, null, null, null, "boon", "");
        RecordingOps blessHit = new RecordingOps();
        blessHit.nextRoll = 3;
        List<String> blessLog = new ArrayList<>();
        new ReckoningExecutor().executeConditionReckoning(blessHit.agent, bless, blessHit, blessLog);
        assertTrue(blessLog.stream().anyMatch(s -> s.contains("discard_any_monster")));

        // Curse (condition16): die_4_5_6 -> roll 4 passes, roll 3 fails
        Condition curse = new Condition(
                "condition16", "cursed", null, null, null, null,
                "die_4_5_6", "discard", null, "keep",
                null, null, null, null, "affliction", "");
        RecordingOps curseMiss = new RecordingOps();
        curseMiss.nextRoll = 3;
        List<String> curseLog = new ArrayList<>();
        new ReckoningExecutor().executeConditionReckoning(curseMiss.agent, curse, curseMiss, curseLog);
        assertTrue(curseLog.stream().noneMatch(s -> s.contains("final:discard")));
    }

    private static final class RecordingOps implements ReckoningGameOps {
        int nextRoll = 1;
        int testSuccesses = 1;
        int doomIncreased;
        int sanityLost;
        int healthLost;
        boolean monsterHealed;
        String nearestClueLocation;
        String discardedClueLocation;
        String placedClueLocation;
        String spawnedMonsterKey;
        String spawnedAtLocation;
        String openedGateLocation;
        int investigatorCount;
        boolean cluesDiscarded;
        final List<String> devoured = new ArrayList<>();
        boolean processDiscarded;
        int reserveFilled;
        final GamePlayer agent = new StubAgent("p1");

        @Override
        public boolean forceAllDiceOnes() {
            return false;
        }

        @Override
        public List<GamePlayer> allInvestigators() {
            return List.of(agent);
        }

        @Override
        public List<GamePlayer> investigatorsAtMonsterLocation(BoardMonster monster) {
            return List.of(agent);
        }

        @Override
        public List<GamePlayer> investigatorsAtOrAdjacentTo(String locationId) {
            return List.of(agent);
        }

        @Override
        public List<GamePlayer> investigatorsInCity() {
            return List.of(agent);
        }

        @Override
        public GamePlayer closestInvestigatorTo(String locationId) {
            return agent;
        }

        @Override
        public void loseHealth(GamePlayer agent, int amount) {
            healthLost += amount;
        }

        @Override
        public void loseSanity(GamePlayer agent, int amount) {
            sanityLost += amount;
        }

        @Override
        public void increaseDoom(int amount) {
            doomIncreased += amount;
        }

        @Override
        public int rollDie() {
            return nextRoll;
        }

        @Override
        public int runSkillTest(GamePlayer agent, String skill) {
            return testSuccesses;
        }

        @Override
        public void gainConditionAlias(GamePlayer agent, String alias) {
        }

        @Override
        public boolean hasConditionAlias(GamePlayer agent, String alias) {
            return false;
        }

        @Override
        public void discardAllClues(GamePlayer agent) {
            cluesDiscarded = true;
        }

        @Override
        public void discardOneAllyAsset(GamePlayer agent) {
        }

        @Override
        public void moveToNearestCity(GamePlayer agent) {
        }

        @Override
        public void removeCondition(GamePlayer agent, String conditionId) {
        }

        @Override
        public void healMonsterToFull(BoardMonster monster) {
            monsterHealed = true;
        }

        @Override
        public String nearestLocationWithClue(BoardMonster monster) {
            return nearestClueLocation;
        }

        @Override
        public void discardClueAt(String locationId) {
            discardedClueLocation = locationId;
        }

        @Override
        public void placeClueAt(String locationId) {
            placedClueLocation = locationId;
        }

        @Override
        public void spawnMonsterAt(String monsterKey, BoardMonster monster) {
            spawnedMonsterKey = monsterKey;
            spawnedAtLocation = monster != null ? monster.getLocationId() : null;
        }

        @Override
        public void openGateAt(String locationId) {
            openedGateLocation = locationId;
        }

        @Override
        public int investigatorCount() {
            return investigatorCount;
        }

        @Override
        public void moveBoardMonster(BoardMonster monster, String locationId) {
            if (monster != null) {
                monster.setLocationId(locationId);
            }
        }

        @Override
        public void removeBoardMonster(BoardMonster monster) {
        }

        @Override
        public void spawnEpicMonsterAt(String epicKey, String locationId) {
        }

        @Override
        public String monsterLocation(BoardMonster monster) {
            return "loc";
        }

        @Override
        public void fillReserveFromDeck(int count) {
            reserveFilled = count;
        }

        @Override
        public void discardMythosProcess(EhState.ActiveMythosProcess process) {
            processDiscarded = true;
        }

        @Override
        public void applyDelayed(GamePlayer agent) {
        }

        @Override
        public void devourInvestigator(GamePlayer agent) {
            devoured.add(agent != null ? agent.getId() : null);
        }

        @Override
        public void advanceOmenTrackOnly() {
        }

        @Override
        public void discardElderTokenFromProcess(EhState.ActiveMythosProcess process, int count) {
        }

        @Override
        public void discardElderTokenForEveryMadnessOnLead(EhState.ActiveMythosProcess process) {
        }

        @Override
        public void spawnMonsterOnRumorLocation(EhState.ActiveMythosProcess process) {
        }

        @Override
        public void addHealthTokenToProcess(EhState.ActiveMythosProcess process) {
        }

        @Override
        public int healthTokensOnProcess(EhState.ActiveMythosProcess process) {
            return 0;
        }

        @Override
        public void allInvestigatorsLoseHealth(int amount) {
        }

        @Override
        public void allInvestigatorsLoseSanity(int amount) {
        }

        @Override
        public void allInvestigatorsDiscardAllClues() {
        }

        @Override
        public void discardAllCluesFromMap() {
        }

        @Override
        public void allInvestigatorsDelayed() {
        }

        @Override
        public void discardAssetsWithElderTokenPrice() {
        }

        @Override
        public void markExpeditionBlack() {
        }

        @Override
        public boolean hasActiveExpedition() {
            return false;
        }

        @Override
        public void loseGameIfNoExpedition() {
        }

        @Override
        public void investigatorsLose(String reason) {
        }

        @Override
        public int countGatesOnBoard() {
            return 0;
        }

        @Override
        public void setDoomToZero() {
        }

        @Override
        public int countBoardMonsters() {
            return 0;
        }

        @Override
        public boolean tryGroupSpendHalfInvestigatorClues() {
            return false;
        }

        @Override
        public GamePlayer leadInvestigator() {
            return agent;
        }
    }

    private static final class StubAgent implements GamePlayer {
        private final String id;

        StubAgent(String id) {
            this.id = id;
        }

        @Override
        public String getId() {
            return id;
        }

        @Override
        public String getInvestigatorId() {
            return id;
        }

        @Override
        public String getNickname() {
            return id;
        }

        @Override
        public void setNickname(String nickname) {
        }

        @Override
        public void setInvestigatorId(String investigatorId) {
        }

        @Override
        public String getInvestigatorName() {
            return id;
        }

        @Override
        public void setInvestigatorName(String investigatorName) {
        }

        @Override
        public boolean isMaster() {
            return true;
        }

        @Override
        public void setMaster(boolean master) {
        }

        @Override
        public String getLocation() {
            return "loc";
        }

        @Override
        public void setLocation(String location) {
        }

        @Override
        public String getHomeCity() {
            return "loc";
        }

        @Override
        public void setHomeCity(String homeCity) {
        }

        @Override
        public int getMaxHealth() {
            return 4;
        }

        @Override
        public void setMaxHealth(int maxHealth) {
        }

        @Override
        public int getCurrentHealth() {
            return 4;
        }

        @Override
        public void setCurrentHealth(int currentHealth) {
        }

        @Override
        public int getMaxSanity() {
            return 4;
        }

        @Override
        public void setMaxSanity(int maxSanity) {
        }

        @Override
        public int getCurrentSanity() {
            return 4;
        }

        @Override
        public void setCurrentSanity(int currentSanity) {
        }

        @Override
        public List<String> getTickets() {
            return List.of();
        }

        final List<String> clues = new ArrayList<>();

        @Override
        public List<String> getClues() {
            return clues;
        }

        @Override
        public List<String> getAssets() {
            return new ArrayList<>();
        }

        @Override
        public List<String> getSpells() {
            return new ArrayList<>();
        }

        @Override
        public List<String> getConditionIds() {
            return new ArrayList<>();
        }

        @Override
        public java.util.concurrent.CompletableFuture<String> requestInteraction(
                com.eldritch.logic.Interraction interaction) {
            return java.util.concurrent.CompletableFuture.completedFuture("");
        }

        @Override
        public void onAnswerReceived(String playerId, String interactionId, String answer) {
        }
    }
}
