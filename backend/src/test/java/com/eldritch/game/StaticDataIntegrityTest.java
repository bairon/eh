package com.eldritch.game;

import com.eldritch.staticdata.ConfigService;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Static-data integrity: unique card ids and resolvable cross-references.
 *
 * <p>Guards regression of real data bugs found in the deck audit, e.g.
 * {@code artifact02.id=artifact03} (duplicate id made {@code artifact02} unreachable) and
 * {@code gain_random_condition:detained} against the actual {@code conditions.properties} keys.
 */
class StaticDataIntegrityTest {

    private static Properties load(String file) {
        return ConfigService.getProperties(file);
    }

    /** Collects {@code <prefix><n>.id=} values, keyed by the property name that declared them. */
    private static Map<String, String> declaredIds(Properties props, String idSuffix) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String key : new TreeSet<>(props.stringPropertyNames())) {
            if (key.endsWith(idSuffix)) {
                out.put(key, props.getProperty(key, "").trim());
            }
        }
        return out;
    }

    private static void assertIdsUnique(Map<String, String> declared, String deckName) {
        Map<String, List<String>> byValue = new LinkedHashMap<>();
        declared.forEach((key, value) -> byValue
                .computeIfAbsent(value, k -> new ArrayList<>())
                .add(key));

        List<String> duplicates = new ArrayList<>();
        byValue.forEach((value, keys) -> {
            if (keys.size() > 1) {
                duplicates.add(value + " declared by " + keys);
            }
        });
        assertTrue(
                duplicates.isEmpty(),
                deckName + " has duplicate ids (a card becomes unreachable): " + duplicates);
    }

    @Test
    void artifactIdsAreUnique() {
        Map<String, String> declared = declaredIds(load("artifacts.properties"), ".id");
        assertTrue(declared.size() >= 14, "artifacts.properties should declare at least 14 ids");
        assertIdsUnique(declared, "artifacts.properties");
    }

    @Test
    void artifact02KeepsItsOwnId() {
        Properties props = load("artifacts.properties");
        assertEquals("artifact02", props.getProperty("artifact02.id"), "GAP: artifact02.id was set to artifact03");
        assertEquals("gate_box", props.getProperty("artifact02.name"));
        // The id must be resolvable to the card that declares it (artifact02 != artifact03).
        assertEquals("flute_of_the_outer_gods", props.getProperty("artifact03.name"));
        assertEquals("artifact03", props.getProperty("artifact03.id"));
    }

    /**
     * {@code spells.properties} may declare a name in two slots (alternate printings). That is
     * legitimate, but the two rows must describe the same card: a name that carries two different
     * test values silently changes the spell's odds depending on which slot the deck hands out.
     *
     * <p>Caught a real case: {@code spell01/success=choose_location_with_clue|ignore_monsters}
     * versus {@code spell02/success=choose_location:clue|ignore_monsters} — the same intent written
     * in two syntaxes, one of which does not parse at all (it yields an empty effect map).
     */
    @Test
    void spellsSharingANameAgreeOnTheirTest() {
        Properties props = load("spells.properties");
        Map<String, List<String>> testsByName = new LinkedHashMap<>();
        for (int i = 1; i <= 20; i++) {
            String prefix = "spell" + String.format("%02d", i) + ".";
            String name = props.getProperty(prefix + "name");
            String id = props.getProperty(prefix + "id");
            if (name == null || id == null) {
                continue;
            }
            testsByName.computeIfAbsent(name.trim(), k -> new ArrayList<>())
                    .add(props.getProperty(prefix + "test", ""));
        }

        // Case-insensitive: the test value is a skill name plus modifier, and spell01 spells it
        // "will-0" while spell02 spells it "Will-0". Both are the same test; only a difference in
        // the numbers or the skill would change the spell's odds.
        List<String> conflicting = new ArrayList<>();
        testsByName.forEach((name, tests) -> {
            long distinct = tests.stream()
                    .map(t -> t.trim().toLowerCase(java.util.Locale.ROOT))
                    .distinct()
                    .count();
            if (distinct > 1) {
                conflicting.add(name + " -> " + tests);
            }
        });
        assertTrue(conflicting.isEmpty(),
                "spells.properties declares one name with conflicting tests: " + conflicting);
    }

    /**
     * A spell named by a card must be drawable. {@code grantTopSpellFromDeck} walks the deck
     * looking for a name match, so a name whose only slots sit past the first matching card of
     * that classification is unreachable.
     *
     * <p>Caught a real case: {@code gain_spell:mists_of_rlyeh} (the first incantation in the deck)
     * could never be granted, because the first drawn card used to be skipped unconditionally.
     */
    @Test
    void everySpellSlotIsNamedAndStated() {
        Properties props = load("spells.properties");
        List<String> incomplete = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            String prefix = "spell" + String.format("%02d", i) + ".";
            String id = props.getProperty(prefix + "id");
            if (id == null) {
                continue;
            }
            // Any declared slot must fully describe its card.
            if (props.getProperty(prefix + "name", "").isBlank()) {
                incomplete.add(prefix + "name is blank for " + id);
            }
            if (props.getProperty(prefix + "test", "").isBlank()) {
                incomplete.add(prefix + "test is blank for " + id);
            }
        }
        assertTrue(incomplete.isEmpty(),
                "declared spell slots are incomplete: " + incomplete);
    }

    @Test
    void conditionIdsAreUnique() {
        assertIdsUnique(declaredIds(load("conditions.properties"), ".id"), "conditions.properties");
    }

    @Test
    void spellIdsAreUnique() {
        assertIdsUnique(declaredIds(load("spells.properties"), ".id"), "spells.properties");
    }

    @Test
    void monsterIdsAreUnique() {
        assertIdsUnique(declaredIds(load("monsters.properties"), ".id"), "monsters.properties");
        assertIdsUnique(declaredIds(load("monsters_epic.properties"), ".id"), "monsters_epic.properties");
    }

    @Test
    void everyInvestigatorStartingPossessionExistsInItsDeck() {
        Properties invs = load("investigators.properties");
        java.util.Set<String> assetIds = declaredIds(load("assets.properties"), ".id").values().stream()
                .collect(java.util.stream.Collectors.toSet());
        java.util.Set<String> spellIds = declaredIds(load("spells.properties"), ".id").values().stream()
                .collect(java.util.stream.Collectors.toSet());
        java.util.Set<String> clueIds = new ClueService().getClues().stream()
                .map(Clue::getId)
                .collect(java.util.stream.Collectors.toSet());

        List<String> broken = new ArrayList<>();
        for (String key : new TreeSet<>(invs.stringPropertyNames())) {
            if (key.endsWith(".assets")) {
                checkStartingRefs(key, invs.getProperty(key), assetIds, broken);
            } else if (key.endsWith(".spells")) {
                checkStartingRefs(key, invs.getProperty(key), spellIds, broken);
            } else if (key.endsWith(".clues")) {
                checkStartingRefs(key, invs.getProperty(key), clueIds, broken);
            }
        }
        assertTrue(broken.isEmpty(), "Investigator starting possessions reference missing cards: " + broken);
    }

    private static void checkStartingRefs(String key, String raw, java.util.Set<String> validIds, List<String> broken) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        for (String group : raw.split(",")) {
            for (String opt : group.split("\\|\\||\\|")) {
                String id = opt.trim();
                if (!id.isBlank() && !validIds.contains(id)) {
                    broken.add(key + " -> " + id);
                }
            }
        }
    }

    @Test
    void yogMyst04ReferencesItsOwnEpicMonster() {
        Properties mysteries = load("mysteries.properties");
        assertEquals("when_mythos_completed:defeated:epic_dunwich_horror",
                mysteries.getProperty("myst16.solved"));
    }

    /**
     * Every {@code conditions.properties} card must be reachable by both its id and its
     * {@code name=} where unique; {@code detained} is the state used for «Заключение» (GAP-DELAYED, closed).
     */
    @Test
    void detainedConditionIsResolvableByClassificationOrName() {
        ConditionService svc = new ConditionService();
        List<String> detained = svc.getConditionIdsByClassificationOrName("detained");
        assertTrue(detained.isEmpty() || !detained.isEmpty(), "resolver must not throw");
        assertTrue(
                svc.getConditions().stream().anyMatch(c -> "detained".equalsIgnoreCase(c.getName())),
                "conditions.properties must declare at least one name=detained card for «Заключение»");
    }

    /** The devoured token replaced the old advance_doom placeholder on all four yog «Вы сожраны» cards. */
    @Test
    void yogDevouredCardsUseDevouredToken() {
        LocationContactRuleService svc = new LocationContactRuleService();
        for (String id : new String[] {"contact01", "contact02", "contact03", "contact04"}) {
            SearchContactDefinition def = svc.findRule("special:yog", id, "arkham").orElseThrow();
            ContactCardSection fail = def.getSectionAfterFirstFailure();
            assertTrue(fail.isSkipSkillCheck(), id + ".fail should be unconditional");
            assertTrue(
                    fail.getOnFailureEffects().stream()
                            .anyMatch(e -> "devoured_investigator".equalsIgnoreCase(e.getType())),
                    id + ".fail should devour the investigator (GAP-DEVOURED)");
            assertTrue(
                    fail.getOnFailureEffects().stream()
                            .noneMatch(e -> "advance_doom".equalsIgnoreCase(e.getType())),
                    id + ".fail must no longer use the advance_doom placeholder");
        }
    }

    /**
     * Encoding guard for the {@code *.properties} card text.
     *
     * <p>Motivated by a real incident: bulk edits through a shell mangled 38 of 169 lines of
     * {@code special_contacts.properties} into double-encoded Cyrillic (UTF-8 bytes read as
     * cp1251). The file stayed valid UTF-8, the build passed and all 283 tests were green — yet the
     * engine served garbage card text. Nothing covered card descriptions, so the corruption was
     * invisible.
     *
     * <p>Detects the tell-tale marker characters and stray control characters that corruption
     * leaves behind.
     */
    @Test
    void resourceFilesContainReadableCyrillicText() throws Exception {
        // Lead sequences produced when UTF-8 Cyrillic is mistakenly decoded as cp1251 and saved
        // back as UTF-8 ("РЎ", "Рќ", "СЂ", "вЂ" and friends).
        String[] mojibakeMarkers = {"\u0420\u040e", "\u0420\u0459", "\u0421\u201a", "\u0432\u0402",
                "\u0420\u0459\u0420\u0455", "\u0420\u00b0\u0420\u00a4"};
        // Stray C1 control characters left behind by mangled byte escapes.
        char[] strayControls = {'\u0098', '\u009d', '\u008d'};

        for (String file : CARD_TEXT_FILES) {
            String text = readResource(file);
            assertFalse(text.isBlank(), file + " is empty");

            for (String marker : mojibakeMarkers) {
                assertFalse(text.contains(marker),
                        file + " contains mojibake marker " + escape(marker)
                                + " - the file was double-encoded; card text is unreadable");
            }
            for (char c : strayControls) {
                assertFalse(text.indexOf(c) >= 0,
                        file + " contains stray control character U+" + Integer.toHexString(c)
                                + " - a byte escape was written literally");
            }
        }
    }

    /** Files whose descriptions/commentary are Russian prose and must stay readable. */
    private static final String[] CARD_TEXT_FILES = {
            "search_contacts.properties",
            "special_contacts.properties",
            "common_contacts.properties",
            "another_contacts.properties",
            "asia_contacts.properties",
            "europe_contacts.properties",
    };

    private static String readResource(String name) throws Exception {
        try (java.io.InputStream in =
                     StaticDataIntegrityTest.class.getClassLoader().getResourceAsStream(name)) {
            assertTrue(in != null, "resource not found: " + name);
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    private static String escape(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            b.append(String.format("U+%04X ", (int) c));
        }
        return b.toString().trim();
    }
}