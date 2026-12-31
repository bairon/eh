package com.eldritch.lobby;

import com.eldritch.investigator.InvestigatorTemplate;
import com.eldritch.logic.Interraction;
import com.eldritch.logic.player.GamePlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Default lobby seat: {@link GamePlayer} with shared mutable investigator fields.
 * Transport-specific subclasses implement {@link #requestInteraction}.
 */
public abstract class EhAgent implements GamePlayer {
    protected final String id;
    protected String nickname;
    protected String investigatorId;
    protected String investigatorName;
    protected boolean master;
    /**
     * Текущая клетка (id из {@code locations.properties}, см. {@code AgentInvestigatorLocationService}).
     * До/после выбора следователя — из {@code investigators.properties} {@code investigator*.location}.
     */
    protected String location;
    /**
     * Стартовая локация следователя (id из {@code investigators.properties} и {@code locations.properties},
     * см. {@code AgentInvestigatorLocationService}).
     */
    protected String homeCity;

    /** Max / current stamina (здоровье); 0 until an investigator is chosen. */
    protected int maxHealth;
    protected int currentHealth;
    /** Max / current sanity (рассудок). */
    protected int maxSanity;
    protected int currentSanity;
    /** Acquired travel tickets only (виртуальный банк — не отображаем несобранные). */
    protected final List<String> tickets = new ArrayList<>();
    /** Investigator starting possessions loaded during server initialization. */
    protected final List<String> clues = new ArrayList<>();
    protected final List<String> assets = new ArrayList<>();
    protected final List<String> spells = new ArrayList<>();
    /** Gained condition cards (ids from {@code conditions.properties}). */
    protected final List<String> conditionIds = new ArrayList<>();

    /** Значения навыков с листа следователя (см. {@link #syncSkillBasesFromTemplate}). */
    protected int baseLore;
    protected int baseInfluence;
    protected int baseObservation;
    protected int baseStrength;
    protected int baseWill;
    /** Дополнительные кубы от эффектов в партии ({@code improve_skill} и т.д.). */
    protected int bonusLore;
    protected int bonusInfluence;
    protected int bonusObservation;
    protected int bonusStrength;
    protected int bonusWill;

    /** Жетоны фокуса (0..1 на сыщика). */
    protected int focusTokens;
    /** Состояние поражения / выбывания. */
    protected boolean defeated;
    protected String defeatCause;
    protected boolean eliminated;
    /** Фишка задержана (лежит набок). */
    protected boolean delayedToken;
    /** Имущество, оставшееся на листе побеждённого для контакта другого сыщика. */
    protected final List<String> retainedAssets = new ArrayList<>();
    protected final List<String> retainedSpells = new ArrayList<>();
    protected final List<String> retainedClues = new ArrayList<>();
    protected final List<String> retainedTickets = new ArrayList<>();
    /** Особые действия компонентов, использованные в текущем раунде. */
    protected final java.util.Set<String> usedComponentActionsThisRound = new java.util.LinkedHashSet<>();
    /** Артефакты в руке (id из {@code artifacts.properties}). */
    protected final List<String> artifacts = new ArrayList<>();
    /** Перевёрнутые заклинания (id из {@code spells.properties}). */
    protected final List<String> flippedSpellIds = new ArrayList<>();

    private boolean skillBasesFromSheetApplied;

    @Override
    public abstract CompletableFuture<String> requestInteraction(Interraction interaction);

    public EhAgent(String id) {
        this.id = id;
    }

    public String getId() {
        return id;
    }

    public String getInvestigatorId() {
        return investigatorId;
    }

    public void setInvestigatorId(String investigatorId) {
        String next = investigatorId == null ? null : investigatorId.trim();
        if (Objects.equals(this.investigatorId, next)) {
            return;
        }
        this.investigatorId = next;
        clearSkillRuntimeForInvestigatorChange();
    }

    private void clearSkillRuntimeForInvestigatorChange() {
        baseLore = baseInfluence = baseObservation = baseStrength = baseWill = 0;
        bonusLore = bonusInfluence = bonusObservation = bonusStrength = bonusWill = 0;
        skillBasesFromSheetApplied = false;
    }

    @Override
    public boolean isSkillBaseSheetSynced() {
        return skillBasesFromSheetApplied;
    }

    public String getInvestigatorName() {
        return investigatorName;
    }

    public void setInvestigatorName(String investigatorName) {
        this.investigatorName = investigatorName;
    }

    public String getNickname() {
        return nickname;
    }

    public void setNickname(String nickname) {
        this.nickname = nickname;
    }

    public boolean isMaster() {
        return master;
    }

    public void setMaster(boolean master) {
        this.master = master;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public String getHomeCity() {
        return homeCity;
    }

    public void setHomeCity(String homeCity) {
        this.homeCity = homeCity;
    }

    public int getMaxHealth() {
        return maxHealth;
    }

    public void setMaxHealth(int maxHealth) {
        this.maxHealth = maxHealth;
    }

    public int getCurrentHealth() {
        return currentHealth;
    }

    public void setCurrentHealth(int currentHealth) {
        this.currentHealth = currentHealth;
    }

    public int getMaxSanity() {
        return maxSanity;
    }

    public void setMaxSanity(int maxSanity) {
        this.maxSanity = maxSanity;
    }

    public int getCurrentSanity() {
        return currentSanity;
    }

    public void setCurrentSanity(int currentSanity) {
        this.currentSanity = currentSanity;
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

    @Override
    public List<String> getConditionIds() {
        return conditionIds;
    }

    @Override
    public void syncSkillBasesFromTemplate(InvestigatorTemplate t) {
        if (t == null) {
            return;
        }
        baseLore = t.getLore();
        baseInfluence = t.getInfluence();
        baseObservation = t.getObservation();
        baseStrength = t.getStrength();
        baseWill = t.getWill();
        skillBasesFromSheetApplied = true;
    }

    @Override
    public int getBaseLore() {
        return baseLore;
    }

    @Override
    public int getBonusLore() {
        return bonusLore;
    }

    @Override
    public int getEffectiveLore() {
        return baseLore + bonusLore;
    }

    @Override
    public int getBaseInfluence() {
        return baseInfluence;
    }

    @Override
    public int getBonusInfluence() {
        return bonusInfluence;
    }

    @Override
    public int getEffectiveInfluence() {
        return baseInfluence + bonusInfluence;
    }

    @Override
    public int getBaseObservation() {
        return baseObservation;
    }

    @Override
    public int getBonusObservation() {
        return bonusObservation;
    }

    @Override
    public int getEffectiveObservation() {
        return baseObservation + bonusObservation;
    }

    @Override
    public int getBaseStrength() {
        return baseStrength;
    }

    @Override
    public int getBonusStrength() {
        return bonusStrength;
    }

    @Override
    public int getEffectiveStrength() {
        return baseStrength + bonusStrength;
    }

    @Override
    public int getBaseWill() {
        return baseWill;
    }

    @Override
    public int getBonusWill() {
        return bonusWill;
    }

    @Override
    public int getEffectiveWill() {
        return baseWill + bonusWill;
    }

    @Override
    public void addSkillBonus(String skillKey, int delta) {
        if (skillKey == null || skillKey.isBlank() || delta == 0) {
            return;
        }
        String k = skillKey.trim().toLowerCase(Locale.ROOT);
        switch (k) {
            case "lore" -> bonusLore += delta;
            case "influence" -> bonusInfluence += delta;
            case "observation" -> bonusObservation += delta;
            case "strength" -> bonusStrength += delta;
            case "will" -> bonusWill += delta;
            default -> {
            }
        }
    }

    @Override
    public void resetSkillBonuses() {
        bonusLore = bonusInfluence = bonusObservation = bonusStrength = bonusWill = 0;
    }

    @Override
    public int getFocusTokens() {
        return focusTokens;
    }

    @Override
    public void setFocusTokens(int focusTokens) {
        this.focusTokens = Math.min(1, Math.max(0, focusTokens));
    }

    @Override
    public boolean isDefeated() {
        return defeated;
    }

    @Override
    public void setDefeated(boolean defeated) {
        this.defeated = defeated;
    }

    @Override
    public String getDefeatCause() {
        return defeatCause;
    }

    @Override
    public void setDefeatCause(String defeatCause) {
        this.defeatCause = defeatCause;
    }

    @Override
    public boolean isEliminated() {
        return eliminated;
    }

    @Override
    public void setEliminated(boolean eliminated) {
        this.eliminated = eliminated;
    }

    @Override
    public boolean isDelayedToken() {
        return delayedToken;
    }

    @Override
    public void setDelayedToken(boolean delayedToken) {
        this.delayedToken = delayedToken;
    }

    @Override
    public List<String> getRetainedAssets() {
        return retainedAssets;
    }

    @Override
    public List<String> getRetainedSpells() {
        return retainedSpells;
    }

    @Override
    public List<String> getRetainedClues() {
        return retainedClues;
    }

    @Override
    public List<String> getRetainedTickets() {
        return retainedTickets;
    }

    @Override
    public java.util.Set<String> getUsedComponentActionsThisRound() {
        return usedComponentActionsThisRound;
    }

    @Override
    public void resetRoundActionTracking() {
        usedComponentActionsThisRound.clear();
    }

    @Override
    public List<String> getArtifacts() {
        return artifacts;
    }

    @Override
    public List<String> getFlippedSpellIds() {
        return flippedSpellIds;
    }
}
