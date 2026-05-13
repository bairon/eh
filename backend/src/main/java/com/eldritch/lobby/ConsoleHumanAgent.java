package com.eldritch.lobby;

import com.eldritch.logic.Interraction;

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
            System.out.println("Title: " + interaction.getTitle());
            System.out.println("Prompt: " + interaction.getPrompt());
            printContextHints(interaction.getContext());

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

