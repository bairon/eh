package com.eldritch.lobby;

import java.util.Collections;
import java.util.List;

public class AgentInfo {
    private final String id;
    private final String nickname;
    private final String investigatorId;
    private final boolean master;
    private final String location;
    private final String homeCity;
    private final int currentHealth;
    private final int maxHealth;
    private final int currentSanity;
    private final int maxSanity;
    private final List<String> tickets;
    private final List<String> clues;
    private final List<String> assets;
    private final List<String> spells;

    public AgentInfo(
            String id, String nickname, String investigatorId, boolean master, String location, String homeCity,
            int currentHealth, int maxHealth, int currentSanity, int maxSanity, List<String> tickets,
            List<String> clues, List<String> assets, List<String> spells) {
        this.id = id;
        this.nickname = nickname;
        this.investigatorId = investigatorId;
        this.master = master;
        this.location = location != null ? location : "";
        this.homeCity = homeCity != null ? homeCity : "";
        this.currentHealth = currentHealth;
        this.maxHealth = maxHealth;
        this.currentSanity = currentSanity;
        this.maxSanity = maxSanity;
        this.tickets = tickets != null ? List.copyOf(tickets) : Collections.emptyList();
        this.clues = clues != null ? List.copyOf(clues) : Collections.emptyList();
        this.assets = assets != null ? List.copyOf(assets) : Collections.emptyList();
        this.spells = spells != null ? List.copyOf(spells) : Collections.emptyList();
    }

    public String getId() {
        return id;
    }

    public String getNickname() {
        return nickname;
    }

    public String getInvestigatorId() {
        return investigatorId;
    }

    public boolean isMaster() {
        return master;
    }

    public String getLocation() {
        return location;
    }

    public String getHomeCity() {
        return homeCity;
    }

    public int getCurrentHealth() {
        return currentHealth;
    }

    public int getMaxHealth() {
        return maxHealth;
    }

    public int getCurrentSanity() {
        return currentSanity;
    }

    public int getMaxSanity() {
        return maxSanity;
    }

    public List<String> getTickets() {
        return tickets;
    }

    public List<String> getClues() {
        return clues;
    }

    public List<String> getAssets() {
        return assets;
    }

    public List<String> getSpells() {
        return spells;
    }
}
