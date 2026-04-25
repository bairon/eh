package com.eldritch.lobby;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * {@code eldritch.agents.*} — таймаут ввода и <em>опциональные</em> подписи, если у агента ещё нет данных из
 * {@code investigators.properties} (см. {@code AgentInvestigatorLocationService}).
 */
@Component
@ConfigurationProperties(prefix = "eldritch.agents")
public class EldritchAgentsProperties {

    /**
     * How long the game thread waits for an agent to answer a prompt (seconds).
     */
    private int actionTimeoutSeconds = 999;

    /**
     * Default "current location" label for agents (until overridden).
     */
    private String defaultLocation = "";

    /**
     * Default home / starting city label for agents (исходный город).
     */
    private String defaultHomeCity = "";

    public int getActionTimeoutSeconds() {
        return actionTimeoutSeconds;
    }

    public void setActionTimeoutSeconds(int actionTimeoutSeconds) {
        this.actionTimeoutSeconds = actionTimeoutSeconds;
    }

    public String getDefaultLocation() {
        return defaultLocation;
    }

    public void setDefaultLocation(String defaultLocation) {
        this.defaultLocation = defaultLocation;
    }

    public String getDefaultHomeCity() {
        return defaultHomeCity;
    }

    public void setDefaultHomeCity(String defaultHomeCity) {
        this.defaultHomeCity = defaultHomeCity;
    }
}
