package com.eldritch.ability.combat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Mutable boundary object used while resolving a single boss/combat encounter between an
 * investigator and a monster.
 *
 * <p>The snapshot holds:</p>
 * <ul>
 *   <li>identity of both participants,</li>
 *   <li>the immutable base values pulled from monster definitions (horror, damage, toughness),</li>
 *   <li>"current" working values that flow through the modifier pipeline,</li>
 *   <li>an audit log of which abilities touched the snapshot — handy for debugging and tests.</li>
 * </ul>
 *
 * <p>The snapshot itself does not know how to roll dice or apply rules; it is a pure data
 * container. The {@code TriggerEngine} mutates {@code current*} fields through
 * {@link com.eldritch.ability.runtime.ResolutionContext}.</p>
 */
public class CombatSnapshot {

    private final String investigatorId;
    private final String monsterId;

    private final int baseHorror;
    private final int baseDamage;
    private final int baseToughness;

    private int currentHorror;
    private int currentDamage;
    private int currentToughness;

    private final List<String> appliedEffects = new ArrayList<>();

    public CombatSnapshot(String investigatorId,
                          String monsterId,
                          int baseHorror,
                          int baseDamage,
                          int baseToughness) {
        this.investigatorId = investigatorId;
        this.monsterId = monsterId;
        this.baseHorror = baseHorror;
        this.baseDamage = baseDamage;
        this.baseToughness = baseToughness;
        this.currentHorror = baseHorror;
        this.currentDamage = baseDamage;
        this.currentToughness = baseToughness;
    }

    public String getInvestigatorId() {
        return investigatorId;
    }

    public String getMonsterId() {
        return monsterId;
    }

    public int getBaseHorror() {
        return baseHorror;
    }

    public int getBaseDamage() {
        return baseDamage;
    }

    public int getBaseToughness() {
        return baseToughness;
    }

    public int getCurrentHorror() {
        return currentHorror;
    }

    public void setCurrentHorror(int currentHorror) {
        this.currentHorror = Math.max(0, currentHorror);
    }

    public int getCurrentDamage() {
        return currentDamage;
    }

    public void setCurrentDamage(int currentDamage) {
        this.currentDamage = Math.max(0, currentDamage);
    }

    public int getCurrentToughness() {
        return currentToughness;
    }

    public void setCurrentToughness(int currentToughness) {
        this.currentToughness = Math.max(0, currentToughness);
    }

    public List<String> getAppliedEffects() {
        return Collections.unmodifiableList(appliedEffects);
    }

    public void recordEffect(String abilityId) {
        if (abilityId != null && !abilityId.isBlank()) {
            appliedEffects.add(abilityId);
        }
    }

    @Override
    public String toString() {
        return "CombatSnapshot{"
                + "investigatorId='" + investigatorId + '\''
                + ", monsterId='" + monsterId + '\''
                + ", horror=" + currentHorror + "/" + baseHorror
                + ", damage=" + currentDamage + "/" + baseDamage
                + ", toughness=" + currentToughness + "/" + baseToughness
                + ", appliedEffects=" + appliedEffects
                + '}';
    }
}
