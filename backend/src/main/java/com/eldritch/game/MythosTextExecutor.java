package com.eldritch.game;

import com.eldritch.logic.BoardMonster;
import com.eldritch.logic.player.GamePlayer;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Executes mythos card {@code text} DSL (Event and Process).
 */
@Service
public class MythosTextExecutor {

    private static final Set<String> ONGOING_RESTRICTIONS = Set.of(
            "rest_forbidden",
            "reserve_forbidden");

    public boolean apply(String rawText, MythosTextPhase phase, MythosGameOps ops, List<String> log) {
        if (rawText == null || rawText.isBlank() || ops == null || log == null) {
            return true;
        }
        List<String> segments = splitTopLevel(rawText.trim(), '&');
        return applySegments(segments, 0, phase, ops, log);
    }

    public boolean applySegments(
            List<String> segments,
            int startIndex,
            MythosTextPhase phase,
            MythosGameOps ops,
            List<String> log) {
        if (segments == null || ops == null || log == null) {
            return true;
        }
        for (int i = startIndex; i < segments.size(); i++) {
            String part = segments.get(i).trim();
            if (part.isEmpty()) {
                continue;
            }
            if (!shouldRunSegment(part, phase)) {
                continue;
            }
            if (part.startsWith("on_enter:")) {
                part = part.substring("on_enter:".length()).trim();
            }
            List<String> remaining = new ArrayList<>();
            for (int j = i + 1; j < segments.size(); j++) {
                remaining.add(segments.get(j));
            }
            if (!executeSegment(part, remaining, ops, log)) {
                return false;
            }
            if (ops.isResolutionPaused()) {
                return false;
            }
        }
        return true;
    }

    public boolean applyInlineExpr(String expr, GamePlayer agent, MythosGameOps ops, List<String> log) {
        if (expr == null || expr.isBlank()) {
            return true;
        }
        executeExpr(expr.trim(), agent, List.of(), ops, log);
        return !ops.isResolutionPaused();
    }

    private boolean shouldRunSegment(String segment, MythosTextPhase phase) {
        boolean onEnter = segment.startsWith("on_enter:");
        String base = onEnter ? segment.substring("on_enter:".length()).trim() : segment;
        int colon = base.indexOf(':');
        String cmd = (colon >= 0 ? base.substring(0, colon) : base).trim().toLowerCase(Locale.ROOT);
        if (phase == MythosTextPhase.PROCESS_ON_ENTER) {
            return onEnter;
        }
        if (phase == MythosTextPhase.PROCESS_ONGOING) {
            return !onEnter && (ONGOING_RESTRICTIONS.contains(cmd) || !segment.contains("on_enter:"));
        }
        return !onEnter;
    }

    private boolean executeSegment(String segment, List<String> remainingTopSegments, MythosGameOps ops, List<String> log) {
        segment = normalizeMythosSegment(segment);
        if (segment.startsWith("lead_investigator:")) {
            executeExpr(
                    segment.substring("lead_investigator:".length()).trim(),
                    ops.leadInvestigator(),
                    remainingTopSegments,
                    ops,
                    log);
            return !ops.isResolutionPaused();
        }
        if (segment.startsWith("each_investigator:")) {
            String inner = segment.substring("each_investigator:".length()).trim();
            for (GamePlayer agent : ops.allInvestigators()) {
                if (agent != null) {
                    executeExpr(inner, agent, remainingTopSegments, ops, log);
                    if (ops.isResolutionPaused()) {
                        return false;
                    }
                }
            }
            return true;
        }
        if (segment.startsWith("each_investigator_discard_clues:")) {
            int n = resolveAmount(segment.substring("each_investigator_discard_clues:".length()).trim(), ops, 0);
            ops.eachInvestigatorDiscardClues(n);
            log.add("each_investigator_discard_clues:" + n);
            return true;
        }
        if (segment.startsWith("each_investigator_test_die")) {
            String spec = segment.substring("each_investigator_test_die".length());
            if (spec.startsWith("_")) {
                int colon = spec.indexOf(':');
                if (colon > 0) {
                    String range = spec.substring(1, colon).trim();
                    String inner = spec.substring(colon + 1).trim();
                    if (inner.startsWith("(") && inner.endsWith(")")) {
                        inner = inner.substring(1, inner.length() - 1).trim();
                    }
                    spec = range + ":" + inner;
                }
            } else if (spec.startsWith(":")) {
                spec = spec.substring(1).trim();
            }
            ops.eachInvestigatorTestDieBranches(spec, log);
            return !ops.isResolutionPaused();
        }
        if (segment.startsWith("each_investigator_having_weapon(") && segment.endsWith(")")) {
            String inner = segment.substring("each_investigator_having_weapon(".length(), segment.length() - 1).trim();
            for (GamePlayer agent : ops.allInvestigators()) {
                if (agent != null && ops.hasWeaponAsset(agent)) {
                    executeExpr(inner, agent, remainingTopSegments, ops, log);
                }
            }
            return true;
        }
        if (segment.startsWith("each_investigator_in_location:")) {
            int open = segment.indexOf('(');
            if (open > 0) {
                String scope = segment.substring("each_investigator_in_location:".length(), open).trim();
                int close = findMatchingParen(segment, open);
                if (close > open) {
                    String inner = segment.substring(open + 1, close).trim();
                    ops.eachInvestigatorAtExpeditionAndNeighbors(inner, log);
                    log.add("each_investigator_in_location:" + scope);
                    return true;
                }
            }
        }
        if (segment.startsWith("each_investigator(") && segment.endsWith(")")) {
            String inner = segment.substring("each_investigator(".length(), segment.length() - 1).trim();
            for (GamePlayer agent : ops.allInvestigators()) {
                if (agent != null && !agent.isEliminated() && !agent.isDefeated()) {
                    executeExpr(inner, agent, remainingTopSegments, ops, log);
                }
            }
            return true;
        }
        if (segment.startsWith("select(")) {
            GamePlayer lead = ops.leadInvestigator();
            if (lead != null && !lead.isEliminated() && !lead.isDefeated()) {
                handleSelectSegment(segment, lead, remainingTopSegments, ops, log);
            }
            return !ops.isResolutionPaused();
        }
        executeExpr(segment, null, remainingTopSegments, ops, log);
        return !ops.isResolutionPaused();
    }

    private static String normalizeMythosSegment(String segment) {
        if (segment == null) {
            return "";
        }
        String s = segment.trim();
        if (s.startsWith("main_investigator:")) {
            return "lead_investigator:" + s.substring("main_investigator:".length());
        }
        if (s.startsWith("main_investigator_gain_ally:")) {
            return "lead_investigator:grant_random_ally:" + s.substring("main_investigator_gain_ally:".length());
        }
        return s;
    }

    private void handleSelectSegment(
            String segment,
            GamePlayer agent,
            List<String> remainingTopSegments,
            MythosGameOps ops,
            List<String> log) {
        int open = segment.indexOf('(');
        int close = findMatchingParen(segment, open);
        if (open < 0 || close < 0) {
            return;
        }
        handleSelect(segment.substring(open + 1, close), agent, remainingTopSegments, ops, log);
        String tail = segment.substring(close + 1).trim();
        if (!tail.isEmpty() && tail.startsWith("if(")) {
            handleIf(tail, agent, remainingTopSegments, ops, log);
        }
    }

    private void executeExpr(
            String expr,
            GamePlayer agent,
            List<String> remainingTopSegments,
            MythosGameOps ops,
            List<String> log) {
        String s = expr.trim();
        if (s.isEmpty()) {
            return;
        }
        if (s.startsWith("(") && s.endsWith(")")) {
            int close = findMatchingParen(s, 0);
            if (close == s.length() - 1) {
                executeExpr(s.substring(1, close), agent, remainingTopSegments, ops, log);
                return;
            }
        }
        if (s.startsWith("optional(") && s.endsWith(")")) {
            String inner = s.substring("optional(".length(), s.length() - 1).trim();
            if (agent != null && ops.requestOptional(agent, inner, remainingTopSegments)) {
                return;
            }
            log.add("optional:declined");
            return;
        }
        if (s.startsWith("if(")) {
            handleIf(s, agent, remainingTopSegments, ops, log);
            return;
        }
        if (s.startsWith("select(") && s.endsWith(")")) {
            handleSelect(s.substring("select(".length(), s.length() - 1), agent, remainingTopSegments, ops, log);
            return;
        }
        if (s.startsWith("test_die:")) {
            handleTestDie(s.substring("test_die:".length()).trim(), agent, remainingTopSegments, ops, log);
            return;
        }
        for (String part : splitTopLevel(s, '&')) {
            executeAtom(part.trim(), agent, remainingTopSegments, ops, log);
            if (ops.isResolutionPaused()) {
                return;
            }
        }
    }

    private void handleIf(
            String expr,
            GamePlayer agent,
            List<String> remainingTopSegments,
            MythosGameOps ops,
            List<String> log) {
        int condOpen = expr.indexOf('(');
        int condClose = findMatchingParen(expr, condOpen);
        if (condClose < 0) {
            log.add("if:parse_error");
            return;
        }
        String condition = expr.substring(condOpen + 1, condClose).trim();
        String rest = expr.substring(condClose + 1).trim();
        boolean pass = evaluateCondition(condition, agent, ops);
        if (rest.startsWith("(")) {
            int thenClose = findMatchingParen(rest, 0);
            if (thenClose < 0) {
                log.add("if:parse_error");
                return;
            }
            String thenBranch = rest.substring(1, thenClose).trim();
            String afterThen = rest.substring(thenClose + 1).trim();
            if (pass) {
                executeExpr(thenBranch, agent, remainingTopSegments, ops, log);
            } else if (afterThen.startsWith("else(")) {
                int elseClose = findMatchingParen(afterThen, afterThen.indexOf('('));
                if (elseClose >= 0) {
                    executeExpr(
                            afterThen.substring(afterThen.indexOf('(') + 1, elseClose),
                            agent,
                            remainingTopSegments,
                            ops,
                            log);
                }
            }
        }
    }

    private void handleSelect(
            String optionsRaw,
            GamePlayer agent,
            List<String> remainingTopSegments,
            MythosGameOps ops,
            List<String> log) {
        List<String> options = splitTopLevel(optionsRaw, '|');
        List<String> viable = new ArrayList<>();
        for (String option : options) {
            String opt = option.trim();
            if (opt.isEmpty()) {
                continue;
            }
            if ("group_spend_half_IC_clues".equalsIgnoreCase(opt)) {
                if (ops.canGroupSpendHalfInvestigatorClues()) {
                    viable.add(opt);
                }
                continue;
            }
            if (isNoOpConditionDiscardSelect(opt, agent, ops)) {
                continue;
            }
            viable.add(opt);
        }
        if (!viable.isEmpty()) {
            boolean canApplySoleViableImmediately = viable.size() == 1 && (
                    "all_lose_health_sanity:2".equalsIgnoreCase(viable.get(0))
                            || "play_reckoning_twice_for_mythos".equalsIgnoreCase(viable.get(0)));
            GamePlayer chooser = agent != null ? agent : ops.leadInvestigator();
            if (chooser != null && !canApplySoleViableImmediately
                    && (viable.size() >= 2 || !"play_reckoning_twice_for_mythos".equalsIgnoreCase(viable.get(0)))
                    && ops.requestSelect(viable, chooser, remainingTopSegments)) {
                return;
            }
        }
        for (String opt : viable) {
            if ("group_spend_half_IC_clues".equalsIgnoreCase(opt)) {
                if (ops.tryGroupSpendHalfInvestigatorClues()) {
                    log.add("select:group_spend_half_IC_clues");
                    return;
                }
                continue;
            }
            GamePlayer executor = agent != null ? agent : ops.leadInvestigator();
            executeExpr(opt, executor, remainingTopSegments, ops, log);
            log.add("select:" + opt);
            return;
        }
    }

    private static boolean isNoOpConditionDiscardSelect(String opt, GamePlayer agent, MythosGameOps ops) {
        if (opt == null || opt.isBlank()) {
            return false;
        }
        String low = opt.trim().toLowerCase(Locale.ROOT);
        boolean isDiscardOpt = low.contains("discard_condition") || low.startsWith("discard:");
        if (!isDiscardOpt) {
            return false;
        }
        List<GamePlayer> candidates = new ArrayList<>();
        if (ops != null && ops.allInvestigators() != null && !ops.allInvestigators().isEmpty()) {
            candidates.addAll(ops.allInvestigators());
        } else if (agent != null) {
            candidates.add(agent);
        }
        if (candidates.isEmpty()) {
            return true;
        }
        String alias = low.startsWith("discard:") ? low.substring("discard:".length()).trim() : "";
        for (GamePlayer target : candidates) {
            if (target == null || target.getConditionIds() == null || target.getConditionIds().isEmpty()) {
                continue;
            }
            if (alias.isEmpty() || "any".equals(alias)) {
                return false;
            }
            for (String cid : target.getConditionIds()) {
                if (cid == null || cid.isBlank()) {
                    continue;
                }
                String c = cid.trim().toLowerCase(Locale.ROOT);
                if (c.equals(alias) || c.equals("condition22") && "bless".equals(alias)
                        || c.equals("condition23") && "bless".equals(alias)
                        || c.equals("condition24") && "bless".equals(alias)
                        || c.equals("condition16") && "cursed".equals(alias)
                        || c.equals("condition17") && "cursed".equals(alias)
                        || c.contains(alias)) {
                    return false;
                }
            }
        }
        return true;
    }

    private void handleTestDie(
            String tail,
            GamePlayer agent,
            List<String> remainingTopSegments,
            MythosGameOps ops,
            List<String> log) {
        if (agent == null || tail.isEmpty()) {
            return;
        }
        int ifIdx = tail.indexOf("if_");
        if (ifIdx < 0) {
            return;
        }
        String consequence = tail.substring(ifIdx).trim();
        if (!consequence.startsWith("if_") || !consequence.contains(":(")) {
            return;
        }
        int colon = consequence.indexOf(':');
        String range = consequence.substring(3, colon);
        int open = consequence.indexOf('(', colon);
        int close = findMatchingParen(consequence, open);
        if (close < 0) {
            return;
        }
        String inner = consequence.substring(open + 1, close);
        int roll = ops.rollDie();
        log.add("test_die:" + roll);
        if (matchesDieRange(roll, range)) {
            executeExpr(inner, agent, remainingTopSegments, ops, log);
        }
    }

    private boolean matchesDieRange(int roll, String range) {
        if (range.contains("_")) {
            String[] parts = range.split("_");
            if (parts.length == 2) {
                try {
                    int lo = Integer.parseInt(parts[0].trim());
                    int hi = Integer.parseInt(parts[1].trim());
                    return roll >= lo && roll <= hi;
                } catch (NumberFormatException ignored) {
                    return false;
                }
            }
        }
        return false;
    }

    private boolean evaluateCondition(String condition, GamePlayer agent, MythosGameOps ops) {
        if (condition == null || condition.isBlank()) {
            return false;
        }
        String c = condition.trim().toLowerCase(Locale.ROOT);
        if (c.startsWith("has_") && c.endsWith(")")) {
            c = c.substring(0, c.length() - 1);
        }
        if ("has_debt".equals(c)) {
            return agent != null && ops.hasConditionAlias(agent, "debt");
        }
        if ("has_ally_asset".equals(c)) {
            return agent != null && ops.hasAllyAsset(agent);
        }
        if ("has_no_rumors".equals(c)) {
            return ops.rumorCount() == 0;
        }
        if ("has_no_solved_mystery".equals(c)) {
            return !ops.hasSolvedMystery();
        }
        return false;
    }

    private void executeAtom(
            String atom,
            GamePlayer agent,
            List<String> remainingTopSegments,
            MythosGameOps ops,
            List<String> log) {
        if (atom.isEmpty()) {
            return;
        }
        String cmd;
        String arg = "";
        int colon = atom.indexOf(':');
        if (colon >= 0) {
            cmd = atom.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            arg = atom.substring(colon + 1).trim();
        } else {
            cmd = atom.trim().toLowerCase(Locale.ROOT);
        }

        switch (cmd) {
            case "all_investigators_lose_health_for_every_gate_omen" -> {
                int perGate = parseIntOr(arg, 1);
                int gates = ops.countGatesMatchingCurrentOmen();
                int loss = perGate * gates;
                if (loss > 0) {
                    for (GamePlayer inv : ops.allInvestigators()) {
                        if (inv != null) {
                            ops.loseHealth(inv, loss);
                        }
                    }
                    log.add("lose_health:all:" + loss + " (gates=" + gates + ")");
                }
            }
            case "if_no_gate_omen_advance_omen" -> {
                if (ops.countGatesMatchingCurrentOmen() == 0) {
                    ops.advanceOmenTrackOnly();
                    log.add("advance_omen:no_matching_gates");
                }
            }
            case "gain_dark_pact", "gain_debt", "gain_bless", "gain_cursed", "gain_madness", "gain_detained" -> {
                if (agent != null) {
                    String alias = cmd.substring("gain_".length());
                    ops.gainConditionAlias(agent, alias);
                    log.add(cmd + ":" + agent.getId());
                }
            }
            case "discard_rumor" -> {
                int n = parseIntOr(arg, 1);
                ops.discardRumors(n);
                log.add("discard_rumor:" + n);
            }
            case "rest_forbidden" -> {
                ops.setRestForbidden(true);
                log.add("rest_forbidden");
            }
            case "reserve_forbidden" -> {
                ops.setReserveForbidden(true);
                log.add("reserve_forbidden");
            }
            case "discard_all_reserve" -> {
                ops.discardAllReserve();
                log.add("discard_all_reserve");
            }
            case "play_reckoning_twice_for_monsters" -> {
                ops.playReckoningTwiceForMonsters(log);
                log.add("play_reckoning_twice_for_monsters");
            }
            case "if_no_reckoning_monsters_increase_doom" -> {
                if (!ops.hasReckoningMonsters()) {
                    int n = parseIntOr(arg, 1);
                    ops.increaseDoom(n);
                    log.add("increase_doom:no_reckoning_monsters:" + n);
                }
            }
            case "play_reckoning_twice_for_mythos" -> {
                ops.playReckoningTwiceForMythosProcesses(log);
                log.add("play_reckoning_twice_for_mythos");
            }
            case "if_no_reckoning_mythos_increase_doom" -> {
                if (!ops.hasReckoningMythosProcesses()) {
                    int n = parseIntOr(arg, 1);
                    ops.increaseDoom(n);
                    log.add("increase_doom:no_reckoning_mythos:" + n);
                }
            }
            case "play_reckoning_for_all_conditions" -> {
                ops.playReckoningForAllConditions(log);
                log.add("play_reckoning_for_all_conditions");
            }
            case "all_dice_is_1" -> {
                ops.setReckoningAllDiceAreOne(true);
                log.add("all_dice_is_1");
            }
            case "play_reckoning" -> {
                if (agent != null && !arg.isEmpty()) {
                    ops.playReckoningForConditionAlias(agent, arg);
                    log.add("play_reckoning:" + arg);
                } else {
                    ops.playReckoning(log);
                    log.add("play_reckoning");
                }
            }
            case "spawn_one_monster_in_each_location_with" -> {
                if ("cultist".equalsIgnoreCase(arg)) {
                    ops.spawnOneMonsterInEachLocationWithCultist();
                    log.add("spawn_one_monster_in_each_location_with:cultist");
                }
            }
            case "lose_health" -> {
                if (agent == null) {
                    return;
                }
                if ("discarded_monster_toughness".equalsIgnoreCase(arg)) {
                    BoardMonster pick = ops.headlessPickMonsterToDiscard();
                    if (pick != null) {
                        int tough = ops.boardMonsterToughness(pick.getInstanceId());
                        ops.discardBoardMonster(pick.getInstanceId());
                        ops.loseHealth(agent, tough);
                        log.add("lose_health:discarded_monster_toughness:" + tough);
                    }
                } else if ("items_count".equalsIgnoreCase(arg)) {
                    int n = ops.countInvestigatorAssets(agent);
                    if (n > 0) {
                        ops.loseHealth(agent, n);
                        log.add("lose_health:items_count:" + n);
                    }
                } else {
                    int n = resolveAmount(arg, ops, 1);
                    ops.loseHealth(agent, n);
                    log.add("lose_health:" + n);
                }
            }
            case "lose_sanity" -> {
                if (agent != null) {
                    int n = parseIntOr(arg, 1);
                    ops.loseSanity(agent, n);
                    log.add("lose_sanity:" + n);
                }
            }
            case "discard_ally" -> {
                if (agent != null) {
                    ops.discardOneAllyAsset(agent);
                    log.add("discard_ally:1");
                }
            }
            case "select_discard_monster" -> {
                if (agent != null && ops.requestPickMonsterForDiscard(agent, "lose_health:discarded_monster_toughness")) {
                    return;
                }
                BoardMonster pick = ops.headlessPickMonsterToDiscard();
                if (pick != null) {
                    int tough = ops.boardMonsterToughness(pick.getInstanceId());
                    ops.discardBoardMonster(pick.getInstanceId());
                    ops.loseHealth(agent, tough);
                    log.add("select_discard_monster:" + pick.getInstanceId());
                    log.add("lose_health:discarded_monster_toughness:" + tough);
                }
            }
            case "group_select_discard_gate" -> {
                if (ops.requestPickGate(agent != null ? agent : ops.leadInvestigator(), remainingTopSegments)) {
                    return;
                }
                String loc = ops.headlessPickGateLocationToDiscard();
                if (loc != null && !loc.isBlank()) {
                    ops.discardGateAt(loc);
                    log.add("group_select_discard_gate:" + loc);
                }
            }
            case "if_discarded_gate_omen_not_current" -> {
                if (ops.lastDiscardedGateOmenDiffersFromCurrent()) {
                    if (arg.startsWith("increase_doom:")) {
                        int n = parseIntOr(arg.substring("increase_doom:".length()), 1);
                        ops.increaseDoom(n);
                        log.add("if_discarded_gate_omen_not_current:increase_doom:" + n);
                    }
                }
            }
            case "increase_doom" -> {
                if ("discarded_gates_count".equalsIgnoreCase(arg)) {
                    int n = ops.lastDiscardedGateCount();
                    if (n > 0) {
                        ops.increaseDoom(n);
                        log.add("increase_doom:discarded_gates_count:" + n);
                    }
                } else if ("gates_match_omen_count".equalsIgnoreCase(arg)) {
                    ops.increaseDoomForGatesMatchingCurrentOmen();
                    log.add("increase_doom:gates_match_omen_count");
                } else {
                    int n = resolveAmount(arg, ops, 1);
                    ops.increaseDoom(n);
                    log.add("increase_doom:" + n);
                }
            }
            case "discard_all_gates_matching_current_omen" -> {
                int n = ops.discardAllGatesMatchingCurrentOmen();
                log.add("discard_all_gates_matching_current_omen:" + n);
            }
            case "lead_investigator_select_one" -> {
                if ("delayed".equalsIgnoreCase(arg)) {
                    GamePlayer lead = ops.leadInvestigator();
                    if (lead != null && ops.requestPickInvestigatorDelayed(lead)) {
                        return;
                    }
                    GamePlayer pick = ops.headlessPickInvestigatorForDelayed();
                    if (pick != null) {
                        ops.applyDelayed(pick);
                        log.add("delayed:" + pick.getId());
                    }
                }
            }
            case "devoured_investigator" -> {
                // GAP-DEVOURED (closed): «Вы сожраны» — сыщик выбывает из игры навсегда.
                if (agent != null) {
                    ops.devourInvestigator(agent);
                    log.add("devoured_investigator:" + agent.getId());
                }
            }
            case "discard_defeated_investigators_possessions" -> {
                ops.discardDefeatedInvestigatorsPossessions();
                log.add("discard_defeated_investigators_possessions");
            }
            case "remove_defeated_investigators_from_play" -> {
                ops.removeDefeatedInvestigatorsFromPlay();
                log.add("remove_defeated_investigators_from_play");
            }
            case "gain_artifact" -> {
                if (agent != null) {
                    ops.grantArtifactFromDeck(agent);
                    log.add("gain_artifact:" + agent.getId());
                }
            }
            case "test" -> {
                if (agent != null && "influence".equalsIgnoreCase(arg.split(":")[0])) {
                    String[] parts = arg.split(":");
                    if (parts.length >= 3 && "gain_clues".equalsIgnoreCase(parts[1])) {
                        int successes = ops.runInfluenceTest(agent);
                        ops.grantClues(agent, successes);
                        log.add("test:influence:gain_clues:" + successes);
                    } else if (parts.length >= 2 && "onfailure".equalsIgnoreCase(parts[1])) {
                        int successes = ops.runInfluenceTest(agent);
                        log.add("test:influence:successes=" + successes);
                        if (successes == 0 && parts.length > 2) {
                            executeExpr(parts[2], agent, remainingTopSegments, ops, log);
                        }
                    }
                }
            }
            case "spawn_monsters", "spawn_monsters_2" -> {
                int count = "spawn_monsters_2".equals(cmd) ? 2 : resolveAmount(arg, ops, 1);
                if ("exp_location".equalsIgnoreCase(arg)) {
                    ops.spawnMonstersOnExpedition(count);
                    log.add("spawn_monsters:" + count + ":exp_location");
                }
            }
            case "spawn" -> {
                String[] parts = arg.split(":", 2);
                if (parts.length == 2) {
                    ops.spawnEpicMonster(parts[0], parts[1]);
                    log.add("spawn:" + parts[0] + ":" + parts[1]);
                }
            }
            case "recover_all_monsters" -> {
                ops.recoverAllMonsters();
                log.add("recover_all_monsters");
            }
            case "each_investigator_play_battle_contact" -> {
                ops.eachInvestigatorBattleMonstersOnSpace(log);
                log.add("each_investigator_play_battle_contact");
            }
            case "all_lose_health" -> {
                int n = resolveAmount(arg, ops, 1);
                ops.allInvestigatorsLoseHealth(n);
                log.add("all_lose_health:" + n);
            }
            case "all_lose_sanity" -> {
                int n = resolveAmount(arg, ops, 1);
                ops.allInvestigatorsLoseSanity(n);
                log.add("all_lose_sanity:" + n);
            }
            case "all_lose_health_sanity" -> {
                int n = resolveAmount(arg, ops, 2);
                ops.allInvestigatorsLoseHealthAndSanity(n);
                log.add("all_lose_health_sanity:" + n);
            }
            case "discard_clue" -> {
                int n = resolveAmount(arg, ops, 1);
                if (agent != null) {
                    ops.discardInvestigatorClues(agent, n);
                    log.add("discard_clue:" + n);
                }
            }
            case "recede_omen" -> {
                ops.recedeOmenTrackOnly();
                log.add("recede_omen");
            }
            case "play_rumor" -> {
                if ("random".equalsIgnoreCase(arg)) {
                    ops.playRandomRumor();
                    log.add("play_rumor:random");
                }
            }
            case "discard_solved_mystery" -> {
                ops.shuffleSolvedMysteryBack();
                log.add("discard_solved_mystery");
            }
            case "spend_clues" -> {
                if ("half_ic_count".equalsIgnoreCase(arg)) {
                    int need = (ops.investigatorCount() + 1) / 2;
                    if (ops.spendGroupClues(need)) {
                        log.add("spend_clues:half_ic_count:" + need);
                    }
                }
            }
            case "set_omen" -> {
                if (ops.requestOmenChoiceForLead(remainingTopSegments)) {
                    return;
                }
                ops.leadInvestigatorSetOmen();
                log.add("set_omen");
            }
            case "grant_random_ally" -> {
                ops.grantRandomAllyToLead();
                log.add("grant_random_ally");
            }
            case "gain_clue" -> {
                if (agent != null) {
                    ops.grantClue(agent);
                    log.add("gain_clue:" + agent.getId());
                }
            }
            case "gain_asset" -> {
                if (agent != null) {
                    ops.grantRandomAsset(agent);
                    log.add("gain_asset:" + agent.getId());
                }
            }
            case "gain_spell" -> {
                if (agent != null) {
                    ops.grantRandomSpell(agent);
                    log.add("gain_spell:" + agent.getId());
                }
            }
            case "discard_condition" -> {
                if (agent != null) {
                    ops.discardConditionByAlias(agent, arg.isBlank() ? "any" : arg);
                    log.add("discard_condition:" + arg);
                }
            }
            case "discard" -> {
                if (agent != null && !arg.isBlank()) {
                    ops.discardConditionByAlias(agent, arg);
                    log.add("discard:" + arg);
                }
            }
            case "discard_any_assets" -> {
                if (agent != null) {
                    ops.discardAnyAssets(agent);
                    log.add("discard_any_assets:" + agent.getId());
                }
            }
            case "discard_weapon" -> {
                if (agent != null) {
                    ops.discardInvestigatorWeapon(agent);
                    log.add("discard_weapon:" + agent.getId());
                }
            }
            case "recover_health" -> {
                if (agent != null) {
                    int n = resolveAmount(arg, ops, 2);
                    ops.healInvestigator(agent, n);
                    log.add("recover_health:" + n);
                }
            }
            case "recover_sanity" -> {
                if (agent != null) {
                    int n = resolveAmount(arg, ops, 2);
                    ops.recoverSanity(agent, n);
                    log.add("recover_sanity:" + n);
                }
            }
            case "delayed" -> {
                if (agent != null) {
                    ops.applyDelayed(agent);
                    log.add("delayed:" + agent.getId());
                }
            }
            case "move_to" -> {
                if (agent != null && !arg.isBlank()) {
                    ops.moveInvestigatorTo(agent, arg);
                    log.add("move_to:" + arg);
                }
            }
            case "monster_ambush" -> {
                if (agent != null) {
                    ops.monsterAmbush(agent);
                    log.add("monster_ambush:" + agent.getId());
                }
            }
            case "discard_any_monster_from_current_location" -> {
                if (agent != null) {
                    ops.discardMonsterFromInvestigatorLocation(agent);
                    log.add("discard_any_monster_from_current_location:" + agent.getId());
                }
            }
            case "remove_all_current_exp_contacts" -> {
                ops.removeExpeditionContacts();
                log.add("remove_all_current_exp_contacts");
            }
            case "main_investigator_gain" -> {
                GamePlayer lead = ops.leadInvestigator();
                if (lead != null && "dark_pact".equalsIgnoreCase(arg)) {
                    ops.gainConditionAlias(lead, "dark_pact");
                    log.add("main_investigator_gain:dark_pact");
                }
            }
            case "lose_health_sanity" -> {
                if (agent != null) {
                    int n = resolveAmount(arg, ops, 2);
                    ops.loseHealth(agent, n);
                    ops.loseSanity(agent, n);
                    log.add("lose_health_sanity:" + n);
                }
            }
            default -> log.add("text:unsupported:" + cmd);
        }
    }

    public static List<String> splitTopLevel(String raw, char separator) {
        List<String> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        int depth = 0;
        int start = 0;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth = Math.max(0, depth - 1);
            } else if (c == separator && depth == 0) {
                out.add(raw.substring(start, i));
                start = i + 1;
            }
        }
        out.add(raw.substring(start));
        return out;
    }

    static int findMatchingParen(String s, int openIndex) {
        if (s == null || openIndex < 0 || openIndex >= s.length() || s.charAt(openIndex) != '(') {
            return -1;
        }
        int depth = 0;
        for (int i = openIndex; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static int resolveAmount(String raw, MythosGameOps ops, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return ops != null ? ops.parseDynamicCount(raw.trim()) : fallback;
        }
    }

    private static int parseIntOr(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
