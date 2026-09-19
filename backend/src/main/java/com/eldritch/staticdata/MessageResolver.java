package com.eldritch.staticdata;

import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.ResourceBundle;
import java.util.TreeSet;

/**
 * Resolves localized text for a key, with graceful fallback to the key itself.
 *
 * <p>Rule files (contact/mythos/mystery/condition decks) stay language-neutral: their
 * {@code *.description} values hold a <em>localization key</em>, and the actual prose lives in
 * language bundles (see {@code cards_ru.properties}). This keeps rules and prose in separate files,
 * so a corrupted translation can never break card mechanics and vice versa.
 *
 * <p>Values that are not localization keys are returned unchanged, so existing literal text keeps
 * working during migration.
 */
@Service
public class MessageResolver {

    /** Bundle basename prefix for card text. */
    public static final String CARDS_BUNDLE = "cards";

    /**
     * Marker every card localization key starts with. Keys are namespaced so a literal description
     * can never be mistaken for a key by accident.
     */
    public static final String KEY_PREFIX = "card.";

    /**
     * Additional key namespaces.
     *
     * <p>Card prose lives under {@link #KEY_PREFIX}; monster names and rules text use {@code monster.}
     * because they belong to the monster deck rather than to a single card entry. Every namespace must
     * be listed here, otherwise {@link #isKey} rejects the value and the raw key is shown to the player.
     */
    private static final List<String> KEY_PREFIXES = List.of(KEY_PREFIX, "monster.");

    /**
     * Resolves {@code value} as a localization key for the given locale.
     *
     * @param value  raw property value (a key such as {@code card.search.contact01.city}, or literal
     *               text)
     * @param locale target locale; {@code null} falls back to English
     * @return localized text, or {@code value} unchanged when it is not a resolvable key
     */
    public String resolve(String value, Locale locale) {
        if (value == null || value.isBlank() || !isKey(value)) {
            return value;
        }
        String key = value.trim();
        ResourceBundle bundle = load(CARDS_BUNDLE, locale);
        if (bundle != null && bundle.containsKey(key)) {
            String text = bundle.getString(key);
            if (text != null && !text.isBlank()) {
                return text;
            }
        }
        // Unresolved key: return the key so the gap is visible instead of silently empty.
        return key;
    }

    /** True when {@code value} looks like a card localization key rather than literal prose. */
    public static boolean isKey(String value) {
        if (value == null) {
            return false;
        }
        String v = value.trim();
        // Keys contain a dot-separated path and no whitespace.
        if (v.indexOf(' ') >= 0 || v.indexOf('\t') >= 0) {
            return false;
        }
        for (String prefix : KEY_PREFIXES) {
            if (v.startsWith(prefix) && v.length() > prefix.length()
                    && v.indexOf('.', prefix.length()) > 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * Loads the cards bundle for an explicit language tag.
     *
     * <p>Deliberately avoids {@link ResourceBundle#getBundle(String, Locale)}: that method falls back
     * to the <em>JVM default locale</em> bundle when the requested one is absent, which would serve
     * Russian text to an English user on a Russian machine. Here the candidate chain is explicit and
     * ends at the language-neutral base bundle.
     */
    private ResourceBundle load(String baseName, Locale locale) {
        Locale target = locale != null ? locale : Locale.ENGLISH;
        String lang = target.getLanguage();
        List<String> candidates = new ArrayList<>();
        if (lang != null && !lang.isBlank() && !"en".equals(lang)) {
            candidates.add(baseName + "_" + lang);
        }
        candidates.add(baseName + "_en");
        candidates.add(baseName);

        ClassLoader cl = MessageResolver.class.getClassLoader();
        for (String name : candidates) {
            try (InputStream in = cl.getResourceAsStream(name + ".properties")) {
                if (in == null) {
                    continue;
                }
                Properties p = new Properties();
                p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
                return new MapBackedBundle(name, target, p);
            } catch (IOException e) {
                // Try the next candidate.
            }
        }
        return null;
    }

    /** Minimal {@link ResourceBundle} over already-loaded properties. */
    private static final class MapBackedBundle extends ResourceBundle {
        private final String name;
        private final Locale locale;
        private final Map<String, String> values;

        MapBackedBundle(String name, Locale locale, Properties p) {
            this.name = name;
            this.locale = locale;
            this.values = new HashMap<>();
            for (String key : p.stringPropertyNames()) {
                values.put(key, p.getProperty(key));
            }
        }

        @Override
        protected Object handleGetObject(String key) {
            return values.get(key);
        }

        @Override
        public Enumeration<String> getKeys() {
            return Collections.enumeration(new TreeSet<>(values.keySet()));
        }

        @Override
        public boolean containsKey(String key) {
            return values.containsKey(key);
        }

        @Override
        public String toString() {
            return name;
        }
    }
}
