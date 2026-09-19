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
 *   <li><b>Flat</b>: {@code search.rule.<ancientId>.<contactId>.skill}, {@code .onSuccess}, … — {@code ancientId}
 *       = {@code ancient_ones.properties} {@code ancientoneN.id}; та же папка {@code assets/contact/search/<ancientId>/}.</li>
 *   <li><b>Ветки местности</b>: {@code search.rule.<ancientId>.<contactId>.<city|wild|sea>.skill}, …</li>
 * </ul>
 * Правила задаются <b>отдельно для каждой колоды</b> (по id древнего: {@code azathoth}, {@code cthulhu}, …); общего «_default» нет.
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

    /** Spring constructor: resolves localization keys in descriptions. */
    @org.springframework.beans.factory.annotation.Autowired
    public SearchContactRuleService(com.eldritch.staticdata.MessageResolver messageResolver) {
        this(loadFromClasspath());
        this.messageResolver = messageResolver;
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
     * Resolves {@code *.description} values that hold a localization key instead of literal prose.
     * Injected by Spring; may be {@code null} in unit tests that supply raw properties.
     */
    private com.eldritch.staticdata.MessageResolver messageResolver;

    /** Locale used when resolving localization keys; {@code null} falls back to English. */
    private volatile Locale locale;

    /** Sets the locale used to resolve localization keys for subsequent lookups. */
    public void setLocale(Locale locale) {
        this.locale = locale;
    }

    /**
     * Resolves a raw {@code description} value: localization key to text when possible, otherwise
     * the literal value unchanged.
     */
    private String resolveDescription(String raw) {
        if (messageResolver == null || raw == null || raw.isBlank()) {
            return raw;
        }
        return messageResolver.resolve(raw, locale);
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
        def.setDescription(resolveDescription(mergedString(deck, contactId, "description", "")));
        def.setSkill(mergedString(deck, contactId, "skill", "observation"));
        def.setDiceBonus(mergedInt(deck, contactId, "diceBonus", 0));
        def.setSuccessesRequired(mergedInt(deck, contactId, "successesRequired", 1));
        def.setPreRollEffects(parseEffectList(mergedString(deck, contactId, "preRoll", "")));
        def.setSkipSkillCheck("true".equalsIgnoreCase(mergedString(deck, contactId, "skipCheck", "false")));
        def.setOptionalOffer(mergedString(deck, contactId, "optionalOffer", ""));
        def.setOptionalDecline(mergedString(deck, contactId, "optionalDecline", ""));
        def.setOptionalAcceptExtra(mergedString(deck, contactId, "optionalAcceptExtra", ""));
        def.setOnSuccessEffects(parseEffectList(mergedString(deck, contactId, "onSuccess", "")));
        def.setOnFailureEffects(parseEffectList(mergedString(deck, contactId, "onFailure", "")));
        return def;
    }

    private SearchContactDefinition buildTerrainMerged(String deck, String contactId, String terrain) {
        SearchContactDefinition def = new SearchContactDefinition();
        def.setRequiredSpace(terrain);
        def.setDescription(resolveDescription(mergedTerrainString(deck, contactId, terrain, "description", "")));
        def.setSkill(mergedTerrainString(deck, contactId, terrain, "skill", "observation"));
        def.setDiceBonus(mergedTerrainInt(deck, contactId, terrain, "diceBonus", 0));
        def.setSuccessesRequired(mergedTerrainInt(deck, contactId, terrain, "successesRequired", 1));
        def.setPreRollEffects(parseEffectList(mergedTerrainString(deck, contactId, terrain, "preRoll", "")));
        def.setSkipSkillCheck("true".equalsIgnoreCase(mergedTerrainString(deck, contactId, terrain, "skipCheck", "false")));
        def.setOptionalOffer(mergedTerrainString(deck, contactId, terrain, "optionalOffer", ""));
        def.setOptionalDecline(mergedTerrainString(deck, contactId, terrain, "optionalDecline", ""));
        def.setOptionalAcceptExtra(mergedTerrainString(deck, contactId, terrain, "optionalAcceptExtra", ""));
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

    public static List<ContactEffect> parseEffectList(String raw) {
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
        if ("gain_artifact".equals(t)) {
            e.setClueId(arg);
            return e;
        }
        if ("gain_random_asset".equals(t) || "gain_random_spell".equals(t) || "gain_spell".equals(t) || "gain_top_spell".equals(t)) {
            e.setClueId(arg);
            return e;
        }
        if ("discard_chosen_asset".equals(t)) {
            e.setClueId(arg);
            return e;
        }
        if ("discard_chosen_condition".equals(t) || "discard_chosen_bless".equals(t)) {
            e.setClueId("discard_chosen_bless".equals(t) ? "boon" : (arg.isEmpty() ? "boon" : arg.trim()));
            if ("discard_chosen_bless".equals(t)) {
                e.setType("discard_chosen_condition");
            }
            return e;
        }
        if ("gain_random_condition".equals(t)) {
            e.setClueId(arg);
            return e;
        }
        if ("gain_random_bless".equals(t)) {
            e.setClueId("boon");
            return e;
        }
        if ("gain_random_paranoia".equals(t)) {
            e.setClueId("paranoia");
            return e;
        }
        if ("gain_random_injury".equals(t)) {
            e.setClueId("injury");
            return e;
        }
        if ("gain_random_debt".equals(t)) {
            e.setClueId("ordinary_agreement");
            return e;
        }
        if ("gain_random_madness".equals(t)) {
            e.setClueId("madness");
            return e;
        }
        if ("gain_reserve_or_random_asset".equals(t) || "gain_reserve_or_random_service".equals(t)) {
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
        if ("improve_skill".equals(t)) {
            String rest = arg.trim();
            int lastColon = rest.lastIndexOf(':');
            if (lastColon > 0) {
                String possibleNum = rest.substring(lastColon + 1).trim();
                try {
                    int amt = Integer.parseInt(possibleNum);
                    String skillPart = rest.substring(0, lastColon).trim();
                    e.setClueId(skillPart.isEmpty() ? "observation" : skillPart);
                    e.setAmount(amt);
                    return e;
                } catch (NumberFormatException ex) {
                    // fall through: single segment e.g. lore
                }
            }
            e.setClueId(rest.isEmpty() ? "observation" : rest);
            e.setAmount(1);
            return e;
        }
        if ("improve_any_skill".equals(t) || "improve_skill_choice".equals(t)) {
            try {
                e.setAmount(Integer.parseInt(arg.isEmpty() ? "1" : arg.trim()));
            } catch (NumberFormatException ex) {
                e.setAmount(1);
            }
            return e;
        }
        if ("clue_or_improve_skill".equals(t)) {
            e.setClueId(arg.isEmpty() ? "lore" : arg.trim());
            e.setAmount(1);
            return e;
        }
        if ("clue_or_gain_random_spell".equals(t)) {
            e.setClueId(arg);
            return e;
        }
        if ("heal_sanity_or_discard_madness".equals(t)) {
            try {
                e.setAmount(Integer.parseInt(arg.isEmpty() ? "3" : arg.trim()));
            } catch (NumberFormatException ex) {
                e.setAmount(3);
            }
            return e;
        }
        if ("gain_spell_choice".equals(t)) {
            if (arg.isEmpty()) {
                e.setAmount(3);
                return e;
            }
            try {
                e.setAmount(Integer.parseInt(arg.trim()));
            } catch (NumberFormatException ex) {
                e.setClueId(arg.trim());
                e.setAmount(3);
            }
            return e;
        }
        if ("spawn_ambush_combat".equals(t) || "spawn_random_monster_combat".equals(t)) {
            e.setClueId(arg);
            return e;
        }
        if ("spawn_monster".equals(t)) {
            // GAP-AMBUSH-MONSTER: place without combat; keeps its optional monster filter.
            e.setClueId(arg);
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
