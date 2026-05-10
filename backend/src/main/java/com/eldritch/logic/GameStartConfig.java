package com.eldritch.logic;

public class GameStartConfig {
    private final String ancientId;
    private final boolean allowDuplicateInvestigators;

    public GameStartConfig(String ancientId, boolean allowDuplicateInvestigators) {
        this.ancientId = ancientId;
        this.allowDuplicateInvestigators = allowDuplicateInvestigators;
    }

    public String getAncientId() {
        return ancientId;
    }

    public boolean isAllowDuplicateInvestigators() {
        return allowDuplicateInvestigators;
    }
}

