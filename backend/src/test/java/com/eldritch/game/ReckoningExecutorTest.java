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

    private static final class RecordingOps implements ReckoningGameOps {
        int nextRoll = 3;
        int testSuccesses = 1;
        int doomIncreased;
        int sanityLost;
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

        @Override
        public List<String> getClues() {
            return new ArrayList<>();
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
