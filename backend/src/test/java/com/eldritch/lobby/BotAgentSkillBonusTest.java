package com.eldritch.lobby;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BotAgentSkillBonusTest {

    @Test
    void addSkillBonusAccumulatesAndResetClears() {
        BotAgent b = new BotAgent("seat-1", "Bot");
        assertEquals(0, b.getBonusWill());
        b.addSkillBonus("will", 2);
        assertEquals(2, b.getBonusWill());
        b.addSkillBonus("will", 1);
        assertEquals(3, b.getBonusWill());
        b.resetSkillBonuses();
        assertEquals(0, b.getBonusWill());
    }
}
