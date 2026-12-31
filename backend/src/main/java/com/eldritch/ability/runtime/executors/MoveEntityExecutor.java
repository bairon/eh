package com.eldritch.ability.runtime.executors;

import com.eldritch.ability.rule.EffectSpec;
import com.eldritch.ability.runtime.EffectExecutor;
import com.eldritch.ability.runtime.ResolutionContext;
import com.eldritch.ability.runtime.ResolvedSideEffect;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Records a "move entity" intent as a {@link ResolvedSideEffect}. Entity ids and the
 * destination location come from the rule's {@link EffectSpec#getPayload()} or fall back
 * to attributes copied from the originating event.
 *
 * <p>Actually moving the token on the board is the responsibility of {@code StateApplier}
 * (or, in tests, the assertion code) — keeping this executor pure means it is trivially
 * testable in isolation.</p>
 */
@Component
public class MoveEntityExecutor implements EffectExecutor {

    @Override
    public String operation() {
        return "move_entity";
    }

    @Override
    public void apply(EffectSpec spec, ResolutionContext context) {
        Map<String, Object> payload = new LinkedHashMap<>(spec.getPayload());
        if (!payload.containsKey("entityId")) {
            Object eventEntityId = context.getEvent().getAttributes().get("entityId");
            if (eventEntityId != null) {
                payload.put("entityId", eventEntityId);
            }
        }
        if (!payload.containsKey("destination") && spec.getValue() != null) {
            payload.put("destination", spec.getValue());
        }
        if (!payload.containsKey("actorId")) {
            Object invId = context.getEvent().getAttributes().get("investigatorId");
            if (invId != null) {
                payload.put("actorId", invId);
            }
        }
        context.recordSideEffect(new ResolvedSideEffect(
                (String) context.attributes().getOrDefault("__currentAbilityId", null),
                operation(),
                payload));
    }
}
