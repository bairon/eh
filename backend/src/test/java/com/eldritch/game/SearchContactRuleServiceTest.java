package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchContactRuleServiceTest {

    @Test
    void loadsDeck01_contact03_cityObservation() {
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> def = svc.findRule("01", "contact03", "city");
        assertTrue(def.isPresent());
        assertEquals("observation", def.get().getSkill());
        assertEquals(1, def.get().getSuccessesRequired());
        assertTrue(def.get().getOnSuccessEffects().stream().anyMatch(e -> "remove_board_clue".equals(e.getType())));
    }

    @Test
    void contact01FromClasspath_seaBranchUsesLore() {
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> def = svc.findRule("01", "contact01", "sea");
        assertTrue(def.isPresent());
        assertEquals("sea", def.get().getRequiredSpace());
        assertEquals("lore", def.get().getSkill());
        assertEquals(0, def.get().getDiceBonus());
        assertTrue(def.get().getOnFailureEffects().stream().anyMatch(e -> "delayed".equalsIgnoreCase(e.getType())));
    }

    @Test
    void contact01_cityObservationMinusOne() {
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> def = svc.findRule("01", "contact01", "city");
        assertTrue(def.isPresent());
        assertEquals(-1, def.get().getDiceBonus());
        assertEquals("observation", def.get().getSkill());
    }

    @Test
    void deck02CanDifferFromDeck01_sameContactTerrain() {
        Properties p = new Properties();
        p.setProperty("search.rule.01.contact01.city.skill", "observation");
        p.setProperty("search.rule.01.contact01.city.onSuccess", "remove_board_clue");
        p.setProperty("search.rule.02.contact01.city.skill", "strength");
        SearchContactRuleService svc = new SearchContactRuleService(p);
        assertEquals("observation", svc.findRule("01", "contact01", "city").orElseThrow().getSkill());
        assertEquals("strength", svc.findRule("02", "contact01", "city").orElseThrow().getSkill());
    }

    @Test
    void parsesEffectListWithAmountAndClue() {
        var list = SearchContactRuleService.parseEffectList(
                "board_clue_to_mystery,damage_sanity:2,add_investigator_clue:clue15");
        assertEquals(3, list.size());
        assertEquals("board_clue_to_mystery", list.get(0).getType());
        assertEquals(2, list.get(1).amountOr(0));
        assertEquals("clue15", list.get(2).getClueId());
    }

    @Test
    void parsesMoveOmenNoDoom() {
        var list = SearchContactRuleService.parseEffectList("move_omen_no_doom:any");
        assertEquals(1, list.size());
        assertEquals("move_omen_no_doom", list.get(0).getType());
        assertEquals("any", list.get(0).getClueId());
    }

    @Test
    void contact04Sea_skipsCheck() {
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> def = svc.findRule("01", "contact04", "sea");
        assertTrue(def.isPresent());
        assertTrue(def.get().isSkipSkillCheck());
        assertTrue(def.get().getOnSuccessEffects().stream().anyMatch(e -> "elder_sign_omen".equals(e.getType())));
    }

    @Test
    void contact02Sea_hasPreRollRemoveClue() {
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> def = svc.findRule("01", "contact02", "sea");
        assertTrue(def.isPresent());
        assertEquals(1, def.get().getPreRollEffects().size());
        assertEquals("remove_board_clue", def.get().getPreRollEffects().get(0).getType());
    }

    @Test
    void parsesElderSignOmenAmount() {
        var list = SearchContactRuleService.parseEffectList("elder_sign_omen:2");
        assertEquals(1, list.size());
        assertEquals("elder_sign_omen", list.get(0).getType());
        assertEquals(2, list.get(0).amountOr(0));
    }

    @Test
    void contact05Sea_optionalDarkPactOffer_noAutoSuccess() {
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> def = svc.findRule("01", "contact05", "sea");
        assertTrue(def.isPresent());
        assertTrue(def.get().hasOptionalOffer());
        assertEquals("?acquire(dark_pact&&ttka_halot)", def.get().getOptionalOffer());
        assertFalse(def.get().isSkipSkillCheck());
    }
}
