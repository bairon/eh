package com.eldritch.ability.runtime;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A resolved, ready-to-apply side effect produced by an {@link EffectExecutor}.
 *
 * Side effects are anything that needs to escape the {@link ResolutionContext} and touch
 * outer game state (move an entity, grant a reroll, etc). They are intentionally inert
 * descriptors so the {@link StateApplier} (or a test) can decide how to apply them.
 */
public final class ResolvedSideEffect {

    private final String abilityId;
    private final String operation;
    private final Map<String, Object> payload;

    public ResolvedSideEffect(String abilityId, String operation, Map<String, Object> payload) {
        this.abilityId = abilityId;
        this.operation = operation;
        this.payload = Collections.unmodifiableMap(new LinkedHashMap<>(payload == null
                ? Collections.emptyMap()
                : payload));
    }

    public String getAbilityId() {
        return abilityId;
    }

    public String getOperation() {
        return operation;
    }

    public Map<String, Object> getPayload() {
        return payload;
    }

    @Override
    public String toString() {
        return "ResolvedSideEffect{"
                + "abilityId='" + abilityId + '\''
                + ", operation='" + operation + '\''
                + ", payload=" + payload
                + '}';
    }
}
