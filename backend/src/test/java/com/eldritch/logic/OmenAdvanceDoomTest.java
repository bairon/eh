package com.eldritch.logic;

import com.eldritch.game.OmenTrack;
import com.eldritch.game.Portal;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OmenAdvanceDoomTest {

    @Test
    void matchingGatesIncreaseDoomByCountAfterAdvance() {
        EhState state = new EhState();
        state.setMaxDoom(12);
        state.setDoom(0);
        state.setCurrentOmenTrackIndex(0);

        Portal sydney = new Portal("sydney", "", "", "red");
        Portal tokyo = new Portal("tokyo", "", "", "blue");
        Portal rome = new Portal("rome", "", "", "red");
        state.setVisiblePortals(List.of(sydney, tokyo, rome));

        state.setCurrentOmenTrackIndex(OmenTrack.advanceIndex(state.getCurrentOmenTrackIndex()));
        assertEquals("blue", state.getCurrentOmen());

        int matching = (int) state.getVisiblePortals().stream()
                .filter(p -> OmenTrack.symbolsMatch(p.getOmen(), state.getCurrentOmen()))
                .count();
        assertEquals(1, matching);

        state.setDoom(state.getDoom() + matching);
        assertEquals(1, state.getDoom());
    }

    @Test
    void advanceToRedMatchesThreeRedGates() {
        EhState state = new EhState();
        state.setCurrentOmenTrackIndex(1);
        state.setVisiblePortals(List.of(
                new Portal("sydney", "", "", "red"),
                new Portal("shanghai", "", "", "red"),
                new Portal("arkham", "", "", "red"),
                new Portal("tokyo", "", "", "blue")));

        state.setCurrentOmenTrackIndex(OmenTrack.advanceIndex(state.getCurrentOmenTrackIndex()));
        assertEquals("red", state.getCurrentOmen());

        int matching = (int) state.getVisiblePortals().stream()
                .filter(p -> OmenTrack.symbolsMatch(p.getOmen(), state.getCurrentOmen()))
                .count();
        assertEquals(3, matching);
    }
}
