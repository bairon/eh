package com.eldritch.game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MythosReferenceServiceTest {

    private final MythosReferenceService service = new MythosReferenceService();

    @Test
    void greenStageTwoPlayers() {
        assertEquals(1, service.resolve("green", 2, MythosReferenceService.Metric.GATES));
        assertEquals(1, service.resolve("green", 2, MythosReferenceService.Metric.SURGE));
        assertEquals(1, service.resolve("green", 2, MythosReferenceService.Metric.CLUES));
    }

    @Test
    void blueStageFivePlayers() {
        assertEquals(3, service.resolve("blue", 5, MythosReferenceService.Metric.GATES));
        assertEquals(2, service.resolve("blue", 5, MythosReferenceService.Metric.SURGE));
        assertEquals(2, service.resolve("blue", 5, MythosReferenceService.Metric.CLUES));
    }

    @Test
    void playerBuckets() {
        assertEquals("1-3", MythosReferenceService.playerBucket(1));
        assertEquals("1-3", MythosReferenceService.playerBucket(3));
        assertEquals("4", MythosReferenceService.playerBucket(4));
        assertEquals("5-6", MythosReferenceService.playerBucket(6));
    }
}
