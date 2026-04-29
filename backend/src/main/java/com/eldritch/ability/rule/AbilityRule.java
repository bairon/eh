package com.eldritch.ability.rule;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Declarative ability definition loaded from JSON.
 *
 * <p>Shape:</p>
 * <pre>{@code
 * {
 *   "abilityId":           "diana.cult-deserter.combat",
 *   "ownerInvestigatorId": "diana",
 *   "description":         "Снижает ужас монстров до 1 в боевом контакте.",
 *   "priority":            100,
 *   "triggers": [
 *     { "eventType": "combat.horror.calculate",
 *       "conditions": { "investigatorId": "diana" } }
 *   ],
 *   "effects": [
 *     { "operation": "modify_monster_horror",
 *       "stacking":  "SET_TO",
 *       "value":     1 }
 *   ]
 * }
 * }</pre>
 *
 * <p>{@link #getPriority()} drives the deterministic sort order used by the engine when
 * multiple rules match the same event. Higher priorities run later (so they can override
 * earlier {@code DELTA} effects with a final {@code SET_TO}).</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class AbilityRule {

    private String abilityId;
    private String ownerInvestigatorId;
    private String description;
    /** "triggered" (default) or "manual_action". */
    private String activationType = "triggered";
    /** Required for manual_action rules, used by UI/action routing. */
    private String actionKey;
    private int priority = 0;
    private List<TriggerSpec> triggers = new ArrayList<>();
    private List<EffectSpec> effects = new ArrayList<>();

    public AbilityRule() {
    }

    public String getAbilityId() {
        return abilityId;
    }

    public void setAbilityId(String abilityId) {
        this.abilityId = abilityId;
    }

    public String getOwnerInvestigatorId() {
        return ownerInvestigatorId;
    }

    public void setOwnerInvestigatorId(String ownerInvestigatorId) {
        this.ownerInvestigatorId = ownerInvestigatorId;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getActivationType() {
        return activationType == null || activationType.isBlank() ? "triggered" : activationType;
    }

    public void setActivationType(String activationType) {
        this.activationType = activationType;
    }

    public boolean isManualActivation() {
        return "manual_action".equalsIgnoreCase(getActivationType());
    }

    public String getActionKey() {
        return actionKey;
    }

    public void setActionKey(String actionKey) {
        this.actionKey = actionKey;
    }

    public int getPriority() {
        return priority;
    }

    public void setPriority(int priority) {
        this.priority = priority;
    }

    public List<TriggerSpec> getTriggers() {
        return triggers == null ? Collections.emptyList() : triggers;
    }

    public void setTriggers(List<TriggerSpec> triggers) {
        this.triggers = triggers == null ? new ArrayList<>() : new ArrayList<>(triggers);
    }

    public List<EffectSpec> getEffects() {
        return effects == null ? Collections.emptyList() : effects;
    }

    public void setEffects(List<EffectSpec> effects) {
        this.effects = effects == null ? new ArrayList<>() : new ArrayList<>(effects);
    }

    @Override
    public String toString() {
        return "AbilityRule{"
                + "abilityId='" + abilityId + '\''
                + ", ownerInvestigatorId='" + ownerInvestigatorId + '\''
                + ", activationType='" + activationType + '\''
                + ", actionKey='" + actionKey + '\''
                + ", priority=" + priority
                + ", triggers=" + (triggers == null ? 0 : triggers.size())
                + ", effects=" + (effects == null ? 0 : effects.size())
                + '}';
    }
}
