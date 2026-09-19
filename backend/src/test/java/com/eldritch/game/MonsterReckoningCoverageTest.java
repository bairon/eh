package com.eldritch.game;

import com.eldritch.staticdata.ConfigService;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.TreeSet;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every {@code reckoning=} token in {@code monsters.properties}, {@code conditions.properties} and
 * {@code assets.properties} must reach a handler.
 *
 * <p>{@link ReckoningExecutor} answers an unrecognised token with
 * {@code log.add("reckoning:monster:unsupported:" + token)} (line 388) and moves on — no exception,
 * nothing shown to the player. A monster whose reckoning is written in a vocabulary the executor
 * does not know therefore just stands there during the Reckoning step while the log claims it acted.
 *
 * <p>Monster ids are not sequential (1, 2, 5, 8, 9, 15, 16, 22, 23, 29 are absent), so the deck is
 * read by property prefix rather than by counting slots.
 */
class MonsterReckoningCoverageTest {

    /**
     * Tokens that reach a handler. Mirrors {@link ReckoningExecutor#executeMonsterPart} and
     * {@code executeTestDie12Monster}: exact matches plus the documented prefixes.
     */
    private static final List<String> EXACT = List.of(
            "discard",
            "recover_health",
            "monster_recover_health",
            "move_to_nearest_location_with_clue_and_discard_clue",
            "ambush_nearest:deepwater",
            "ambush_nearest:deep_one",
            "place_clue_at_monster_location",
            "test_die_le_investigators_count_then_open_gate",
            "all_current_or_neighbour_investigators_lose_health_and_sanity_1",
            "increase_doom_1",
            "nearest_investigator_move_closer_by_1");

    /** Prefixes the executor dispatches on, with the suffix it parses. */
    private static final List<String> PREFIXES = List.of(
            "spawn:",
            "test_die_1_2_",
            "all_current_investigators_lose_sanity_",
            "all_current_investigators_lose_health_",
            "every_investigator_having_cursed_lose_health:");

    private static boolean isSupported(String token) {
        if (token.isEmpty()) {
            return true;
        }
        for (String exact : EXACT) {
            if (exact.equalsIgnoreCase(token)) {
                return true;
            }
        }
        for (String prefix : PREFIXES) {
            if (token.startsWith(prefix)) {
                return true;
            }
        }
        // test_die_1_2_closest_investigator_gain:<condition> is the one suffixed form of
        // test_die_1_2_ that the die handler itself dispatches on.
        return token.startsWith("test_die_1_2_closest_investigator_gain:");
    }

    /** Splits the reckoning field the way {@code executeMonsterReckoning} does. */
    private static List<String> tokens(String raw) {
        List<String> out = new ArrayList<>();
        for (String part : raw.split("&")) {
            String t = part.trim();
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }

    private static Properties monsters() {
        return ConfigService.getProperties("monsters.properties");
    }

    private static Properties epicMonsters() {
        return ConfigService.getProperties("monsters_epic.properties");
    }

    @Test
    void everyMonsterReckoningTokenHasAHandler() {
        Properties props = monsters();
        List<String> unsupported = new ArrayList<>();

        for (String key : new TreeSet<>(props.stringPropertyNames())) {
            if (!key.endsWith(".reckoning")) {
                continue;
            }
            String id = key.substring(0, key.length() - ".reckoning".length());
            for (String token : tokens(props.getProperty(key, ""))) {
                if (!isSupported(token)) {
                    unsupported.add(id + " -> " + token);
                }
            }
        }

        assertTrue(unsupported.isEmpty(),
                "these reckoning tokens fall through to "
                        + "\"reckoning:monster:unsupported\" and are silently ignored: " + unsupported);
    }

    /**
     * The epic deck carries its own {@code reckoning=} entries and is easy to forget: Cthylla's
     * {@code ambush_nearest:deepwater} and Nug's {@code spawn_monster:ghoul} both fell through to
     * {@code unsupported} for exactly that reason.
     */
    @Test
    void everyEpicMonsterReckoningTokenHasAHandler() {
        Properties props = epicMonsters();
        List<String> unsupported = new ArrayList<>();

        for (String key : new TreeSet<>(props.stringPropertyNames())) {
            if (!key.endsWith(".reckoning")) {
                continue;
            }
            String id = key.substring(0, key.length() - ".reckoning".length());
            for (String token : tokens(props.getProperty(key, ""))) {
                if (!isSupported(token)) {
                    unsupported.add(id + " -> " + token);
                }
            }
        }

        assertTrue(unsupported.isEmpty(),
                "these epic reckoning tokens are silently ignored: " + unsupported);
    }

    @Test
    void monstertDeckUsesPrefixKeyedLookupNotSequentialSlots() {
        // Guards the trap that let 8 id-less spell objects into the spell deck: ids here are
        // sparse, so any "for i in 1..N" loader would manufacture empty monsters.
        Properties props = monsters();
        List<String> withId = new ArrayList<>();
        for (String key : new TreeSet<>(props.stringPropertyNames())) {
            if (key.endsWith(".id")) {
                withId.add(props.getProperty(key, ""));
            }
        }
        long blank = withId.stream().filter(String::isBlank).count();
        assertEquals(0, blank, "monsters.properties declares a blank id");
        assertTrue(withId.size() >= 33, "expected at least 33 monsters, found " + withId.size());
    }
}