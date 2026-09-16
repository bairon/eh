package com.eldritch.game;

import com.eldritch.logic.BoardMonster;
import com.eldritch.logic.EhState;
import com.eldritch.logic.player.GamePlayer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MythosRumorResolverTest {

    @Test
    void epicDefeatMatchesDiscardCondition() {
        EhState.ActiveMythosProcess process = new EhState.ActiveMythosProcess(
                "blue_myth_02",
                "blue",
                "spawn:epic_spinner_of_webs:location09",
                "select(group_spend_half_IC_clues|discard_elder_token)",
                3,
                null,
                null,
                null,
                null,
                null,
                "lost",
                "defeat:epic_spinner_of_webs",
                null);
        assertTrue(MythosRumorResolver.epicDefeatSolvesProcess("epic_spinner_of_webs", process));
        assertFalse(MythosRumorResolver.epicDefeatSolvesProcess("epic_wind_walker", process));
    }

    @Test
    void autoResolveSpendsHalfCluesOnSuccess() {
        RecordingRumorOps ops = new RecordingRumorOps();
        ops.testSuccesses = 1;
        ops.canSpend = true;
        EhState.ActiveMythosProcess process = new EhState.ActiveMythosProcess(
                "blue_myth_01",
                "blue",
                "",
                "",
                0,
                "non_closeable_gates",
                "location13",
                "location13",
                "observation",
                "optional:spend_half_IC_clues_then_discard",
                null,
                null,
                null);
        List<String> log = new ArrayList<>();
        boolean solved = MythosRumorResolver.tryAutoResolveEncounter(ops.agent, process, ops, log);
        assertTrue(solved);
        assertTrue(ops.solved);
        assertTrue(ops.spent);
    }

    @Test
    void onDefeatOnlyProcessIsNotResolvableEncounter() {
        EhState.ActiveMythosProcess process = new EhState.ActiveMythosProcess(
                "blue_myth_07",
                "blue",
                "",
                "spawn_monster",
                0,
                null,
                "location19",
                "location19",
                null,
                null,
                null,
                null,
                "spend_clue_add_monster_token&discard_if_toughness_more_than_IC");
        assertFalse(MythosRumorResolver.hasResolvableRumorEncounter(process));
    }

    @Test
    void onDefeatMonsterStacksToughnessAndSolvesAtInvestigatorCount() {
        RecordingOnDefeatOps ops = new RecordingOnDefeatOps();
        ops.ic = 4;
        ops.toughness = 3;
        EhState.ActiveMythosProcess process = new EhState.ActiveMythosProcess(
                "blue_myth_07",
                "blue",
                "",
                "",
                0,
                null,
                "location19",
                "location19",
                null,
                null,
                null,
                null,
                "spend_clue_add_monster_token&discard_if_toughness_more_than_IC");
        BoardMonster monster = new BoardMonster("m@loc19#0", "monster01", "location19", 2);
        List<String> log = new ArrayList<>();
        MythosRumorResolver.handleOnDefeatMonster(ops.agent, monster, process, ops, log);
        assertTrue(ops.spentClue);
        assertEquals(3, process.getStackedMonsterToughness());
        assertFalse(ops.solved);
        MythosRumorResolver.handleOnDefeatMonster(ops.agent, monster, process, ops, log);
        assertTrue(ops.solved);
        assertEquals(6, process.getStackedMonsterToughness());
    }

    private static final class RecordingOnDefeatOps implements MythosRumorResolver.OnDefeatMonsterOps {
        boolean spentClue;
        boolean solved;
        int ic = 1;
        int toughness = 3;
        final GamePlayer agent = new StubAgent();

        @Override
        public boolean spendOneClue(GamePlayer agent) {
            spentClue = true;
            return true;
        }

        @Override
        public int monsterToughness(String definitionId) {
            return toughness;
        }

        @Override
        public int investigatorCount() {
            return ic;
        }

        @Override
        public void addMonsterTokenToProcess(EhState.ActiveMythosProcess process, int toughness) {
            process.addStackedMonsterToughness(toughness);
        }

        @Override
        public int stackedToughnessOnProcess(EhState.ActiveMythosProcess process) {
            return process.getStackedMonsterToughness();
        }

        @Override
        public void solveProcess(EhState.ActiveMythosProcess process, List<String> log) {
            solved = true;
            log.add("solved");
        }
    }

    @Test
    void parseSelectAndOptionalHelpers() {
        assertEquals(
                List.of("spend_half_IC_clues_then_discard"),
                MythosRumorResolver.parseSelectOptions("select(spend_half_IC_clues_then_discard)"));
        assertTrue(MythosRumorResolver.parseOptionalInner("optional:spend_half_IC_clues_then_discard")
                .isPresent());
        assertEquals(
                "spend_half_IC_clues_then_discard",
                MythosRumorResolver.parseOptionalInner("optional:spend_half_IC_clues_then_discard").orElseThrow());
    }

    @Test
    void contactAnotherIsResolvableEncounter() {
        EhState.ActiveMythosProcess process = new EhState.ActiveMythosProcess(
                "blue_myth_05",
                "blue",
                "",
                "discard_elder_token",
                4,
                null,
                "location02",
                "location02:contact_another",
                null,
                null,
                "increase_doom:gates_count&discard",
                null,
                null);
        assertTrue(MythosRumorResolver.hasResolvableRumorEncounter(process));
        assertTrue(MythosRumorResolver.isContactAnother(process.getContactSpec()));
        assertEquals("another", MythosRumorResolver.contactDeckKey(process.getContactSpec()));
        assertEquals("location02", MythosRumorResolver.contactBoardLocation(process.getContactSpec()));
    }

    private static final class RecordingRumorOps implements MythosRumorResolver.Ops {
        int testSuccesses;
        boolean canSpend;
        boolean spent;
        boolean solved;
        final GamePlayer agent = new StubAgent();

        @Override
        public int runSkillTest(GamePlayer agent, String skill) {
            return testSuccesses;
        }

        @Override
        public boolean tryGroupSpendHalfInvestigatorClues() {
            if (canSpend) {
                spent = true;
                return true;
            }
            return false;
        }

        @Override
        public boolean tryGroupSpendHalfCluesMinusHealthTokens(int healthTokensOnCard) {
            return false;
        }

        @Override
        public void solveProcess(EhState.ActiveMythosProcess process, List<String> log) {
            solved = true;
            log.add("solved");
        }

        @Override
        public void investigatorsLose(String reason) {
        }
    }

    private static final class StubAgent implements GamePlayer {
        @Override
        public String getId() {
            return "p1";
        }

        @Override
        public String getInvestigatorId() {
            return "p1";
        }

        @Override
        public String getNickname() {
            return "p1";
        }

        @Override
        public void setNickname(String nickname) {
        }

        @Override
        public void setInvestigatorId(String investigatorId) {
        }

        @Override
        public String getInvestigatorName() {
            return "p1";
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
            return "location13";
        }

        @Override
        public void setLocation(String location) {
        }

        @Override
        public String getHomeCity() {
            return "location13";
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
