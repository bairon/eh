package com.eldritch.ability.rule;

/**
 * Thrown when a loaded {@link AbilityRule} fails schema-level validation. The
 * {@link com.eldritch.ability.rule.AbilityRuleService} skips invalid rules and logs the
 * exception instead of failing application start-up — but tests can throw this directly
 * to assert misconfiguration handling.
 */
public class AbilityRuleValidationException extends RuntimeException {
    public AbilityRuleValidationException(String message) {
        super(message);
    }
}
