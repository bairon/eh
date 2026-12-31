package com.eldritch.game;

import java.util.List;
import java.util.Map;
import java.util.HashMap;

public class Spell {
    private String id;
    private String name;
    private String test; // e.g. "Will-1"
    private Map<String, String> successEffects = new HashMap<>();
    private Map<String, String> failureEffects = new HashMap<>();
    private boolean requiresTarget;
    private List<String> validTargetTypes; // e.g. ["monster", "location"]
    private String aiPriority; // Combat/Support/Utility
    private int aiWeight; // 1-100
    /** e.g. incantation (чары), ritual (ритуал) — from spells.properties classification */
    private String classification;
    /** Phase when spell may be cast: {@code action}, {@code contact}, {@code combat}, {@code sanity_loss}. */
    private String phase;
    /** Raw success effect expression from {@code spells.properties}. */
    private String rawSuccess;
    /** Raw flip_effects expression from {@code spells.properties}. */
    private String rawFlipEffects;
    /** True when this spell card has been flipped to its reversed (back) side. */
    private boolean flipped;

    // Constructor (backwards-compatible)
    public Spell(String id, String name, String test,
                 Map<String, String> successEffects,
                 Map<String, String> failureEffects,
                 boolean requiresTarget,
                 List<String> validTargetTypes,
                 String aiPriority,
                 int aiWeight,
                 String classification) {
        this(id, name, test, successEffects, failureEffects, requiresTarget, validTargetTypes,
                aiPriority, aiWeight, classification, "action", "", "", false);
    }

    public Spell(String id, String name, String test,
                 Map<String, String> successEffects,
                 Map<String, String> failureEffects,
                 boolean requiresTarget,
                 List<String> validTargetTypes,
                 String aiPriority,
                 int aiWeight,
                 String classification,
                 String phase,
                 String rawSuccess,
                 String rawFlipEffects,
                 boolean flipped) {
        this.id = id;
        this.name = name;
        this.test = test;
        this.successEffects = successEffects != null ? successEffects : new HashMap<>();
        this.failureEffects = failureEffects != null ? failureEffects : new HashMap<>();
        this.requiresTarget = requiresTarget;
        this.validTargetTypes = validTargetTypes;
        this.aiPriority = aiPriority;
        this.aiWeight = aiWeight;
        this.classification = classification != null ? classification : "";
        this.phase = phase != null && !phase.isBlank() ? phase.trim().toLowerCase(java.util.Locale.ROOT) : "action";
        this.rawSuccess = rawSuccess != null ? rawSuccess : "";
        this.rawFlipEffects = rawFlipEffects != null ? rawFlipEffects : "";
        this.flipped = flipped;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getTest() {
        return test;
    }

    public Map<String, String> getSuccessEffects() {
        return successEffects;
    }

    public Map<String, String> getFailureEffects() {
        return failureEffects;
    }

    public boolean isRequiresTarget() {
        return requiresTarget;
    }

    public List<String> getValidTargetTypes() {
        return validTargetTypes;
    }

    public String getAiPriority() {
        return aiPriority;
    }

    public int getAiWeight() {
        return aiWeight;
    }

    public String getClassification() {
        return classification;
    }

    public String getPhase() {
        return phase;
    }

    public String getRawSuccess() {
        return rawSuccess;
    }

    public String getRawFlipEffects() {
        return rawFlipEffects;
    }

    public boolean isFlipped() {
        return flipped;
    }

    public void setFlipped(boolean flipped) {
        this.flipped = flipped;
    }

    public int getRequiredSuccesses() {
        return 1;
    }

    public boolean requiresTarget() {
        if (requiresTarget) {
            return true;
        }
        String s = rawSuccess != null ? rawSuccess.toLowerCase(java.util.Locale.ROOT) : "";
        return s.contains("damage_monster") || s.contains("choose_location") || s.contains("gain_asset");
    }
}