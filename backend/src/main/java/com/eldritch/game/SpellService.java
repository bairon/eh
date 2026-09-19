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
            Spell spell = new Spell(
                    id,
                    props.getProperty(prefix + "name"),
                    props.getProperty(prefix + "test"),
                    parseEffects(props.getProperty(prefix + "success")),
                    parseEffects(props.getProperty(prefix + "fail")),
                    Boolean.parseBoolean(props.getProperty(prefix + "requiresTarget")),
                    Arrays.asList(props.getProperty(prefix + "targetTypes", "").split(",")),
                    props.getProperty(prefix + "aiPriority", "general"),
                    Integer.parseInt(props.getProperty(prefix + "aiWeight", "50")),
                    props.getProperty(prefix + "classification", "")
            );
            spells.add(spell);
        }
        return spells;
    }

    private Map<String, String> parseEffects(String effectString) {
        Map<String, String> effects = new HashMap<>();
        if (effectString != null) {
            for (String effect : effectString.split(";")) {
                String[] parts = effect.split(":");
                if (parts.length == 2) {
                    effects.put(parts[0], parts[1]);
                }
            }
        }
        return effects;
    }

    public void invokeSpell(Spell spell) {

    }
}