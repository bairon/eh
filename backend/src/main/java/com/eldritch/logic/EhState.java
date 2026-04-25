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
}
