package com.eldritch.game;

import java.util.ArrayList;
import java.util.List;

/**
 * Game-state mutations required to resolve a drawn mythos card.
 * Implemented by {@link com.eldritch.logic.EhLogic}.
 */
public interface MythosResolutionBridge {

    int getInvestigatorCount();

    void advanceOmen(List<String> log);

    void playReckoning(List<String> log);

    void openGates(int count, List<String> log);

    void monsterSurge(int monstersPerMatchingGate, List<String> log);

    void spawnClues(int count, List<String> log);

    void placeRumor(String locationId, List<String> log);

    void addElderSignTokensOnCard(Mythos card, int count, List<String> log);

    void placeProcessCard(Mythos card, List<String> log);

    void resolveMythosText(Mythos card, MythosTextPhase phase, List<String> log);

    /**
     * @return {@code true} when all text for this phase finished; {@code false} if paused for player choice
     */
    default boolean resolveMythosTextOrPause(Mythos card, MythosTextPhase phase, List<String> log) {
        resolveMythosText(card, phase, log);
        return true;
    }

    /** @deprecated use {@link #resolveMythosText(Mythos, MythosTextPhase, List)} with {@link MythosTextPhase#EVENT} */
    default void resolveEventText(Mythos card, List<String> log) {
        resolveMythosText(card, MythosTextPhase.EVENT, log);
    }
}
