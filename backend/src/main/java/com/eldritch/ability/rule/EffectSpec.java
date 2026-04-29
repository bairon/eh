package com.eldritch.ability.rule;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Declarative description of <em>what</em> an ability does once it fires.
 *
 * <p>The MVP treats an effect as {@code (operation, payload)} — the operation is a key into
 * the {@link com.eldritch.ability.runtime.EffectExecutor effect registry}, the payload is
 * a free-form parameter map.</p>
 *
 * <p>Stacking is described declaratively via {@link #getStacking()} (e.g.
 * {@code SET_TO}, {@code DELTA}, {@code MIN}, {@code MAX}); executors interpret the value
 * accordingly. This keeps each operation small and lets us describe abilities such as
 * "set monster horror to 1" or "+2 to skill pool" using the same primitives.</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class EffectSpec {

    /** Operation key (e.g. {@code modify_monster_horror}). */
    private String operation;
    /** Optional logical target (e.g. {@code monster}, {@code investigator}). */
    private String target;
    /** Numeric value or expression for the effect (interpretation per operation). */
    private Object value;
    /** Stacking strategy: {@code SET_TO}, {@code DELTA}, {@code MIN}, {@code MAX}. */
    private String stacking = "SET_TO";
    /** Optional duration (e.g. {@code COMBAT}); INSTANT by default. */
    private String duration = "INSTANT";
    /** Free-form additional payload that an executor may consume. */
    private Map<String, Object> payload = new LinkedHashMap<>();

    public EffectSpec() {
    }

    public String getOperation() {
        return operation;
    }

    public void setOperation(String operation) {
        this.operation = operation;
    }

    public String getTarget() {
        return target;
    }

    public void setTarget(String target) {
        this.target = target;
    }

    public Object getValue() {
        return value;
    }

    public void setValue(Object value) {
        this.value = value;
    }

    public String getStacking() {
        return stacking == null || stacking.isBlank() ? "SET_TO" : stacking;
    }

    public void setStacking(String stacking) {
        this.stacking = stacking;
    }

    public String getDuration() {
        return duration == null || duration.isBlank() ? "INSTANT" : duration;
    }

    public void setDuration(String duration) {
        this.duration = duration;
    }

    public Map<String, Object> getPayload() {
        return payload == null ? Collections.emptyMap() : payload;
    }

    public void setPayload(Map<String, Object> payload) {
        this.payload = payload == null ? new LinkedHashMap<>() : new LinkedHashMap<>(payload);
    }
}
