package com.eldritch.logic;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * UI-facing description of one possible action in current game state.
 */
public class ActionOption {
    private final String id;
    private final String label;
    private final boolean enabled;
    private final String reasonIfDisabled;
    private final Map<String, Object> payload;

    public ActionOption(String id, String label, boolean enabled, String reasonIfDisabled, Map<String, Object> payload) {
        this.id = id;
        this.label = label;
        this.enabled = enabled;
        this.reasonIfDisabled = reasonIfDisabled;
        this.payload = payload == null ? Collections.emptyMap() : new LinkedHashMap<>(payload);
    }

    public static ActionOption enabled(String id, String label) {
        return new ActionOption(id, label, true, null, Collections.emptyMap());
    }

    public static ActionOption disabled(String id, String label, String reasonIfDisabled) {
        return new ActionOption(id, label, false, reasonIfDisabled, Collections.emptyMap());
    }

    public String getId() {
        return id;
    }

    public String getLabel() {
        return label;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getReasonIfDisabled() {
        return reasonIfDisabled;
    }

    public Map<String, Object> getPayload() {
        return Collections.unmodifiableMap(payload);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("label", label);
        out.put("enabled", enabled);
        out.put("reasonIfDisabled", reasonIfDisabled);
        out.put("payload", payload);
        return out;
    }
}

