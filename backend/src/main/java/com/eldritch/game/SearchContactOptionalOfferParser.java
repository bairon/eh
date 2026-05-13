package com.eldritch.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Parses {@code search_contacts.properties} {@code optionalOffer=} for optional search-contact acquire bundles.
 * <p>
 * Supported forms:
 * <ul>
 *   <li>{@code ?acquire(dark_pact&&ttka_halot)} — shorthand tokens joined by {@code &&} (case-insensitive {@code acquire})</li>
 *   <li>{@code ?acquire(condition:condition21&&artifact:artifact01)} — explicit ids</li>
 *   <li>{@code ?acquire(condition:condition21&&ttka_halot)} — mix explicit condition and artifact <i>name</i> (resolved in {@link com.eldritch.logic.EhLogic})</li>
 *   <li>{@code dark_pact_ttka_halot} — legacy alias for the first bundle above</li>
 * </ul>
 * Any token that is not {@code condition:…}, {@code artifact:…}, or {@code dark_pact} is treated as an artifact <b>name</b>
 * (must match {@code artifacts.properties} {@code *.name=}, e.g. {@code ttka_halot}).
 */
public final class SearchContactOptionalOfferParser {

    private static final Pattern ACQUIRE = Pattern.compile(
            "^\\?\\s*acquire\\s*\\(\\s*(.+)\\s*\\)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    public sealed interface AcquireStep permits ConditionGrant, ArtifactById, ArtifactByName { }

    public record ConditionGrant(String conditionId) implements AcquireStep { }

    public record ArtifactById(String artifactId) implements AcquireStep { }

    /** Name as in {@code artifactNN.name=} (e.g. {@code ttka_halot}). */
    public record ArtifactByName(String artifactName) implements AcquireStep { }

    public record ParsedAcquireOffer(String sourceRaw, List<AcquireStep> steps) { }

    private SearchContactOptionalOfferParser() {
    }

    public static Optional<ParsedAcquireOffer> parseAcquire(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String t = raw.trim();
        if ("dark_pact_ttka_halot".equalsIgnoreCase(t)) {
            return Optional.of(new ParsedAcquireOffer(t, List.of(
                    new ConditionGrant("condition21"),
                    new ArtifactByName("ttka_halot")
            )));
        }
        var m = ACQUIRE.matcher(t);
        if (!m.matches()) {
            return Optional.empty();
        }
        String inner = m.group(1).trim();
        if (inner.isEmpty()) {
            return Optional.empty();
        }
        List<AcquireStep> out = new ArrayList<>();
        for (String part : inner.split("&&")) {
            String s = part.trim();
            if (s.isEmpty()) {
                continue;
            }
            int colon = s.indexOf(':');
            if (colon > 0) {
                String key = s.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                String val = s.substring(colon + 1).trim();
                if (val.isEmpty()) {
                    continue;
                }
                if ("condition".equals(key)) {
                    out.add(new ConditionGrant(val));
                    continue;
                }
                if ("artifact".equals(key)) {
                    out.add(new ArtifactById(val));
                    continue;
                }
            }
            if ("dark_pact".equalsIgnoreCase(s)) {
                out.add(new ConditionGrant("condition21"));
            } else {
                out.add(new ArtifactByName(s));
            }
        }
        return out.isEmpty() ? Optional.empty() : Optional.of(new ParsedAcquireOffer(t, List.copyOf(out)));
    }
}
