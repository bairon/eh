package com.eldritch.game;

import com.eldritch.staticdata.ConfigService;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

@Service
public class ConditionService {
    public static final int CONDITIONS_SIZE = 36;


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
                debuff, buff, contact, reckoningchoice
        );
    }

    /**
     * Ids of condition cards used for «задержаны» on search contacts: {@code detained} backs, or any
     * reckoning/base text containing the {@code delayed} mechanic token in {@code conditions.properties}.
     */
    public List<String> getConditionIdsForDelayedSearchContact() {
        List<String> out = new ArrayList<>();
        for (Condition c : getConditions()) {
            if (c.getId() == null || c.getId().isBlank()) {
                continue;
            }
            if (isDetainedConditionName(c.getName())) {
                out.add(c.getId());
                continue;
            }
            if (mechanicsMentionsDelayed(c)) {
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