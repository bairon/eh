package com.eldritch.game;

import com.eldritch.staticdata.ConfigService;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

@Service
public class ConditionService {
    public static final int CONDITIONS_SIZE = 36;

    /** Legacy {@code name=} / shorthand → {@code classification=} slug in {@code conditions.properties}. */
    private static final Map<String, String> CLASSIFICATION_ALIASES = Map.of(
            "bless", "boon",
            "debt", "ordinary_agreement",
            "detained", "obstacle",
            "cursed", "affliction",
            "dark_pact", "pact"
    );

    /** Contact-card shorthand → {@code conditions.properties} {@code *.name=}. */
    private static final Map<String, String> CONDITION_NAME_ALIASES = Map.of(
            "leg_injury", "injury"
    );

    @Cacheable(value = "conditions")
    public List<Condition> getConditions() {
        Properties properties = ConfigService.getProperties("conditions.properties");
        List<Condition> conditions = new ArrayList<>();

        for (int i = 1; i <= CONDITIONS_SIZE; i++) {
            String prefix = "condition" + (i < 10 ? "0" + i : i) + ".";
            conditions.add(createCondition(properties, prefix));
        }

        return conditions;
    }

    private Condition createCondition(Properties properties, String prefix) {
        String id = properties.getProperty(prefix + "id");
        String name = properties.getProperty(prefix + "name");
        String classification = properties.getProperty(prefix + "classification", "");
        String action = properties.getProperty(prefix + "action");
        String basetest = properties.getProperty(prefix + "basetest");
        String basesuccess = properties.getProperty(prefix + "basesuccess");
        String basefailure = properties.getProperty(prefix + "basefailure");
        String reckoningtest = properties.getProperty(prefix + "reckoningtest");
        String reckoningsuccess = properties.getProperty(prefix + "reckoningsuccess");
        String reckoningfailure = properties.getProperty(prefix + "reckoningfailure");
        String reckoningfinal = properties.getProperty(prefix + "reckoningfinal");
        String debuff = properties.getProperty(prefix + "debuff");
        String buff = properties.getProperty(prefix + "buff");
        String contact = properties.getProperty(prefix + "contact");
        String reckoningchoice = properties.getProperty(prefix + "reckoningchoice");

        return new Condition(
                id, name, action, basetest, basesuccess, basefailure,
                reckoningtest, reckoningsuccess, reckoningfailure, reckoningfinal,
                debuff, buff, contact, reckoningchoice, classification,
                properties.getProperty(prefix + "description", ""));
    }

    /**
     * Ids whose {@code *.classification=} equals {@code classification} (e.g. {@code madness}, {@code boon}).
     */
    public List<String> getConditionIdsByClassification(String classification) {
        if (classification == null || classification.isBlank()) {
            return List.of();
        }
        String want = normalizeClassificationKey(classification);
        List<String> out = new ArrayList<>();
        for (Condition c : getConditions()) {
            if (c.getId() == null || c.getId().isBlank()) {
                continue;
            }
            if (c.getClassification() != null
                    && want.equals(normalizeClassificationKey(c.getClassification()))) {
                out.add(c.getId().trim());
            }
        }
        return out;
    }

    /**
     * Resolve by {@link #getConditionIdsByClassification(String)} first, then by {@code *.name=}.
     */
    public List<String> getConditionIdsByClassificationOrName(String key) {
        if (key == null || key.isBlank()) {
            return List.of();
        }
        String normalized = normalizeClassificationKey(key);
        String alias = CLASSIFICATION_ALIASES.get(normalized);
        if (alias != null) {
            List<String> byClass = getConditionIdsByClassification(alias);
            if (!byClass.isEmpty()) {
                return byClass;
            }
        }
        List<String> byClass = getConditionIdsByClassification(normalized);
        if (!byClass.isEmpty()) {
            return byClass;
        }
        String nameAlias = CONDITION_NAME_ALIASES.get(normalized);
        if (nameAlias != null) {
            List<String> byAliasName = getConditionIdsByName(nameAlias);
            if (!byAliasName.isEmpty()) {
                return byAliasName;
            }
        }
        return getConditionIdsByName(key.trim());
    }

    private static String normalizeClassificationKey(String raw) {
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    /** Ids of condition cards whose {@code *.name=} equals {@code name} (e.g. {@code bless} → condition22–24). */
    public List<String> getConditionIdsByName(String name) {
        if (name == null || name.isBlank()) {
            return List.of();
        }
        String want = name.trim().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (Condition c : getConditions()) {
            if (c.getId() == null || c.getId().isBlank()) {
                continue;
            }
            if (c.getName() != null && want.equals(c.getName().trim().toLowerCase(Locale.ROOT))) {
                out.add(c.getId().trim());
            }
        }
        return out;
    }

    /**
     * Ids of condition cards that model «задержан» / «Заключение» (detained): {@code obstacle}
     * classified backs, plus any card whose {@code name=} is {@code detained} or whose text mentions
     * the {@code delayed} mechanic token.
     *
     * <p>GAP-DELAYED: search contacts use {@code delayed} for «задержаны»; condition reckoning
     * (condition12/34/35) also uses it. Both now resolve through this detained-backed set.
     */
    public List<String> getConditionIdsForDelayedSearchContact() {
        List<String> out = new ArrayList<>();
        for (String id : getConditionIdsByClassificationOrName("detained")) {
            if (id != null && !id.isBlank() && !out.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    /** Looks up a condition definition by its id (e.g. {@code condition21}), or {@code null} when unknown. */
    public Condition findById(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        String target = id.trim();
        return getConditions().stream()
                .filter(c -> target.equalsIgnoreCase(c.getId()))
                .findFirst()
                .orElse(null);
    }

    /** Looks up a condition definition by its name (e.g. {@code bless}, {@code cursed}, {@code debt}). */
    public List<Condition> getConditionsByName(String name) {
        if (name == null || name.isBlank()) {
            return List.of();
        }
        String target = name.trim().toLowerCase(Locale.ROOT);
        return getConditions().stream()
                .filter(c -> c.getName() != null && target.equals(c.getName().trim().toLowerCase(Locale.ROOT)))
                .toList();
    }

    private static String nz(String s) {
        return s != null ? s : "";
    }
}
