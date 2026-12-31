package com.eldritch.game;

import com.eldritch.logic.BoardMonster;
import com.eldritch.logic.player.GamePlayer;

import java.util.List;

/**
 * Game mutations required to resolve mythos {@code text} DSL.
 * Implemented by {@link com.eldritch.logic.EhLogic}.
 */
public interface MythosGameOps {

    int investigatorCount();

    GamePlayer leadInvestigator();

    List<GamePlayer> allInvestigators();

    int countGatesMatchingCurrentOmen();

    void advanceOmenTrackOnly();

    void loseHealth(GamePlayer agent, int amount);

    void loseSanity(GamePlayer agent, int amount);

    void gainConditionAlias(GamePlayer agent, String alias);

    boolean hasConditionAlias(GamePlayer agent, String alias);

    boolean hasAllyAsset(GamePlayer agent);

    void discardOneAllyAsset(GamePlayer agent);

    void discardRumors(int count);

    int rumorCount();

    void increaseDoom(int amount);

    int discardAllGatesMatchingCurrentOmen();

    String omenOfGateAt(String locationId);

    void discardGateAt(String locationId);

    int lastDiscardedGateCount();

    boolean lastDiscardedGateOmenDiffersFromCurrent();

    List<String> allGateLocationIds();

    void discardAllReserve();

    void setRestForbidden(boolean forbidden);

    void setReserveForbidden(boolean forbidden);

    void playReckoning(List<String> log);

    void playReckoningTwiceForMonsters(List<String> log);

    boolean hasReckoningMonsters();

    void playReckoningTwiceForMythosProcesses(List<String> log);

    boolean hasReckoningMythosProcesses();

    void playReckoningForAllConditions(List<String> log);

    void setReckoningAllDiceAreOne(boolean value);

    void playReckoningForConditionAlias(GamePlayer agent, String alias);

    void spawnOneMonsterInEachLocationWithCultist();

    boolean tryGroupSpendHalfInvestigatorClues();

    void grantArtifactFromDeck(GamePlayer agent);

    int rollDie();

    int runInfluenceTest(GamePlayer agent);

    void grantClues(GamePlayer agent, int count);

    List<BoardMonster> activeBoardMonsters();

    void discardBoardMonster(String instanceId);

    int boardMonsterToughness(String instanceId);

    BoardMonster headlessPickMonsterToDiscard();

    String headlessPickGateLocationToDiscard();

    void applyDelayed(GamePlayer agent);

    GamePlayer headlessPickInvestigatorForDelayed();

    void discardDefeatedInvestigatorsPossessions();

    void removeDefeatedInvestigatorsFromPlay();

    boolean isInvestigatorDefeated(GamePlayer agent);

    /**
     * «Сожранный сыщик» (Spec/flash-reference.txt L52–63): discard all possessions, raise doom by 1 and
     * move the investigator's token to the nearest city; the investigator is out of play for good.
     * The seat stays, so the player may take a new investigator at the end of the Mythos phase.
     */
    void devourInvestigator(GamePlayer agent);

    boolean isInvestigatorDevoured(GamePlayer agent);

    /**
     * @return {@code true} if mythos text resolution paused for a player choice
     */
    boolean requestOptional(GamePlayer agent, String innerExpr, List<String> remainingSegments);

    boolean requestSelect(List<String> options, GamePlayer agent, List<String> remainingSegments);

    boolean requestPickGate(GamePlayer agent, List<String> remainingSegments);

    boolean requestPickMonsterForDiscard(GamePlayer agent, String afterPickInlineExpr);

    boolean requestPickInvestigatorDelayed(GamePlayer lead);

    boolean isResolutionPaused();

    // --- yellow / extended mythos DSL ---

    void spawnMonstersOnExpedition(int count);

    void recoverAllMonsters();

    void eachInvestigatorBattleMonstersOnSpace(List<String> log);

    void allInvestigatorsLoseHealth(int amount);

    void allInvestigatorsLoseSanity(int amount);

    void allInvestigatorsLoseHealthAndSanity(int amount);

    int countConditionsInPlayByClassification(String classification);

    void eachInvestigatorDiscardClues(int count);

    void recedeOmenTrackOnly();

    void increaseDoomForGatesMatchingCurrentOmen();

    void playRandomRumor();

    boolean hasSolvedMystery();

    void shuffleSolvedMysteryBack();

    boolean spendGroupClues(int count);

    void leadInvestigatorSetOmen();

    /** Optional hook: pause Mythos text to let the lead investigator choose an omen position. */
    default boolean requestOmenChoiceForLead() {
        return false;
    }

    /** Optional hook: pause Mythos text with remaining segments after the omen choice. */
    default boolean requestOmenChoiceForLead(List<String> remainingSegments) {
        return requestOmenChoiceForLead();
    }

    /** Optional hook: whether the investigators collectively hold enough clues to pay {@code group_spend_half_IC_clues}. */
    default boolean canGroupSpendHalfInvestigatorClues() {
        return true;
    }

    void grantRandomAllyToLead();

    void eachInvestigatorTestDieBranches(String branchesSpec, List<String> log);

    void moveInvestigatorTo(GamePlayer agent, String locationId);

    void healInvestigator(GamePlayer agent, int amount);

    void recoverSanity(GamePlayer agent, int amount);

    void discardInvestigatorClues(GamePlayer agent, int count);

    void discardAnyAssets(GamePlayer agent);

    int countInvestigatorAssets(GamePlayer agent);

    void grantClue(GamePlayer agent);

    void grantRandomAsset(GamePlayer agent);

    void grantRandomSpell(GamePlayer agent);

    void discardConditionByAlias(GamePlayer agent, String alias);

    void discardInvestigatorWeapon(GamePlayer agent);

    boolean hasWeaponAsset(GamePlayer agent);

    void monsterAmbush(GamePlayer agent);

    void discardMonsterFromInvestigatorLocation(GamePlayer agent);

    void eachInvestigatorAtExpeditionAndNeighbors(String innerExpr, List<String> log);

    void removeExpeditionContacts();

    void spawnEpicMonster(String epicKey, String locationId);

    int parseDynamicCount(String token);
}
