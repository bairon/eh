package com.eldritch.game;

import com.eldritch.staticdata.ConfigService;
import com.eldritch.staticdata.MessageResolver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.TreeSet;

/**
 * Loads monster cards from {@code monsters.properties} (normal) and {@code monsters_epic.properties}
 * (epic).
 *
 * <p>Cards are read by property prefix, not by counting slots: monster numbering is not contiguous
 * (01, 02, 08, 09, 15, 16, 22, 23 and 29 belong to the epic deck), so a sequential loop would have to
 * guess how many slots exist and would silently drop or invent cards.
 */
@Service
public class MonsterService {
    private static final String NORMAL_FILE = "monsters.properties";
    private static final String EPIC_FILE = "monsters_epic.properties";

    private final MessageResolver messageResolver;

    public MonsterService() {
        this(new MessageResolver());
    }

    @Autowired
    public MonsterService(MessageResolver messageResolver) {
        this.messageResolver = messageResolver != null ? messageResolver : new MessageResolver();
    }

    @Cacheable(value = "normal_monsters")
    public List<Monster> getNormalMonsters() {
        return loadMonsters(NORMAL_FILE, null);
    }

    @Cacheable(value = "epic_monsters")
    public List<Monster> getEpicMonsters() {
        return loadMonsters(EPIC_FILE, null);
    }

    /** Normal monsters with card text and names resolved into {@code locale}. */
    public List<Monster> getNormalMonsters(Locale locale) {
        return loadMonsters(NORMAL_FILE, locale);
    }

    /** Epic monsters with card text and names resolved into {@code locale}. */
    public List<Monster> getEpicMonsters(Locale locale) {
        return loadMonsters(EPIC_FILE, locale);
    }

    /** Looks up one card by its id (e.g. {@code monster06}), or {@code null} when unknown. */
    public Monster findById(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        for (Monster monster : loadMonsters(NORMAL_FILE, null)) {
            if (id.equals(monster.getId())) {
                return monster;
            }
        }
        for (Monster monster : loadMonsters(EPIC_FILE, null)) {
            if (id.equals(monster.getId())) {
                return monster;
            }
        }
        return null;
    }

    /**
     * All card ids across both decks, in deck order (normal first, then epic).
     *
     * <p>Used by integrity checks to compare the data against the scans on disk.
     */
    public List<String> allMonsterIds() {
        List<String> ids = new ArrayList<>();
        for (Monster monster : loadMonsters(NORMAL_FILE, null)) {
            ids.add(monster.getId());
        }
        for (Monster monster : loadMonsters(EPIC_FILE, null)) {
            if (!ids.contains(monster.getId())) {
                ids.add(monster.getId());
            }
        }
        return ids;
    }

    private List<Monster> loadMonsters(String filename, Locale locale) {
        Properties properties = ConfigService.getProperties(filename);
        List<Monster> monsters = new ArrayList<>();

        for (String prefix : prefixes(properties)) {
            monsters.add(createMonster(properties, prefix, locale));
        }

        return monsters;
    }

    /**
     * Card prefixes present in the file, ordered by numeric suffix.
     *
     * <p>Read from the properties rather than iterating {@code 1..N}, so the deck is exactly what the
     * data declares.
     */
    private List<String> prefixes(Properties properties) {
        TreeSet<String> ordered = new TreeSet<>((a, b) -> {
            int cmp = Integer.compare(suffixOf(a), suffixOf(b));
            return cmp != 0 ? cmp : a.compareTo(b);
        });
        for (String key : properties.stringPropertyNames()) {
            if (key.endsWith(".id")) {
                ordered.add(key.substring(0, key.length() - ".id".length()));
            }
        }
        return new ArrayList<>(ordered);
    }

    private static int suffixOf(String prefix) {
        int i = 0;
        while (i < prefix.length() && !Character.isDigit(prefix.charAt(i))) {
            i++;
        }
        try {
            return Integer.parseInt(prefix.substring(i));
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    private Monster createMonster(Properties properties, String prefix, Locale locale) {
        String rawToughnessBase = properties.getProperty(prefix + ".toughnessbase");
        boolean scalesWithInvestigators = "investigators_count".equalsIgnoreCase(
                rawToughnessBase != null ? rawToughnessBase.trim() : null);
        return new Monster(
                properties.getProperty(prefix + ".id"),
                properties.getProperty(prefix + ".name"),
                getIntegerProperty(properties, prefix + ".testwillmodifier"),
                getIntegerProperty(properties, prefix + ".teststrengthmodifier"),
                getIntegerProperty(properties, prefix + ".horror"),
                getIntegerProperty(properties, prefix + ".damage"),
                parseToughnessBase(rawToughnessBase),
                getIntegerProperty(properties, prefix + ".toughnessmodifier"),
                scalesWithInvestigators,
                properties.getProperty(prefix + ".special"),
                properties.getProperty(prefix + ".reckoning"),
                properties.getProperty(prefix + ".onspawn"),
                properties.getProperty(prefix + ".ondefeat"),
                properties.getProperty(prefix + ".movement"),
                localize(properties.getProperty(prefix + ".namekey"), locale),
                localize(properties.getProperty(prefix + ".textkey"), locale),
                image(properties, prefix, ".image", false),
                image(properties, prefix, ".imageback", true)
        );
    }

    /** Resolves a card localization key, treating anything that is not a key as literal text. */
    private String localize(String value, Locale locale) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String resolved = messageResolver.resolve(value, locale);
        return resolved != null && !resolved.isBlank() ? resolved : null;
    }

    /**
     * Resolves an image property.
     *
     * <p>Follows the project convention: the deck file holds a <em>key</em> that
     * {@code static_data.properties} maps to the real {@code assets/...} path; a value that is already
     * a path is used as-is. When neither is declared the conventional scan name is derived from the
     * card prefix, so a freshly scanned card is visible without extra bookkeeping.
     *
     * @param back whether the back scan ({@code <prefix>b.png}) is wanted instead of the front
     */
    private String image(Properties properties, String prefix, String field, boolean back) {
        String value = properties.getProperty(prefix + field);
        if (value != null && !value.isBlank()) {
            String mapped = ConfigService.getProperties("static_data.properties").getProperty(value.trim());
            return mapped != null && !mapped.isBlank() ? mapped.trim() : value.trim();
        }
        return "assets/monster/" + prefix + (back ? "b" : "") + ".png";
    }

    private Integer getIntegerProperty(Properties properties, String key) {
        String value = properties.getProperty(key);
        return value != null && !value.isEmpty() ? Integer.parseInt(value) : null;
    }

    private Integer parseToughnessBase(String value) {
        if (value == null || value.isEmpty()) return null;
        if (value.equals("investigators_count")) return 0; // Will be calculated dynamically
        return Integer.parseInt(value);
    }
}