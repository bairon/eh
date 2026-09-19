package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Wave-3 data-level guards:
 * <ul>
 *   <li><b>GAP-AMBUSH-MONSTER</b> — {@code spawn_monster} places without combat, {@code spawn_*_combat} ambushes.</li>
 *   <li><b>GAP-ARTIFACT-ASSET</b> — {@code gain_asset:artifactNN} must be an artifact deck draw.</li>
 *   <li><b>GAP-OPTIONAL-FALLBACK</b> — {@code azathoth.contact05.sea} is a pure yes/no, no skill check.</li>
 * </ul>
 */
class Wave3RuleFixesTest {

    /** «Выложите 1 монстра в свою локацию» must not start a fight. */
    @Test
    void cthulhuContact06FailPlacesMonsterWithoutCombat() {
        LocationContactRuleService svc = new LocationContactRuleService();
        SearchContactDefinition def = svc.findRule("special:cthulhu", "contact06", "arkham").orElseThrow();
        ContactCardSection fail = def.getSectionAfterFirstFailure();

        assertTrue(fail.isSkipSkillCheck(), "fail branch is unconditional");
        assertTrue(
                fail.getOnFailureEffects().stream()
                        .anyMatch(e -> "spawn_monster".equalsIgnoreCase(e.getType())),
                "card text says «выложите 1 монстра в свою локацию» — must place without combat");
        assertFalse(
                fail.getOnFailureEffects().stream()
                        .anyMatch(e -> "spawn_ambush_combat".equalsIgnoreCase(e.getType())
                                || "spawn_random_monster_combat".equalsIgnoreCase(e.getType())),
                "placing a monster must not trigger ambush combat (GAP-AMBUSH-MONSTER)");
    }

    /** Ambush cards must keep using the combat token — the two must not be conflated. */
    @Test
    void ambushCardsStillUseCombatTokens() {
        SearchContactRuleService svc = new SearchContactRuleService();
        SearchContactDefinition deepOne = svc.findRule("cthulhu", "contact04", "city").orElseThrow();
        assertTrue(
                deepOne.getOnFailureEffects().stream()
                        .anyMatch(e -> "spawn_ambush_combat".equalsIgnoreCase(e.getType())),
                "cthulhu.contact04.city is a genuine ambush and must still fight");

        SearchContactDefinition starSpawn = svc.findRule("cthulhu", "contact05", "sea").orElseThrow();
        assertTrue(
                starSpawn.getOnFailureEffects().stream()
                        .anyMatch(e -> "spawn_ambush_combat".equalsIgnoreCase(e.getType())),
                "cthulhu.contact05.sea ambush must still fight");
    }

    /** Artifacts handed out by search contacts must be deck draws, not hand-written asset ids. */
    @Test
    void artifactGrantsOnSearchContactsUseArtifactTokenOrKnownArtifactAsset() {
        SearchContactRuleService svc = new SearchContactRuleService();
        SearchContactDefinition statue = svc.findRule("cthulhu", "contact03", "sea").orElseThrow();
        assertTrue(
                statue.getOnSuccessEffects().stream()
                        .anyMatch(e -> "gain_asset".equalsIgnoreCase(e.getType())
                                && "artifact13".equalsIgnoreCase(e.getClueId())),
                "cthulhu.contact03.sea grants artifact13");

        SearchContactDefinition ruby = svc.findRule("cthulhu", "contact08", "sea").orElseThrow();
        assertTrue(
                ruby.getOnSuccessEffects().stream()
                        .anyMatch(e -> "gain_asset".equalsIgnoreCase(e.getType())
                                && "artifact05".equalsIgnoreCase(e.getClueId())),
                "cthulhu.contact08.sea grants artifact05");
    }

    /** Both ids above must really exist in artifacts.properties, otherwise the draw is refused. */
    @Test
    void grantedArtifactIdsExistInArtifactData() {
        ArtifactService artifacts = new ArtifactService();
        List<String> ids = artifacts.getArtifacts().stream().map(Artifact::getId).toList();
        assertTrue(ids.contains("artifact13"), "artifact13 must exist, ids=" + ids);
        assertTrue(ids.contains("artifact05"), "artifact05 must exist, ids=" + ids);
    }

    /** azathoth.contact05.sea is a pure optional offer: no skill check, so no lore fallback. */
    @Test
    void azathothContact05SeaIsOptionalOnly() {
        SearchContactRuleService svc = new SearchContactRuleService();
        SearchContactDefinition sea = svc.findRule("azathoth", "contact05", "sea").orElseThrow();

        assertTrue(sea.isSkipSkillCheck(), "GAP-OPTIONAL-FALLBACK: card is a plain yes/no choice");
        assertTrue(sea.getOptionalOffer() != null && !sea.getOptionalOffer().isBlank(),
                "the Dark Pact offer must remain available");
        assertTrue(sea.getOptionalOffer().contains("dark_pact"),
                "offer text should mention the Dark Pact, was: " + sea.getOptionalOffer());
        assertTrue(sea.getOnSuccessEffects().isEmpty(),
                "no fallback success effects once skipCheck is set");
        assertTrue(sea.getOnFailureEffects().isEmpty(),
                "no fallback failure effects once skipCheck is set");
    }

    /** The sibling city/wild branches of the same card keep their real checks. */
    @Test
    void azathothContact05OtherBranchesKeepChecks() {
        SearchContactRuleService svc = new SearchContactRuleService();
        SearchContactDefinition city = svc.findRule("azathoth", "contact05", "city").orElseThrow();
        assertEquals("observation", city.getSkill(), "city branch really tests observation");
        assertFalse(city.isSkipSkillCheck());

        // The wild branch is selected by requiredSpace, not by the "sea" key: check the data directly.
        SearchContactDefinition wild = svc.findRule("azathoth", "contact05", "wild").orElseThrow();
        assertEquals("lore", wild.getSkill(), "wild branch really tests lore");
        assertFalse(wild.isSkipSkillCheck());
    }
}