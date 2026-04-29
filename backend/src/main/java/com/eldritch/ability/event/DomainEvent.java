package com.eldritch.ability.event;

import java.util.Map;

/**
 * Generic event consumed by the ability runtime.
 *
 * The ability engine intentionally uses a separate event abstraction from the existing
 * {@code com.eldritch.common.GameEvent} so that the runtime can stay decoupled from the
 * legacy phase machinery while it is still being built out.
 *
 * <p>An event carries a stable {@link #getEventType() type string} (e.g. {@code combat.started})
 * and a free-form attribute map used both for trigger condition matching and for effect
 * targeting. The map should be considered immutable from the trigger/effect side; mutations
 * must go through {@link com.eldritch.ability.runtime.ResolutionContext}.</p>
 */
public interface DomainEvent {

    /** Stable, dotted type string used for trigger matching, e.g. {@code combat.horror.calculate}. */
    String getEventType();

    /**
     * Read-only view of event attributes (investigator id, monster id, phase, etc.).
     * Implementations must return a non-null map.
     */
    Map<String, Object> getAttributes();

    @SuppressWarnings("unchecked")
    default <T> T getAttribute(String key) {
        return (T) getAttributes().get(key);
    }

    default String getStringAttribute(String key) {
        Object v = getAttributes().get(key);
        return v == null ? null : v.toString();
    }
}
