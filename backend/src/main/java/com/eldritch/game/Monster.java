package com.eldritch.game;

import java.util.Locale;

/**
 * A monster as printed on its card.
 *
 * <p><b>Card anatomy.</b> Every monster card carries four statistics — a Will test modifier, a
 * Strength test modifier, {@code horror} (sanity lost on a failed Will test) and {@code damage}
 * (health lost on a failed Strength test) — plus {@code toughness} (how much damage it takes to
 * defeat) and usually one or two lines of rules text: an optional passive {@code special}, an
 * optional Reckoning trigger, and {@code onspawn} / {@code ondefeat} effects.
 *
 * <p><b>Derived statistics.</b> A few cards deliberately leave the four statistics blank because the
 * card back defers to another component. Cultists are the important case: their card back reads
 * "use the information in the Cultists box on the Ancient One sheet", and the box differs per
 * Ancient One, so a Cultist's real profile is only known with the Ancient One in play. Those values
 * are supplied by {@link #resolveDerived} instead of being invented here.
 */
public class Monster {
    private String id;
    private String name;
    private String localizedName;
    private String description;
    private String image;
    private String imageBack;
    private Integer testWillModifier;
    private Integer testStrengthModifier;
    private Integer horror;
    private Integer damage;
    private Integer toughnessBase;
    private Integer toughnessModifier;
    private boolean toughnessScalesWithInvestigators;
    private String special;
    private String reckoning;
    private String onSpawn;
    private String onDefeat;
    private String movement;

    public Monster(String id, String name, Integer testWillModifier, Integer testStrengthModifier,
                   Integer horror, Integer damage, Integer toughnessBase, Integer toughnessModifier,
                   String special, String reckoning, String onSpawn, String onDefeat,
                   String movement) {
        this(id, name, testWillModifier, testStrengthModifier, horror, damage, toughnessBase,
                toughnessModifier, false, special, reckoning, onSpawn, onDefeat, movement,
                null, null, null, null);
    }

    public Monster(String id, String name, Integer testWillModifier, Integer testStrengthModifier,
                   Integer horror, Integer damage, Integer toughnessBase, Integer toughnessModifier,
                   String special, String reckoning, String onSpawn, String onDefeat,
                   String movement, String localizedName, String description,
                   String image, String imageBack) {
        this(id, name, testWillModifier, testStrengthModifier, horror, damage, toughnessBase,
                toughnessModifier, false, special, reckoning, onSpawn, onDefeat, movement,
                localizedName, description, image, imageBack);
    }

    public Monster(String id, String name, Integer testWillModifier, Integer testStrengthModifier,
                   Integer horror, Integer damage, Integer toughnessBase, Integer toughnessModifier,
                   boolean toughnessScalesWithInvestigators,
                   String special, String reckoning, String onSpawn, String onDefeat,
                   String movement, String localizedName, String description,
                   String image, String imageBack) {
        this.id = id;
        this.name = name;
        this.localizedName = localizedName;
        this.description = description;
        this.image = image;
        this.imageBack = imageBack;
        this.testWillModifier = testWillModifier;
        this.testStrengthModifier = testStrengthModifier;
        this.horror = horror;
        this.damage = damage;
        this.toughnessBase = toughnessBase;
        this.toughnessModifier = toughnessModifier;
        this.toughnessScalesWithInvestigators = toughnessScalesWithInvestigators;
        this.special = special;
        this.reckoning = reckoning;
        this.onSpawn = onSpawn;
        this.onDefeat = onDefeat;
        this.movement = movement;
    }

    // Getters
    public String getId() { return id; }

    /** Machine-readable identifier (e.g. {@code cultist}). Language-independent. */
    public String getName() { return name; }

    /** Display name in the requested language; falls back to {@link #getName()}. */
    public String getLocalizedName() { return localizedName != null ? localizedName : name; }

    /** Card rules text in the requested language, or {@code null} when the card has none. */
    public String getDescription() { return description; }

    /** Front scan path, e.g. {@code assets/monster/monster06.png}, or {@code null}. */
    public String getImage() { return image; }

    /** Back scan path, e.g. {@code assets/monster/monster06b.png}, or {@code null}. */
    public String getImageBack() { return imageBack; }

    public Integer getTestWillModifier() { return testWillModifier; }
    public Integer getTestStrengthModifier() { return testStrengthModifier; }
    public Integer getHorror() { return horror; }
    public Integer getDamage() { return damage; }
    public Integer getToughnessBase() { return toughnessBase; }
    public Integer getToughnessModifier() { return toughnessModifier; }
    public boolean isToughnessScalesWithInvestigators() { return toughnessScalesWithInvestigators; }
    public String getSpecial() { return special; }
    public String getReckoning() { return reckoning; }
    public String getOnSpawn() { return onSpawn; }
    public String getOnDefeat() { return onDefeat; }
    public String getMovement() { return movement; }

    /** True when the card prints no statistics of its own and defers to another component. */
    public boolean isDerivedProfile() {
        return testWillModifier == null && testStrengthModifier == null
                && horror == null && damage == null && toughnessBase == null;
    }

    /**
     * The effective pair of combat statistics for a monster whose card defers to another component.
     *
     * @param will      Will test modifier
     * @param strength  Strength test modifier
     * @param horror    sanity lost on a failed Will test
     * @param damage    health lost on a failed Strength test
     * @param toughness toughness at one investigator
     */
    public record DerivedProfile(int will, int strength, int horror, int damage, int toughness) {
    }

    /**
     * Resolves this monster's statistics for the given Ancient One.
     *
     * <p>Returns {@code null} when the card prints its own statistics, meaning callers should use the
     * values from the getters. When the card defers (Cultist), {@code anOnDerived} supplies the
     * Ancient One box values; if that is also {@code null} the Cultist box default is used, so a
     * Cultist is never stat-less and never silently harmless.
     *
     * @param anOnDerived statistics from the Ancient One's sheet, or {@code null} if it defines none
     * @return the effective profile, or {@code null} if the printed statistics apply
     */
    public DerivedProfile resolveDerived(DerivedProfile anOnDerived) {
        if (!isDerivedProfile()) {
            return null;
        }
        if (anOnDerived != null) {
            return anOnDerived;
        }
        // Cultists box default (Eldritch Horror core set): a Cultist is a real threat even when the
        // Ancient One sheet is not available.
        return new DerivedProfile(0, 0, 1, 1, 1);
    }

    /**
     * True when the monster's Reckoning text is written in a vocabulary no executor implements and
     * would therefore be silently skipped.
     *
     * @param recognizedTokens tokens the Reckoning executor can carry out
     */
    public boolean hasUnrecognizedReckoning(java.util.Collection<String> recognizedTokens) {
        if (reckoning == null || reckoning.isBlank() || recognizedTokens == null) {
            return false;
        }
        for (String part : reckoning.split("&")) {
            for (String choice : part.split("\\|")) {
                String token = choice.trim();
                if (token.isEmpty()) {
                    continue;
                }
                boolean ok = false;
                for (String known : recognizedTokens) {
                    if (known != null && token.toLowerCase(Locale.ROOT)
                            .startsWith(known.toLowerCase(Locale.ROOT))) {
                        ok = true;
                        break;
                    }
                }
                if (!ok) {
                    return true;
                }
            }
        }
        return false;
    }

    // Calculate dynamic toughness
    public int calculateToughness(int investigatorCount) {
        int modifier = toughnessModifier != null ? toughnessModifier : 0;
        if (isDerivedProfile()) {
            DerivedProfile derived = resolveDerived(null);
            return derived != null ? derived.toughness() : Math.max(1, investigatorCount);
        }
        if (toughnessScalesWithInvestigators) {
            return Math.max(1, investigatorCount) + modifier;
        }
        if (toughnessBase == null) return 0;
        return toughnessBase + modifier;
    }

    @Override
    public String toString() {
        return "Monster{" +
                "id='" + id + '\'' +
                ", name='" + name + '\'' +
                ", testWillModifier=" + testWillModifier +
                ", testStrengthModifier=" + testStrengthModifier +
                ", horror=" + horror +
                ", damage=" + damage +
                ", toughnessBase=" + toughnessBase +
                ", toughnessModifier=" + toughnessModifier +
                '}';
    }
}