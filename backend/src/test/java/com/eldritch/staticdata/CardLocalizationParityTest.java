package com.eldritch.staticdata;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the card localization bundles.
 *
 * <p>Motivated by a real desync: {@code static_data_ru.properties} had drifted 40 keys behind the
 * base file, and nothing detected it. These tests make the rule decks and the bundles provably
 * consistent, so a missing or mistyped key fails the build instead of silently shipping a raw key
 * to the player.
 */
class CardLocalizationParityTest {

    /** Rule decks whose {@code *.description} must point at a resolvable key. */
    private static final String[] RULE_DECKS = {
            "another_contacts.properties",
            "search_contacts.properties",
            "special_contacts.properties",
            "common_contacts.properties",
            "america_contacts.properties",
            "europe_contacts.properties",
            "asia_contacts.properties",
            "expedition_contacts.properties",
    };

    private static Properties load(String name) throws Exception {
        try (InputStream in = CardLocalizationParityTest.class
                .getClassLoader().getResourceAsStream(name)) {
            assertTrue(in != null, "resource not found: " + name);
            Properties p = new Properties();
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            return p;
        }
    }

    @Test
    @DisplayName("every card description key resolves in cards_ru.properties")
    void everyDescriptionKeyResolves() throws Exception {
        Properties ru = load("cards_ru.properties");

        int checked = 0;
        TreeSet<String> missing = new TreeSet<>();
        for (String deck : RULE_DECKS) {
            Properties props = load(deck);
            for (String key : props.stringPropertyNames()) {
                if (!key.endsWith(".description")) {
                    continue;
                }
                String value = props.getProperty(key, "").trim();
                if (value.isEmpty()) {
                    continue;
                }
                assertTrue(MessageResolver.isKey(value),
                        deck + " " + key + " should hold a localization key, got: " + value);
                checked++;
                if (!ru.containsKey(value)) {
                    missing.add(deck + " -> " + value);
                }
            }
        }

        assertTrue(checked > 0, "no description keys found; migration may have regressed");
        assertTrue(missing.isEmpty(),
                "unresolvable description keys (would render raw keys to the player): " + missing);
    }

    @Test
    @DisplayName("cards_ru.properties has no empty or dangling entries")
    void bundleIsWellFormed() throws Exception {
        Properties ru = load("cards_ru.properties");
        assertFalse(ru.isEmpty(), "cards_ru.properties is empty");

        TreeSet<String> bad = new TreeSet<>();
        for (String key : ru.stringPropertyNames()) {
            String value = ru.getProperty(key, "").trim();
            if (!MessageResolver.isKey(key)) {
                bad.add("malformed key: " + key);
            } else if (value.isEmpty()) {
                bad.add("empty text: " + key);
            }
        }
        assertTrue(bad.isEmpty(), "bundle problems: " + bad);
    }

    @Test
    @DisplayName("cards_en has exactly the same key set as cards_ru")
    void ruAndEnKeysMatch() throws Exception {
        Properties ru = load("cards_ru.properties");
        Properties en = load("cards_en.properties");

        TreeSet<String> onlyRu = new TreeSet<>(ru.stringPropertyNames());
        onlyRu.removeAll(en.stringPropertyNames());

        TreeSet<String> onlyEn = new TreeSet<>(en.stringPropertyNames());
        onlyEn.removeAll(ru.stringPropertyNames());

        assertTrue(onlyRu.isEmpty(), "keys present in ru but missing in en: " + onlyRu);
        assertTrue(onlyEn.isEmpty(), "keys present in en but missing in ru: " + onlyEn);
    }

    @Test
    @DisplayName("an English request never returns Russian text")
    void englishDoesNotLeakRussian() {
        // Regression guard: ResourceBundle.getBundle(name, ENGLISH) falls back to the JVM default
        // locale bundle, which served Russian text to English users on a Russian machine.
        MessageResolver resolver = new MessageResolver();
        String key = "card.another.contact02.any";

        String ru = resolver.resolve(key, new java.util.Locale("ru"));
        String en = resolver.resolve(key, java.util.Locale.ENGLISH);

        assertFalse(ru.equals(en), "ru and en resolved to identical text: " + ru);
        assertFalse(en.contains("Таймс-сквер"),
                "English locale leaked Russian text: " + en);
        assertFalse(en.matches(".*\\p{IsCyrillic}{3,}.*"),
                "English locale returned Cyrillic prose: " + en);
    }

    @Test
    @DisplayName("the bundle holds the whole card corpus")
    void bundleCoversCorpus() throws Exception {
        // An unexpected drop in size signals a path-normalisation bug where distinct cards
        // collapsed onto one key feed.
        Properties ru = load("cards_ru.properties");
        assertTrue(ru.size() >= 300,
                "expected the full card corpus (>=300 keys), found " + ru.size());
    }
}