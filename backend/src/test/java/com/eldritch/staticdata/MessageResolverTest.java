package com.eldritch.staticdata;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the {@code description -> localization key} indirection used by the rule files.
 *
 * <p>Rule decks stay language-neutral: {@code *.description} holds a key such as
 * {@code card.search.contact01.city}, and the prose lives in {@code cards_ru.properties}. Literal
 * values must keep working unchanged so existing data migrates gradually.
 */
class MessageResolverTest {

    private final MessageResolver resolver = new MessageResolver();

    @Test
    @DisplayName("recognises localization keys but not literal prose")
    void detectsKeys() {
        assertTrue(MessageResolver.isKey("card.search.contact01.city"));
        assertTrue(MessageResolver.isKey("card.common.contact03.sea.pass"));

        assertFalse(MessageResolver.isKey("На складе вы слышите лязгающий звук."));
        assertFalse(MessageResolver.isKey("At the warehouse you hear a clanking sound."));
        assertFalse(MessageResolver.isKey(""));
        assertFalse(MessageResolver.isKey(null));
        assertFalse(MessageResolver.isKey("card."));
    }

    @Test
    @DisplayName("resolves a key to Russian text")
    void resolvesRussian() {
        String key = "card.another.contact02.any";
        String ru = resolver.resolve(key, new Locale("ru"));

        assertFalse(ru.equals(key), "key was not resolved; cards_ru.properties may be missing");
        assertTrue(ru.contains("Таймс-сквер"), "unexpected Russian text: " + ru);
    }

    @Test
    @DisplayName("resolves the same key differently per locale")
    void resolvesPerLocale() {
        String key = "card.another.contact02.any";
        String ru = resolver.resolve(key, new Locale("ru"));
        String en = resolver.resolve(key, Locale.ENGLISH);

        assertFalse(ru.equals(en), "ru and en must differ for the same key");
    }

    @Test
    @DisplayName("literal text passes through untouched")
    void literalPassesThrough() {
        String literal = "На самой вершине острова вы нашли гигантскую дверь.";
        assertEquals(literal, resolver.resolve(literal, new Locale("ru")));
        assertEquals(literal, resolver.resolve(literal, Locale.ENGLISH));
    }

    @Test
    @DisplayName("blank and null are returned as-is")
    void handlesEmpty() {
        assertEquals("", resolver.resolve("", new Locale("ru")));
        assertEquals(null, resolver.resolve(null, new Locale("ru")));
    }

    @Test
    @DisplayName("unresolvable key is returned so the gap is visible")
    void unresolvableKeySurfaces() {
        String missing = "card.does.not.exist.anywhere";
        assertEquals(missing, resolver.resolve(missing, new Locale("ru")));
    }
}
