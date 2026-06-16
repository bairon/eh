package com.eldritch.game;

import com.eldritch.staticdata.ConfigService;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Properties;

@Service
public class MythosReferenceService {

    public enum Metric {
        GATES("gates"),
        SURGE("surge"),
        CLUES("clues");

        private final String key;

        Metric(String key) {
            this.key = key;
        }
    }

    public int resolve(String stageColor, int investigatorCount, Metric metric) {
        Properties properties = ConfigService.getProperties("mythos_reference.properties");
        String stage = normalizeStage(stageColor);
        String bucket = playerBucket(Math.max(1, investigatorCount));
        String key = "ref." + stage + ".p" + bucket + "." + metric.key;
        String raw = properties.getProperty(key);
        if (raw == null || raw.isBlank()) {
            return 1;
        }
        try {
            return Math.max(0, Integer.parseInt(raw.trim()));
        } catch (NumberFormatException ex) {
            return 1;
        }
    }

    private static String normalizeStage(String stageColor) {
        if (stageColor == null || stageColor.isBlank()) {
            return "green";
        }
        return stageColor.trim().toLowerCase(Locale.ROOT);
    }

    /** EH reference buckets: 1–3, 4, 5–6 investigators. */
    static String playerBucket(int investigators) {
        if (investigators <= 3) {
            return "1-3";
        }
        if (investigators == 4) {
            return "4";
        }
        return "5-6";
    }
}
