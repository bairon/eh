package com.eldritch.ability.runtime;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StackingTest {

    @Test
    void setToReplacesValue() {
        assertEquals(1, Stacking.combine(7, "SET_TO", 1));
    }

    @Test
    void deltaAdds() {
        assertEquals(5, Stacking.combine(2, "DELTA", 3));
    }

    @Test
    void deltaSupportsNegatives() {
        assertEquals(3, Stacking.combine(5, "DELTA", -2));
    }

    @Test
    void minPicksSmaller() {
        assertEquals(1, Stacking.combine(7, "MIN", 1));
        assertEquals(0, Stacking.combine(0, "MIN", 1));
    }

    @Test
    void maxPicksLarger() {
        assertEquals(5, Stacking.combine(2, "MAX", 5));
        assertEquals(8, Stacking.combine(8, "MAX", 5));
    }

    @Test
    void nullSpecValueIsNoOp() {
        assertEquals(4, Stacking.combine(4, "DELTA", null));
    }

    @Test
    void unsupportedStrategyThrows() {
        assertThrows(IllegalArgumentException.class, () -> Stacking.combine(0, "WAT", 1));
    }

    @Test
    void toNumberAcceptsStrings() {
        assertEquals(3, Stacking.toNumber("3").intValue());
    }

    @Test
    void toNumberRejectsNonNumeric() {
        assertThrows(IllegalArgumentException.class, () -> Stacking.toNumber("abc"));
    }
}
