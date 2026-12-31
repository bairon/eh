package com.eldritch.logic;

import com.eldritch.game.Clue;
import com.eldritch.game.OmenTrack;
import com.eldritch.game.Portal;

import java.util.ArrayList;
import java.util.List;

public class EhState {
    private EhStatus status;
    private List<Investigator> investigators;
    private int roundNumber;
    private String activeAgentId;
    private String lastPrompt;
    private String lastSelectedAction;
    private List<Portal> visiblePortals = new ArrayList<>();
    private List<Clue> visibleClues = new ArrayList<>();
    private PendingInteraction pendingInteraction;
    private String ancientOneId;
    private int doom;
    private int maxDoom;
    private int mythosDeckRemaining;
    private int mysteriesSolved;
    private int mysteriesToWin;
    private String gameResult;
    /** Current omen symbol (green / blue / red) — matches open gates for doom on advance. */
    private String currentOmen;
    /** Position 0–3 on the 4-slot wheel: green, blue, red, blue. */
    private int currentOmenTrackIndex;
    private String lastMythosCardId;
    private String lastMythosName;
    private String lastMythosIntro;
    private String lastMythosEffect;
    private String activeMysteryId;
    private int activeMysteryProgress;
    private int activeMysteryGoal;
    private List<String> reserveAssetIds = new ArrayList<>();
    private String currentExpeditionLocation;
    private List<String> mysteryTokenLocations = new ArrayList<>();
    private int elderTokensOnCurrentMystery;
    /**
     * Elder tokens («жетоны Древних» — 20 of them in the base box) sitting on the <em>green space</em>
     * of the Omen track. Azathoth search contacts say «place 1 Elder token on the green space of the
     * Omen track» / «discard 1 Elder token from the Omen track».
     *
     * <p>Deliberately a plain counter, not a per-space model (owner's decision, 19.09.2026): the UI
     * renders the count on the green division, and the reckoning effects that consume these tokens are
     * expected to depend only on how many there are. The green space is the only space these cards
     * ever target, so a single number cannot lose information today.
     *
     * <p>Note this is <b>not</b> the Omen token itself ({@link #currentOmenTrackIndex} — «жетон
     * знамений», the one that moves), and not an Elder Sign (the rulebook never mentions those).
     */
    private int elderTokensOnGreenOmenSpace;
    /** Elder-sign tokens on the mythos card currently being resolved (Process cards keep this count). */
    private int elderSignTokensOnCurrentMythos;
    /**
     * Investigators devoured this game (ids, in the order they were devoured).
     * «Сожранный сыщик» — removed from play permanently: possessions discarded, token to the nearest
     * city, doom +1; the seat stays and the player may take a new investigator (Spec/flash-reference.txt L52–63).
     */
    private List<String> devouredInvestigatorIds = new ArrayList<>();
    /** In-play Process mythos cards (text + reckoning). */
    private final List<ActiveMythosProcess> activeMythosProcesses = new ArrayList<>();
    /** Ongoing mythos restrictions while Process cards are in play. */
    private boolean mythosRestForbidden;
    private boolean mythosReserveForbidden;
    private boolean mythosGatesCloseForbidden;
    /** When true, reckoning skill tests treat all dice as 1 (myth06, myth08 debt). */
    private boolean mythosReckoningForceOnes;
    /** Rumor tokens on the board. */
    private final List<RumorPlacement> rumorTokens = new ArrayList<>();
    /** Order mysteries were completed (ids), for returning one to the deck from card effects. */
    private List<String> solvedMysteryIds = new ArrayList<>();
    /** Last resolved search (clue) contact — for UI; cleared on new game init. */
    private String lastSearchContactDeck;
    private String lastSearchContactId;
    private String lastSearchContactAssetPath;
    /** Последняя выпавшая карта контакта «локация» (не поиск улики). */
    private String lastLocationContactDeckKey;
    private String lastLocationContactId;
    private String lastLocationContactAssetPath;
    /** Monsters on the board (location id + remaining toughness). */
    private final List<BoardMonster> boardMonsters = new ArrayList<>();
    /** Seat id of the current Lead Investigator (жетон ведущего сыщика). */
    private String leadAgentId;
    /** Current turn phase name for API/UI ({@code ACTIONS}, {@code ENCOUNTERS}, {@code MYTHOS}). */
    private String currentPhase = "ACTIONS";
    /** True once Doom reached maxDoom and the Ancient One awakened (Spec/0_EH_rules.txt L1573). */
    private boolean ancientOneAwakened;
    /** Last Mystery progress after Ancient One awakening (Spec/0_EH_rules.txt L1628–1633). */
    private int finalMysteryProgress;
    private int finalMysteryGoal;
    private boolean finalMysterySolved;
    /** Turns/reckonings left after Ancient One awakens before the world ends (legacy compat; 0 for card rules). */
    private int awakenedCountdown;
    /** Elder tokens placed directly on the Ancient One sheet (e.g. Yog-Sothoth «Ключ и Врата»). */
    private int elderTokensOnAncientOneSheet;
    /** Sanity tokens placed on the Ancient One sheet (Cthulhu «Безумие из глубин»). */
    private int sanityTokensOnAncientOneSheet;
    /** Gate tokens placed on the Ancient One sheet (Yog-Sothoth «Таящийся у порога»). */
    private int gateTokensOnAncientOneSheet;
    /** Board locations holding Elder tokens (e.g. Cthulhu sea reckoning). */
    private List<String> elderTokensOnBoardLocations = new ArrayList<>();
    /** Defeated epic monster machine names (for mystery {@code defeated:epic_*} rules). */
    private final List<String> defeatedEpicMonsterNames = new ArrayList<>();
    /** Mystery sheet token counters (clue / monster / gate tokens placed on current mystery). */
    private int clueTokensOnMystery;
    private int monsterTokensOnMystery;
    private int gateTokensOnMystery;
    /** Chronological human-readable game log (capped). */
    private final List<String> gameLog = new ArrayList<>();
    /** Last user-visible outcome (action / contact / mythos / mystery / defeat) preserved across prompt transitions. */
    private String lastOutcome;
    /** Explicit game-end cause (victory / defeat) preserved across post-resolution summaries (e.g. Mythos rumor loss, Azathoth awakening). */
    private String gameEndReasonRu;
    /** Travel ticket bank counts (Spec/0_EH_rules.txt L139–140: 8 train, 12 ship). */
    private int ticketsBankTrain = 8;
    private int ticketsBankShip = 12;

    public static class ActiveMythosProcess {
        private final String mythosCardId;
        private final String stageColor;
        private final String textEffect;
        private final String reckoningEffect;
        private int elderSignTokens;
        private int healthTokens;
        private int stackedMonsterToughness;
        private final String rumorKey;
        private final String rumorLocationId;
        private final String contactSpec;
        private final String testSkill;
        private final String onSuccess;
        private final String onTokenEnds;
        private final String discardCondition;
        private final String onDefeatMonster;

        public ActiveMythosProcess(
                String mythosCardId,
                String stageColor,
                String textEffect,
                String reckoningEffect,
                int elderSignTokens) {
            this(mythosCardId, stageColor, textEffect, reckoningEffect, elderSignTokens,
                    null, null, null, null, null, null, null, null);
        }

        public ActiveMythosProcess(
                String mythosCardId,
                String stageColor,
                String textEffect,
                String reckoningEffect,
                int elderSignTokens,
                String rumorKey,
                String rumorLocationId,
                String contactSpec,
                String testSkill,
                String onSuccess,
                String onTokenEnds,
                String discardCondition,
                String onDefeatMonster) {
            this.mythosCardId = mythosCardId;
            this.stageColor = stageColor;
            this.textEffect = textEffect;
            this.reckoningEffect = reckoningEffect;
            this.elderSignTokens = Math.max(0, elderSignTokens);
            this.rumorKey = rumorKey;
            this.rumorLocationId = rumorLocationId;
            this.contactSpec = contactSpec;
            this.testSkill = testSkill;
            this.onSuccess = onSuccess;
            this.onTokenEnds = onTokenEnds;
            this.discardCondition = discardCondition;
            this.onDefeatMonster = onDefeatMonster;
        }

        public String getMythosCardId() {
            return mythosCardId;
        }

        public String getStageColor() {
            return stageColor;
        }

        public String getTextEffect() {
            return textEffect;
        }

        public String getReckoningEffect() {
            return reckoningEffect;
        }

        public int getElderSignTokens() {
            return elderSignTokens;
        }

        public void setElderSignTokens(int elderSignTokens) {
            this.elderSignTokens = Math.max(0, elderSignTokens);
        }

        public void addElderSignTokens(int delta) {
            this.elderSignTokens = Math.max(0, this.elderSignTokens + delta);
        }

        public int getHealthTokens() {
            return healthTokens;
        }

        public void setHealthTokens(int healthTokens) {
            this.healthTokens = Math.max(0, healthTokens);
        }

        public void addHealthTokens(int delta) {
            this.healthTokens = Math.max(0, this.healthTokens + delta);
        }

        public int getStackedMonsterToughness() {
            return stackedMonsterToughness;
        }

        public void addStackedMonsterToughness(int delta) {
            if (delta > 0) {
                this.stackedMonsterToughness += delta;
            }
        }

        public String getRumorKey() {
            return rumorKey;
        }

        public String getRumorLocationId() {
            return rumorLocationId;
        }

        public String getContactSpec() {
            return contactSpec;
        }

        public String getTestSkill() {
            return testSkill;
        }

        public String getOnSuccess() {
            return onSuccess;
        }

        public String getOnTokenEnds() {
            return onTokenEnds;
        }

        public String getDiscardCondition() {
            return discardCondition;
        }

        public String getOnDefeatMonster() {
            return onDefeatMonster;
        }
    }

    public static class RumorPlacement {
        private final String locationId;
        private final String rumorKey;

        public RumorPlacement(String locationId, String rumorKey) {
            this.locationId = locationId;
            this.rumorKey = rumorKey;
        }

        public String getLocationId() {
            return locationId;
        }

        public String getRumorKey() {
            return rumorKey;
        }
    }

    public static class PendingInteraction {
        private final String agentId;
        private final String location;
        private final String homeCity;
        private final String interactionId;
        private final String title;
        private final String prompt;
        private final List<String> options;
        private final java.util.Map<String, Object> context;

        public PendingInteraction(
                String agentId,
                String location,
                String homeCity,
                String interactionId,
                String title,
                String prompt,
                List<String> options,
                java.util.Map<String, Object> context) {
            this.agentId = agentId;
            this.location = location;
            this.homeCity = homeCity;
            this.interactionId = interactionId;
            this.title = title;
            this.prompt = prompt;
            this.options = options != null ? options.stream().filter(java.util.Objects::nonNull).toList() : List.of();
            if (context != null && !context.isEmpty()) {
                java.util.Map<String, Object> clean = new java.util.LinkedHashMap<>();
                for (java.util.Map.Entry<String, Object> e : context.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null) {
                        clean.put(e.getKey(), e.getValue());
                    }
                }
                this.context = java.util.Collections.unmodifiableMap(clean);
            } else {
                this.context = java.util.Map.of();
            }
        }

        public String getAgentId() {
            return agentId;
        }

        public String getLocation() {
            return location;
        }

        public String getHomeCity() {
            return homeCity;
        }

        public String getInteractionId() {
            return interactionId;
        }

        public String getTitle() {
            return title;
        }

        public String getPrompt() {
            return prompt;
        }

        public List<String> getOptions() {
            return options;
        }

        public java.util.Map<String, Object> getContext() {
            return context;
        }
    }


    public EhStatus getStatus() {
        return status;
    }

    public void setStatus(EhStatus status) {
        this.status = status;
    }

    public List<Investigator> getInvestigators() {
        return investigators;
    }

    public void setInvestigators(List<Investigator> investigators) {
        this.investigators = investigators;
    }

    public int getRoundNumber() {
        return roundNumber;
    }

    public void setRoundNumber(int roundNumber) {
        this.roundNumber = roundNumber;
    }

    public String getActiveAgentId() {
        return activeAgentId;
    }

    public void setActiveAgentId(String activeAgentId) {
        this.activeAgentId = activeAgentId;
    }

    public String getLastPrompt() {
        return lastPrompt;
    }

    public void setLastPrompt(String lastPrompt) {
        this.lastPrompt = lastPrompt;
    }

    public String getLastSelectedAction() {
        return lastSelectedAction;
    }

    public void setLastSelectedAction(String lastSelectedAction) {
        this.lastSelectedAction = lastSelectedAction;
    }

    public List<Portal> getVisiblePortals() {
        return visiblePortals;
    }

    public void setVisiblePortals(List<Portal> visiblePortals) {
        this.visiblePortals = visiblePortals;
    }

    public List<Clue> getVisibleClues() {
        return visibleClues;
    }

    public void setVisibleClues(List<Clue> visibleClues) {
        this.visibleClues = visibleClues;
    }

    public PendingInteraction getPendingInteraction() {
        return pendingInteraction;
    }

    public void setPendingInteraction(PendingInteraction pendingInteraction) {
        this.pendingInteraction = pendingInteraction;
    }

    public String getAncientOneId() {
        return ancientOneId;
    }

    public void setAncientOneId(String ancientOneId) {
        this.ancientOneId = ancientOneId;
    }

    public int getDoom() {
        return doom;
    }

    public void setDoom(int doom) {
        this.doom = doom;
    }

    public int getMaxDoom() {
        return maxDoom;
    }

    public void setMaxDoom(int maxDoom) {
        this.maxDoom = maxDoom;
    }

    public int getMythosDeckRemaining() {
        return mythosDeckRemaining;
    }

    public void setMythosDeckRemaining(int mythosDeckRemaining) {
        this.mythosDeckRemaining = mythosDeckRemaining;
    }

    public int getMysteriesSolved() {
        return mysteriesSolved;
    }

    public void setMysteriesSolved(int mysteriesSolved) {
        this.mysteriesSolved = mysteriesSolved;
    }

    public int getMysteriesToWin() {
        return mysteriesToWin;
    }

    public void setMysteriesToWin(int mysteriesToWin) {
        this.mysteriesToWin = mysteriesToWin;
    }

    public String getGameResult() {
        return gameResult;
    }

    public void setGameResult(String gameResult) {
        this.gameResult = gameResult;
    }

    public String getCurrentOmen() {
        return currentOmen;
    }

    public void setCurrentOmen(String currentOmen) {
        setCurrentOmenTrackIndex(OmenTrack.firstIndexForSymbol(currentOmen));
    }

    public int getCurrentOmenTrackIndex() {
        return currentOmenTrackIndex;
    }

    /** Sets wheel position and syncs {@link #currentOmen} to the symbol at that position. */
    public void setCurrentOmenTrackIndex(int trackIndex) {
        this.currentOmenTrackIndex = OmenTrack.normalizeTrackIndex(trackIndex);
        this.currentOmen = OmenTrack.symbolAtIndex(this.currentOmenTrackIndex);
    }

    public String getLastMythosCardId() {
        return lastMythosCardId;
    }

    public void setLastMythosCardId(String lastMythosCardId) {
        this.lastMythosCardId = lastMythosCardId;
    }

    public String getLastMythosName() {
        return lastMythosName;
    }

    public void setLastMythosName(String lastMythosName) {
        this.lastMythosName = lastMythosName;
    }

    public String getLastMythosIntro() {
        return lastMythosIntro;
    }

    public void setLastMythosIntro(String lastMythosIntro) {
        this.lastMythosIntro = lastMythosIntro;
    }

    public String getLastMythosEffect() {
        return lastMythosEffect;
    }

    public void setLastMythosEffect(String lastMythosEffect) {
        this.lastMythosEffect = lastMythosEffect;
    }

    public String getActiveMysteryId() {
        return activeMysteryId;
    }

    public void setActiveMysteryId(String activeMysteryId) {
        this.activeMysteryId = activeMysteryId;
    }

    public int getActiveMysteryProgress() {
        return activeMysteryProgress;
    }

    public void setActiveMysteryProgress(int activeMysteryProgress) {
        this.activeMysteryProgress = activeMysteryProgress;
    }

    public int getActiveMysteryGoal() {
        return activeMysteryGoal;
    }

    public void setActiveMysteryGoal(int activeMysteryGoal) {
        this.activeMysteryGoal = activeMysteryGoal;
    }

    public List<String> getReserveAssetIds() {
        return reserveAssetIds;
    }

    public void setReserveAssetIds(List<String> reserveAssetIds) {
        this.reserveAssetIds = reserveAssetIds;
    }

    public String getCurrentExpeditionLocation() {
        return currentExpeditionLocation;
    }

    public void setCurrentExpeditionLocation(String currentExpeditionLocation) {
        this.currentExpeditionLocation = currentExpeditionLocation;
    }

    public List<String> getMysteryTokenLocations() {
        return mysteryTokenLocations;
    }

    public void setMysteryTokenLocations(List<String> mysteryTokenLocations) {
        this.mysteryTokenLocations = mysteryTokenLocations;
    }

    public int getElderTokensOnCurrentMystery() {
        return elderTokensOnCurrentMystery;
    }

    public void setElderTokensOnCurrentMystery(int elderTokensOnCurrentMystery) {
        this.elderTokensOnCurrentMystery = elderTokensOnCurrentMystery;
    }

    /** Elder tokens on the green space of the Omen track; see the field for the modelling rationale. */
    public int getElderTokensOnGreenOmenSpace() {
        return elderTokensOnGreenOmenSpace;
    }

    public void setElderTokensOnGreenOmenSpace(int elderTokensOnGreenOmenSpace) {
        this.elderTokensOnGreenOmenSpace = Math.max(0, elderTokensOnGreenOmenSpace);
    }

    /** Adds {@code delta} Elder tokens to the green space, clamped at zero (discards cannot go negative). */
    public void addElderTokensOnGreenOmenSpace(int delta) {
        this.elderTokensOnGreenOmenSpace = Math.max(0, this.elderTokensOnGreenOmenSpace + delta);
    }

    /**
     * @deprecated misnamed: these are Elder tokens, not Elder Signs, and they sit on the green space
     *             specifically. Use {@link #getElderTokensOnGreenOmenSpace()}.
     */
    @Deprecated
    public int getElderSignTokensOnOmen() {
        return getElderTokensOnGreenOmenSpace();
    }

    /** @deprecated see {@link #getElderSignTokensOnOmen()} */
    @Deprecated
    public void setElderSignTokensOnOmen(int elderSignTokensOnOmen) {
        setElderTokensOnGreenOmenSpace(elderSignTokensOnOmen);
    }

    public List<String> getSolvedMysteryIds() {
        return solvedMysteryIds;
    }

    public void setSolvedMysteryIds(List<String> solvedMysteryIds) {
        this.solvedMysteryIds = solvedMysteryIds != null ? solvedMysteryIds : new ArrayList<>();
    }

    /** Investigator ids devoured this game (in order); see {@code devoured_investigator}. */
    public List<String> getDevouredInvestigatorIds() {
        return devouredInvestigatorIds;
    }

    public void setDevouredInvestigatorIds(List<String> devouredInvestigatorIds) {
        this.devouredInvestigatorIds =
                devouredInvestigatorIds != null ? devouredInvestigatorIds : new ArrayList<>();
    }

    /** Records a devoured investigator id if not already present. */
    public void addDevouredInvestigatorId(String investigatorId) {
        if (investigatorId != null
                && !investigatorId.isBlank()
                && !devouredInvestigatorIds.contains(investigatorId)) {
            devouredInvestigatorIds.add(investigatorId);
        }
    }

    /** True when the investigator with this id was devoured («сожран») this game. */
    public boolean isInvestigatorDevoured(String investigatorId) {
        return investigatorId != null && devouredInvestigatorIds.contains(investigatorId);
    }

    public String getLastSearchContactDeck() {
        return lastSearchContactDeck;
    }

    public void setLastSearchContactDeck(String lastSearchContactDeck) {
        this.lastSearchContactDeck = lastSearchContactDeck;
    }

    public String getLastSearchContactId() {
        return lastSearchContactId;
    }

    public void setLastSearchContactId(String lastSearchContactId) {
        this.lastSearchContactId = lastSearchContactId;
    }

    public String getLastSearchContactAssetPath() {
        return lastSearchContactAssetPath;
    }

    public void setLastSearchContactAssetPath(String lastSearchContactAssetPath) {
        this.lastSearchContactAssetPath = lastSearchContactAssetPath;
    }

    public String getLastLocationContactDeckKey() {
        return lastLocationContactDeckKey;
    }

    public void setLastLocationContactDeckKey(String lastLocationContactDeckKey) {
        this.lastLocationContactDeckKey = lastLocationContactDeckKey;
    }

    public String getLastLocationContactId() {
        return lastLocationContactId;
    }

    public void setLastLocationContactId(String lastLocationContactId) {
        this.lastLocationContactId = lastLocationContactId;
    }

    public String getLastLocationContactAssetPath() {
        return lastLocationContactAssetPath;
    }

    public void setLastLocationContactAssetPath(String lastLocationContactAssetPath) {
        this.lastLocationContactAssetPath = lastLocationContactAssetPath;
    }

    public List<BoardMonster> getBoardMonsters() {
        return boardMonsters;
    }

    public void clearBoardMonsters() {
        boardMonsters.clear();
    }

    public int getElderSignTokensOnCurrentMythos() {
        return elderSignTokensOnCurrentMythos;
    }

    public void setElderSignTokensOnCurrentMythos(int elderSignTokensOnCurrentMythos) {
        this.elderSignTokensOnCurrentMythos = Math.max(0, elderSignTokensOnCurrentMythos);
    }

    public void addElderSignTokensOnCurrentMythos(int delta) {
        this.elderSignTokensOnCurrentMythos = Math.max(0, this.elderSignTokensOnCurrentMythos + delta);
    }

    public void addElderTokensOnCurrentMystery(int delta) {
        this.elderTokensOnCurrentMystery = Math.max(0, this.elderTokensOnCurrentMystery + delta);
    }

    public List<ActiveMythosProcess> getActiveMythosProcesses() {
        return activeMythosProcesses;
    }

    public List<RumorPlacement> getRumorTokens() {
        return rumorTokens;
    }

    public boolean isMythosRestForbidden() {
        return mythosRestForbidden;
    }

    public void setMythosRestForbidden(boolean mythosRestForbidden) {
        this.mythosRestForbidden = mythosRestForbidden;
    }

    public boolean isMythosReserveForbidden() {
        return mythosReserveForbidden;
    }

    public void setMythosReserveForbidden(boolean mythosReserveForbidden) {
        this.mythosReserveForbidden = mythosReserveForbidden;
    }

    public boolean isMythosGatesCloseForbidden() {
        return mythosGatesCloseForbidden;
    }

    public void setMythosGatesCloseForbidden(boolean mythosGatesCloseForbidden) {
        this.mythosGatesCloseForbidden = mythosGatesCloseForbidden;
    }

    public boolean isMythosReckoningForceOnes() {
        return mythosReckoningForceOnes;
    }

    public void setMythosReckoningForceOnes(boolean mythosReckoningForceOnes) {
        this.mythosReckoningForceOnes = mythosReckoningForceOnes;
    }

    public String getLeadAgentId() {
        return leadAgentId;
    }

    public void setLeadAgentId(String leadAgentId) {
        this.leadAgentId = leadAgentId;
    }

    public String getCurrentPhase() {
        return currentPhase;
    }

    public void setCurrentPhase(String currentPhase) {
        this.currentPhase = currentPhase;
    }

    public boolean isAncientOneAwakened() {
        return ancientOneAwakened;
    }

    public void setAncientOneAwakened(boolean ancientOneAwakened) {
        this.ancientOneAwakened = ancientOneAwakened;
    }

    public int getFinalMysteryProgress() {
        return finalMysteryProgress;
    }

    public void setFinalMysteryProgress(int finalMysteryProgress) {
        this.finalMysteryProgress = Math.max(0, finalMysteryProgress);
    }

    public int getFinalMysteryGoal() {
        return finalMysteryGoal;
    }

    public void setFinalMysteryGoal(int finalMysteryGoal) {
        this.finalMysteryGoal = Math.max(0, finalMysteryGoal);
    }

    public boolean isFinalMysterySolved() {
        return finalMysterySolved;
    }

    public void setFinalMysterySolved(boolean finalMysterySolved) {
        this.finalMysterySolved = finalMysterySolved;
    }

    public int getAwakenedCountdown() {
        return awakenedCountdown;
    }

    public void setAwakenedCountdown(int awakenedCountdown) {
        this.awakenedCountdown = Math.max(0, awakenedCountdown);
    }

    public int getElderTokensOnAncientOneSheet() {
        return elderTokensOnAncientOneSheet;
    }

    public void setElderTokensOnAncientOneSheet(int elderTokensOnAncientOneSheet) {
        this.elderTokensOnAncientOneSheet = Math.max(0, elderTokensOnAncientOneSheet);
    }

    public void addElderTokensOnAncientOneSheet(int delta) {
        this.elderTokensOnAncientOneSheet = Math.max(0, this.elderTokensOnAncientOneSheet + delta);
    }

    public int getSanityTokensOnAncientOneSheet() {
        return sanityTokensOnAncientOneSheet;
    }

    public void setSanityTokensOnAncientOneSheet(int sanityTokensOnAncientOneSheet) {
        this.sanityTokensOnAncientOneSheet = Math.max(0, sanityTokensOnAncientOneSheet);
    }

    public void addSanityTokensOnAncientOneSheet(int delta) {
        this.sanityTokensOnAncientOneSheet = Math.max(0, this.sanityTokensOnAncientOneSheet + delta);
    }

    public int getGateTokensOnAncientOneSheet() {
        return gateTokensOnAncientOneSheet;
    }

    public void setGateTokensOnAncientOneSheet(int gateTokensOnAncientOneSheet) {
        this.gateTokensOnAncientOneSheet = Math.max(0, gateTokensOnAncientOneSheet);
    }

    public void addGateTokensOnAncientOneSheet(int delta) {
        this.gateTokensOnAncientOneSheet = Math.max(0, this.gateTokensOnAncientOneSheet + delta);
    }

    public List<String> getElderTokensOnBoardLocations() {
        if (elderTokensOnBoardLocations == null) {
            elderTokensOnBoardLocations = new ArrayList<>();
        }
        return elderTokensOnBoardLocations;
    }

    public void setElderTokensOnBoardLocations(List<String> elderTokensOnBoardLocations) {
        this.elderTokensOnBoardLocations = elderTokensOnBoardLocations != null
                ? new ArrayList<>(elderTokensOnBoardLocations)
                : new ArrayList<>();
    }

    public List<String> getDefeatedEpicMonsterNames() {
        return defeatedEpicMonsterNames;
    }

    public void addDefeatedEpicMonsterName(String name) {
        if (name != null && !name.isBlank() && !isEpicMonsterDefeated(name)) {
            defeatedEpicMonsterNames.add(name.trim().toLowerCase(java.util.Locale.ROOT));
        }
    }

    public boolean isEpicMonsterDefeated(String name) {
        return name != null && defeatedEpicMonsterNames.contains(name.trim().toLowerCase(java.util.Locale.ROOT));
    }

    public int getClueTokensOnMystery() {
        return clueTokensOnMystery;
    }

    public void setClueTokensOnMystery(int clueTokensOnMystery) {
        this.clueTokensOnMystery = Math.max(0, clueTokensOnMystery);
    }

    public void addClueTokensOnMystery(int delta) {
        this.clueTokensOnMystery = Math.max(0, this.clueTokensOnMystery + delta);
    }

    public int getMonsterTokensOnMystery() {
        return monsterTokensOnMystery;
    }

    public void setMonsterTokensOnMystery(int monsterTokensOnMystery) {
        this.monsterTokensOnMystery = Math.max(0, monsterTokensOnMystery);
    }

    public void addMonsterTokensOnMystery(int delta) {
        this.monsterTokensOnMystery = Math.max(0, this.monsterTokensOnMystery + delta);
    }

    public int getGateTokensOnMystery() {
        return gateTokensOnMystery;
    }

    public void setGateTokensOnMystery(int gateTokensOnMystery) {
        this.gateTokensOnMystery = Math.max(0, gateTokensOnMystery);
    }

    public void addGateTokensOnMystery(int delta) {
        this.gateTokensOnMystery = Math.max(0, this.gateTokensOnMystery + delta);
    }

    public List<String> getGameLog() {
        return gameLog;
    }

    public String getGameEndReasonRu() {
        return gameEndReasonRu;
    }

    public void setGameEndReasonRu(String gameEndReasonRu) {
        this.gameEndReasonRu = gameEndReasonRu;
    }

    public void clearGameLog() {
        gameLog.clear();
    }

    public void appendLog(String entry) {
        if (entry == null || entry.isBlank()) {
            return;
        }
        if (gameLog.size() >= 200) {
            gameLog.remove(0);
        }
        gameLog.add(entry.trim());
    }

    public String getLastOutcome() {
        return lastOutcome;
    }

    public void setLastOutcome(String lastOutcome) {
        this.lastOutcome = lastOutcome;
    }

    public int getTicketsBankTrain() {
        return ticketsBankTrain;
    }

    public void setTicketsBankTrain(int ticketsBankTrain) {
        this.ticketsBankTrain = Math.max(0, ticketsBankTrain);
    }

    public int getTicketsBankShip() {
        return ticketsBankShip;
    }

    public void setTicketsBankShip(int ticketsBankShip) {
        this.ticketsBankShip = Math.max(0, ticketsBankShip);
    }
}
