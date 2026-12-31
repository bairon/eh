package com.eldritch.logic;

import com.eldritch.game.Asset;
import com.eldritch.game.AssetService;
import com.eldritch.game.Clue;
import com.eldritch.game.ClueService;
import com.eldritch.game.Depo;
import com.eldritch.game.Location;
import com.eldritch.game.LocationService;
import com.eldritch.game.Spell;
import com.eldritch.game.SpellService;
import com.eldritch.investigator.AgentInvestigatorLocationService;
import com.eldritch.investigator.InvestigatorService;
import com.eldritch.investigator.InvestigatorTemplate;
import com.eldritch.logic.player.GamePlayer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Manages investigator defeat, devouring, Mythos-phase replacement, lead-token reassignment,
 * and contact with defeated allies according to {@code Spec/0_EH_rules.txt} (стр. 14, 16)
 * and {@code Spec/flash-reference.txt} (L52–63).
 */
public final class InvestigatorLifecycleService {

    private InvestigatorLifecycleService() {
    }

    public static boolean isIncapacitated(GamePlayer agent) {
        return agent == null || agent.isEliminated() || agent.isDefeated();
    }

    public static boolean hasAnyActiveInvestigator(List<? extends GamePlayer> agents) {
        if (agents == null || agents.isEmpty()) {
            return false;
        }
        for (GamePlayer agent : agents) {
            if (agent != null && !agent.isEliminated() && !agent.isDefeated()) {
                return true;
            }
        }
        return false;
    }

    public static List<InvestigatorTemplate> availableReplacementTemplates(GamePlayer seat,
                                                                          List<? extends GamePlayer> allAgents,
                                                                          InvestigatorService investigatorService) {
        if (investigatorService == null) {
            return List.of();
        }
        Set<String> inUse = new HashSet<>();
        if (allAgents != null) {
            for (GamePlayer other : allAgents) {
                if (other != null && other != seat && !other.isEliminated() && !other.isDefeated()) {
                    if (other.getInvestigatorId() != null && !other.getInvestigatorId().isBlank()) {
                        inUse.add(other.getInvestigatorId().trim());
                    }
                }
            }
        }
        List<InvestigatorTemplate> out = new ArrayList<>();
        for (InvestigatorTemplate t : investigatorService.getInvestigators()) {
            if (t != null && t.getId() != null && !t.getId().isBlank() && !inUse.contains(t.getId().trim())) {
                out.add(t);
            }
        }
        return out;
    }

    /**
     * Processes investigator defeat (Health or Sanity reached 0) per {@code Spec/0_EH_rules.txt} L1404–1447.
     *
     * <ol>
     *   <li>Doom increases by 1 (clamped to maxDoom).</li>
     *   <li>Token moves to nearest city.</li>
     *   <li>Conditions discarded; possessions (assets, spells, clues, tickets) moved to defeated sheet.</li>
     *   <li>If held Lead token, passes Lead token to next active investigator.</li>
     * </ol>
     */
    public static void defeatInvestigator(GamePlayer agent,
                                           String cause,
                                           EhState state,
                                           List<? extends GamePlayer> allAgents,
                                           LocationService locationService,
                                           ConditionReturnCallback returnCondition,
                                           StringBuilder notes) {
        if (agent == null || agent.isEliminated() || agent.isDefeated()) {
            return;
        }
        String agentLabel = resolveInvestigatorLabelRu(agent);
        String resolvedCause = cause != null ? cause : (agent.getCurrentSanity() <= 0 ? "sanity" : "health");

        agent.setDefeated(true);
        agent.setDefeatCause(resolvedCause);
        agent.setFocusTokens(0);
        agent.setDelayedToken(false);

        // 1. Doom +1
        state.setDoom(Math.min(Math.max(1, state.getMaxDoom()), state.getDoom() + 1));

        // 2. Move token to nearest city
        String nearestCity = findNearestCity(agent.getLocation(), locationService);
        if (nearestCity != null) {
            agent.setLocation(nearestCity);
        }

        // 3. Discard conditions; retain possessions on defeated sheet for ally contact
        if (agent.getConditionIds() != null) {
            if (returnCondition != null) {
                for (String condId : new ArrayList<>(agent.getConditionIds())) {
                    returnCondition.returnCondition(condId);
                }
            }
            agent.getConditionIds().clear();
        }
        agent.getRetainedAssets().clear();
        agent.getRetainedSpells().clear();
        agent.getRetainedClues().clear();
        agent.getRetainedTickets().clear();

        if (agent.getAssets() != null) {
            agent.getRetainedAssets().addAll(agent.getAssets());
            agent.getAssets().clear();
        }
        if (agent.getSpells() != null) {
            agent.getRetainedSpells().addAll(agent.getSpells());
            agent.getSpells().clear();
        }
        if (agent.getClues() != null) {
            agent.getRetainedClues().addAll(agent.getClues());
            agent.getClues().clear();
        }
        if (agent.getTickets() != null) {
            agent.getRetainedTickets().addAll(agent.getTickets());
            agent.getTickets().clear();
        }

        // 4. Pass Lead token if this investigator was Lead
        passLeadTokenIfNeeded(agent, allAgents, state);

        String causeRu = "sanity".equalsIgnoreCase(resolvedCause) ? "рассудок 0" : "здоровье 0";
        String locAccRu = formatLocationAccusativeRu(agent.getLocation(), locationService);
        String msg = "Сыщик " + agentLabel + " побеждён (" + causeRu + "); перемещён "
                + locAccRu + ", безысходность +1 (" + state.getDoom() + "/" + state.getMaxDoom() + ").";
        state.appendLog(msg);
        if (notes != null) {
            notes.append(" ").append(msg);
        }
    }

    /**
     * Processes devouring («Сожранный сыщик») per {@code Spec/0_EH_rules.txt} L1412–1424
     * and {@code Spec/flash-reference.txt} L62: loses ALL possessions, doom +1, moved to nearest city.
     */
    public static void devourInvestigator(GamePlayer agent,
                                          EhState state,
                                          List<? extends GamePlayer> allAgents,
                                          LocationService locationService,
                                          Depo depo,
                                          AssetService assetService,
                                          SpellService spellService,
                                          ClueService clueService,
                                          ConditionReturnCallback returnCondition,
                                          StringBuilder notes) {
        if (agent == null || agent.isEliminated()) {
            return;
        }
        String agentLabel = agent.getNickname() != null && !agent.getNickname().isBlank()
                ? agent.getNickname()
                : (agent.getInvestigatorId() != null ? agent.getInvestigatorId() : agent.getId());

        boolean alreadyDevoured = state.isInvestigatorDevoured(agent.getId());
        agent.setDefeated(true);
        agent.setDefeatCause("devoured");
        agent.setFocusTokens(0);
        agent.setDelayedToken(false);
        agent.setCurrentHealth(0);
        agent.setCurrentSanity(0);

        if (!alreadyDevoured) {
            state.addDevouredInvestigatorId(agent.getId());
            state.setDoom(Math.min(Math.max(1, state.getMaxDoom()), state.getDoom() + 1));
        }

        String nearestCity = findNearestCity(agent.getLocation(), locationService);
        if (nearestCity != null) {
            agent.setLocation(nearestCity);
        }

        // Discard ALL possessions permanently (including any retained ones)
        returnAllToDepo(agent.getAssets(), depo, assetService, true);
        returnAllToDepo(agent.getRetainedAssets(), depo, assetService, true);
        returnAllToDepo(agent.getSpells(), depo, spellService, false);
        returnAllToDepo(agent.getRetainedSpells(), depo, spellService, false);
        returnCluesToDepo(agent.getClues(), depo, clueService);
        returnCluesToDepo(agent.getRetainedClues(), depo, clueService);

        if (agent.getConditionIds() != null) {
            if (returnCondition != null) {
                for (String condId : new ArrayList<>(agent.getConditionIds())) {
                    returnCondition.returnCondition(condId);
                }
            }
            agent.getConditionIds().clear();
        }

        agent.getAssets().clear();
        agent.getSpells().clear();
        agent.getClues().clear();
        agent.getTickets().clear();
        agent.getRetainedAssets().clear();
        agent.getRetainedSpells().clear();
        agent.getRetainedClues().clear();
        agent.getRetainedTickets().clear();
        agent.resetSkillBonuses();

        passLeadTokenIfNeeded(agent, allAgents, state);

        String msg = "Сыщик " + agentLabel + " СОЖРАН; всё имущество потеряно, перемещён в "
                + agent.getLocation() + ", безысходность=" + state.getDoom() + "/" + state.getMaxDoom() + ".";
        state.appendLog(msg);
        if (notes != null) {
            notes.append(" ").append(msg);
        }
    }

    /**
     * Replaces a defeated/devoured seat with a fresh investigator at end of Mythos Phase
     * per {@code Spec/0_EH_rules.txt} L1462–1469.
     */
    public static boolean replaceInvestigator(GamePlayer agent,
                                              String newInvestigatorId,
                                              EhState state,
                                              InvestigatorService investigatorService,
                                              AgentInvestigatorLocationService locationBootstrap,
                                              Depo depo,
                                              StringBuilder notes) {
        if (agent == null || newInvestigatorId == null || newInvestigatorId.isBlank() || investigatorService == null) {
            return false;
        }
        InvestigatorTemplate template = investigatorService.getInvestigators().stream()
                .filter(t -> newInvestigatorId.trim().equals(t.getId()))
                .findFirst()
                .orElse(null);
        if (template == null) {
            return false;
        }

        // Clear old retained items on the departed defeated sheet
        agent.getRetainedAssets().clear();
        agent.getRetainedSpells().clear();
        agent.getRetainedClues().clear();
        agent.getRetainedTickets().clear();
        agent.getConditionIds().clear();
        agent.getTickets().clear();
        agent.getAssets().clear();
        agent.getSpells().clear();
        agent.getClues().clear();
        agent.resetSkillBonuses();
        agent.resetRoundActionTracking();

        agent.setDefeated(false);
        agent.setDefeatCause(null);
        agent.setEliminated(false);
        agent.setDelayedToken(false);
        agent.setFocusTokens(0);
        agent.setInvestigatorId(template.getId());
        agent.syncSkillBasesFromTemplate(template);
        agent.setMaxHealth(template.getMaxHealth());
        agent.setCurrentHealth(template.getMaxHealth());
        agent.setMaxSanity(template.getMaxSanity());
        agent.setCurrentSanity(template.getMaxSanity());

        if (locationBootstrap != null) {
            locationBootstrap.applyStartingLocationFromInvestigator(agent);
        } else if (template.getLocation() != null && !template.getLocation().isBlank()) {
            agent.setLocation(template.getLocation().trim());
            agent.setHomeCity(template.getLocation().trim());
        }

        // Grant starting possessions + 1 bonus Clue per EH replacement rule (0_EH_rules.txt L1467–1468)
        grantTemplateStartingItems(template, agent, depo);
        if (depo != null) {
            Clue bonusClue = depo.acquireClue();
            if (bonusClue != null && bonusClue.getId() != null && !bonusClue.getId().isBlank()) {
                agent.getClues().add(bonusClue.getId().trim());
            } else {
                List<Clue> allClues = new ClueService().getClues();
                if (!allClues.isEmpty()) {
                    agent.getClues().add(allClues.get(0).getId());
                }
            }
        }

        String msg = "Seat " + agent.getId() + " replaced defeated investigator with " + template.getId()
                + " at " + agent.getLocation() + " (+1 bonus clue).";
        state.appendLog(msg);
        if (notes != null) {
            notes.append(" ").append(msg);
        }
        return true;
    }

    private static void grantTemplateStartingItems(InvestigatorTemplate template, GamePlayer agent, Depo depo) {
        addStartingIds(template.getClues(), agent.getClues());
        addStartingIds(template.getAssets(), agent.getAssets());
        addStartingIds(template.getSpells(), agent.getSpells());
    }

    private static void addStartingIds(String raw, List<String> target) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        for (String group : raw.split(",")) {
            String[] alts = group.split("\\|\\||\\|");
            for (String alt : alts) {
                String trimmed = alt != null ? alt.trim() : "";
                if (!trimmed.isBlank()) {
                    target.add(trimmed);
                    break;
                }
            }
        }
    }

    public static void passLeadTokenIfNeeded(GamePlayer departingLead,
                                              List<? extends GamePlayer> allAgents,
                                              EhState state) {
        if (departingLead == null || state == null) {
            return;
        }
        if (departingLead.getId().equals(state.getLeadAgentId())) {
            for (GamePlayer candidate : allAgents) {
                if (candidate != null && candidate != departingLead
                        && !candidate.isEliminated() && !candidate.isDefeated()) {
                    state.setLeadAgentId(candidate.getId());
                    state.appendLog("Lead Investigator token passed to " + candidate.getId() + ".");
                    return;
                }
            }
            state.setLeadAgentId(null);
        }
    }

    public static String findNearestCity(String currentLocationId, LocationService locationService) {
        if (locationService == null) {
            return currentLocationId;
        }
        if (currentLocationId != null && !currentLocationId.isBlank()) {
            boolean alreadyCity = locationService.findById(currentLocationId).map(Location::isCity).orElse(false);
            if (alreadyCity) {
                return currentLocationId;
            }
        }
        if (currentLocationId != null && !currentLocationId.isBlank()) {
            String nearest = locationService.findNearestLocationIdWhere(
                    currentLocationId, loc -> loc != null && loc.isCity()).orElse(null);
            if (nearest != null) {
                return nearest;
            }
        }
        return "arkham";
    }

    private static void returnAllToDepo(List<String> ids, Depo depo, Object service, boolean isAsset) {
        if (ids == null || depo == null) {
            return;
        }
        for (String id : new ArrayList<>(ids)) {
            if (id == null || id.isBlank()) {
                continue;
            }
            if (isAsset && service instanceof AssetService assetService) {
                Asset found = assetService.getAssets().stream()
                        .filter(a -> id.equals(a.getId())).findFirst().orElse(null);
                if (found != null) {
                    depo.returnAsset(found);
                }
            } else if (!isAsset && service instanceof SpellService spellService) {
                Spell found = spellService.getSpells().stream()
                        .filter(s -> id.equals(s.getId())).findFirst().orElse(null);
                if (found != null) {
                    depo.returnSpell(found);
                }
            }
        }
    }

    private static void returnCluesToDepo(List<String> ids, Depo depo, ClueService clueService) {
        if (ids == null || depo == null || clueService == null) {
            return;
        }
        for (String id : new ArrayList<>(ids)) {
            if (id == null || id.isBlank()) {
                continue;
            }
            Clue found = clueService.getClues().stream()
                    .filter(c -> id.equals(c.getId())).findFirst().orElse(null);
            if (found != null) {
                depo.returnClue(found);
            }
        }
    }

    private static String resolveInvestigatorLabelRu(GamePlayer agent) {
        if (agent == null) {
            return "?";
        }
        String nick = agent.getNickname() != null ? agent.getNickname().trim() : "";
        if (!nick.isEmpty() && !"Human".equalsIgnoreCase(nick) && !"Bot One".equalsIgnoreCase(nick) && !"Bot Two".equalsIgnoreCase(nick)) {
            return nick;
        }
        if (agent.getInvestigatorId() != null && !agent.getInvestigatorId().isBlank()) {
            return switch (agent.getInvestigatorId().trim().toLowerCase(Locale.ROOT)) {
                case "akachi" -> "Акачи Оньеле";
                case "charlie" -> "Чарли Кейн";
                case "diana" -> "Диана Стэнли";
                case "jacqueline" -> "Жаклин Файн";
                case "jim" -> "Джим Калвер";
                case "leo" -> "Лео Андерсон";
                case "lily" -> "Лилия Чен";
                case "lola" -> "Лола Хейз";
                case "mark" -> "Марк Харриган";
                case "norman" -> "Норман Уизерс";
                case "silas" -> "Силас Марш";
                case "trish" -> "Триш Скарборо";
                default -> agent.getInvestigatorId().trim();
            };
        }
        return !nick.isEmpty() ? nick : agent.getId();
    }

    private static String formatLocationAccusativeRu(String locationId, LocationService locationService) {
        if (locationId == null || locationId.isBlank()) {
            return "в ближайший город";
        }
        String resolved = locationService != null ? locationService.resolveBoardLocationId(locationId) : locationId.trim();
        String key = resolved != null ? resolved.trim().toLowerCase(Locale.ROOT) : "";
        return switch (key) {
            case "rome" -> "в Рим";
            case "london" -> "в Лондон";
            case "istanbul" -> "в Стамбул";
            case "buenosaires" -> "в Буэнос-Айрес";
            case "arkham" -> "в Аркхэм";
            case "sanfrancisco" -> "в Сан-Франциско";
            case "antarctica" -> "в Антарктиду";
            case "tunguska" -> "в Тунгуску";
            case "tokyo" -> "в Токио";
            case "pyramids" -> "в Пирамиды";
            case "himalayas" -> "в Гималаи";
            case "africa" -> "в Сердце Африки";
            case "sydney" -> "в Сидней";
            case "amazon" -> "в Амазонку";
            case "shanghai" -> "в Шанхай";
            case "location01" -> "на Аляску (location01)";
            case "location02" -> "в западную часть Тихого океана (location02)";
            case "location03" -> "в южную часть Тихого океана (location03)";
            case "location04" -> "в Северо-Западную глушь (location04)";
            case "location05" -> "в Средний Запад (location05)";
            case "location06" -> "в Центральную Америку (location06)";
            case "location07" -> "в Панаму (location07)";
            case "location08" -> "в Карибское море (location08)";
            case "location09" -> "в Гренландию (location09)";
            case "location10" -> "в Западную Африку (location10)";
            case "location11" -> "в Южную Атлантику (location11)";
            case "location12" -> "в море Уэдделла (location12)";
            case "location13" -> "в Северное море (location13)";
            case "location14" -> "в Восточную Европу (location14)";
            case "location15" -> "в Южную Африку (location15)";
            case "location16" -> "в Западную Сибирь (location16)";
            case "location17" -> "в Индию (location17)";
            case "location18" -> "в Индийский океан (location18)";
            case "location19" -> "на Дальний Восток (location19)";
            case "location20" -> "в Юго-Восточную Азию (location20)";
            case "location21" -> "в Австралийскую глушь (location21)";
            default -> "в локацию \"" + locationId + "\"";
        };
    }

    @FunctionalInterface
    public interface ConditionReturnCallback {
        void returnCondition(String conditionId);
    }
}
