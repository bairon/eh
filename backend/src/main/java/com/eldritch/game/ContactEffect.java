package com.eldritch.game;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * One outcome step on a search (clue) contact card; see {@link SearchContactDefinition}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ContactEffect {
    /** e.g. {@code board_clue_to_mystery}, {@code damage_health}, {@code add_investigator_clue}. */
    private String type;
    private Integer amount;
    /** For {@code add_investigator_clue}: id from {@code clues.properties}. */
    private String clueId;

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public Integer getAmount() {
        return amount;
    }

    public void setAmount(Integer amount) {
        this.amount = amount;
    }

    public String getClueId() {
        return clueId;
    }

    public void setClueId(String clueId) {
        this.clueId = clueId;
    }

    public int amountOr(int defaultAmount) {
        return amount != null ? amount : defaultAmount;
    }
}
