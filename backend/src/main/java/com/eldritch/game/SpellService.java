package com.eldritch.game;

import com.eldritch.staticdata.ConfigService;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class SpellService {
    private static final int SPELLS_SIZE = 20; //ToDo move to properties

    @Cacheable(value = "spells")
    public List<Spell> getSpells() {

        Properties props = ConfigService.getProperties("spells.properties");
        List<Spell> spells = new ArrayList<>();

        for (int i = 1; i <= SPELLS_SIZE; i++) {
            String prefix = "spell" + String.format("%02d", i) + ".";
            String id = props.getProperty(prefix + "id");
            // spells.properties declares 12 of 20 slots. The missing ones must not become
            // Spell objects with id=null: those phantoms count as valid pool entries
            // ("Нет доступных заклинаний" never fires) and turn up as a nameless, id-less
            // card in "gain a spell of your choice" option lists.
            if (id == null || id.isBlank()) {
                continue;
            }
            String rawSuccess = props.getProperty(prefix + "success", "");
            String rawFlip = props.getProperty(prefix + "flip_effects", "");
            String phase = props.getProperty(prefix + "phase", "action");
            Map<String, String> parsedSuccess = parseEffects(rawSuccess);
            boolean reqTarget = Boolean.parseBoolean(props.getProperty(prefix + "requiresTarget"))
                    || rawSuccess.contains("damage_monster") || rawSuccess.contains("choose_location");
            Spell spell = new Spell(
                    id,
                    props.getProperty(prefix + "name"),
                    props.getProperty(prefix + "test"),
                    parsedSuccess,
                    parseEffects(props.getProperty(prefix + "fail")),
                    reqTarget,
                    Arrays.asList(props.getProperty(prefix + "targetTypes", "").split(",")),
                    props.getProperty(prefix + "aiPriority", "general"),
                    Integer.parseInt(props.getProperty(prefix + "aiWeight", "50")),
                    props.getProperty(prefix + "classification", ""),
                    phase,
                    rawSuccess,
                    rawFlip,
                    false
            );
            spells.add(spell);
        }
        return spells;
    }

    public Spell findById(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        String target = id.trim();
        return getSpells().stream()
                .filter(s -> target.equalsIgnoreCase(s.getId()))
                .findFirst()
                .orElse(null);
    }

    /**
     * Parses spell effect strings such as {@code combat_bonus:3} or
     * {@code gain_asset[item,trinket]:1|max_cost:successes|classification:item,trinket}.
     * Splits on {@code |} or {@code ;} and preserves multi-colon values intact.
     */
    private Map<String, String> parseEffects(String effectString) {
        Map<String, String> effects = new LinkedHashMap<>();
        if (effectString == null || effectString.isBlank()) {
            return effects;
        }
        for (String effect : effectString.split("[|;]")) {
            String trimmed = effect.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int idx = trimmed.indexOf(':');
            if (idx > 0 && idx < trimmed.length() - 1) {
                String key = trimmed.substring(0, idx).trim();
                String val = trimmed.substring(idx + 1).trim();
                effects.put(key, val);
            } else {
                effects.put(trimmed, "true");
            }
        }
        return effects;
    }

    public void invokeSpell(Spell spell) {
        if (spell != null) {
            spell.setFlipped(!spell.isFlipped());
        }
    }
}