package com.eldritch.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One icon row entry on a mythos card, resolved left-to-right / top-to-bottom.
 */
public sealed interface MythosStep {

    enum Kind {
        OMEN,
        RECKONING,
        GATES,
        SURGE,
        CLUES,
        RUMOR,
        ELDER_SIGNS
    }

    Kind kind();

    /** {@code null} = use {@link MythosReferenceService}; otherwise explicit count. */
    Integer explicitCount();

    record OmenStep() implements MythosStep {
        @Override
        public Kind kind() {
            return Kind.OMEN;
        }

        @Override
        public Integer explicitCount() {
            return null;
        }
    }

    record ReckoningStep() implements MythosStep {
        @Override
        public Kind kind() {
            return Kind.RECKONING;
        }

        @Override
        public Integer explicitCount() {
            return null;
        }
    }

    record GatesStep(Integer explicitCount) implements MythosStep {
        @Override
        public Kind kind() {
            return Kind.GATES;
        }
    }

    record SurgeStep(Integer explicitCount) implements MythosStep {
        @Override
        public Kind kind() {
            return Kind.SURGE;
        }
    }

    record CluesStep(Integer explicitCount) implements MythosStep {
        @Override
        public Kind kind() {
            return Kind.CLUES;
        }
    }

    record RumorStep(String locationId) implements MythosStep {
        @Override
        public Kind kind() {
            return Kind.RUMOR;
        }

        @Override
        public Integer explicitCount() {
            return null;
        }
    }

    record ElderSignsStep(int count) implements MythosStep {
        @Override
        public Kind kind() {
            return Kind.ELDER_SIGNS;
        }

        @Override
        public Integer explicitCount() {
            return count;
        }
    }

    static List<MythosStep> parseList(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<MythosStep> out = new ArrayList<>();
        for (String token : raw.split(",")) {
            MythosStep step = parseToken(token);
            if (step != null) {
                out.add(step);
            }
        }
        return List.copyOf(out);
    }

    static MythosStep parseToken(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String trimmed = token.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.equals("omen") || lower.equals("advance_omen") || lower.equals("anvance_omen")) {
            return new OmenStep();
        }
        if (lower.equals("reckoning") || lower.equals("play_reckoning")) {
            return new ReckoningStep();
        }
        if (lower.startsWith("gates") || lower.equals("open_gates")) {
            return new GatesStep(parseOptionalCount(lower, "gates"));
        }
        if (lower.startsWith("surge") || lower.equals("spawn_monsters")) {
            return new SurgeStep(parseOptionalCount(lower, "surge"));
        }
        if (lower.startsWith("clues") || lower.equals("spawn_clues")) {
            return new CluesStep(parseOptionalCount(lower, "clues"));
        }
        if (lower.startsWith("rumor:") || lower.startsWith("spawn_rumor:")) {
            String loc = trimmed.substring(trimmed.indexOf(':') + 1).trim();
            if (loc.isEmpty()) {
                return null;
            }
            return new RumorStep(loc);
        }
        if (lower.startsWith("elder_signs:") || lower.startsWith("elder_sign:")) {
            int colon = trimmed.indexOf(':');
            try {
                int count = Integer.parseInt(trimmed.substring(colon + 1).trim());
                return new ElderSignsStep(Math.max(0, count));
            } catch (NumberFormatException ex) {
                return new ElderSignsStep(1);
            }
        }
        if (lower.startsWith("eldertokens:") || lower.startsWith("elder_tokens:")) {
            int colon = trimmed.indexOf(':');
            try {
                int count = Integer.parseInt(trimmed.substring(colon + 1).trim());
                return new ElderSignsStep(Math.max(0, count));
            } catch (NumberFormatException ex) {
                return new ElderSignsStep(1);
            }
        }
        return null;
    }

    private static Integer parseOptionalCount(String lower, String prefix) {
        if (!lower.contains(":")) {
            return null;
        }
        String suffix = lower.substring(lower.indexOf(':') + 1).trim();
        if (suffix.isEmpty() || suffix.equals("ref")) {
            return null;
        }
        try {
            return Math.max(0, Integer.parseInt(suffix));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
