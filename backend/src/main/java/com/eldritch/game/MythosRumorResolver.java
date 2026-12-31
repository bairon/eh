package com.eldritch.game;

import com.eldritch.logic.BoardMonster;
import com.eldritch.logic.EhState;
import com.eldritch.logic.player.GamePlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Resolves blue mythos rumor encounters and on-token-end fail effects (headless auto).
 */
public final class MythosRumorResolver {

    private MythosRumorResolver() {
    }

    public interface Ops {
        int runSkillTest(GamePlayer agent, String skill);

        boolean tryGroupSpendHalfInvestigatorClues();

        boolean tryGroupSpendHalfCluesMinusHealthTokens(int healthTokensOnCard);

        void solveProcess(EhState.ActiveMythosProcess process, List<String> log);

        void investigatorsLose(String reason);
    }

    public static boolean hasResolvableRumorEncounter(EhState.ActiveMythosProcess process) {
        if (process == null) {
            return false;
        }
        if (process.getOnDefeatMonster() != null && !process.getOnDefeatMonster().isBlank()) {
            return false;
        }
        if (process.getOnSuccess() != null && !process.getOnSuccess().isBlank()) {
            return true;
        }
        if (process.getTestSkill() != null && !process.getTestSkill().isBlank()) {
            return true;
        }
        String contact = process.getContactSpec();
        if (contact == null || contact.isBlank()) {
            return false;
        }
        String trimmed = contact.trim();
        return trimmed.startsWith("select(")
                || "expedition_location".equalsIgnoreCase(trimmed)
                || trimmed.endsWith(":contact_another");
    }

    public static String contactDeckKey(String contactSpec) {
        if (contactSpec == null || !contactSpec.contains(":contact_another")) {
            return null;
        }
        return "another";
    }

    public static String contactBoardLocation(String contactSpec) {
        if (contactSpec == null || !contactSpec.contains(":")) {
            return contactSpec;
        }
        return contactSpec.substring(0, contactSpec.indexOf(':')).trim();
    }

    public static boolean isContactAnother(String contactSpec) {
        return contactSpec != null && contactSpec.trim().endsWith(":contact_another");
    }

    public static boolean isSelectExpr(String raw) {
        if (raw == null) {
            return false;
        }
        String trimmed = raw.trim();
        return trimmed.startsWith("select(") && trimmed.endsWith(")");
    }

    public static List<String> parseSelectOptions(String selectExpr) {
        if (!isSelectExpr(selectExpr)) {
            return List.of();
        }
        String inner = selectExpr.substring("select(".length(), selectExpr.length() - 1);
        List<String> out = new ArrayList<>();
        for (String opt : MythosTextExecutor.splitTopLevel(inner, '|')) {
            if (opt != null && !opt.isBlank()) {
                out.add(opt.trim());
            }
        }
        return List.copyOf(out);
    }

    public static Optional<String> parseOptionalInner(String onSuccess) {
        if (onSuccess == null || onSuccess.isBlank()) {
            return Optional.empty();
        }
        String raw = onSuccess.trim();
        if (!raw.toLowerCase(Locale.ROOT).startsWith("optional:")) {
            return Optional.empty();
        }
        String inner = raw.substring("optional:".length()).trim();
        return inner.isEmpty() ? Optional.empty() : Optional.of(inner);
    }

    public static boolean applySpendToken(
            String token,
            EhState.ActiveMythosProcess process,
            Ops ops,
            List<String> log) {
        return trySpendThenDiscard(token, process, ops, log);
    }

    public interface OnDefeatMonsterOps {
        boolean spendOneClue(GamePlayer agent);

        int monsterToughness(String definitionId);

        int investigatorCount();

        void addMonsterTokenToProcess(EhState.ActiveMythosProcess process, int toughness);

        int stackedToughnessOnProcess(EhState.ActiveMythosProcess process);

        void solveProcess(EhState.ActiveMythosProcess process, List<String> log);
    }

    public static void handleOnDefeatMonster(
            GamePlayer agent,
            BoardMonster monster,
            EhState.ActiveMythosProcess process,
            OnDefeatMonsterOps ops,
            List<String> log) {
        if (agent == null || monster == null || process == null || ops == null || log == null) {
            return;
        }
        String raw = process.getOnDefeatMonster();
        if (raw == null || raw.isBlank()) {
            return;
        }
        for (String part : MythosTextExecutor.splitTopLevel(raw.trim(), '&')) {
            String token = part.trim();
            if ("spend_clue_add_monster_token".equalsIgnoreCase(token)) {
                if (!ops.spendOneClue(agent)) {
                    log.add("rumor:ondefeat:no_clue");
                    continue;
                }
                int tough = ops.monsterToughness(monster.getDefinitionId());
                if (tough <= 0) {
                    tough = Math.max(1, monster.getRemainingToughness());
                }
                ops.addMonsterTokenToProcess(process, tough);
                log.add("rumor:ondefeat:stacked_toughness:" + tough);
                continue;
            }
            if ("discard_if_toughness_more_than_IC".equalsIgnoreCase(token)) {
                int stacked = ops.stackedToughnessOnProcess(process);
                if (stacked >= ops.investigatorCount()) {
                    ops.solveProcess(process, log);
                    log.add("rumor:ondefeat:solved:toughness=" + stacked);
                }
            }
        }
    }

    public static boolean tryAutoResolveEncounter(
            GamePlayer agent,
            EhState.ActiveMythosProcess process,
            Ops ops,
            List<String> log) {
        if (agent == null || process == null || ops == null || log == null) {
            return false;
        }
        String contact = process.getContactSpec();
        if (contact == null || contact.isBlank()) {
            return false;
        }
        String trimmed = contact.trim();
        if (trimmed.startsWith("select(")) {
            return trySpendFromSelect(trimmed, process, ops, log);
        }
        String test = process.getTestSkill();
        if (test != null && !test.isBlank()) {
            int successes = ops.runSkillTest(agent, test.trim());
            log.add("rumor:test:" + test + "=" + successes);
            if (successes == 0) {
                return false;
            }
        }
        return tryOnSuccess(process.getOnSuccess(), process, ops, log);
    }

    public static void executeOnTokenEnds(
            EhState.ActiveMythosProcess process,
            ReckoningExecutor executor,
            ReckoningGameOps reckoningOps,
            Ops rumorOps,
            List<String> log) {
        if (process == null || process.getElderSignTokens() > 0 || executor == null || reckoningOps == null || log == null) {
            return;
        }
        String ends = process.getOnTokenEnds();
        if (ends == null || ends.isBlank()) {
            return;
        }
        String token = ends.trim();
        if ("lost".equalsIgnoreCase(token)) {
            rumorOps.investigatorsLose("Слух «" + process.getMythosCardId() + "» провален (на карте закончились жетоны Древних) — сыщики проиграли!");
            log.add("rumor:ontokenends:lost:" + process.getMythosCardId());
            return;
        }
        if (token.toLowerCase(Locale.ROOT).startsWith("ontokenends:")) {
            return;
        }
        executor.executeProcessReckoning(process, ends, reckoningOps, log);
    }

    public static boolean epicDefeatSolvesProcess(String epicMonsterName, EhState.ActiveMythosProcess process) {
        if (epicMonsterName == null || process == null) {
            return false;
        }
        String discard = process.getDiscardCondition();
        if (discard == null || !discard.toLowerCase(Locale.ROOT).startsWith("defeat:")) {
            return false;
        }
        String key = discard.substring("defeat:".length()).trim();
        return key.equalsIgnoreCase(epicMonsterName.trim());
    }

    private static boolean tryOnSuccess(
            String onSuccess,
            EhState.ActiveMythosProcess process,
            Ops ops,
            List<String> log) {
        if (onSuccess == null || onSuccess.isBlank()) {
            return false;
        }
        String raw = onSuccess.trim();
        if (raw.toLowerCase(Locale.ROOT).startsWith("optional:")) {
            String rest = raw.substring("optional:".length()).trim();
            if (trySpendThenDiscard(rest, process, ops, log)) {
                ops.solveProcess(process, log);
                return true;
            }
            return false;
        }
        if (raw.startsWith("select(")) {
            return trySpendFromSelect(raw, process, ops, log);
        }
        if (trySpendThenDiscard(raw, process, ops, log)) {
            ops.solveProcess(process, log);
            return true;
        }
        return false;
    }

    private static boolean trySpendFromSelect(
            String selectExpr,
            EhState.ActiveMythosProcess process,
            Ops ops,
            List<String> log) {
        if (!selectExpr.startsWith("select(") || !selectExpr.endsWith(")")) {
            return false;
        }
        String inner = selectExpr.substring("select(".length(), selectExpr.length() - 1);
        for (String opt : MythosTextExecutor.splitTopLevel(inner, '|')) {
            if (trySpendThenDiscard(opt.trim(), process, ops, log)) {
                ops.solveProcess(process, log);
                return true;
            }
        }
        return false;
    }

    private static boolean trySpendThenDiscard(
            String token,
            EhState.ActiveMythosProcess process,
            Ops ops,
            List<String> log) {
        if (token == null || token.isBlank()) {
            return false;
        }
        String key = token.trim();
        if ("spend_half_IC_clues_then_discard".equalsIgnoreCase(key)) {
            if (ops.tryGroupSpendHalfInvestigatorClues()) {
                log.add("rumor:spend_half_clues");
                return true;
            }
            return false;
        }
        if ("spend_half_IC_clues_minus_health_tokens_then_discard".equalsIgnoreCase(key)) {
            int health = process != null ? process.getHealthTokens() : 0;
            if (ops.tryGroupSpendHalfCluesMinusHealthTokens(health)) {
                log.add("rumor:spend_half_clues_minus_health:" + health);
                return true;
            }
            return false;
        }
        return false;
    }
}
