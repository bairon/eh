package com.eldritch.game;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Resolved rules for one search contact card: loaded from {@code search_contacts.properties}
 * under {@code search.rule.<ancientId>.<contactId>.*} (тот же {@code ancientId}, что папка {@code search/<ancientId>/}).
 * Paired with PNG under {@code static/assets/contact/search/{ancientId}/{id}.png} ({@code ancientId} =
 * {@code ancient_ones.properties} {@code ancientoneN.id}).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class SearchContactDefinition {
    /**
     * {@code any}, {@code city}, {@code sea}, or {@code wild} (matches {@code locations.properties}
     * {@code space=city|sea|wild}).
     */
    private String requiredSpace = "any";
    /** Card text from {@code *.description} in contact rule properties. */
    private String description = "";
    /** Original localization key (e.g. {@code card.europe.contact02.rome}) before locale resolution. */
    private String descriptionKey = "";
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
    /**
     * Comma-separated effects if the investigator declines {@link #optionalOffer} (applied after choice;
     * use {@code remove_board_clue} in {@code PRE_ROLL} semantics to discard the board token without taking it).
     */
    private String optionalDecline = "";
    /**
     * Extra comma-separated effects after a successful optional acquire (e.g. {@code add_investigator_clue:random}
     * when the card grants an extra clue in addition to the researched token).
     */
    private String optionalAcceptExtra = "";
    private List<ContactEffect> onSuccessEffects = new ArrayList<>();
    private List<ContactEffect> onFailureEffects = new ArrayList<>();
    /**
     * Если заданы обе секции — после первой проверки при успехе разрешается {@link #sectionAfterFirstPass},
     * при провале {@link #sectionAfterFirstFailure} (карты «иной мир» и т.п.). Корневые
     * {@link #onSuccessEffects}/{@link #onFailureEffects} при этом не применяются к первой проверке.
     */
    private ContactCardSection sectionAfterFirstPass;
    private ContactCardSection sectionAfterFirstFailure;

    public boolean hasBranchedAfterFirstRoll() {
        return sectionAfterFirstPass != null && sectionAfterFirstFailure != null;
    }

    public ContactCardSection getSectionAfterFirstPass() {
        return sectionAfterFirstPass;
    }

    public void setSectionAfterFirstPass(ContactCardSection sectionAfterFirstPass) {
        this.sectionAfterFirstPass = sectionAfterFirstPass;
    }

    public ContactCardSection getSectionAfterFirstFailure() {
        return sectionAfterFirstFailure;
    }

    public void setSectionAfterFirstFailure(ContactCardSection sectionAfterFirstFailure) {
        this.sectionAfterFirstFailure = sectionAfterFirstFailure;
    }

    public String getRequiredSpace() {
        return requiredSpace;
    }

    public void setRequiredSpace(String requiredSpace) {
        this.requiredSpace = requiredSpace;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description != null ? description : "";
    }

    public String getDescriptionKey() {
        return descriptionKey;
    }

    public void setDescriptionKey(String descriptionKey) {
        this.descriptionKey = descriptionKey != null ? descriptionKey : "";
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

    public String getOptionalDecline() {
        return optionalDecline;
    }

    public void setOptionalDecline(String optionalDecline) {
        this.optionalDecline = optionalDecline != null ? optionalDecline : "";
    }

    public boolean hasOptionalDecline() {
        return optionalDecline != null && !optionalDecline.isBlank();
    }

    public String getOptionalAcceptExtra() {
        return optionalAcceptExtra;
    }

    public void setOptionalAcceptExtra(String optionalAcceptExtra) {
        this.optionalAcceptExtra = optionalAcceptExtra != null ? optionalAcceptExtra : "";
    }

    public boolean hasOptionalAcceptExtra() {
        return optionalAcceptExtra != null && !optionalAcceptExtra.isBlank();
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
