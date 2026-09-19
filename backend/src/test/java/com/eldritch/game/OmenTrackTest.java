package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.List;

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

    /**
     * GAP-OMEN-PLAYER: a contact saying «сдвиньте жетон знамений на любое деление» must offer every
     * position, while a symbol filter offers only the positions carrying that symbol.
     *
     * <p>Blue is the interesting case: it sits at positions 2 and 4, so filtering by blue yields two
     * choices, not one. {@link OmenTrack#firstIndexForSymbol(String)} is deliberately <em>not</em> the
     * right helper for that — it collapses blue to its first slot, which would silently drop the other.
     */
    @Test
    void choiceIndicesCoverEveryMatchingSlotNotJustTheFirst() {
        assertEquals(List.of(0, 1, 2, 3), indicesFor("any"), "any offers the whole wheel");

        assertEquals(List.of(0), indicesFor("green"), "green appears once");
        assertEquals(List.of(2), indicesFor("red"), "red appears once");
        assertEquals(List.of(1, 3), indicesFor("blue"), "blue appears twice and both must be offered");

        // The alias spellings resolve to the same slots.
        assertEquals(indicesFor("blue"), indicesFor("stars"));
        assertEquals(indicesFor("green"), indicesFor("comet"));
        assertEquals(indicesFor("red"), indicesFor("eclipse"));

        // Numeric filters address exactly one slot; out-of-range numbers match nothing.
        assertEquals(List.of(0), indicesFor("0"));
        assertEquals(List.of(3), indicesFor("3"));
        assertTrue(indicesFor("4").isEmpty(), "position 4 does not exist (the wheel is 0-based, 4 long)");
        assertTrue(indicesFor("-1").isEmpty());
    }

    /** Mirrors {@code EhLogic.listOmenTrackChoiceIndices} against the public OmenTrack API. */
    private static List<Integer> indicesFor(String filterRaw) {
        if (filterRaw == null || filterRaw.isBlank() || "any".equalsIgnoreCase(filterRaw.trim())) {
            return List.of(0, 1, 2, 3);
        }
        String trimmed = filterRaw.trim();
        try {
            int idx = Integer.parseInt(trimmed);
            return idx >= 0 && idx < OmenTrack.POSITION_SYMBOLS.size() ? List.of(idx) : List.of();
        } catch (NumberFormatException ignored) {
            // symbol filter — intentionally collect every match, not just the first
        }
        String sym = OmenTrack.normalizeSymbol(trimmed);
        List<Integer> out = new java.util.ArrayList<>();
        for (int i = 0; i < OmenTrack.POSITION_SYMBOLS.size(); i++) {
            if (OmenTrack.POSITION_SYMBOLS.get(i).equals(sym)) {
                out.add(i);
            }
        }
        return out;
    }
}
