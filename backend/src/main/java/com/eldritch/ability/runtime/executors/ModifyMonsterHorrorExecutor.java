package com.eldritch.ability.runtime.executors;

import com.eldritch.ability.combat.CombatSnapshot;
import com.eldritch.ability.rule.EffectSpec;
import com.eldritch.ability.runtime.EffectExecutor;
import com.eldritch.ability.runtime.ResolutionContext;
import com.eldritch.ability.runtime.Stacking;
import org.springframework.stereotype.Component;

/**
 * Mutates the monster's effective {@code horror} value during a combat resolution.
 *
 * <p>Used by abilities such as Diana's "ужас монстров снижается до 1": rule sets
 * {@code stacking=SET_TO}, {@code value=1} and the executor clamps {@code currentHorror}
 * to that value.</p>
 *
 * <p>If the resolution context has no {@link CombatSnapshot} (event was misrouted) the
 * executor is a no-op so a misconfigured rule cannot crash the engine.</p>
 */
@Component
public class ModifyMonsterHorrorExecutor implements EffectExecutor {

    @Override
    public String operation() {
        return "modify_monster_horror";
    }

    @Override
    public void apply(EffectSpec spec, ResolutionContext context) {
        context.combat().ifPresent(snapshot -> {
            int next = Stacking.combine(
                    snapshot.getCurrentHorror(),
                    spec.getStacking(),
                    Stacking.toNumber(spec.getValue()));
            snapshot.setCurrentHorror(next);
        });
    }
}
