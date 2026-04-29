package com.eldritch.ability.rule;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Declarative description of <em>when</em> an ability fires.
 *
 * <p>A trigger matches a {@link com.eldritch.ability.event.DomainEvent} when:</p>
 * <ol>
 *   <li>its {@link #getEventType()} equals the event type, and</li>
 *   <li>every entry in {@link #getConditions()} has a value-equal counterpart on the
 *       event's attribute map.</li>
 * </ol>
 *
 * <p>Conditions intentionally use simple equality matching for the MVP. Any expression
 * language (CEL/MVEL/etc.) can be layered on top later without changing call sites.</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class TriggerSpec {

    private String eventType;
    private Map<String, Object> conditions = new LinkedHashMap<>();

    public TriggerSpec() {
    }

    public TriggerSpec(String eventType, Map<String, Object> conditions) {
        this.eventType = eventType;
        this.conditions = conditions == null ? new LinkedHashMap<>() : new LinkedHashMap<>(conditions);
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public Map<String, Object> getConditions() {
        return conditions == null ? Collections.emptyMap() : conditions;
    }

    public void setConditions(Map<String, Object> conditions) {
        this.conditions = conditions == null ? new LinkedHashMap<>() : new LinkedHashMap<>(conditions);
    }
}
