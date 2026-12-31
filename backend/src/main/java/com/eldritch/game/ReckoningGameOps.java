package com.eldritch.game;

import com.eldritch.logic.BoardMonster;
import com.eldritch.logic.EhState;
import com.eldritch.logic.player.GamePlayer;

import java.util.List;

/**
 * Game mutations required to resolve reckoning effects (monsters, conditions, process mythos).
 */
public interface ReckoningGameOps {

    boolean forceAllDiceOnes();

    List<GamePlayer> allInvestigators();

    List<GamePlayer> investigatorsAtMonsterLocation(BoardMonster monster);

    List<GamePlayer> investigatorsAtOrAdjacentTo(String locationId);

    List<GamePlayer> investigatorsInCity();

    GamePlayer closestInvestigatorTo(String locationId);

    void loseHealth(GamePlayer agent, int amount);

    void loseSanity(GamePlayer agent, int amount);

    void increaseDoom(int amount);

    int rollDie();

    int runSkillTest(GamePlayer agent, String skill);

    void gainConditionAlias(GamePlayer agent, String alias);

    boolean hasConditionAlias(GamePlayer agent, String alias);

    void discardAllClues(GamePlayer agent);

    void discardOneAllyAsset(GamePlayer agent);

    void moveToNearestCity(GamePlayer agent);

    void removeCondition(GamePlayer agent, String conditionId);

    void healMonsterToFull(BoardMonster monster);

    /** Nearest location carrying a Clue, or {@code null} when no Clue is on the board. */
    String nearestLocationWithClue(BoardMonster monster);

    /** Discards one Clue from {@code locationId}; a no-op when none is there. */
    void discardClueAt(String locationId);

    /** Takes one Clue out of the pool and places it on {@code locationId}. */
    void placeClueAt(String locationId);

    /** Spawns one non-epic monster of {@code monsterKey} on the location holding {@code monster}. */
    void spawnMonsterAt(String monsterKey, BoardMonster monster);

    /** Opens one gate on {@code locationId}; a no-op when the location already has one. */
    void openGateAt(String locationId);

    /** Number of investigators still in the game, never below 1. */
    int investigatorCount();

    void moveBoardMonster(BoardMonster monster, String locationId);

    void removeBoardMonster(BoardMonster monster);

    void spawnEpicMonsterAt(String epicKey, String locationId);

    String monsterLocation(BoardMonster monster);

    void fillReserveFromDeck(int count);

    void discardMythosProcess(EhState.ActiveMythosProcess process);

    void applyDelayed(GamePlayer agent);

    /** «Сожранный сыщик» — discard possessions, doom +1, token to nearest city (Spec L52–63). */
    void devourInvestigator(GamePlayer agent);

    void advanceOmenTrackOnly();

    void discardElderTokenFromProcess(EhState.ActiveMythosProcess process, int count);

    void discardElderTokenForEveryMadnessOnLead(EhState.ActiveMythosProcess process);

    void spawnMonsterOnRumorLocation(EhState.ActiveMythosProcess process);

    void addHealthTokenToProcess(EhState.ActiveMythosProcess process);

    int healthTokensOnProcess(EhState.ActiveMythosProcess process);

    void allInvestigatorsLoseHealth(int amount);

    void allInvestigatorsLoseSanity(int amount);

    void allInvestigatorsDiscardAllClues();

    void discardAllCluesFromMap();

    void allInvestigatorsDelayed();

    void discardAssetsWithElderTokenPrice();

    void markExpeditionBlack();

    boolean hasActiveExpedition();

    void loseGameIfNoExpedition();

    void investigatorsLose(String reason);

    int countGatesOnBoard();

    void setDoomToZero();

    int countBoardMonsters();

    boolean tryGroupSpendHalfInvestigatorClues();

    GamePlayer leadInvestigator();

    /** Discards up to {@code count} item/possession assets from {@code agent} (default no-op for test doubles). */
    default void discardItems(GamePlayer agent, int count) {
    }

    /** Other investigators at {@code agent}'s current location lose {@code amount} health (default no-op). */
    default void otherInvestigatorsInLocationLoseHealth(GamePlayer agent, int amount) {
    }

    /** True when {@code agent} is on a sea space (default false). */
    default boolean isAgentAtSea(GamePlayer agent) {
        return false;
    }

    /** Devours a chosen other investigator if present, else {@code agent} (default devours {@code agent}). */
    default void devourSelectedInvestigator(GamePlayer agent) {
        devourInvestigator(agent);
    }

    /** Opens one gate for every spell held by {@code agent} (default no-op). */
    default void openGateForEverySpell(GamePlayer agent) {
    }

    /** Discards one non-epic monster from the board if any (default no-op). */
    default void discardOneBoardMonster() {
    }

    /** Moves {@code monster} one step closer to its nearest investigator (default no-op). */
    default void moveMonsterCloserToNearestInvestigator(BoardMonster monster) {
    }

    /** Heals {@code agent} by {@code health} and {@code sanity} (default no-op). */
    default void healHealthAndSanity(GamePlayer agent, int health, int sanity) {
    }

    /** Discards one board monster of choice if present (default calls {@link #discardOneBoardMonster()}). */
    default void discardAnyMonster() {
        discardOneBoardMonster();
    }
}
