package com.eldritch.ability.runtime.executors;

import com.eldritch.ability.rule.EffectSpec;
import com.eldritch.ability.runtime.EffectExecutor;
import com.eldritch.ability.runtime.ResolutionContext;
import com.eldritch.ability.runtime.Stacking;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Adds (or sets) a delta in the skill dice pool tracked on the {@link ResolutionContext}.
 *
 * <p>The current pool is stored as an attribute keyed by skill name (e.g.
 * {@code skill_pool.strength = 4}). Effects can target a specific skill via
 * {@code spec.payload.skill = "strength"} or {@code spec.target = "strength"}.</p>
 *
 * <p>This executor does not roll dice — it only modifies the input pool size that the
 * caller (combat resolver, asset bonus, etc.) will use when rolling.</p>
 */
@Component
public class ModifySkillPoolExecutor implements EffectExecutor {

    private static final String POOL_PREFIX = "skill_pool.";

    @Override
    public String operation() {
        return "modify_skill_pool";
    }

    @Override
    public void apply(EffectSpec spec, ResolutionContext context) {
        String skill = pickSkill(spec);
        if (skill == null) {
            return;
        }
        String key = POOL_PREFIX + skill;
        Number current = (Number) context.attributes().getOrDefault(key, 0);
        int next = Stacking.combine(current.intValue(), spec.getStacking(), Stacking.toNumber(spec.getValue()));
        context.setAttribute(key, next);
    }

    private static String pickSkill(EffectSpec spec) {
        if (spec.getTarget() != null && !spec.getTarget().isBlank()) {
            return spec.getTarget().toLowerCase();
        }
        Map<String, Object> payload = spec.getPayload() == null ? new LinkedHashMap<>() : spec.getPayload();
        Object skill = payload.get("skill");
        return skill == null ? null : skill.toString().toLowerCase();
    }
}
