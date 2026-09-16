package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MythosResolverTest {

    @Test
    void resolvesOnlyPrintedStepsInOrder() {
        Mythos card = new Mythos(
                "test_01",
                "green",
                null,
                null,
                null,
                null,
                MythosTextSubtype.EVENT,
                MythosStep.parseList("omen,gates:2,clues"),
                "gain_dark_pact",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);

        RecordingBridge bridge = new RecordingBridge();
        MythosResolver resolver = new MythosResolver(new MythosReferenceService());
        List<String> log = resolver.resolve(card, bridge);

        assertEquals(List.of("omen", "gates:2", "clues:1", "text:event:test_01"), log);
        assertEquals(List.of("omen", "gates:2", "clues:1"), bridge.steps);
        assertTrue(bridge.eventResolved);
        assertFalse(bridge.processPlaced);
    }

    @Test
    void skipsMissingIcons() {
        Mythos card = new Mythos(
                "test_02",
                "yellow",
                null,
                null,
                null,
                null,
                MythosTextSubtype.NONE,
                MythosStep.parseList("reckoning"),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);

        RecordingBridge bridge = new RecordingBridge();
        List<String> log = new MythosResolver(new MythosReferenceService()).resolve(card, bridge);
        assertEquals(List.of("reckoning"), log);
        assertEquals(List.of("reckoning"), bridge.steps);
    }

    @Test
    void processSubtypePlacesProcessCard() {
        Mythos card = new Mythos(
                "proc_01",
                "blue",
                null,
                null,
                null,
                null,
                MythosTextSubtype.PROCESS,
                MythosStep.parseList("clues,elder_signs:3"),
                "",
                "discard_elder_token",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);

        RecordingBridge bridge = new RecordingBridge();
        List<String> log = new MythosResolver(new MythosReferenceService()).resolve(card, bridge);
        assertTrue(bridge.processPlaced);
        assertFalse(bridge.eventResolved);
        assertTrue(log.contains("process:proc_01"));
    }

    private static final class RecordingBridge implements MythosResolutionBridge {
        private final List<String> steps = new ArrayList<>();
        private boolean eventResolved;
        private boolean processPlaced;

        @Override
        public int getInvestigatorCount() {
            return 2;
        }

        @Override
        public void advanceOmen(List<String> log) {
            steps.add("omen");
            log.add("omen");
        }

        @Override
        public void playReckoning(List<String> log) {
            steps.add("reckoning");
            log.add("reckoning");
        }

        @Override
        public void openGates(int count, List<String> log) {
            steps.add("gates:" + count);
            log.add("gates:" + count);
        }

        @Override
        public void monsterSurge(int monstersPerMatchingGate, List<String> log) {
            steps.add("surge:" + monstersPerMatchingGate);
            log.add("surge:" + monstersPerMatchingGate);
        }

        @Override
        public void spawnClues(int count, List<String> log) {
            steps.add("clues:" + count);
            log.add("clues:" + count);
        }

        @Override
        public void placeRumor(String locationId, List<String> log) {
            steps.add("rumor:" + locationId);
            log.add("rumor:" + locationId);
        }

        @Override
        public void addElderSignTokensOnCard(Mythos card, int count, List<String> log) {
            steps.add("elder_signs:" + count);
            log.add("elder_signs:" + count);
        }

        @Override
        public void placeProcessCard(Mythos card, List<String> log) {
            processPlaced = true;
            log.add("process:" + card.getId());
        }

        @Override
        public void resolveMythosText(Mythos card, MythosTextPhase phase, List<String> log) {
            resolveMythosTextOrPause(card, phase, log);
        }

        @Override
        public boolean resolveMythosTextOrPause(Mythos card, MythosTextPhase phase, List<String> log) {
            if (phase == MythosTextPhase.EVENT) {
                eventResolved = true;
            }
            log.add("text:" + phase.name().toLowerCase() + ":" + card.getId());
            return true;
        }
    }
}
