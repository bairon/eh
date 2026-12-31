package com.eldritch.game;

import com.eldritch.logic.BoardMonster;
import com.eldritch.logic.EhState;
import com.eldritch.logic.player.GamePlayer;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Executes reckoning text from monsters, conditions, and in-play Process mythos cards.
 */
@Service
public class ReckoningExecutor {

    public void executeMonsterReckoning(
            BoardMonster monster,
            String rawText,
            ReckoningGameOps ops,
            List<String> log) {
        if (monster == null || rawText == null || rawText.isBlank() || ops == null || log == null) {
            return;
        }
        for (String part : MythosTextExecutor.splitTopLevel(rawText.trim(), '&')) {
            executeMonsterPart(monster, part.trim(), ops, log);
        }
    }

    public void executeConditionReckoning(
            GamePlayer agent,
            Condition condition,
            ReckoningGameOps ops,
            List<String> log) {
        if (agent == null || condition == null || ops == null || log == null) {
            return;
        }
        String id = condition.getId();
        if (isNonBlank(condition.getReckoningchoice())) {
            String first = firstChoice(condition.getReckoningchoice());
            executeConditionTokens(agent, first, ops, log);
            log.add("reckoning:condition:" + id + ":choice:" + first);
        } else if (isNonBlank(condition.getReckoningtest())) {
            int successes = evaluateConditionReckoningTest(agent, condition.getId(), condition.getReckoningtest().trim(), ops, log);
            log.add("reckoning:condition:" + id + ":test:" + condition.getReckoningtest() + ":successes=" + successes);
            if (successes > 0) {
                if (isNonBlank(condition.getReckoningsuccess())) {
                    executeConditionTokens(agent, condition.getReckoningsuccess(), ops, log);
                }
            } else if (isNonBlank(condition.getReckoningfailure())) {
                executeConditionTokens(agent, condition.getReckoningfailure(), ops, log);
            }
        }
        applyConditionFinal(agent, condition, ops, log);
    }

    /**
     * Evaluates a condition reckoning test: direct die-range tests ({@code die_2_3_4_5_6},
     * {@code die_3_4_5_6}, {@code die_4_5_6}, {@code die_5_6}), detained choice ({@code spend_clue|will-1}),
     * or standard skill checks ({@code will}, {@code strength}, {@code will-1}, etc.).
     */
    private int evaluateConditionReckoningTest(GamePlayer agent, String conditionId, String testRaw, ReckoningGameOps ops, List<String> log) {
        if (testRaw == null || testRaw.isBlank() || ops == null) {
            return 0;
        }
        String normalized = testRaw.trim().toLowerCase(Locale.ROOT);
        // Detained conditions (condition26-28): spend_clue|will-1 / spend_clue|strength-1 / spend_clue|influence-1
        if (normalized.contains("|") && normalized.startsWith("spend_clue")) {
            String second = firstChoice(normalized.substring(normalized.indexOf('|') + 1));
            if (agent != null && agent.getClues() != null && !agent.getClues().isEmpty()) {
                String spentId = agent.getClues().remove(agent.getClues().size() - 1);
                if (log != null && spentId != null && !spentId.isBlank() && conditionId != null && !conditionId.isBlank()) {
                    log.add("reckoning:condition:" + conditionId + ":spent_clue:" + spentId);
                }
                return 1;
            }
            return evaluateSingleReckoningTest(agent, second, ops);
        }
        return evaluateSingleReckoningTest(agent, normalized, ops);
    }

    private static void logClueSpentInReckoning(String agentId, String clueId) {
        // Side-effect performed on agent.getClues(); clue spent avoids the detained reckoning test.
    }

    private int evaluateSingleReckoningTest(GamePlayer agent, String testToken, ReckoningGameOps ops) {
        if (testToken == null || testToken.isBlank()) {
            return 0;
        }
        String t = testToken.trim().toLowerCase(Locale.ROOT);
        if (t.startsWith("die_")) {
            List<Integer> allowedFaces = parseDieFaces(t.substring("die_".length()));
            int roll = ops.forceAllDiceOnes() ? 1 : ops.rollDie();
            return allowedFaces.contains(roll) ? 1 : 0;
        }
        // Handle optional modifier like "will-1", "strength-1", "influence-1"
        int modifier = 0;
        String skill = t;
        int plusIdx = t.indexOf('+');
        int minusIdx = t.indexOf('-');
        int modIdx = (plusIdx > 0) ? plusIdx : minusIdx;
        if (modIdx > 0) {
            skill = t.substring(0, modIdx).trim();
            try {
                modifier = Integer.parseInt(t.substring(modIdx).trim());
            } catch (NumberFormatException ignored) {
                modifier = 0;
            }
        }
        int rawSuccesses = ops.runSkillTest(agent, skill);
        if (modifier < 0) {
            // Skill check with -1 modifier: penalty reduces successes by at most 1 if rolled via simple ops
            return Math.max(0, rawSuccesses + modifier);
        }
        return Math.max(0, rawSuccesses);
    }

    private static List<Integer> parseDieFaces(String raw) {
        List<Integer> faces = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return faces;
        }
        for (String part : raw.split("_")) {
            try {
                int v = Integer.parseInt(part.trim());
                if (v >= 1 && v <= 6) {
                    faces.add(v);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return faces;
    }
    /**
     * Reckoning step «имущество» — Spec/0_EH_rules.txt L873–874 requires the order
     * monsters → Ancient One sheet → Process mythos → <b>assets</b> → conditions.
     *
     * <p>Assets in {@code assets.properties} currently carry no {@code reckoning=} field, so no card
     * text is resolved here yet; the step is invoked to keep the rule's order intact and logs whether
     * any asset text was actually found. Once assets gain a {@code reckoning=} field, resolve it in
     * {@link #executeAssetReckoningText} instead of changing the call order again.
     */
    public void executeAssetReckoning(GamePlayer agent, List<String> assetIds, ReckoningGameOps ops, List<String> log) {
        if (agent == null || assetIds == null || assetIds.isEmpty() || ops == null || log == null) {
            return;
        }
        for (String assetId : assetIds) {
            String text = executeAssetReckoningText(assetId);
            if (text == null || text.isBlank()) {
                continue;
            }
            for (String part : MythosTextExecutor.splitTopLevel(text.trim(), '&')) {
                executeConditionToken(agent, part.trim(), ops, log);
            }
            log.add("reckoning:asset:" + assetId);
        }
    }

    /**
     * Reckoning text of an asset card. Returns {@code null} while {@code assets.properties} has no
     * {@code *.reckoning=} field — the «имущество» step then legitimately resolves nothing.
     */
    private String executeAssetReckoningText(String assetId) {
        return null;
    }



    public void executeAncientOneReckoning(String rawText, ReckoningGameOps ops, List<String> log) {
        if (rawText == null || rawText.isBlank() || ops == null || log == null) {
            return;
        }
        for (String part : MythosTextExecutor.splitTopLevel(rawText.trim(), '&')) {
            String token = part.trim();
            if (token.isEmpty()) {
                continue;
            }
            if ("advance_omen".equalsIgnoreCase(token)) {
                ops.advanceOmenTrackOnly();
                log.add("reckoning:ancient_one:advance_omen");
                continue;
            }
            if (token.startsWith("increase_doom:")) {
                int n = parseTrailingInt(token.substring("increase_doom:".length()), 1);
                ops.increaseDoom(n);
                log.add("reckoning:ancient_one:increase_doom:" + n);
                continue;
            }
            if (token.startsWith("all_investigators_lose_sanity:")) {
                int n = parseTrailingInt(token.substring("all_investigators_lose_sanity:".length()), 1);
                ops.allInvestigatorsLoseSanity(n);
                log.add("reckoning:ancient_one:lose_sanity:" + n);
                continue;
            }
            if (token.startsWith("all_investigators_lose_health:")) {
                int n = parseTrailingInt(token.substring("all_investigators_lose_health:".length()), 1);
                ops.allInvestigatorsLoseHealth(n);
                log.add("reckoning:ancient_one:lose_health:" + n);
                continue;
            }
            log.add("reckoning:ancient_one:unsupported:" + token);
        }
    }

    public void executeProcessReckoning(
            EhState.ActiveMythosProcess process,
            String rawText,
            ReckoningGameOps ops,
            List<String> log) {
        if (process == null || rawText == null || rawText.isBlank() || ops == null || log == null) {
            return;
        }
        boolean discardProcess = false;
        for (String part : MythosTextExecutor.splitTopLevel(rawText.trim(), '&')) {
            String token = part.trim();
            if (token.isEmpty()) {
                continue;
            }
            if ("discard".equalsIgnoreCase(token)) {
                discardProcess = true;
                continue;
            }
            if ("advance_omen".equalsIgnoreCase(token)) {
                ops.advanceOmenTrackOnly();
                log.add("reckoning:process:advance_omen");
                continue;
            }
            if ("discard_elder_token".equalsIgnoreCase(token)) {
                ops.discardElderTokenFromProcess(process, 1);
                log.add("reckoning:process:discard_elder_token");
                continue;
            }
            if (token.startsWith("discard_elder_token:")) {
                String arg = token.substring("discard_elder_token:".length()).trim();
                int count = "half_gates_count".equalsIgnoreCase(arg)
                        ? Math.max(1, (ops.countGatesOnBoard() + 1) / 2)
                        : parseTrailingInt(arg, 1);
                ops.discardElderTokenFromProcess(process, count);
                log.add("reckoning:process:discard_elder_token:" + count);
                continue;
            }
            if ("discard_elder_token_for_every_madness".equalsIgnoreCase(token)) {
                ops.discardElderTokenForEveryMadnessOnLead(process);
                log.add("reckoning:process:discard_elder_token_for_every_madness");
                continue;
            }
            if ("lead_gain:madness".equalsIgnoreCase(token)) {
                GamePlayer lead = ops.leadInvestigator();
                if (lead != null) {
                    ops.gainConditionAlias(lead, "madness");
                    log.add("reckoning:process:lead_gain:madness");
                }
                continue;
            }
            if ("spawn_monster".equalsIgnoreCase(token)) {
                ops.spawnMonsterOnRumorLocation(process);
                log.add("reckoning:process:spawn_monster");
                continue;
            }
            if (token.startsWith("if_monsters_count_4_set_doom_0_then_discard")) {
                if (ops.countBoardMonsters() >= 4) {
                    ops.setDoomToZero();
                    discardProcess = true;
                    log.add("reckoning:process:monsters_4_doom_max:" + process.getMythosCardId());
                }
                continue;
            }
            if ("add_health_token_then_all_lose_health:health_tokens".equalsIgnoreCase(token)) {
                ops.addHealthTokenToProcess(process);
                int dmg = ops.healthTokensOnProcess(process);
                if (dmg > 0) {
                    ops.allInvestigatorsLoseHealth(dmg);
                }
                log.add("reckoning:process:health_tokens:" + dmg);
                continue;
            }
            if ("expedition_black_mark".equalsIgnoreCase(token)) {
                ops.markExpeditionBlack();
                log.add("reckoning:process:expedition_black_mark");
                continue;
            }
            if ("lost_if_no_expedition".equalsIgnoreCase(token)) {
                ops.loseGameIfNoExpedition();
                log.add("reckoning:process:lost_if_no_expedition");
                continue;
            }
            if ("lost".equalsIgnoreCase(token)) {
                ops.investigatorsLose("Mythos process failed");
                log.add("reckoning:process:lost");
                continue;
            }
            if ("increase_doom:gates_count".equalsIgnoreCase(token)) {
                int gates = ops.countGatesOnBoard();
                if (gates > 0) {
                    ops.increaseDoom(gates);
                }
                log.add("reckoning:process:increase_doom:gates_count:" + gates);
                continue;
            }
            if ("discard_assets_with_elder_token_price".equalsIgnoreCase(token)) {
                ops.discardAssetsWithElderTokenPrice();
                log.add("reckoning:process:discard_assets_with_elder_token_price");
                continue;
            }
            if ("all_investigators_discard_all_clues".equalsIgnoreCase(token)) {
                ops.allInvestigatorsDiscardAllClues();
                log.add("reckoning:process:all_discard_clues");
                continue;
            }
            if ("map_discard_all_clues".equalsIgnoreCase(token)) {
                ops.discardAllCluesFromMap();
                log.add("reckoning:process:map_discard_clues");
                continue;
            }
            if ("all_investigators_delayed".equalsIgnoreCase(token)) {
                ops.allInvestigatorsDelayed();
                log.add("reckoning:process:all_delayed");
                continue;
            }
            if (token.startsWith("all_investigators_lose_health:")) {
                int n = parseTrailingInt(token.substring("all_investigators_lose_health:".length()), 1);
                ops.allInvestigatorsLoseHealth(n);
                log.add("reckoning:process:lose_health:" + n);
                continue;
            }
            if (token.startsWith("every_investigator_lose_sanity:")) {
                int n = parseTrailingInt(token.substring("every_investigator_lose_sanity:".length()), 1);
                ops.allInvestigatorsLoseSanity(n);
                log.add("reckoning:process:lose_sanity:" + n);
                continue;
            }
            if (token.startsWith("select(") && token.endsWith(")")) {
                handleProcessSelect(token, process, ops, log);
                continue;
            }
            if (token.startsWith("fill_reserve:")) {
                int count = parseTrailingInt(token.substring("fill_reserve:".length()), 4);
                ops.fillReserveFromDeck(count);
                log.add("reckoning:process:fill_reserve:" + count);
                continue;
            }
            if (token.startsWith("each_investigator_in_city:test:")) {
                executeEachInvestigatorInCityTest(token.substring("each_investigator_in_city:test:".length()), ops, log);
                continue;
            }
            log.add("reckoning:process:unsupported:" + token);
        }
        if (discardProcess) {
            ops.discardMythosProcess(process);
            log.add("reckoning:process:discard:" + process.getMythosCardId());
        }
    }

    private void handleProcessSelect(
            String token,
            EhState.ActiveMythosProcess process,
            ReckoningGameOps ops,
            List<String> log) {
        String inner = token.substring("select(".length(), token.length() - 1);
        List<String> options = MythosTextExecutor.splitTopLevel(inner, '|');
        for (String opt : options) {
            if ("group_spend_half_IC_clues".equalsIgnoreCase(opt.trim())) {
                if (ops.tryGroupSpendHalfInvestigatorClues()) {
                    log.add("reckoning:process:select:group_spend_half_IC_clues");
                    return;
                }
                continue;
            }
            if ("discard_elder_token".equalsIgnoreCase(opt.trim())) {
                ops.discardElderTokenFromProcess(process, 1);
                log.add("reckoning:process:select:discard_elder_token");
                return;
            }
        }
        if (!options.isEmpty()) {
            String fallback = options.get(options.size() - 1).trim();
            if ("discard_elder_token".equalsIgnoreCase(fallback)) {
                ops.discardElderTokenFromProcess(process, 1);
                log.add("reckoning:process:select:fallback:discard_elder_token");
            }
        }
    }

    private void executeEachInvestigatorInCityTest(String tail, ReckoningGameOps ops, List<String> log) {
        int failIdx = tail.indexOf(":onfailure:");
        if (failIdx < 0) {
            return;
        }
        String skill = tail.substring(0, failIdx).trim();
        String failureRaw = tail.substring(failIdx + ":onfailure:".length()).trim();
        if (failureRaw.startsWith("(") && failureRaw.endsWith(")")) {
            failureRaw = failureRaw.substring(1, failureRaw.length() - 1);
        }
        for (GamePlayer agent : ops.investigatorsInCity()) {
            if (agent == null) {
                continue;
            }
            int successes = ops.runSkillTest(agent, skill);
            log.add("reckoning:city_test:" + agent.getId() + ":" + skill + "=" + successes);
            if (successes == 0) {
                executeConditionTokens(agent, failureRaw, ops, log);
            }
        }
    }

    private void executeMonsterPart(BoardMonster monster, String token, ReckoningGameOps ops, List<String> log) {
        if (token.isEmpty()) {
            return;
        }
        if ("discard".equalsIgnoreCase(token)) {
            ops.removeBoardMonster(monster);
            log.add("reckoning:monster:discard:" + monster.getDefinitionId());
            return;
        }
        // "recover_health" restores the investigator's Health when it appears in mythos text; on a
        // monster it means the monster heals itself. Both spellings are accepted, and the explicit
        // monster_ prefix is preferred in monster decks so the subject is never in doubt.
        if ("monster_recover_health".equalsIgnoreCase(token) || "recover_health".equalsIgnoreCase(token)) {
            ops.healMonsterToFull(monster);
            log.add("reckoning:monster:recover_health:" + monster.getDefinitionId());
            return;
        }
        if ("move_to_nearest_location_with_clue_and_discard_clue".equalsIgnoreCase(token)) {
            String target = ops.nearestLocationWithClue(monster);
            if (target == null) {
                log.add("reckoning:monster:move_to_clue:no_clue_location");
                return;
            }
            ops.moveBoardMonster(monster, target);
            ops.discardClueAt(target);
            log.add("reckoning:monster:move_to_clue:"
                    + monster.getDefinitionId() + ":" + target);
            return;
        }
        // Cthylla (monster08): «Глубоководный нападает из засады на ближайшего сыщика» — a Deep One
        // is spawned on the monster's own location, from where it ambushes whoever is closest.
        if ("ambush_nearest:deepwater".equalsIgnoreCase(token)
                || "ambush_nearest:deep_one".equalsIgnoreCase(token)) {
            ops.spawnMonsterAt("monster13", monster);
            log.add("reckoning:monster:ambush_nearest:deepwater:"
                    + ops.monsterLocation(monster));
            return;
        }
        // Nug (monster22): «Выложите 1 улику в эту локацию» — a Clue is placed where the monster is.
        if ("place_clue_at_monster_location".equalsIgnoreCase(token)) {
            String here = ops.monsterLocation(monster);
            ops.placeClueAt(here);
            log.add("reckoning:monster:place_clue:" + here);
            return;
        }
        if (token.startsWith("spawn:")) {
            String epicKey = token.substring("spawn:".length()).trim();
            ops.spawnEpicMonsterAt(epicKey, ops.monsterLocation(monster));
            log.add("reckoning:monster:spawn:" + epicKey);
            return;
        }
        if (token.startsWith("test_die_1_2_")) {
            executeTestDie12Monster(monster, token.substring("test_die_1_2_".length()), ops, log);
            return;
        }
        if ("test_die_le_investigators_count_then_open_gate".equalsIgnoreCase(token)) {
            executeTestDieLEInvestigatorsOpenGate(monster, ops, log);
            return;
        }
        if (token.startsWith("all_current_investigators_lose_sanity_")) {
            int n = parseTrailingInt(token.substring("all_current_investigators_lose_sanity_".length()), 1);
            for (GamePlayer agent : ops.investigatorsAtMonsterLocation(monster)) {
                ops.loseSanity(agent, n);
            }
            log.add("reckoning:monster:lose_sanity:" + n);
            return;
        }
        if (token.startsWith("all_current_investigators_lose_health_")) {
            int n = parseTrailingInt(token.substring("all_current_investigators_lose_health_".length()), 1);
            for (GamePlayer agent : ops.investigatorsAtMonsterLocation(monster)) {
                ops.loseHealth(agent, n);
            }
            log.add("reckoning:monster:lose_health:" + n);
            return;
        }
        if ("all_current_or_neighbour_investigators_lose_health_and_sanity_1".equals(token)) {
            String loc = ops.monsterLocation(monster);
            for (GamePlayer agent : ops.investigatorsAtOrAdjacentTo(loc)) {
                ops.loseHealth(agent, 1);
                ops.loseSanity(agent, 1);
            }
            log.add("reckoning:monster:lose_health_and_sanity:neighbour");
            return;
        }
        if (token.startsWith("every_investigator_having_cursed_lose_health:")) {
            int n = parseTrailingInt(token.substring("every_investigator_having_cursed_lose_health:".length()), 1);
            boolean anyCursed = false;
            for (GamePlayer agent : ops.allInvestigators()) {
                if (agent != null && ops.hasConditionAlias(agent, "cursed")) {
                    ops.loseHealth(agent, n);
                    anyCursed = true;
                }
            }
            if (anyCursed) {
                log.add("reckoning:monster:lose_health:cursed:" + n);
            }
            return;
        }
        log.add("reckoning:monster:unsupported:" + token);
    }

    private void executeTestDie12Monster(
            BoardMonster monster,
            String suffix,
            ReckoningGameOps ops,
            List<String> log) {
        int roll = ops.rollDie();
        log.add("reckoning:monster:test_die:" + roll);
        if (roll < 1 || roll > 2) {
            return;
        }
        if ("increase_doom_1".equals(suffix)) {
            ops.increaseDoom(1);
            log.add("reckoning:monster:increase_doom:1");
            return;
        }
        if ("test_die_1_2_nearest_investigator_move_closer_by_1".equals(suffix)
                || "nearest_investigator_move_closer_by_1".equals(suffix)) {
            ops.moveMonsterCloserToNearestInvestigator(monster);
            log.add("reckoning:monster:move_closer:" + (monster != null ? monster.getDefinitionId() : "?"));
            return;
        }
        if (suffix.startsWith("closest_investigator_gain:")) {
            String alias = suffix.substring("closest_investigator_gain:".length()).trim();
            GamePlayer target = ops.closestInvestigatorTo(ops.monsterLocation(monster));
            if (target != null) {
                ops.gainConditionAlias(target, alias);
                log.add("reckoning:monster:gain:" + alias + ":" + target.getId());
            }
            return;
        }
        log.add("reckoning:monster:test_die:unsupported:" + suffix);
    }

    /**
     * Dunwich Horror (monster15): «Бросьте 1 кубик. Если результат меньше или равен [число сыщиков],
     * откройте 1 врата» — the threshold is the investigator count, so this is a die test of its own
     * rather than the fixed 1–2 of {@link #executeTestDie12Monster}.
     */
    private void executeTestDieLEInvestigatorsOpenGate(
            BoardMonster monster,
            ReckoningGameOps ops,
            List<String> log) {
        int roll = ops.rollDie();
        int investigators = Math.max(1, ops.investigatorCount());
        log.add("reckoning:monster:test_die:" + roll);
        if (roll <= investigators) {
            ops.openGateAt(ops.monsterLocation(monster));
            log.add("reckoning:monster:open_gate:" + (monster != null ? monster.getDefinitionId() : "?"));
        }
    }

    private void executeConditionTokens(GamePlayer agent, String raw, ReckoningGameOps ops, List<String> log) {
        for (String part : MythosTextExecutor.splitTopLevel(raw, '&')) {
            executeConditionToken(agent, part.trim(), ops, log);
        }
    }

    public void executeConditionTokenPublic(GamePlayer agent, String token, ReckoningGameOps ops, List<String> log) {
        executeConditionToken(agent, token, ops, log);
    }

    public void executeConditionTokensPublic(GamePlayer agent, String raw, ReckoningGameOps ops, List<String> log) {
        executeConditionTokens(agent, raw, ops, log);
    }

    private void executeConditionToken(GamePlayer agent, String token, ReckoningGameOps ops, List<String> log) {
        if (token == null || token.isEmpty() || agent == null) {
            return;
        }
        if (token.contains("|")) {
            String first = firstChoice(token);
            // Guard against non-progress: a bare separator (or a leading '|') must not recurse forever.
            if (first.equals(token)) {
                return;
            }
            executeConditionToken(agent, first, ops, log);
            return;
        }
        if (token.isBlank() || "discard".equalsIgnoreCase(token)) {
            return;
        }
        if ("devoured".equalsIgnoreCase(token) || "devoured_investigator".equalsIgnoreCase(token)) {
            // condition21 (Тёмная сделка) reckoningfailure=devoured — сыщик сожран (Spec L52–63).
            ops.devourInvestigator(agent);
            log.add("reckoning:devoured:" + agent.getId());
            return;
        }
        if ("move_to_nearest_city".equalsIgnoreCase(token)) {
            ops.moveToNearestCity(agent);
            log.add("reckoning:move_to_nearest_city:" + agent.getId());
            return;
        }
        if ("discard_all_clues".equalsIgnoreCase(token)) {
            ops.discardAllClues(agent);
            log.add("reckoning:discard_all_clues:" + agent.getId());
            return;
        }
        if ("discard_items_2".equalsIgnoreCase(token)) {
            ops.discardItems(agent, 2);
            log.add("reckoning:discard_items:2:" + agent.getId());
            return;
        }
        if ("discard_one_item".equalsIgnoreCase(token)) {
            ops.discardItems(agent, 1);
            log.add("reckoning:discard_items:1:" + agent.getId());
            return;
        }
        if ("discard_all_items_but_one".equalsIgnoreCase(token)) {
            int toDiscard = Math.max(0, (agent.getAssets() != null ? agent.getAssets().size() : 0) - 1);
            ops.discardItems(agent, toDiscard);
            log.add("reckoning:discard_all_items_but_one:" + agent.getId());
            return;
        }
        if ("discard_any_monster".equalsIgnoreCase(token)) {
            ops.discardAnyMonster();
            log.add("reckoning:discard_any_monster");
            return;
        }
        if ("gain_health_sanity_2".equalsIgnoreCase(token)) {
            ops.healHealthAndSanity(agent, 2, 2);
            log.add("reckoning:gain_health_sanity_2:" + agent.getId());
            return;
        }
        if ("all_other_investigators_in_current_location_lose_health_2".equalsIgnoreCase(token)) {
            ops.otherInvestigatorsInLocationLoseHealth(agent, 2);
            log.add("reckoning:others_in_location_lose_health:2");
            return;
        }
        if ("select_investigator".equalsIgnoreCase(token) || "selected_investigator_devoured".equalsIgnoreCase(token)) {
            ops.devourSelectedInvestigator(agent);
            log.add("reckoning:selected_investigator_devoured");
            return;
        }
        if ("open_gate_for_every_spell".equalsIgnoreCase(token)) {
            ops.openGateForEverySpell(agent);
            log.add("reckoning:open_gate_for_every_spell:" + agent.getId());
            return;
        }
        if ("location_sea_devoured".equalsIgnoreCase(token)) {
            if (ops.isAgentAtSea(agent)) {
                ops.devourInvestigator(agent);
                log.add("reckoning:sea_devoured:" + agent.getId());
            }
            return;
        }
        if ("location_not_sea_lose_health_3_then_discard".equalsIgnoreCase(token)) {
            if (!ops.isAgentAtSea(agent)) {
                ops.loseHealth(agent, 3);
                ops.removeCondition(agent, "condition25");
                ops.removeCondition(agent, "cursed");
                log.add("reckoning:not_sea_lose_health_3_then_discard:" + agent.getId());
            }
            return;
        }
        if ("discard_asset_ally".equalsIgnoreCase(token)) {
            ops.discardOneAllyAsset(agent);
            log.add("reckoning:discard_asset_ally:" + agent.getId());
            return;
        }
        if ("delayed".equalsIgnoreCase(token)) {
            ops.applyDelayed(agent);
            log.add("reckoning:delayed:" + agent.getId());
            return;
        }
        if (token.startsWith("lose_sanity_")) {
            int n = parseTrailingInt(token.substring("lose_sanity_".length()), 1);
            ops.loseSanity(agent, n);
            log.add("reckoning:lose_sanity:" + n);
            return;
        }
        if (token.startsWith("lose_health_")) {
            int n = parseTrailingInt(token.substring("lose_health_".length()), 1);
            ops.loseHealth(agent, n);
            log.add("reckoning:lose_health:" + n);
            return;
        }
        if (token.startsWith("increase_doom_")) {
            int n = parseTrailingInt(token.substring("increase_doom_".length()), 1);
            ops.increaseDoom(n);
            log.add("reckoning:increase_doom:" + n);
            return;
        }
        if (token.startsWith("gain_")) {
            String alias = token.substring("gain_".length()).trim();
            ops.gainConditionAlias(agent, alias);
            log.add("reckoning:gain:" + alias);
        }
    }

    private void applyConditionFinal(
            GamePlayer agent,
            Condition condition,
            ReckoningGameOps ops,
            List<String> log) {
        String fin = condition.getReckoningfinal();
        if (!isNonBlank(fin)) {
            return;
        }
        String token = fin.trim().toLowerCase(Locale.ROOT);
        if ("discard".equals(token)) {
            ops.removeCondition(agent, condition.getId());
            log.add("reckoning:condition:final:discard:" + condition.getId());
        }
    }

    private static String firstChoice(String raw) {
        List<String> parts = MythosTextExecutor.splitTopLevel(raw, '|');
        return parts.isEmpty() ? raw : parts.get(0).trim();
    }

    private static int parseTrailingInt(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {
            return fallback;
        }
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static boolean isNonBlank(String value) {
        return value != null && !value.isBlank();
    }
}
