package com.eldritch.game;

import com.eldritch.staticdata.ConfigService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;

/**
 * Loads {@link SearchContactDefinition} from {@code search_contacts.properties}.
 * <ul>
 *   <li><b>Flat</b>: {@code search.rule.<NN>.<contactId>.skill}, {@code .onSuccess}, … — {@code NN} = колода
 *       древнего (как папка {@code assets/contact/search/NN/}, порядок как в {@code ancient_ones.properties}).</li>
 *   <li><b>Ветки местности</b>: {@code search.rule.<NN>.<contactId>.<city|wild|sea>.skill}, …</li>
 * </ul>
 * Правила задаются <b>отдельно для каждой колоды</b> {@code 01}…{@code 04}; общего «_default» нет.
 * Для веток вызывайте {@link #findRule(String, String, String)} с {@code locationSpace} из {@link Location#getSpace()}.
 */
@Service
public class SearchContactRuleService {
    private static final Logger logger = LoggerFactory.getLogger(SearchContactRuleService.class);
    /** Terrain suffixes matching {@code locations.properties} {@code space=} (wilderness → wild). */
    public static final List<String> CONTACT_TERRAINS = List.of("city", "wild", "sea");

    private final Properties properties;

    public SearchContactRuleService() {
        this(loadFromClasspath());
    }

    /** For tests: supply merged {@link Properties} including {@code search.rule.*} keys. */
    public SearchContactRuleService(Properties properties) {
        this.properties = properties != null ? properties : new Properties();
    }

    private static Properties loadFromClasspath() {
        try {
            return ConfigService.getProperties("search_contacts.properties");
        } catch (RuntimeException e) {
            logger.warn("search_contacts.properties not loaded: {}", e.getMessage());
            return new Properties();
        }
    }

    /**
     * Same as {@link #findRule(String, String, String)} with unknown location — terrain-branched
     * contacts resolve to empty (fallback logic elsewhere).
     */
    public Optional<SearchContactDefinition> findRule(String deckFolder, String contactId) {
        return findRule(deckFolder, contactId, null);
    }

    /**
     * @param locationSpace raw {@link Location#getSpace()} e.g. city, sea, wild; null if unknown
     */
    public Optional<SearchContactDefinition> findRule(String deckFolder, String contactId, String locationSpace) {
        if (deckFolder == null || deckFolder.isBlank() || contactId == null || contactId.isBlank()) {
            return Optional.empty();
        }
        String deck = deckFolder.trim();
        String id = contactId.trim();
        if (!hasAnyRuleKey(deck, id)) {
            return Optional.empty();
        }
        if (hasTerrainRules(deck, id)) {
            String terr = normalizeTerrainToken(locationSpace);
            if (terr == null || !CONTACT_TERRAINS.contains(terr) || !terrainBlockExists(deck, id, terr)) {
                return Optional.empty();
            }
            return Optional.of(buildTerrainMerged(deck, id, terr));
        }
        return Optional.of(buildMerged(deck, id));
    }

    /** Normalize location space for terrain keys: city / sea / wild. */
    public static String normalizeTerrainToken(String locationSpace) {
        if (locationSpace == null || locationSpace.isBlank()) {
            return null;
        }
        String s = locationSpace.trim().toLowerCase(Locale.ROOT);
        if ("wilderness".equals(s)) {
            return "wild";
        }
        if ("city".equals(s) || "sea".equals(s) || "wild".equals(s)) {
            return s;
        }
        return null;
    }

    private boolean hasAnyRuleKey(String deck, String contactId) {
        String prefix = ruleKeyPrefix(deck, contactId);
        for (String name : properties.stringPropertyNames()) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasTerrainRules(String deck, String contactId) {
        for (String t : CONTACT_TERRAINS) {
            String pfx = ruleKeyPrefix(deck, contactId) + t + ".";
            for (String name : properties.stringPropertyNames()) {
                if (name.startsWith(pfx)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean terrainBlockExists(String deck, String contactId, String terrain) {
        String pfx = ruleKeyPrefix(deck, contactId) + terrain + ".";
        for (String name : properties.stringPropertyNames()) {
            if (name.startsWith(pfx)) {
                return true;
            }
        }
        return false;
    }

    private static String ruleKeyPrefix(String deckFolder, String contactId) {
        return "search.rule." + deckFolder + "." + contactId + ".";
    }

    private SearchContactDefinition buildMerged(String deck, String contactId) {
        SearchContactDefinition def = new SearchContactDefinition();
        def.setRequiredSpace(mergedString(deck, contactId, "requiredSpace", "any"));
        def.setSkill(mergedString(deck, contactId, "skill", "observation"));
        def.setDiceBonus(mergedInt(deck, contactId, "diceBonus", 0));
        def.setSuccessesRequired(mergedInt(deck, contactId, "successesRequired", 1));
        def.setPreRollEffects(parseEffectList(mergedString(deck, contactId, "preRoll", "")));
        def.setSkipSkillCheck("true".equalsIgnoreCase(mergedString(deck, contactId, "skipCheck", "false")));
        def.setOptionalOffer(mergedString(deck, contactId, "optionalOffer", ""));
        def.setOnSuccessEffects(parseEffectList(mergedString(deck, contactId, "onSuccess", "")));
        def.setOnFailureEffects(parseEffectList(mergedString(deck, contactId, "onFailure", "")));
        return def;
    }

    private SearchContactDefinition buildTerrainMerged(String deck, String contactId, String terrain) {
        SearchContactDefinition def = new SearchContactDefinition();
        def.setRequiredSpace(terrain);
        def.setSkill(mergedTerrainString(deck, contactId, terrain, "skill", "observation"));
        def.setDiceBonus(mergedTerrainInt(deck, contactId, terrain, "diceBonus", 0));
        def.setSuccessesRequired(mergedTerrainInt(deck, contactId, terrain, "successesRequired", 1));
        def.setPreRollEffects(parseEffectList(mergedTerrainString(deck, contactId, terrain, "preRoll", "")));
        def.setSkipSkillCheck("true".equalsIgnoreCase(mergedTerrainString(deck, contactId, terrain, "skipCheck", "false")));
        def.setOptionalOffer(mergedTerrainString(deck, contactId, terrain, "optionalOffer", ""));
        def.setOnSuccessEffects(parseEffectList(mergedTerrainString(deck, contactId, terrain, "onSuccess", "")));
        def.setOnFailureEffects(parseEffectList(mergedTerrainString(deck, contactId, terrain, "onFailure", "")));
        return def;
    }

    private String mergedTerrainString(String deck, String contactId, String terrain, String field, String fallback) {
        String v = properties.getProperty(ruleKeyPrefix(deck, contactId) + terrain + "." + field);
        if (v != null) {
            return v.trim();
        }
        return fallback;
    }

    private int mergedTerrainInt(String deck, String contactId, String terrain, String field, int fallback) {
        String raw = mergedTerrainString(deck, contactId, terrain, field, "");
        if (raw.isEmpty()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            logger.warn("Invalid integer for {} {}.{}.{}: {}", deck, contactId, terrain, field, raw);
            return fallback;
        }
    }

    private String mergedString(String deck, String contactId, String field, String fallback) {
        String v = properties.getProperty(ruleKeyPrefix(deck, contactId) + field);
        if (v != null) {
            return v.trim();
        }
        return fallback;
    }

    private int mergedInt(String deck, String contactId, String field, int fallback) {
        String raw = mergedString(deck, contactId, field, "");
        if (raw.isEmpty()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            logger.warn("Invalid integer for {} {}.{}: {}", deck, contactId, field, raw);
            return fallback;
        }
    }

    static List<ContactEffect> parseEffectList(String raw) {
        List<ContactEffect> out = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return out;
        }
        for (String part : raw.split(",")) {
            String p = part.trim();
            if (p.isEmpty()) {
                continue;
            }
            ContactEffect e = parseOneEffect(p);
            if (e != null && e.getType() != null && !e.getType().isBlank()) {
                out.add(e);
            }
        }
        return out;
    }

    private static ContactEffect parseOneEffect(String token) {
        ContactEffect e = new ContactEffect();
        int colon = token.indexOf(':');
        if (colon < 0) {
            e.setType(token.trim());
            return e;
        }
        String type = token.substring(0, colon).trim();
        String arg = token.substring(colon + 1).trim();
        e.setType(type);
        String t = type.toLowerCase(Locale.ROOT);
        if ("add_investigator_clue".equals(t)) {
            e.setClueId(arg);
            return e;
        }
        if ("gain_asset".equals(t)) {
            e.setClueId(arg);
            return e;
        }
        if ("move_omen_no_doom".equals(t) || "gain_condition".equals(t)) {
            e.setClueId(arg.isEmpty() ? "any" : arg);
            return e;
        }
        if ("elder_sign_omen".equals(t) || "discard_elder_sign_omen".equals(t)) {
            try {
                e.setAmount(Integer.parseInt(arg));
            } catch (NumberFormatException ex) {
                e.setAmount(1);
            }
            return e;
        }
        try {
            e.setAmount(Integer.parseInt(arg));
        } catch (NumberFormatException ex) {
            e.setAmount(1);
        }
        return e;
    }
}
