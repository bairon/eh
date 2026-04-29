package com.eldritch.ability.runtime;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Registry of {@link EffectExecutor effect executors}, keyed by their {@code operation()}.
 *
 * Auto-populated by Spring (every {@link EffectExecutor} bean is registered) but can also
 * be constructed directly with a fixed list — useful in unit tests.
 */
@Component
public class EffectRegistry {

    private final Map<String, EffectExecutor> byOperation = new LinkedHashMap<>();

    @Autowired
    public EffectRegistry(List<EffectExecutor> executors) {
        register(executors);
    }

    public EffectRegistry() {
    }

    public final void register(List<EffectExecutor> executors) {
        if (executors == null) {
            return;
        }
        for (EffectExecutor executor : executors) {
            register(executor);
        }
    }

    public final void register(EffectExecutor executor) {
        if (executor == null) {
            return;
        }
        if (executor.operation() == null || executor.operation().isBlank()) {
            throw new IllegalArgumentException("EffectExecutor must declare a non-blank operation: "
                    + executor.getClass().getName());
        }
        EffectExecutor prev = byOperation.put(executor.operation(), executor);
        if (prev != null && prev != executor) {
            throw new IllegalStateException("Duplicate EffectExecutor for operation '"
                    + executor.operation() + "': " + prev.getClass().getName()
                    + " vs " + executor.getClass().getName());
        }
    }

    public Optional<EffectExecutor> find(String operation) {
        return Optional.ofNullable(byOperation.get(operation));
    }

    public Set<String> supportedOperations() {
        return Collections.unmodifiableSet(byOperation.keySet());
    }
}
