package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the board data itself. The loader silently ignores a connection token that does not match any
 * location id, which hides graph holes: the board looks complete while a route quietly does not exist.
 * {@code location01.ship=sanfrancisco,19} was exactly that bug — the intended {@code location19} edge
 * was unreachable from location01.
 */
class LocationsDataIntegrityTest {

    private static Properties load() {
        Properties p = new Properties();
        try (InputStream in = LocationsDataIntegrityTest.class
                .getResourceAsStream("/locations.properties")) {
            assertTrue(in != null, "locations.properties must be on the classpath");
            p.load(in);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return p;
    }

    /** Every declared id must be unique, so a connection token can only mean one place. */
    @Test
    void locationIdsAreUnique() {
        Properties p = load();
        Set<String> seen = new LinkedHashSet<>();
        List<String> duplicates = new ArrayList<>();
        for (String name : p.stringPropertyNames()) {
            if (!name.endsWith(".id")) {
                continue;
            }
            String id = p.getProperty(name).trim();
            if (!seen.add(id)) {
                duplicates.add(id);
            }
        }
        assertEquals(List.of(), duplicates, "duplicate location ids make connections ambiguous");
        assertEquals(36, seen.size(), "the EH board has 36 locations");
    }

    /**
     * The real regression: no connection token may be unresolvable. A numeric token such as {@code 19}
     * never matches an id (ids are {@code location19}), so it is dropped without any warning.
     */
    @Test
    void everyConnectionTokenResolvesToAKnownLocation() {
        Properties p = load();
        Set<String> ids = new LinkedHashSet<>();
        for (String name : p.stringPropertyNames()) {
            if (name.endsWith(".id")) {
                ids.add(p.getProperty(name).trim());
            }
        }
        List<String> dangling = new ArrayList<>();
        for (String name : p.stringPropertyNames()) {
            if (!(name.endsWith(".train") || name.endsWith(".ship") || name.endsWith(".uncharted"))) {
                continue;
            }
            String value = p.getProperty(name);
            if (value == null || value.isBlank()) {
                continue;
            }
            for (String token : value.split(",")) {
                String t = token.trim();
                if (t.isEmpty() || ids.contains(t)) {
                    continue;
                }
                dangling.add(name + " -> " + t);
            }
        }
        assertEquals(List.of(), dangling,
                "these connection tokens match no location id and are silently dropped by the loader");
    }

    /**
     * Connections are traversed as written, so a one-way edge is a real asymmetry on the board rather
     * than a free bonus. Pinning the reciprocal property for the specific edge that was broken keeps
     * the unintentional asymmetry from coming back.
     */
    @Test
    void location01AndLocation19AreConnectedBothWays() {
        LocationService service = new LocationService();
        Location one = service.getLocations().stream()
                .filter(l -> "location01".equals(l.getId())).findFirst().orElseThrow();
        Location nineteen = service.getLocations().stream()
                .filter(l -> "location19".equals(l.getId())).findFirst().orElseThrow();
        assertTrue(one.getConnections().contains("location19"),
                "location01 must list its ship route to location19");
        assertTrue(nineteen.getConnections().contains("location01"),
                "location19 must list its ship route to location01");
    }

    /**
     * Every board path (train, ship, uncharted) in Eldritch Horror is bidirectional. Guarding all three
     * route types across all 36 locations prevents one-way edges (such as {@code istanbul.train=...,pyramids}
     * while {@code pyramids.train=} was blank) from ever returning.
     */
    @Test
    void allBoardRoutesAreReciprocalAcrossTrainShipAndUncharted() {
        LocationService service = new LocationService();
        List<Location> all = service.getLocations();
        List<String> oneWay = new ArrayList<>();
        for (Location src : all) {
            for (Location dst : all) {
                if (src.getId().equals(dst.getId())) {
                    continue;
                }
                checkReciprocal(src, dst, "train", src.hasTrainConnectionTo(dst.getId()), dst.hasTrainConnectionTo(src.getId()), oneWay);
                checkReciprocal(src, dst, "ship", src.hasShipConnectionTo(dst.getId()), dst.hasShipConnectionTo(src.getId()), oneWay);
                checkReciprocal(src, dst, "uncharted", src.hasUnchartedConnectionTo(dst.getId()), dst.hasUnchartedConnectionTo(src.getId()), oneWay);
            }
        }
        assertEquals(List.of(), oneWay, "every board route must exist in both directions: " + oneWay);
    }

    private static void checkReciprocal(Location from, Location to, String type, boolean fwd, boolean bwd, List<String> out) {
        if (fwd && !bwd) {
            out.add(from.getId() + " -> " + to.getId() + " (" + type + ") missing reverse");
        } else if (!fwd && bwd) {
            out.add(to.getId() + " -> " + from.getId() + " (" + type + ") missing reverse");
        }
    }

    @Test
    void pyramidsAndIstanbulAreConnectedBothWaysByTrain() {
        LocationService service = new LocationService();
        Location pyramids = service.findById("pyramids").orElseThrow();
        Location istanbul = service.findById("istanbul").orElseThrow();
        assertTrue(pyramids.hasTrainConnectionTo("istanbul"), "Pyramids must have a train connection to Istanbul");
        assertTrue(istanbul.hasTrainConnectionTo("pyramids"), "Istanbul must have a train connection to Pyramids");
        assertTrue(pyramids.getConnections().contains("istanbul"), "Pyramids adjacency list must include Istanbul");
        assertTrue(istanbul.getConnections().contains("pyramids"), "Istanbul adjacency list must include Pyramids");
    }
}