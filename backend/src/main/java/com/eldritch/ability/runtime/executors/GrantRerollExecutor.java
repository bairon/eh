package com.eldritch.ability.runtime.executors;

import com.eldritch.ability.rule.EffectSpec;
import com.eldritch.ability.runtime.EffectExecutor;
import com.eldritch.ability.runtime.ResolutionContext;
import com.eldritch.ability.runtime.Stacking;
import org.springframework.stereotype.Component;

/**
 * Grants the investigator a number of reroll tokens for the current resolution.
 *
 * <p>Tracked as an integer counter under {@code rerolls} on the resolution context.
 * Stacks via {@code DELTA} by default (so multiple sources accumulate); a rule can
 * override with {@code "stacking": "SET_TO"} to enforce caps.</p>
 */
@Component
public class GrantRerollExecutor implements EffectExecutor {

    @Override
    public String operation() {
        return "grant_reroll";
    }

    @Override
    public void apply(EffectSpec spec, ResolutionContext context) {
        Number current = (Number) context.attributes().getOrDefault("rerolls", 0);
        String stacking = spec.getStacking() == null || "SET_TO".equals(spec.getStacking())
                ? "DELTA"
                : spec.getStacking();
        Number value = Stacking.toNumber(spec.getValue());
        if (value == null) {
            value = 1;
        }
        int next = Stacking.combine(current.intValue(), stacking, value);
        context.setAttribute("rerolls", Math.max(0, next));
    }
}
