package com.eldritch.game;

import java.util.*;

/**
 * Everything that should not be passed to the client (secret sequences) should be kept only on the server side
 * inside this object
 */
public class Depo {
    private final Queue<Artifact> artifacts;
    private final Queue<Asset> assets;
    private final Queue<Clue> clues;
    private final Queue<Condition> conditions;
    private final Queue<Location> locations;
    private final Queue<Monster> monsters;
    private final Queue<Monster> epicMonsters;
    private final Queue<Mystery> mysteries;
    private final Queue<Mythos> yellowMythos;
    private final Queue<Mythos> greenMythos;
    private final Queue<Mythos> blueMythos;
    private final Queue<Portal> portals;
    private final Queue<Spell> spells;

    public Depo(
            List<Portal> portals,
            List<Clue> clues,
            List<Asset> assets,
            List<Spell> spells
    ) {
        this(
                Collections.emptyList(),
                assets,
                clues,
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                portals,
                spells
        );
    }

    public Depo(
            List<Artifact> artifacts,
            List<Asset> assets,
            List<Clue> clues,
            List<Condition> conditions,
            List<Location> locations,
            List<Monster> monsters,
            List<Monster> epicMonsters,
            List<Mystery> mysteries,
            List<Mythos> yellowMythos,
            List<Mythos> greenMythos,
            List<Mythos> blueMythos,
            List<Portal> portals,
            List<Spell> spells
    ) {
        this.artifacts = new ArrayDeque<>();
        List<Artifact> shuffledArtifacts = new ArrayList<>(artifacts != null ? artifacts : Collections.emptyList());
        Collections.shuffle(shuffledArtifacts);
        this.artifacts.addAll(shuffledArtifacts);

        this.assets = new ArrayDeque<>();
        List<Asset> shuffledAssets = new ArrayList<>(assets != null ? assets : Collections.emptyList());
        Collections.shuffle(shuffledAssets);
        this.assets.addAll(shuffledAssets);

        this.clues = new ArrayDeque<>();
        List<Clue> shuffledClues = new ArrayList<>(clues != null ? clues : Collections.emptyList());
        Collections.shuffle(shuffledClues);
        this.clues.addAll(shuffledClues);

        this.conditions = new ArrayDeque<>();
        List<Condition> shuffledConditions = new ArrayList<>(conditions != null ? conditions : Collections.emptyList());
        Collections.shuffle(shuffledConditions);
        this.conditions.addAll(shuffledConditions);

        this.locations = new ArrayDeque<>();
        List<Location> shuffledLocations = new ArrayList<>(locations != null ? locations : Collections.emptyList());
        Collections.shuffle(shuffledLocations);
        this.locations.addAll(shuffledLocations);

        this.monsters = new ArrayDeque<>();
        List<Monster> shuffledMonsters = new ArrayList<>(monsters != null ? monsters : Collections.emptyList());
        Collections.shuffle(shuffledMonsters);
        this.monsters.addAll(shuffledMonsters);

        this.epicMonsters = new ArrayDeque<>();
        List<Monster> shuffledEpicMonsters = new ArrayList<>(epicMonsters != null ? epicMonsters : Collections.emptyList());
        Collections.shuffle(shuffledEpicMonsters);
        this.epicMonsters.addAll(shuffledEpicMonsters);

        this.mysteries = new ArrayDeque<>();
        List<Mystery> shuffledMysteries = new ArrayList<>(mysteries != null ? mysteries : Collections.emptyList());
        Collections.shuffle(shuffledMysteries);
        this.mysteries.addAll(shuffledMysteries);

        this.yellowMythos = new ArrayDeque<>();
        List<Mythos> shuffledYellow = new ArrayList<>(yellowMythos != null ? yellowMythos : Collections.emptyList());
        Collections.shuffle(shuffledYellow);
        this.yellowMythos.addAll(shuffledYellow);

        this.greenMythos = new ArrayDeque<>();
        List<Mythos> shuffledGreen = new ArrayList<>(greenMythos != null ? greenMythos : Collections.emptyList());
        Collections.shuffle(shuffledGreen);
        this.greenMythos.addAll(shuffledGreen);

        this.blueMythos = new ArrayDeque<>();
        List<Mythos> shuffledBlue = new ArrayList<>(blueMythos != null ? blueMythos : Collections.emptyList());
        Collections.shuffle(shuffledBlue);
        this.blueMythos.addAll(shuffledBlue);

        this.portals = new ArrayDeque<>();
        List<Portal> shuffledPortals = new ArrayList<>(portals != null ? portals : Collections.emptyList());
        Collections.shuffle(shuffledPortals);
        this.portals.addAll(shuffledPortals);

        this.spells = new ArrayDeque<>();
        List<Spell> shuffledSpells = new ArrayList<>(spells != null ? spells : Collections.emptyList());
        Collections.shuffle(shuffledSpells);
        this.spells.addAll(shuffledSpells);

    }

    public Portal acquirePortal() {
        return portals.poll(); // Retrieve and remove the head of the queue
    }
    public void returnPortal(Portal portal) {
        portals.add(portal); // Add the portal back to the queue
    }

    public Clue acquireClue() {
        return clues.poll();
    }
    public void returnClue(Clue clue) {
        clues.add(clue);
    }

    public Asset acquireAsset() {
        while (assets != null && !assets.isEmpty()) {
            Asset asset = assets.poll();
            if (asset != null && asset.getId() != null && !asset.getId().isBlank()) {
                return asset;
            }
        }
        return null;
    }

    public Asset acquireAssetMatching(java.util.function.Predicate<Asset> matcher) {
        if (assets == null || matcher == null) {
            return null;
        }
        Iterator<Asset> iterator = assets.iterator();
        while (iterator.hasNext()) {
            Asset asset = iterator.next();
            if (asset != null && asset.getId() != null && !asset.getId().isBlank() && matcher.test(asset)) {
                iterator.remove();
                return asset;
            }
        }
        return null;
    }

    public Artifact acquireArtifact() {
        return artifacts.poll();
    }

    public void returnArtifact(Artifact artifact) {
        if (artifact != null) {
            artifacts.add(artifact);
        }
    }

    public Condition acquireCondition() {
        return conditions.poll();
    }

    public void returnCondition(Condition condition) {
        if (condition != null) {
            conditions.add(condition);
        }
    }

    public Monster acquireMonster() {
        return monsters.poll();
    }

    public void returnMonster(Monster monster) {
        if (monster != null) {
            monsters.add(monster);
        }
    }

    public Mystery acquireMystery() {
        return mysteries.poll();
    }

    public void returnMystery(Mystery mystery) {
        if (mystery != null) {
            mysteries.add(mystery);
        }
    }

    public boolean isMonstersEmpty() {
        return monsters.isEmpty();
    }

    public int monstersCount() {
        return monsters.size();
    }

    /** True when an artifact with {@code id} is currently in the deck. */
    public boolean hasArtifactId(String id) {
        if (id == null || id.isBlank() || artifacts == null) {
            return false;
        }
        for (Artifact a : artifacts) {
            if (a != null && id.equals(a.getId())) {
                return true;
            }
        }
        return false;
    }

    /** Snapshot view of artifacts currently remaining in the deck. */
    public List<Artifact> peekArtifacts() {
        return artifacts == null ? List.of() : new ArrayList<>(artifacts);
    }

    /** Снять из колоды первый артефакт, удовлетворяющий {@code matcher}. */
    public Artifact acquireArtifactMatching(java.util.function.Predicate<Artifact> matcher) {
        if (matcher == null) {
            return null;
        }
        Iterator<Artifact> iterator = artifacts.iterator();
        while (iterator.hasNext()) {
            Artifact artifact = iterator.next();
            if (matcher.test(artifact)) {
                iterator.remove();
                return artifact;
            }
        }
        return null;
    }

    public void returnAsset(Asset asset) {
        assets.add(asset);
    }

    public Asset acuireAsset(String id) {
        if (assets == null || id == null || id.isBlank()) {
            return null;
        }
        Iterator<Asset> iterator = assets.iterator();
        while (iterator.hasNext()) {
            Asset asset = iterator.next();
            if (asset != null && id.equals(asset.getId())) {
                iterator.remove();
                return asset;
            }
        }
        return null;
    }

    public Spell acquireSpell() {
        return spells.poll();
    }

    public void returnSpell(Spell spell) {
        spells.add(spell);
    }

    public Spell acuireSpell(String id) {
        Iterator<Spell> iterator = spells.iterator();
        while (iterator.hasNext()) {
            Spell spell = iterator.next();
            if (spell.getId().equals(id)) {
                iterator.remove();
                return spell;
            }
        }
        return null;
    }

}