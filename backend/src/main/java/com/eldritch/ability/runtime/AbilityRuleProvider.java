package com.eldritch.ability.runtime;

import com.eldritch.ability.rule.AbilityRule;

import java.util.Collection;
import java.util.List;

/**
 * Source of the rule set that the {@link TriggerEngine} should consider for the current
 * resolution.
 */
public interface AbilityRuleProvider {
    List<AbilityRule> activeRules();

    /** Scoped rules for a specific investigator and their currently active conditions. */
    default List<AbilityRule> activeRulesFor(String investigatorId, Collection<String> activeConditions) {
        return activeRules();
    }
}
