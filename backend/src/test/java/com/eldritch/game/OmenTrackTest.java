package com.eldritch.game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OmenTrackTest {

    @Test
    void trackCyclesGreenBlueRedBlue() {
        assertEquals("green", OmenTrack.symbolAtIndex(0));
        assertEquals("blue", OmenTrack.symbolAtIndex(1));
        assertEquals("red", OmenTrack.symbolAtIndex(2));
        assertEquals("blue", OmenTrack.symbolAtIndex(3));
        assertEquals("green", OmenTrack.symbolAtIndex(4));
    }

    @Test
    void normalizesAliases() {
        assertEquals("green", OmenTrack.normalizeSymbol("comet"));
        assertEquals("blue", OmenTrack.normalizeSymbol("stars"));
        assertEquals("red", OmenTrack.normalizeSymbol("eclipse"));
    }

    @Test
    void symbolsMatchIgnoresAlias() {
        assertTrue(OmenTrack.symbolsMatch("comet", "green"));
        assertTrue(OmenTrack.symbolsMatch("stars", "blue"));
        assertTrue(OmenTrack.symbolsMatch("eclipse", "red"));
    }

    @Test
    void firstIndexForSymbolPicksFirstWheelSlot() {
        assertEquals(0, OmenTrack.firstIndexForSymbol("green"));
        assertEquals(1, OmenTrack.firstIndexForSymbol("blue"));
        assertEquals(2, OmenTrack.firstIndexForSymbol("red"));
    }
}
