package com.eldritch.ability.runtime;

import com.eldritch.ability.rule.EffectSpec;

/**
 * Strategy for one declarative effect operation (e.g. {@code modify_monster_horror}).
 *
 * <p>Executors translate the data-driven {@link EffectSpec} into either a mutation of the
 * {@link ResolutionContext} (and the {@link com.eldritch.ability.combat.CombatSnapshot} it
 * holds) or a {@link ResolvedSideEffect} appended to the context.</p>
 *
 * <p>Executors are looked up by {@link #operation()}. They must be stateless and safe to
 * call from any number of trigger evaluations.</p>
 */
public interface EffectExecutor {

    /** Operation key that this executor handles, e.g. {@code modify_monster_horror}. */
    String operation();

    /**
     * Apply the effect to the given context. Implementations must be idempotent w.r.t.
     * the spec (calling twice with the same spec/context state must produce the same
     * result, except for accumulating numeric stacks like {@code DELTA}).
     */
    void apply(EffectSpec spec, ResolutionContext context);
}
