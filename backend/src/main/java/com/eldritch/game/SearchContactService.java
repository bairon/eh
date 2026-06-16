package com.eldritch.game;

import com.eldritch.staticdata.ConfigService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Random;

/**
 * Picks a random <i>search</i> (clue-research) contact card for the deck that matches
 * the current Ancient One (subfolder named by {@code ancient_ones.properties} id, e.g. {@code azathoth},
 * under {@code static/assets/contact/search/}).
 * Deck card ids default to {@code contact01}…{@code contact08} per ancient folder; optional
 * {@code search.deck.<ancientId>.cards} or legacy {@code search.cards.<ancientId>} in {@code search_contacts.properties} overrides that list.
 * Rules: {@code search.rule.*}; applied by {@link SearchContactRuleService}.
 */
@Service
public class SearchContactService {

    private static final List<String> DEFAULT_SEARCH_CONTACT_IDS = List.of(
            "contact01",
            "contact02",
            "contact03",
            "contact04",
            "contact05",
            "contact06",
            "contact07",
            "contact08");

    /** Path relative to web static root (Spring serves {@code /assets/...} from {@code static/assets/...}). */
    public static final String ASSET_PREFIX = "assets/contact/search/";

    private final Properties properties;

    public SearchContactService() {
        Properties p;
        try {
            p = ConfigService.getProperties("search_contacts.properties");
        } catch (RuntimeException e) {
            p = new Properties();
        }
        this.properties = p;
    }

    public record SearchContactDraw(String deckFolder, String contactId, String assetPath) {}

    /**
     * @param deckFolder ancient id folder, e.g. {@code "azathoth"} — same as {@code ancientoneN.id}
     */
    public SearchContactDraw drawRandom(String deckFolder, Random random) {
        List<String> ids = parseCardIds(deckFolder);
        String id = ids.get(random.nextInt(ids.size()));
        String path = ASSET_PREFIX + deckFolder + "/" + id + ".png";
        return new SearchContactDraw(deckFolder, id, path);
    }

    private List<String> parseCardIds(String deckFolder) {
        String raw = properties.getProperty("search.deck." + deckFolder + ".cards");
        if (raw == null || raw.isBlank()) {
            raw = properties.getProperty("search.cards." + deckFolder);
        }
        if (raw == null || raw.isBlank()) {
            raw = properties.getProperty("search.cards");
        }
        List<String> out = new ArrayList<>();
        if (raw != null && !raw.isBlank()) {
            for (String part : raw.split(",")) {
                String s = part.trim();
                if (!s.isEmpty()) {
                    out.add(s);
                }
            }
        }
        if (out.isEmpty()) {
            return new ArrayList<>(DEFAULT_SEARCH_CONTACT_IDS);
        }
        return out;
    }
}
