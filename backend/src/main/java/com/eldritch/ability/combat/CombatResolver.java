package com.eldritch.ability.combat;

import com.eldritch.ability.event.EventTypes;
import com.eldritch.ability.event.SimpleDomainEvent;
import com.eldritch.ability.runtime.AbilityRuntime;
import com.eldritch.ability.runtime.ResolutionContext;
import org.springframework.stereotype.Component;

/**
 * Thin orchestrator that runs the {@code combat.started -> combat.horror.calculate ->
 * combat.damage.calculate} pipeline against the ability runtime and returns the populated
 * {@link CombatSnapshot}.
 *
 * <p>This is the part of the engine that turns "monster has these base values" into
 * "monster has these effective values for this particular investigator", taking every
 * ability rule into account along the way. Dice rolling and HP/sanity application are
 * intentionally left to higher layers; the resolver returns numbers, not outcomes.</p>
 */
@Component
public class CombatResolver {

    private final AbilityRuntime runtime;

    public CombatResolver(AbilityRuntime runtime) {
        this.runtime = runtime;
    }

    /**
     * Runs the modifier pipeline and returns the snapshot mutated by all matching
     * abilities. Callers may inspect {@link CombatSnapshot#getCurrentHorror()} /
     * {@link CombatSnapshot#getCurrentDamage()} for the values to test against.
     */
    public CombatSnapshot resolve(String investigatorId,
                                  String monsterId,
                                  int baseHorror,
                                  int baseDamage,
                                  int baseToughness) {
        CombatSnapshot snapshot = new CombatSnapshot(
                investigatorId, monsterId, baseHorror, baseDamage, baseToughness);

        runtime.publish(SimpleDomainEvent.builder(EventTypes.COMBAT_STARTED)
                .attr("investigatorId", investigatorId)
                .attr("monsterId", monsterId)
                .build(), snapshot);

        runtime.publish(SimpleDomainEvent.builder(EventTypes.COMBAT_HORROR_CALCULATE)
                .attr("investigatorId", investigatorId)
                .attr("monsterId", monsterId)
                .attr("baseHorror", baseHorror)
                .build(), snapshot);

        runtime.publish(SimpleDomainEvent.builder(EventTypes.COMBAT_DAMAGE_CALCULATE)
                .attr("investigatorId", investigatorId)
                .attr("monsterId", monsterId)
                .attr("baseDamage", baseDamage)
                .build(), snapshot);

        return snapshot;
    }

    /** Convenience: resolve an action.started event without a combat snapshot. */
    public ResolutionContext resolveActionStarted(String investigatorId, String action) {
        return runtime.publish(SimpleDomainEvent.builder(EventTypes.ACTION_STARTED)
                .attr("investigatorId", investigatorId)
                .attr("action", action)
                .build());
    }

    /** Convenience: resolve an action.completed event without a combat snapshot. */
    public ResolutionContext resolveActionCompleted(String investigatorId, String action) {
        return runtime.publish(SimpleDomainEvent.builder(EventTypes.ACTION_COMPLETED)
                .attr("investigatorId", investigatorId)
                .attr("action", action)
                .build());
    }

    /** Action event with live game state so side effects (e.g. move_entity) actually apply. */
    public ResolutionContext resolveActionStarted(String investigatorId, String action,
                                                  com.eldritch.logic.EhState state,
                                                  java.util.List<? extends com.eldritch.logic.player.GamePlayer> agents) {
        ResolutionContext ctx = runtime.publish(SimpleDomainEvent.builder(EventTypes.ACTION_STARTED)
                .attr("investigatorId", investigatorId)
                .attr("action", action)
                .build());
        runtime.applySideEffects(ctx, state, agents);
        return ctx;
    }

    public ResolutionContext resolveActionCompleted(String investigatorId, String action,
                                                    com.eldritch.logic.EhState state,
                                                    java.util.List<? extends com.eldritch.logic.player.GamePlayer> agents) {
        ResolutionContext ctx = runtime.publish(SimpleDomainEvent.builder(EventTypes.ACTION_COMPLETED)
                .attr("investigatorId", investigatorId)
                .attr("action", action)
                .build());
        runtime.applySideEffects(ctx, state, agents);
        return ctx;
    }
}
