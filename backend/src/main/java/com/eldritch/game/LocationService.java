package com.eldritch.game;

import com.eldritch.staticdata.ConfigService;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.function.Predicate;

@Service
public class LocationService {
    public static final int LOCATIONS_SIZE = 36;

    @Cacheable(value = "locations")
    public List<Location> getLocations() {
        Properties properties = ConfigService.getProperties("locations.properties");
        List<Location> locations = new ArrayList<>();

        // Process numbered locations (location01-location21)
        for (int i = 1; i <= 21; i++) {
            String prefix = "location" + (i < 10 ? "0" + i : i) + ".";
            Location location = addLocation(properties, prefix);
            locations.add(location);
        }

        // Process named cities (location22-location36)
        for (int i = 22; i <= LOCATIONS_SIZE; i++) {
            String prefix = "location" + i + ".";
            Location location = addLocation(properties, prefix);
            locations.add(location);
        }

        return locations;
    }

    private Location addLocation(Properties properties, String prefix) {
        String id = properties.getProperty(prefix + "id");
        String train = properties.getProperty(prefix + "train");
        String ship = properties.getProperty(prefix + "ship");
        String uncharted = properties.getProperty(prefix + "uncharted");
        String space = properties.getProperty(prefix + "space");


        // Initialize connections list by combining train, ship, and uncharted
        List<String> connections = new ArrayList<>();

        if (train != null && !train.isEmpty()) {
            connections.addAll(Arrays.asList(train.split(",")));
        }

        if (ship != null && !ship.isEmpty()) {
            connections.addAll(Arrays.asList(ship.split(",")));
        }

        if (uncharted != null && !uncharted.isEmpty()) {
            connections.addAll(Arrays.asList(uncharted.split(",")));
        }

        return new Location(id, train, ship, uncharted, space, connections);
    }

    /**
     * Returns a known location id when {@code key} matches a loaded location; otherwise the trimmed key unchanged.
     */
    public String resolveBoardLocationId(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        String k = key.trim();
        for (Location loc : getLocations()) {
            if (k.equals(loc.getId())) {
                return loc.getId();
            }
        }
        return k;
    }

    public Optional<Location> findById(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String key = resolveBoardLocationId(id.trim());
        for (Location loc : getLocations()) {
            if (key != null && key.equals(loc.getId())) {
                return Optional.of(loc);
            }
        }
        return Optional.empty();
    }

    /**
     * BFS over train/ship/uncharted connections: nearest location whose {@code space} matches
     * {@code spaceType} (e.g. {@code sea}). Returns the start location if it already has that space.
     *
     * <p>GAP-NEAREST-SEA / GAP-NEAREST-WILD (closed 19.09.2026): when several locations are equally
     * near, {@link #findNearestLocationIdWhere} picks the alphabetically first id. The rulebook has no
     * tie-break rule, but ties are the common case on this board — 11 of 18 cities have two or more
     * equally-near seas, and 9 of 18 the same for wilds — so the choice cannot be left to data order.
     */
    public Optional<String> findNearestLocationIdWithSpace(String fromLocationId, String spaceType) {
        if (spaceType == null || spaceType.isBlank()) {
            return Optional.empty();
        }
        String targetSpace = spaceType.trim();
        return findNearestLocationIdWhere(fromLocationId,
                loc -> targetSpace.equalsIgnoreCase(loc.getSpace()));
    }

    /**
     * BFS over train/ship/uncharted connections: nearest location satisfying {@code match}. Returns the
     * start location if it already matches, and {@link Optional#empty()} when nothing is reachable.
     *
     * <p>Used for both space lookups ({@code findNearestLocationIdWithSpace}) and content lookups such
     * as the Mi-go's Reckoning, which moves the monster to the nearest location holding a Clue.
     *
     * <p><b>Tie-break (GAP-NEAREST-*).</b> The whole distance level is scanned before any match is
     * accepted, so the result is always a true nearest location, and among equally-near ones the
     * alphabetically smallest id wins. Returning the first match found during traversal, as this method
     * used to, made the result depend on the order of {@code train}/{@code ship}/{@code uncharted} in
     * {@code locations.properties}: reordering the data would silently retarget every
     * {@code move_board_clue_to_nearest_sea} / {@code _wild} card.
     */
    public Optional<String> findNearestLocationIdWhere(String fromLocationId, Predicate<Location> match) {
        if (fromLocationId == null || fromLocationId.isBlank() || match == null) {
            return Optional.empty();
        }
        String start = resolveBoardLocationId(fromLocationId.trim());
        if (start == null || start.isBlank()) {
            return Optional.empty();
        }
        Map<String, Location> byId = new HashMap<>();
        for (Location loc : getLocations()) {
            if (loc.getId() != null) {
                byId.put(loc.getId(), loc);
            }
        }
        Location startLoc = byId.get(start);
        if (startLoc == null) {
            return Optional.empty();
        }
        if (match.test(startLoc)) {
            return Optional.of(startLoc.getId());
        }
        // Level-by-level: `frontier` is every location at the current distance.
        Set<String> visited = new HashSet<>();
        visited.add(start);
        List<String> frontier = new ArrayList<>();
        frontier.add(start);
        while (!frontier.isEmpty()) {
            List<String> nextFrontier = new ArrayList<>();
            List<String> matches = new ArrayList<>();
            for (String current : frontier) {
                Location loc = byId.get(current);
                if (loc == null || loc.getConnections() == null) {
                    continue;
                }
                for (String connRaw : loc.getConnections()) {
                    if (connRaw == null || connRaw.isBlank()) {
                        continue;
                    }
                    String conn = resolveBoardLocationId(connRaw.trim());
                    if (conn == null || conn.isBlank() || !visited.add(conn)) {
                        continue;
                    }
                    Location neighbor = byId.get(conn);
                    if (neighbor == null) {
                        continue;
                    }
                    if (match.test(neighbor)) {
                        matches.add(neighbor.getId());
                    }
                    nextFrontier.add(conn);
                }
            }
            if (!matches.isEmpty()) {
                // Deterministic tie-break among equally-near candidates: smallest id wins.
                return Optional.of(Collections.min(matches));
            }
            frontier = nextFrontier;
        }
        return Optional.empty();
    }
}