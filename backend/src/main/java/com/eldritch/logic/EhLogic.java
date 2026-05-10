package com.eldritch.logic;

import com.eldritch.ability.runtime.AbilityRuntime;
import com.eldritch.ability.combat.CombatResolver;
import com.eldritch.ability.event.EventTypes;
import com.eldritch.ability.event.SimpleDomainEvent;
import com.eldritch.ability.rule.AbilityRule;
import com.eldritch.ancientone.AncientOne;
import com.eldritch.ability.rule.AbilityRuleService;
import com.eldritch.ancientone.AncientOneService;
import com.eldritch.game.*;
import com.eldritch.investigator.InvestigatorService;
import com.eldritch.investigator.InvestigatorTemplate;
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
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

public class EhLogic {

    private static final Logger logger = LogManager.getLogger(EhLogic.class);
    private static final int NEXT_CYCLE_DELAY_MS = 250;
    private static final int ACTIONS_PER_TURN = 2;
    private static final int MYSTERIES_TO_WIN = 3;
    private static final int MYSTERY_CLUES_TO_SOLVE = 2;
    private static final int MYTHOS_GATE_OPEN_COUNT = 1;
    private static final int MYTHOS_CLUE_SPAWN_COUNT = 1;
    private static final int MYTHOS_MONSTER_SURGE_COUNT = 1;
    private static final int RESERVE_ASSET_COUNT = 4;
    private static final int MYTHOS_STAGE_1_GREEN = 1;
    private static final int MYTHOS_STAGE_1_YELLOW = 2;
    private static final int MYTHOS_STAGE_1_BLUE = 1;
    private static final int MYTHOS_STAGE_2_GREEN = 2;
    private static final int MYTHOS_STAGE_2_YELLOW = 3;
    private static final int MYTHOS_STAGE_2_BLUE = 1;
    private static final int MYTHOS_STAGE_3_GREEN = 2;
    private static final int MYTHOS_STAGE_3_YELLOW = 4;
    private static final int MYTHOS_STAGE_3_BLUE = 0;
    private static final List<String> OMEN_TRACK = List.of("SUN", "MOON", "RUNE");
    private static final List<String> EXPEDITION_LOCATIONS = List.of("antarctica", "amazon", "pyramids", "himalayas", "tunguska", "africa");
    private static final Pattern STARTING_ITEMS_OR_SPLIT = Pattern.compile("\\|\\||\\|");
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
    /** Optional skill-check service for test-based actions (research, encounters). */
    private SkillCheckService skillCheckService;
    /** Tracks manual special actions spent in each round: round -> investigator ids. */
    private final Map<Integer, Set<String>> usedSpecialActionsByRound = new HashMap<>();
    /** How many actions the currently active investigator already spent this turn. */
    private int currentTurnActionsTaken;
    /** Which actions were used during current investigator turn (no duplicates allowed). */
    private final Set<String> currentTurnUsedActions = new HashSet<>();
    /** During pending move: how many legs already moved in this action chain. */
    private int pendingMoveLegs;
    /** Runtime mythos deck for minimal headless progression. */
    private final Queue<Mythos> mythosDeck = new LinkedList<>();
    /** Runtime mystery queue for active objective progression. */
    private final Queue<Mystery> mysteryDeck = new LinkedList<>();
    /** Immutable startup choices supplied by lobby/server before game start. */
    private GameStartConfig gameStartConfig;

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
        validateStartConfigAndAgents();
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
        state.setAncientOneId(null);
        state.setDoom(0);
        state.setMaxDoom(0);
        state.setMythosDeckRemaining(0);
        state.setMysteriesSolved(0);
        state.setMysteriesToWin(MYSTERIES_TO_WIN);
        state.setGameResult(null);
        state.setCurrentOmen(OMEN_TRACK.get(0));
        state.setLastMythosCardId(null);
        state.setActiveMysteryId(null);
        state.setActiveMysteryProgress(0);
        state.setActiveMysteryGoal(MYSTERY_CLUES_TO_SOLVE);
        state.setReserveAssetIds(new ArrayList<>());
        state.setCurrentExpeditionLocation(null);
        state.setMysteryTokenLocations(new ArrayList<>());
        state.setElderTokensOnCurrentMystery(0);

        this.depo = new Depo(
                portalService.getPortals(),
                clueService.getClues(),
                assetService.getAssets(),
                spellService.getSpells()
        );

        for (EhAgent agent : agents) {
            addInvestigator(agent.getInvestigatorId());
        }
        initializeStartingPossessions();

        initializeAncientOneAndMythosDeck();
        initializeMysteryDeck();
        initializeBoardSetup();
        initializeAssetReserve();
        initializeCurrentExpedition();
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
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("actionOptions", actionOptions.stream().map(ActionOption::toMap).toList());
        ctx.put("remainingActions", ACTIONS_PER_TURN - currentTurnActionsTaken);
        ctx.put("currentLocation", current.getLocation());
        ctx.put("visibleClueLocations", visibleClueLocations());
        ctx.put("activeMysteryId", state.getActiveMysteryId());
        ctx.put("activeMysteryProgress", state.getActiveMysteryProgress());
        ctx.put("activeMysteryGoal", state.getActiveMysteryGoal());
        Interraction interraction = new Interraction(
                "interaction.action.title",
                "interaction.action.choose",
                actionOptions.stream().filter(ActionOption::isEnabled).map(ActionOption::getId).toList(),
                ctx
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
        List<ActionOption> options = actionAvailabilityService.buildOptions(
                current,
                adjacentCount,
                hasSpecial,
                specialUsed,
                canRest,
                canPrepare,
                remaining,
                new ArrayList<>(currentTurnUsedActions));
        return options;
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

        int initialPortals = initialPortalCountForPlayers(agents.size());
        int initialClues = initialClueCountForPlayers(agents.size());
        for (int i = 0; i < initialPortals; i++) {
            Portal portal = depo.acquirePortal();
            if (portal != null) {
                portals.add(portal);
            }
        }

        for (int i = 0; i < initialClues; i++) {
            Clue clue = depo.acquireClue();
            if (clue != null) {
                clues.add(clue);
            }
        }

        state.setVisiblePortals(portals);
        state.setVisibleClues(clues);
        logger.info("Initial board setup complete: portals={}, clues={}", portals.size(), clues.size());
    }

    private void initializeAssetReserve() {
        List<String> reserve = new ArrayList<>();
        for (int i = 0; i < RESERVE_ASSET_COUNT; i++) {
            Asset asset = depo.acquireAsset();
            if (asset != null && asset.getId() != null && !asset.getId().isBlank()) {
                reserve.add(asset.getId());
            }
        }
        state.setReserveAssetIds(reserve);
    }

    private void initializeCurrentExpedition() {
        List<String> candidates = new ArrayList<>();
        for (String locationId : EXPEDITION_LOCATIONS) {
            if (locationService.findById(locationId).isPresent()) {
                candidates.add(locationId);
            }
        }
        if (candidates.isEmpty()) {
            state.setCurrentExpeditionLocation("location01");
            return;
        }
        Collections.shuffle(candidates);
        state.setCurrentExpeditionLocation(candidates.get(0));
    }

    private void initializeStartingPossessions() {
        for (EhAgent agent : agents) {
            agent.getClues().clear();
            agent.getAssets().clear();
            agent.getSpells().clear();
            String investigatorId = resolveInvestigatorKey(agent);
            InvestigatorTemplate template = investigatorService.getInvestigators().stream()
                    .filter(t -> investigatorId.equals(t.getId()))
                    .findFirst()
                    .orElse(null);
            if (template == null) {
                continue;
            }
            agent.getClues().addAll(parseStartingItemIds(template.getClues()));
            agent.getAssets().addAll(parseStartingItemIds(template.getAssets()));
            agent.getSpells().addAll(parseStartingItemIds(template.getSpells()));
        }
    }

    private List<String> parseStartingItemIds(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        String[] andGroups = raw.split(",");
        for (String andGroup : andGroups) {
            if (andGroup == null || andGroup.isBlank()) {
                continue;
            }
            List<String> alternatives = new ArrayList<>();
            String[] orOptions = STARTING_ITEMS_OR_SPLIT.split(andGroup);
            for (String option : orOptions) {
                if (option == null) {
                    continue;
                }
                String id = option.trim();
                if (!id.isBlank()) {
                    alternatives.add(id);
                }
            }
            if (alternatives.isEmpty()) {
                continue;
            }
            Collections.shuffle(alternatives);
            out.add(alternatives.get(0));
        }
        return out;
    }

    private void advanceTurn() {
        currentAgentIndex++;
        currentTurnActionsTaken = 0;
        currentTurnUsedActions.clear();
        if (currentAgentIndex >= agents.size()) {
            currentAgentIndex = 0;
            resolveMythosPhase();
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            state.setRoundNumber(state.getRoundNumber() + 1);
            usedSpecialActionsByRound.keySet().removeIf(r -> r < state.getRoundNumber() - 1);
        }
    }

    private void initializeAncientOneAndMythosDeck() {
        List<AncientOne> ancientOnes = ancientOneService.getAncientOnes();
        AncientOne selected = resolveSelectedAncientOne(ancientOnes);
        if (selected != null) {
            state.setAncientOneId(selected.getId());
            state.setMaxDoom(Math.max(1, selected.getDoom()));
        } else {
            state.setAncientOneId("unknown");
            state.setMaxDoom(15);
        }

        mythosDeck.clear();
        List<Mythos> yellow = new ArrayList<>(mythosService.getYellowMythos());
        List<Mythos> green = new ArrayList<>(mythosService.getGreenMythos());
        List<Mythos> blue = new ArrayList<>(mythosService.getBlueMythos());
        Collections.shuffle(yellow);
        Collections.shuffle(green);
        Collections.shuffle(blue);
        List<Mythos> stage1 = buildMythosStage(yellow, green, blue, MYTHOS_STAGE_1_GREEN, MYTHOS_STAGE_1_YELLOW, MYTHOS_STAGE_1_BLUE);
        List<Mythos> stage2 = buildMythosStage(yellow, green, blue, MYTHOS_STAGE_2_GREEN, MYTHOS_STAGE_2_YELLOW, MYTHOS_STAGE_2_BLUE);
        List<Mythos> stage3 = buildMythosStage(yellow, green, blue, MYTHOS_STAGE_3_GREEN, MYTHOS_STAGE_3_YELLOW, MYTHOS_STAGE_3_BLUE);
        mythosDeck.addAll(stage1);
        mythosDeck.addAll(stage2);
        mythosDeck.addAll(stage3);
        state.setMythosDeckRemaining(mythosDeck.size());
    }

    private List<Mythos> buildMythosStage(List<Mythos> yellow,
                                          List<Mythos> green,
                                          List<Mythos> blue,
                                          int needGreen,
                                          int needYellow,
                                          int needBlue) {
        List<Mythos> stage = new ArrayList<>();
        drawMythosCards(green, needGreen, stage);
        drawMythosCards(yellow, needYellow, stage);
        drawMythosCards(blue, needBlue, stage);
        Collections.shuffle(stage);
        return stage;
    }

    private void drawMythosCards(List<Mythos> source, int count, List<Mythos> target) {
        for (int i = 0; i < Math.max(0, count) && !source.isEmpty(); i++) {
            target.add(source.remove(0));
        }
    }

    private void resolveMythosPhase() {
        Mythos mythos = mythosDeck.poll();
        state.setMythosDeckRemaining(mythosDeck.size());
        if (mythos == null) {
            finishGame("defeat", "Mythos deck is empty. Investigators lose.");
            return;
        }
        state.setLastMythosCardId(mythos.getId());
        List<String> applied = executeMythosPrimaryActions(mythos);
        state.setLastPrompt("Mythos " + mythos.getId() + " resolved. actions=" + applied
                + ", doom=" + state.getDoom() + "/" + state.getMaxDoom()
                + ", omen=" + state.getCurrentOmen() + ".");
        state.setLastSelectedAction("MYTHOS:" + mythos.getId());

        if (state.getDoom() >= state.getMaxDoom()) {
            finishGame("defeat", "Doom reached " + state.getDoom() + "/" + state.getMaxDoom() + ". Investigators lose.");
            return;
        }
    }

    private List<String> executeMythosPrimaryActions(Mythos mythos) {
        List<String> applied = new ArrayList<>();
        if (mythos == null || mythos.getActions() == null || mythos.getActions().isEmpty()) {
            applyAdvanceOmenAndDoom();
            applied.add("advance_omen");
            return applied;
        }
        for (String action : mythos.getActions()) {
            if (action == null || action.isBlank()) {
                continue;
            }
            String normalized = action.trim().toLowerCase(Locale.ROOT);
            if (normalized.equals("advance_omen") || normalized.equals("anvance_omen")) {
                applyAdvanceOmenAndDoom();
                applied.add("advance_omen");
                continue;
            }
            if (normalized.equals("open_gates")) {
                openGatesFromMythos(MYTHOS_GATE_OPEN_COUNT);
                applied.add("open_gates");
                continue;
            }
            if (normalized.equals("spawn_clues")) {
                spawnCluesFromMythos(MYTHOS_CLUE_SPAWN_COUNT);
                applied.add("spawn_clues");
                continue;
            }
            if (normalized.equals("spawn_monsters")) {
                // Minimal approximation of surge: one spawn batch for matching omen gates.
                spawnMonsterSurgeByOmen(MYTHOS_MONSTER_SURGE_COUNT);
                applied.add("spawn_monsters");
                continue;
            }
            if (normalized.equals("play_reckoning")) {
                // Reckoning order is implemented later; for now mark as applied.
                applied.add("play_reckoning");
                continue;
            }
            applied.add("unsupported:" + normalized);
        }
        return applied;
    }

    private void applyAdvanceOmenAndDoom() {
        rotateOmen();
        int matchingGates = countPortalsMatchingCurrentOmen();
        state.setDoom(state.getDoom() + matchingGates);
    }

    private void openGatesFromMythos(int count) {
        for (int i = 0; i < Math.max(0, count); i++) {
            boolean opened = openOneGateFromStack();
            if (!opened) {
                state.setDoom(state.getDoom() + 1);
            }
        }
    }

    private boolean openOneGateFromStack() {
        Portal next = depo.acquirePortal();
        if (next == null) {
            return false;
        }
        boolean alreadyVisible = state.getVisiblePortals().stream()
                .anyMatch(p -> p.getCityId() != null && p.getCityId().equals(next.getCityId()));
        if (alreadyVisible) {
            depo.returnPortal(next);
            return false;
        }
        state.getVisiblePortals().add(next);
        return true;
    }

    private void spawnCluesFromMythos(int count) {
        for (int i = 0; i < Math.max(0, count); i++) {
            spawnOneClueToken();
        }
    }

    private void spawnOneClueToken() {
        Clue next = depo.acquireClue();
        if (next == null) {
            return;
        }
        boolean alreadyVisible = state.getVisibleClues().stream()
                .anyMatch(c -> c.getId() != null && c.getId().equals(next.getId()));
        if (alreadyVisible) {
            depo.returnClue(next);
            return;
        }
        state.getVisibleClues().add(next);
    }

    private void spawnMonsterSurgeByOmen(int perGateCount) {
        int gates = countPortalsMatchingCurrentOmen();
        int spawns = gates * Math.max(0, perGateCount);
        if (spawns <= 0) {
            openGatesFromMythos(1);
        }
    }

    private void finishGame(String result, String prompt) {
        state.setGameResult(result);
        state.setLastPrompt(prompt);
        state.setStatus(EhStatus.FINISHED);
    }

    private void rotateOmen() {
        String current = state.getCurrentOmen();
        int idx = OMEN_TRACK.indexOf(current);
        if (idx < 0) {
            state.setCurrentOmen(OMEN_TRACK.get(0));
            return;
        }
        state.setCurrentOmen(OMEN_TRACK.get((idx + 1) % OMEN_TRACK.size()));
    }

    private int countPortalsMatchingCurrentOmen() {
        String omen = state.getCurrentOmen();
        int count = 0;
        for (Portal portal : state.getVisiblePortals()) {
            String symbol = portalSymbolForCity(portal.getCityId());
            if (symbol.equals(omen)) {
                count++;
            }
        }
        return count;
    }

    private int initialPortalCountForPlayers(int players) {
        return 1;
    }

    private int initialClueCountForPlayers(int players) {
        if (players <= 2) {
            return 1;
        }
        if (players <= 4) {
            return 2;
        }
        return 3;
    }

    private String portalSymbolForCity(String cityId) {
        if (cityId == null) {
            return "SUN";
        }
        String c = cityId.trim().toLowerCase(Locale.ROOT);
        return switch (c) {
            case "rome", "shanghai", "buenosaires" -> "SUN";
            case "london", "arkham", "tokyo" -> "MOON";
            case "sydney", "sanfrancisco", "istanbul" -> "RUNE";
            default -> "SUN";
        };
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

    public void setSkillCheckService(SkillCheckService skillCheckService) {
        this.skillCheckService = skillCheckService;
    }

    public void setGameStartConfig(GameStartConfig gameStartConfig) {
        this.gameStartConfig = gameStartConfig;
    }

    private void validateStartConfigAndAgents() {
        if (agents == null || agents.isEmpty()) {
            throw new IllegalStateException("Cannot start game without agents");
        }
        List<InvestigatorTemplate> templates = investigatorService.getInvestigators();
        Set<String> knownInvestigatorIds = new java.util.HashSet<>();
        for (InvestigatorTemplate template : templates) {
            knownInvestigatorIds.add(template.getId());
        }
        Set<String> selected = new java.util.HashSet<>();
        boolean allowDuplicate = gameStartConfig != null && gameStartConfig.isAllowDuplicateInvestigators();
        for (EhAgent agent : agents) {
            String investigatorId = agent.getInvestigatorId();
            if (investigatorId == null || investigatorId.isBlank()) {
                throw new IllegalStateException("Agent " + agent.getId() + " has no selected investigator");
            }
            if (!knownInvestigatorIds.contains(investigatorId)) {
                throw new IllegalStateException("Unknown investigator id: " + investigatorId);
            }
            if (!allowDuplicate && !selected.add(investigatorId)) {
                throw new IllegalStateException("Duplicate investigator selected: " + investigatorId);
            }
        }

        if (gameStartConfig != null && gameStartConfig.getAncientId() != null && !gameStartConfig.getAncientId().isBlank()) {
            boolean exists = ancientOneService.getAncientOnes().stream()
                    .anyMatch(a -> Objects.equals(a.getId(), gameStartConfig.getAncientId()));
            if (!exists) {
                throw new IllegalStateException("Unknown ancient id: " + gameStartConfig.getAncientId());
            }
        }
    }

    private AncientOne resolveSelectedAncientOne(List<AncientOne> ancientOnes) {
        if (ancientOnes == null || ancientOnes.isEmpty()) {
            return null;
        }
        String configured = gameStartConfig != null ? gameStartConfig.getAncientId() : null;
        if (configured == null || configured.isBlank()) {
            return ancientOnes.get(0);
        }
        for (AncientOne ancient : ancientOnes) {
            if (configured.equals(ancient.getId())) {
                return ancient;
            }
        }
        return null;
    }

    private void completeAction(EhAgent agent, String actionKey, String prompt) {
        currentTurnActionsTaken++;
        currentTurnUsedActions.add(actionKey);
        state.setLastSelectedAction(actionKey);
        state.setLastPrompt(prompt);
        logger.debug("Agent {} selected action {}", agent.getId(), actionKey);
        if (currentTurnActionsTaken >= ACTIONS_PER_TURN) {
            resolveContactPhaseForAgent(agent);
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceTurn();
        }
    }

    private void resolveContactPhaseForAgent(EhAgent agent) {
        if (hasMonstersAtLocation(agent.getLocation())) {
            state.setLastPrompt("Contact phase: combat is required (combat pipeline pending).");
            return;
        }
        if (hasVisibleClueAtLocation(agent.getLocation())) {
            applyResearchClue(agent);
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            return;
        }
        state.setLastPrompt("Contact phase: no available contacts.");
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

    private boolean hasVisibleClueAtLocation(String locationId) {
        if (locationId == null || locationId.isBlank()) {
            return false;
        }
        String normalized = locationService.resolveBoardLocationId(locationId);
        for (Clue clue : state.getVisibleClues()) {
            String clueCity = locationService.resolveBoardLocationId(clue.getCityId());
            if (normalized.equals(clueCity)) {
                return true;
            }
        }
        return false;
    }

    private List<String> visibleClueLocations() {
        return state.getVisibleClues().stream()
                .map(Clue::getCityId)
                .map(locationService::resolveBoardLocationId)
                .filter(s -> s != null && !s.isBlank())
                .distinct()
                .sorted()
                .toList();
    }

    private boolean applyResearchClue(EhAgent agent) {
        String locationId = locationService.resolveBoardLocationId(agent.getLocation());
        if (locationId == null) {
            state.setLastPrompt("Cannot research clue: unknown location.");
            return false;
        }
        Clue found = null;
        for (Clue clue : state.getVisibleClues()) {
            String clueCity = locationService.resolveBoardLocationId(clue.getCityId());
            if (locationId.equals(clueCity)) {
                found = clue;
                break;
            }
        }
        if (found == null) {
            state.setLastPrompt("No clue token to research at this location.");
            return false;
        }

        int dicePool = Math.max(1, resolveObservationFor(agent));
        SkillCheckService.SkillCheckResult check;
        if (skillCheckService != null) {
            check = skillCheckService.rollWithRuntime(
                    resolveInvestigatorKey(agent),
                    "observation",
                    dicePool,
                    List.of(),
                    abilityRuntime,
                    new java.security.SecureRandom()
            );
        } else {
            check = new SkillCheckService().roll(dicePool);
        }
        if (!check.isSuccess()) {
            state.setLastPrompt("Research failed at " + locationId + " (rolls=" + check.rolls() + ").");
            return true;
        }

        state.getVisibleClues().remove(found);
        progressCurrentMystery();
        state.setLastPrompt("Research success at " + locationId
                + " (rolls=" + check.rolls() + ", successes=" + check.successes() + ").");
        return true;
    }

    private int resolveObservationFor(EhAgent agent) {
        String investigatorId = resolveInvestigatorKey(agent);
        for (InvestigatorTemplate template : investigatorService.getInvestigators()) {
            if (investigatorId.equals(template.getId())) {
                return template.getObservation();
            }
        }
        return 1;
    }

    private void initializeMysteryDeck() {
        mysteryDeck.clear();
        List<Mystery> mysteries = new ArrayList<>(mysteryService.getMysteriesForAncientOne(state.getAncientOneId()));
        if (mysteries.isEmpty()) {
            mysteries = new ArrayList<>(mysteryService.getMysteries());
        }
        Collections.shuffle(mysteries);
        mysteryDeck.addAll(mysteries);
        activateNextMystery();
        applyCurrentMysteryOnPlay();
    }

    private void progressCurrentMystery() {
        if (state.getActiveMysteryId() == null) {
            activateNextMystery();
            if (state.getActiveMysteryId() == null) {
                return;
            }
        }
        state.setActiveMysteryProgress(state.getActiveMysteryProgress() + 1);
        if (state.getActiveMysteryProgress() < state.getActiveMysteryGoal()) {
            return;
        }
        state.setMysteriesSolved(state.getMysteriesSolved() + 1);
        if (state.getMysteriesSolved() >= state.getMysteriesToWin()) {
            finishGame("victory", "Investigators solved " + state.getMysteriesSolved() + " mysteries and win.");
            return;
        }
        activateNextMystery();
    }

    private void activateNextMystery() {
        Mystery next = mysteryDeck.poll();
        if (next == null) {
            state.setActiveMysteryId(null);
            state.setActiveMysteryProgress(0);
            return;
        }
        state.setActiveMysteryId(next.getId());
        state.setActiveMysteryProgress(0);
        state.setActiveMysteryGoal(MYSTERY_CLUES_TO_SOLVE);
        state.setMysteryTokenLocations(new ArrayList<>());
        state.setElderTokensOnCurrentMystery(0);
    }

    private void applyCurrentMysteryOnPlay() {
        if (state.getActiveMysteryId() == null || state.getActiveMysteryId().isBlank()) {
            return;
        }
        Mystery current = mysteryService.getMysteries().stream()
                .filter(m -> state.getActiveMysteryId().equals(m.getId()))
                .findFirst()
                .orElse(null);
        if (current == null) {
            return;
        }
        String onPlay = current.getOnPlay();
        if (onPlay == null || onPlay.isBlank()) {
            return;
        }
        String normalized = onPlay.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("spawn_mystery_token:")) {
            String location = onPlay.substring("spawn_mystery_token:".length()).trim();
            if (!location.isBlank()) {
                state.setMysteryTokenLocations(new ArrayList<>(List.of(locationService.resolveBoardLocationId(location))));
            }
            return;
        }
        if (normalized.startsWith("spawn_elder_tokens_random:")) {
            int amount = Math.max(1, agents.size() / 2);
            state.setElderTokensOnCurrentMystery(amount);
            return;
        }
        if (normalized.startsWith("spawn_elder_token:")) {
            String raw = onPlay.substring("spawn_elder_token:".length());
            List<String> locations = new ArrayList<>();
            for (String token : raw.split(",")) {
                String location = locationService.resolveBoardLocationId(token.trim());
                if (location != null && !location.isBlank()) {
                    locations.add(location);
                }
            }
            state.setMysteryTokenLocations(locations);
            return;
        }
        if (normalized.contains("move_clues_to_closest_sea")) {
            relocateVisibleCluesToType("sea");
            return;
        }
        if (normalized.contains("move_clues_to_closest_wild")) {
            relocateVisibleCluesToType("wild");
        }
    }

    private void relocateVisibleCluesToType(String spaceType) {
        if (spaceType == null || spaceType.isBlank() || state.getVisibleClues().isEmpty()) {
            return;
        }
        List<Location> targets = locationService.getLocations().stream()
                .filter(l -> l.getSpace() != null && spaceType.equalsIgnoreCase(l.getSpace()))
                .toList();
        if (targets.isEmpty()) {
            return;
        }
        for (int i = 0; i < state.getVisibleClues().size(); i++) {
            Location target = targets.get(i % targets.size());
            state.getVisibleClues().get(i).setCityId(target.getId());
        }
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
