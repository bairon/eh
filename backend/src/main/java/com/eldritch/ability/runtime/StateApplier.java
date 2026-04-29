package com.eldritch.ability.runtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Applies the side-effect log produced during resolution to outer game state.
 *
 * <p>For the MVP this only logs and exposes the resolved effects so unit tests and the
 * rest of the system can pick them up directly off the {@link ResolutionContext}. Concrete
 * application (moving tokens, granting items, etc.) is intentionally left to future
 * iterations once the relevant game-state classes are wired up.</p>
 */
@Component
public class StateApplier {

    private static final Logger log = LoggerFactory.getLogger(StateApplier.class);

    public List<ResolvedSideEffect> apply(ResolutionContext context) {
        List<ResolvedSideEffect> effects = context.getSideEffects();
        if (log.isDebugEnabled() && !effects.isEmpty()) {
            log.debug("Applying {} side effect(s) for event {}: {}",
                    effects.size(),
                    context.getEvent().getEventType(),
                    effects);
        }
        return effects;
    }
}
