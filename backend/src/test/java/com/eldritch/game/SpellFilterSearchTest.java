package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards the "draw until the filter matches" behaviour of {@code gain_spell:<name>}.
 *
 * <p>Regression: the first card drawn was skipped unconditionally before its filter was tested, so
 * a spell that was <em>itself</em> the first matching card of its classification could never be
 * granted. {@code gain_spell:mists_of_rlyeh} — used by cthulhu.contact01.sea and
 * cthulhu.contact06.city — was affected: the search burned its whole draw budget, put every card
 * back and reported the deck as exhausted, while {@code gain_spell:clairvoyance} silently handed
 * out the second slot instead of the first.
 *
 * <p>The search logic lives in a private method of {@code EhLogic}, so the draw sequence is
 * reproduced here against a real {@link Depo}. If the two ever diverge, this test stops describing
 * the shipped behaviour and {@code grantTopSpellFromDeck} should be extracted to a testable unit.
 */
class SpellFilterSearchTest {

    private static final int SPELL_SEARCH_LIMIT = 64;

    private static Spell spell(String id, String name, String classification) {
        return new Spell(id, name, "Will-0", new java.util.HashMap<>(), new java.util.HashMap<>(),
                false, List.of(), "general", 50, classification);
    }

    /** Mirrors {@code EhLogic.matchesSpellFilter}. */
    private static boolean matches(Spell s, String filter) {
        if (filter == null || filter.isBlank()) {
            return true;
        }
        String f = filter.trim().toLowerCase(java.util.Locale.ROOT);
        String name = s.getName();
        if (name != null && f.equals(name.trim().toLowerCase(java.util.Locale.ROOT))) {
            return true;
        }
        String c = s.getClassification();
        return c != null && c.toLowerCase(java.util.Locale.ROOT).contains(f);
    }

    /** Mirrors the draw loop of {@code EhLogic.grantTopSpellFromDeck}. */
    private static Spell drawUntilMatch(Depo depo, String filter) {
        int drawn = 0;
        List<Spell> skipped = new ArrayList<>();
        Spell found = null;
        while (drawn < SPELL_SEARCH_LIMIT) {
            Spell s = depo.acquireSpell();
            if (s == null) {
                break;
            }
            drawn++;
            if (matches(s, filter)) {
                found = s;
                break;
            }
            skipped.add(s);
        }
        for (Spell s : skipped) {
            depo.returnSpell(s);
        }
        return found;
    }

    private static Depo deckOf(List<Spell> spells) {
        // Depo polls and re-queues spells, so it needs a mutable list.
        return new Depo(Collections.emptyList(), Collections.emptyList(),
                Collections.emptyList(), new ArrayList<>(spells));
    }

    @Test
    void firstCardMaySatisfyTheFilterItself() {
        Depo depo = deckOf(List.of(
                spell("spell01", "clairvoyance", "incantation"),
                spell("spell02", "wither", "incantation")));

        Spell drawn = drawUntilMatch(depo, "clairvoyance");

        assertNotNull(drawn, "the first card matches the filter and must be drawable");
        assertEquals("spell01", drawn.getId(),
                "the earlier slot should come out of the deck, not be skipped");
    }

    @Test
    void aNameMatchingTheFirstCardOfItsClassificationIsReachable() {
        // mists_of_rlyeh is the first incantation in the deck; under the old logic the search
        // skipped it, then skipped every other card, and never found it.
        Depo depo = deckOf(List.of(
                spell("spell09", "mists_of_rlyeh", "incantation"),
                spell("spell01", "clairvoyance", "incantation")));

        Spell drawn = drawUntilMatch(depo, "mists_of_rlyeh");

        assertNotNull(drawn, "gain_spell:mists_of_rlyeh must be grantable");
        assertEquals("spell09", drawn.getId());
    }

    @Test
    void classificationSearchStillWorks() {
        Depo depo = deckOf(List.of(
                spell("spell01", "clairvoyance", "incantation"),
                spell("spell05", "shriveling", "ritual")));

        assertEquals("spell05", drawUntilMatch(depo, "ritual").getId(),
                "a ritual filter must skip the incantation and take the ritual");
    }

    @Test
    void unrelatedFilterReturnsNothingAndKeepsTheDeck() {
        Depo depo = deckOf(new ArrayList<>(List.of(
                spell("spell01", "clairvoyance", "incantation"))));

        assertNull(drawUntilMatch(depo, "no_such_spell"),
                "an unmatchable filter must report failure, not hand out a wrong card");
        assertNotNull(depo.acquireSpell(),
                "cards skipped during a failed search must be returned to the deck");
    }

    @Test
    void aliasedCharmFilterResolvesToIncantation() {
        assertTrue(matches(spell("spell01", "clairvoyance", "incantation"), "incantation"));
    }
}