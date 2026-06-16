package com.eldritch.logic;

/**
 * Monster token on the board (location + remaining toughness).
 */
public class BoardMonster {
    private final String instanceId;
    private final String definitionId;
    private String locationId;
    private int remainingToughness;

    public BoardMonster(String instanceId, String definitionId, String locationId, int remainingToughness) {
        this.instanceId = instanceId;
        this.definitionId = definitionId;
        this.locationId = locationId;
        this.remainingToughness = remainingToughness;
    }

    public String getInstanceId() {
        return instanceId;
    }

    public String getDefinitionId() {
        return definitionId;
    }

    public String getLocationId() {
        return locationId;
    }

    public void setLocationId(String locationId) {
        this.locationId = locationId;
    }

    public int getRemainingToughness() {
        return remainingToughness;
    }

    public void setRemainingToughness(int remainingToughness) {
        this.remainingToughness = remainingToughness;
    }

    public boolean isDefeated() {
        return remainingToughness <= 0;
    }
}
