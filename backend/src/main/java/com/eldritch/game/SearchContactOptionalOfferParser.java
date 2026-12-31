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
 *   <li>{@code ?spend_clue(improve_skill:observation)} — потратить улику из руки, затем эффекты (контакты локации)</li>
 *   <li>{@code ?delay(improve_skill_choice:1)} — по желанию задержаться, затем эффекты (контакты локации)</li>
 *   <li>{@code ?take_condition(gain_random_debt,add_investigator_clue:random,…)} — по желанию взять состояние, затем эффекты</li>
 *   <li>{@code ?improve_skill(improve_skill_choice:1;will;gain_random_condition:cursed)} — улучшить навык на выбор, затем проверка навыка</li>
 * </ul>
 * Any token that is not {@code condition:…}, {@code artifact:…}, or {@code dark_pact} is treated as an artifact <b>name</b>
 * (must match {@code artifacts.properties} {@code *.name=}, e.g. {@code ttka_halot}).
 */
public final class SearchContactOptionalOfferParser {

    private static final Pattern ACQUIRE = Pattern.compile(
            "^\\?\\s*acquire\\s*\\(\\s*(.+)\\s*\\)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern SPEND_CLUE = Pattern.compile(
            "^\\?\\s*spend_clue(?:\\s*:\\s*(\\d+))?\\s*\\(\\s*(.+)\\s*\\)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** Sibling of {@link #SPEND_CLUE}: pay spell(s) from hand instead of clue(s). */
    private static final Pattern SPEND_SPELL = Pattern.compile(
            "^\\?\\s*spend_spell(?:\\s*:\\s*(\\d+))?\\s*\\(\\s*(.+)\\s*\\)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern DELAY = Pattern.compile(
            "^\\?\\s*delay\\s*\\(\\s*(.+)\\s*\\)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern TAKE_CONDITION = Pattern.compile(
            "^\\?\\s*take_condition\\s*\\(\\s*(.+)\\s*\\)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final Pattern IMPROVE_SKILL = Pattern.compile(
            "^\\?\\s*improve_skill\\s*\\(\\s*(.+)\\s*\\)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    public sealed interface AcquireStep permits ConditionGrant, ArtifactById, ArtifactByName { }

    public record ConditionGrant(String conditionId) implements AcquireStep { }

    public record ArtifactById(String artifactId) implements AcquireStep { }

    /** Name as in {@code artifactNN.name=} (e.g. {@code ttka_halot}). */
    public record ArtifactByName(String artifactName) implements AcquireStep { }

    public record ParsedAcquireOffer(String sourceRaw, List<AcquireStep> steps) { }

    /** Optional: pay investigator clue(s) from hand, then apply comma-separated contact effects. */
    public record ParsedSpendClueOffer(String sourceRaw, int cluesToSpend, List<ContactEffect> payEffects) { }

    /** Optional: become delayed (detained), then apply comma-separated contact effects. */
    public record ParsedDelayOffer(String sourceRaw, List<ContactEffect> payEffects) { }

    /** Optional: accept a condition cost, then apply comma-separated contact effects. */
    public record ParsedTakeConditionOffer(String sourceRaw, List<ContactEffect> payEffects) { }

    /**
     * Optional: improve skill (usually {@code improve_skill_choice}), then mandatory skill test;
     * on test failure apply {@code followUpFailureEffects}.
     */
    public record ParsedImproveSkillOffer(
            String sourceRaw,
            ContactEffect improveEffect,
            String followUpSkill,
            List<ContactEffect> followUpFailureEffects) { }

    /**
     * Optional: discard {@code spellsToSpend} spell(s) from hand, then apply comma-separated contact
     * effects. Sibling of {@link ParsedSpendClueOffer} — {@code yog.contact07.sea} says «вы можете
     * сбросить 1 заклинание, чтобы сбросить 1 врата на свой выбор» (GAP-DISCARD-GATE).
     */
    public record ParsedSpendSpellOffer(String sourceRaw, int spellsToSpend, List<ContactEffect> payEffects) { }

    private SearchContactOptionalOfferParser() {
    }

    public static Optional<ParsedSpendClueOffer> parseSpendClue(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        var m = SPEND_CLUE.matcher(raw.trim());
        if (!m.matches()) {
            return Optional.empty();
        }
        int count = 1;
        if (m.group(1) != null && !m.group(1).isBlank()) {
            try {
                count = Math.max(1, Integer.parseInt(m.group(1).trim()));
            } catch (NumberFormatException ignored) {
                count = 1;
            }
        }
        String inner = m.group(2).trim();
        if (inner.isEmpty()) {
            return Optional.empty();
        }
        List<ContactEffect> effects = SearchContactRuleService.parseEffectList(inner);
        if (effects.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ParsedSpendClueOffer(raw.trim(), count, List.copyOf(effects)));
    }

    /**
     * Parses {@code ?spend_spell(...)} / {@code ?spend_spell:N(...)} — discard N spell(s) from hand,
     * then apply the comma-separated effects. Mirrors {@link #parseSpendClue(String)}.
     */
    public static Optional<ParsedSpendSpellOffer> parseSpendSpell(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        var m = SPEND_SPELL.matcher(raw.trim());
        if (!m.matches()) {
            return Optional.empty();
        }
        int count = 1;
        if (m.group(1) != null && !m.group(1).isBlank()) {
            try {
                count = Math.max(1, Integer.parseInt(m.group(1).trim()));
            } catch (NumberFormatException ignored) {
                count = 1;
            }
        }
        String inner = m.group(2).trim();
        if (inner.isEmpty()) {
            return Optional.empty();
        }
        List<ContactEffect> effects = SearchContactRuleService.parseEffectList(inner);
        if (effects.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ParsedSpendSpellOffer(raw.trim(), count, List.copyOf(effects)));
    }

    public static Optional<ParsedDelayOffer> parseDelay(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        var m = DELAY.matcher(raw.trim());
        if (!m.matches()) {
            return Optional.empty();
        }
        String inner = m.group(1).trim();
        if (inner.isEmpty()) {
            return Optional.empty();
        }
        List<ContactEffect> effects = SearchContactRuleService.parseEffectList(inner);
        if (effects.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ParsedDelayOffer(raw.trim(), List.copyOf(effects)));
    }

    public static Optional<ParsedTakeConditionOffer> parseTakeCondition(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        var m = TAKE_CONDITION.matcher(raw.trim());
        if (!m.matches()) {
            return Optional.empty();
        }
        String inner = m.group(1).trim();
        if (inner.isEmpty()) {
            return Optional.empty();
        }
        List<ContactEffect> effects = SearchContactRuleService.parseEffectList(inner);
        if (effects.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ParsedTakeConditionOffer(raw.trim(), List.copyOf(effects)));
    }

    public static Optional<ParsedImproveSkillOffer> parseImproveSkill(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        var m = IMPROVE_SKILL.matcher(raw.trim());
        if (!m.matches()) {
            return Optional.empty();
        }
        String inner = m.group(1).trim();
        if (inner.isEmpty()) {
            return Optional.empty();
        }
        String[] parts = inner.split(";");
        if (parts.length < 3) {
            return Optional.empty();
        }
        String improveToken = parts[0].trim();
        String followSkill = parts[1].trim();
        String failureRaw = parts[2].trim();
        if (improveToken.isEmpty() || followSkill.isEmpty() || failureRaw.isEmpty()) {
            return Optional.empty();
        }
        List<ContactEffect> improveEffects = SearchContactRuleService.parseEffectList(improveToken);
        if (improveEffects.size() != 1 || improveEffects.get(0) == null) {
            return Optional.empty();
        }
        List<ContactEffect> failureEffects = SearchContactRuleService.parseEffectList(failureRaw);
        if (failureEffects.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ParsedImproveSkillOffer(
                raw.trim(), improveEffects.get(0), followSkill, List.copyOf(failureEffects)));
    }

    public static String spendClueOfferSummaryRu(ParsedSpendClueOffer offer) {
        StringBuilder s = new StringBuilder("потратить ")
                .append(offer.cluesToSpend())
                .append(offer.cluesToSpend() == 1 ? " улику" : " улики")
                .append(" из руки -> ");
        boolean first = true;
        for (ContactEffect e : offer.payEffects()) {
            if (!first) {
                s.append(", ");
            }
            first = false;
            if ("improve_skill".equalsIgnoreCase(e.getType()) && e.getClueId() != null) {
                s.append("улучшить ").append(e.getClueId());
                if (e.amountOr(0) > 1) {
                    s.append(" (+").append(e.amountOr(1)).append(" куб.)");
                }
            } else if ("discard_chosen_monster".equalsIgnoreCase(e.getType())) {
                s.append("сбросить выбранного монстра в любой локации");
            } else if ("discard_chosen_gate".equalsIgnoreCase(e.getType())) {
                s.append("сбросить 1 врата на свой выбор");
            } else if ("gain_artifact".equalsIgnoreCase(e.getType())) {
                s.append("взять артефакт из колоды");
            } else if ("heal_sanity_or_discard_madness".equalsIgnoreCase(e.getType())) {
                int heal = Math.max(1, e.amountOr(3));
                s.append("восстановить ").append(heal).append(" рассудка или сбросить безумие");
            } else {
                s.append(e.getType());
            }
        }
        return s.toString();
    }

    /**
     * GAP-DISCARD-GATE: human-readable summary of {@code ?spend_spell(...)} for the prompt, sibling of
     * {@link #spendClueOfferSummaryRu}. Costs are phrased as spells, not clues.
     */
    public static String spendSpellOfferSummaryRu(ParsedSpendSpellOffer offer) {
        StringBuilder s = new StringBuilder("сбросить ")
                .append(offer.spellsToSpend())
                .append(offer.spellsToSpend() == 1 ? " заклинание" : " заклинания")
                .append(" из руки -> ");
        boolean first = true;
        for (ContactEffect e : offer.payEffects()) {
            if (!first) {
                s.append(", ");
            }
            first = false;
            if ("discard_chosen_gate".equalsIgnoreCase(e.getType())) {
                s.append("сбросить 1 врата на свой выбор");
            } else if ("discard_chosen_monster".equalsIgnoreCase(e.getType())) {
                s.append("сбросить выбранного монстра в любой локации");
            } else if ("improve_skill".equalsIgnoreCase(e.getType()) && e.getClueId() != null) {
                s.append("улучшить ").append(e.getClueId());
            } else if ("gain_artifact".equalsIgnoreCase(e.getType())) {
                s.append("взять артефакт из колоды");
            } else {
                s.append(e.getType());
            }
        }
        return s.toString();
    }

    public static String takeConditionOfferSummaryRu(ParsedTakeConditionOffer offer) {
        String cost = "";
        int clueCount = 0;
        for (ContactEffect e : offer.payEffects()) {
            if (e == null) {
                continue;
            }
            String type = e.getType() != null ? e.getType().trim().toLowerCase(Locale.ROOT) : "";
            if ("gain_random_debt".equals(type)
                    || ("gain_condition".equals(type) && "condition01".equalsIgnoreCase(e.getClueId()))
                    || ("gain_random_condition".equals(type)
                            && e.getClueId() != null
                            && e.getClueId().toLowerCase(Locale.ROOT).contains("debt"))) {
                cost = "взять долг";
            } else if ("gain_condition".equals(type)) {
                cost = "взять состояние " + e.getClueId();
            } else if ("add_investigator_clue".equals(type)) {
                clueCount++;
            }
        }
        StringBuilder s = new StringBuilder();
        if (!cost.isEmpty()) {
            s.append(cost);
        } else {
            s.append("принять условие");
        }
        if (clueCount > 0) {
            s.append(" -> получить ")
                    .append(clueCount)
                    .append(clueCount == 1 ? " улику" : clueCount < 5 ? " улики" : " улик");
        } else {
            boolean first = true;
            for (ContactEffect e : offer.payEffects()) {
                if (e == null || "gain_condition".equalsIgnoreCase(e.getType())
                        || "gain_random_debt".equalsIgnoreCase(e.getType())
                        || "gain_random_condition".equalsIgnoreCase(e.getType())) {
                    continue;
                }
                if (!first) {
                    s.append(", ");
                }
                first = false;
                s.append(e.getType());
            }
        }
        return s.toString();
    }

    public static String improveSkillOfferSummaryRu(ParsedImproveSkillOffer offer) {
        int steps = Math.max(1, offer.improveEffect().amountOr(1));
        return "улучшить один навык на выбор (+"
                + steps
                + " куб.), затем проверка "
                + offer.followUpSkill()
                + " (при провале - проклятие)";
    }

    public static String delayOfferSummaryRu(ParsedDelayOffer offer) {
        StringBuilder s = new StringBuilder("задержаться -> ");
        boolean first = true;
        for (ContactEffect e : offer.payEffects()) {
            if (!first) {
                s.append(", ");
            }
            first = false;
            if ("improve_skill_choice".equalsIgnoreCase(e.getType())) {
                int steps = Math.max(1, e.amountOr(1));
                s.append("улучшить один навык на выбор (+").append(steps).append(" куб.)");
            } else if ("improve_any_skill".equalsIgnoreCase(e.getType())) {
                int steps = Math.max(1, e.amountOr(1));
                s.append("улучшить любой навык (+").append(steps).append(" куб.)");
            } else if ("gain_spell".equalsIgnoreCase(e.getType()) || "gain_top_spell".equalsIgnoreCase(e.getType())) {
                s.append("взять заклинание с верха колоды");
            } else if ("damage_chosen_monster".equalsIgnoreCase(e.getType())) {
                s.append("выбранный монстр в любой локации -").append(Math.max(1, e.amountOr(3))).append(" здоровья");
            } else if ("discard_chosen_monster".equalsIgnoreCase(e.getType())) {
                s.append("сбросить выбранного монстра в любой локации");
            } else if ("damage_monsters_in_chosen_location".equalsIgnoreCase(e.getType())) {
                s.append("каждый монстр в выбранной локации -").append(Math.max(1, e.amountOr(2))).append(" здоровья");
            } else if ("gain_random_asset".equalsIgnoreCase(e.getType())) {
                String filter = e.getClueId() != null ? e.getClueId().trim() : "";
                if ("item-weapon".equalsIgnoreCase(filter) || filter.contains("weapon")) {
                    s.append("взять случайное оружие из колоды активов");
                } else if (!filter.isEmpty()) {
                    s.append("взять случайный актив (").append(filter).append(") из колоды");
                } else {
                    s.append("взять случайный актив из колоды");
                }
            } else if ("gain_artifact".equalsIgnoreCase(e.getType())) {
                s.append("взять артефакт из колоды");
            } else if ("heal_sanity_or_discard_madness".equalsIgnoreCase(e.getType())) {
                int heal = Math.max(1, e.amountOr(3));
                s.append("восстановить ").append(heal).append(" рассудка или сбросить безумие");
            } else if ("improve_skill".equalsIgnoreCase(e.getType()) && e.getClueId() != null) {
                s.append("улучшить ").append(e.getClueId());
            } else {
                s.append(e.getType());
            }
        }
        return s.toString();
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
