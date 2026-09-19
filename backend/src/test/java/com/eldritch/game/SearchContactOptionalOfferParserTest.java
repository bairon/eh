package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SearchContactOptionalOfferParserTest {

    @Test
    void legacyAlias_parsesToConditionAndArtifactName() {
        Optional<SearchContactOptionalOfferParser.ParsedAcquireOffer> p =
                SearchContactOptionalOfferParser.parseAcquire("dark_pact_ttka_halot");
        assertTrue(p.isPresent());
        assertEquals(2, p.get().steps().size());
        assertInstanceOf(SearchContactOptionalOfferParser.ConditionGrant.class, p.get().steps().get(0));
        assertEquals("condition21", ((SearchContactOptionalOfferParser.ConditionGrant) p.get().steps().get(0)).conditionId());
        assertInstanceOf(SearchContactOptionalOfferParser.ArtifactByName.class, p.get().steps().get(1));
        assertEquals("ttka_halot", ((SearchContactOptionalOfferParser.ArtifactByName) p.get().steps().get(1)).artifactName());
    }

    @Test
    void acquireSyntax_userExample() {
        Optional<SearchContactOptionalOfferParser.ParsedAcquireOffer> p =
                SearchContactOptionalOfferParser.parseAcquire("?acquire(dark_pact&&ttka_halot)");
        assertTrue(p.isPresent());
        assertEquals(2, p.get().steps().size());
    }

    @Test
    void acquireSyntax_explicitIds() {
        Optional<SearchContactOptionalOfferParser.ParsedAcquireOffer> p =
                SearchContactOptionalOfferParser.parseAcquire("?acquire(condition:condition21&&artifact:artifact01)");
        assertTrue(p.isPresent());
        assertEquals(2, p.get().steps().size());
        assertEquals("condition21", ((SearchContactOptionalOfferParser.ConditionGrant) p.get().steps().get(0)).conditionId());
        assertEquals("artifact01", ((SearchContactOptionalOfferParser.ArtifactById) p.get().steps().get(1)).artifactId());
    }

    @Test
    void whitespaceTolerant() {
        assertTrue(SearchContactOptionalOfferParser.parseAcquire(" ? ACQUIRE ( dark_pact && ttka_halot ) ").isPresent());
    }

    @Test
    void spendClue_improveObservation() {
        Optional<SearchContactOptionalOfferParser.ParsedSpendClueOffer> p =
                SearchContactOptionalOfferParser.parseSpendClue("?spend_clue(improve_skill:observation)");
        assertTrue(p.isPresent());
        assertEquals(1, p.get().cluesToSpend());
        assertEquals(1, p.get().payEffects().size());
        assertEquals("improve_skill", p.get().payEffects().get(0).getType());
        assertEquals("observation", p.get().payEffects().get(0).getClueId());
    }

    @Test
    void spendClue_twoCluesParsed() {
        Optional<SearchContactOptionalOfferParser.ParsedSpendClueOffer> p =
                SearchContactOptionalOfferParser.parseSpendClue("?spend_clue:2(improve_skill:will:2)");
        assertTrue(p.isPresent());
        assertEquals(2, p.get().cluesToSpend());
    }

    /** GAP-DISCARD-GATE: the yog.contact07.sea offer must parse into a spell cost plus a gate discard. */
    @Test
    void spendSpell_discardChosenGate() {
        Optional<SearchContactOptionalOfferParser.ParsedSpendSpellOffer> p =
                SearchContactOptionalOfferParser.parseSpendSpell("?spend_spell(discard_chosen_gate)");
        assertTrue(p.isPresent(), "?spend_spell(discard_chosen_gate) must parse");
        assertEquals(1, p.get().spellsToSpend());
        assertEquals(1, p.get().payEffects().size());
        assertEquals("discard_chosen_gate", p.get().payEffects().get(0).getType());
        assertTrue(
                SearchContactOptionalOfferParser.spendSpellOfferSummaryRu(p.get()).contains("врата"),
                "prompt summary must name the gate");
    }

    @Test
    void spendSpell_countParsed() {
        Optional<SearchContactOptionalOfferParser.ParsedSpendSpellOffer> p =
                SearchContactOptionalOfferParser.parseSpendSpell("?spend_spell:2(discard_chosen_gate)");
        assertTrue(p.isPresent());
        assertEquals(2, p.get().spellsToSpend());
    }

    /** The two cost families must not swallow each other's syntax. */
    @Test
    void spendSpellAndSpendClueDoNotOverlap() {
        assertTrue(
                SearchContactOptionalOfferParser.parseSpendClue("?spend_spell(discard_chosen_gate)")
                        .isEmpty(),
                "?spend_spell must not be accepted as a clue cost");
        assertTrue(
                SearchContactOptionalOfferParser.parseSpendSpell("?spend_clue(improve_skill:lore)")
                        .isEmpty(),
                "?spend_clue must not be accepted as a spell cost");
    }

    @Test
    void spendSpell_rejectsEmptyEffects() {
        assertTrue(SearchContactOptionalOfferParser.parseSpendSpell("?spend_spell()").isEmpty());
        assertTrue(SearchContactOptionalOfferParser.parseSpendSpell("?spend_spell").isEmpty());
        assertTrue(SearchContactOptionalOfferParser.parseSpendSpell("").isEmpty());
    }

    @Test
    void delay_improveSkillChoice() {
        Optional<SearchContactOptionalOfferParser.ParsedDelayOffer> p =
                SearchContactOptionalOfferParser.parseDelay("?delay(improve_skill_choice:1)");
        assertTrue(p.isPresent());
        assertEquals(1, p.get().payEffects().size());
        assertEquals("improve_skill_choice", p.get().payEffects().get(0).getType());
        assertTrue(SearchContactOptionalOfferParser.delayOfferSummaryRu(p.get()).contains("задержаться"));
    }

    @Test
    void improveSkill_withWillFollowUp() {
        Optional<SearchContactOptionalOfferParser.ParsedImproveSkillOffer> p =
                SearchContactOptionalOfferParser.parseImproveSkill(
                        "?improve_skill(improve_skill_choice:1;will;gain_random_condition:cursed)");
        assertTrue(p.isPresent());
        assertEquals("improve_skill_choice", p.get().improveEffect().getType());
        assertEquals("will", p.get().followUpSkill());
        assertEquals(1, p.get().followUpFailureEffects().size());
        assertTrue(SearchContactOptionalOfferParser.improveSkillOfferSummaryRu(p.get()).contains("will"));
    }

    @Test
    void takeCondition_debtForTwoClues() {
        Optional<SearchContactOptionalOfferParser.ParsedTakeConditionOffer> p =
                SearchContactOptionalOfferParser.parseTakeCondition(
                        "?take_condition(gain_random_debt,add_investigator_clue:random,add_investigator_clue:random)");
        assertTrue(p.isPresent());
        assertEquals(3, p.get().payEffects().size());
        assertTrue(SearchContactOptionalOfferParser.takeConditionOfferSummaryRu(p.get()).contains("долг"));
        assertTrue(SearchContactOptionalOfferParser.takeConditionOfferSummaryRu(p.get()).contains("2 улики"));
    }

    @Test
    void delay_twoTopSpells() {
        Optional<SearchContactOptionalOfferParser.ParsedDelayOffer> p =
                SearchContactOptionalOfferParser.parseDelay("?delay(gain_spell,gain_spell)");
        assertTrue(p.isPresent());
        assertEquals(2, p.get().payEffects().size());
        assertEquals("gain_spell", p.get().payEffects().get(0).getType());
    }
}
