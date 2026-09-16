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
        assertTrue(def.getOnFailureEffects().stream()
                .anyMatch(e -> "gain_random_injury".equalsIgnoreCase(e.getType())));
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
        assertEquals("observation", def.getSectionAfterFirstPass().getSkill());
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
