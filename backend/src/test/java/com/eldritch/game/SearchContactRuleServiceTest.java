package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchContactRuleServiceTest {

    @Test
    void loadsDeckAzathoth_contact03_cityObservation() {
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> def = svc.findRule("azathoth", "contact03", "city");
        assertTrue(def.isPresent());
        assertEquals("observation", def.get().getSkill());
        assertEquals(1, def.get().getSuccessesRequired());
        assertTrue(def.get().getOnSuccessEffects().stream().anyMatch(e -> "remove_board_clue".equals(e.getType())));
    }

    @Test
    void contact01FromClasspath_seaBranchUsesLore() {
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> def = svc.findRule("azathoth", "contact01", "sea");
        assertTrue(def.isPresent());
        assertEquals("sea", def.get().getRequiredSpace());
        assertEquals("lore", def.get().getSkill());
        assertEquals(0, def.get().getDiceBonus());
        assertTrue(def.get().getOnFailureEffects().stream().anyMatch(e -> "delayed".equalsIgnoreCase(e.getType())));
    }

    @Test
    void contact01_cityObservationMinusOne() {
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> def = svc.findRule("azathoth", "contact01", "city");
        assertTrue(def.isPresent());
        assertEquals(-1, def.get().getDiceBonus());
        assertEquals("observation", def.get().getSkill());
    }

    @Test
    void deck02CanDifferFromDeck01_sameContactTerrain() {
        Properties p = new Properties();
        p.setProperty("search.rule.azathoth.contact01.city.skill", "observation");
        p.setProperty("search.rule.azathoth.contact01.city.onSuccess", "remove_board_clue");
        p.setProperty("search.rule.cthulhu.contact01.city.skill", "strength");
        SearchContactRuleService svc = new SearchContactRuleService(p);
        assertEquals("observation", svc.findRule("azathoth", "contact01", "city").orElseThrow().getSkill());
        assertEquals("strength", svc.findRule("cthulhu", "contact01", "city").orElseThrow().getSkill());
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
        Optional<SearchContactDefinition> def = svc.findRule("azathoth", "contact04", "sea");
        assertTrue(def.isPresent());
        assertTrue(def.get().isSkipSkillCheck());
        assertTrue(def.get().getOnSuccessEffects().stream().anyMatch(e -> "elder_sign_omen".equals(e.getType())));
    }

    @Test
    void contact02Sea_hasPreRollRemoveClue() {
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> def = svc.findRule("azathoth", "contact02", "sea");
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
        Optional<SearchContactDefinition> def = svc.findRule("azathoth", "contact05", "sea");
        assertTrue(def.isPresent());
        assertTrue(def.get().hasOptionalOffer());
        assertEquals("?acquire(dark_pact&&ttka_halot)", def.get().getOptionalOffer());
        // GAP-OPTIONAL-FALLBACK (closed): the card text is a plain yes/no offer ("Можете взять
        // состояние Тёмная сделка, чтобы получить эту улику…"), so there is no skill check.
        // Previously skipCheck was unset, which left a lore fallback that could silently
        // auto-succeed the card — the very thing this test's name guards against.
        assertTrue(def.get().isSkipSkillCheck(), "optional-only card must not run a skill check");
        assertTrue(def.get().getOnSuccessEffects().isEmpty(), "no auto-success effects");
        assertTrue(def.get().getOnFailureEffects().isEmpty(), "no fallback failure effects");
    }

    @Test
    void shubContact01_city_discardMonsterAndDoomOnFailure() {
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> def = svc.findRule("shub", "contact01", "city");
        assertTrue(def.isPresent());
        assertTrue(def.get().getOnSuccessEffects().stream()
                .anyMatch(e -> "discard_chosen_monster".equals(e.getType())));
        assertTrue(def.get().getOnFailureEffects().stream()
                .anyMatch(e -> "advance_doom".equals(e.getType())));
    }

    @Test
    void shubContact03Wild_optionalDarkPactImprovesStrength() {
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> def = svc.findRule("shub", "contact03", "wild");
        assertTrue(def.isPresent());
        assertTrue(def.get().isSkipSkillCheck());
        assertTrue(def.get().hasOptionalOffer());
        assertTrue(def.get().getOptionalAcceptExtra().contains("improve_skill:strength"));
    }

    @Test
    void shubContact04_city_usesWillTest() {
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> def = svc.findRule("shub", "contact04", "city");
        assertTrue(def.isPresent());
        assertEquals("will", def.get().getSkill());
    }

    @Test
    void parsesMoveBoardClueToNearestWild() {
        var list = SearchContactRuleService.parseEffectList("move_board_clue_to_nearest_wild");
        assertEquals(1, list.size());
        assertEquals("move_board_clue_to_nearest_wild", list.get(0).getType());
    }

    @Test
    void yogContact07_city_ambushCombat() {
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> def = svc.findRule("yog", "contact07", "city");
        assertTrue(def.isPresent());
        assertEquals("spawn_random_monster_combat:cultist", def.get().getSkill());
    }

    @Test
    void loadsSearchContactDescriptionAsLocalizationKey() {
        // Rule decks are language-neutral: the description holds a key, not prose.
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> def = svc.findRule("azathoth", "contact01", "city");
        assertTrue(def.isPresent());

        String description = def.get().getDescription();
        assertTrue(description.startsWith("card.search."),
                "expected a localization key, got: " + description);
        assertEquals("card.search.azathoth.contact01.city", description);
    }

    @Test
    void resolvesSearchContactDescriptionToRussianText() {
        // With a resolver injected, the key resolves to the card's actual Russian text.
        SearchContactRuleService svc = new SearchContactRuleService(
                new com.eldritch.staticdata.MessageResolver());
        svc.setLocale(new java.util.Locale("ru"));

        Optional<SearchContactDefinition> def = svc.findRule("azathoth", "contact01", "city");
        assertTrue(def.isPresent());

        String description = def.get().getDescription();
        assertFalse(description.startsWith("card."), "key was not resolved: " + description);
        assertTrue(description.contains("склад"),
                "expected the warehouse card text, got: " + description);
    }

    @Test
    void parsesSpawnAmbushCombatWithMonsterFilter() {
        var list = SearchContactRuleService.parseEffectList("spawn_ambush_combat:deep_one");
        assertEquals(1, list.size());
        assertEquals("spawn_ambush_combat", list.get(0).getType());
        assertEquals("deep_one", list.get(0).getClueId());
    }

    @Test
    void yogContact02_city_optionalDeclineAndSeaBranch() {
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> city = svc.findRule("yog", "contact02", "city");
        assertTrue(city.isPresent());
        assertTrue(city.get().isSkipSkillCheck());
        assertTrue(city.get().hasOptionalOffer());
        assertTrue(city.get().hasOptionalDecline());
        assertEquals("remove_board_clue", city.get().getOptionalDecline());
        Optional<SearchContactDefinition> sea = svc.findRule("yog", "contact02", "sea");
        assertTrue(sea.isPresent());
        assertEquals("observation", sea.get().getSkill());
        assertEquals(-1, sea.get().getDiceBonus());
    }

    @Test
    void cthulhuContact02_city_influenceBranch() {
        SearchContactRuleService svc = new SearchContactRuleService();
        Optional<SearchContactDefinition> def = svc.findRule("cthulhu", "contact02", "city");
        assertTrue(def.isPresent());
        assertEquals("influence", def.get().getSkill());
        assertTrue(def.get().getOnSuccessEffects().stream().anyMatch(e -> "remove_board_clue".equals(e.getType())));
    }

    @Test
    void parsesImproveSkillWithOptionalSteps() {
        var list = SearchContactRuleService.parseEffectList("improve_skill:lore:2");
        assertEquals(1, list.size());
        assertEquals("improve_skill", list.get(0).getType());
        assertEquals("lore", list.get(0).getClueId());
        assertEquals(2, list.get(0).amountOr(0));
    }

    @Test
    void parsesImproveAnySkill() {
        var list = SearchContactRuleService.parseEffectList("improve_any_skill:3");
        assertEquals("improve_any_skill", list.get(0).getType());
        assertEquals(3, list.get(0).amountOr(0));
    }
}
