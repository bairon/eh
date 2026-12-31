package com.eldritch.logic;

import com.eldritch.game.Spell;
import com.eldritch.game.SpellService;
import com.eldritch.logic.player.GamePlayer;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Casts spells according to {@code spells.properties} ({@code phase}, {@code test}, {@code success},
 * {@code flip_effects}) and {@code Spec/0_EH_rules.txt} (стр. 13 «Заклинания и состояния»).
 */
@Service
public class SpellCastingService {

    private final SpellService spellService;
    private final SkillCheckService skillCheckService;
    private final Random random;

    public SpellCastingService() {
        this(new SpellService(), new SkillCheckService(), new java.security.SecureRandom());
    }

    @org.springframework.beans.factory.annotation.Autowired
    public SpellCastingService(SpellService spellService, SkillCheckService skillCheckService) {
        this(spellService, skillCheckService, new java.security.SecureRandom());
    }

    public SpellCastingService(SpellService spellService, SkillCheckService skillCheckService, Random random) {
        this.spellService = spellService;
        this.skillCheckService = skillCheckService;
        this.random = random != null ? random : new java.security.SecureRandom();
    }

    public record SpellTestSpec(String skill, int modifier) {}

    public record SpellCastOutcome(
            String spellId,
            String spellName,
            String phase,
            boolean castSucceeded,
            int castSuccesses,
            List<Integer> castRolls,
            boolean flippedNow,
            List<Integer> flipRolls,
            List<String> appliedEffects,
            String summary
    ) {}

    /** Parses strings like {@code Will-1}, {@code Combat-0}, {@code Lore+1}, {@code Observation-0}. */
    public static SpellTestSpec parseSpellTest(String rawTest) {
        if (rawTest == null || rawTest.isBlank()) {
            return new SpellTestSpec("will", 0);
        }
        String s = rawTest.trim().toLowerCase(Locale.ROOT);
        int mod = 0;
        String skill = s;
        int plus = s.indexOf('+');
        int minus = s.indexOf('-');
        int idx = plus > 0 ? plus : minus;
        if (idx > 0) {
            skill = s.substring(0, idx).trim();
            try {
                mod = Integer.parseInt(s.substring(idx).trim());
            } catch (NumberFormatException ignored) {
                mod = 0;
            }
        }
        if (skill.contains("combat") || skill.contains("strength")) {
            skill = "strength";
        } else if (skill.contains("will")) {
            skill = "will";
        } else if (skill.contains("lore")) {
            skill = "lore";
        } else if (skill.contains("observation")) {
            skill = "observation";
        } else if (skill.contains("influence")) {
            skill = "influence";
        }
        return new SpellTestSpec(skill, mod);
    }

    /** Lists spell IDs in {@code agent}'s hand that match {@code phase} (e.g. {@code action}, {@code combat}, {@code contact}). */
    public List<String> castableSpellsInPhase(GamePlayer agent, String phase) {
        if (agent == null || agent.getSpells() == null || spellService == null || phase == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        String wantPhase = phase.trim().toLowerCase(Locale.ROOT);
        for (String spellId : agent.getSpells()) {
            Spell s = spellService.findById(spellId);
            if (s != null && wantPhase.equalsIgnoreCase(s.getPhase())) {
                out.add(spellId);
            }
        }
        return out;
    }

    /**
     * Casts {@code spellId} from {@code agent}'s hand, applies its {@code success} effect on pass,
     * and performs the spell flip test ({@code flip_effects}) when not already flipped.
     */
    public SpellCastOutcome castSpell(GamePlayer agent,
                                      String spellId,
                                      String expectedPhase,
                                      int baseSkillDice,
                                      int currentHealth,
                                      int currentSanity,
                                      boolean alreadyFlipped) {
        Spell spell = spellService != null ? spellService.findById(spellId) : null;
        if (spell == null || agent == null) {
            return new SpellCastOutcome(spellId, String.valueOf(spellId), expectedPhase, false, 0,
                    List.of(), false, List.of(), List.of(), "Unknown spell: " + spellId);
        }
        if (expectedPhase != null && !expectedPhase.isBlank()
                && !expectedPhase.equalsIgnoreCase(spell.getPhase())) {
            return new SpellCastOutcome(spellId, spell.getName(), spell.getPhase(), false, 0,
                    List.of(), false, List.of(), List.of(),
                    "Spell " + spell.getName() + " cannot be cast during phase " + expectedPhase);
        }

        SpellTestSpec testSpec = parseSpellTest(spell.getTest());
        int pool = Math.max(1, baseSkillDice + testSpec.modifier());
        SkillCheckService.SkillCheckResult castRoll = skillCheckService.rollWithConditionRules(
                agent.getId(), testSpec.skill(), pool,
                agent.getConditionIds() != null ? agent.getConditionIds() : List.of(),
                null, random);

        boolean castPassed = castRoll.successes() >= spell.getRequiredSuccesses();
        List<String> applied = new ArrayList<>();
        boolean flippedNow = false;
        List<Integer> flipRolls = List.of();

        if (castPassed) {
            applied.addAll(applySpellSuccess(agent, spell, castRoll.successes()));
        }

        // Flip check (Eldritch Horror core: after resolving an unflipped spell, test again to see if it flips)
        if (!alreadyFlipped && spell.getRawFlipEffects() != null && !spell.getRawFlipEffects().isBlank()) {
            SkillCheckService.SkillCheckResult flipRoll = skillCheckService.rollWithConditionRules(
                    agent.getId(), testSpec.skill(), pool,
                    agent.getConditionIds() != null ? agent.getConditionIds() : List.of(),
                    null, random);
            flipRolls = flipRoll.rolls();
            List<String> flipTriggered = evaluateFlipEffects(agent, spell.getRawFlipEffects(), flipRoll.successes());
            if (!flipTriggered.isEmpty()) {
                flippedNow = true;
                applied.add("flipped");
                applied.addAll(flipTriggered);
            }
        }

        String summary = "Cast " + spell.getName() + " (" + spellId + ", " + spell.getTest() + "): rolls="
                + castRoll.rolls() + ", successes=" + castRoll.successes() + (castPassed ? " -> SUCCESS" : " -> FAIL")
                + (flippedNow ? " [SPELL FLIPPED " + flipRolls + "]" : "")
                + (applied.isEmpty() ? "" : ", effects=" + applied);
        return new SpellCastOutcome(
                spellId, spell.getName(), spell.getPhase(),
                castPassed, castRoll.successes(), castRoll.rolls(),
                flippedNow, flipRolls, applied, summary);
    }

    public record ContactSpellCastResult(
            String spellId,
            String spellName,
            String skillKey,
            int requiredSuccesses,
            boolean castSucceeded,
            int castSuccesses,
            List<Integer> castRolls,
            int healthDelta,
            int sanityDelta,
            int cluesToGain,
            String conditionToGainAlias,
            boolean discardSpellInsteadOfCondition,
            boolean discardClueFromChosenLocation,
            boolean returnsFaceUp,
            String backSideEffectRu) {}

    /**
     * Бросает проверку заклинания фазы контактов по тексту печатных карт (Туманы Р'льеха spell09/spell10,
     * Ясновидение spell01/spell02) и вычисляет побочный эффект оборота по числу успехов той же проверки.
     */
    public ContactSpellCastResult castContactSpell(GamePlayer agent, String spellId, int baseSkillDice) {
        SpellService spSvc = this.spellService != null ? this.spellService : new SpellService();
        SkillCheckService checker = this.skillCheckService != null ? this.skillCheckService : new SkillCheckService();
        Spell spell = spSvc.findById(spellId);
        SpellTestSpec testSpec = parseSpellTest(spell != null ? spell.getTest() : "Observation-0");
        int pool = Math.max(1, baseSkillDice + testSpec.modifier());
        SkillCheckService.SkillCheckResult castRoll = checker.rollWithConditionRules(
                agent != null ? agent.getId() : "unknown",
                testSpec.skill(),
                pool,
                (agent != null && agent.getConditionIds() != null) ? agent.getConditionIds() : List.of(),
                null,
                random);
        int successes = castRoll.successes();
        int required = spell != null ? Math.max(1, spell.getRequiredSuccesses()) : 1;
        boolean castPassed = successes >= required;
        String canonicalId = spellId != null ? spellId.trim().toLowerCase(Locale.ROOT) : "";

        int healthDelta = 0;
        int sanityDelta = 0;
        int cluesToGain = 0;
        String conditionAlias = null;
        boolean discardInsteadOfCond = false;
        boolean discardChosenLocClue = false;
        boolean returnsFaceUp = true;
        String backEffectRu;

        switch (canonicalId) {
            case "spell10" -> {
                // Туманы Р'льеха (spell10b.png): 0-1 -> -1 здоровье и -1 рассудок; 2+ -> нет; затем перевернуть
                if (successes <= 1) {
                    healthDelta = -1;
                    sanityDelta = -1;
                    backEffectRu = "густой чёрный туман (0–1 успех) — потеря 1 здоровья и 1 рассудка";
                } else {
                    backEffectRu = "туман укрыл вас (2+ успеха) — побочного эффекта нет";
                }
            }
            case "spell09" -> {
                // Туманы Р'льеха (spell09b.png): 0 -> сбросить карту, если не взять «Галлюцинации»; 1+ -> -1 рассудок; затем перевернуть
                if (successes == 0) {
                    if (hasConditionAlias(agent, "hallucinations")) {
                        discardInsteadOfCond = true;
                        returnsFaceUp = false;
                        backEffectRu = "чудовищная фигура в тумане (0 успехов) — состояние «Галлюцинации» уже есть, карта сброшена";
                    } else {
                        conditionAlias = "hallucinations";
                        backEffectRu = "чудовищная фигура в тумане (0 успехов) — получено состояние «Галлюцинации»";
                    }
                } else {
                    sanityDelta = -1;
                    backEffectRu = "туман сжимается вокруг вас (1+ успех) — потеря 1 рассудка";
                }
            }
            case "spell01" -> {
                // Ясновидение (spell01b.png): 0 -> сбросить карту, если не взять «Паранойя»; 1-2 -> нет; 3+ -> 1 улика; затем перевернуть
                if (successes == 0) {
                    if (hasConditionAlias(agent, "paranoia")) {
                        discardInsteadOfCond = true;
                        returnsFaceUp = false;
                        backEffectRu = "разум под ударом (0 успехов) — состояние «Паранойя» уже есть, карта сброшена";
                    } else {
                        conditionAlias = "paranoia";
                        backEffectRu = "разум под ударом (0 успехов) — получено состояние «Паранойя»";
                    }
                } else if (successes <= 2) {
                    backEffectRu = "побочного эффекта нет (1–2 успеха)";
                } else {
                    cluesToGain = 1;
                    backEffectRu = "образы сливаются воедино (3+ успеха) — получена 1 улика";
                }
            }
            case "spell02" -> {
                // Ясновидение (spell02b.png): 0 -> сбросить улику из выбранной локации; 1-2 -> -1 рассудок; 3+ -> 1 улика; затем перевернуть
                if (successes == 0) {
                    discardChosenLocClue = true;
                    backEffectRu = "знания растворяются в пустоте (0 успехов) — сбросить улику из выбранной локации (если была выбрана)";
                } else if (successes <= 2) {
                    sanityDelta = -1;
                    backEffectRu = "разум не вместил все знания (1–2 успеха) — потеря 1 рассудка";
                } else {
                    cluesToGain = 1;
                    backEffectRu = "озарение (3+ успеха) — получена 1 улика";
                }
            }
            default -> {
                List<String> flipEffects = evaluateFlipEffects(agent, spell != null ? spell.getRawFlipEffects() : "", successes);
                if (flipEffects.isEmpty()) {
                    backEffectRu = "побочного эффекта нет";
                } else {
                    for (String eff : flipEffects) {
                        String low = eff.toLowerCase(Locale.ROOT);
                        if (low.contains("sanity:-2")) sanityDelta -= 2;
                        else if (low.contains("sanity:-1")) sanityDelta -= 1;
                        if (low.contains("health:-2")) healthDelta -= 2;
                        else if (low.contains("health:-1")) healthDelta -= 1;
                        if (low.contains("gain_clue")) cluesToGain += 1;
                    }
                    backEffectRu = String.join(", ", flipEffects);
                }
            }
        }

        return new ContactSpellCastResult(
                spellId,
                spell != null ? spell.getName() : canonicalId,
                testSpec.skill(),
                required,
                castPassed,
                successes,
                castRoll.rolls(),
                healthDelta,
                sanityDelta,
                cluesToGain,
                conditionAlias,
                discardInsteadOfCond,
                discardChosenLocClue,
                returnsFaceUp,
                backEffectRu);
    }

    private static boolean hasConditionAlias(GamePlayer agent, String alias) {
        if (agent == null || agent.getConditionIds() == null || alias == null) {
            return false;
        }
        String want = alias.trim().toLowerCase(Locale.ROOT);
        for (String cid : agent.getConditionIds()) {
            if (cid == null) continue;
            String id = cid.trim().toLowerCase(Locale.ROOT);
            if ("hallucinations".equals(want) && ("condition07".equals(id) || "condition08".equals(id) || "condition09".equals(id))) {
                return true;
            }
            if ("paranoia".equals(want) && ("condition06".equals(id) || "condition14".equals(id) || "condition15".equals(id))) {
                return true;
            }
        }
        return false;
    }

    private List<String> applySpellSuccess(GamePlayer agent, Spell spell, int successes) {
        List<String> applied = new ArrayList<>();
        String raw = spell.getRawSuccess() != null ? spell.getRawSuccess() : "";
        String low = raw.toLowerCase(Locale.ROOT);
        if (low.contains("combat_bonus:")) {
            applied.add(raw.trim());
        }
        if (low.contains("damage_monster:")) {
            applied.add(raw.trim());
        }
        if (low.contains("choose_location:clue")) {
            applied.add("gain_clue");
        }
        if (low.contains("ignore_monsters")) {
            applied.add("ignore_monsters");
        }
        if (low.contains("prevent_sanity_loss:")) {
            applied.add(raw.trim());
        }
        if (low.contains("gain_asset")) {
            applied.add("gain_asset:max_cost:" + successes);
        }
        if (applied.isEmpty() && !raw.isBlank()) {
            applied.add(raw.trim());
        }
        return applied;
    }

    /**
     * Evaluates {@code flip_effects} ranges such as
     * {@code 0:discard_clue|1-2:sanity:-1|3+:gain_clue:1} against {@code flipSuccesses}.
     */
    private List<String> evaluateFlipEffects(GamePlayer agent, String flipSpec, int flipSuccesses) {
        List<String> triggered = new ArrayList<>();
        if (flipSpec == null || flipSpec.isBlank()) {
            return triggered;
        }
        for (String clause : flipSpec.split("\\|")) {
            String trimmed = clause.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int firstColon = trimmed.indexOf(':');
            if (firstColon <= 0) {
                continue;
            }
            String range = trimmed.substring(0, firstColon).trim();
            String effectBody = trimmed.substring(firstColon + 1).trim();
            if (!rangeMatches(range, flipSuccesses)) {
                continue;
            }
            triggered.add("flip[" + range + "]:" + effectBody);
            applyFlipPenalty(agent, effectBody);
        }
        return triggered;
    }

    private static boolean rangeMatches(String range, int value) {
        if (range.endsWith("+")) {
            try {
                int min = Integer.parseInt(range.substring(0, range.length() - 1).trim());
                return value >= min;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        int dash = range.indexOf('-');
        if (dash > 0 && !range.startsWith("-")) {
            try {
                int lo = Integer.parseInt(range.substring(0, dash).trim());
                int hi = Integer.parseInt(range.substring(dash + 1).trim());
                return value >= lo && value <= hi;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        try {
            return value == Integer.parseInt(range.trim());
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private void applyFlipPenalty(GamePlayer agent, String effectBody) {
        if (agent == null || effectBody == null) {
            return;
        }
        String low = effectBody.toLowerCase(Locale.ROOT);
        if (low.contains("sanity:-2")) {
            agent.setCurrentSanity(Math.max(0, agent.getCurrentSanity() - 2));
        } else if (low.contains("sanity:-1")) {
            agent.setCurrentSanity(Math.max(0, agent.getCurrentSanity() - 1));
        }
        if (low.contains("health:-2")) {
            agent.setCurrentHealth(Math.max(0, agent.getCurrentHealth() - 2));
        } else if (low.contains("health:-1")) {
            agent.setCurrentHealth(Math.max(0, agent.getCurrentHealth() - 1));
        }
        if (low.contains("discard_clue") && agent.getClues() != null && !agent.getClues().isEmpty()) {
            agent.getClues().remove(agent.getClues().size() - 1);
        }
        if (low.contains("condition:hallucination") || low.contains("condition:sanity_loss")) {
            if (agent.getConditionIds() != null && !agent.getConditionIds().contains("condition07")) {
                agent.getConditionIds().add("condition07");
            }
        }
    }
}
