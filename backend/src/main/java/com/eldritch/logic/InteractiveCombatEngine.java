package com.eldritch.logic;

import com.eldritch.game.Monster;
import com.eldritch.game.MonsterService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * State machine for interactive monster combat encounters during Encounter Phase,
 * following {@code Spec/0_EH_rules.txt} (стр. 14–15) and {@code Spec/flash-reference.txt} (L177–222).
 */
public final class InteractiveCombatEngine {

    public static final String PREFIX_FIGHT_MONSTER = "FIGHT_MONSTER:";
    public static final String OPT_CONTINUE_WILL = "COMBAT_CONTINUE_WILL";
    public static final String OPT_CONTINUE_STRENGTH = "COMBAT_CONTINUE_STRENGTH";
    public static final String PREFIX_REROLL_WILL_CLUE = "COMBAT_REROLL_WILL_CLUE:";
    public static final String PREFIX_REROLL_WILL_FOCUS = "COMBAT_REROLL_WILL_FOCUS:";
    public static final String PREFIX_REROLL_STRENGTH_CLUE = "COMBAT_REROLL_STRENGTH_CLUE:";
    public static final String PREFIX_REROLL_STRENGTH_FOCUS = "COMBAT_REROLL_STRENGTH_FOCUS:";

    public enum Step {
        CHOOSE_MONSTER,
        WILL_REROLL,
        STRENGTH_REROLL
    }

    /** Active pending combat state for one investigator during Encounter Phase. */
    public static final class PendingCombatState {
        private final String agentId;
        private Step step;
        private String targetMonsterInstanceId;
        private List<Integer> currentRolls = new ArrayList<>();
        private int currentSuccesses;
        private int currentDicePool;
        private int rerollsThisCheck;
        private boolean willCheckFailed;

        public PendingCombatState(String agentId, Step step) {
            this.agentId = agentId;
            this.step = step;
        }

        public String getAgentId() {
            return agentId;
        }

        public Step getStep() {
            return step;
        }

        public void setStep(Step step) {
            this.step = step;
        }

        public String getTargetMonsterInstanceId() {
            return targetMonsterInstanceId;
        }

        public void setTargetMonsterInstanceId(String targetMonsterInstanceId) {
            this.targetMonsterInstanceId = targetMonsterInstanceId;
        }

        public List<Integer> getCurrentRolls() {
            return currentRolls;
        }

        public void setCurrentRolls(List<Integer> currentRolls) {
            this.currentRolls = new ArrayList<>(currentRolls != null ? currentRolls : List.of());
        }

        public int getCurrentSuccesses() {
            return currentSuccesses;
        }

        public void setCurrentSuccesses(int currentSuccesses) {
            this.currentSuccesses = currentSuccesses;
        }

        public int getCurrentDicePool() {
            return currentDicePool;
        }

        public void setCurrentDicePool(int currentDicePool) {
            this.currentDicePool = currentDicePool;
        }

        public int getRerollsThisCheck() {
            return rerollsThisCheck;
        }

        public void resetRerolls() {
            this.rerollsThisCheck = 0;
        }

        public void incrementRerolls() {
            this.rerollsThisCheck++;
        }

        public boolean isWillCheckFailed() {
            return willCheckFailed;
        }

        public void setWillCheckFailed(boolean willCheckFailed) {
            this.willCheckFailed = willCheckFailed;
        }
    }

    public record WeaponCombatBonuses(int bestWillBonus, int bestStrengthBonus, boolean reducesMonsterDamageBy1) {
        public static final WeaponCombatBonuses NONE = new WeaponCombatBonuses(0, 0, false);
    }

    private InteractiveCombatEngine() {
    }

    /**
     * Computes single-best weapon/combat bonuses from an investigator's held assets and artifacts
     * per {@code Spec/flash-reference.txt} L214–222: only the highest single weapon bonus applies
     * to each combat test, while distinct non-weapon effects (e.g. Fishing Net -1 monster damage)
     * stack.
     */
    public static WeaponCombatBonuses computeCombatBonuses(List<String> cardIds) {
        if (cardIds == null || cardIds.isEmpty()) {
            return WeaponCombatBonuses.NONE;
        }
        int bestWill = 0;
        int bestStr = 0;
        boolean reducesDamage = false;
        for (String raw : cardIds) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String id = raw.trim().toLowerCase(Locale.ROOT);
            switch (id) {
                case "asset29" -> bestWill = Math.max(bestWill, 2); // holy_cross
                case "asset31" -> { // spirit_dagger: will+1 and strength+2
                    bestWill = Math.max(bestWill, 1);
                    bestStr = Math.max(bestStr, 2);
                }
                case "asset35" -> bestWill = Math.max(bestWill, 1); // protective_amulet
                case "asset24" -> bestStr = Math.max(bestStr, 4);  // double_barreled_shotgun
                case "asset25" -> bestStr = Math.max(bestStr, 2);  // axe
                case "asset26" -> bestStr = Math.max(bestStr, 1);  // bull_whip
                case "asset30" -> bestStr = Math.max(bestStr, 5);  // carabine_rifle
                case "asset32" -> bestStr = Math.max(bestStr, 1);  // .18_derringer
                case "asset33", "asset38" -> { // kerosene / holy_water (+5 then discard)
                    bestWill = Math.max(bestWill, 5);
                    bestStr = Math.max(bestStr, 5);
                }
                case "asset36" -> bestStr = Math.max(bestStr, 3);  // .45_automatic
                case "asset37" -> bestStr = Math.max(bestStr, 2);  // .38_revolver
                case "asset02" -> reducesDamage = true;           // fishing_net
                // Artifacts
                case "artifact10" -> { // sword_of_saint_jerome: will+2, strength+5
                    bestWill = Math.max(bestWill, 2);
                    bestStr = Math.max(bestStr, 5);
                }
                case "artifact11" -> bestStr = Math.max(bestStr, 6); // lightning_gun
                default -> { }
            }
        }
        return new WeaponCombatBonuses(bestWill, bestStr, reducesDamage);
    }

    public static boolean forbidsClueRerolls(Monster monster) {
        if (monster == null || monster.getSpecial() == null) {
            return false;
        }
        return monster.getSpecial().toLowerCase(Locale.ROOT).contains("restricted_rethrow_for_clue");
    }

    public static boolean skipsStrengthOnWillFailure(Monster monster) {
        if (monster == null || monster.getSpecial() == null) {
            return false;
        }
        String sp = monster.getSpecial().toLowerCase(Locale.ROOT);
        return sp.contains("if_test_fail_will_then_dont_test_strength")
                || sp.contains("if_will_test_fail_dont_test_strength");
    }

    public static boolean isMonsterEpic(Monster monster) {
        if (monster == null) {
            return false;
        }
        return monster.getName() != null && monster.getName().toLowerCase(Locale.ROOT).startsWith("epic_");
    }

    public static boolean isInvulnerable(Monster monster, int mysteriesSolved) {
        if (monster == null || monster.getSpecial() == null) {
            return false;
        }
        if (monster.getSpecial().toLowerCase(Locale.ROOT).contains("invulnerable_until_mysteries_solved_3")) {
            return mysteriesSolved < 3;
        }
        return false;
    }

    public static String fightOptionId(BoardMonster bm) {
        return PREFIX_FIGHT_MONSTER + bm.getInstanceId();
    }

    public static String parseFightOptionId(String choice) {
        if (choice == null || !choice.regionMatches(true, 0, PREFIX_FIGHT_MONSTER, 0, PREFIX_FIGHT_MONSTER.length())) {
            return null;
        }
        String id = choice.substring(PREFIX_FIGHT_MONSTER.length()).trim();
        return id.isEmpty() ? null : id;
    }

    public static int parseRerollDieIndex(String choice, String prefix) {
        if (choice == null || prefix == null || !choice.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return -1;
        }
        try {
            return Integer.parseInt(choice.substring(prefix.length()).trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static List<String> buildWillRerollOptions(PendingCombatState state,
                                                      Monster monster,
                                                      int cluesInHand,
                                                      int focusTokens) {
        List<String> opts = new ArrayList<>();
        opts.add(OPT_CONTINUE_WILL);
        boolean allowClue = !forbidsClueRerolls(monster);
        int maxRerolls = 2;
        if (state.getRerollsThisCheck() < maxRerolls) {
            List<Integer> rolls = state.getCurrentRolls();
            for (int i = 0; i < rolls.size(); i++) {
                if (rolls.get(i) < 6) {
                    if (allowClue && cluesInHand > 0) {
                        opts.add(PREFIX_REROLL_WILL_CLUE + i);
                    } else if (focusTokens > 0) {
                        opts.add(PREFIX_REROLL_WILL_FOCUS + i);
                    }
                }
            }
        }
        return opts;
    }

    public static List<String> buildStrengthRerollOptions(PendingCombatState state,
                                                          Monster monster,
                                                          int cluesInHand,
                                                          int focusTokens) {
        List<String> opts = new ArrayList<>();
        opts.add(OPT_CONTINUE_STRENGTH);
        boolean allowClue = !forbidsClueRerolls(monster);
        int maxRerolls = 2;
        if (state.getRerollsThisCheck() < maxRerolls) {
            List<Integer> rolls = state.getCurrentRolls();
            for (int i = 0; i < rolls.size(); i++) {
                if (rolls.get(i) < 6) {
                    if (allowClue && cluesInHand > 0) {
                        opts.add(PREFIX_REROLL_STRENGTH_CLUE + i);
                    } else if (focusTokens > 0) {
                        opts.add(PREFIX_REROLL_STRENGTH_FOCUS + i);
                    }
                }
            }
        }
        return opts;
    }

    public static List<String> eligibleMonstersAt(List<BoardMonster> boardMonsters, String locationId) {
        if (boardMonsters == null || locationId == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (BoardMonster bm : boardMonsters) {
            if (bm != null && !bm.isDefeated() && locationId.equals(bm.getLocationId())) {
                out.add(bm.getInstanceId());
            }
        }
        return Collections.unmodifiableList(out);
    }
}
