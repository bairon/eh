package com.eldritch.logic.player;

import java.util.List;

/**
 * Mutable per-seat investigator state the engine reads and updates during a game.
 * Separated from {@link PlayerSession} so logic can depend on this surface without
 * knowing whether input comes from console, WebSocket, or a bot.
 */
public interface InvestigatorRuntime {

    String getId();

    String getNickname();

    void setNickname(String nickname);

    String getInvestigatorId();

    void setInvestigatorId(String investigatorId);

    String getInvestigatorName();

    void setInvestigatorName(String investigatorName);

    boolean isMaster();

    void setMaster(boolean master);

    String getLocation();

    void setLocation(String location);

    String getHomeCity();

    void setHomeCity(String homeCity);

    int getMaxHealth();

    void setMaxHealth(int maxHealth);

    int getCurrentHealth();

    void setCurrentHealth(int currentHealth);

    int getMaxSanity();

    void setMaxSanity(int maxSanity);

    int getCurrentSanity();

    void setCurrentSanity(int currentSanity);

    List<String> getTickets();

    List<String> getClues();

    List<String> getAssets();

    List<String> getSpells();

    /** Condition card ids (e.g. from contacts / mythos); empty until gained in play. */
    List<String> getConditionIds();
}
