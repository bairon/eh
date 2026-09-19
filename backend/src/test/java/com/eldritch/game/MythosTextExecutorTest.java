package com.eldritch.game;

import com.eldritch.logic.BoardMonster;
import com.eldritch.logic.Interraction;
import com.eldritch.logic.player.GamePlayer;
import com.eldritch.lobby.EhAgent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

class MythosTextExecutorTest {

    @Test
    void myth02LosesHealthPerGateAndAdvancesOmenWhenNoGates() {
        RecordingOps ops = new RecordingOps();
        ops.gatesMatching = 2;
        List<String> log = new ArrayList<>();
        new MythosTextExecutor().apply(
                "all_dice_is_1&play_reckoning_for_all_conditions",
                MythosTextPhase.EVENT,
                ops,
                log);
        assertTrue(ops.reckoningForceOnes);
        assertTrue(log.contains("all_dice_is_1"));

        ops = new RecordingOps();
        ops.gatesMatching = 2;
        log.clear();
        new MythosTextExecutor().apply(
                "all_investigators_lose_health_for_every_gate_omen:1&if_no_gate_omen_advance_omen",
                MythosTextPhase.EVENT,
                ops,
                log);
        assertEquals(2, ops.healthLossEvents);
        assertFalse(ops.omenAdvanced);

        ops = new RecordingOps();
        ops.gatesMatching = 0;
        log.clear();
        new MythosTextExecutor().apply(
                "all_investigators_lose_health_for_every_gate_omen:1&if_no_gate_omen_advance_omen",
                MythosTextPhase.EVENT,
                ops,
                log);
        assertEquals(0, ops.healthLossEvents);
        assertTrue(ops.omenAdvanced);
    }

    @Test
    void processOnEnterAndOngoingSplit() {
        RecordingOps ops = new RecordingOps();
        List<String> log = new ArrayList<>();
        MythosTextExecutor executor = new MythosTextExecutor();
        executor.apply(
                "on_enter:discard_all_reserve&reserve_forbidden",
                MythosTextPhase.PROCESS_ON_ENTER,
                ops,
                log);
        assertTrue(ops.reserveDiscarded);
        assertFalse(ops.reserveForbidden);

        log.clear();
        executor.apply(
                "on_enter:discard_all_reserve&reserve_forbidden",
                MythosTextPhase.PROCESS_ONGOING,
                ops,
                log);
        assertTrue(ops.reserveForbidden);
    }

    @Test
    void devouredInvestigatorTokenIsDispatched() {
        RecordingOps ops = new RecordingOps();
        List<String> log = new ArrayList<>();
        // Tokens need an investigator prefix to supply the target, as in real contact/mythos data.
        new MythosTextExecutor().apply("lead_investigator:devoured_investigator", MythosTextPhase.EVENT, ops, log);
        assertEquals(1, ops.devoured.size(), "token must reach MythosGameOps.devourInvestigator, log=" + log);
        assertEquals("lead", ops.devoured.get(0));
        assertTrue(log.stream().anyMatch(l -> l.startsWith("devoured_investigator")), "log=" + log);
    }

    @Test
    void devouredInvestigatorTokenCombinesWithOtherEffects() {
        RecordingOps ops = new RecordingOps();
        List<String> log = new ArrayList<>();
        new MythosTextExecutor().apply(
                "lead_investigator:devoured_investigator&lead_investigator:gain_bless",
                MythosTextPhase.EVENT,
                ops,
                log);
        assertEquals(1, ops.devoured.size());
        assertEquals("bless", ops.lastConditionAlias, "the second effect must still resolve");
        assertEquals("lead", ops.lastConditionTarget);
    }

    @Test
    void leadInvestigatorGainBless() {
        RecordingOps ops = new RecordingOps();
        List<String> log = new ArrayList<>();
        new MythosTextExecutor().apply(
                "lead_investigator:gain_bless",
                MythosTextPhase.EVENT,
                ops,
                log);
        assertEquals("lead", ops.lastConditionTarget);
        assertEquals("bless", ops.lastConditionAlias);
    }

    @Test
    void optionalPausesWhenChoiceRequested() {
        RecordingOps ops = new RecordingOps();
        ops.pauseOnChoice = true;
        List<String> log = new ArrayList<>();
        boolean complete = new MythosTextExecutor().apply(
                "lead_investigator:optional(gain_dark_pact&discard_rumor:1)",
                MythosTextPhase.EVENT,
                ops,
                log);
        assertFalse(complete);
        assertTrue(ops.optionalRequested);
        assertEquals("gain_dark_pact&discard_rumor:1", ops.optionalInnerExpr);
    }

    @Test
    void selectPausesWhenChoiceRequested() {
        RecordingOps ops = new RecordingOps();
        ops.pauseOnChoice = true;
        List<String> log = new ArrayList<>();
        boolean complete = new MythosTextExecutor().apply(
                "select(group_spend_half_IC_clues|play_reckoning_twice_for_mythos)",
                MythosTextPhase.EVENT,
                ops,
                log);
        assertFalse(complete);
        assertTrue(ops.selectRequested);
        assertEquals(2, ops.selectOptions.size());
    }

    private static final class TestAgent extends EhAgent {
        TestAgent(String id, boolean master) {
            super(id);
            setMaster(master);
        }

        @Override
        public CompletableFuture<String> requestInteraction(Interraction interaction) {
            return CompletableFuture.completedFuture("");
        }

        @Override
        public void onAnswerReceived(String playerId, String interactionId, String answer) {
        }
    }

    private static final class RecordingOps implements MythosGameOps {
        int gatesMatching;
        int healthLossEvents;
        boolean omenAdvanced;
        boolean reserveDiscarded;
        boolean reserveForbidden;
        boolean reckoningForceOnes;
        String lastConditionTarget;
        String lastConditionAlias;
        boolean pauseOnChoice;
        boolean optionalRequested;
        String optionalInnerExpr;
        boolean selectRequested;
        List<String> selectOptions = List.of();
        final List<String> devoured = new ArrayList<>();

        @Override
        public int investigatorCount() {
            return 2;
        }

        @Override
        public GamePlayer leadInvestigator() {
            return new TestAgent("lead", true);
        }

        @Override
        public List<GamePlayer> allInvestigators() {
            return List.of(new TestAgent("lead", true), new TestAgent("p2", false));
        }

        @Override
        public int countGatesMatchingCurrentOmen() {
            return gatesMatching;
        }

        @Override
        public void advanceOmenTrackOnly() {
            omenAdvanced = true;
        }

        @Override
        public void loseHealth(GamePlayer agent, int amount) {
            healthLossEvents++;
        }

        @Override
        public void loseSanity(GamePlayer agent, int amount) {
        }

        @Override
        public void gainConditionAlias(GamePlayer agent, String alias) {
            lastConditionTarget = agent.getId();
            lastConditionAlias = alias;
        }

        @Override
        public boolean hasConditionAlias(GamePlayer agent, String alias) {
            return false;
        }

        @Override
        public boolean hasAllyAsset(GamePlayer agent) {
            return false;
        }

        @Override
        public void discardOneAllyAsset(GamePlayer agent) {
        }

        @Override
        public void discardRumors(int count) {
        }

        @Override
        public int rumorCount() {
            return 0;
        }

        @Override
        public void increaseDoom(int amount) {
        }

        @Override
        public int discardAllGatesMatchingCurrentOmen() {
            return gatesMatching;
        }

        @Override
        public String omenOfGateAt(String locationId) {
            return "green";
        }

        @Override
        public void discardGateAt(String locationId) {
        }

        @Override
        public int lastDiscardedGateCount() {
            return 0;
        }

        @Override
        public boolean lastDiscardedGateOmenDiffersFromCurrent() {
            return false;
        }

        @Override
        public List<String> allGateLocationIds() {
            return List.of();
        }

        @Override
        public void discardAllReserve() {
            reserveDiscarded = true;
        }

        @Override
        public void setRestForbidden(boolean forbidden) {
        }

        @Override
        public void setReserveForbidden(boolean forbidden) {
            reserveForbidden = forbidden;
        }

        @Override
        public void playReckoning(List<String> log) {
        }

        @Override
        public void playReckoningTwiceForMonsters(List<String> log) {
        }

        @Override
        public boolean hasReckoningMonsters() {
            return false;
        }

        @Override
        public void playReckoningTwiceForMythosProcesses(List<String> log) {
        }

        @Override
        public boolean hasReckoningMythosProcesses() {
            return false;
        }

        @Override
        public void playReckoningForAllConditions(List<String> log) {
            log.add("play_reckoning_for_all_conditions");
        }

        @Override
        public void setReckoningAllDiceAreOne(boolean value) {
            reckoningForceOnes = value;
        }

        @Override
        public void playReckoningForConditionAlias(GamePlayer agent, String alias) {
        }

        @Override
        public void spawnOneMonsterInEachLocationWithCultist() {
        }

        @Override
        public boolean tryGroupSpendHalfInvestigatorClues() {
            return false;
        }

        @Override
        public void grantArtifactFromDeck(GamePlayer agent) {
        }

        @Override
        public int rollDie() {
            return 3;
        }

        @Override
        public int runInfluenceTest(GamePlayer agent) {
            return 0;
        }

        @Override
        public void grantClues(GamePlayer agent, int count) {
        }

        @Override
        public List<BoardMonster> activeBoardMonsters() {
            return List.of();
        }

        @Override
        public void discardBoardMonster(String instanceId) {
        }

        @Override
        public int boardMonsterToughness(String instanceId) {
            return 0;
        }

        @Override
        public BoardMonster headlessPickMonsterToDiscard() {
            return null;
        }

        @Override
        public String headlessPickGateLocationToDiscard() {
            return null;
        }

        @Override
        public void applyDelayed(GamePlayer agent) {
        }

        @Override
        public GamePlayer headlessPickInvestigatorForDelayed() {
            return null;
        }

        @Override
        public void discardDefeatedInvestigatorsPossessions() {
        }

        @Override
        public void removeDefeatedInvestigatorsFromPlay() {
        }

        @Override
        public boolean isInvestigatorDefeated(GamePlayer agent) {
            return false;
        }

        @Override
        public void devourInvestigator(GamePlayer agent) {
            devoured.add(agent != null ? agent.getId() : null);
        }

        @Override
        public boolean isInvestigatorDevoured(GamePlayer agent) {
            return agent != null && devoured.contains(agent.getId());
        }

        @Override
        public void spawnMonstersOnExpedition(int count) {
        }

        @Override
        public void recoverAllMonsters() {
        }

        @Override
        public void eachInvestigatorBattleMonstersOnSpace(List<String> log) {
        }

        @Override
        public void allInvestigatorsLoseHealth(int amount) {
        }

        @Override
        public void allInvestigatorsLoseSanity(int amount) {
        }

        @Override
        public void allInvestigatorsLoseHealthAndSanity(int amount) {
        }

        @Override
        public int countConditionsInPlayByClassification(String classification) {
            return 0;
        }

        @Override
        public void eachInvestigatorDiscardClues(int count) {
        }

        @Override
        public void recedeOmenTrackOnly() {
        }

        @Override
        public void increaseDoomForGatesMatchingCurrentOmen() {
        }

        @Override
        public void playRandomRumor() {
        }

        @Override
        public boolean hasSolvedMystery() {
            return false;
        }

        @Override
        public void shuffleSolvedMysteryBack() {
        }

        @Override
        public boolean spendGroupClues(int count) {
            return false;
        }

        @Override
        public void leadInvestigatorSetOmen() {
        }

        @Override
        public void grantRandomAllyToLead() {
        }

        @Override
        public void eachInvestigatorTestDieBranches(String branchesSpec, List<String> log) {
        }

        @Override
        public void moveInvestigatorTo(GamePlayer agent, String locationId) {
        }

        @Override
        public void healInvestigator(GamePlayer agent, int amount) {
        }

        @Override
        public void recoverSanity(GamePlayer agent, int amount) {
        }

        @Override
        public void discardInvestigatorClues(GamePlayer agent, int count) {
        }

        @Override
        public void discardAnyAssets(GamePlayer agent) {
        }

        @Override
        public int countInvestigatorAssets(GamePlayer agent) {
            return 0;
        }

        @Override
        public void grantClue(GamePlayer agent) {
        }

        @Override
        public void grantRandomAsset(GamePlayer agent) {
        }

        @Override
        public void grantRandomSpell(GamePlayer agent) {
        }

        @Override
        public void discardConditionByAlias(GamePlayer agent, String alias) {
        }

        @Override
        public void discardInvestigatorWeapon(GamePlayer agent) {
        }

        @Override
        public boolean hasWeaponAsset(GamePlayer agent) {
            return false;
        }

        @Override
        public void monsterAmbush(GamePlayer agent) {
        }

        @Override
        public void discardMonsterFromInvestigatorLocation(GamePlayer agent) {
        }

        @Override
        public void eachInvestigatorAtExpeditionAndNeighbors(String innerExpr, List<String> log) {
        }

        @Override
        public void removeExpeditionContacts() {
        }

        @Override
        public void spawnEpicMonster(String epicKey, String locationId) {
        }

        @Override
        public int parseDynamicCount(String token) {
            return 0;
        }

        @Override
        public boolean requestOptional(GamePlayer agent, String innerExpr, List<String> remainingSegments) {
            if (pauseOnChoice) {
                optionalRequested = true;
                optionalInnerExpr = innerExpr;
                return true;
            }
            return false;
        }

        @Override
        public boolean requestSelect(List<String> options, GamePlayer agent, List<String> remainingSegments) {
            if (pauseOnChoice) {
                selectRequested = true;
                selectOptions = List.copyOf(options);
                return true;
            }
            return false;
        }

        @Override
        public boolean requestPickGate(GamePlayer agent, List<String> remainingSegments) {
            return false;
        }

        @Override
        public boolean requestPickMonsterForDiscard(GamePlayer agent, String afterPickInlineExpr) {
            return false;
        }

        @Override
        public boolean requestPickInvestigatorDelayed(GamePlayer lead) {
            return false;
        }

        @Override
        public boolean isResolutionPaused() {
            return pauseOnChoice && (optionalRequested || selectRequested);
        }
    }
}
