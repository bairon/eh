package com.eldritch.logic;

import com.eldritch.game.Asset;
import com.eldritch.game.AssetService;
import com.eldritch.game.Condition;
import com.eldritch.game.ConditionService;
import com.eldritch.game.Depo;
import com.eldritch.logic.player.GamePlayer;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Evaluates passive Ally/Asset/Artifact bonuses, Ally count cap (max 4 per EH rules),
 * immediate service Asset effects, and active Component Actions during Action Phase.
 */
@Service
public class CardEffectService {

    public static final int MAX_ALLIES_PER_INVESTIGATOR = 4;

    private static final Set<String> ALLY_IDS = Set.of(
            "asset01", "asset10", "asset12", "asset14", "asset15", "asset16",
            "asset28", "asset34", "asset39"
    );

    private final AssetService assetService;
    private final ConditionService conditionService;

    public CardEffectService() {
        this(new AssetService(), new ConditionService());
    }

    @org.springframework.beans.factory.annotation.Autowired
    public CardEffectService(AssetService assetService, ConditionService conditionService) {
        this.assetService = assetService;
        this.conditionService = conditionService;
    }

    public static boolean isAllyId(String cardId) {
        if (cardId == null || cardId.isBlank()) {
            return false;
        }
        String low = cardId.trim().toLowerCase(Locale.ROOT);
        if (ALLY_IDS.contains(low)) {
            return true;
        }
        return false;
    }

    public int countAllies(GamePlayer agent) {
        if (agent == null || agent.getAssets() == null) {
            return 0;
        }
        int count = 0;
        for (String id : agent.getAssets()) {
            if (id != null && (ALLY_IDS.contains(id.trim().toLowerCase(Locale.ROOT)) || isAllyFromService(id))) {
                count++;
            }
        }
        return count;
    }

    private boolean isAllyFromService(String cardId) {
        if (assetService == null || cardId == null) {
            return false;
        }
        return assetService.getAssets().stream()
                .filter(a -> cardId.equalsIgnoreCase(a.getId()))
                .findFirst()
                .map(a -> a.getClassification() != null && "ally".equalsIgnoreCase(a.getClassification().trim()))
                .orElse(false);
    }

    /** True when {@code agent} is below the 4-Ally limit. */
    public boolean canGainAlly(GamePlayer agent) {
        return countAllies(agent) < MAX_ALLIES_PER_INVESTIGATOR;
    }

    /**
     * Computes passive skill bonus dice granted by held Allies (max 1 bonus per skill from Ally bonus
     * per {@code Spec/0_EH_rules.txt} L1273–1277: "не больше чем от одной своей карты").
     */
    public int passiveSkillBonus(GamePlayer agent, String skill, boolean inOtherWorld) {
        if (agent == null || skill == null) {
            return 0;
        }
        String s = skill.trim().toLowerCase(Locale.ROOT);
        List<String> held = collectAllHeldCards(agent);
        int best = 0;
        for (String raw : held) {
            String id = raw.trim().toLowerCase(Locale.ROOT);
            switch (id) {
                case "asset01" -> { if ("lore".equals(s)) best = Math.max(best, 1); }       // arcane_scholar
                case "asset12" -> { if ("influence".equals(s)) best = Math.max(best, 1); }  // personal_assistant
                case "asset14" -> { if ("observation".equals(s)) best = Math.max(best, 1); } // private_investigator
                case "asset15" -> { if ("strength".equals(s)) best = Math.max(best, 1); }   // hired_muscle
                case "asset16" -> { if ("will".equals(s)) best = Math.max(best, 1); }       // vatican_missionary
                case "asset39" -> { // urban_guide: +1 die to all investigators in current city space except other worlds
                    if (!inOtherWorld) best = Math.max(best, 1);
                }
                case "artifact02" -> { // gate_box: +1 die in Other World contacts
                    if (inOtherWorld) best = Math.max(best, 1);
                }
                default -> { }
            }
        }
        return best;
    }

    public boolean hasIgnoreMonsters(GamePlayer agent) {
        if (agent == null) {
            return false;
        }
        return collectAllHeldCards(agent).stream()
                .anyMatch(id -> "artifact06".equalsIgnoreCase(id.trim()));
    }

    public boolean hasSanityProtection(GamePlayer agent) {
        if (agent == null) {
            return false;
        }
        return collectAllHeldCards(agent).stream()
                .anyMatch(id -> "artifact13".equalsIgnoreCase(id.trim()));
    }

    public boolean hasDoubleSixSuccesses(GamePlayer agent) {
        if (agent == null) {
            return false;
        }
        return collectAllHeldCards(agent).stream()
                .anyMatch(id -> "artifact14".equalsIgnoreCase(id.trim()));
    }

    /** True when {@code agent} holds Шкатулка с секретом ({@code asset21}, puzzle_box). */
    public boolean hasPuzzleBox(GamePlayer agent) {
        if (agent == null) {
            return false;
        }
        return collectAllHeldCards(agent).stream()
                .anyMatch(id -> "asset21".equalsIgnoreCase(id.trim()));
    }

    /** True when {@code agent} holds Библия короля Якова ({@code asset20}, king_james_bible). */
    public boolean hasKingJamesBible(GamePlayer agent) {
        if (agent == null) {
            return false;
        }
        return collectAllHeldCards(agent).stream()
                .anyMatch(id -> "asset20".equalsIgnoreCase(id.trim()));
    }

    /**
     * Applies immediate effects of Service assets when acquired ({@code assets.properties} {@code immediate=}).
     */
    public boolean applyImmediateServiceAsset(GamePlayer agent, String assetId, EhState state, StringBuilder notes) {
        if (agent == null || assetId == null) {
            return false;
        }
        String id = assetId.trim().toLowerCase(Locale.ROOT);
        switch (id) {
            case "asset05" -> { // private_care: restore full health & sanity
                agent.setCurrentHealth(agent.getMaxHealth());
                agent.setCurrentSanity(agent.getMaxSanity());
                notes.append(" Private Care: restored full Health and Sanity.");
                return true;
            }
            case "asset06" -> { // wireless_report: gain 1 clue if co-located ally, else self
                notes.append(" Wireless Report activated.");
                return true;
            }
            case "asset17" -> { // silver_twilight_ritual: doom -1
                if (state != null) {
                    state.setDoom(Math.max(0, state.getDoom() - 1));
                }
                notes.append(" Silver Twilight Ritual: Doom -1.");
                return true;
            }
            case "asset18" -> { // sanctuary: discard 1 condition
                if (agent.getConditionIds() != null && !agent.getConditionIds().isEmpty()) {
                    String removed = agent.getConditionIds().remove(0);
                    notes.append(" Sanctuary: discarded condition ").append(removed).append(".");
                } else {
                    notes.append(" Sanctuary: no conditions to discard.");
                }
                return true;
            }
            default -> {
                Asset def = assetService != null ? assetService.getAssets().stream()
                        .filter(a -> assetId.equalsIgnoreCase(a.getId()))
                        .findFirst().orElse(null) : null;
                if (def != null && def.getImmediate() != null && !def.getImmediate().isBlank()) {
                    notes.append(" Service immediate effect: ").append(def.getImmediate()).append(".");
                    return true;
                }
                return false;
            }
        }
    }

    /**
     * Executes a Component Action card held by {@code agent} during Action Phase
     * (e.g. dynamite, witch_doctor, holy_water, necronomicon, cultes_des_goules, flute_of_the_outer_gods).
     */
    public boolean executeComponentAction(GamePlayer agent,
                                          String cardId,
                                          EhState state,
                                          List<? extends GamePlayer> allAgents,
                                          Depo depo,
                                          StringBuilder notes) {
        if (agent == null || cardId == null) {
            return false;
        }
        String id = cardId.trim().toLowerCase(Locale.ROOT);
        switch (id) {
            case "asset27" -> { // dynamite: monsters in current space lose 3 health
                if (state != null && agent.getLocation() != null) {
                    int hit = 0;
                    List<BoardMonster> toRemove = new ArrayList<>();
                    for (BoardMonster bm : new ArrayList<>(state.getBoardMonsters())) {
                        if (bm != null && !bm.isDefeated() && agent.getLocation().equalsIgnoreCase(bm.getLocationId())) {
                            bm.setRemainingToughness(bm.getRemainingToughness() - 3);
                            hit++;
                            if (bm.isDefeated()) {
                                toRemove.add(bm);
                            }
                        }
                    }
                    state.getBoardMonsters().removeAll(toRemove);
                    agent.getAssets().remove(cardId);
                    notes.append(" Dynamite used: hit ").append(hit).append(" monster(s) for 3 damage.");
                }
                return true;
            }
            case "asset28" -> { // witch_doctor: recover +1 health and +1 sanity or discard curse
                agent.setCurrentHealth(Math.min(agent.getMaxHealth(), agent.getCurrentHealth() + 1));
                agent.setCurrentSanity(Math.min(agent.getMaxSanity(), agent.getCurrentSanity() + 1));
                notes.append(" Witch Doctor: +1 Health and +1 Sanity.");
                return true;
            }
            case "asset38" -> { // holy_water: bless self and discard
                if (agent.getConditionIds() != null && !agent.getConditionIds().contains("condition22")) {
                    agent.getConditionIds().add("condition22");
                }
                agent.getAssets().remove(cardId);
                notes.append(" Holy Water: gained Bless and discarded Holy Water.");
                return true;
            }
            case "artifact03" -> { // flute_of_the_outer_gods: defeat all monsters at current space
                if (state != null && agent.getLocation() != null) {
                    int before = state.getBoardMonsters().size();
                    state.getBoardMonsters().removeIf(bm -> bm != null
                            && agent.getLocation().equalsIgnoreCase(bm.getLocationId())
                            && !bm.getDefinitionId().startsWith("monster01")
                            && !bm.getDefinitionId().startsWith("monster08")
                            && !bm.getDefinitionId().startsWith("monster15")
                            && !bm.getDefinitionId().startsWith("monster22"));
                    int killed = before - state.getBoardMonsters().size();
                    notes.append(" Flute of the Outer Gods: defeated ").append(killed).append(" monster(s) at ").append(agent.getLocation()).append(".");
                }
                return true;
            }
            case "artifact09" -> { // cultes_des_goules: lose 1 sanity, gain 1 clue
                agent.setCurrentSanity(Math.max(1, agent.getCurrentSanity() - 1));
                if (depo != null) {
                    var clue = depo.acquireClue();
                    if (clue != null && clue.getId() != null) {
                        agent.getClues().add(clue.getId());
                    }
                }
                notes.append(" Cultes des Goules: -1 Sanity, gained 1 Clue.");
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** Returns component-action cards currently held by {@code agent} that have an active Action Phase ability. */
    public List<String> actionableComponentCards(GamePlayer agent) {
        if (agent == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String id : collectAllHeldCards(agent)) {
            String low = id.trim().toLowerCase(Locale.ROOT);
            if ("asset27".equals(low) || "asset28".equals(low) || "asset38".equals(low)
                    || "artifact03".equals(low) || "artifact09".equals(low)) {
                out.add(id);
            }
        }
        return out;
    }

    private static List<String> collectAllHeldCards(GamePlayer agent) {
        List<String> all = new ArrayList<>();
        if (agent.getAssets() != null) {
            all.addAll(agent.getAssets());
        }
        if (agent.getArtifacts() != null) {
            for (String a : agent.getArtifacts()) {
                if (!all.contains(a)) {
                    all.add(a);
                }
            }
        }
        return all;
    }
}
