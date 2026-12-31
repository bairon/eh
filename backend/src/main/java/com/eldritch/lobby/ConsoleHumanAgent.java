package com.eldritch.lobby;

import com.eldritch.logic.Interraction;
import com.eldritch.logic.player.GamePlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.CompletableFuture;

/**
 * Консольный агент для ручного тестирования бэкенда ({@code HeadlessConsoleMain human}).
 * Выводит состояние партии, последние события, человекочитаемые русские названия и варианты выбора
 * без не-ASCII тире, чтобы PowerShell не заменял их на «?».
 */
public class ConsoleHumanAgent extends EhAgent {
    private static final Scanner SCANNER = new Scanner(System.in);
    private String lastPrintedLogTail = "";
    private String lastPrintedOutcome = "";

    public ConsoleHumanAgent(String id, String nickname) {
        super(id);
        this.nickname = nickname;
    }

    @Override
    public CompletableFuture<String> requestInteraction(Interraction interaction) {
        List<String> options = interaction.getOptions() == null ? List.of() : interaction.getOptions();
        Map<String, Object> ctx = interaction.getContext();

        synchronized (SCANNER) {
            System.out.println();
            System.out.println("=== " + safeConsoleText(getNickname()) + " ===");
            printConsoleInteractionHeader(interaction, this, options);

            if (options.isEmpty()) {
                System.out.println("Нет доступных вариантов. Нажмите Enter для продолжения.");
                SCANNER.nextLine();
                return CompletableFuture.completedFuture("");
            }

            Map<String, String> labelLookup = buildOptionLabelLookup(ctx);
            String phase = ctx != null ? strVal(ctx.get("phase")) : "";
            if ("move_destination".equals(phase)) {
                int moveLeg = intVal(ctx.get("moveLeg"));
                boolean requiresTicket = Boolean.TRUE.equals(ctx.get("requiresTicket")) || moveLeg > 1;
                labelLookup.put("CANCEL", requiresTicket
                        ? "Завершить перемещение в этой локации"
                        : "Отменить перемещение");
            }
            for (int i = 0; i < options.size(); i++) {
                String id = options.get(i);
                String label = labelLookup.get(id);
                System.out.println((i + 1) + ") " + id + (label != null ? " - " + label : ""));
            }

            while (true) {
                System.out.print("Выбор (номер или id): ");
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
                    System.out.println("Неверный номер. Попробуйте снова.");
                    continue;
                }
                for (String option : options) {
                    if (option.equalsIgnoreCase(trimmed)) {
                        return CompletableFuture.completedFuture(option);
                    }
                }
                System.out.println("Неизвестный вариант. Попробуйте снова.");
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
    private Map<String, String> buildOptionLabelLookup(Map<String, Object> ctx) {
        Map<String, String> map = new HashMap<>();
        // Default Russian labels for standard action ids (overridden if engine supplies explicit labels).
        map.put("CANCEL", "Отмена");
        map.put("MOVE", "Перемещение");
        map.put("REST", "Отдых (+1 здоровье, +1 рассудок)");
        map.put("PREPARE_FOR_TRAVEL", "Подготовка к путешествию (получить билет)");
        map.put("ACQUIRE_ASSET", "Приобретение активов");
        map.put("TRADE", "Обмен с сыщиком в этой локации");
        map.put("SPECIAL_ACTION", "Особое действие");
        map.put("SKIP_ACTIONS", "Пропустить оставшееся действие (перейти дальше)");
        map.put("CONTACT_LOCATION", "Контакт в локации");
        map.put("CONTACT_RESEARCH_CLUE", "Исследовать улику (поисковый контакт)");
        map.put("CONTACT_OTHER_WORLD_GATE", "Войти во врата (Иной мир)");
        map.put("CONTACT_EXPEDITION", "Экспедиционный контакт");
        map.put("CONTACT_MYSTERY", "Контакт тайны / жетона Древних");
        map.put("CONTACT_KEY_AND_GATE", "Особый контакт «Ключ и Врата» (вызов Йог-Сототу)");
        map.put("CONTACT_RUMOR_MYTHOS", "Контакт слуха");
        map.put("CONTACT_PASS", "Пропустить контакт");
        map.put("CONTACT_COMBAT_PENDING", "Сразиться с монстром в локации");
        map.put("ACQUIRE_ASSET_CREDIT", "Взять кредит (+2 успеха, взять Долг)");
        map.put("ACQUIRE_ASSET_DONE", "Завершить приобретение активов");
        map.put("TRADE_DONE", "Завершить обмен");
        map.put("KEEP_LEAD", "Оставить жетон ведущего себе");
        map.put("MYTHOS_OPTIONAL:accept", "Принять предложение");
        map.put("MYTHOS_OPTIONAL:decline", "Отказаться");
        map.put("PREPARE_TICKET:train", "Взять билет на поезд");
        map.put("PREPARE_TICKET:ship", "Взять билет на корабль");
        map.put("PUZZLE_BOX_OPEN", "Попробовать открыть Шкатулку с секретом (проверка Наблюдение - 2)");
        map.put("PUZZLE_BOX_SKIP", "Не открывать Шкатулку с секретом");
        map.put("PUZZLE_BOX_ACCEPT_FAIL", "Принять результат проверки (шкатулка остаётся у сыщика)");
        map.put("CONTACT_REROLL_ACCEPT_FAIL", "Принять результат проверки (не перебрасывать, продолжить)");
        map.put("SEARCH_CONTACT_ACCEPT_OFFER", "Согласиться на предложение контакта");
        map.put("SEARCH_CONTACT_DECLINE_OFFER", "Отказаться от предложения контакта");
        map.put("SEARCH_CONTACT_ACCEPT_DARK_PACT_TTKA", "Принять предложение контакта");
        map.put("SEARCH_CONTACT_DECLINE_DARK_PACT_OFFER", "Отказаться от предложения контакта");
        map.put("MYSTERY_SPEND_CLUE:accept", "Потратить 2 улики и положить жетон Древних на карту тайны");
        map.put("MYSTERY_SPEND_CLUE:decline", "Не тратить улики (жетон Древних остаётся на поле)");
        map.put("MYTHOS_PICK_OMEN:0", "Установить знамение: поз.1 (зелёное / комета)");
        map.put("MYTHOS_PICK_OMEN:1", "Установить знамение: поз.2 (синее / звёзды)");
        map.put("MYTHOS_PICK_OMEN:2", "Установить знамение: поз.3 (красное / затмение)");
        map.put("MYTHOS_PICK_OMEN:3", "Установить знамение: поз.4 (синее / звёзды)");
        map.put("COMBAT_CONTINUE_WILL", "Продолжить бой (принять результат проверки воли)");
        map.put("COMBAT_CONTINUE_STRENGTH", "Продолжить бой (принять результат проверки силы)");

        if (ctx == null) {
            return map;
        }
        for (String listKey : List.of("actionOptions", "contactOptions", "acquireOptionLabels",
                "mythosOptionLabels", "optionLabels", "moveOptionLabels", "replacementLabels")) {
            Object raw = ctx.get(listKey);
            if (raw instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof Map<?, ?> entry) {
                        Object id = entry.get("id");
                        Object label = entry.get("label");
                        if (id != null && label != null && !String.valueOf(label).isBlank()) {
                            map.put(String.valueOf(id), safeConsoleText(String.valueOf(label)));
                        }
                    }
                }
            }
        }
        return map;
    }

    private void printConsoleInteractionHeader(Interraction interaction, GamePlayer self, List<String> options) {
        Map<String, Object> ctx = interaction.getContext();
        Object snap = ctx != null ? ctx.get(Interraction.CTX_INVESTIGATOR_CONSOLE) : null;
        if (snap instanceof Map<?, ?> rawMap) {
            @SuppressWarnings("unchecked")
            Map<String, Object> sheet = (Map<String, Object>) rawMap;
            printInvestigatorSheetRu(sheet, ctx, interaction);
            return;
        }
        if (self != null) {
            System.out.println("Место за столом: " + self.getId());
            System.out.println("Следователь: " + self.getInvestigatorId());
            System.out.println("Здоровье: " + self.getCurrentHealth() + "/" + self.getMaxHealth()
                    + "   Рассудок: " + self.getCurrentSanity() + "/" + self.getMaxSanity());
            System.out.println("Активы: " + (self.getAssets() == null || self.getAssets().isEmpty()
                    ? "-"
                    : safeConsoleText(String.join(", ", self.getAssets()))));
        }
        System.out.println("Заголовок: " + safeConsoleText(interaction.getTitle()));
        System.out.println("Вопрос: " + safeConsoleText(interaction.getPrompt()));
    }

    /** Человекочитаемый блок состояния партии и следователя (без сырых ключей interaction.*). */
    @SuppressWarnings("unchecked")
    private void printInvestigatorSheetRu(Map<String, Object> sheet, Map<String, Object> ctx, Interraction interaction) {
        String phase = ctx != null ? strVal(ctx.get("phase")) : "";
        String promptRaw = interaction != null && interaction.getPrompt() != null ? interaction.getPrompt().trim() : "";
        boolean hasReadablePrompt = !promptRaw.isEmpty() && !promptRaw.startsWith("interaction.");
        String lastOutcome = ctx != null ? strVal(ctx.get("lastOutcome")) : "";
        boolean printedRecent = false;

        // 1. Последние события (что произошло с прошлого шага) или актуальное сообщение.
        if (ctx != null) {
            List<String> recentLog = ctx.get("recentLog") instanceof List<?> rl
                    ? rl.stream().map(String::valueOf).toList()
                    : List.of();
            List<String> newEntries = computeNewLogEntries(recentLog);
            if (!newEntries.isEmpty()) {
                System.out.println("--- Что произошло ---");
                for (String line : newEntries) {
                    System.out.println("  * " + safeConsoleText(line));
                }
                printedRecent = true;
                if (!lastOutcome.isEmpty()) {
                    lastPrintedOutcome = lastOutcome;
                }
            }
        }
        if (hasReadablePrompt) {
            if (!printedRecent && (!promptRaw.equals(lastOutcome) || !promptRaw.equals(lastPrintedOutcome))) {
                System.out.println("Сообщение: " + safeConsoleText(promptRaw));
                lastPrintedOutcome = promptRaw;
            } else if (!printedRecent && lastOutcome.isEmpty()) {
                System.out.println("Сообщение: " + safeConsoleText(promptRaw));
            }
        } else if (!printedRecent && !lastOutcome.isBlank() && !lastOutcome.equals(lastPrintedOutcome)) {
            System.out.println("Последнее событие: " + safeConsoleText(lastOutcome));
            lastPrintedOutcome = lastOutcome;
        }

        // 2. Состояние партии (Раунд, Древний, Безысходность, Знамение, Тайна, Поле).
        if (ctx != null && ctx.get("ancientOneName") != null) {
            String awakenedMark = Boolean.TRUE.equals(ctx.get("ancientOneAwakened"))
                    ? " [ПРОБУДИЛСЯ!]"
                    : "";
            System.out.println("--- Партия ---");
            System.out.println("Раунд: " + intVal(ctx.get("roundNumber"))
                    + " | Фаза: " + safeConsoleText(formatPhaseRu(strVal(ctx.get("currentPhase"))))
                    + " | Древний: " + safeConsoleText(strVal(ctx.get("ancientOneName"))) + awakenedMark);
            int solvedMyst = intVal(ctx.get("mysteriesSolved"));
            int needMyst = intVal(ctx.get("mysteriesToWin"));
            int finalProg = intVal(ctx.get("finalMysteryProgress"));
            int finalGoal = intVal(ctx.get("finalMysteryGoal"));
            String finalMystSuffix = "";
            if (Boolean.TRUE.equals(ctx.get("ancientOneAwakened")) && finalGoal > 0) {
                if (solvedMyst >= needMyst) {
                    finalMystSuffix = " + Последняя тайна " + finalProg + "/" + finalGoal;
                } else {
                    finalMystSuffix = " (затем Последняя тайна " + finalProg + "/" + finalGoal + ")";
                }
            }
            System.out.println("Безысходность: " + intVal(ctx.get("doom")) + "/" + intVal(ctx.get("maxDoom"))
                    + " | Знамение: " + safeConsoleText(strVal(ctx.get("currentOmenRu")))
                    + " | Тайны разгаданы: " + solvedMyst + "/" + needMyst + finalMystSuffix);
            String aoSheetStatus = strVal(ctx.get("awakenedAncientOneSummaryRu"));
            if (!aoSheetStatus.isBlank()) {
                System.out.println("Лист Древнего: " + safeConsoleText(aoSheetStatus));
            }
            String lead = strVal(ctx.get("leadAgentId"));
            if (!lead.isBlank()) {
                System.out.println("Ведущий сыщик: " + lead);
            }
            String expName = strVal(ctx.get("currentExpeditionLocationName"));
            if (!expName.isBlank()) {
                System.out.println("Текущая экспедиция: " + safeConsoleText(expName));
            }
            String gates = formatStringList(ctx.get("visibleGateLabels"));
            if (Boolean.TRUE.equals(ctx.get("gatesCloseForbidden"))) {
                System.out.println("Открытые врата: " + safeConsoleText(gates + " [закрытие врат запрещено!]"));
            } else {
                System.out.println("Открытые врата: " + safeConsoleText(gates));
            }
            String monsters = formatStringList(ctx.get("boardMonsterLabels"));
            System.out.println("Монстры на поле: " + monsters);
            String cluesOnBoard = formatStringList(ctx.get("visibleClueLabels"));
            System.out.println("Улики на поле: " + cluesOnBoard);
            Object activeRumors = ctx.get("activeRumorSummariesRu");
            if (activeRumors instanceof List<?> rl && !rl.isEmpty()) {
                System.out.println("Активный слух: " + safeConsoleText(formatStringList(rl)));
            }
        }

        // 3. Лист следователя.
        System.out.println("--- Следователь ---");
        Object seat = sheet.get("seatId");
        Object invId = sheet.get("investigatorId");
        Object invName = sheet.get("investigatorName");
        System.out.println("Место за столом: " + (seat != null ? seat : "-"));
        System.out.println("Следователь: "
                + safeConsoleText(invId != null ? String.valueOf(invId) : "-")
                + (invName != null && !String.valueOf(invName).isBlank()
                        ? " (" + safeConsoleText(String.valueOf(invName)) + ")"
                        : ""));
        String locId = strVal(sheet.get("location"));
        String locName = strVal(sheet.get("locationName"));
        if (!locId.isBlank() || !locName.isBlank()) {
            String locDisplay = (!locName.isBlank() && !locName.equals(locId))
                    ? (locName.contains(locId) ? safeConsoleText(locName) : (safeConsoleText(locName) + " [" + locId + "]"))
                    : (!locName.isBlank() ? safeConsoleText(locName) : locId);
            System.out.println("Локация: " + locDisplay);
        }
        int ch = intVal(sheet.get("currentHealth"));
        int mh = intVal(sheet.get("maxHealth"));
        int cs = intVal(sheet.get("currentSanity"));
        int ms = intVal(sheet.get("maxSanity"));
        System.out.println("Здоровье: " + ch + "/" + mh + "   Рассудок: " + cs + "/" + ms);
        System.out.println("Навыки (кубы): знание="
                + intVal(sheet.get("lore"))
                + ", влияние="
                + intVal(sheet.get("influence"))
                + ", наблюдение="
                + intVal(sheet.get("observation"))
                + ", сила="
                + intVal(sheet.get("strength"))
                + ", воля="
                + intVal(sheet.get("will")));
        boolean isDefeated = Boolean.TRUE.equals(sheet.get("defeated"));
        if (isDefeated) {
            System.out.println("Активы: -");
            String retained = formatStringList(sheet.get("retainedAssetNames"));
            if (!"-".equals(retained)) {
                System.out.println("Снаряжение у побеждённого: " + retained);
            }
        } else {
            System.out.println("Активы: " + formatStringList(sheet.get("assetNames")));
        }
        String artifacts = formatStringList(sheet.get("artifactNames"));
        if (!"-".equals(artifacts)) {
            System.out.println("Артефакты: " + artifacts);
        }
        System.out.println("Заклинания: " + formatStringList(sheet.get("spellNames")));
        List<?> cluesList = sheet.get("clues") instanceof List<?> cl ? cl : List.of();
        System.out.println("Улики в руке: " + (cluesList.isEmpty()
                ? "0"
                : (cluesList.size() + " (" + safeConsoleText(String.join(", ", cluesList.stream().map(String::valueOf).toList())) + ")")));
        List<?> ticketsList = sheet.get("tickets") instanceof List<?> tl ? tl : List.of();
        String ticketsRu = ticketsList.isEmpty()
                ? "-"
                : safeConsoleText(String.join(", ", ticketsList.stream()
                        .map(t -> "train".equalsIgnoreCase(String.valueOf(t)) ? "поезд" : "корабль")
                        .toList()));
        System.out.println("Билеты: " + ticketsRu
                + " | Фокус: " + intVal(sheet.get("focusTokens"))
                + (Boolean.TRUE.equals(sheet.get("delayedToken")) ? " [ЗАДЕРЖАН]" : "")
                + (Boolean.TRUE.equals(sheet.get("defeated")) ? " [ПОБЕЖДЁН]" : ""));
        System.out.println("Состояния: " + formatStringList(sheet.get("conditionNames")));

        // 4. Активная тайна и контекст фазы.
        if (ctx != null) {
            Object mysteryId = ctx.get("activeMysteryId");
            if (mysteryId != null && !String.valueOf(mysteryId).isBlank()) {
                String mystTitle = strVal(ctx.get("activeMysteryTitle"));
                String objRu = strVal(ctx.get("activeMysteryObjectiveRu"));
                String displayTitle = !mystTitle.isBlank() && !mystTitle.equals(String.valueOf(mysteryId))
                        ? safeConsoleText("«" + mystTitle + "» (" + mysteryId + ")")
                        : safeConsoleText(String.valueOf(mysteryId));
                System.out.println("Активная тайна: " + displayTitle + " - " + safeConsoleText(objRu));
            }
            if (!"search_contact_optional".equals(phase)) {
                Object offerSummary = ctx.get("optionalOfferSummaryRu");
                if (offerSummary != null && !String.valueOf(offerSummary).isBlank()) {
                    System.out.println("Предложение: " + safeConsoleText(String.valueOf(offerSummary)));
                } else {
                    Object offer = ctx.get("optionalOfferRaw");
                    if (offer != null && !String.valueOf(offer).isBlank()) {
                        System.out.println("Предложение: " + safeConsoleText(String.valueOf(offer)));
                    }
                }
            }

            if ("action".equals(phase)) {
                Object rem = ctx.get("remainingActions");
                System.out.println("--- Фаза действий (осталось действий: " + (rem != null ? rem : "?") + ") ---");
            } else if ("acquire_asset".equals(phase)) {
                System.out.println("--- Приобретение активов ---");
                System.out.println("Осталось успехов (бюджет): " + intVal(ctx.get("remainingBudget"))
                        + " | Кредит доступен: " + (Boolean.TRUE.equals(ctx.get("creditAvailable")) ? "да" : "нет"));
                Object resDetails = ctx.get("reserveDetails");
                if (resDetails instanceof List<?> list && !list.isEmpty()) {
                    System.out.println("Резерв активов:");
                    for (Object item : list) {
                        if (item instanceof Map<?, ?> m) {
                            String nm = safeConsoleText(strVal(m.get("name")));
                            String id = strVal(m.get("id"));
                            int cost = intVal(m.get("cost"));
                            String desc = safeConsoleText(strVal(m.get("description")));
                            String namePart = nm.contains("(" + id + ")") ? nm : (nm + " (" + id + ")");
                            System.out.println("  - " + namePart + ", цена " + cost
                                    + (desc.isBlank() ? "" : " [" + desc + "]"));
                        }
                    }
                }
            } else if ("prepare_travel_choice".equals(phase)) {
                System.out.println("--- Подготовка к путешествию (выберите билет) ---");
            } else if ("rest_puzzle_box".equals(phase)) {
                System.out.println("--- Отдых: Шкатулка с секретом ---");
            } else if ("rest_puzzle_box_reroll".equals(phase)) {
                System.out.println("--- Отдых: Шкатулка с секретом - переброс кубиков ---");
            } else if ("contact_skill_reroll".equals(phase)) {
                System.out.println("--- Проверка навыка: переброс кубиков ---");
            } else if ("condition_action".equals(phase)) {
                System.out.println("--- Действие состояния ---");
            } else if ("trade".equals(phase)) {
                System.out.println("--- Обмен с сыщиком ---");
            } else if ("mythos_choice".equals(phase)) {
                Object cardId = ctx.get("mythosCardId");
                Object cardName = ctx.get("mythosCardName");
                Object kind = ctx.get("choiceKind");
                System.out.println("--- Фаза Мифа - выбор ---");
                System.out.println("Карта: " + safeConsoleText(cardName != null ? String.valueOf(cardName) : String.valueOf(cardId))
                        + (cardId != null && !String.valueOf(cardId).equals(String.valueOf(cardName)) ? " (" + cardId + ")" : "")
                        + (kind != null ? " [" + formatChoiceKindRu(String.valueOf(kind)) + "]" : ""));
                String intro = strVal(ctx.get("mythosCardIntro"));
                String effect = strVal(ctx.get("mythosCardEffect"));
                if (!intro.isBlank() && !effect.equals(intro)) {
                    System.out.println("Описание: " + safeConsoleText(intro));
                }
                if (!effect.isBlank()) {
                    System.out.println("Эффект: " + safeConsoleText(effect));
                }
            } else if ("rumor_choice".equals(phase)) {
                Object cardId = ctx.get("rumorMythosCardId");
                Object kind = ctx.get("choiceKind");
                System.out.println("--- Фаза слуха - выбор: "
                        + (cardId != null ? cardId : "-")
                        + (kind != null ? " (" + kind + ")" : "") + " ---");
            } else if ("encounter".equals(phase) || "contact".equals(phase)) {
                String encLocName = strVal(ctx.get("currentLocationName"));
                boolean ignoreMonsters = Boolean.TRUE.equals(ctx.get("ignoringMonstersForContact"));
                System.out.println("--- Фаза контактов"
                        + (encLocName.isBlank() ? "" : " (" + safeConsoleText(encLocName)
                                + (ignoreMonsters ? ", туманы скрывают от монстров" : "") + ")")
                        + " - выберите контакт ---");
            } else if ("combat_encounter".equals(phase)) {
                System.out.println("--- Боевой контакт ---");
            } else if ("contact_clairvoyance_choice".equals(phase)) {
                System.out.println("--- Ясновидение - выберите локацию с уликой для поискового контакта ---");
            } else if ("move_destination".equals(phase)) {
                String curLocName = strVal(ctx.get("currentLocationFromRu"));
                if (curLocName.isBlank()) {
                    String rawCur = strVal(ctx.get("currentLocationName"));
                    curLocName = rawCur.isBlank() ? "" : ("локации \"" + rawCur + "\"");
                }
                int leg = intVal(ctx.get("moveLeg"));
                System.out.println("--- Перемещение"
                        + (curLocName.isBlank() ? "" : " " + safeConsoleText(curLocName))
                        + (leg > 0 ? " (переход " + leg + ")" : "")
                        + " - выберите доступную локацию или CANCEL ---");
                Object unreachable = ctx.get("unreachableMoveLabels");
                if (unreachable instanceof List<?> ul && !ul.isEmpty() && !promptRaw.contains("Недоступно")) {
                    System.out.println("Недоступно с текущими билетами: " + formatStringList(ul));
                }
            } else if ("search_contact_optional".equals(phase)) {
                System.out.println("--- Дополнительное предложение контакта ---");
            } else if ("replace_investigator".equals(phase)) {
                System.out.println("--- Замена побеждённого сыщика (выберите нового следователя) ---");
            } else if ("pass_lead_token".equals(phase)) {
                System.out.println("--- Жетон ведущего сыщика ---");
            } else if ("pull_monster_combat".equals(phase)) {
                Object opts = ctx.get("monsterOptions");
                System.out.println("Выберите обычного монстра (переместить к вам и бой): "
                        + opts + " (PICK_MON:<id> или CANCEL):");
            } else if ("discard_chosen_monster".equals(phase)) {
                Object opts = ctx.get("monsterOptions");
                System.out.println("Выберите монстра для сброса с поля: "
                        + opts + " (PICK_MON:<id> или CANCEL):");
            } else if ("discard_chosen_gate".equals(phase)) {
                Object opts = ctx.get("gateOptions");
                System.out.println("Выберите врата для сброса: "
                        + opts + " (PICK_GATE:<id> или CANCEL):");
            } else if ("move_chosen_monster_pick".equals(phase)) {
                Object opts = ctx.get("monsterOptions");
                System.out.println("Выберите монстра для перемещения: "
                        + opts + " (PICK_MON:<id> или CANCEL):");
            } else if ("move_chosen_monster_dest".equals(phase)) {
                Object monster = ctx.get("selectedMonster");
                System.out.println("Куда переместить монстра "
                        + monster + "? (PICK_LOC:<id> или CANCEL):");
            } else if ("chosen_monster_damage".equals(phase)) {
                Object dmg = ctx.get("damage");
                Object opts = ctx.get("monsterOptions");
                System.out.println("Выберите монстра (-"
                        + (dmg != null ? dmg : "3")
                        + " здоровья): " + opts + " (PICK_MON:<id> или CANCEL):");
            } else if ("location_monster_damage".equals(phase)) {
                Object dmg = ctx.get("damagePerMonster");
                System.out.println("Выберите локацию (каждый монстр там теряет "
                        + (dmg != null ? dmg : "2")
                        + " здоровья) - PICK_LOC:<id> или CANCEL:");
            } else if ("spawn_clue_chosen_location".equals(phase)) {
                System.out.println("Выберите локацию для улики - PICK_LOC:<id> или CANCEL:");
            } else if ("skill_improve_choice".equals(phase)) {
                Object steps = ctx.get("improveSteps");
                System.out.println("Улучшение навыка (+"
                        + (steps != null ? steps : "1")
                        + " куб) - выберите: LORE / INFLUENCE / OBSERVATION / STRENGTH / WILL:");
            } else if ("clue_or_random_spell".equals(phase)) {
                System.out.println("Улика или заклинание: CLUE_OR_SPELL:clue | CLUE_OR_SPELL:spell | CANCEL");
            } else if ("clue_or_improve_skill".equals(phase)) {
                Object skill = ctx.get("skillKey");
                Object steps = ctx.get("improveSteps");
                System.out.println("Улика или улучшение "
                        + (skill != null ? skill : "lore")
                        + " (+" + (steps != null ? steps : "1")
                        + "): CLUE_OR_IMPROVE:clue | CLUE_OR_IMPROVE:skill | CANCEL");
            }
        }
    }

    private List<String> computeNewLogEntries(List<String> recentLog) {
        if (recentLog == null || recentLog.isEmpty()) {
            return List.of();
        }
        int matchIdx = -1;
        if (!lastPrintedLogTail.isEmpty()) {
            for (int i = recentLog.size() - 1; i >= 0; i--) {
                if (lastPrintedLogTail.equals(recentLog.get(i))) {
                    matchIdx = i;
                    break;
                }
            }
        }
        if (matchIdx == recentLog.size() - 1) {
            return List.of();
        }
        int start = matchIdx >= 0 ? (matchIdx + 1) : Math.max(0, recentLog.size() - 3);
        List<String> delta = new ArrayList<>();
        for (int i = start; i < recentLog.size(); i++) {
            String entry = recentLog.get(i);
            if (entry != null && !entry.isBlank()) {
                delta.add(entry);
            }
        }
        lastPrintedLogTail = recentLog.get(recentLog.size() - 1);
        return delta;
    }

    private static String formatPhaseRu(String raw) {
        if (raw == null || raw.isBlank()) {
            return "-";
        }
        return switch (raw.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "ACTIONS", "ACTION" -> "Действия";
            case "ENCOUNTERS", "ENCOUNTER", "CONTACT" -> "Контакты";
            case "MYTHOS" -> "Миф";
            case "FINISHED" -> "Завершена";
            case "SETUP" -> "Подготовка";
            default -> raw;
        };
    }

    private static String formatChoiceKindRu(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return switch (raw.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "SELECT" -> "выбор эффекта";
            case "OPTIONAL" -> "опциональный эффект";
            case "PICK_MONSTER" -> "выбор монстра";
            case "PICK_GATE" -> "выбор врат";
            case "PICK_INVESTIGATOR" -> "выбор сыщика";
            case "PICK_OMEN" -> "выбор знамения";
            default -> raw;
        };
    }

    /**
     * Заменяет не-ASCII тире/стрелки/кавычки на ASCII-аналоги, чтобы Windows PowerShell при перенаправлении
     * вывода не портил их символом «?».
     */
    private static String safeConsoleText(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        return text
                .replace('\u2014', '-')
                .replace('\u2013', '-')
                .replace('\u2212', '-')
                .replace('\u2192', '>')
                .replace('\u00AB', '"')
                .replace('\u00BB', '"')
                .replace("\u2026", "...");
    }

    private static String formatStringList(Object raw) {
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            return "-";
        }
        return safeConsoleText(String.join(", ", list.stream().map(String::valueOf).toList()));
    }

    private static String strVal(Object val) {
        return val == null ? "" : String.valueOf(val).trim();
    }

    private static int intVal(Object val) {
        if (val instanceof Number n) {
            return n.intValue();
        }
        if (val instanceof String s) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }
}
