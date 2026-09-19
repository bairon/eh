package com.eldritch.game;

import org.junit.jupiter.api.Test;

import com.eldritch.logic.EhState;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Wave-3 data-level guards:
 * <ul>
 *   <li><b>GAP-AMBUSH-MONSTER</b> — {@code spawn_monster} places without combat, {@code spawn_*_combat} ambushes.</li>
 *   <li><b>GAP-ARTIFACT-ASSET</b> — {@code gain_asset:artifactNN} must be an artifact deck draw.</li>
 *   <li><b>GAP-OPTIONAL-FALLBACK</b> — {@code azathoth.contact05.sea} is a pure yes/no, no skill check.</li>
 *   <li><b>GAP-ELDER-GREEN</b> — {@code elder_sign_omen} is a plain counter of Elder tokens on the
 *       green space of the Omen track (owner's decision, 19.09.2026).</li>
 *   <li><b>GAP-DISCARD-GATE</b> — {@code yog.contact07.sea} pays a spell to discard a chosen gate.</li>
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

    /**
     * GAP-ELDER-GREEN: the counter is a plain number of Elder tokens and clamps at zero, so a discard
     * on an empty space cannot drive it negative.
     */
    @Test
    void elderTokenOmenCounterClampsAtZero() {
        EhState state = new EhState();
        assertEquals(0, state.getElderTokensOnGreenOmenSpace(), "counter starts empty");

        state.addElderTokensOnGreenOmenSpace(2);
        assertEquals(2, state.getElderTokensOnGreenOmenSpace());

        state.addElderTokensOnGreenOmenSpace(-1);
        assertEquals(1, state.getElderTokensOnGreenOmenSpace());

        state.addElderTokensOnGreenOmenSpace(-5);
        assertEquals(0, state.getElderTokensOnGreenOmenSpace(), "discarding more than present floors at 0");

        // The setter guards too, not just the adder.
        state.setElderTokensOnGreenOmenSpace(-3);
        assertEquals(0, state.getElderTokensOnGreenOmenSpace());
    }

    /** The deprecated alias must still agree with the renamed accessor (old JSON key kept working). */
    @Test
    void deprecatedElderSignAliasAgreesWithRenamedAccessor() {
        EhState state = new EhState();
        state.addElderTokensOnGreenOmenSpace(3);
        assertEquals(3, state.getElderSignTokensOnOmen(),
                "legacy getter must read the same counter so elderSignTokensOnOmen payload stays valid");
    }

    /**
     * The four azathoth cards are the whole reason this counter exists. Pin them: two place a token on
     * the green space, two discard one from the track, and no other search card touches the counter.
     */
    @Test
    void onlyAzathothCardsTouchTheGreenOmenSpace() {
        SearchContactRuleService svc = new SearchContactRuleService();

        assertTrue(
                hasEffect(svc, "azathoth", "contact02", "city", "onFailure", "elder_sign_omen"),
                "contact02.city places an Elder token on failure");
        assertTrue(
                hasEffect(svc, "azathoth", "contact04", "sea", "onSuccess", "elder_sign_omen"),
                "contact04.sea places an Elder token on success");
        assertTrue(
                hasEffect(svc, "azathoth", "contact03", "wild", "onSuccess", "discard_elder_sign_omen"),
                "contact03.wild discards an Elder token on success");
        assertTrue(
                hasEffect(svc, "azathoth", "contact05", "wild", "onSuccess", "discard_elder_sign_omen"),
                "contact05.wild discards an Elder token on success");

        // Every contact rule that mentions the counter must belong to azathoth.
        for (String ancient : List.of("cthulhu", "yog", "shub")) {
            for (int i = 1; i <= 8; i++) {
                String contact = String.format("contact%02d", i);
                for (String space : List.of("city", "wild", "sea")) {
                    assertFalse(
                            svc.findRule(ancient, contact, space)
                                    .map(Wave3RuleFixesTest::mentionsElderOmen)
                                    .orElse(false),
                            ancient + "." + contact + "." + space
                                    + " must not touch the Omen-track Elder tokens");
                }
            }
        }
    }

    private static boolean hasEffect(
            SearchContactRuleService svc,
            String ancient,
            String contact,
            String space,
            String branch,
            String effectType) {
        SearchContactDefinition def = svc.findRule(ancient, contact, space).orElseThrow();
        List<ContactEffect> effects = "onSuccess".equals(branch)
                ? def.getOnSuccessEffects()
                : def.getOnFailureEffects();
        return effects != null && effects.stream().anyMatch(e -> effectType.equalsIgnoreCase(e.getType()));
    }

    private static boolean mentionsElderOmen(SearchContactDefinition def) {
        List<ContactEffect> success = def.getOnSuccessEffects();
        List<ContactEffect> failure = def.getOnFailureEffects();
        return (success != null && success.stream().anyMatch(Wave3RuleFixesTest::isElderOmenEffect))
                || (failure != null && failure.stream().anyMatch(Wave3RuleFixesTest::isElderOmenEffect));
    }

    private static boolean isElderOmenEffect(ContactEffect e) {
        return "elder_sign_omen".equalsIgnoreCase(e.getType())
                || "discard_elder_sign_omen".equalsIgnoreCase(e.getType());
    }

    /**
     * GAP-DISCARD-GATE: {@code yog.contact07.sea} says «при успехе получите эту улику и можете сбросить
     * 1 заклинание, чтобы сбросить 1 врата на свой выбор». The clue is the success branch; the gate
     * discard is an optional spell cost, so it must live in {@code optionalOffer}, not {@code onSuccess}.
     */
    @Test
    void yogContact07SeaTradesASpellForAChosenGate() {
        SearchContactRuleService svc = new SearchContactRuleService();
        SearchContactDefinition sea = svc.findRule("yog", "contact07", "sea").orElseThrow();

        assertTrue(
                sea.getOnSuccessEffects().stream()
                        .anyMatch(e -> "remove_board_clue".equalsIgnoreCase(e.getType())),
                "success still grants the clue");

        assertTrue(sea.hasOptionalOffer(), "the spell cost must be optional, not forced");
        String offer = sea.getOptionalOffer();
        assertNotNull(offer, "optionalOffer must be set");
        assertTrue(offer.contains("spend_spell"), "cost is a spell from hand, was: " + offer);
        assertTrue(offer.contains("discard_chosen_gate"), "reward is a chosen gate, was: " + offer);

        SearchContactOptionalOfferParser.ParsedSpendSpellOffer parsed =
                SearchContactOptionalOfferParser.parseSpendSpell(offer).orElseThrow();
        assertEquals(1, parsed.spellsToSpend(), "the card costs exactly one spell");
        assertEquals(
                "discard_chosen_gate",
                parsed.payEffects().get(0).getType(),
                "the paid effect is the gate discard");

        // Declining is the default when the investigator has no spell — no extra effect is forced on failure.
        assertTrue(
                sea.getOptionalDecline() == null || sea.getOptionalDecline().isBlank(),
                "declining must not add a penalty; the card only says «можете»");
    }

    /** The sibling branches of the same card must not have picked up the spell cost. */
    @Test
    void yogContact07OtherBranchesHaveNoSpellCost() {
        SearchContactRuleService svc = new SearchContactRuleService();
        for (String branch : List.of("city", "wild")) {
            SearchContactDefinition def = svc.findRule("yog", "contact07", branch).orElseThrow();
            assertFalse(
                    def.hasOptionalOffer(),
                    "yog.contact07." + branch + " must not offer the sea branch's spell cost");
        }
    }
}