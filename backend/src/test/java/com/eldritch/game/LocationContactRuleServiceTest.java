package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocationContactRuleServiceTest {

    @Test
    void americaArkhamContact01LoadsLoreRule() {
        Properties p = new Properties();
        p.setProperty("deck.assetsPrefix", "assets/contact/america/");
        p.setProperty("deck.cards", "contact01");
        p.setProperty("rule.contact01.arkham.preRoll", "gain_random_spell:incantation");
        p.setProperty("rule.contact01.arkham.skill", "lore");
        p.setProperty("rule.contact01.arkham.onFailure", "gain_condition:condition07");
        LocationContactRuleService svc = new LocationContactRuleService("america_contacts.properties", p);
        SearchContactDefinition def =
                svc.findRule("america", "contact01", "arkham").orElseThrow();
        assertEquals("lore", def.getSkill());
        assertTrue(def.getPreRollEffects().stream()
                .anyMatch(e -> "gain_random_spell".equalsIgnoreCase(e.getType())
                        && "incantation".equalsIgnoreCase(e.getClueId())));
        assertTrue(def.getOnFailureEffects().stream().anyMatch(e -> "gain_condition".equalsIgnoreCase(e.getType())));
    }

    @Test
    void americaClasspath_contact03ArkhamTopSpellOnSuccess() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("america", "contact03", "arkham").orElseThrow();
        assertEquals("lore", def.getSkill());
        assertEquals(1, def.getDiceBonus());
        assertTrue(def.getOnSuccessEffects().stream()
                .anyMatch(e -> "gain_spell".equalsIgnoreCase(e.getType())));
    }

    @Test
    void americaClasspath_contact02SanFranciscoSkillChoiceAndRandomInjury() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("america", "contact02", "sanfrancisco").orElseThrow();
        assertEquals("will", def.getSkill());
        assertEquals(-1, def.getDiceBonus());
        assertTrue(def.getOnSuccessEffects().stream()
                .anyMatch(e -> "improve_skill_choice".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 1));
        // Карта: «возьмите состояние Травма ноги» → gain_random_leg_injury (injury-пул, name-aware alias).
        assertTrue(def.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_leg_injury".equalsIgnoreCase(e.getType())));
    }

    @Test
    void americaClasspath_contact02ArkhamIncantationWillPlusOneRandomParanoia() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("america", "contact02", "arkham").orElseThrow();
        assertEquals("will", def.getSkill());
        assertEquals(1, def.getDiceBonus());
        assertTrue(def.getPreRollEffects().stream()
                .anyMatch(e -> "gain_random_spell".equalsIgnoreCase(e.getType())
                        && "incantation".equalsIgnoreCase(e.getClueId())));
        assertTrue(def.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_paranoia".equalsIgnoreCase(e.getType())));
    }

    @Test
    void americaClasspath_contact01BuenosAiresRandomBlessOnSuccess() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("america", "contact01", "buenosaires").orElseThrow();
        assertEquals("lore", def.getSkill());
        assertTrue(def.getOnSuccessEffects().stream()
                .anyMatch(e -> "gain_random_bless".equalsIgnoreCase(e.getType())));
    }

    @Test
    void americaClasspath_contact01SanFranciscoSpendClueOptional() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("america", "contact01", "sanfrancisco").orElseThrow();
        assertTrue(def.isSkipSkillCheck());
        assertTrue(def.hasOptionalOffer());
        assertTrue(def.getOptionalOffer().contains("spend_clue"));
        assertTrue(def.getOnSuccessEffects().isEmpty());
    }

    @Test
    void americaClasspath_contact04ArkhamSpendClueForIncantation() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("america", "contact04", "arkham").orElseThrow();
        assertTrue(def.isSkipSkillCheck());
        assertTrue(def.hasOptionalOffer());
        assertTrue(def.getOptionalOffer().contains("spend_clue"));
        assertTrue(def.getOptionalOffer().contains("gain_random_spell"));
        assertTrue(def.getOptionalOffer().contains("incantation"));
        assertTrue(def.getOnSuccessEffects().isEmpty());
    }

    @Test
    void americaClasspath_contact07ArkhamDelayForTwoTopSpells() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("america", "contact07", "arkham").orElseThrow();
        assertTrue(def.isSkipSkillCheck());
        assertTrue(def.hasOptionalOffer());
        assertTrue(def.getOptionalOffer().contains("delay"));
        assertTrue(def.getOptionalOffer().contains("gain_spell"));
        assertTrue(def.getOnSuccessEffects().isEmpty());
    }

    @Test
    void americaClasspath_contact05SanFranciscoDelayForSkillChoice() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("america", "contact05", "sanfrancisco").orElseThrow();
        assertTrue(def.isSkipSkillCheck());
        assertTrue(def.hasOptionalOffer());
        assertTrue(def.getOptionalOffer().contains("delay"));
        assertTrue(def.getOptionalOffer().contains("improve_skill_choice"));
        assertTrue(def.getOnSuccessEffects().isEmpty());
    }

    @Test
    void americaClasspath_contact04BuenosAiresSpendClueForRitual() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("america", "contact04", "buenosaires").orElseThrow();
        assertTrue(def.isSkipSkillCheck());
        assertTrue(def.hasOptionalOffer());
        assertTrue(def.getOptionalOffer().contains("spend_clue"));
        assertTrue(def.getOptionalOffer().contains("gain_random_spell"));
        assertTrue(def.getOptionalOffer().contains("ritual"));
        assertTrue(def.getOnSuccessEffects().isEmpty());
    }

    @Test
    void americaClasspath_contact01ArkhamCharmSpellPreRoll() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("america", "contact01", "arkham").orElseThrow();
        assertEquals("lore", def.getSkill());
        assertTrue(def.getPreRollEffects().stream()
                .anyMatch(e -> "gain_random_spell".equalsIgnoreCase(e.getType())
                        && "incantation".equalsIgnoreCase(e.getClueId())));
        assertTrue(def.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_condition".equalsIgnoreCase(e.getType())
                        && "condition07".equalsIgnoreCase(e.getClueId())));
        assertTrue(def.getOnSuccessEffects().isEmpty());
    }

    @Test
    void expeditionAmazonUsesSitePrefix() {
        Properties p = new Properties();
        p.setProperty("expedition.amazon.assetsPrefix", "x");
        p.setProperty("expedition.amazon.cards", "contact01");
        p.setProperty("amazon.rule.contact01.amazon.skill", "strength");
        LocationContactRuleService svc = new LocationContactRuleService("expedition_contacts.properties", p);
        SearchContactDefinition def =
                svc.findRule("expedition:amazon", "contact01", "amazon").orElseThrow();
        assertEquals("strength", def.getSkill());
    }

    @Test
    void ruleKeyPrefixExpedition() {
        assertTrue(
                LocationContactRuleService.ruleKeyPrefix("expedition:amazon", "contact01", "amazon")
                        .startsWith("amazon.rule.contact01.amazon."));
    }

    @Test
    void anotherDeckUsesAnyBranchWhenBoardLocationHasNoSpecificRule() {
        Properties p = new Properties();
        p.setProperty("deck.assetsPrefix", "assets/contact/another/");
        p.setProperty("deck.cards", "contact01");
        p.setProperty("rule.contact01.any.requiredSpace", "any");
        p.setProperty("rule.contact01.any.skill", "observation");
        p.setProperty("rule.contact01.any.diceBonus", "-1");
        p.setProperty("rule.contact01.any.pass.skill", "lore");
        p.setProperty("rule.contact01.any.pass.onSuccess", "add_investigator_clue:random");
        p.setProperty("rule.contact01.any.pass.onFailure", "damage_sanity:2");
        p.setProperty("rule.contact01.any.fail.skipCheck", "true");
        p.setProperty("rule.contact01.any.fail.onFailure", "damage_sanity:3");
        LocationContactRuleService svc = new LocationContactRuleService("another_contacts.properties", p);
        SearchContactDefinition def = svc.findRule("another", "contact01", "location05").orElseThrow();
        assertEquals("observation", def.getSkill());
        assertEquals(-1, def.getDiceBonus());
        assertTrue(def.hasBranchedAfterFirstRoll());
        assertEquals("lore", def.getSectionAfterFirstPass().getSkill());
        assertTrue(def.getOnSuccessEffects().isEmpty());
    }

    @Test
    void anotherClasspath_contact01ThreeSectionLayout() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("another", "contact01", "location01").orElseThrow();
        assertTrue(def.hasBranchedAfterFirstRoll());
        assertEquals("observation", def.getSkill());
        assertEquals(-1, def.getDiceBonus());
        assertEquals("lore", def.getSectionAfterFirstPass().getSkill());
    }

    @Test
    void anotherClasspath_contact18PodzemnyMirInfluenceWillSanity() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("another", "contact18", "location01").orElseThrow();
        assertEquals("influence", def.getSkill());
        assertEquals(0, def.getDiceBonus());
        assertFalse(def.getSectionAfterFirstPass().isSkipSkillCheck());
        assertEquals("will", def.getSectionAfterFirstPass().getSkill());
        assertTrue(def.getSectionAfterFirstPass().getOnSuccessEffects().stream()
                .anyMatch(e -> "close_gate".equalsIgnoreCase(e.getType())));
        assertTrue(def.getSectionAfterFirstPass().getOnFailureEffects().stream()
                .anyMatch(e -> "damage_sanity".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 1));
        assertTrue(def.getSectionAfterFirstFailure().isSkipSkillCheck());
    }

    @Test
    void anotherClasspath_contact19InfluenceLoreMinusOneTwoClues() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("another", "contact19", "location01").orElseThrow();
        assertEquals("influence", def.getSkill());
        assertEquals("lore", def.getSectionAfterFirstPass().getSkill());
        assertEquals(-1, def.getSectionAfterFirstPass().getDiceBonus());
        assertEquals(2, def.getSectionAfterFirstPass().getPreRollEffects().size());
        assertTrue(def.getSectionAfterFirstPass().getOnSuccessEffects().stream()
                .anyMatch(e -> "close_gate".equalsIgnoreCase(e.getType())));
        assertTrue(def.getSectionAfterFirstFailure().getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_condition".equalsIgnoreCase(e.getType())
                        && "detained".equalsIgnoreCase(e.getClueId())));
        assertTrue(def.getSectionAfterFirstFailure().isSkipSkillCheck());
    }

    @Test
    void anotherClasspath_contact20LoreNoSecondSectionEffectsOnRootPass() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("another", "contact20", "location01").orElseThrow();
        assertEquals("lore", def.getSkill());
        assertTrue(def.hasBranchedAfterFirstRoll());
        ContactCardSection pass = def.getSectionAfterFirstPass();
        assertEquals("influence", pass.getSkill());
        assertEquals(-1, pass.getDiceBonus());
        assertTrue(pass.getPreRollEffects().stream()
                .anyMatch(e -> "gain_random_spell".equalsIgnoreCase(e.getType())));
        assertTrue(pass.getOnSuccessEffects().stream()
                .anyMatch(e -> "add_investigator_clue".equalsIgnoreCase(e.getType())));
        assertTrue(pass.getOnSuccessEffects().stream()
                .anyMatch(e -> "close_gate".equalsIgnoreCase(e.getType())));
        assertTrue(pass.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_condition".equalsIgnoreCase(e.getType())
                        && "detained".equalsIgnoreCase(e.getClueId())));
        ContactCardSection fail = def.getSectionAfterFirstFailure();
        assertEquals("will", fail.getSkill());
        assertTrue(fail.getOnFailureEffects().stream()
                .anyMatch(e -> "damage_health".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 2));
        assertTrue(def.getOnSuccessEffects().isEmpty());
        assertTrue(def.getOnFailureEffects().isEmpty());
    }

    @Test
    void anotherClasspath_contact21LoreSkipCheckTwoCluesImproveWill() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("another", "contact21", "location01").orElseThrow();
        assertEquals("lore", def.getSkill());
        ContactCardSection pass = def.getSectionAfterFirstPass();
        assertTrue(pass.isSkipSkillCheck());
        assertTrue(pass.getOnSuccessEffects().stream()
                .anyMatch(e -> "improve_skill".equalsIgnoreCase(e.getType())
                        && "will".equalsIgnoreCase(e.getClueId())));
        assertTrue(pass.getOnSuccessEffects().stream()
                .anyMatch(e -> "close_gate".equalsIgnoreCase(e.getType())));
        ContactCardSection fail = def.getSectionAfterFirstFailure();
        assertEquals("observation", fail.getSkill());
        assertTrue(fail.getPreRollEffects().stream()
                .anyMatch(e -> "damage_health".equalsIgnoreCase(e.getType())));
        assertTrue(fail.getOnFailureEffects().stream()
                .anyMatch(e -> "discard_random_asset".equalsIgnoreCase(e.getType())));
    }

    @Test
    void anotherClasspath_contact22WillArtifactThenObservationMinusOne() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("another", "contact22", "location01").orElseThrow();
        assertEquals("will", def.getSkill());
        ContactCardSection pass = def.getSectionAfterFirstPass();
        assertEquals("observation", pass.getSkill());
        assertEquals(-1, pass.getDiceBonus());
        assertTrue(pass.getPreRollEffects().stream()
                .anyMatch(e -> "gain_artifact".equalsIgnoreCase(e.getType())));
        assertTrue(pass.getOnSuccessEffects().stream()
                .anyMatch(e -> "close_gate".equalsIgnoreCase(e.getType())));
        assertTrue(pass.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_amnesia".equalsIgnoreCase(e.getType())));
        ContactCardSection fail = def.getSectionAfterFirstFailure();
        assertEquals("strength", fail.getSkill());
        assertEquals(2, fail.getOnFailureEffects().size());
    }

    @Test
    void anotherClasspath_contact23ObservationImproveWillThenStrengthMinusOne() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("another", "contact23", "location01").orElseThrow();
        assertEquals("observation", def.getSkill());
        ContactCardSection pass = def.getSectionAfterFirstPass();
        assertEquals("strength", pass.getSkill());
        assertEquals(-1, pass.getDiceBonus());
        assertTrue(pass.getPreRollEffects().stream()
                .anyMatch(e -> "improve_skill".equalsIgnoreCase(e.getType())
                        && "will".equalsIgnoreCase(e.getClueId()) && e.amountOr(1) == 1));
        assertTrue(pass.getOnSuccessEffects().stream()
                .anyMatch(e -> "close_gate".equalsIgnoreCase(e.getType())));
        assertTrue(pass.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_back_injury".equalsIgnoreCase(e.getType())));
        ContactCardSection fail = def.getSectionAfterFirstFailure();
        assertEquals("will", fail.getSkill());
        assertTrue(fail.getPreRollEffects().stream()
                .anyMatch(e -> "gain_random_internal_injury".equalsIgnoreCase(e.getType())));
    }

    @Test
    void anotherClasspath_contact24InfluenceSkipCheckParanoia() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("another", "contact24", "location01").orElseThrow();
        assertEquals("influence", def.getSkill());
        ContactCardSection pass = def.getSectionAfterFirstPass();
        assertTrue(pass.isSkipSkillCheck());
        assertTrue(pass.getOnSuccessEffects().stream()
                .anyMatch(e -> "gain_artifact".equalsIgnoreCase(e.getType())));
        assertTrue(pass.getOnSuccessEffects().stream()
                .anyMatch(e -> "close_gate".equalsIgnoreCase(e.getType())));
        ContactCardSection fail = def.getSectionAfterFirstFailure();
        assertEquals("will", fail.getSkill());
        assertTrue(fail.getPreRollEffects().stream()
                .anyMatch(e -> "damage_sanity".equalsIgnoreCase(e.getType())));
        assertTrue(fail.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_condition".equalsIgnoreCase(e.getType())
                        && "condition06".equalsIgnoreCase(e.getClueId())));
    }

    @Test
    void anotherClasspath_allGateClosingTextsHaveCloseGateToken() {
        LocationContactRuleService svc = new LocationContactRuleService();
        for (int i = 1; i <= 24; i++) {
            String id = String.format("contact%02d", i);
            SearchContactDefinition def = svc.findRule("another", id, "location01").orElseThrow();
            assertGateClosingTokenForText(def, id);
        }
    }

    private static void assertGateClosingTokenForText(SearchContactDefinition def, String id) {
        if (!def.hasBranchedAfterFirstRoll()) {
            return;
        }
        ContactCardSection pass = def.getSectionAfterFirstPass();
        if (pass != null && mentionsGateClosing(pass.getDescription())) {
            assertTrue(pass.getOnSuccessEffects().stream()
                            .anyMatch(e -> "close_gate".equalsIgnoreCase(e.getType())),
                    id + " pass mentions closing gates but has no close_gate token");
        }
        ContactCardSection fail = def.getSectionAfterFirstFailure();
        if (fail != null
                && mentionsGateClosing(fail.getDescription())
                && !fail.getOnFailureEffects().isEmpty()) {
            assertTrue(fail.getOnSuccessEffects().stream()
                            .anyMatch(e -> "close_gate".equalsIgnoreCase(e.getType()))
                            || mentionsGateClosingOnlyAsOptionalCost(fail.getDescription()),
                    id + " fail mentions closing gates but has no close_gate token");
        }
    }

    private static boolean mentionsGateClosing(String text) {
        if (text == null) {
            return false;
        }
        String t = text.toLowerCase(java.util.Locale.ROOT);
        return t.contains("закройте эти врата") || t.contains("закрыть эти врата");
    }

    /** «можете сбросить 1 вещь, чтобы закрыть эти врата» — опциональная плата, отдельного токена нет. */
    private static boolean mentionsGateClosingOnlyAsOptionalCost(String text) {
        String t = text.toLowerCase(java.util.Locale.ROOT);
        return t.contains("чтобы закрыть эти врата");
    }

    @Test
    void anotherClasspath_noCardUsesDeprecatedDelayedToken() {
        LocationContactRuleService svc = new LocationContactRuleService();
        for (int i = 1; i <= 24; i++) {
            String id = String.format("contact%02d", i);
            SearchContactDefinition def = svc.findRule("another", id, "location01").orElseThrow();
            assertNoDelayedToken(def.getPreRollEffects(), id);
            assertNoDelayedToken(def.getOnSuccessEffects(), id);
            assertNoDelayedToken(def.getOnFailureEffects(), id);
            if (def.hasBranchedAfterFirstRoll()) {
                assertNoDelayedToken(def.getSectionAfterFirstPass().getPreRollEffects(), id);
                assertNoDelayedToken(def.getSectionAfterFirstPass().getOnSuccessEffects(), id);
                assertNoDelayedToken(def.getSectionAfterFirstPass().getOnFailureEffects(), id);
                assertNoDelayedToken(def.getSectionAfterFirstFailure().getPreRollEffects(), id);
                assertNoDelayedToken(def.getSectionAfterFirstFailure().getOnSuccessEffects(), id);
                assertNoDelayedToken(def.getSectionAfterFirstFailure().getOnFailureEffects(), id);
            }
        }
    }

    private static void assertNoDelayedToken(java.util.List<ContactEffect> effects, String id) {
        assertTrue(effects.stream().noneMatch(e -> "delayed".equalsIgnoreCase(e.getType())),
                id + " still uses deprecated 'delayed' token; use gain_random_condition:detained");
    }

    @Test
    void expeditionClasspath_amazonContact01ThreeSection() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def =
                svc.findRule("expedition:amazon", "contact01", "amazon").orElseThrow();
        assertTrue(def.hasBranchedAfterFirstRoll());
        assertEquals("strength", def.getSkill());
        assertEquals(0, def.getDiceBonus());
        assertEquals("lore", def.getSectionAfterFirstPass().getSkill());
        assertFalse(def.getSectionAfterFirstPass().isSkipSkillCheck());
        assertEquals(1, def.getSectionAfterFirstPass().getPreRollEffects().size());
        assertEquals("reduce_doom", def.getSectionAfterFirstPass().getPreRollEffects().get(0).getType());
        assertEquals("observation", def.getSectionAfterFirstFailure().getSkill());
        assertEquals(-1, def.getSectionAfterFirstFailure().getDiceBonus());
        assertEquals(2, def.getSectionAfterFirstFailure().getPreRollEffects().size());
    }

    @Test
    void specialClasspath_yogContact01ResolvesViaAnyBranch() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def =
                svc.findRule("special:yog", "contact01", "arkham").orElseThrow();
        assertTrue(def.hasBranchedAfterFirstRoll());
        assertEquals("lore", def.getSkill());
        assertEquals(-1, def.getDiceBonus());
        assertEquals("lore", def.getSectionAfterFirstPass().getSkill());
    }

    @Test
    void specialClasspath_allCardsHaveThreeSectionsWithDescriptions() {
        LocationContactRuleService svc = new LocationContactRuleService();
        String[] ancients = {"cthulhu", "yog"};
        for (String ancient : ancients) {
            for (int i = 1; i <= 6; i++) {
                String id = String.format("contact%02d", i);
                SearchContactDefinition def =
                        svc.findRule("special:" + ancient, id, "arkham").orElseThrow();
                String tag = ancient + "." + id;
                assertNotNull(def.getDescription(), tag + " root has no description");
                assertFalse(def.getDescription().isBlank(), tag + " root description empty");

                ContactCardSection pass = def.getSectionAfterFirstPass();
                assertNotNull(pass, tag + " has no pass section");
                assertNotNull(pass.getDescription(), tag + ".pass has no description");
                assertFalse(pass.getDescription().isBlank(), tag + ".pass description empty");

                ContactCardSection fail = def.getSectionAfterFirstFailure();
                assertNotNull(fail, tag + " has no fail section");
                assertNotNull(fail.getDescription(), tag + ".fail has no description");
                assertFalse(fail.getDescription().isBlank(), tag + ".fail description empty");
            }
        }
    }

    @Test
    void specialClasspath_noCardUsesDeprecatedDelayedToken() {
        LocationContactRuleService svc = new LocationContactRuleService();
        String[] ancients = {"cthulhu", "yog"};
        for (String ancient : ancients) {
            for (int i = 1; i <= 6; i++) {
                String id = String.format("contact%02d", i);
                SearchContactDefinition def =
                        svc.findRule("special:" + ancient, id, "arkham").orElseThrow();
                String tag = ancient + "." + id;
                assertNoDelayedToken(def.getPreRollEffects(), tag + ".root");
                assertNoDelayedToken(def.getOnSuccessEffects(), tag + ".root");
                assertNoDelayedToken(def.getOnFailureEffects(), tag + ".root");
                assertNoDelayedToken(def.getSectionAfterFirstPass().getPreRollEffects(), tag + ".pass");
                assertNoDelayedToken(def.getSectionAfterFirstPass().getOnSuccessEffects(), tag + ".pass");
                assertNoDelayedToken(def.getSectionAfterFirstPass().getOnFailureEffects(), tag + ".pass");
                assertNoDelayedToken(def.getSectionAfterFirstFailure().getPreRollEffects(), tag + ".fail");
                assertNoDelayedToken(def.getSectionAfterFirstFailure().getOnSuccessEffects(), tag + ".fail");
                assertNoDelayedToken(def.getSectionAfterFirstFailure().getOnFailureEffects(), tag + ".fail");
            }
        }
    }

    @Test
    void specialClasspath_cthulhuRootSectionsMatchCardIcons() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition c01 = svc.findRule("special:cthulhu", "contact01", "arkham").orElseThrow();
        assertEquals("lore", c01.getSkill());
        assertEquals(-1, c01.getDiceBonus());
        assertEquals("influence", c01.getSectionAfterFirstPass().getSkill());
        assertEquals(-1, c01.getSectionAfterFirstPass().getDiceBonus());

        SearchContactDefinition c02 = svc.findRule("special:cthulhu", "contact02", "arkham").orElseThrow();
        assertEquals("lore", c02.getSkill());
        assertEquals(-1, c02.getDiceBonus());
        assertEquals("observation", c02.getSectionAfterFirstPass().getSkill());
        assertEquals(-1, c02.getSectionAfterFirstPass().getDiceBonus());
        assertTrue(c02.getSectionAfterFirstPass().getOnSuccessEffects().stream()
                .anyMatch(e -> "gain_random_spell".equalsIgnoreCase(e.getType())));

        SearchContactDefinition c03 = svc.findRule("special:cthulhu", "contact03", "arkham").orElseThrow();
        assertEquals("observation", c03.getSkill());
        assertTrue(c03.getPreRollEffects().stream()
                .anyMatch(e -> "damage_sanity".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 1));
        assertTrue(c03.getSectionAfterFirstFailure().getOnFailureEffects().stream()
                .anyMatch(e -> "damage_sanity".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 3));

        SearchContactDefinition c05 = svc.findRule("special:cthulhu", "contact05", "arkham").orElseThrow();
        assertEquals("observation", c05.getSkill());
        assertEquals(-1, c05.getDiceBonus());
        assertEquals("lore", c05.getSectionAfterFirstPass().getSkill());
        assertTrue(c05.getSectionAfterFirstFailure().getOnFailureEffects().stream()
                .anyMatch(e -> "damage_health".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 3));
    }

    @Test
    void specialClasspath_cthulhuCard01FailRaisesDoom() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("special:cthulhu", "contact01", "arkham").orElseThrow();
        ContactCardSection fail = def.getSectionAfterFirstFailure();
        assertTrue(fail.isSkipSkillCheck(), "card text is unconditional: no second check");
        assertTrue(fail.getOnFailureEffects().stream()
                .anyMatch(e -> "advance_doom".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 1));
    }

    @Test
    void specialClasspath_cthulhuCard02FailIsDetained() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("special:cthulhu", "contact02", "arkham").orElseThrow();
        ContactCardSection fail = def.getSectionAfterFirstFailure();
        assertTrue(fail.isSkipSkillCheck());
        assertTrue(fail.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_condition".equalsIgnoreCase(e.getType())
                        && "detained".equalsIgnoreCase(e.getClueId())));
    }

    @Test
    void specialClasspath_cthulhuCard06HasSanityPreRollAndLegInjury() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("special:cthulhu", "contact06", "arkham").orElseThrow();
        assertEquals("observation", def.getSkill());
        assertEquals(-1, def.getDiceBonus());
        assertTrue(def.getPreRollEffects().stream()
                .anyMatch(e -> "damage_sanity".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 1));
        assertTrue(def.getSectionAfterFirstPass().getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_paranoia".equalsIgnoreCase(e.getType())));
        assertTrue(def.getSectionAfterFirstFailure().getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_leg_injury".equalsIgnoreCase(e.getType())));
    }

    @Test
    void specialClasspath_yogCardsRequireThreeSuccesses() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition c02 = svc.findRule("special:yog", "contact02", "arkham").orElseThrow();
        assertEquals(3, c02.getSectionAfterFirstPass().getSuccessesRequired());
        assertTrue(c02.getSectionAfterFirstPass().getOnFailureEffects().stream()
                .anyMatch(e -> "damage_sanity".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 3));

        SearchContactDefinition c03 = svc.findRule("special:yog", "contact03", "arkham").orElseThrow();
        assertEquals("observation", c03.getSkill());
        assertEquals(-1, c03.getDiceBonus());
        assertEquals(3, c03.getSectionAfterFirstPass().getSuccessesRequired());
        assertEquals("strength", c03.getSectionAfterFirstPass().getSkill());
        assertTrue(c03.getSectionAfterFirstPass().getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_condition".equalsIgnoreCase(e.getType())
                        && "cursed".equalsIgnoreCase(e.getClueId())));
    }

    @Test
    void specialClasspath_yogDevouredFailsGuardAgainstRegression() {
        LocationContactRuleService svc = new LocationContactRuleService();
        // «Вы сожраны» — безусловные исходы (skipCheck) с токеном devoured_investigator (GAP-DEVOURED закрыт).
        String[] devoured = {"contact01", "contact02", "contact03", "contact04"};
        for (String id : devoured) {
            SearchContactDefinition def = svc.findRule("special:yog", id, "arkham").orElseThrow();
            ContactCardSection fail = def.getSectionAfterFirstFailure();
            assertTrue(fail.isSkipSkillCheck(), id + ".fail should be unconditional");
            assertTrue(fail.getOnFailureEffects().stream()
                            .anyMatch(e -> "devoured_investigator".equalsIgnoreCase(e.getType())),
                    id + ".fail should devour the investigator (GAP-DEVOURED)");
            assertTrue(fail.getOnFailureEffects().stream()
                            .noneMatch(e -> "advance_doom".equalsIgnoreCase(e.getType())),
                    id + ".fail must not keep the old advance_doom placeholder");
        }
    }

    @Test
    void specialClasspath_yogCard05GrantsThreeConditionsOnFail() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("special:yog", "contact05", "arkham").orElseThrow();
        assertEquals("will", def.getSkill());
        assertEquals(-1, def.getDiceBonus());
        assertEquals("influence", def.getSectionAfterFirstPass().getSkill());
        ContactCardSection fail = def.getSectionAfterFirstFailure();
        assertTrue(fail.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_condition".equalsIgnoreCase(e.getType())
                        && "cursed".equalsIgnoreCase(e.getClueId())));
        assertTrue(fail.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_madness".equalsIgnoreCase(e.getType())));
        assertTrue(fail.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_injury".equalsIgnoreCase(e.getType())));
    }

    @Test
    void specialClasspath_yogCard06FailGrantsSpellsAndDarkPact() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("special:yog", "contact06", "arkham").orElseThrow();
        assertEquals("lore", def.getSkill());
        assertEquals(-1, def.getDiceBonus());
        assertEquals("will", def.getSectionAfterFirstPass().getSkill());
        assertTrue(def.getSectionAfterFirstPass().getOnFailureEffects().stream()
                .anyMatch(e -> "damage_sanity".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 3));
        ContactCardSection fail = def.getSectionAfterFirstFailure();
        assertTrue(fail.isSkipSkillCheck());
        assertTrue(fail.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_condition".equalsIgnoreCase(e.getType())
                        && "dark_pact".equalsIgnoreCase(e.getClueId())));
        assertEquals(2, fail.getOnFailureEffects().stream()
                .filter(e -> "gain_random_spell".equalsIgnoreCase(e.getType()))
                .count());
    }

    @Test
    void commonDeckResolvesWildBranchViaLocationSpace() {
        Properties p = new Properties();
        p.setProperty("deck.assetsPrefix", "assets/contact/common/");
        p.setProperty("deck.cards", "contact01");
        p.setProperty("rule.contact01.wild.skipCheck", "true");
        p.setProperty("rule.contact01.wild.onSuccess", "gain_random_asset");
        LocationContactRuleService svc = new LocationContactRuleService("common_contacts.properties", p);
        SearchContactDefinition def =
                svc.findRule("common", "contact01", "location09", "wild").orElseThrow();
        assertTrue(def.isSkipSkillCheck());
        assertTrue(def.getOnSuccessEffects().stream().anyMatch(e -> "gain_random_asset".equalsIgnoreCase(e.getType())));
    }

    @Test
    void asiaClasspath_contact08SydneyHasWeaponStub() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("asia", "contact08", "sydney").orElseThrow();
        assertTrue(def.isSkipSkillCheck());
        assertNotNull(def.getOptionalOffer());
        assertTrue(def.getOptionalOffer().contains("gain_random_asset"));
    }

    @Test
    void asiaClasspath_contact01ShanghaiImprovesLoreAndDamagesSanity() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("asia", "contact01", "shanghai").orElseThrow();
        assertEquals("observation", def.getSkill());
        assertTrue(def.getOnSuccessEffects().stream()
                .anyMatch(e -> "improve_skill".equalsIgnoreCase(e.getType())
                        && "lore".equalsIgnoreCase(e.getClueId())
                        && e.amountOr(1) == 1));
        assertTrue(def.getOnFailureEffects().stream()
                .anyMatch(e -> "damage_sanity".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 1));
    }

    @Test
    void asiaClasspath_contact01TokyoDamagesMonstersInChosenLocationAndBackInjury() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("asia", "contact01", "tokyo").orElseThrow();
        assertEquals("influence", def.getSkill());
        assertTrue(def.getOnSuccessEffects().stream()
                .anyMatch(e -> "damage_monsters_in_chosen_location".equalsIgnoreCase(e.getType())
                        && e.amountOr(2) == 2));
        assertTrue(def.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_back_injury".equalsIgnoreCase(e.getType())));
    }

    @Test
    void asiaClasspath_contact02TokyoDelaysForChosenMonsterDamage() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("asia", "contact02", "tokyo").orElseThrow();
        assertTrue(def.isSkipSkillCheck());
        assertTrue(def.hasOptionalOffer());
        assertTrue(def.getOptionalOffer().contains("damage_chosen_monster:3"));
    }

    @Test
    void asiaClasspath_contact02ShanghaiImprovesAnySkillChoice() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("asia", "contact02", "shanghai").orElseThrow();
        assertEquals("influence", def.getSkill());
        assertTrue(def.getOnSuccessEffects().stream()
                .anyMatch(e -> "improve_any_skill".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 1));
        assertTrue(def.getOnFailureEffects().stream()
                .anyMatch(e -> "damage_health".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 1));
    }

    @Test
    void asiaClasspath_contact03TokyoPullsChosenMonsterIntoCombat() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("asia", "contact03", "tokyo").orElseThrow();
        assertEquals("will", def.getSkill());
        assertTrue(def.getOnSuccessEffects().stream()
                .anyMatch(e -> "pull_chosen_monster_combat".equalsIgnoreCase(e.getType())));
        assertTrue(def.getOnFailureEffects().stream()
                .anyMatch(e -> "damage_health".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 2));
    }

    @Test
    void asiaClasspath_contact03SydneyImprovesStrengthBeforeInfluenceCheck() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("asia", "contact03", "sydney").orElseThrow();
        assertEquals("influence", def.getSkill());
        assertTrue(def.getPreRollEffects().stream()
                .anyMatch(e -> "improve_skill".equalsIgnoreCase(e.getType())
                        && "strength".equalsIgnoreCase(e.getClueId())));
        assertTrue(def.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_condition".equalsIgnoreCase(e.getType())
                        && "detained".equalsIgnoreCase(e.getClueId())));
    }

    @Test
    void asiaClasspath_contact04TokyoDamagesChosenMonsterByTwo() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("asia", "contact04", "tokyo").orElseThrow();
        assertEquals("influence", def.getSkill());
        assertTrue(def.getOnSuccessEffects().stream()
                .anyMatch(e -> "damage_chosen_monster".equalsIgnoreCase(e.getType()) && e.amountOr(2) == 2));
    }

    @Test
    void asiaClasspath_contact05SpendClueBranchesAreOptional() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition shanghai = svc.findRule("asia", "contact05", "shanghai").orElseThrow();
        assertTrue(shanghai.isSkipSkillCheck());
        assertTrue(shanghai.getOptionalOffer().contains("spend_clue"));
        assertTrue(shanghai.getOptionalOffer().contains("improve_skill:lore"));
        SearchContactDefinition sydney = svc.findRule("asia", "contact05", "sydney").orElseThrow();
        assertTrue(sydney.isSkipSkillCheck());
        assertTrue(sydney.getOptionalOffer().contains("improve_skill:strength"));
    }

    @Test
    void asiaClasspath_contact06ShanghaiUsesDetainedNotDeprecatedDelayed() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("asia", "contact06", "shanghai").orElseThrow();
        assertTrue(def.getPreRollEffects().stream()
                .anyMatch(e -> "improve_skill".equalsIgnoreCase(e.getType())
                        && "lore".equalsIgnoreCase(e.getClueId())));
        assertEquals("observation", def.getSkill());
        assertTrue(def.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_condition".equalsIgnoreCase(e.getType())
                        && "detained".equalsIgnoreCase(e.getClueId())));
        assertTrue(def.getOnFailureEffects().stream()
                .noneMatch(e -> "delayed".equalsIgnoreCase(e.getType())));
    }

    @Test
    void asiaClasspath_contact07ShanghaiDelayImprovesAnySkill() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("asia", "contact07", "shanghai").orElseThrow();
        assertTrue(def.isSkipSkillCheck());
        assertTrue(def.getOptionalOffer().contains("improve_any_skill:1"));
    }

    @Test
    void asiaClasspath_contact07TokyoSpendsClueToDiscardChosenMonster() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("asia", "contact07", "tokyo").orElseThrow();
        assertTrue(def.isSkipSkillCheck());
        assertTrue(def.getOptionalOffer().contains("spend_clue"));
        assertTrue(def.getOptionalOffer().contains("discard_chosen_monster"));
    }

    @Test
    void asiaClasspath_contact08TokyoMovesChosenMonster() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("asia", "contact08", "tokyo").orElseThrow();
        assertEquals("influence", def.getSkill());
        assertTrue(def.getOnSuccessEffects().stream()
                .anyMatch(e -> "move_chosen_monster".equalsIgnoreCase(e.getType())));
    }

    @Test
    void asiaClasspath_allCardsHaveBranchesAndDescriptions() {
        LocationContactRuleService svc = new LocationContactRuleService();
        String[] branches = {"shanghai", "tokyo", "sydney"};
        for (int i = 1; i <= 8; i++) {
            String id = String.format("contact%02d", i);
            for (String branch : branches) {
                SearchContactDefinition def = svc.findRule("asia", id, branch).orElseThrow();
                String description = def.getDescription();
                assertNotNull(description, id + "." + branch + " has no description");
                assertFalse(description.isBlank(), id + "." + branch + " has empty description");
            }
        }
    }

    @Test
    void asiaClasspath_noCardUsesDeprecatedDelayedToken() {
        LocationContactRuleService svc = new LocationContactRuleService();
        String[] branches = {"shanghai", "tokyo", "sydney"};
        for (int i = 1; i <= 8; i++) {
            String id = String.format("contact%02d", i);
            for (String branch : branches) {
                SearchContactDefinition def = svc.findRule("asia", id, branch).orElseThrow();
                assertNoDelayedToken(def.getPreRollEffects(), id + "." + branch);
                assertNoDelayedToken(def.getOnSuccessEffects(), id + "." + branch);
                assertNoDelayedToken(def.getOnFailureEffects(), id + "." + branch);
            }
        }
    }

    @Test
    void commonClasspath_allCardsHaveBranchesAndDescriptions() {
        LocationContactRuleService svc = new LocationContactRuleService();
        String[] branches = {"city", "wild", "sea"};
        for (int i = 1; i <= 8; i++) {
            String id = String.format("contact%02d", i);
            for (String branch : branches) {
                SearchContactDefinition def = svc.findRule("common", id, branch).orElseThrow();
                String description = def.getDescription();
                assertNotNull(description, id + "." + branch + " has no description");
                assertFalse(description.isBlank(), id + "." + branch + " has empty description");
            }
        }
    }

    @Test
    void commonClasspath_noCardUsesDeprecatedDelayedToken() {
        LocationContactRuleService svc = new LocationContactRuleService();
        String[] branches = {"city", "wild", "sea"};
        for (int i = 1; i <= 8; i++) {
            String id = String.format("contact%02d", i);
            for (String branch : branches) {
                SearchContactDefinition def = svc.findRule("common", id, branch).orElseThrow();
                assertNoDelayedToken(def.getPreRollEffects(), id + "." + branch);
                assertNoDelayedToken(def.getOnSuccessEffects(), id + "." + branch);
                assertNoDelayedToken(def.getOnFailureEffects(), id + "." + branch);
            }
        }
    }

    @Test
    void commonClasspath_contact01CityDetainedAndSeaArtifact() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition city = svc.findRule("common", "contact01", "city").orElseThrow();
        assertEquals("observation", city.getSkill());
        assertTrue(city.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_condition".equalsIgnoreCase(e.getType())
                        && "detained".equalsIgnoreCase(e.getClueId())));

        SearchContactDefinition sea = svc.findRule("common", "contact01", "sea").orElseThrow();
        assertEquals("observation", sea.getSkill());
        assertTrue(sea.getOnSuccessEffects().stream()
                .anyMatch(e -> "gain_artifact".equalsIgnoreCase(e.getType())));
    }

    @Test
    void commonClasspath_contact02CityClueAndWildClueOrLore() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition city = svc.findRule("common", "contact02", "city").orElseThrow();
        assertEquals("influence", city.getSkill());
        assertTrue(city.getOnSuccessEffects().stream()
                .anyMatch(e -> "spawn_board_clue".equalsIgnoreCase(e.getType())));
        assertTrue(city.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_debt".equalsIgnoreCase(e.getType())));

        SearchContactDefinition wild = svc.findRule("common", "contact02", "wild").orElseThrow();
        assertEquals("will", wild.getSkill());
        assertTrue(wild.getOnSuccessEffects().stream()
                .anyMatch(e -> "clue_or_improve_skill".equalsIgnoreCase(e.getType())
                        && "lore".equalsIgnoreCase(e.getClueId())));
    }

    @Test
    void commonClasspath_contact03SeaHandicapBlessAndHeal() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition sea = svc.findRule("common", "contact03", "sea").orElseThrow();
        assertEquals("lore", sea.getSkill());
        assertEquals(-1, sea.getDiceBonus());
        assertTrue(sea.getOnSuccessEffects().stream()
                .anyMatch(e -> "gain_random_bless".equalsIgnoreCase(e.getType())));
        assertTrue(sea.getOnSuccessEffects().stream()
                .anyMatch(e -> "heal_health".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 1));
        assertTrue(sea.getOnSuccessEffects().stream()
                .anyMatch(e -> "heal_sanity".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 1));
    }

    @Test
    void commonClasspath_contact04WildLegInjuryAndSeaAlly() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition wild = svc.findRule("common", "contact04", "wild").orElseThrow();
        assertEquals("observation", wild.getSkill());
        assertTrue(wild.getOnSuccessEffects().stream()
                .anyMatch(e -> "move_to_random_adjacent".equalsIgnoreCase(e.getType())));
        assertTrue(wild.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_leg_injury".equalsIgnoreCase(e.getType())));

        SearchContactDefinition sea = svc.findRule("common", "contact04", "sea").orElseThrow();
        assertTrue(sea.getOnSuccessEffects().stream()
                .anyMatch(e -> "gain_random_asset".equalsIgnoreCase(e.getType())
                        && "ally".equalsIgnoreCase(e.getClueId())));
        assertTrue(sea.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_paranoia".equalsIgnoreCase(e.getType())));
    }

    @Test
    void commonClasspath_contact05WeaponAndOptionalOffers() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition city = svc.findRule("common", "contact05", "city").orElseThrow();
        assertEquals("influence", city.getSkill());
        assertTrue(city.getOnSuccessEffects().stream()
                .anyMatch(e -> "gain_random_asset".equalsIgnoreCase(e.getType())
                        && "item-weapon".equalsIgnoreCase(e.getClueId())));

        SearchContactDefinition wild = svc.findRule("common", "contact05", "wild").orElseThrow();
        assertTrue(wild.isSkipSkillCheck());
        assertTrue(wild.getOptionalOffer().contains("spend_clue"));
        assertTrue(wild.getOptionalOffer().contains("gain_artifact"));

        SearchContactDefinition sea = svc.findRule("common", "contact05", "sea").orElseThrow();
        assertTrue(sea.isSkipSkillCheck());
        assertTrue(sea.getOptionalOffer().contains("delay"));
        assertTrue(sea.getOptionalOffer().contains("gain_artifact"));
    }

    @Test
    void commonClasspath_contact06TomeAndSeaClueOrStrength() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition city = svc.findRule("common", "contact06", "city").orElseThrow();
        assertEquals("lore", city.getSkill());
        assertEquals(-1, city.getDiceBonus());
        assertTrue(city.getOnSuccessEffects().stream()
                .anyMatch(e -> "gain_artifact".equalsIgnoreCase(e.getType())
                        && "tome".equalsIgnoreCase(e.getClueId())));

        SearchContactDefinition sea = svc.findRule("common", "contact06", "sea").orElseThrow();
        assertEquals("lore", sea.getSkill());
        assertTrue(sea.getOnSuccessEffects().stream()
                .anyMatch(e -> "clue_or_improve_skill".equalsIgnoreCase(e.getType())
                        && "strength".equalsIgnoreCase(e.getClueId())));
    }

    @Test
    void commonClasspath_contact07WildMadnessAndDetained() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition wild = svc.findRule("common", "contact07", "wild").orElseThrow();
        assertEquals("observation", wild.getSkill());
        assertTrue(wild.getOnSuccessEffects().stream()
                .anyMatch(e -> "move_to_random_adjacent".equalsIgnoreCase(e.getType())));
        assertFalse(wild.getOnFailureEffects().isEmpty(),
                "contact07.wild must include madness and detained");
        assertTrue(wild.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_condition".equalsIgnoreCase(e.getType())
                        && "detained".equalsIgnoreCase(e.getClueId())));

        SearchContactDefinition city = svc.findRule("common", "contact07", "city").orElseThrow();
        assertTrue(city.getOnSuccessEffects().stream()
                .anyMatch(e -> "gain_random_asset".equalsIgnoreCase(e.getType())
                        && "ally".equalsIgnoreCase(e.getClueId())));
    }

    @Test
    void commonClasspath_contact08CityPreRollAndWildInfluence() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition city = svc.findRule("common", "contact08", "city").orElseThrow();
        assertEquals("observation", city.getSkill());
        assertTrue(city.getPreRollEffects().stream()
                .anyMatch(e -> "heal_sanity".equalsIgnoreCase(e.getType()) && e.amountOr(0) == 2));

        SearchContactDefinition wild = svc.findRule("common", "contact08", "wild").orElseThrow();
        assertEquals("lore", wild.getSkill());
        assertTrue(wild.getOnSuccessEffects().stream()
                .anyMatch(e -> "clue_or_improve_skill".equalsIgnoreCase(e.getType())
                        && "influence".equalsIgnoreCase(e.getClueId())));

        SearchContactDefinition sea = svc.findRule("common", "contact08", "sea").orElseThrow();
        assertEquals("influence", sea.getSkill());
        assertTrue(sea.getOnSuccessEffects().stream()
                .anyMatch(e -> "add_investigator_clue".equalsIgnoreCase(e.getType())));
    }

    @Test
    void europeClasspath_allCardsHaveBranchesAndDescriptions() {
        LocationContactRuleService svc = new LocationContactRuleService();
        String[] branches = {"london", "rome", "istanbul"};
        for (int i = 1; i <= 8; i++) {
            String id = String.format("contact%02d", i);
            for (String branch : branches) {
                SearchContactDefinition def = svc.findRule("europe", id, branch).orElseThrow();
                String description = def.getDescription();
                assertNotNull(description, id + "." + branch + " has no description");
                assertFalse(description.isBlank(), id + "." + branch + " has empty description");
            }
        }
    }

    @Test
    void europeClasspath_noCardUsesDeprecatedDelayedToken() {
        LocationContactRuleService svc = new LocationContactRuleService();
        String[] branches = {"london", "rome", "istanbul"};
        for (int i = 1; i <= 8; i++) {
            String id = String.format("contact%02d", i);
            for (String branch : branches) {
                SearchContactDefinition def = svc.findRule("europe", id, branch).orElseThrow();
                assertNoDelayedToken(def.getPreRollEffects(), id + "." + branch);
                assertNoDelayedToken(def.getOnSuccessEffects(), id + "." + branch);
                assertNoDelayedToken(def.getOnFailureEffects(), id + "." + branch);
            }
        }
    }

    @Test
    void europeClasspath_contact01LondonBlessAndRomeStrength() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition london = svc.findRule("europe", "contact01", "london").orElseThrow();
        assertEquals("observation", london.getSkill());
        assertTrue(london.getOnSuccessEffects().stream()
                .anyMatch(e -> "gain_random_bless".equalsIgnoreCase(e.getType())));
        assertTrue(london.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_condition".equalsIgnoreCase(e.getType())
                        && "detained".equalsIgnoreCase(e.getClueId())));

        SearchContactDefinition rome = svc.findRule("europe", "contact01", "rome").orElseThrow();
        assertEquals("influence", rome.getSkill());
        assertTrue(rome.getOnSuccessEffects().stream()
                .anyMatch(e -> "improve_skill".equalsIgnoreCase(e.getType())
                        && "strength".equalsIgnoreCase(e.getClueId())));

        SearchContactDefinition istanbul = svc.findRule("europe", "contact01", "istanbul").orElseThrow();
        assertEquals(-1, istanbul.getDiceBonus());
        assertTrue(istanbul.getOnSuccessEffects().stream()
                .anyMatch(e -> "improve_any_skill".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 1));
        assertTrue(istanbul.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_debt".equalsIgnoreCase(e.getType())));
    }

    @Test
    void europeClasspath_contact02LondonTwoCluesAndRomeWillPreRoll() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition london = svc.findRule("europe", "contact02", "london").orElseThrow();
        assertEquals("observation", london.getSkill());
        assertEquals(2, london.getOnSuccessEffects().stream()
                .filter(e -> "spawn_board_clue".equalsIgnoreCase(e.getType()))
                .count());

        SearchContactDefinition rome = svc.findRule("europe", "contact02", "rome").orElseThrow();
        assertTrue(rome.getPreRollEffects().stream()
                .anyMatch(e -> "improve_skill".equalsIgnoreCase(e.getType())
                        && "will".equalsIgnoreCase(e.getClueId())));
        assertTrue(rome.getOnFailureEffects().stream()
                .anyMatch(e -> "damage_health".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 1));
        assertTrue(rome.getOnFailureEffects().stream()
                .anyMatch(e -> "damage_sanity".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 1));

        SearchContactDefinition istanbul = svc.findRule("europe", "contact02", "istanbul").orElseThrow();
        assertTrue(istanbul.isSkipSkillCheck());
        assertTrue(istanbul.getOptionalOffer().contains("improve_skill_choice"));
    }

    @Test
    void europeClasspath_contact03LondonHandicapAndRomeDiscardsBless() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition london = svc.findRule("europe", "contact03", "london").orElseThrow();
        assertEquals("observation", london.getSkill());
        assertEquals(-1, london.getDiceBonus());
        assertTrue(london.getOnSuccessEffects().stream()
                .anyMatch(e -> "add_investigator_clue".equalsIgnoreCase(e.getType())));

        SearchContactDefinition rome = svc.findRule("europe", "contact03", "rome").orElseThrow();
        assertEquals(-1, rome.getDiceBonus());
        assertTrue(rome.getOnFailureEffects().stream()
                .anyMatch(e -> "damage_sanity".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 1));
        assertTrue(rome.getOnFailureEffects().stream()
                .anyMatch(e -> "discard_chosen_condition".equalsIgnoreCase(e.getType())
                        && "boon".equalsIgnoreCase(e.getClueId())));

        SearchContactDefinition istanbul = svc.findRule("europe", "contact03", "istanbul").orElseThrow();
        assertEquals("lore", istanbul.getSkill());
        assertTrue(istanbul.getOnSuccessEffects().stream()
                .anyMatch(e -> "improve_skill".equalsIgnoreCase(e.getType())
                        && "influence".equalsIgnoreCase(e.getClueId())));
    }

    @Test
    void europeClasspath_contact04OptionalOffersUseSupportedTokens() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition london = svc.findRule("europe", "contact04", "london").orElseThrow();
        assertTrue(london.isSkipSkillCheck());
        assertTrue(london.getOptionalOffer().contains("take_condition"));
        assertTrue(london.getOptionalOffer().contains("gain_random_debt"));

        SearchContactDefinition rome = svc.findRule("europe", "contact04", "rome").orElseThrow();
        assertTrue(rome.isSkipSkillCheck());
        assertTrue(rome.getOptionalOffer().contains("delay"));
        assertTrue(rome.getOptionalOffer().contains("gain_random_bless"));

        SearchContactDefinition istanbul = svc.findRule("europe", "contact04", "istanbul").orElseThrow();
        assertEquals("will", istanbul.getSkill());
        assertTrue(istanbul.getOnSuccessEffects().stream()
                .anyMatch(e -> "improve_skill".equalsIgnoreCase(e.getType())
                        && "influence".equalsIgnoreCase(e.getClueId())));
        assertTrue(istanbul.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_madness".equalsIgnoreCase(e.getType())));
    }

    @Test
    void europeClasspath_contact05LondonStrengthAndIstanbulSpendClue() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition london = svc.findRule("europe", "contact05", "london").orElseThrow();
        assertEquals("strength", london.getSkill());
        assertTrue(london.getPreRollEffects().stream()
                .anyMatch(e -> "spawn_clue_in_chosen_location".equalsIgnoreCase(e.getType())));
        assertTrue(london.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_condition".equalsIgnoreCase(e.getType())
                        && "detained".equalsIgnoreCase(e.getClueId())));

        SearchContactDefinition rome = svc.findRule("europe", "contact05", "rome").orElseThrow();
        assertEquals("will", rome.getSkill());
        assertTrue(rome.getOnSuccessEffects().stream()
                .anyMatch(e -> "improve_skill".equalsIgnoreCase(e.getType())
                        && "will".equalsIgnoreCase(e.getClueId())));
        assertTrue(rome.getOnFailureEffects().stream()
                .anyMatch(e -> "damage_sanity".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 1));

        SearchContactDefinition istanbul = svc.findRule("europe", "contact05", "istanbul").orElseThrow();
        assertTrue(istanbul.isSkipSkillCheck());
        assertTrue(istanbul.getOptionalOffer().contains("spend_clue"));
        assertTrue(istanbul.getOptionalOffer().contains("improve_skill"));
        assertTrue(istanbul.getOptionalOffer().contains("influence"));
    }

    @Test
    void europeClasspath_contact06LondonChosenClueAndIstanbulPreRoll() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition london = svc.findRule("europe", "contact06", "london").orElseThrow();
        assertEquals("observation", london.getSkill());
        assertTrue(london.getOnSuccessEffects().stream()
                .anyMatch(e -> "spawn_clue_in_chosen_location".equalsIgnoreCase(e.getType())));
        assertTrue(london.getOnFailureEffects().stream()
                .anyMatch(e -> "damage_sanity".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 1));

        SearchContactDefinition rome = svc.findRule("europe", "contact06", "rome").orElseThrow();
        assertTrue(rome.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_condition".equalsIgnoreCase(e.getType())
                        && "detained".equalsIgnoreCase(e.getClueId())));

        SearchContactDefinition istanbul = svc.findRule("europe", "contact06", "istanbul").orElseThrow();
        assertTrue(istanbul.getPreRollEffects().stream()
                .anyMatch(e -> "improve_skill".equalsIgnoreCase(e.getType())
                        && "influence".equalsIgnoreCase(e.getClueId())));
        assertEquals("will", istanbul.getSkill());
        assertTrue(istanbul.getOnFailureEffects().stream()
                .anyMatch(e -> "damage_health".equalsIgnoreCase(e.getType()) && e.amountOr(1) == 2));
    }

    @Test
    void europeClasspath_contact07And08Rules() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition c07london = svc.findRule("europe", "contact07", "london").orElseThrow();
        assertEquals(2, c07london.getPreRollEffects().stream()
                .filter(e -> "spawn_board_clue".equalsIgnoreCase(e.getType()))
                .count());
        assertTrue(c07london.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_internal_injury".equalsIgnoreCase(e.getType())));

        SearchContactDefinition c07rome = svc.findRule("europe", "contact07", "rome").orElseThrow();
        assertTrue(c07rome.isSkipSkillCheck());
        assertTrue(c07rome.getOptionalOffer().contains("improve_skill"));
        assertTrue(c07rome.getOptionalOffer().contains("gain_random_condition"));

        SearchContactDefinition c08london = svc.findRule("europe", "contact08", "london").orElseThrow();
        assertTrue(c08london.isSkipSkillCheck());
        assertTrue(c08london.getOptionalOffer().contains("delay"));
        assertTrue(c08london.getOptionalOffer().contains("spawn_board_clue"));

        SearchContactDefinition c08rome = svc.findRule("europe", "contact08", "rome").orElseThrow();
        assertTrue(c08rome.getPreRollEffects().stream()
                .anyMatch(e -> "improve_skill".equalsIgnoreCase(e.getType())
                        && "will".equalsIgnoreCase(e.getClueId())));
        assertEquals(-1, c08rome.getDiceBonus());
        assertTrue(c08rome.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_paranoia".equalsIgnoreCase(e.getType())));

        SearchContactDefinition c08istanbul = svc.findRule("europe", "contact08", "istanbul").orElseThrow();
        assertEquals("observation", c08istanbul.getSkill());
        assertTrue(c08istanbul.getOnSuccessEffects().stream()
                .anyMatch(e -> "gain_random_bless".equalsIgnoreCase(e.getType())));
        assertTrue(c08istanbul.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_back_injury".equalsIgnoreCase(e.getType())));
    }

    @Test
    void asiaClasspath_optionalBranchesUseSupportedOfferTokens() {
        LocationContactRuleService svc = new LocationContactRuleService();
        String[] branches = {"shanghai", "tokyo", "sydney"};
        for (int i = 1; i <= 8; i++) {
            String id = String.format("contact%02d", i);
            for (String branch : branches) {
                SearchContactDefinition def = svc.findRule("asia", id, branch).orElseThrow();
                if (def.isSkipSkillCheck() && def.hasOptionalOffer()) {
                    String offer = def.getOptionalOffer();
                    assertNotNull(offer, id + "." + branch + " optionalOffer is null");
                    assertTrue(offer.contains("delay(")
                                    || offer.contains("spend_clue(")
                                    || offer.contains("take_condition(")
                                    || offer.contains("improve_skill("),
                            id + "." + branch + " uses an unsupported optionalOffer: " + offer);
                }
            }
        }
    }

    @Test
    void loadsDescriptionFromRuleProperties() {
        Properties p = new Properties();
        p.setProperty("rule.contact01.arkham.description", "Текст карты");
        p.setProperty("rule.contact01.arkham.skill", "lore");
        LocationContactRuleService svc = new LocationContactRuleService("america_contacts.properties", p);
        SearchContactDefinition def = svc.findRule("america", "contact01", "arkham").orElseThrow();
        assertEquals("Текст карты", def.getDescription());
    }

    @Test
    void loadsLegacyExpeditionPassDescription() {
        Properties p = new Properties();
        p.setProperty("amazon.rule.contact01.amazon.description.pass", "Секция 2");
        p.setProperty("amazon.rule.contact01.amazon.pass.skill", "lore");
        p.setProperty("amazon.rule.contact01.amazon.fail.skill", "observation");
        p.setProperty("amazon.rule.contact01.amazon.skill", "strength");
        LocationContactRuleService svc = new LocationContactRuleService("expedition_contacts.properties", p);
        SearchContactDefinition def = svc.findRule("expedition:amazon", "contact01", "amazon").orElseThrow();
        assertEquals("Секция 2", def.getSectionAfterFirstPass().getDescription());
    }
}
