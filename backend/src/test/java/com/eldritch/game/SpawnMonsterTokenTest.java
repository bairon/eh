package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GAP-AMBUSH-MONSTER: {@code spawn_monster} must be a distinct token from the ambush-combat ones,
 * survive parsing, and carry its monster filter.
 */
class SpawnMonsterTokenTest {

    @Test
    void bareSpawnMonsterParsesWithoutColon() {
        List<ContactEffect> effects = SearchContactRuleService.parseEffectList("spawn_monster");
        assertEquals(1, effects.size());
        assertEquals("spawn_monster", effects.get(0).getType());
        assertEquals("", effects.get(0).getClueId() == null ? "" : effects.get(0).getClueId());
    }

    @Test
    void spawnMonsterKeepsItsFilter() {
        List<ContactEffect> effects = SearchContactRuleService.parseEffectList("spawn_monster:deep_one");
        assertEquals(1, effects.size());
        assertEquals("spawn_monster", effects.get(0).getType());
        assertEquals("deep_one", effects.get(0).getClueId());
    }

    @Test
    void spawnMonsterCombinesWithOtherEffects() {
        List<ContactEffect> effects =
                SearchContactRuleService.parseEffectList("gain_random_leg_injury,spawn_monster");
        assertEquals(2, effects.size());
        assertEquals("gain_random_leg_injury", effects.get(0).getType());
        assertEquals("spawn_monster", effects.get(1).getType());
    }

    /** The three monster tokens must stay distinguishable — conflating them is the original bug. */
    @Test
    void monsterTokensRemainDistinct() {
        assertTrue(
                SearchContactRuleService.parseEffectList("spawn_monster").stream()
                        .anyMatch(e -> "spawn_monster".equals(e.getType())));
        assertTrue(
                SearchContactRuleService.parseEffectList("spawn_ambush_combat").stream()
                        .anyMatch(e -> "spawn_ambush_combat".equals(e.getType())));
        assertTrue(
                SearchContactRuleService.parseEffectList("spawn_random_monster_combat").stream()
                        .anyMatch(e -> "spawn_random_monster_combat".equals(e.getType())));
    }
}