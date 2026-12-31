package com.eldritch.ancientone;

import com.eldritch.game.Monster;
import com.eldritch.staticdata.ConfigService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Properties;

@Service
public class AncientOneService {
    public static final int ANCIENT_ONE_SIZE = 4;

    private static final Logger logger = LoggerFactory.getLogger(AncientOneService.class);


    @Cacheable(value = "ancient_ones")
    public List<AncientOne> getAncientOnes() {

        Properties properties = ConfigService.getProperties("ancient_ones.properties");
        List<AncientOne> ancientOnes = new ArrayList<>();
        for (int i = 1; i <= ANCIENT_ONE_SIZE; i++) {
            String prefix = "ancientone" + i + ".";
            String id = properties.getProperty(prefix + "id");
            if (id == null || id.isBlank()) {
                continue;
            }
            String image = properties.getProperty(prefix + "image");
            String imageback = properties.getProperty(prefix + "imageback");
            String description = properties.getProperty(prefix + "description");
            String doom = properties.getProperty(prefix + "doom");
            String reckoning = properties.getProperty(prefix + "reckoning");
            Monster.DerivedProfile cultists = parseCultistsProfile(properties, prefix, "");
            Monster.DerivedProfile awakenedCultists = parseCultistsProfile(properties, prefix, "awakened");
            AncientOne ancientOne = new AncientOne(
                    id,
                    image,
                    imageback,
                    description,
                    Integer.parseInt(doom),
                    reckoning,
                    cultists);
            if (awakenedCultists != null) {
                ancientOne.setAwakenedCultistsProfile(awakenedCultists);
            }
            ancientOne.setCultistsSpecial(properties.getProperty(prefix + "cultistsspecial"));
            ancientOne.setAwakenedCultistsSpecial(properties.getProperty(prefix + "awakenedcultistsspecial"));
            int[] s1 = parseStageTriple(properties.getProperty(prefix + "mythosstage1"));
            if (s1 != null) ancientOne.setMythosStage1(s1);
            int[] s2 = parseStageTriple(properties.getProperty(prefix + "mythosstage2"));
            if (s2 != null) ancientOne.setMythosStage2(s2);
            int[] s3 = parseStageTriple(properties.getProperty(prefix + "mythosstage3"));
            if (s3 != null) ancientOne.setMythosStage3(s3);
            ancientOne.setAwakeningRule(properties.getProperty(prefix + "awakening"));
            ancientOne.setFinalMysteryTitleRu(properties.getProperty(prefix + "finalmysterytitle"));
            ancientOnes.add(ancientOne);
        }

        return ancientOnes;
    }

    public Optional<AncientOne> findById(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String target = id.trim();
        return getAncientOnes().stream()
                .filter(a -> target.equalsIgnoreCase(a.getId()))
                .findFirst();
    }

    private Monster.DerivedProfile parseCultistsProfile(Properties properties, String prefix, String keyPrefix) {
        String base = keyPrefix == null || keyPrefix.isBlank() ? "cultists" : (keyPrefix + "cultists");
        String will = properties.getProperty(prefix + base + "will");
        String strength = properties.getProperty(prefix + base + "strength");
        String horror = properties.getProperty(prefix + base + "horror");
        String damage = properties.getProperty(prefix + base + "damage");
        String toughness = properties.getProperty(prefix + base + "toughness");
        if (will == null && strength == null && horror == null && damage == null && toughness == null) {
            return null;
        }
        return new Monster.DerivedProfile(
                parseIntOrDefault(will, 0),
                parseIntOrDefault(strength, 0),
                parseIntOrDefault(horror, 1),
                parseIntOrDefault(damage, 1),
                Math.max(1, parseIntOrDefault(toughness, 1)));
    }

    private static int[] parseStageTriple(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String[] parts = raw.split(",");
        if (parts.length != 3) {
            return null;
        }
        try {
            return new int[] {
                    Math.max(0, Integer.parseInt(parts[0].trim())),
                    Math.max(0, Integer.parseInt(parts[1].trim())),
                    Math.max(0, Integer.parseInt(parts[2].trim()))
            };
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int parseIntOrDefault(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}