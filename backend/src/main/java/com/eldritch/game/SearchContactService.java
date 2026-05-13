package com.eldritch.game;

import com.eldritch.staticdata.ConfigService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Random;

/**
 * Picks a random <i>search</i> (clue-research) contact card for the deck that matches
 * the current Ancient One (folder {@code 01}–{@code 04} under {@code static/assets/contact/search/}).
 * Deck contents and optional per-card overrides are configured in {@code search_contacts.properties}
 * ({@code search.cards.*} and {@code search.rule.*}); rules are applied by {@link SearchContactRuleService}.
 */
@Service
public class SearchContactService {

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
     * @param deckFolder two-digit folder, e.g. {@code "01"} for first ancient in {@code ancient_ones.properties}
     */
    public SearchContactDraw drawRandom(String deckFolder, Random random) {
        List<String> ids = parseCardIds(deckFolder);
        String id = ids.get(random.nextInt(ids.size()));
        String path = ASSET_PREFIX + deckFolder + "/" + id + ".png";
        return new SearchContactDraw(deckFolder, id, path);
    }

    private List<String> parseCardIds(String deckFolder) {
        String raw = properties.getProperty("search.cards." + deckFolder);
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
            out.add("contact01");
        }
        return out;
    }
}
