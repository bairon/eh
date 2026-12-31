package com.eldritch.ability.runtime;

import com.eldritch.logic.EhState;
import com.eldritch.logic.player.GamePlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Applies the side-effect log produced during resolution to outer game state.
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

    /**
     * Applies resolved side effects directly to live {@link EhState} and {@link GamePlayer} seats.
     * Currently handles {@code move_entity} (e.g. Charlie Kane / Leo Anderson relocating an ally).
     */
    public List<ResolvedSideEffect> apply(ResolutionContext context, EhState state, List<? extends GamePlayer> agents) {
        List<ResolvedSideEffect> effects = apply(context);
        if (effects == null || effects.isEmpty() || state == null || agents == null) {
            return effects;
        }
        for (ResolvedSideEffect effect : effects) {
            if (effect == null || effect.getOperation() == null) {
                continue;
            }
            if ("move_entity".equalsIgnoreCase(effect.getOperation())) {
                applyMoveEntity(effect, state, agents);
            }
        }
        return effects;
    }

    private void applyMoveEntity(ResolvedSideEffect effect, EhState state, List<? extends GamePlayer> agents) {
        Map<String, Object> payload = effect.getPayload();
        if (payload == null) {
            return;
        }
        String entityType = payload.get("entityType") != null
                ? payload.get("entityType").toString().trim().toLowerCase(Locale.ROOT)
                : "ally";
        String entityId = payload.get("entityId") != null ? payload.get("entityId").toString().trim() : null;
        String destination = payload.get("destination") != null ? payload.get("destination").toString().trim() : null;
        String actorId = payload.get("actorId") != null ? payload.get("actorId").toString().trim() : null;

        if ("ally".equals(entityType)) {
            GamePlayer actor = findAgent(agents, actorId);
            if (actor != null && actor.getLocation() != null) {
                String dest = (destination != null && !destination.isBlank()) ? destination : actor.getLocation();
                if (entityId != null && !entityId.isBlank()) {
                    GamePlayer holder = findAgent(agents, entityId);
                    if (holder != null && holder != actor && holder.getAssets() != null) {
                        for (String aid : List.copyOf(holder.getAssets())) {
                            if (aid != null && aid.toLowerCase(Locale.ROOT).startsWith("asset")) {
                                holder.getAssets().remove(aid);
                                actor.getAssets().add(aid);
                                state.appendLog("Ally " + aid + " relocated from " + holder.getId() + " to " + actor.getId() + " at " + dest + ".");
                                return;
                            }
                        }
                    }
                } else {
                    // Pull one co-located ally from another investigator at the same space (e.g. Charlie Kane / Leo)
                    for (GamePlayer other : agents) {
                        if (other == null || other == actor || other.isEliminated() || other.isDefeated()) {
                            continue;
                        }
                        if (actor.getLocation().equalsIgnoreCase(other.getLocation()) && other.getAssets() != null) {
                            for (String aid : List.copyOf(other.getAssets())) {
                                if ("asset01".equals(aid) || "asset10".equals(aid) || "asset12".equals(aid)
                                        || "asset14".equals(aid) || "asset15".equals(aid) || "asset16".equals(aid)
                                        || "asset28".equals(aid) || "asset34".equals(aid) || "asset39".equals(aid)) {
                                    other.getAssets().remove(aid);
                                    actor.getAssets().add(aid);
                                    state.appendLog("Ally " + aid + " moved from " + other.getId() + " to " + actor.getId() + ".");
                                    return;
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static GamePlayer findAgent(List<? extends GamePlayer> agents, String id) {
        if (id == null || id.isBlank() || agents == null) {
            return null;
        }
        for (GamePlayer p : agents) {
            if (p != null && (id.equals(p.getId()) || id.equalsIgnoreCase(p.getInvestigatorId()))) {
                return p;
            }
        }
        return null;
    }
}
