package com.eldritch.game;

import com.eldritch.logic.BoardMonster;
import org.junit.jupiter.api.Test;

import java.security.SecureRandom;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AmbushMonsterSelectorTest {

    @Test
    void picksMonsterByNameFilter() {
        MonsterService svc = new MonsterService();
        Optional<Monster> pick = AmbushMonsterSelector.pick(svc, List.of(), "cultist", new SecureRandom());
        assertTrue(pick.isPresent());
        assertEquals("cultist", AmbushMonsterSelector.normalizeFilter(pick.get().getName()));
    }

    @Test
    void picksDeepOneByHyphenatedFilter() {
        MonsterService svc = new MonsterService();
        Optional<Monster> pick = AmbushMonsterSelector.pick(svc, List.of(), "deep-one", new SecureRandom());
        assertTrue(pick.isPresent());
        assertEquals("deep_one", AmbushMonsterSelector.normalizeFilter(pick.get().getName()));
    }

    @Test
    void darkYoungOrRandomUsesDarkYoungWhenAbsent() {
        MonsterService svc = new MonsterService();
        Optional<Monster> pick = AmbushMonsterSelector.pick(
                svc, List.of(), AmbushMonsterSelector.DARK_YOUNG_OR_RANDOM, new SecureRandom());
        assertTrue(pick.isPresent());
        assertEquals("dark_young", AmbushMonsterSelector.normalizeFilter(pick.get().getName()));
    }

    @Test
    void darkYoungOrRandomFallsBackWhenDarkYoungOnBoard() {
        MonsterService svc = new MonsterService();
        String darkYoungId = svc.getNormalMonsters().stream()
                .filter(m -> "dark_young".equals(AmbushMonsterSelector.normalizeFilter(m.getName())))
                .findFirst()
                .orElseThrow()
                .getId();
        BoardMonster onBoard = new BoardMonster("bm1", darkYoungId, "arkham", 2);
        Optional<Monster> pick = AmbushMonsterSelector.pick(
                svc, List.of(onBoard), AmbushMonsterSelector.DARK_YOUNG_OR_RANDOM, new SecureRandom());
        assertTrue(pick.isPresent());
    }
}
