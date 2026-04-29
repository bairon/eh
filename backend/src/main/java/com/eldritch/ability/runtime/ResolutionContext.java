package com.eldritch.ability.runtime;

import com.eldritch.ability.check.CheckContext;
import com.eldritch.ability.combat.CombatSnapshot;
import com.eldritch.ability.event.DomainEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Scratchpad threaded through a single {@code event -> matched rules -> resolved effects}
 * cycle. Effects mutate the context (instead of game state directly), which lets the engine:
 *
 * <ul>
 *   <li>apply effects in deterministic priority order,</li>
 *   <li>let multiple rules cooperate (each adds modifiers, final values are recomputed),</li>
 *   <li>collect a {@link #getSideEffects() side-effect log} for the {@code StateApplier} to
 *       apply in one place.</li>
 * </ul>
 */
public class ResolutionContext {

    private final DomainEvent event;
    private final CombatSnapshot combat;
    private final CheckContext check;
    private final Map<String, Object> attributes = new LinkedHashMap<>();
    private final List<ResolvedSideEffect> sideEffects = new ArrayList<>();
    private final List<String> appliedAbilityIds = new ArrayList<>();

    public ResolutionContext(DomainEvent event) {
        this(event, null, null);
    }

    public ResolutionContext(DomainEvent event, CombatSnapshot combat) {
        this(event, combat, null);
    }

    public ResolutionContext(DomainEvent event, CombatSnapshot combat, CheckContext check) {
        this.event = event;
        this.combat = combat;
        this.check = check;
    }

    public DomainEvent getEvent() {
        return event;
    }

    public Optional<CombatSnapshot> combat() {
        return Optional.ofNullable(combat);
    }

    public Optional<CheckContext> check() {
        return Optional.ofNullable(check);
    }

    public Map<String, Object> attributes() {
        return attributes;
    }

    @SuppressWarnings("unchecked")
    public <T> T attribute(String key) {
        return (T) attributes.get(key);
    }

    public void setAttribute(String key, Object value) {
        attributes.put(key, value);
    }

    public List<ResolvedSideEffect> getSideEffects() {
        return Collections.unmodifiableList(sideEffects);
    }

    public void recordSideEffect(ResolvedSideEffect effect) {
        if (effect != null) {
            sideEffects.add(effect);
        }
    }

    public List<String> getAppliedAbilityIds() {
        return Collections.unmodifiableList(appliedAbilityIds);
    }

    public void markAbilityApplied(String abilityId) {
        if (abilityId != null && !abilityId.isBlank()) {
            appliedAbilityIds.add(abilityId);
            if (combat != null) {
                combat.recordEffect(abilityId);
            }
        }
    }
}
