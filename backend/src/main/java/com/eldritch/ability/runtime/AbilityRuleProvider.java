package com.eldritch.ability.runtime;

import com.eldritch.ability.rule.AbilityRule;

import java.util.List;

/**
 * Source of the rule set that the {@link TriggerEngine} should consider for the current
 * resolution. The MVP implementation simply returns every rule loaded from disk; future
 * implementations can scope the set per-game-session to e.g. only abilities owned by the
 * investigators currently present.
 */
public interface AbilityRuleProvider {
    List<AbilityRule> activeRules();
}
