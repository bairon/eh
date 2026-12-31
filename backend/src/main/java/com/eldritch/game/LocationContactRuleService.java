package com.eldritch.game;

import com.eldritch.staticdata.ConfigService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Правила контактов «локация / город» из тех же {@code *_contacts.properties}, что и состав колоды
 * ({@link ContactDeckService}), плюс {@code expedition_contacts.properties} и {@code special_contacts.properties}.
 * <p>
 * Ключи ветки по id клетки доски (как в {@code location_contact_decks.properties}):<br>
 * Регионы {@code america|europe|asia|common|another}: {@code rule.<contactId>.<boardLocationId>.skill}, …<br>
 * Общая колода {@code common}: ветки по типу пространства локации — {@code rule.<id>.city.*}, {@code rule.<id>.wild.*},
 * {@code rule.<id>.sea.*} (после неудачи поиска по id клетки доски).<br>
 * Трёхсекционные карты (иной мир): секция 1 — корневые {@code skill}/{@code preRoll}/…; после первой проверки
 * при успехе — {@code pass.*}, при провале — {@code fail.*} (например {@code pass.skill=lore}, {@code pass.onSuccess=…}).<br>
 * Ветка {@code any}, если для клетки нет своих ключей.<br>
 * Экспедиция {@code expedition:amazon}: {@code amazon.rule.<contactId>.<siteId>.skill}, … (ветка = id сайта).<br>
 * Специальные {@code special:yog}: {@code special.yog.rule.<contactId>.<branch>.skill}, … — обычно ветка {@code any}.
 */
@Service
public class LocationContactRuleService {
    private static final Logger logger = LoggerFactory.getLogger(LocationContactRuleService.class);

    private final ConcurrentHashMap<String, Properties> fileCache = new ConcurrentHashMap<>();

    /**
     * Resolves {@code *.description} values that hold a localization key instead of literal prose.
     * Injected by Spring; may be {@code null} in unit tests that supply raw properties.
     */
    private com.eldritch.staticdata.MessageResolver messageResolver;

    /**
     * Locale used when resolving localization keys. Populated per request by the caller; when
     * {@code null} the resolver falls back to English.
     */
    private volatile Locale locale;

    public LocationContactRuleService() {
    }

    /** Spring constructor: resolves localization keys in descriptions. */
    @org.springframework.beans.factory.annotation.Autowired
    public LocationContactRuleService(com.eldritch.staticdata.MessageResolver messageResolver) {
        this();
        this.messageResolver = messageResolver;
    }

    /** Тесты: явно передать свойства файла региона/экспедиции. */
    public LocationContactRuleService(String classpathFile, Properties merged) {
        this();
        if (classpathFile != null && merged != null) {
            fileCache.put(classpathFile, merged);
        }
    }

    /** Sets the locale used to resolve localization keys for subsequent lookups. */
    public void setLocale(Locale locale) {
        this.locale = locale;
    }

    /**
     * Resolves a raw {@code description} value: localization key to text when possible, otherwise
     * the literal value unchanged.
     */
    private String resolveDescription(String raw) {
        return resolveWith(messageResolver, locale, raw);
    }

    /** Static helper so it is callable from static loaders while staying instance-injected. */
    private static String resolveWith(
            com.eldritch.staticdata.MessageResolver resolver, Locale locale, String raw) {
        if (resolver == null || raw == null || raw.isBlank()) {
            return raw;
        }
        return resolver.resolve(raw, locale);
    }

    public Optional<SearchContactDefinition> findRule(String deckKey, String contactId, String boardLocationId) {
        return findRule(deckKey, contactId, boardLocationId, null);
    }

    /**
     * @param boardSpaceRaw {@link com.eldritch.game.Location#getSpace()} для веток {@code city|sea|wild}
     *         (общая колода и др.), может быть {@code null}.
     */
    public Optional<SearchContactDefinition> findRule(
            String deckKey, String contactId, String boardLocationId, String boardSpaceRaw) {
        if (deckKey == null || deckKey.isBlank() || contactId == null || contactId.isBlank()) {
            return Optional.empty();
        }
        String branch = normalizeBranch(boardLocationId);
        if (branch == null) {
            return Optional.empty();
        }
        String dk = deckKey.trim();
        String cid = contactId.trim();
        Properties props = propertiesForDeck(dk);
        String prefix = ruleKeyPrefix(dk, cid, branch);
        if (hasKeyPrefix(props, prefix)) {
            return Optional.of(buildDefinition(props, prefix, branch));
        }
        String spaceBranch = normalizeBoardSpaceBranch(boardSpaceRaw);
        if (spaceBranch != null
                && !spaceBranch.equals(branch)
                && hasKeyPrefix(props, ruleKeyPrefix(dk, cid, spaceBranch))) {
            return Optional.of(buildDefinition(props, ruleKeyPrefix(dk, cid, spaceBranch), spaceBranch));
        }
        if (!"any".equals(branch)) {
            String anyPrefix = ruleKeyPrefix(dk, cid, "any");
            if (hasKeyPrefix(props, anyPrefix)) {
                return Optional.of(buildDefinition(props, anyPrefix, "any"));
            }
        }
        return Optional.empty();
    }

    private static String normalizeBoardSpaceBranch(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String t = raw.trim().toLowerCase(Locale.ROOT);
        if ("wilderness".equals(t)) {
            return "wild";
        }
        return t;
    }

    private static String normalizeBranch(String boardLocationId) {
        if (boardLocationId == null || boardLocationId.isBlank()) {
            return null;
        }
        return boardLocationId.trim().toLowerCase(Locale.ROOT);
    }

    static String ruleKeyPrefix(String deckKey, String contactId, String branch) {
        if (deckKey.startsWith("expedition:")) {
            String site = deckKey.substring("expedition:".length()).trim().toLowerCase(Locale.ROOT);
            return site + ".rule." + contactId + "." + branch + ".";
        }
        if (deckKey.startsWith("special:")) {
            String ancient = deckKey.substring("special:".length()).trim().toLowerCase(Locale.ROOT);
            return "special." + ancient + ".rule." + contactId + "." + branch + ".";
        }
        return "rule." + contactId + "." + branch + ".";
    }

    private Properties propertiesForDeck(String deckKey) {
        String file = propertiesFileName(deckKey);
        if (file == null) {
            return new Properties();
        }
        return fileCache.computeIfAbsent(file, fn -> {
            try {
                return ConfigService.getProperties(fn);
            } catch (RuntimeException e) {
                logger.warn("{} not loaded for location contact rules: {}", fn, e.getMessage());
                return new Properties();
            }
        });
    }

    /** Classpath resource holding rules for this deck key (for prompts / diagnostics). */
    public static String propertiesFileName(String deckKey) {
        if (deckKey.startsWith("expedition:") || deckKey.startsWith("special:")) {
            return deckKey.startsWith("expedition:") ? "expedition_contacts.properties" : "special_contacts.properties";
        }
        return deckKey.trim().toLowerCase(Locale.ROOT) + "_contacts.properties";
    }

    private static boolean hasKeyPrefix(Properties p, String prefix) {
        for (String name : p.stringPropertyNames()) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private SearchContactDefinition buildDefinition(Properties p, String prefix, String branch) {
        SearchContactDefinition def = new SearchContactDefinition();
        String req = mergedString(p, prefix, "requiredSpace", branch);
        def.setRequiredSpace(req != null && !req.isBlank() ? req.trim() : branch);
        String rawDesc = mergedString(p, prefix, "description", "");
        def.setDescriptionKey(rawDesc != null && com.eldritch.staticdata.MessageResolver.isKey(rawDesc) ? rawDesc.trim() : "");
        def.setDescription(resolveDescription(rawDesc));
        def.setSkill(mergedString(p, prefix, "skill", "observation"));
        def.setDiceBonus(mergedInt(p, prefix, "diceBonus", 0));
        def.setSuccessesRequired(mergedInt(p, prefix, "successesRequired", 1));
        def.setPreRollEffects(SearchContactRuleService.parseEffectList(mergedString(p, prefix, "preRoll", "")));
        def.setSkipSkillCheck("true".equalsIgnoreCase(mergedString(p, prefix, "skipCheck", "false")));
        def.setOptionalOffer(mergedString(p, prefix, "optionalOffer", ""));
        def.setOptionalDecline(mergedString(p, prefix, "optionalDecline", ""));
        def.setOptionalAcceptExtra(mergedString(p, prefix, "optionalAcceptExtra", ""));
        def.setOnSuccessEffects(SearchContactRuleService.parseEffectList(mergedString(p, prefix, "onSuccess", "")));
        def.setOnFailureEffects(SearchContactRuleService.parseEffectList(mergedString(p, prefix, "onFailure", "")));
        ContactCardSection pass = loadContactSection(p, prefix + "pass.");
        ContactCardSection fail = loadContactSection(p, prefix + "fail.");
        if (pass != null && fail != null) {
            def.setSectionAfterFirstPass(pass);
            def.setSectionAfterFirstFailure(fail);
            def.setOnSuccessEffects(new ArrayList<>());
            def.setOnFailureEffects(new ArrayList<>());
        }
        return def;
    }

    private ContactCardSection loadContactSection(Properties p, String sectionPrefix) {
        if (!hasKeyPrefix(p, sectionPrefix)) {
            return null;
        }
        ContactCardSection s = new ContactCardSection();
        s.setDescription(resolveDescription(sectionDescription(p, sectionPrefix)));
        s.setSkill(mergedString(p, sectionPrefix, "skill", "observation"));
        s.setDiceBonus(mergedInt(p, sectionPrefix, "diceBonus", 0));
        s.setSuccessesRequired(mergedInt(p, sectionPrefix, "successesRequired", 1));
        s.setPreRollEffects(SearchContactRuleService.parseEffectList(mergedString(p, sectionPrefix, "preRoll", "")));
        s.setSkipSkillCheck("true".equalsIgnoreCase(mergedString(p, sectionPrefix, "skipCheck", "false")));
        s.setOnSuccessEffects(SearchContactRuleService.parseEffectList(mergedString(p, sectionPrefix, "onSuccess", "")));
        s.setOnFailureEffects(SearchContactRuleService.parseEffectList(mergedString(p, sectionPrefix, "onFailure", "")));
        return s;
    }

    private static String mergedString(Properties p, String prefix, String field, String fallback) {
        String v = p.getProperty(prefix + field);
        if (v != null) {
            return v.trim();
        }
        return fallback;
    }

    private static int mergedInt(Properties p, String prefix, String field, int fallback) {
        String raw = mergedString(p, prefix, field, "");
        if (raw.isEmpty()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** Standard {@code pass.description}; legacy expedition keys {@code description.pass}. */
    static String sectionDescription(Properties p, String sectionPrefix) {
        String desc = mergedString(p, sectionPrefix, "description", "");
        if (!desc.isEmpty()) {
            return desc;
        }
        if (sectionPrefix.endsWith("pass.")) {
            String main = sectionPrefix.substring(0, sectionPrefix.length() - "pass.".length());
            return mergedString(p, main, "description.pass", "");
        }
        if (sectionPrefix.endsWith("fail.")) {
            String main = sectionPrefix.substring(0, sectionPrefix.length() - "fail.".length());
            return mergedString(p, main, "description.fail", "");
        }
        return "";
    }
}
