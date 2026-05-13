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
}
