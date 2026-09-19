package com.eldritch.game;

import com.eldritch.staticdata.ConfigService;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Turns the printed monster cards into rules, and keeps the scans, the data and the two language
 * bundles in step with each other.
 *
 * <p>The engine used to know a monster only by machine name and statistics: no card text existed and
 * the scans were unreachable from the data. These tests pin down the whole chain — scan on disk →
 * deck entry → localization key → rendered text — so a gap shows up as a failure instead of as a
 * silently blank card at the table.
 */
class MonsterCardDataTest {

    private static final String ASSETS = "src/main/resources/static/assets/monster/";
    private static final String BUNDLE_DIR = "src/main/resources/";

    private static Properties bundle(String lang) {
        Properties p = new Properties();
        File file = new File(BUNDLE_DIR + "cards_" + lang + ".properties");
        assertTrue(file.isFile(), "missing bundle: " + file.getPath());
        try (InputStreamReader in = new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8)) {
            p.load(in);
        } catch (Exception e) {
            throw new AssertionError("cannot read " + file, e);
        }
        return p;
    }

    /** Every card the data declares has a front and a back scan on disk. */
    @Test
    void everyMonsterCardHasBothScans() {
        List<String> missing = new ArrayList<>();
        for (String id : new MonsterService().allMonsterIds()) {
            for (String suffix : new String[]{".png", "b.png"}) {
                if (!new File(ASSETS + id + suffix).isFile()) {
                    missing.add(id + suffix);
                }
            }
        }
        assertTrue(missing.isEmpty(), "monster cards without a scan: " + missing);
    }

    /** The two decks together account for every scan on disk — no orphaned artwork. */
    @Test
    void everyScanOnDiskBelongsToACard() {
        List<String> declared = new MonsterService().allMonsterIds();
        File dir = new File(ASSETS);
        File[] files = dir.listFiles((d, n) -> n.matches("monster\\d+b?\\.png"));
        assertNotNull(files, "cannot list " + dir.getPath());
        List<String> orphans = new ArrayList<>();
        for (File f : files) {
            String id = f.getName().replaceAll("b?\\.png$", "");
            if (!declared.contains(id)) {
                orphans.add(f.getName());
            }
        }
        assertTrue(orphans.isEmpty(), "scans not referenced by any card: " + orphans);
    }

    /** Every card resolves a display name and an image, in both languages. */
    @Test
    void everyCardResolvesLocaleNameAndImages() {
        MonsterService service = new MonsterService();
        List<String> problems = new ArrayList<>();
        for (Locale locale : List.of(Locale.ENGLISH, new Locale("ru"))) {
            for (Monster m : service.getNormalMonsters(locale)) {
                check(m, locale, problems);
            }
            for (Monster m : service.getEpicMonsters(locale)) {
                check(m, locale, problems);
            }
        }
        assertTrue(problems.isEmpty(), "cards without display name/image: " + problems);
    }

    private void check(Monster m, Locale locale, List<String> problems) {
        String who = m.getId() + "@" + locale.getLanguage();
        if (m.getLocalizedName() == null || m.getLocalizedName().isBlank()
                || m.getLocalizedName().startsWith("monster.")) {
            problems.add(who + " name=" + m.getLocalizedName());
        }
        if (m.getImage() == null || !m.getImage().endsWith(".png")) {
            problems.add(who + " image=" + m.getImage());
        }
        if (m.getImageBack() == null || !m.getImageBack().endsWith("b.png")) {
            problems.add(who + " imageback=" + m.getImageBack());
        }
    }

    /** Card text exists in both bundles for every card, and the Russian text is really Russian. */
    @Test
    void cardTextIsLocalizedForEveryCard() {
        Properties en = bundle("en");
        Properties ru = bundle("ru");
        List<String> problems = new ArrayList<>();
        MonsterService service = new MonsterService();

        for (String id : service.allMonsterIds()) {
            Monster m = service.findById(id);
            assertNotNull(m, "cannot find " + id);
            String key = "monster." + m.getName() + ".text";
            if (!en.containsKey(key)) {
                problems.add(m.getName() + ": missing en text");
            }
            if (!ru.containsKey(key)) {
                problems.add(m.getName() + ": missing ru text");
            }
            String ruText = ru.getProperty(key, "");
            if (!ruText.isBlank() && !ruText.matches(".*[\\u0400-\\u04FF].*")) {
                problems.add(m.getName() + ": Russian text has no Cyrillic");
            }
            String enText = en.getProperty(key, "");
            if (enText.matches(".*[\\u0400-\\u04FF].*")) {
                problems.add(m.getName() + ": English text contains Cyrillic");
            }
        }
        assertTrue(problems.isEmpty(), "card text gaps: " + problems);
    }

    /** Every machine name referenced by the decks is registered in both bundles. */
    @Test
    void everyMachineNameHasANameKeyInBothBundles() {
        Properties en = bundle("en");
        Properties ru = bundle("ru");
        List<String> problems = new ArrayList<>();
        int seen = 0;
        for (String deck : new String[]{"monsters.properties", "monsters_epic.properties"}) {
            Properties p = ConfigService.getProperties(deck);
            for (String key : new TreeSet<>(p.stringPropertyNames())) {
                if (!key.endsWith(".namekey")) {
                    continue;
                }
                seen++;
                String nameKey = p.getProperty(key, "").trim();
                if (nameKey.isEmpty()) {
                    problems.add(key + " is blank");
                    continue;
                }
                if (!en.containsKey(nameKey)) {
                    problems.add(nameKey + " missing in en");
                }
                if (!ru.containsKey(nameKey)) {
                    problems.add(nameKey + " missing in ru");
                }
            }
        }
        assertEquals(43, seen, "expected a namekey on every card (34 normal + 9 epic)");
        assertTrue(problems.isEmpty(), "name keys not registered: " + problems);
    }

    /**
     * A Cultist prints no statistics of its own — its card back says to read the Cultists box on the
     * Ancient One sheet — so the engine must supply them instead of treating the monster as harmless.
     */
    @Test
    void cultistStatisticsComeFromTheAncientOneSheet() {
        Monster cultist = new MonsterService().findById("monster06");
        assertNotNull(cultist);
        assertTrue(cultist.isDerivedProfile(), "a Cultist card carries no statistics of its own");

        Monster.DerivedProfile box = new Monster.DerivedProfile(0, -1, 1, 1, 1);
        assertEquals(box, cultist.resolveDerived(box), "the Ancient One box must be used");

        // With no Ancient One sheet in play a Cultist still must not become a free kill.
        Monster.DerivedProfile fallback = cultist.resolveDerived(null);
        assertNotNull(fallback, "Cultist must fall back to the Cultists box default");
        assertTrue(fallback.toughness() >= 1, "fallback toughness must be at least 1");
        assertTrue(fallback.horror() >= 1 || fallback.damage() >= 1,
                "fallback Cultist must be able to hurt the investigator");
    }

    /** A card printing its own statistics is untouched by the derived-profile path. */
    @Test
    void printedStatisticsAreNotOverriddenByTheDerivedPath() {
        Monster shoggoth = new MonsterService().findById("monster32");
        assertNotNull(shoggoth);
        assertFalse(shoggoth.isDerivedProfile(), "Shoggoth prints its own statistics");
        assertNull(shoggoth.resolveDerived(new Monster.DerivedProfile(0, 0, 9, 9, 9)),
                "printed statistics must win over the Ancient One box");
    }

    /** Deriving a profile for a Cultist must not disturb the printed statistics of other cards. */
    @Test
    void resolutionChangesNothingElse() {
        Monster byakhee = new MonsterService().findById("monster03");
        assertNotNull(byakhee);
        assertEquals(1, byakhee.getHorror());
        assertEquals(2, byakhee.getDamage());
        assertEquals(2, byakhee.calculateToughness(1));
    }

    /**
     * The Mi-go and the Maniac are two different cards that used to share the machine name
     * {@code maniac}. They print different statistics, different Special/Reckoning clauses and
     * different rewards, so a shared name silently gave one card the other's rules.
     */
    @Test
    void miGoAndManiacAreDistinctCards() {
        MonsterService service = new MonsterService();
        Monster maniac = service.findById("monster26");
        Monster miGo = service.findById("monster27");
        assertNotNull(maniac);
        assertNotNull(miGo);

        assertEquals("maniac", maniac.getName());
        assertEquals("mi_go", miGo.getName());

        // Statistics differ: the Maniac is toughness 1 and relents on Strength, the Mi-go is 3.
        assertEquals(1, maniac.calculateToughness(1));
        assertEquals(3, miGo.calculateToughness(1));
        assertEquals(1, maniac.getTestWillModifier());
        assertEquals(0, miGo.getTestWillModifier());

        // Rewards differ: an Axe asset against an Artifact.
        Properties p = ConfigService.getProperties("monsters.properties");
        assertEquals("gain_axe", p.getProperty("monster26.ondefeat"));
        assertEquals("gain_random_artifact", p.getProperty("monster27.ondefeat"));

        assertTrue(miGo.getDescription() != null && !miGo.getDescription().isBlank());
        assertFalse(miGo.getDescription().equals(maniac.getDescription()),
                "the two cards must not share one text");
    }

    /** The Mi-go's Reckoning is nothing like the Maniac's — it moves and consumes a Clue. */
    @Test
    void miGoReckoningMovesToTheNearestClue() {
        Properties p = ConfigService.getProperties("monsters.properties");
        assertEquals("move_to_nearest_location_with_clue_and_discard_clue",
                p.getProperty("monster27.reckoning"));
        assertEquals("", p.getProperty("monster26.reckoning", ""),
                "the Maniac has no Reckoning at all");

        // The Shoggoth restores its own Health, and the token says so explicitly.
        assertEquals("monster_recover_health", p.getProperty("monster32.reckoning"));
    }

    /**
     * On every epic card the printed Sanity loss and the Will-test modifier were swapped: the data
     * held the circled test modifier in {@code horror} and the skullless Sanity loss in
     * {@code testwillmodifier}. {@code MonsterService} reads {@code horror} as "Sanity lost on a
     * failed Will test" and {@code testwillmodifier} as the die modifier, so each epic monster was
     * both rolling against the wrong number and inflicting the wrong Sanity loss.
     */
    @Test
    void epicMonstersKeepSanityLossAndWillModifierTheRightWayRound() {
        Properties p = ConfigService.getProperties("monsters_epic.properties");

        // id, horror (Sanity lost), testwillmodifier (the circled number)
        assertEpicStats(p, "monster01", -2, 5);
        assertEpicStats(p, "monster08", -1, 4);
        assertEpicStats(p, "monster15", -1, 3);
        assertEpicStats(p, "monster22", -1, 2);
        assertEpicStats(p, "monster29", -1, 4);
    }

    private static void assertEpicStats(Properties p, String id, int horror, int testWill) {
        assertEquals(String.valueOf(horror), p.getProperty(id + ".horror", "").trim(),
                id + ".horror must be the Sanity loss");
        assertEquals(String.valueOf(testWill), p.getProperty(id + ".testwillmodifier", "").trim(),
                id + ".testwillmodifier must be the Will-test modifier");
    }

    /**
     * The Spinner of Webs and the Zombie Horde print no Sanity loss (the card shows a dash), so the
     * field stays blank rather than becoming a zero. Both still print a Will modifier of 2.
     *
     * <p>The Tick-Tock Men are the exception in the other direction: their first row is entirely
     * blank, so they have neither a Sanity loss nor a Will modifier.
     */
    @Test
    void epicMonstersWithNoSanityLossLeaveHorrorBlank() {
        Properties p = ConfigService.getProperties("monsters_epic.properties");
        for (String id : List.of("monster02", "monster09", "monster16", "monster23")) {
            String horror = p.getProperty(id + ".horror", "").trim();
            assertEquals("", horror, id + " prints no Sanity loss, so horror must stay blank");
        }
        assertEquals("2", p.getProperty("monster02.testwillmodifier", "").trim());
        assertEquals("2", p.getProperty("monster09.testwillmodifier", "").trim());
    }

    /** The Tick-Tock Men print a blank first row: no Sanity loss and no Will-test modifier. */
    @Test
    void tickTockMenHaveNeitherHorrorNorWillModifier() {
        Properties p = ConfigService.getProperties("monsters_epic.properties");
        assertEquals("", p.getProperty("monster16.horror", "").trim());
        assertEquals("", p.getProperty("monster16.testwillmodifier", "").trim());
    }

    /** Cthylla and Nug name the real subject of their Reckoning instead of a dead token. */
    @Test
    void epicReckoningsPointAtImplementedTokens() {
        Properties p = ConfigService.getProperties("monsters_epic.properties");
        assertEquals("ambush_nearest:deepwater", p.getProperty("monster08.reckoning"),
                "Cthylla's Reckoning sends a Deep One to ambush, it does not ambush by itself");
        assertEquals("place_clue_at_monster_location", p.getProperty("monster22.reckoning"),
                "Nug's Reckoning places a Clue, it does not spawn a Ghoul");
    }

    /**
     * The Zombie Horde is the one epic monster whose Toughness is a plain number in the corner box
     * rather than a "Toughness equals icon + N" line, so it must not be derived from the Ancient One.
     */
    @Test
    void zombieHordeToughnessIsFlatFive() {
        Properties p = ConfigService.getProperties("monsters_epic.properties");
        assertEquals("5", p.getProperty("monster09.toughnessbase", "").trim(),
                "the Zombie Horde prints a flat 5 in the corner");
        assertEquals("0", p.getProperty("monster09.toughnessmodifier", "").trim(),
                "a flat Toughness carries no Ancient One modifier");
    }

    /**
     * The Tick-Tock Men forbid spending Clues to reroll during the combat encounter. The text used to
     * say the opposite ("you may spend 1 Clue"), which inverted the card's whole rule.
     */
    @Test
    void tickTockMenForbidClueRerolls() {
        Properties ru = ConfigService.getProperties("cards_ru.properties");
        Properties en = ConfigService.getProperties("cards_en.properties");
        String ruText = ru.getProperty("monster.epic_tick_tock_men.text", "");
        String enText = en.getProperty("monster.epic_tick_tock_men.text", "");

        assertTrue(ruText.contains("не можете"),
                "RU text must forbid the reroll, was: " + ruText);
        assertTrue(enText.contains("cannot"),
                "EN text must forbid the reroll, was: " + enText);
    }
}