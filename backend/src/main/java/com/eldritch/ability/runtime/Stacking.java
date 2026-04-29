package com.eldritch.ability.runtime;

/**
 * Helper for combining a numeric base value with a declarative stacking strategy.
 *
 * <p>Supported strategies:</p>
 * <ul>
 *   <li>{@code SET_TO} — replace the base value with {@code spec.value}.</li>
 *   <li>{@code DELTA}  — add {@code spec.value} to the base value (supports negatives).</li>
 *   <li>{@code MIN}    — keep the smaller of base and {@code spec.value}.</li>
 *   <li>{@code MAX}    — keep the larger of base and {@code spec.value}.</li>
 * </ul>
 */
public final class Stacking {

    private Stacking() {
    }

    public static int combine(int currentValue, String strategy, Number specValue) {
        if (specValue == null) {
            return currentValue;
        }
        int v = specValue.intValue();
        return switch (strategy == null ? "SET_TO" : strategy) {
            case "SET_TO" -> v;
            case "DELTA" -> currentValue + v;
            case "MIN" -> Math.min(currentValue, v);
            case "MAX" -> Math.max(currentValue, v);
            default -> throw new IllegalArgumentException("Unsupported stacking strategy: " + strategy);
        };
    }

    public static Number toNumber(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number n) {
            return n;
        }
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Effect value is not numeric: " + value);
        }
    }
}
