package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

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

    /**
     * GAP-NEAREST-*: ties are the normal case on this board — 11 of the 18 cities have two or more
     * equally-near seas. Whichever one is returned must be at the true minimum distance, otherwise a
     * card would move a clue further than it should.
     */
    @Test
    void nearestSeaIsAlwaysAtMinimumDistance() {
        LocationService service = new LocationService();
        for (Location city : service.getLocations()) {
            if (!"city".equalsIgnoreCase(city.getSpace())) {
                continue;
            }
            Optional<String> picked = service.findNearestLocationIdWithSpace(city.getId(), "sea");
            assertTrue(picked.isPresent(), city.getId() + " must reach some sea");
            int pickedDist = distance(service, city.getId(), picked.get());
            int bestDist = Integer.MAX_VALUE;
            for (Location cand : service.getLocations()) {
                if (!"sea".equalsIgnoreCase(cand.getSpace())) {
                    continue;
                }
                int d = distance(service, city.getId(), cand.getId());
                if (d >= 0 && d < bestDist) {
                    bestDist = d;
                }
            }
            assertEquals(
                    bestDist,
                    pickedDist,
                    city.getId() + " picked " + picked.get() + " at distance " + pickedDist
                            + " but a sea exists at distance " + bestDist);
        }
    }

    /**
     * The tie-break must be a property of the ids, not of the order the connections happen to be
     * written in {@code locations.properties}, so the same question always gets the same answer.
     */
    @Test
    void tieBreakIsStableAcrossRepeatedLookups() {
        LocationService service = new LocationService();
        for (Location city : service.getLocations()) {
            if (!"city".equalsIgnoreCase(city.getSpace())) {
                continue;
            }
            String first = service.findNearestLocationIdWithSpace(city.getId(), "sea").orElseThrow();
            for (int i = 0; i < 5; i++) {
                assertEquals(first, service.findNearestLocationIdWithSpace(city.getId(), "sea").orElseThrow(),
                        city.getId() + " must answer the same way every time");
            }
        }
    }

    /** Among equally-near candidates the alphabetically smallest id wins, so the choice is reviewable. */
    @Test
    void tiedCandidatesResolveToTheSmallestId() {
        LocationService service = new LocationService();
        // buenosaires is one step from four seas (location03, location08, location11, location12);
        // location03 is the smallest of them, so the tie is broken predictably.
        assertEquals("location03", service.findNearestLocationIdWithSpace("buenosaires", "sea").orElseThrow());
        // location15 is one step from two seas (location11, location18); location11 wins.
        assertEquals("location11", service.findNearestLocationIdWithSpace("location15", "sea").orElseThrow());
        // sydney is one step from three seas (antarctica, location03, location18) and the named
        // 'antarctica' sorts before the numbered ids.
        assertEquals("antarctica", service.findNearestLocationIdWithSpace("sydney", "sea").orElseThrow());
    }

    /**
     * A custom predicate goes through the same nearest-then-tie-break path, which is what the Mi-go
     * Reckoning relies on when it seeks the nearest location holding a Clue.
     */
    @Test
    void customPredicateUsesTheSameNearestSemantics() {
        LocationService service = new LocationService();
        Optional<String> nearestWild = service.findNearestLocationIdWhere(
                "london", loc -> "wild".equalsIgnoreCase(loc.getSpace()));
        assertTrue(nearestWild.isPresent());
        assertEquals("location09", nearestWild.get(),
                "london is one step from the wild at location09");
    }

    /** No connection path to a matching space means empty, not the start location. */
    @Test
    void impossibleMatchReturnsEmpty() {
        LocationService service = new LocationService();
        assertTrue(service.findNearestLocationIdWhere("london", loc -> false).isEmpty());
        assertTrue(service.findNearestLocationIdWithSpace("london", "no-such-space").isEmpty());
        assertTrue(service.findNearestLocationIdWithSpace("london", null).isEmpty());
        assertTrue(service.findNearestLocationIdWithSpace(null, "sea").isEmpty());
    }

    /** BFS hop count between two board locations, or -1 when unreachable. */
    private static int distance(LocationService service, String from, String to) {
        java.util.Map<String, Location> byId = new java.util.HashMap<>();
        for (Location l : service.getLocations()) {
            byId.put(l.getId(), l);
        }
        java.util.Deque<String> queue = new java.util.ArrayDeque<>();
        java.util.Map<String, Integer> dist = new java.util.HashMap<>();
        queue.add(from);
        dist.put(from, 0);
        while (!queue.isEmpty()) {
            String cur = queue.poll();
            int d = dist.get(cur);
            if (cur.equals(to)) {
                return d;
            }
            Location loc = byId.get(cur);
            if (loc == null || loc.getConnections() == null) {
                continue;
            }
            for (String conn : loc.getConnections()) {
                String id = service.resolveBoardLocationId(conn);
                if (id != null && !id.isBlank() && !dist.containsKey(id) && byId.containsKey(id)) {
                    dist.put(id, d + 1);
                    queue.add(id);
                }
            }
        }
        return -1;
    }
}
