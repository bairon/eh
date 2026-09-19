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
}
