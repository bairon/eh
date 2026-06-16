package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MythosStepTest {

    @Test
    void parseListPreservesOrder() {
        List<MythosStep> steps = MythosStep.parseList("omen,reckoning,gates,surge,clues,rumor:tokyo,elder_signs:2");
        assertEquals(7, steps.size());
        assertEquals(MythosStep.Kind.OMEN, steps.get(0).kind());
        assertEquals(MythosStep.Kind.RECKONING, steps.get(1).kind());
        assertEquals(MythosStep.Kind.GATES, steps.get(2).kind());
        assertNull(steps.get(2).explicitCount());
        assertEquals(MythosStep.Kind.SURGE, steps.get(3).kind());
        assertEquals(MythosStep.Kind.CLUES, steps.get(4).kind());
        assertEquals("tokyo", ((MythosStep.RumorStep) steps.get(5)).locationId());
        assertEquals(2, ((MythosStep.ElderSignsStep) steps.get(6)).count());
    }

    @Test
    void parseExplicitCounts() {
        MythosStep gates = MythosStep.parseToken("gates:2");
        assertInstanceOf(MythosStep.GatesStep.class, gates);
        assertEquals(2, gates.explicitCount());
        MythosStep legacy = MythosStep.parseToken("spawn_rumor:location13");
        assertInstanceOf(MythosStep.RumorStep.class, legacy);
        assertEquals("location13", ((MythosStep.RumorStep) legacy).locationId());
    }
}
