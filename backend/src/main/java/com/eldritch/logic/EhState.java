package com.eldritch.logic;

import com.eldritch.game.Clue;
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
    private String currentOmen;
    private String lastMythosCardId;
    private String activeMysteryId;
    private int activeMysteryProgress;
    private int activeMysteryGoal;
    private List<String> reserveAssetIds = new ArrayList<>();
    private String currentExpeditionLocation;
    private List<String> mysteryTokenLocations = new ArrayList<>();
    private int elderTokensOnCurrentMystery;
    /** Elder-sign tokens placed on the omen track (minimal model; see search contacts). */
    private int elderSignTokensOnOmen;
    /** Order mysteries were completed (ids), for returning one to the deck from card effects. */
    private List<String> solvedMysteryIds = new ArrayList<>();
    /** Last resolved search (clue) contact — for UI; cleared on new game init. */
    private String lastSearchContactDeck;
    private String lastSearchContactId;
    private String lastSearchContactAssetPath;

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
            this.options = options != null ? List.copyOf(options) : List.of();
            this.context = context != null ? java.util.Map.copyOf(context) : java.util.Map.of();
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
        this.currentOmen = currentOmen;
    }

    public String getLastMythosCardId() {
        return lastMythosCardId;
    }

    public void setLastMythosCardId(String lastMythosCardId) {
        this.lastMythosCardId = lastMythosCardId;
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

    public int getElderSignTokensOnOmen() {
        return elderSignTokensOnOmen;
    }

    public void setElderSignTokensOnOmen(int elderSignTokensOnOmen) {
        this.elderSignTokensOnOmen = elderSignTokensOnOmen;
    }

    public List<String> getSolvedMysteryIds() {
        return solvedMysteryIds;
    }

    public void setSolvedMysteryIds(List<String> solvedMysteryIds) {
        this.solvedMysteryIds = solvedMysteryIds != null ? solvedMysteryIds : new ArrayList<>();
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
}
