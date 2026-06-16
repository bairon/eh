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

    void resolveEventText(Mythos card, List<String> log);
}
