package com.eldritch.game;

import com.eldritch.staticdata.ConfigService;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

@Service
public class MythosService {
    private static final int BLUE_MYTHOS_COUNT = 12;
    private static final int GREEN_MYTHOS_COUNT = 18;
    private static final int YELLOW_MYTHOS_COUNT = 21;

    @Cacheable(value = "blue_mythos")
    public List<Mythos> getBlueMythos() {
        return loadMythos("mythos_blue.properties", "blue", BLUE_MYTHOS_COUNT);
    }

    @Cacheable(value = "green_mythos")
    public List<Mythos> getGreenMythos() {
        return loadMythos("mythos_green.properties", "green", GREEN_MYTHOS_COUNT);
    }

    @Cacheable(value = "yellow_mythos")
    public List<Mythos> getYellowMythos() {
        return loadMythos("mythos_yellow.properties", "yellow", YELLOW_MYTHOS_COUNT);
    }

    private List<Mythos> loadMythos(String filename, String color, int count) {
        Properties properties = ConfigService.getProperties(filename);
        List<Mythos> mythosList = new ArrayList<>();

        for (int i = 1; i <= count; i++) {
            String prefix = "myth" + (i < 10 ? "0" + i : i) + ".";
            if (properties.containsKey(prefix + "id")) {
                mythosList.add(createMythos(properties, prefix, color));
            }
        }

        return mythosList;
    }

    private Mythos createMythos(Properties properties, String prefix, String color) {
        List<MythosStep> steps = loadSteps(properties, prefix);
        String text = firstNonBlank(
                properties.getProperty(prefix + "text"),
                properties.getProperty(prefix + "onplay"));
        String subtypeRaw = properties.getProperty(prefix + "subtype");
        MythosTextSubtype subtype = MythosTextSubtype.parse(subtypeRaw);
        if (subtype == MythosTextSubtype.NONE && text != null && !text.isBlank()) {
            subtype = MythosTextSubtype.EVENT;
        }
        String processReckoning = firstNonBlank(
                properties.getProperty(prefix + "process.reckoning"),
                properties.getProperty(prefix + "reckoning"));

        return new Mythos(
                properties.getProperty(prefix + "id"),
                color,
                properties.getProperty(prefix + "name"),
                properties.getProperty(prefix + "description", ""),
                properties.getProperty(prefix + "intro"),
                firstNonBlank(
                        properties.getProperty(prefix + "effect"),
                        properties.getProperty(prefix + "effectDescription")),
                subtype,
                steps,
                text,
                processReckoning,
                properties.getProperty(prefix + "onplay"),
                properties.getProperty(prefix + "reckoning"),
                properties.getProperty(prefix + "test"),
                properties.getProperty(prefix + "onsuccess"),
                properties.getProperty(prefix + "ontokenends"),
                properties.getProperty(prefix + "rumor"),
                properties.getProperty(prefix + "contact"),
                properties.getProperty(prefix + "discard"),
                properties.getProperty(prefix + "ondefeatmonster"));
    }

    private List<MythosStep> loadSteps(Properties properties, String prefix) {
        String stepsRaw = properties.getProperty(prefix + "steps");
        if (stepsRaw != null && !stepsRaw.isBlank()) {
            return MythosStep.parseList(stepsRaw);
        }
        return migrateLegacyActions(properties, prefix);
    }

    private static List<MythosStep> migrateLegacyActions(Properties properties, String prefix) {
        List<MythosStep> out = new ArrayList<>();
        for (int i = 1; properties.containsKey(prefix + "action" + formatIndex(i)); i++) {
            String raw = properties.getProperty(prefix + "action" + formatIndex(i));
            MythosStep step = MythosStep.parseToken(raw);
            if (step != null) {
                out.add(step);
            }
        }
        String rumorLoc = properties.getProperty(prefix + "rumor");
        if (rumorLoc != null && !rumorLoc.isBlank()) {
            boolean hasRumorStep = out.stream().anyMatch(s -> s.kind() == MythosStep.Kind.RUMOR);
            if (!hasRumorStep) {
                out.add(new MythosStep.RumorStep(rumorLoc.trim()));
            }
        }
        return List.copyOf(out);
    }

    private static String formatIndex(int i) {
        return i < 10 ? "0" + i : String.valueOf(i);
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }
}
