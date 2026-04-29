package com.eldritch.ability.event;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Minimal {@link DomainEvent} implementation used both internally and by call sites that
 * just need to publish a free-form event without declaring a dedicated class.
 *
 * <p>Use {@link #builder(String)} for readable construction.</p>
 */
public final class SimpleDomainEvent implements DomainEvent {

    private final String eventType;
    private final Map<String, Object> attributes;

    private SimpleDomainEvent(String eventType, Map<String, Object> attributes) {
        this.eventType = eventType;
        this.attributes = Collections.unmodifiableMap(attributes);
    }

    @Override
    public String getEventType() {
        return eventType;
    }

    @Override
    public Map<String, Object> getAttributes() {
        return attributes;
    }

    public static Builder builder(String eventType) {
        return new Builder(eventType);
    }

    public static SimpleDomainEvent of(String eventType, Map<String, Object> attributes) {
        return new SimpleDomainEvent(eventType, new LinkedHashMap<>(attributes));
    }

    public static final class Builder {
        private final String eventType;
        private final Map<String, Object> attributes = new LinkedHashMap<>();

        private Builder(String eventType) {
            if (eventType == null || eventType.isBlank()) {
                throw new IllegalArgumentException("eventType is required");
            }
            this.eventType = eventType;
        }

        public Builder attr(String key, Object value) {
            attributes.put(key, value);
            return this;
        }

        public Builder attrs(Map<String, Object> values) {
            if (values != null) {
                attributes.putAll(values);
            }
            return this;
        }

        public SimpleDomainEvent build() {
            return new SimpleDomainEvent(eventType, attributes);
        }
    }
}
