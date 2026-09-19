package com.eldritch.lobby;

import com.eldritch.logic.Interraction;
import com.eldritch.logic.player.GamePlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.CompletableFuture;

/**
 * Simple console-driven human player for headless backend runs.
 */
public class ConsoleHumanAgent extends EhAgent {
    private static final Scanner SCANNER = new Scanner(System.in);

    public ConsoleHumanAgent(String id, String nickname) {
        super(id);
        this.nickname = nickname;
    }

    @Override
    public CompletableFuture<String> requestInteraction(Interraction interaction) {
        List<String> options = interaction.getOptions() == null ? List.of() : interaction.getOptions();
        List<Map<String, Object>> actionOptions = extractActionOptions(interaction.getContext());
        List<Map<String, Object>> contactOptions = extractContactOptions(interaction.getContext());

        synchronized (SCANNER) {
            System.out.println();
            System.out.println("=== " + getNickname() + " ===");
            printConsoleInteractionHeader(interaction, this);

            if (options.isEmpty()) {
                System.out.println("No options provided. Press Enter to continue.");
                SCANNER.nextLine();
                return CompletableFuture.completedFuture("");
            }

            for (int i = 0; i < options.size(); i++) {
                String id = options.get(i);
                String label = findLabel(actionOptions, id);
                if (label == null) {
                    label = findLabel(contactOptions, id);
                }
                System.out.println((i + 1) + ") " + id + (label != null ? " - " + label : ""));
            }

            while (true) {
                System.out.print("Choose (number or id): ");
                String input = SCANNER.nextLine();
                if (input == null) {
                    continue;
                }
                String trimmed = input.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                if (isDigits(trimmed)) {
                    int idx = Integer.parseInt(trimmed);
                    if (idx >= 1 && idx <= options.size()) {
                        return CompletableFuture.completedFuture(options.get(idx - 1));
                    }
                    System.out.println("Invalid number. Try again.");
                    continue;
                }
                for (String option : options) {
                    if (option.equalsIgnoreCase(trimmed)) {
                        return CompletableFuture.completedFuture(option);
                    }
                }
                System.out.println("Unknown action id. Try again.");
            }
        }
    }

    @Override
    public void onAnswerReceived(String playerId, String interactionId, String answer) {
        // Console agent is synchronous in headless mode.
    }

    private static boolean isDigits(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> extractActionOptions(Map<String, Object> context) {
        if (context == null) {
            return List.of();
        }
        Object raw = context.get("actionOptions");
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                out.add((Map<String, Object>) map);
            }
        }
        return out;
    }

    private static String findLabel(List<Map<String, Object>> actionOptions, String id) {
        for (Map<String, Object> item : actionOptions) {
            Object actionId = item.get("id");
            if (actionId != null && id.equals(String.valueOf(actionId))) {
                Object label = item.get("label");
                return label == null ? null : String.valueOf(label);
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> extractContactOptions(Map<String, Object> context) {
        if (context == null) {
            return List.of();
        }
        Object raw = context.get("contactOptions");
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                out.add((Map<String, Object>) map);
            }
        }
        return out;
    }

    private void printConsoleInteractionHeader(Interraction interaction, GamePlayer self) {
        Map<String, Object> ctx = interaction.getContext();
        Object snap = ctx != null ? ctx.get(Interraction.CTX_INVESTIGATOR_CONSOLE) : null;
        if (snap instanceof Map<?, ?> rawMap) {
            @SuppressWarnings("unchecked")
            Map<String, Object> sheet = (Map<String, Object>) rawMap;
            printInvestigatorSheetRu(sheet, ctx);
            return;
        }
        if (self != null) {
            System.out.println("Место за столом: " + self.getId());
            System.out.println("Следователь: " + self.getInvestigatorId());
            System.out.println("Здоровье: " + self.getCurrentHealth() + "/" + self.getMaxHealth()
                    + "   Рассудок: " + self.getCurrentSanity() + "/" + self.getMaxSanity());
            System.out.println("Активы: " + (self.getAssets() == null || self.getAssets().isEmpty()
                    ? "—"
                    : String.join(", ", self.getAssets())));
        }
        System.out.println("Title: " + interaction.getTitle());
        System.out.println("Prompt: " + interaction.getPrompt());
        printContextHints(ctx);
    }

    /** Человекочитаемый блок состояния (данные с движка, без ключей interaction.*). */
    private static void printInvestigatorSheetRu(Map<String, Object> sheet, Map<String, Object> ctx) {
        Object seat = sheet.get("seatId");
        Object invId = sheet.get("investigatorId");
        Object invName = sheet.get("investigatorName");
        System.out.println("Место за столом: " + (seat != null ? seat : "?"));
        System.out.println("Следователь: "
                + (invId != null ? invId : "?")
                + (invName != null && !String.valueOf(invName).isBlank()
                        ? " (" + invName + ")"
                        : ""));
        Object loc = sheet.get("location");
        if (loc != null && !String.valueOf(loc).isBlank()) {
            System.out.println("Локация: " + loc);
        }
        int ch = intVal(sheet.get("currentHealth"));
        int mh = intVal(sheet.get("maxHealth"));
        int cs = intVal(sheet.get("currentSanity"));
        int ms = intVal(sheet.get("maxSanity"));
        System.out.println("Здоровье: " + ch + "/" + mh + "   Рассудок: " + cs + "/" + ms);
        System.out.println("Навыки (кубы на проверке): знание="
                + intVal(sheet.get("lore"))
                + ", влияние="
                + intVal(sheet.get("influence"))
                + ", наблюдение="
                + intVal(sheet.get("observation"))
                + ", сила="
                + intVal(sheet.get("strength"))
                + ", воля="
                + intVal(sheet.get("will")));
        System.out.println("Активы: " + formatIdList(sheet.get("assets")));
        System.out.println("Заклинания: " + formatIdList(sheet.get("spells")));
        System.out.println("Улики в руке: " + formatIdList(sheet.get("clues")));
        System.out.println("Состояния: " + formatIdList(sheet.get("conditions")));
        if (ctx != null) {
            Object cluesRaw = ctx.get("visibleClueLocations");
            if (cluesRaw instanceof List<?> clues && !clues.isEmpty()) {
                System.out.println("Улики на поле (локации): " + clues);
            }
            Object mysteryId = ctx.get("activeMysteryId");
            Object mysteryProgress = ctx.get("activeMysteryProgress");
            Object mysteryGoal = ctx.get("activeMysteryGoal");
            if (mysteryId != null) {
                String progress = (mysteryProgress != null && mysteryGoal != null)
                        ? (" (" + mysteryProgress + "/" + mysteryGoal + ")")
                        : "";
                System.out.println("Тайна: " + mysteryId + progress);
            }
            Object offer = ctx.get("optionalOfferRaw");
            if (offer != null && !String.valueOf(offer).isBlank()) {
                System.out.println("Предложение: " + offer);
            }
            Object phase = ctx.get("phase");
            if ("action".equals(phase)) {
                Object rem = ctx.get("remainingActions");
                System.out.println("Осталось действий в этом ходу: " + (rem != null ? rem : "?"));
                System.out.println("Выберите действие:");
            } else if ("mythos_choice".equals(phase)) {
                Object cardId = ctx.get("mythosCardId");
                Object cardName = ctx.get("mythosCardName");
                Object kind = ctx.get("choiceKind");
                System.out.println("Фаза мифа — выбор: "
                        + (cardName != null ? cardName : cardId)
                        + (kind != null ? " (" + kind + ")" : ""));
                System.out.println("MYTHOS_OPTIONAL:accept/decline | MYTHOS_SELECT:<opt> | "
                        + "MYTHOS_PICK_GATE:<loc> | MYTHOS_PICK_MONSTER:<id> | MYTHOS_PICK_INV:<agentId> | CANCEL");
            } else if ("rumor_choice".equals(phase)) {
                Object cardId = ctx.get("rumorMythosCardId");
                Object kind = ctx.get("choiceKind");
                System.out.println("Фаза слуха — выбор: "
                        + (cardId != null ? cardId : "?")
                        + (kind != null ? " (" + kind + ")" : ""));
                System.out.println("RUMOR_OPTIONAL:accept/decline | RUMOR_SELECT:<opt> | "
                        + "RUMOR_CLOSE_GATE | RUMOR_GAIN_CLUE | CANCEL");
            } else if ("encounter".equals(phase) || "contact".equals(phase)) {
                System.out.println("Фаза контактов — выберите вариант:");
            } else if ("move_destination".equals(phase)) {
                System.out.println("Перемещение — выберите клетку назначения (или CANCEL):");
            } else if ("search_contact_optional".equals(phase)) {
                System.out.println("Дополнительное предложение контакта — согласиться или отказаться:");
            } else if ("pull_monster_combat".equals(phase)) {
                Object opts = ctx.get("monsterOptions");
                System.out.println(
                        "Выберите обычного монстра (переместить к вам и бой): "
                                + opts
                                + " — PICK_MON:<instanceId> или CANCEL:");
            } else if ("discard_chosen_monster".equals(phase)) {
                Object opts = ctx.get("monsterOptions");
                System.out.println(
                        "Выберите монстра для сброса с поля: "
                                + opts
                                + " — PICK_MON:<instanceId> или CANCEL:");
            } else if ("discard_chosen_gate".equals(phase)) {
                Object opts = ctx.get("gateOptions");
                System.out.println(
                        "Выберите врата для сброса: "
                                + opts
                                + " — PICK_GATE:<locationId> или CANCEL:");
            } else if ("move_chosen_monster_pick".equals(phase)) {
                Object opts = ctx.get("monsterOptions");
                System.out.println(
                        "Выберите монстра для перемещения: "
                                + opts
                                + " — PICK_MON:<instanceId> или CANCEL:");
            } else if ("move_chosen_monster_dest".equals(phase)) {
                Object monster = ctx.get("selectedMonster");
                System.out.println(
                        "Куда переместить монстра "
                                + monster
                                + "? — PICK_LOC:<id> или CANCEL:");
            } else if ("chosen_monster_damage".equals(phase)) {
                Object dmg = ctx.get("damage");
                Object opts = ctx.get("monsterOptions");
                System.out.println("Выберите монстра (−"
                        + (dmg != null ? dmg : "3")
                        + " здоровья): "
                        + opts
                        + " — PICK_MON:<instanceId> или CANCEL:");
            } else if ("location_monster_damage".equals(phase)) {
                Object dmg = ctx.get("damagePerMonster");
                System.out.println("Выберите локацию (каждый монстр там теряет "
                        + (dmg != null ? dmg : "2")
                        + " здоровья) — PICK_LOC:<id> или CANCEL:");
            } else if ("spawn_clue_chosen_location".equals(phase)) {
                System.out.println("Выберите локацию для улики — PICK_LOC:<id> или CANCEL:");
            } else if ("skill_improve_choice".equals(phase)) {
                Object steps = ctx.get("improveSteps");
                System.out.println("Улучшение навыка (+"
                        + (steps != null ? steps : "1")
                        + " куб) — выберите: LORE / INFLUENCE / OBSERVATION / STRENGTH / WILL:");
            } else if ("clue_or_random_spell".equals(phase)) {
                System.out.println(
                        "Улика или заклинание: CLUE_OR_SPELL:clue | CLUE_OR_SPELL:spell | CANCEL");
            } else if ("clue_or_improve_skill".equals(phase)) {
                Object skill = ctx.get("skillKey");
                Object steps = ctx.get("improveSteps");
                System.out.println("Улика или улучшение "
                        + (skill != null ? skill : "lore")
                        + " (+"
                        + (steps != null ? steps : "1")
                        + " куб): CLUE_OR_IMPROVE:clue | CLUE_OR_IMPROVE:skill | CANCEL");
            } else if ("chosen_adjacent_move".equals(phase)) {
                Object adj = ctx.get("adjacentLocations");
                System.out.println(
                        "Выберите соседнюю локацию: "
                                + adj
                                + " — PICK_ADJ:<id> или CANCEL:");
            } else if ("omen_track_choice".equals(phase)) {
                Object opts = ctx.get("omenTrackOptions");
                Object cur = ctx.get("currentOmen");
                System.out.println(
                        "Текущее знамение: "
                                + (cur != null ? cur : "?")
                                + ". Выберите деление круга (без роста безысходности): "
                                + opts
                                + " — PICK_OMEN:0…3 или CANCEL:");
            } else if ("discard_chosen_asset".equals(phase)) {
                Object opts = ctx.get("assetOptions");
                System.out.println(
                        "Выберите вещь для сброса: "
                                + opts
                                + " — PICK_DISCARD_ASSET:<id> или CANCEL:");
            } else if ("discard_chosen_condition".equals(phase)) {
                Object opts = ctx.get("conditionOptions");
                Object filter = ctx.get("conditionFilter");
                System.out.println(
                        "Выберите "
                                + (filter != null ? filter : "состояние")
                                + " для сброса: "
                                + opts
                                + " — PICK_DISCARD_COND:<id> или CANCEL:");
            } else if ("sanity_or_discard_madness".equals(phase)) {
                Object heal = ctx.get("sanityHeal");
                boolean canHeal = Boolean.TRUE.equals(ctx.get("canHealSanity"));
                boolean canDiscard = Boolean.TRUE.equals(ctx.get("canDiscardMadness"));
                StringBuilder line = new StringBuilder();
                if (canHeal && canDiscard) {
                    line.append("Восстановить ")
                            .append(heal != null ? heal : "3")
                            .append(" рассудка или сбросить безумие:");
                } else if (canHeal) {
                    line.append("Восстановить ")
                            .append(heal != null ? heal : "3")
                            .append(" рассудка:");
                } else if (canDiscard) {
                    line.append("Сбросить безумие:");
                }
                if (canHeal) {
                    line.append(" SANITY_OR_DISCARD:sanity");
                }
                if (canDiscard) {
                    if (canHeal) {
                        line.append(" |");
                    }
                    line.append(" SANITY_OR_DISCARD:madness");
                }
                line.append(" | CANCEL");
                System.out.println(line);
            } else if ("discard_chosen_madness".equals(phase)) {
                Object opts = ctx.get("madnessOptions");
                System.out.println(
                        "Выберите безумие для сброса: "
                                + opts
                                + " — PICK_DISCARD_MADNESS:<id> или CANCEL:");
            } else if ("spell_choice".equals(phase)) {
                Object candidates = ctx.get("spellCandidates");
                System.out.println("Выберите одно заклинание из: " + candidates);
            } else {
                System.out.println("Выберите вариант:");
            }
        } else {
            System.out.println("Выберите вариант:");
        }
    }

    private static int intVal(Object o) {
        if (o instanceof Number n) {
            return n.intValue();
        }
        return 0;
    }

    private static String formatIdList(Object raw) {
        if (raw instanceof List<?> list) {
            if (list.isEmpty()) {
                return "—";
            }
            return String.join(", ", list.stream().map(String::valueOf).toList());
        }
        return "—";
    }

    private static void printContextHints(Map<String, Object> context) {
        if (context == null || context.isEmpty()) {
            return;
        }
        Object phase = context.get("phase");
        if ("encounter".equals(phase) || "contact".equals(phase)) {
            System.out.println("Phase: Encounter (contacts)");
        } else if ("action".equals(phase)) {
            System.out.println("Phase: Action");
        }
        Object currentLocation = context.get("currentLocation");
        if (currentLocation != null) {
            System.out.println("Current location: " + currentLocation);
        }
        Object cluesRaw = context.get("visibleClueLocations");
        if (cluesRaw instanceof List<?> clues && !clues.isEmpty()) {
            System.out.println("Visible clue locations: " + clues);
        }
        Object mysteryId = context.get("activeMysteryId");
        Object mysteryProgress = context.get("activeMysteryProgress");
        Object mysteryGoal = context.get("activeMysteryGoal");
        if (mysteryId != null) {
            String progress = (mysteryProgress != null && mysteryGoal != null)
                    ? (" (" + mysteryProgress + "/" + mysteryGoal + ")")
                    : "";
            System.out.println("Active mystery: " + mysteryId + progress);
        }
    }
}

