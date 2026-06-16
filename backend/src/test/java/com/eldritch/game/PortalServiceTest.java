package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class PortalServiceTest {

    @Test
    void loadsNinePortalsWithOmenSymbols() {
        PortalService portalService = new PortalService();
        assertEquals(9, portalService.getPortals().size());

        Map<String, String> omenByCity = portalService.getPortals().stream()
                .collect(Collectors.toMap(Portal::getCityId, Portal::getOmen));

        assertEquals("red", omenByCity.get("sydney"));
        assertEquals("blue", omenByCity.get("buenosaires"));
        assertEquals("blue", omenByCity.get("london"));
        assertEquals("red", omenByCity.get("shanghai"));
        assertEquals("red", omenByCity.get("arkham"));
        assertEquals("green", omenByCity.get("sanfrancisco"));
        assertEquals("blue", omenByCity.get("tokyo"));
        assertEquals("green", omenByCity.get("istanbul"));
        assertEquals("red", omenByCity.get("rome"));
    }

    @Test
    void everyPortalHasNormalizedOmen() {
        for (Portal portal : new PortalService().getPortals()) {
            assertNotNull(portal.getOmen());
            assertEquals(portal.getOmen(), OmenTrack.normalizeSymbol(portal.getOmen()));
        }
    }
}
