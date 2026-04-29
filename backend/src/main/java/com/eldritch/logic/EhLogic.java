package com.eldritch.logic;

import com.eldritch.ability.runtime.AbilityRuntime;
import com.eldritch.ability.combat.CombatResolver;
import com.eldritch.ability.event.EventTypes;
import com.eldritch.ability.event.SimpleDomainEvent;
import com.eldritch.ability.rule.AbilityRule;
import com.eldritch.ability.rule.AbilityRuleService;
import com.eldritch.ancientone.AncientOneService;
import com.eldritch.game.*;
import com.eldritch.investigator.InvestigatorService;
import com.eldritch.lobby.EhAgent;
import com.eldritch.lobby.EhServer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class EhLogic {

    private static final Logger logger = LogManager.getLogger(EhLogic.class);
    private static final int NEXT_CYCLE_DELAY_MS = 250;
    private static final int INITIAL_PORTAL_COUNT = 1;
    private static final int INITIAL_CLUE_COUNT = 2;
    private static final int ACTIONS_PER_TURN = 2;
    public static final String CANCEL = "CANCEL";
    public static final String ACTION_MOVE = "MOVE";
    public static final String ACTION_SPECIAL = "SPECIAL_ACTION";

    @Autowired
    private AncientOneService ancientOneService;

    @Autowired
    private ArtifactService artifactService;

    @Autowired
    private AssetService assetService;

    @Autowired
    private ClueService clueService;

    @Autowired
    private ConditionService conditionService;

    @Autowired
    private InvestigatorService investigatorService;

    @Autowired
    private LocationService locationService;

    @Autowired
    private MonsterService monsterService;

    @Autowired
    private MysteryService mysteryService;

    @Autowired
    private MythosService mythosService;

    @Autowired
    private PortalService portalService;

    @Autowired
    private SpellService spellService;

    private EhServer server;
    private final EhState state;
    private final List<EhAgent> agents;
    private Depo depo;
    private int currentAgentIndex;
    /** If set, we are waiting for this agent to pick a move destination. */
    private String pendingMoveAgentId;
    /** Optional ability runtime; null in tests / pre-DI bootstrap. */
    private AbilityRuntime abilityRuntime;
    /** Optional combat resolver; null in tests / pre-DI bootstrap. */
    private CombatResolver combatResolver;
    /** Optional rule lookup for special/manual actions. */
    private AbilityRuleService abilityRuleService;
    /** Optional provider of action availability metadata for UI prompts. */
    private ActionAvailabilityService actionAvailabilityService;
    /** Tracks manual special actions spent in each round: round -> investigator ids. */
    private final Map<Integer, Set<String>> usedSpecialActionsByRound = new HashMap<>();
    /** How many actions the currently active investigator already spent this turn. */
    private int currentTurnActionsTaken;
    /** Which actions were used during current investigator turn (no duplicates allowed). */
    private final Set<String> currentTurnUsedActions = new HashSet<>();
    /** During pending move: how many legs already moved in this action chain. */
    private int pendingMoveLegs;

    public EhLogic(
            EhServer server,
            EhState state,
            List<EhAgent> agents,
            AncientOneService ancientOneService,
            ArtifactService artifactService,
            AssetService assetService,
            ClueService clueService,
            ConditionService conditionService,
            InvestigatorService investigatorService,
            LocationService locationService,
            MonsterService monsterService,
            MysteryService mysteryService,
            MythosService mythosService,
            PortalService portalService,
            SpellService spellService
    ) {
        this.server = server;
        this.state = state;
        this.agents = agents;

        this.ancientOneService = ancientOneService;
        this.artifactService = artifactService;
        this.assetService = assetService;
        this.clueService = clueService;
        this.conditionService = conditionService;
        this.investigatorService = investigatorService;
        this.locationService = locationService;
        this.monsterService = monsterService;
        this.mysteryService = mysteryService;
        this.mythosService = mythosService;
        this.portalService = portalService;
        this.spellService = spellService;


        this.state.setStatus(EhStatus.LOBBY);
    }

    public void init() {
        this.pendingMoveAgentId = null;
        this.pendingMoveLegs = 0;
        if (state.getInvestigators() == null) {
            state.setInvestigators(new ArrayList<>());
        } else {
            state.getInvestigators().clear();
        }
        this.currentAgentIndex = 0;
        this.currentTurnActionsTaken = 0;
        this.currentTurnUsedActions.clear();
        state.setRoundNumber(1);
        state.setActiveAgentId(null);
        state.setLastPrompt("Game initialized");
        state.setLastSelectedAction(null);
        state.setVisiblePortals(new ArrayList<>());
        state.setVisibleClues(new ArrayList<>());

        this.depo = new Depo(
                portalService.getPortals(),
                clueService.getClues(),
                assetService.getAssets(),
                spellService.getSpells()
        );

        for (EhAgent agent : agents) {
            addInvestigator(agent.getInvestigatorId());
        }

        initializeBoardSetup();
        state.setStatus(EhStatus.ONGOING);
    }

    private void addInvestigator(String investigatorId) {
        state.getInvestigators().add(investigatorService.create(investigatorId));
    }

    public EhDecision decideNextStep() {
        logger.debug("Evaluating next EH step");

        if (!inProgress()) {
            return EhDecision.gameOver();
        }

        if (agents.isEmpty()) {
            return EhDecision.autoProgress(1000);
        }

        if (pendingMoveAgentId != null) {
            EhAgent moving = findAgentById(pendingMoveAgentId);
            if (moving == null) {
                pendingMoveAgentId = null;
            } else {
                List<String> options = buildMoveDestinationOptions(moving);
                state.setActiveAgentId(moving.getId());
                state.setLastPrompt("interaction.move.selectDestination");
                Map<String, Object> ctx = new HashMap<>();
                ctx.put("phase", "move_destination");
                ctx.put("locationId", moving.getLocation());
                return EhDecision.waitForInput(
                        moving.getId(),
                        new Interraction(
                                "interaction.move.title",
                                "interaction.move.selectDestination",
                                options,
                                ctx),
                        NEXT_CYCLE_DELAY_MS);
            }
        }

        EhAgent current = getCurrentAgent();
        List<ActionOption> actionOptions = buildActionOptionObjects(current);
        Interraction interraction = new Interraction(
                "interaction.action.title",
                "interaction.action.choose",
                actionOptions.stream().filter(ActionOption::isEnabled).map(ActionOption::getId).toList(),
                Map.of(
                        "actionOptions", actionOptions.stream().map(ActionOption::toMap).toList(),
                        "remainingActions", ACTIONS_PER_TURN - currentTurnActionsTaken
                )
        );
        state.setActiveAgentId(current.getId());
        state.setLastPrompt(interraction.getPrompt());

        return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
    }

    public void applyAgentAnswer(String agentId, String action) {
        EhAgent agent = findAgentById(agentId);
        if (agent == null) {
            logger.warn("Cannot apply action for unknown agent {}", agentId);
            state.setLastSelectedAction("INVALID_AGENT");
            return;
        }

        if (action == null || action.isBlank()) {
            state.setLastSelectedAction("TIMEOUT");
            logger.warn("Agent {} action timeout", agent.getId());
            if (pendingMoveAgentId != null && pendingMoveAgentId.equals(agent.getId())) {
                pendingMoveAgentId = null;
                state.setLastPrompt("interaction.move.timeout");
            } else {
                advanceTurn();
            }
            return;
        }

        if (pendingMoveAgentId != null) {
            if (!agentId.equals(pendingMoveAgentId)) {
                logger.warn("Ignoring action from non-moving agent");
                return;
            }
            if (CANCEL.equalsIgnoreCase(action.trim())) {
                if (pendingMoveLegs > 0) {
                    String movedName = agent.getNickname() != null ? agent.getNickname() : agent.getId();
                    completeAction(agent, ACTION_MOVE, "Agent " + movedName + " finished moving.");
                }
                pendingMoveAgentId = null;
                pendingMoveLegs = 0;
                state.setLastPrompt("interaction.move.cancelled");
                state.setLastSelectedAction("CANCEL");
                return;
            }
            if (!isValidMoveDestination(agent, action.trim())) {
                state.setLastPrompt("interaction.move.invalidDestination");
                state.setLastSelectedAction("INVALID");
                return;
            }
            String nextId = locationService.resolveBoardLocationId(action.trim());
            if (nextId == null) {
                state.setLastPrompt("interaction.move.invalidDestination");
                return;
            }
            String from = agent.getLocation();
            boolean requiresTicket = pendingMoveLegs > 0;
            if (!canTraverseMoveLeg(agent, from, nextId, requiresTicket)) {
                state.setLastPrompt("Cannot move there with current tickets.");
                state.setLastSelectedAction("INVALID");
                return;
            }
            consumeTicketForMoveLegIfNeeded(agent, from, nextId, requiresTicket);
            agent.setLocation(nextId);
            pendingMoveLegs++;
            String name = agent.getNickname() != null ? agent.getNickname() : agent.getId();
            if (canContinueTravelByTicket(agent, nextId)) {
                state.setLastPrompt("Agent " + name + " moved to " + nextId + ". Select next stop or cancel.");
                state.setLastSelectedAction("MOVE:" + nextId);
                return;
            }
            pendingMoveAgentId = null;
            pendingMoveLegs = 0;
            completeAction(agent, ACTION_MOVE, "Agent " + name + " moved to " + nextId + ".");
            return;
        }

        if (ACTION_MOVE.equals(action.trim())) {
            if (currentTurnActionsTaken >= ACTIONS_PER_TURN) {
                state.setLastPrompt("No actions remaining this turn.");
                state.setLastSelectedAction("NO_ACTIONS_LEFT");
                return;
            }
            if (currentTurnUsedActions.contains(ACTION_MOVE)) {
                state.setLastPrompt("Move already used this turn.");
                state.setLastSelectedAction("DUPLICATE_ACTION");
                return;
            }
            if (!getCurrentAgent().getId().equals(agentId)) {
                logger.warn("MOVE from agent other than current turn");
                return;
            }
            pendingMoveAgentId = agentId;
            pendingMoveLegs = 0;
            state.setLastSelectedAction(ACTION_MOVE);
            state.setLastPrompt("interaction.move.selectDestination");
            return;
        }
        if (ACTION_SPECIAL.equals(action.trim())) {
            if (!getCurrentAgent().getId().equals(agentId)) {
                logger.warn("SPECIAL_ACTION from agent other than current turn");
                return;
            }
            if (!executeSpecialAction(agent)) {
                return;
            }
            completeAction(agent, ACTION_SPECIAL, state.getLastPrompt());
            return;
        }
        if (currentTurnActionsTaken >= ACTIONS_PER_TURN) {
            state.setLastPrompt("No actions remaining this turn.");
            state.setLastSelectedAction("NO_ACTIONS_LEFT");
            return;
        }
        if (currentTurnUsedActions.contains(action.trim())) {
            state.setLastPrompt("That action is already used this turn.");
            state.setLastSelectedAction("DUPLICATE_ACTION");
            return;
        }

        emitActionStarted(agent, action);
        if (!applyAction(agent, action)) {
            return;
        }
        emitActionCompleted(agent, action);
        completeAction(agent, action, state.getLastPrompt());
    }

    private void emitActionStarted(EhAgent agent, String action) {
        if (combatResolver == null) {
            return;
        }
        try {
            combatResolver.resolveActionStarted(resolveInvestigatorKey(agent), action);
        } catch (RuntimeException e) {
            logger.warn("ability runtime emit action.started failed: {}", e.toString());
        }
    }

    private void emitActionCompleted(EhAgent agent, String action) {
        if (combatResolver == null) {
            return;
        }
        try {
            combatResolver.resolveActionCompleted(resolveInvestigatorKey(agent), action);
        } catch (RuntimeException e) {
            logger.warn("ability runtime emit action.completed failed: {}", e.toString());
        }
    }

    private static String resolveInvestigatorKey(EhAgent agent) {
        if (agent.getInvestigatorId() != null && !agent.getInvestigatorId().isBlank()) {
            return agent.getInvestigatorId();
        }
        return agent.getId();
    }

    private List<String> buildActionOptions(EhAgent current) {
        return buildActionOptionObjects(current).stream()
                .filter(ActionOption::isEnabled)
                .map(ActionOption::getId)
                .toList();
    }

    private List<ActionOption> buildActionOptionObjects(EhAgent current) {
        if (actionAvailabilityService == null) {
            return buildActionOptionsFallback(current);
        }
        int adjacentCount = adjacentLocationIdsFrom(current.getLocation()).size();
        boolean hasSpecial = getManualSpecialRuleForAgent(current) != null;
        boolean specialUsed = wasSpecialUsedThisRound(resolveInvestigatorKey(current));
        boolean canRest = !hasMonstersAtLocation(current.getLocation());
        boolean canPrepare = isCityLocation(current.getLocation());
        int remaining = ACTIONS_PER_TURN - currentTurnActionsTaken;
        return actionAvailabilityService.buildOptions(
                current,
                adjacentCount,
                hasSpecial,
                specialUsed,
                canRest,
                canPrepare,
                remaining,
                new ArrayList<>(currentTurnUsedActions));
    }

    private List<ActionOption> buildActionOptionsFallback(EhAgent current) {
        List<ActionOption> options = new ArrayList<>();
        if (adjacentLocationIdsFrom(current.getLocation()).isEmpty()) {
            options.add(ActionOption.disabled(ACTION_MOVE, "Move", "No connected destinations"));
        } else {
            options.add(ActionOption.enabled(ACTION_MOVE, "Move"));
        }
        options.add(!hasMonstersAtLocation(current.getLocation())
                ? ActionOption.enabled("REST", "Rest")
                : ActionOption.disabled("REST", "Rest", "Cannot rest while monsters are here"));
        if (isCityLocation(current.getLocation())) {
            options.add(ActionOption.enabled("PREPARE_FOR_TRAVEL", "Prepare for travel"));
            options.add(ActionOption.enabled("ACQUIRE_ASSET", "Acquire asset"));
        } else {
            options.add(ActionOption.disabled("PREPARE_FOR_TRAVEL", "Prepare for travel", "Available only in city locations"));
            options.add(ActionOption.disabled("ACQUIRE_ASSET", "Acquire asset", "Available only in city locations"));
        }
        if (hasAvailableSpecialAction(current)) {
            options.add(ActionOption.enabled(ACTION_SPECIAL, "Special action"));
        } else {
            options.add(ActionOption.disabled(ACTION_SPECIAL, "Special action", "Unavailable"));
        }
        return options;
    }

    private boolean hasAvailableSpecialAction(EhAgent agent) {
        AbilityRule rule = getManualSpecialRuleForAgent(agent);
        if (rule == null) {
            return false;
        }
        return !wasSpecialUsedThisRound(resolveInvestigatorKey(agent));
    }

    private boolean wasSpecialUsedThisRound(String investigatorId) {
        Set<String> used = usedSpecialActionsByRound.getOrDefault(state.getRoundNumber(), Collections.emptySet());
        return used.contains(investigatorId);
    }

    private AbilityRule getManualSpecialRuleForAgent(EhAgent agent) {
        if (abilityRuleService == null) {
            return null;
        }
        String investigatorId = resolveInvestigatorKey(agent);
        List<AbilityRule> rules = abilityRuleService.findManualActionRulesForInvestigator(investigatorId);
        if (rules.isEmpty()) {
            return null;
        }
        return rules.get(0);
    }

    private boolean executeSpecialAction(EhAgent agent) {
        AbilityRule rule = getManualSpecialRuleForAgent(agent);
        if (rule == null) {
            state.setLastPrompt("No special action is configured for this investigator.");
            return false;
        }
        String investigatorId = resolveInvestigatorKey(agent);
        if (wasSpecialUsedThisRound(investigatorId)) {
            state.setLastPrompt("Special action already used this round.");
            return false;
        }
        if (abilityRuntime != null) {
            try {
                abilityRuntime.publish(SimpleDomainEvent.builder(EventTypes.ACTION_SPECIAL_STARTED)
                        .attr("investigatorId", investigatorId)
                        .attr("actionKey", rule.getActionKey())
                        .attr("action", ACTION_SPECIAL)
                        .build());
                abilityRuntime.publish(SimpleDomainEvent.builder(EventTypes.ACTION_SPECIAL_COMPLETED)
                        .attr("investigatorId", investigatorId)
                        .attr("actionKey", rule.getActionKey())
                        .attr("action", ACTION_SPECIAL)
                        .build());
            } catch (RuntimeException e) {
                logger.warn("ability runtime special action failed: {}", e.toString());
            }
        }
        usedSpecialActionsByRound
                .computeIfAbsent(state.getRoundNumber(), k -> new java.util.HashSet<>())
                .add(investigatorId);
        String name = agent.getNickname() != null ? agent.getNickname() : investigatorId;
        state.setLastPrompt("Agent " + name + " used special action: " + rule.getActionKey() + ".");
        return true;
    }

    public String getPendingMoveAgentId() {
        return pendingMoveAgentId;
    }

    private List<String> buildMoveDestinationOptions(EhAgent agent) {
        List<String> out = new ArrayList<>();
        out.add(CANCEL);
        out.addAll(adjacentLocationIdsFrom(agent.getLocation()));
        return out;
    }

    private List<String> adjacentLocationIdsFrom(String locationId) {
        if (locationId == null) {
            return new ArrayList<>();
        }
        return locationService
                .findById(locationId)
                .map(Location::getConnections)
                .orElseGet(ArrayList::new)
                .stream()
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                .filter(s -> !CANCEL.equalsIgnoreCase(s))
                .map(s -> {
                    String r = locationService.resolveBoardLocationId(s);
                    return r != null ? r : s;
                })
                .distinct()
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    private boolean isValidMoveDestination(EhAgent agent, String targetRaw) {
        if (targetRaw == null || targetRaw.isBlank()) {
            return false;
        }
        String resolved =
                locationService.resolveBoardLocationId(targetRaw) != null
                        ? locationService.resolveBoardLocationId(targetRaw)
                        : targetRaw;
        for (String n : adjacentLocationIdsFrom(agent.getLocation())) {
            if (n != null && n.equals(resolved)) {
                return true;
            }
        }
        for (String n : adjacentLocationIdsFrom(agent.getLocation())) {
            if (targetRaw.trim().equals(n)) {
                return true;
            }
        }
        return false;
    }

    private EhAgent getCurrentAgent() {
        if (currentAgentIndex >= agents.size()) {
            currentAgentIndex = 0;
        }
        return agents.get(currentAgentIndex);
    }

    private EhAgent findAgentById(String agentId) {
        return agents.stream().filter(agent -> agent.getId().equals(agentId)).findFirst().orElse(null);
    }

    private void initializeBoardSetup() {
        List<Portal> portals = new ArrayList<>();
        List<Clue> clues = new ArrayList<>();

        for (int i = 0; i < INITIAL_PORTAL_COUNT; i++) {
            Portal portal = depo.acquirePortal();
            if (portal != null) {
                portals.add(portal);
            }
        }

        for (int i = 0; i < INITIAL_CLUE_COUNT; i++) {
            Clue clue = depo.acquireClue();
            if (clue != null) {
                clues.add(clue);
            }
        }

        state.setVisiblePortals(portals);
        state.setVisibleClues(clues);
        logger.info("Initial board setup complete: portals={}, clues={}", portals.size(), clues.size());
    }

    private void advanceTurn() {
        currentAgentIndex++;
        currentTurnActionsTaken = 0;
        currentTurnUsedActions.clear();
        if (currentAgentIndex >= agents.size()) {
            currentAgentIndex = 0;
            state.setRoundNumber(state.getRoundNumber() + 1);
            usedSpecialActionsByRound.keySet().removeIf(r -> r < state.getRoundNumber() - 1);
        }
    }

    private boolean applyAction(EhAgent agent, String action) {
        String agentName = agent.getNickname() != null ? agent.getNickname() : agent.getId();
        switch (action) {
            case "REST":
                if (!applyRest(agent)) {
                    return false;
                }
                state.setLastPrompt("Agent " + agentName + " rested.");
                return true;
            case "PREPARE_FOR_TRAVEL":
                if (!applyPrepareForTravel(agent)) {
                    return false;
                }
                state.setLastPrompt("Agent " + agentName + " prepared for travel.");
                return true;
            case "ACQUIRE_ASSET":
                state.setLastPrompt("Agent " + agentName + " tried to acquire an asset.");
                return true;
            default:
                state.setLastPrompt("Agent " + agentName + " performed unknown action: " + action);
                return true;
        }
    }

    public boolean inProgress() {
        return EhStatus.ONGOING == state.getStatus();
    }

    public boolean isFinished() {
        return EhStatus.FINISHED == state.getStatus();
    }

    public EhState getState() {
        return state;
    }

    public void setServer(EhServer server) {
        this.server = server;
    }

    public void setInvestigatorService(InvestigatorService investigatorService) {
        this.investigatorService = investigatorService;
    }

    public void setPortalService(PortalService portalService) {
        this.portalService = portalService;
    }

    public void setClueService(ClueService clueService) {
        this.clueService = clueService;
    }

    public void setAssetService(AssetService assetService) {
        this.assetService = assetService;
    }

    public void setSpellService(SpellService spellService) {
        this.spellService = spellService;
    }

    public void setAbilityRuntime(AbilityRuntime abilityRuntime) {
        this.abilityRuntime = abilityRuntime;
    }

    public AbilityRuntime getAbilityRuntime() {
        return abilityRuntime;
    }

    public void setCombatResolver(CombatResolver combatResolver) {
        this.combatResolver = combatResolver;
    }

    public CombatResolver getCombatResolver() {
        return combatResolver;
    }

    public void setAbilityRuleService(AbilityRuleService abilityRuleService) {
        this.abilityRuleService = abilityRuleService;
    }

    public void setActionAvailabilityService(ActionAvailabilityService actionAvailabilityService) {
        this.actionAvailabilityService = actionAvailabilityService;
    }

    private void completeAction(EhAgent agent, String actionKey, String prompt) {
        currentTurnActionsTaken++;
        currentTurnUsedActions.add(actionKey);
        state.setLastSelectedAction(actionKey);
        state.setLastPrompt(prompt);
        logger.debug("Agent {} selected action {}", agent.getId(), actionKey);
        if (currentTurnActionsTaken >= ACTIONS_PER_TURN) {
            advanceTurn();
        }
    }

    private boolean isCityLocation(String locationId) {
        return locationService.findById(locationId).map(Location::isCity).orElse(false);
    }

    private boolean hasMonstersAtLocation(String locationId) {
        // Placeholder until monster board-state is wired: this hook keeps rule semantics in one place.
        return false;
    }

    private boolean applyRest(EhAgent agent) {
        if (hasMonstersAtLocation(agent.getLocation())) {
            state.setLastPrompt("Cannot rest while monsters are in this location.");
            return false;
        }
        if (agent.getCurrentHealth() < agent.getMaxHealth()) {
            agent.setCurrentHealth(agent.getCurrentHealth() + 1);
        }
        if (agent.getCurrentSanity() < agent.getMaxSanity()) {
            agent.setCurrentSanity(agent.getCurrentSanity() + 1);
        }
        return true;
    }

    private boolean applyPrepareForTravel(EhAgent agent) {
        Location current = locationService.findById(agent.getLocation()).orElse(null);
        if (current == null || !current.isCity()) {
            state.setLastPrompt("Prepare for travel is only available in city locations.");
            return false;
        }
        String ticket = null;
        if (current.getTrain() != null && !current.getTrain().isBlank()) {
            ticket = "train";
        } else if (current.getShip() != null && !current.getShip().isBlank()) {
            ticket = "ship";
        }
        if (ticket == null) {
            state.setLastPrompt("No train/ship lines here to prepare travel.");
            return false;
        }
        agent.getTickets().add(ticket);
        while (agent.getTickets().size() > 2) {
            agent.getTickets().remove(0);
        }
        return true;
    }

    private boolean canContinueTravelByTicket(EhAgent agent, String currentLocation) {
        if (agent.getTickets().isEmpty()) {
            return false;
        }
        Location from = locationService.findById(currentLocation).orElse(null);
        if (from == null) {
            return false;
        }
        for (String next : adjacentLocationIdsFrom(currentLocation)) {
            String type = connectionTicketType(from, next);
            if (type != null && agent.getTickets().contains(type)) {
                return true;
            }
        }
        return false;
    }

    private boolean canTraverseMoveLeg(EhAgent agent, String fromId, String toId, boolean requiresTicket) {
        Location from = locationService.findById(fromId).orElse(null);
        if (from == null) {
            return false;
        }
        if (!requiresTicket) {
            return true;
        }
        String type = connectionTicketType(from, toId);
        return type != null && agent.getTickets().contains(type);
    }

    private void consumeTicketForMoveLegIfNeeded(EhAgent agent, String fromId, String toId, boolean requiresTicket) {
        if (!requiresTicket) {
            return;
        }
        Location from = locationService.findById(fromId).orElse(null);
        if (from == null) {
            return;
        }
        String type = connectionTicketType(from, toId);
        if (type != null) {
            agent.getTickets().remove(type);
        }
    }

    private String connectionTicketType(Location from, String toId) {
        if (from.hasTrainConnectionTo(toId)) {
            return "train";
        }
        if (from.hasShipConnectionTo(toId)) {
            return "ship";
        }
        return null;
    }
}
