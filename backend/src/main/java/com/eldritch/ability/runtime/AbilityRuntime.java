package com.eldritch.ability.runtime;

import com.eldritch.ability.check.CheckContext;
import com.eldritch.ability.combat.CombatSnapshot;
import com.eldritch.ability.event.DomainEvent;
import org.springframework.stereotype.Component;

/**
 * Single Spring-managed entry point for callers that want to publish an event and let the
 * runtime do the rest (match -> apply effects -> apply side effects).
 *
 * <p>This is the type you inject from {@code EhLogic}/combat code; it intentionally hides
 * the {@link TriggerEngine} / {@link StateApplier} split so call sites stay short.</p>
 */
@Component
public class AbilityRuntime {

    private final TriggerEngine triggerEngine;
    private final StateApplier stateApplier;

    public AbilityRuntime(TriggerEngine triggerEngine, StateApplier stateApplier) {
        this.triggerEngine = triggerEngine;
        this.stateApplier = stateApplier;
    }

    public ResolutionContext publish(DomainEvent event) {
        ResolutionContext context = triggerEngine.resolve(event, null, null);
        stateApplier.apply(context);
        return context;
    }

    public ResolutionContext publish(DomainEvent event, CombatSnapshot combat) {
        ResolutionContext context = triggerEngine.resolve(event, combat, null);
        stateApplier.apply(context);
        return context;
    }

    public ResolutionContext publish(DomainEvent event, CheckContext check) {
        ResolutionContext context = triggerEngine.resolve(event, null, check);
        stateApplier.apply(context);
        return context;
    }

    public void applySideEffects(ResolutionContext context,
                                 com.eldritch.logic.EhState state,
                                 java.util.List<? extends com.eldritch.logic.player.GamePlayer> agents) {
        if (stateApplier != null && context != null) {
            stateApplier.apply(context, state, agents);
        }
    }
}
