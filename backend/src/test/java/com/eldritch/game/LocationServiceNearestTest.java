package com.eldritch.game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocationServiceNearestTest {

    @Test
    void findNearestSeaFromCityUsesGraphDistance() {
        LocationService service = new LocationService();
        // location01 = city (San Francisco area); nearest sea via ship is location02
        assertEquals("location02", service.findNearestLocationIdWithSpace("location01", "sea").orElseThrow());
    }

    @Test
    void alreadyAtSeaReturnsSameLocation() {
        LocationService service = new LocationService();
        assertEquals("location02", service.findNearestLocationIdWithSpace("location02", "sea").orElseThrow());
    }

    @Test
    void findNearestSeaFromNamedCity() {
        LocationService service = new LocationService();
        assertTrue(service.findNearestLocationIdWithSpace("sanfrancisco", "sea").isPresent());
    }
}
