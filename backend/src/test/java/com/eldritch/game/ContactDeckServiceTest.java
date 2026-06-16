package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContactDeckServiceTest {

    @Test
    void arkhamResolvesToAmericaDeck() {
        ContactDeckService svc = new ContactDeckService();
        assertEquals("america", svc.resolveDeckKeyForBoardLocation("arkham").orElseThrow());
    }

    @Test
    void amazonUsesExpeditionSubdeck() {
        ContactDeckService svc = new ContactDeckService();
        assertEquals("expedition:amazon", svc.resolveDeckKeyForBoardLocation("amazon").orElseThrow());
    }

    @Test
    void drawAmericaProducesAssetUnderAmericaFolder() {
        ContactDeckService svc = new ContactDeckService();
        ContactDeckService.ContactDraw d = svc.drawFromDeckKey("america", new Random(1));
        assertTrue(d.assetPath().startsWith("assets/contact/america/"));
        assertTrue(d.assetPath().endsWith(".png"));
        assertEquals("america", d.deckKey());
    }

    @Test
    void drawSpecialYogUsesSpecialFolder() {
        ContactDeckService svc = new ContactDeckService();
        ContactDeckService.ContactDraw d = svc.drawFromDeckKey("special:yog", new Random(2));
        assertTrue(d.assetPath().contains("assets/contact/special/yog/"));
    }
}
