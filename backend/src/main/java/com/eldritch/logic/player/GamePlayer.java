package com.eldritch.logic.player;

/**
 * One seat at the table: investigator state plus the ability to answer prompts.
 * Default {@link PlayerSession#getPlayerId()} matches {@link InvestigatorRuntime#getId()}.
 */
public interface GamePlayer extends PlayerSession, InvestigatorRuntime {

    @Override
    default String getPlayerId() {
        return getId();
    }
}
