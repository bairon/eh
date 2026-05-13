package com.eldritch.game;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Resolved rules for one search contact card: loaded from {@code search_contacts.properties}
 * under {@code search.rule.<NN>.<contactId>.*} ({@code NN} = колода древнего / папка {@code search/NN/}).
 * Paired with PNG
 * under {@code static/assets/contact/search/{deck}/{id}.png}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class SearchContactDefinition {
    /**
     * {@code any}, {@code city}, {@code sea}, or {@code wild} (matches {@code locations.properties}
     * {@code space=city|sea|wild}).
     */
    private String requiredSpace = "any";
    /** Skill key: lore, influence, observation, strength, will. */
    private String skill = "observation";
    private int diceBonus;
    private int successesRequired = 1;
    /** Effects applied after space check, before the skill roll (e.g. immediate clue pickup). */
    private List<ContactEffect> preRollEffects = new ArrayList<>();
    /** If true, skip the skill check and apply {@link #onSuccessEffects} only. */
    private boolean skipSkillCheck;
    /**
     * Optional follow-up choice instead of a normal check (see {@link SearchContactOptionalOfferParser}).
     * Example: {@code ?acquire(dark_pact&&ttka_halot)}.
     */
    private String optionalOffer = "";
    private List<ContactEffect> onSuccessEffects = new ArrayList<>();
    private List<ContactEffect> onFailureEffects = new ArrayList<>();

    public String getRequiredSpace() {
        return requiredSpace;
    }

    public void setRequiredSpace(String requiredSpace) {
        this.requiredSpace = requiredSpace;
    }

    public String getSkill() {
        return skill;
    }

    public void setSkill(String skill) {
        this.skill = skill;
    }

    public int getDiceBonus() {
        return diceBonus;
    }

    public void setDiceBonus(int diceBonus) {
        this.diceBonus = diceBonus;
    }

    public int getSuccessesRequired() {
        return successesRequired;
    }

    public void setSuccessesRequired(int successesRequired) {
        this.successesRequired = successesRequired;
    }

    public List<ContactEffect> getPreRollEffects() {
        return preRollEffects;
    }

    public void setPreRollEffects(List<ContactEffect> preRollEffects) {
        this.preRollEffects = preRollEffects != null ? preRollEffects : new ArrayList<>();
    }

    public boolean isSkipSkillCheck() {
        return skipSkillCheck;
    }

    public void setSkipSkillCheck(boolean skipSkillCheck) {
        this.skipSkillCheck = skipSkillCheck;
    }

    public String getOptionalOffer() {
        return optionalOffer;
    }

    public void setOptionalOffer(String optionalOffer) {
        this.optionalOffer = optionalOffer != null ? optionalOffer : "";
    }

    public boolean hasOptionalOffer() {
        return optionalOffer != null && !optionalOffer.isBlank();
    }

    public List<ContactEffect> getOnSuccessEffects() {
        return onSuccessEffects;
    }

    public void setOnSuccessEffects(List<ContactEffect> onSuccessEffects) {
        this.onSuccessEffects = onSuccessEffects != null ? onSuccessEffects : new ArrayList<>();
    }

    public List<ContactEffect> getOnFailureEffects() {
        return onFailureEffects;
    }

    public void setOnFailureEffects(List<ContactEffect> onFailureEffects) {
        this.onFailureEffects = onFailureEffects != null ? onFailureEffects : new ArrayList<>();
    }
}
