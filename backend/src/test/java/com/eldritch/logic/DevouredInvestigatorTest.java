package com.eldritch.logic;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * «Сожранный сыщик» — GAP-DEVOURED (closed).
 *
 * <p>Spec/flash-reference.txt L52–63: a devoured investigator loses <b>all</b> possessions, doom rises
 * by 1, the token moves to the nearest city, and the investigator is out of play for good — unlike a
 * merely defeated investigator, who may return.
 */
class DevouredInvestigatorTest {

    @Test
    void devouredIdsAreTrackedDistinctlyFromDefeated() {
        EhState state = new EhState();
        assertFalse(state.isInvestigatorDevoured("inv1"), "fresh state has no devoured investigators");

        state.addDevouredInvestigatorId("inv1");
        assertTrue(state.isInvestigatorDevoured("inv1"));
        assertTrue(state.getDevouredInvestigatorIds().contains("inv1"));

        // Idempotent: devouring the same investigator twice must not duplicate history.
        state.addDevouredInvestigatorId("inv1");
        assertEquals(1, state.getDevouredInvestigatorIds().size());

        // Blank/null ids are ignored rather than recorded.
        state.addDevouredInvestigatorId(null);
        state.addDevouredInvestigatorId("  ");
        assertEquals(1, state.getDevouredInvestigatorIds().size());
    }

    @Test
    void devouredIdsOrderIsPreservedAndSettable() {
        EhState state = new EhState();
        state.addDevouredInvestigatorId("inv2");
        state.addDevouredInvestigatorId("inv1");
        assertEquals(List.of("inv2", "inv1"), state.getDevouredInvestigatorIds());

        state.setDevouredInvestigatorIds(null);
        assertTrue(state.getDevouredInvestigatorIds().isEmpty(), "null must not break the list");

        state.setDevouredInvestigatorIds(new ArrayList<>(List.of("inv3")));
        assertTrue(state.isInvestigatorDevoured("inv3"));
        assertFalse(state.isInvestigatorDevoured("inv2"), "assignment replaces the whole history");
    }

    /** Without any devoured ids, no investigator may report as devoured. */
    @Test
    void unknownInvestigatorIsNeverDevoured() {
        EhState state = new EhState();
        assertFalse(state.isInvestigatorDevoured(null));
        assertFalse(state.isInvestigatorDevoured("nobody"));
    }
}