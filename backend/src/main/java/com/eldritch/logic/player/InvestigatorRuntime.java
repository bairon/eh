package com.eldritch.logic.player;

import com.eldritch.investigator.InvestigatorTemplate;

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

    /** Значения с листа следователя; вызывать при старте партии / смене листа. */
    default void syncSkillBasesFromTemplate(InvestigatorTemplate template) {
    }

    /**
     * {@code true}, если базовые кубы навыков уже скопированы с листа (после {@link #syncSkillBasesFromTemplate}).
     * Пока {@code false}, логика может подставлять значения из {@link InvestigatorTemplate} по id следователя.
     */
    default boolean isSkillBaseSheetSynced() {
        return false;
    }

    default int getBaseLore() {
        return 0;
    }

    default int getBonusLore() {
        return 0;
    }

    default int getEffectiveLore() {
        return getBaseLore() + getBonusLore();
    }

    default int getBaseInfluence() {
        return 0;
    }

    default int getBonusInfluence() {
        return 0;
    }

    default int getEffectiveInfluence() {
        return getBaseInfluence() + getBonusInfluence();
    }

    default int getBaseObservation() {
        return 0;
    }

    default int getBonusObservation() {
        return 0;
    }

    default int getEffectiveObservation() {
        return getBaseObservation() + getBonusObservation();
    }

    default int getBaseStrength() {
        return 0;
    }

    default int getBonusStrength() {
        return 0;
    }

    default int getEffectiveStrength() {
        return getBaseStrength() + getBonusStrength();
    }

    default int getBaseWill() {
        return 0;
    }

    default int getBonusWill() {
        return 0;
    }

    default int getEffectiveWill() {
        return getBaseWill() + getBonusWill();
    }

    /**
     * Добавить бонусные кубы к навыку (контакты {@code improve_skill} / {@code improve_any_skill}).
     * {@code skillKey}: lore, influence, observation, strength, will.
     */
    default void addSkillBonus(String skillKey, int delta) {
    }

    /** Обнулить только бонусы (база с листа не трогается). */
    default void resetSkillBonuses() {
    }
}
