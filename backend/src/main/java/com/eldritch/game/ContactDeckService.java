package com.eldritch.game;

import com.eldritch.staticdata.ConfigService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Загружает метаданные колод из {@code *_contacts.properties} и {@code location_contact_decks.properties}.
 * <ul>
 *   <li>Региональные колоды: {@code america_contacts.properties} … ключ колоды {@code america}.</li>
 *   <li>Экспедиции: {@code expedition_contacts.properties}, ключ {@code expedition:amazon} и т.д.</li>
 *   <li>Специальные (от древнего): {@code special_contacts.properties}, ключ {@code special:yog}.</li>
 * </ul>
 * Правила эффектов на картах (кроме поиска улик) — в будущих полях тех же файлов; сейчас только состав колоды и путь к PNG.
 */
@Service
public class ContactDeckService {
    private static final Logger logger = LoggerFactory.getLogger(ContactDeckService.class);

    private final Properties locationDeckMap;
    private final Map<String, Properties> regionalFileCache = new ConcurrentHashMap<>();
    private Properties expeditionProps;
    private Properties specialProps;

    public ContactDeckService() {
        this.locationDeckMap = loadOptional("location_contact_decks.properties");
    }

    private static Properties loadOptional(String name) {
        try {
            return ConfigService.getProperties(name);
        } catch (RuntimeException e) {
            logger.warn("{} not loaded: {}", name, e.getMessage());
            return new Properties();
        }
    }

    /**
     * Ключ колоды для клетки доски (id локации), см. {@code location_contact_decks.properties} {@code deckByLocation.*}.
     */
    public Optional<String> resolveDeckKeyForBoardLocation(String boardLocationId) {
        if (boardLocationId == null || boardLocationId.isBlank()) {
            return Optional.empty();
        }
        String raw = locationDeckMap.getProperty("deckByLocation." + boardLocationId.trim());
        if (raw == null || raw.isBlank()) {
            logger.debug("deckByLocation missing for {}, fallback common", boardLocationId);
            return Optional.of("common");
        }
        return Optional.of(raw.trim());
    }

    public record ContactDraw(String deckKey, String contactId, String assetPath) {}

    public ContactDraw drawFromDeckKey(String deckKey, Random rng) {
        String dk = deckKey.trim();
        if (dk.startsWith("expedition:")) {
            return drawExpedition(dk.substring("expedition:".length()).trim(), rng);
        }
        if (dk.startsWith("special:")) {
            return drawSpecial(dk.substring("special:".length()).trim(), rng);
        }
        return drawRegional(dk, rng);
    }

    /** Удобный вызов для колоды {@code special:<ancientId>}. */
    public ContactDraw drawSpecialContact(String ancientOneId, Random rng) {
        String id = ancientOneId == null ? "" : ancientOneId.trim();
        return drawFromDeckKey("special:" + id, rng);
    }

    private ContactDraw drawRegional(String regionKey, Random rng) {
        Properties p = regionalFileCache.computeIfAbsent(regionKey, k -> {
            String file = k + "_contacts.properties";
            try {
                return ConfigService.getProperties(file);
            } catch (RuntimeException e) {
                logger.warn("Missing {}: {}", file, e.getMessage());
                return new Properties();
            }
        });
        String prefix = p.getProperty("deck.assetsPrefix", "").trim();
        List<String> cards = parseCsv(p.getProperty("deck.cards"));
        if (cards.isEmpty() || prefix.isEmpty()) {
            return new ContactDraw(regionKey, "contact01", "assets/contact/" + regionKey + "/contact01.png");
        }
        String id = cards.get(rng.nextInt(cards.size()));
        return new ContactDraw(regionKey, id, ensureSlash(prefix) + id + ".png");
    }

    private ContactDraw drawExpedition(String site, Random rng) {
        Properties p = expeditionProps();
        String prefix = p.getProperty("expedition." + site + ".assetsPrefix", "").trim();
        List<String> cards = parseCsv(p.getProperty("expedition." + site + ".cards"));
        String deckKey = "expedition:" + site;
        if (cards.isEmpty() || prefix.isEmpty()) {
            return new ContactDraw(deckKey, "contact01", "assets/contact/expedition/" + site + "/contact01.png");
        }
        String id = cards.get(rng.nextInt(cards.size()));
        return new ContactDraw(deckKey, id, ensureSlash(prefix) + id + ".png");
    }

    private ContactDraw drawSpecial(String ancientId, Random rng) {
        Properties p = specialProps();
        String prefix = p.getProperty("special." + ancientId + ".assetsPrefix", "").trim();
        List<String> cards = parseCsv(p.getProperty("special." + ancientId + ".cards"));
        String deckKey = "special:" + ancientId;
        if (cards.isEmpty() || prefix.isEmpty()) {
            return new ContactDraw(deckKey, "contact01", "assets/contact/special/" + ancientId + "/contact01.png");
        }
        String id = cards.get(rng.nextInt(cards.size()));
        return new ContactDraw(deckKey, id, ensureSlash(prefix) + id + ".png");
    }

    private Properties expeditionProps() {
        if (expeditionProps == null) {
            expeditionProps = loadOptional("expedition_contacts.properties");
        }
        return expeditionProps;
    }

    private Properties specialProps() {
        if (specialProps == null) {
            specialProps = loadOptional("special_contacts.properties");
        }
        return specialProps;
    }

    private static String ensureSlash(String prefix) {
        return prefix.endsWith("/") ? prefix : prefix + "/";
    }

    private static List<String> parseCsv(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String part : raw.split(",")) {
            String s = part.trim();
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }
}
