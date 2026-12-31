package com.eldritch.logic;

import com.eldritch.game.Mystery;

import java.util.Locale;

/**
 * Evaluates {@code mysteries.properties} DSL clauses ({@code onplay}, {@code when}, {@code solved},
 * {@code onfinal}) and supplies Ancient One awakening / Final Mystery metadata according to
 * {@code Spec/0_EH_rules.txt} (стр. 16 «Пробуждение Древнего», «Тайны», «Последняя тайна»)
 * and {@code Spec/flash-reference.txt} (L105–110, L1613–1656).
 */
public final class MysteryRuleEvaluator {

    public static final int FINAL_MYSTERY_GOAL = 3;
    public static final int AWAKENED_DOOM_COUNTDOWN = 3;

    private MysteryRuleEvaluator() {
    }

    /** Rounds half of investigator count UP ({@code Spec/flash-reference.txt} L105). */
    public static int halfInvestigatorCount(int investigatorCount) {
        return Math.max(1, (Math.max(1, investigatorCount) + 1) / 2);
    }

    /**
     * Evaluates whether {@code mystery}'s {@code solved=} clause is now satisfied at Mythos completion
     * or immediately on epic monster defeat.
     */
    public static boolean isMysterySolved(Mystery mystery, EhState state, int investigatorCount, boolean mythosJustCompleted) {
        if (mystery == null || mystery.getSolvedCondition() == null || mystery.getSolvedCondition().isBlank() || state == null) {
            return false;
        }
        String solved = mystery.getSolvedCondition().trim().toLowerCase(Locale.ROOT);
        boolean requiresMythos = solved.startsWith("when_mythos_completed:");
        if (requiresMythos && !mythosJustCompleted) {
            return false;
        }
        int halfIc = halfInvestigatorCount(investigatorCount);

        if (solved.contains("elder_token_count:half_ic_count")) {
            return state.getElderTokensOnCurrentMystery() >= halfIc;
        }
        if (solved.contains("clue_token_count:half_ic_count")) {
            return state.getClueTokensOnMystery() >= halfIc;
        }
        if (solved.contains("monster_token_count:half_ic_count")) {
            return state.getMonsterTokensOnMystery() >= halfIc;
        }
        if (solved.contains("gate_token_count:half_ic_count")) {
            return state.getGateTokensOnMystery() >= halfIc;
        }
        int defeatedIdx = solved.indexOf("defeated:");
        if (defeatedIdx >= 0) {
            String target = solved.substring(defeatedIdx + "defeated:".length()).trim();
            if (!target.isEmpty()) {
                return state.isEpicMonsterDefeated(target);
            }
        }
        return false;
    }

    /** True when {@code mystery} is solved specifically by defeating {@code epicName}. */
    public static boolean isSolvedByDefeatingEpic(Mystery mystery, String epicName) {
        if (mystery == null || mystery.getSolvedCondition() == null || epicName == null || epicName.isBlank()) {
            return false;
        }
        String solved = mystery.getSolvedCondition().trim().toLowerCase(Locale.ROOT);
        int idx = solved.indexOf("defeated:");
        if (idx < 0) {
            return false;
        }
        String target = solved.substring(idx + "defeated:".length()).trim();
        return epicName.trim().toLowerCase(Locale.ROOT).equals(target);
    }

    /** Maps each Ancient One id to its awakening epic monster (per Ancient One cards). */
    public static String awakeningEpicMonsterName(String ancientOneId) {
        if (ancientOneId == null || ancientOneId.isBlank()) {
            return "epic_cthulhu";
        }
        return switch (ancientOneId.trim().toLowerCase(Locale.ROOT)) {
            case "cthulhu" -> "epic_cthulhu";
            case "shub" -> "epic_shub_niggurath";
            case "yog" -> "epic_dunwich_horror";
            case "azathoth" -> "epic_wind_walker";
            default -> "epic_cthulhu";
        };
    }

    /** Canonical board location where the Ancient One's epic monster spawns on the card (null if none). */
    public static String awakeningEpicMonsterLocation(String ancientOneId) {
        if (ancientOneId == null || ancientOneId.isBlank()) {
            return null;
        }
        return switch (ancientOneId.trim().toLowerCase(Locale.ROOT)) {
            case "cthulhu" -> "location03"; // cthulhu2.png: эпический Ктулху в локацию 3
            case "shub" -> "africa"; // shub2.png: эпическая Шуб-Ниггурат в Сердце Африки
            default -> null;
        };
    }

    /** Exact Russian text on the back of the Azathoth card ({@code azathoth2.png}). */
    public static String azathothWorldDestroyedStoryRu() {
        return "«Мир уничтожен!» Землетрясения и извержения вулканов стремительно разрушают земную поверхность, "
                + "и люди даже не успевают понять, что их миру пришёл конец. После того как атмосфера становится "
                + "непригодной для дыхания, насекомые Шагга возвращаются на свои космические корабли и телепортируются "
                + "к следующей обречённой планете. Наконец, когда всё живое на Земле превращается в пепел, "
                + "из обломков рождается новый Весиенний бог, который присоединяется ко двору Азатота в центре всего сущего. "
                + "Сыщики проиграли.";
    }

    /** Russian objective text for the Ancient One's Final Mystery on the back of its card. */
    public static String finalMysteryObjectiveRu(String ancientOneId, int investigatorCount) {
        int halfIc = halfInvestigatorCount(investigatorCount);
        if (ancientOneId == null || ancientOneId.isBlank()) {
            return "разгадать Последнюю тайну";
        }
        return switch (ancientOneId.trim().toLowerCase(Locale.ROOT)) {
            case "azathoth" -> "«Мир уничтожен!» (мгновенное поражение при пробуждении)";
            case "cthulhu" -> "после 3 разгаданных тайн победить эпического Ктулху в локации 3 (Южная часть Тихого океана)";
            case "shub" -> "победить эпическую Шуб-Ниггурат в Сердце Африки";
            case "yog" -> "после 3 разгаданных тайн пройти особый контакт «Ключ и Врата» в локации с вратами (жетоны Древних на листе: цель " + halfIc + ")";
            default -> "разгадать Последнюю тайну";
        };
    }

    /** Resolves the epic monster definition id in {@code monsters_epic.properties} for a machine name. */
    public static String epicMonsterDefinitionIdForName(String epicName) {
        if (epicName == null || epicName.isBlank()) {
            return "monster01";
        }
        return switch (epicName.trim().toLowerCase(Locale.ROOT)) {
            case "epic_cthulhu" -> "monster01";
            case "epic_spinner_of_webs" -> "monster02";
            case "epic_ctylla" -> "monster08";
            case "epic_zombie_horde" -> "monster09";
            case "epic_dunwich_horror" -> "monster15";
            case "epic_tick_tock_men" -> "monster16";
            case "epic_nug" -> "monster22";
            case "epic_wind_walker" -> "monster23";
            case "epic_shub_niggurath" -> "monster29";
            default -> "monster01";
        };
    }

    /** Russian display title for each standard mystery and Final Mystery. */
    public static String mysteryTitleRu(String mysteryId) {
        if (mysteryId == null || mysteryId.isBlank()) {
            return "Неизвестная тайна";
        }
        String id = mysteryId.trim().toLowerCase(Locale.ROOT);
        if (id.startsWith("final_")) {
            String ao = id.substring("final_".length()).replace("_mystery", "");
            return switch (ao) {
                case "azathoth" -> "Мир уничтожен!";
                case "cthulhu" -> "Поднявшийся из моря (Последняя тайна)";
                case "shub" -> "Битва в чащах (Последняя тайна)";
                case "yog" -> "Ключ и Врата (Последняя тайна)";
                default -> "Последняя тайна (" + ancientOneTitleRu(ao) + ")";
            };
        }
        return switch (id) {
            case "azathoth_myst01" -> "Семя султана демонов";
            case "azathoth_myst02" -> "Тайный заговор";
            case "azathoth_myst03" -> "Врата открываются";
            case "azathoth_myst04" -> "Истинное имя";
            case "cthulhu_myst01" -> "Знамение глубин";
            case "cthulhu_myst02" -> "Спящий пробуждается";
            case "cthulhu_myst03" -> "Ужас из глубин";
            case "cthulhu_myst04" -> "Шёпот Ктулху";
            case "shub_myst01" -> "Тёмная мать";
            case "shub_myst02" -> "Отпрыски тьмы";
            case "shub_myst03" -> "Ритуал крови";
            case "shub_myst04" -> "Дикая охота";
            case "yog_myst01" -> "Ключ и врата";
            case "yog_myst02" -> "Разломы реальности";
            case "yog_myst03" -> "Запретные знания";
            case "yog_myst04" -> "Ужас Данвича";
            default -> mysteryId.trim();
        };
    }

    /** Russian display title for an Ancient One id. */
    public static String ancientOneTitleRu(String ancientOneId) {
        if (ancientOneId == null || ancientOneId.isBlank()) {
            return "Неизвестный Древний";
        }
        return switch (ancientOneId.trim().toLowerCase(Locale.ROOT)) {
            case "azathoth" -> "Азатот";
            case "cthulhu" -> "Ктулху";
            case "shub" -> "Шуб-Ниггурат";
            case "yog" -> "Йог-Сотот";
            default -> ancientOneId.trim();
        };
    }

    /** Russian symbol label for the 4-slot Omen track (green, blue, red, blue). */
    public static String omenSymbolRu(String symbol) {
        if (symbol == null || symbol.isBlank()) {
            return "зелёное (комета)";
        }
        return switch (symbol.trim().toLowerCase(Locale.ROOT)) {
            case "green" -> "зелёное (комета)";
            case "blue" -> "синее (звёзды)";
            case "red" -> "красное (затмение)";
            default -> symbol.trim();
        };
    }
}
