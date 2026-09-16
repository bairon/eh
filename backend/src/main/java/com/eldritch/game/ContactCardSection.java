package com.eldritch.game;

import java.util.ArrayList;
import java.util.List;

/**
 * Вторая или третья секция карты контакта «иной мир»: после первой проверки либо «успех первой»
 * (жёлтая колонка), либо «провал первой» (красная). Содержит свою проверку и/или эффекты.
 */
public class ContactCardSection {

    private String description = "";
    private String skill = "observation";
    private int diceBonus;
    private int successesRequired = 1;
    private boolean skipSkillCheck;
    private List<ContactEffect> preRollEffects = new ArrayList<>();
    private List<ContactEffect> onSuccessEffects = new ArrayList<>();
    private List<ContactEffect> onFailureEffects = new ArrayList<>();

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description != null ? description : "";
    }

    public String getSkill() {
        return skill;
    }

    public void setSkill(String skill) {
        this.skill = skill != null ? skill : "observation";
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

    public boolean isSkipSkillCheck() {
        return skipSkillCheck;
    }

    public void setSkipSkillCheck(boolean skipSkillCheck) {
        this.skipSkillCheck = skipSkillCheck;
    }

    public List<ContactEffect> getPreRollEffects() {
        return preRollEffects;
    }

    public void setPreRollEffects(List<ContactEffect> preRollEffects) {
        this.preRollEffects = preRollEffects != null ? preRollEffects : new ArrayList<>();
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
