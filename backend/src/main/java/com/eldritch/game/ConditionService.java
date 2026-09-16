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
     * Ids of condition cards used for «задержаны» on search contacts: {@code obstacle} / {@code detained} backs, or any
     * reckoning/base text containing the {@code delayed} mechanic token in {@code conditions.properties}.
     *
     * TODO RULES-GAP GAP-DELAYED: «задержаны»/«Заключение» на картах контактов ≠ случайный obstacle из этого пула.
     * На картах azathoth/cthulhu предпочтительнее {@code gain_random_condition:detained} (см. search_contacts.properties).
     */
    public List<String> getConditionIdsForDelayedSearchContact() {
        List<String> out = new ArrayList<>();
        for (String id : getConditionIdsByClassification("obstacle")) {
            if (id != null && !id.isBlank() && !out.contains(id)) {
                out.add(id);
            }
        }
        for (Condition c : getConditions()) {
            if (c.getId() == null || c.getId().isBlank() || out.contains(c.getId())) {
                continue;
            }
            if (isDetainedConditionName(c.getName()) || mechanicsMentionsDelayed(c)) {
                out.add(c.getId());
            }
        }
        return out;
    }

    private static boolean isDetainedConditionName(String name) {
        return name != null && "detained".equalsIgnoreCase(name.trim());
    }

    private static boolean mechanicsMentionsDelayed(Condition c) {
        String blob = String.join(
                "\n",
                nz(c.getReckoningfailure()),
                nz(c.getReckoningtest()),
                nz(c.getReckoningsuccess()),
                nz(c.getBasefailure()),
                nz(c.getBasesuccess()),
                nz(c.getBasetest())
        );
        return blob.toLowerCase(Locale.ROOT).contains("delayed");
    }

    private static String nz(String s) {
        return s != null ? s : "";
    }
}
