package com.eldritch.game;

import com.eldritch.logic.BoardMonster;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Picks a monster definition for ambush combat from {@link MonsterService} using an optional filter.
 * Empty filter = random non-epic normal monster. Named filters match {@link Monster#getName()}.
 */
public final class AmbushMonsterSelector {

    public static final String DARK_YOUNG_OR_RANDOM = "dark_young_or_random";

    private AmbushMonsterSelector() {
    }

    public static Optional<Monster> pick(
            MonsterService monsterService,
            List<BoardMonster> boardMonsters,
            String filter,
            SecureRandom random) {
        if (monsterService == null) {
            return Optional.empty();
        }
        List<Monster> normals = monsterService.getNormalMonsters();
        if (normals == null || normals.isEmpty()) {
            return Optional.empty();
        }
        SecureRandom rng = random != null ? random : new SecureRandom();
        String normalized = normalizeFilter(filter);
        if (normalized.isEmpty()) {
            return pickRandom(normals, rng);
        }
        if (DARK_YOUNG_OR_RANDOM.equals(normalized)) {
            if (isDarkYoungOnBoard(monsterService, boardMonsters)) {
                return pickRandom(normals, rng);
            }
            return pickByName(normals, "dark_young", rng);
        }
        if (normalized.startsWith("monster") && looksLikeMonsterId(normalized)) {
            return normals.stream()
                    .filter(m -> m != null && normalized.equalsIgnoreCase(m.getId()))
                    .findFirst()
                    .or(() -> pickRandom(normals, rng));
        }
        return pickByName(normals, normalized, rng).or(() -> pickRandom(normals, rng));
    }

    static String normalizeFilter(String filter) {
        if (filter == null || filter.isBlank()) {
            return "";
        }
        return filter.trim().toLowerCase(Locale.ROOT).replace('-', '_');
    }

    private static boolean looksLikeMonsterId(String value) {
        return value.matches("monster\\d+");
    }

    private static Optional<Monster> pickByName(List<Monster> pool, String name, SecureRandom rng) {
        List<Monster> matches = new ArrayList<>();
        for (Monster m : pool) {
            if (m == null || m.getName() == null || m.getName().isBlank()) {
                continue;
            }
            if (name.equals(normalizeFilter(m.getName()))) {
                matches.add(m);
            }
        }
        if (matches.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(matches.get(rng.nextInt(matches.size())));
    }

    private static Optional<Monster> pickRandom(List<Monster> pool, SecureRandom rng) {
        List<Monster> usable = pool.stream()
                .filter(m -> m != null && m.getId() != null && !m.getId().isBlank())
                .toList();
        if (usable.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(usable.get(rng.nextInt(usable.size())));
    }

    private static boolean isDarkYoungOnBoard(MonsterService monsterService, List<BoardMonster> boardMonsters) {
        if (boardMonsters == null || boardMonsters.isEmpty()) {
            return false;
        }
        for (BoardMonster bm : boardMonsters) {
            if (bm == null || bm.isDefeated() || bm.getDefinitionId() == null) {
                continue;
            }
            Monster def = monsterService.getNormalMonsters().stream()
                    .filter(m -> bm.getDefinitionId().equals(m.getId()))
                    .findFirst()
                    .orElse(null);
            if (def != null && "dark_young".equals(normalizeFilter(def.getName()))) {
                return true;
            }
        }
        return false;
    }
}
