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
}
