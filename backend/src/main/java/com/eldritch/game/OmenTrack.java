package com.eldritch.game;

import java.util.List;
import java.util.Locale;

/**
 * Omen wheel on the board: 4 positions cycling green → blue → red → blue (EH comet / stars / eclipse).
 * Gate matching uses the <em>symbol</em> at the current position, not the position index.
 */
public final class OmenTrack {

    /** Track positions 1–4: green, blue, red, blue. */
    public static final List<String> POSITION_SYMBOLS = List.of("green", "blue", "red", "blue");

    private OmenTrack() {
    }

    public static String symbolAtIndex(int trackIndex) {
        return POSITION_SYMBOLS.get(normalizeTrackIndex(trackIndex));
    }

    public static int normalizeTrackIndex(int trackIndex) {
        int size = POSITION_SYMBOLS.size();
        int mod = trackIndex % size;
        return mod < 0 ? mod + size : mod;
    }

    public static int advanceIndex(int currentIndex) {
        return normalizeTrackIndex(currentIndex + 1);
    }

    public static int recedeIndex(int currentIndex) {
        return normalizeTrackIndex(currentIndex - 1);
    }

    /**
     * Normalizes omen symbols to {@code green}, {@code blue}, or {@code red}.
     * Aliases: comet→green, stars→blue, eclipse→red.
     */
    public static String normalizeSymbol(String raw) {
        if (raw == null || raw.isBlank()) {
            return "red";
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        return switch (s) {
            case "green", "comet" -> "green";
            case "blue", "stars" -> "blue";
            case "red", "eclipse" -> "red";
            default -> s;
        };
    }

    public static boolean symbolsMatch(String left, String right) {
        return normalizeSymbol(left).equals(normalizeSymbol(right));
    }

    /** First wheel index whose symbol matches (green→0, blue→1, red→2). */
    public static int firstIndexForSymbol(String symbolRaw) {
        String sym = normalizeSymbol(symbolRaw);
        for (int i = 0; i < POSITION_SYMBOLS.size(); i++) {
            if (POSITION_SYMBOLS.get(i).equals(sym)) {
                return i;
            }
        }
        return 0;
    }

    public static List<String> distinctSymbols() {
        return List.of("green", "blue", "red");
    }
}
