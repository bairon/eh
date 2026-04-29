package com.eldritch.ability.runtime.executors;

import com.eldritch.ability.combat.CombatSnapshot;
import com.eldritch.ability.rule.EffectSpec;
import com.eldritch.ability.runtime.EffectExecutor;
import com.eldritch.ability.runtime.ResolutionContext;
import com.eldritch.ability.runtime.Stacking;
import org.springframework.stereotype.Component;

/**
 * Same shape as {@link ModifyMonsterHorrorExecutor} but for the damage check value.
 */
@Component
public class ModifyMonsterDamageExecutor implements EffectExecutor {

    @Override
    public String operation() {
        return "modify_monster_damage";
    }

    @Override
    public void apply(EffectSpec spec, ResolutionContext context) {
        context.combat().ifPresent(snapshot -> {
            int next = Stacking.combine(
                    snapshot.getCurrentDamage(),
                    spec.getStacking(),
                    Stacking.toNumber(spec.getValue()));
            snapshot.setCurrentDamage(next);
        });
    }
}
