package com.eldritch.game;

import java.util.Locale;

public enum MythosTextSubtype {
    NONE,
    EVENT,
    PROCESS;

    public static MythosTextSubtype parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return NONE;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "event", "событие" -> EVENT;
            case "process", "процесс" -> PROCESS;
            default -> NONE;
        };
    }
}
