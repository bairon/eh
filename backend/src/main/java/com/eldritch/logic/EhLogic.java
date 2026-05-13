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
import com.eldritch.logic.player.GamePlayer;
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
import java.util.Optional;
import java.util.Queue;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import java.util.regex.Pattern;

/**
 * Round structure follows {@code Spec/0_EH_rules.txt} (стр. ~551–572, ~577–594, ~745+):
 * <ol>
 *   <li>Фаза действий — ведущий первым, затем по часовой стрелке; до двух действий; каждое действие не более раза за раунд.</li>
 *   <li>Фаза контактов — каждый один контакт, ведущий первым, затем по часовой стрелке.</li>
 *   <li>Фаза Мифа — одна карта; передача жетона ведущего после мифа — пока не реализована.</li>
 * </ol>
 * Список {@code agents} должен идти в порядке мест за столом по часовой стрелке, начиная с места ведущего.
 */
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
    /** Contact with location (city / wilderness deck) — deck not simulated yet. */
    public static final String CONTACT_LOCATION = "CONTACT_LOCATION";
    /** Contact phase: research a clue token on this space (observation check). */
    public static final String CONTACT_RESEARCH_CLUE = "CONTACT_RESEARCH_CLUE";
    /** Optional offer: take Dark Pact to gain artifact T'tka Halot (artifact01). */
    public static final String SEARCH_CONTACT_ACCEPT_DARK_PACT_TTKA = "SEARCH_CONTACT_ACCEPT_DARK_PACT_TTKA";
    public static final String SEARCH_CONTACT_DECLINE_DARK_PACT_OFFER = "SEARCH_CONTACT_DECLINE_DARK_PACT_OFFER";
    /** Placeholder until mandatory monster contacts are wired. */
    public static final String CONTACT_COMBAT_PENDING = "CONTACT_COMBAT_PENDING";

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
    private final List<? extends GamePlayer> agents;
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
    /** Optional search (clue) contact deck draw; null in minimal tests. */
    private SearchContactService searchContactService;
    /** Optional JSON rules for drawn search contacts; null in minimal tests. */
    private SearchContactRuleService searchContactRuleService;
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
    private enum RoundPart {
        /** Each investigator takes two actions in order (lead first). */
        ACTIONS,
        /** After all actions: each investigator resolves one encounter, lead first (EH rules). */
        ENCOUNTERS
    }

    private RoundPart roundPart = RoundPart.ACTIONS;
    /** Index 0 = lead investigator's encounter; then turn order. */
    private int encounterStepIndex;
    /**
     * When non-null: this investigator must pick an optional search-contact outcome before the encounter step ends.
     */
    private PendingSearchOffer pendingSearchOffer;

    private record PendingSearchOffer(String agentId, String locationId, String clueId, String optionalOfferRaw) {}

    public EhLogic(
            EhServer server,
            EhState state,
            List<? extends GamePlayer> agents,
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
        this.pendingSearchOffer = null;
        if (state.getInvestigators() == null) {
            state.setInvestigators(new ArrayList<>());
        } else {
            state.getInvestigators().clear();
        }
        this.currentAgentIndex = leadInvestigatorIndex();
        this.currentTurnActionsTaken = 0;
        this.currentTurnUsedActions.clear();
        this.roundPart = RoundPart.ACTIONS;
        this.encounterStepIndex = 0;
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
        state.setElderSignTokensOnOmen(0);
        state.setSolvedMysteryIds(new ArrayList<>());
        state.setLastSearchContactDeck(null);
        state.setLastSearchContactId(null);
        state.setLastSearchContactAssetPath(null);

        this.depo = new Depo(
                portalService.getPortals(),
                clueService.getClues(),
                assetService.getAssets(),
                spellService.getSpells()
        );

        for (GamePlayer agent : agents) {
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
            GamePlayer moving = findAgentById(pendingMoveAgentId);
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

        if (roundPart == RoundPart.ENCOUNTERS) {
            return buildContactPhaseDecision(encounterActivePlayer());
        }

        GamePlayer current = getCurrentActionPlayer();
        List<ActionOption> actionOptions = buildActionOptionObjects(current);
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("actionOptions", actionOptions.stream().map(ActionOption::toMap).toList());
        ctx.put("phase", "action");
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
        GamePlayer agent = findAgentById(agentId);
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
            } else if (roundPart == RoundPart.ENCOUNTERS) {
                if (encounterActivePlayer().getId().equals(agent.getId())) {
                    if (pendingSearchOffer != null && pendingSearchOffer.agentId().equals(agent.getId())) {
                        pendingSearchOffer = null;
                        state.setLastPrompt("interaction.searchContact.timeoutDeclined");
                    } else {
                        state.setLastPrompt("interaction.contact.timeout");
                    }
                    advanceEncounterQueue();
                }
            } else {
                skipCurrentInvestigatorTurnOnTimeout();
            }
            return;
        }

        if (roundPart == RoundPart.ENCOUNTERS) {
            GamePlayer expected = encounterActivePlayer();
            if (!expected.getId().equals(agentId)) {
                logger.warn("Ignoring encounter answer from non-active agent");
                return;
            }
            handleContactPhaseChoice(agent, action.trim());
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
            if (!getCurrentActionPlayer().getId().equals(agentId)) {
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
            if (!getCurrentActionPlayer().getId().equals(agentId)) {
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

    private void emitActionStarted(GamePlayer agent, String action) {
        if (combatResolver == null) {
            return;
        }
        try {
            combatResolver.resolveActionStarted(resolveInvestigatorKey(agent), action);
        } catch (RuntimeException e) {
            logger.warn("ability runtime emit action.started failed: {}", e.toString());
        }
    }

    private void emitActionCompleted(GamePlayer agent, String action) {
        if (combatResolver == null) {
            return;
        }
        try {
            combatResolver.resolveActionCompleted(resolveInvestigatorKey(agent), action);
        } catch (RuntimeException e) {
            logger.warn("ability runtime emit action.completed failed: {}", e.toString());
        }
    }

    private static String resolveInvestigatorKey(GamePlayer agent) {
        if (agent.getInvestigatorId() != null && !agent.getInvestigatorId().isBlank()) {
            return agent.getInvestigatorId();
        }
        return agent.getId();
    }

    private List<ActionOption> buildActionOptionObjects(GamePlayer current) {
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

    private List<ActionOption> buildActionOptionsFallback(GamePlayer current) {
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

    private boolean hasAvailableSpecialAction(GamePlayer agent) {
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

    private AbilityRule getManualSpecialRuleForAgent(GamePlayer agent) {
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

    private boolean executeSpecialAction(GamePlayer agent) {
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

    private List<String> buildMoveDestinationOptions(GamePlayer agent) {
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

    private boolean isValidMoveDestination(GamePlayer agent, String targetRaw) {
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

    private GamePlayer getCurrentActionPlayer() {
        int n = agents.size();
        if (n == 0) {
            throw new IllegalStateException("No agents");
        }
        return agents.get(Math.floorMod(currentAgentIndex, n));
    }

    private GamePlayer findAgentById(String agentId) {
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
        for (GamePlayer agent : agents) {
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

    private int leadInvestigatorIndex() {
        for (int i = 0; i < agents.size(); i++) {
            if (agents.get(i).isMaster()) {
                return i;
            }
        }
        return 0;
    }

    /**
     * Seat index of the last investigator in the action phase this round (clockwise from lead),
     * per rules: lead first, then player to the left (clockwise); see {@code Spec/0_EH_rules.txt} (~стр. 592–594).
     */
    private int actionPhaseLastSeatIndex() {
        int n = agents.size();
        if (n == 0) {
            return 0;
        }
        return (leadInvestigatorIndex() + n - 1) % n;
    }

    /** Investigator whose encounter is being resolved (lead first, then turn order). */
    private GamePlayer encounterActivePlayer() {
        int idx = (leadInvestigatorIndex() + encounterStepIndex) % agents.size();
        return agents.get(idx);
    }

    private void beginEncounterPhaseAfterActions() {
        roundPart = RoundPart.ENCOUNTERS;
        encounterStepIndex = 0;
        currentTurnActionsTaken = 0;
        currentTurnUsedActions.clear();
        state.setLastPrompt("interaction.encounter.phaseStarted");
    }

    /** Action-phase timeout: forfeit remainder of this investigator's actions and advance. */
    private void skipCurrentInvestigatorTurnOnTimeout() {
        currentTurnActionsTaken = 0;
        currentTurnUsedActions.clear();
        int n = agents.size();
        if (n == 0) {
            return;
        }
        if (currentAgentIndex == actionPhaseLastSeatIndex()) {
            beginEncounterPhaseAfterActions();
        } else {
            currentAgentIndex = (currentAgentIndex + 1) % n;
        }
    }

    /** After one investigator's encounter is fully resolved, go to next or mythos. */
    private void advanceEncounterQueue() {
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }
        encounterStepIndex++;
        if (encounterStepIndex >= agents.size()) {
            encounterStepIndex = 0;
            roundPart = RoundPart.ACTIONS;
            currentAgentIndex = leadInvestigatorIndex();
            currentTurnActionsTaken = 0;
            currentTurnUsedActions.clear();
            String promptAfterEncounters = state.getLastPrompt();
            resolveMythosPhase(promptAfterEncounters);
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

    /**
     * @param promptAfterEncounters last user-visible outcome from the encounter step just finished (contact, etc.);
     *                                prepended to the mythos summary in {@link EhState#setLastPrompt} so headless logs
     *                                show both the encounter outcome and the myth in one step.
     */
    private void resolveMythosPhase(String promptAfterEncounters) {
        Mythos mythos = mythosDeck.poll();
        state.setMythosDeckRemaining(mythosDeck.size());
        if (mythos == null) {
            finishGame("defeat", "Mythos deck is empty. Investigators lose.");
            return;
        }
        state.setLastMythosCardId(mythos.getId());
        List<String> applied = executeMythosPrimaryActions(mythos);
        String mythosLine = "Mythos " + mythos.getId() + " resolved. actions=" + applied
                + ", doom=" + state.getDoom() + "/" + state.getMaxDoom()
                + ", omen=" + state.getCurrentOmen() + ".";
        if (promptAfterEncounters != null && !promptAfterEncounters.isBlank()) {
            state.setLastPrompt(promptAfterEncounters + " → " + mythosLine);
        } else {
            state.setLastPrompt(mythosLine);
        }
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

    private boolean applyAction(GamePlayer agent, String action) {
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

    public void setSearchContactService(SearchContactService searchContactService) {
        this.searchContactService = searchContactService;
    }

    public void setSearchContactRuleService(SearchContactRuleService searchContactRuleService) {
        this.searchContactRuleService = searchContactRuleService;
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
        for (GamePlayer agent : agents) {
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

    private void completeAction(GamePlayer agent, String actionKey, String prompt) {
        currentTurnActionsTaken++;
        currentTurnUsedActions.add(actionKey);
        state.setLastSelectedAction(actionKey);
        state.setLastPrompt(prompt);
        logger.debug("Agent {} selected action {}", agent.getId(), actionKey);
        if (currentTurnActionsTaken >= ACTIONS_PER_TURN) {
            int n = agents.size();
            if (n > 0 && currentAgentIndex != actionPhaseLastSeatIndex()) {
                currentAgentIndex = (currentAgentIndex + 1) % n;
                currentTurnActionsTaken = 0;
                currentTurnUsedActions.clear();
            } else {
                currentTurnActionsTaken = 0;
                currentTurnUsedActions.clear();
                beginEncounterPhaseAfterActions();
            }
            return;
        }
    }

    private EhDecision buildContactPhaseDecision(GamePlayer current) {
        if (pendingSearchOffer != null && pendingSearchOffer.agentId().equals(current.getId())) {
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "search_contact_optional");
            ctx.put("optionalOfferRaw", pendingSearchOffer.optionalOfferRaw());
            ctx.put("currentLocation", current.getLocation());
            Interraction interraction = new Interraction(
                    "interaction.searchContact.optional.title",
                    "interaction.searchContact.contact05_sea.darkPactPrompt",
                    List.of(SEARCH_CONTACT_ACCEPT_DARK_PACT_TTKA, SEARCH_CONTACT_DECLINE_DARK_PACT_OFFER),
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        String loc = current.getLocation();
        List<String> optionIds = new ArrayList<>();
        List<Map<String, Object>> contactMeta = new ArrayList<>();
        if (hasMonstersAtLocation(loc)) {
            optionIds.add(CONTACT_COMBAT_PENDING);
            contactMeta.add(contactOptionMeta(CONTACT_COMBAT_PENDING, "Resolve encounters (combat pipeline pending)"));
        } else {
            optionIds.add(CONTACT_LOCATION);
            contactMeta.add(contactOptionMeta(CONTACT_LOCATION, "Location encounter (city / wilderness deck — stub)"));
            if (hasVisibleClueAtLocation(loc)) {
                optionIds.add(CONTACT_RESEARCH_CLUE);
                contactMeta.add(contactOptionMeta(CONTACT_RESEARCH_CLUE, "Clue token — research (observation check)"));
            }
        }
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("phase", "encounter");
        ctx.put("contactOptions", contactMeta);
        ctx.put("currentLocation", loc);
        ctx.put("visibleClueLocations", visibleClueLocations());
        ctx.put("activeMysteryId", state.getActiveMysteryId());
        ctx.put("activeMysteryProgress", state.getActiveMysteryProgress());
        ctx.put("activeMysteryGoal", state.getActiveMysteryGoal());
        Interraction interraction = new Interraction(
                "interaction.contact.title",
                "interaction.contact.choose",
                optionIds,
                ctx);
        state.setActiveAgentId(current.getId());
        state.setLastPrompt(interraction.getPrompt());
        return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
    }

    private static Map<String, Object> contactOptionMeta(String id, String label) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", id);
        m.put("label", label);
        return m;
    }

    private void handleContactPhaseChoice(GamePlayer agent, String choice) {
        String loc = agent.getLocation();
        boolean monsters = hasMonstersAtLocation(loc);
        boolean clue = hasVisibleClueAtLocation(loc);

        if (pendingSearchOffer != null && pendingSearchOffer.agentId().equals(agent.getId())) {
            if (SEARCH_CONTACT_ACCEPT_DARK_PACT_TTKA.equals(choice)) {
                resolvePendingSearchOffer(agent, true);
            } else if (SEARCH_CONTACT_DECLINE_DARK_PACT_OFFER.equals(choice)) {
                resolvePendingSearchOffer(agent, false);
            } else {
                state.setLastPrompt("interaction.contact.invalidChoice");
                state.setLastSelectedAction("INVALID");
                return;
            }
            pendingSearchOffer = null;
            state.setLastSelectedAction(CONTACT_RESEARCH_CLUE);
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (monsters) {
            if (CONTACT_COMBAT_PENDING.equals(choice)) {
                state.setLastPrompt("Encounter: combat is required (full combat pipeline still pending).");
                state.setLastSelectedAction(CONTACT_COMBAT_PENDING);
                advanceEncounterQueue();
                return;
            }
            state.setLastPrompt("interaction.contact.invalidChoice");
            state.setLastSelectedAction("INVALID");
            return;
        }

        if (CONTACT_LOCATION.equals(choice)) {
            state.setLastPrompt("Encounter: location deck resolved (stub — no card drawn yet).");
            state.setLastSelectedAction(CONTACT_LOCATION);
            advanceEncounterQueue();
            return;
        }

        if (CONTACT_RESEARCH_CLUE.equals(choice)) {
            if (!clue) {
                state.setLastPrompt("No clue token to research here.");
                state.setLastSelectedAction("INVALID");
                return;
            }
            boolean advance = applyResearchClue(agent);
            state.setLastSelectedAction(CONTACT_RESEARCH_CLUE);
            if (!advance) {
                return;
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        state.setLastPrompt("interaction.contact.invalidChoice");
        state.setLastSelectedAction("INVALID");
    }

    private boolean isCityLocation(String locationId) {
        return locationService.findById(locationId).map(Location::isCity).orElse(false);
    }

    private boolean hasMonstersAtLocation(String locationId) {
        // Placeholder until monster board-state is wired: this hook keeps rule semantics in one place.
        return false;
    }

    private boolean applyRest(GamePlayer agent) {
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

    private boolean applyPrepareForTravel(GamePlayer agent) {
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

    /**
     * Folder under {@code static/assets/contact/search/} matching {@code ancient_ones.properties} order
     * ({@code ancientone1} → {@code 01}, …).
     */
    private String resolveResearchSearchDeckFolder() {
        String ancientId = state.getAncientOneId();
        if (ancientId == null || ancientId.isBlank()) {
            return "01";
        }
        List<AncientOne> ancients = ancientOneService.getAncientOnes();
        for (int i = 0; i < ancients.size(); i++) {
            if (ancientId.equals(ancients.get(i).getId())) {
                return String.format(Locale.US, "%02d", i + 1);
            }
        }
        return "01";
    }

    private boolean applyResearchClue(GamePlayer agent) {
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

        String deckFolder = resolveResearchSearchDeckFolder();
        java.security.SecureRandom contactRng = new java.security.SecureRandom();
        SearchContactService.SearchContactDraw searchDraw;
        if (searchContactService != null) {
            searchDraw = searchContactService.drawRandom(deckFolder, contactRng);
        } else {
            searchDraw = new SearchContactService.SearchContactDraw(
                    deckFolder,
                    "contact01",
                    SearchContactService.ASSET_PREFIX + deckFolder + "/contact01.png");
        }
        state.setLastSearchContactDeck(searchDraw.deckFolder());
        state.setLastSearchContactId(searchDraw.contactId());
        state.setLastSearchContactAssetPath(searchDraw.assetPath());
        String contactNote = " Search contact deck " + searchDraw.deckFolder()
                + ": " + searchDraw.contactId() + " (" + searchDraw.assetPath() + ").";

        Optional<Location> locEarly = locationService.findById(locationId);
        String terrainForRule = SearchContactRuleService.normalizeTerrainToken(
                locEarly.map(Location::getSpace).orElse(null));

        Optional<SearchContactDefinition> rule = searchContactRuleService != null
                ? searchContactRuleService.findRule(searchDraw.deckFolder(), searchDraw.contactId(), terrainForRule)
                : Optional.empty();
        if (rule.isEmpty()) {
            return applyResearchClueLegacy(agent, locationId, found, contactNote);
        }
        return applyResearchClueWithRule(agent, locationId, found, contactNote, rule.get());
    }

    private boolean applyResearchClueLegacy(GamePlayer agent, String locationId, Clue found, String contactNote) {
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
            state.setLastPrompt("Research failed at " + locationId + " (rolls=" + check.rolls() + ")." + contactNote);
            return true;
        }

        state.getVisibleClues().remove(found);
        progressCurrentMystery();
        state.setLastPrompt("Research success at " + locationId
                + " (rolls=" + check.rolls() + ", successes=" + check.successes() + ")." + contactNote);
        return true;
    }

    private boolean applyResearchClueWithRule(
            GamePlayer agent,
            String locationId,
            Clue found,
            String contactNote,
            SearchContactDefinition rule
    ) {
        Optional<Location> locOpt = locationService.findById(locationId);
        if (!locationMatchesContactSpace(locOpt.orElse(null), rule.getRequiredSpace())) {
            String here = locOpt.map(Location::getSpace).orElse("unknown");
            String reqBranch = normalizeContactSpace(rule.getRequiredSpace());
            logger.warn(
                    "Search contact space mismatch: boardLocation={} boardSpace={} requiredBranch={} deck={} card={}",
                    locationId,
                    normalizeContactSpace(here),
                    reqBranch.isEmpty() ? "any" : reqBranch,
                    state.getLastSearchContactDeck(),
                    state.getLastSearchContactId());
            state.setLastPrompt("Search contact cannot be resolved here (requires "
                    + normalizeContactSpace(rule.getRequiredSpace()) + " space; you are on " + here + ")." + contactNote
                    + investigatorCluesFootnote(agent));
            return true;
        }
        String preNotes =
                applySearchContactEffects(agent, found, rule.getPreRollEffects(), SearchContactEffectPhase.PRE_ROLL);
        if (!rule.getPreRollEffects().isEmpty()) {
            logSearchContactPreRoll(locationId, rule);
        }
        if (rule.hasOptionalOffer()) {
            String offer = rule.getOptionalOffer().trim();
            Optional<SearchContactOptionalOfferParser.ParsedAcquireOffer> parsed =
                    SearchContactOptionalOfferParser.parseAcquire(offer);
            if (parsed.isEmpty()) {
                logger.warn("Unknown search contact optionalOffer: {}", offer);
            } else {
                String cid = found.getId();
                if (cid == null || cid.isBlank()) {
                    state.setLastPrompt("Search contact optional offer: clue id missing." + preNotes + contactNote
                            + searchContactResolutionSuffix(agent, rule, null, null));
                    return true;
                }
                this.pendingSearchOffer = new PendingSearchOffer(agent.getId(), locationId, cid, offer);
                logger.info(
                        "Search contact optional offer pending: boardLocation={} {}",
                        locationId,
                        searchContactRuleKeyPrefix(rule));
                state.setLastPrompt(
                        "Дополнительно: можете согласиться на эффект из контакта или отказаться. "
                                + optionalAcquireSummaryRu(parsed.get())
                                + preNotes + contactNote
                                + searchContactResolutionSuffix(agent, rule, null, null));
                return false;
            }
        }
        if (rule.isSkipSkillCheck()) {
            String extra = applySearchContactEffects(
                    agent, found, rule.getOnSuccessEffects(), SearchContactEffectPhase.RESOLUTION_SUCCESS);
            logSearchContactResolution(locationId, rule, "onSuccess", rule.getOnSuccessEffects(), agent);
            state.setLastPrompt("Search contact resolved without a check at " + locationId + "." + preNotes + extra
                    + contactNote + searchContactResolutionSuffix(agent, rule, "onSuccess", rule.getOnSuccessEffects()));
            return true;
        }
        String skillKey = rule.getSkill() == null || rule.getSkill().isBlank()
                ? "observation"
                : rule.getSkill().trim().toLowerCase(Locale.ROOT);
        int dicePool = Math.max(1, resolveSkillDiceFor(agent, skillKey) + rule.getDiceBonus());
        SkillCheckService.SkillCheckResult check;
        if (skillCheckService != null) {
            check = skillCheckService.rollWithRuntime(
                    resolveInvestigatorKey(agent),
                    skillKey,
                    dicePool,
                    List.of(),
                    abilityRuntime,
                    new java.security.SecureRandom()
            );
        } else {
            check = new SkillCheckService().roll(dicePool);
        }
        int need = Math.max(1, rule.getSuccessesRequired());
        boolean success = check.successes() >= need;
        if (!success) {
            String extra = applySearchContactEffects(
                    agent, found, rule.getOnFailureEffects(), SearchContactEffectPhase.RESOLUTION_FAILURE);
            logSearchContactResolution(locationId, rule, "onFailure", rule.getOnFailureEffects(), agent);
            state.setLastPrompt("Search contact failed at " + locationId + " (" + skillKey
                    + ", rolls=" + check.rolls() + ", successes=" + check.successes() + ", need " + need + ")."
                    + preNotes + extra + contactNote
                    + searchContactResolutionSuffix(agent, rule, "onFailure", rule.getOnFailureEffects()));
            return true;
        }
        String extra = applySearchContactEffects(
                agent, found, rule.getOnSuccessEffects(), SearchContactEffectPhase.RESOLUTION_SUCCESS);
        logSearchContactResolution(locationId, rule, "onSuccess", rule.getOnSuccessEffects(), agent);
        state.setLastPrompt("Search contact succeeded at " + locationId + " (" + skillKey
                + ", rolls=" + check.rolls() + ", successes=" + check.successes() + ")."
                + preNotes + extra + contactNote
                + searchContactResolutionSuffix(agent, rule, "onSuccess", rule.getOnSuccessEffects()));
        return true;
    }

    private static String optionalAcquireSummaryRu(SearchContactOptionalOfferParser.ParsedAcquireOffer offer) {
        StringBuilder s = new StringBuilder();
        for (SearchContactOptionalOfferParser.AcquireStep step : offer.steps()) {
            switch (step) {
                case SearchContactOptionalOfferParser.ConditionGrant cg ->
                        s.append(" [состояние: ").append(cg.conditionId()).append("]");
                case SearchContactOptionalOfferParser.ArtifactById ai ->
                        s.append(" [артефакт id: ").append(ai.artifactId()).append("]");
                case SearchContactOptionalOfferParser.ArtifactByName an ->
                        s.append(" [артефакт: ").append(an.artifactName()).append("]");
            }
        }
        return s.toString();
    }

    private void resolvePendingSearchOffer(GamePlayer agent, boolean accept) {
        if (pendingSearchOffer == null) {
            return;
        }
        Optional<SearchContactOptionalOfferParser.ParsedAcquireOffer> parsed =
                SearchContactOptionalOfferParser.parseAcquire(pendingSearchOffer.optionalOfferRaw());
        if (parsed.isEmpty()) {
            state.setLastPrompt("Search contact offer unparseable: " + pendingSearchOffer.optionalOfferRaw());
            return;
        }
        String locationId = pendingSearchOffer.locationId();
        String clueId = pendingSearchOffer.clueId();
        if (accept) {
            Clue board = findVisibleClueAtLocation(locationId, clueId);
            StringBuilder notes = new StringBuilder();
            if (board != null && state.getVisibleClues().contains(board)) {
                state.getVisibleClues().remove(board);
            } else {
                notes.append(" Улика на поле уже отсутствует.");
            }
            for (SearchContactOptionalOfferParser.AcquireStep step : parsed.get().steps()) {
                switch (step) {
                    case SearchContactOptionalOfferParser.ConditionGrant cg ->
                            applySearchContactGainCondition(agent, cg.conditionId(), notes);
                    case SearchContactOptionalOfferParser.ArtifactById ai ->
                            grantSearchContactArtifactById(agent, ai.artifactId(), notes);
                    case SearchContactOptionalOfferParser.ArtifactByName an ->
                            grantSearchContactArtifactByName(agent, an.artifactName(), notes);
                }
            }
            state.setLastPrompt("Вы согласились на дополнительный эффект контакта." + notes);
        } else {
            state.setLastPrompt("Вы отказались от дополнительного эффекта; улика остаётся на поле.");
        }
    }

    private void grantSearchContactArtifactById(GamePlayer agent, String artifactId, StringBuilder notes) {
        if (artifactId == null || artifactId.isBlank() || agent.getAssets() == null) {
            return;
        }
        String id = artifactId.trim();
        boolean known = artifactService != null
                && artifactService.getArtifacts().stream().anyMatch(a -> id.equals(a.getId()));
        if (!known) {
            logger.warn("Unknown artifact id on search contact optional offer: {}", id);
            notes.append(" Артефакт ").append(id).append(" не найден в данных.");
            return;
        }
        if (!agent.getAssets().contains(id)) {
            agent.getAssets().add(id);
            notes.append(" Получен артефакт ").append(id).append(".");
        }
    }

    private void grantSearchContactArtifactByName(GamePlayer agent, String artifactName, StringBuilder notes) {
        if (artifactName == null || artifactName.isBlank() || agent.getAssets() == null) {
            return;
        }
        Optional<String> idOpt = resolveArtifactIdByDataName(artifactName.trim());
        if (idOpt.isEmpty()) {
            logger.warn("Unknown artifact name on search contact optional offer: {}", artifactName);
            notes.append(" Артефакт «").append(artifactName).append("» не найден в данных.");
            return;
        }
        grantSearchContactArtifactById(agent, idOpt.get(), notes);
    }

    private Optional<String> resolveArtifactIdByDataName(String nameRaw) {
        if (artifactService == null || nameRaw == null || nameRaw.isBlank()) {
            return Optional.empty();
        }
        String wanted = nameRaw.trim().toLowerCase(Locale.ROOT);
        return artifactService.getArtifacts().stream()
                .filter(a -> a.getName() != null && wanted.equals(a.getName().trim().toLowerCase(Locale.ROOT)))
                .map(Artifact::getId)
                .findFirst();
    }

    private Clue findVisibleClueAtLocation(String boardLocationId, String clueId) {
        if (boardLocationId == null || clueId == null) {
            return null;
        }
        for (Clue c : state.getVisibleClues()) {
            if (!clueId.equals(c.getId())) {
                continue;
            }
            String clueCity = locationService.resolveBoardLocationId(c.getCityId());
            if (boardLocationId.equals(clueCity)) {
                return c;
            }
        }
        return null;
    }

    private static boolean locationMatchesContactSpace(Location loc, String requiredRaw) {
        if (requiredRaw == null || requiredRaw.isBlank() || "any".equalsIgnoreCase(requiredRaw.trim())) {
            return true;
        }
        String req = normalizeContactSpace(requiredRaw);
        if (loc == null || loc.getSpace() == null || loc.getSpace().isBlank()) {
            return false;
        }
        return req.equals(normalizeContactSpace(loc.getSpace()));
    }

    private static String normalizeContactSpace(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String t = raw.trim().toLowerCase(Locale.ROOT);
        if ("wilderness".equals(t)) {
            return "wild";
        }
        return t;
    }

    private String searchContactRuleKeyPrefix(SearchContactDefinition rule) {
        String terrain = normalizeContactSpace(rule.getRequiredSpace());
        if (terrain.isEmpty()) {
            terrain = "any";
        }
        String deck = state.getLastSearchContactDeck() != null ? state.getLastSearchContactDeck() : "?";
        String cid = state.getLastSearchContactId() != null ? state.getLastSearchContactId() : "?";
        return "terrain=" + terrain + " search.rule." + deck + "." + cid + "." + terrain;
    }

    private static String formatContactEffectsForPropertyLine(List<ContactEffect> effects) {
        if (effects == null || effects.isEmpty()) {
            return "";
        }
        StringJoiner joiner = new StringJoiner(",");
        for (ContactEffect e : effects) {
            if (e == null || e.getType() == null) {
                continue;
            }
            String t = e.getType().trim();
            String low = t.toLowerCase(Locale.ROOT);
            String segment =
                    switch (low) {
                        case "damage_health",
                                "lose_health",
                                "damage_sanity",
                                "lose_sanity",
                                "heal_health",
                                "restore_health",
                                "heal_sanity",
                                "restore_sanity",
                                "elder_sign_omen",
                                "discard_elder_sign_omen" -> t + ":" + e.amountOr(1);
                        case "add_investigator_clue", "move_omen_no_doom", "gain_condition", "gain_asset" -> {
                            String cid = e.getClueId();
                            yield (cid != null && !cid.isBlank()) ? t + ":" + cid.trim() : t;
                        }
                        default -> t;
                    };
            joiner.add(segment);
        }
        return joiner.toString();
    }

    private String investigatorCluesFootnote(GamePlayer agent) {
        List<String> clues = agent.getClues();
        if (clues == null || clues.isEmpty()) {
            return " [Улики следователя: нет]";
        }
        return " [Улики следователя: " + String.join(", ", clues) + "]";
    }

    private String searchContactResolutionSuffix(
            GamePlayer agent, SearchContactDefinition rule, String propertyOutcomeKey, List<ContactEffect> applied) {
        String terrain = normalizeContactSpace(rule.getRequiredSpace());
        if (terrain.isEmpty()) {
            terrain = "any";
        }
        String deck = state.getLastSearchContactDeck() != null ? state.getLastSearchContactDeck() : "?";
        String cid = state.getLastSearchContactId() != null ? state.getLastSearchContactId() : "?";
        StringBuilder sb = new StringBuilder();
        sb.append(" [местность=").append(terrain);
        if (propertyOutcomeKey != null) {
            sb.append("; search.rule.")
                    .append(deck)
                    .append(".")
                    .append(cid)
                    .append(".")
                    .append(terrain)
                    .append(".")
                    .append(propertyOutcomeKey)
                    .append("=")
                    .append(formatContactEffectsForPropertyLine(applied != null ? applied : List.of()));
        }
        sb.append("]").append(investigatorCluesFootnote(agent));
        return sb.toString();
    }

    private void logSearchContactPreRoll(String boardLocationId, SearchContactDefinition rule) {
        String terrain = normalizeContactSpace(rule.getRequiredSpace());
        if (terrain.isEmpty()) {
            terrain = "any";
        }
        String deck = state.getLastSearchContactDeck() != null ? state.getLastSearchContactDeck() : "?";
        String cid = state.getLastSearchContactId() != null ? state.getLastSearchContactId() : "?";
        String line =
                "search.rule." + deck + "." + cid + "." + terrain + ".preRoll="
                        + formatContactEffectsForPropertyLine(rule.getPreRollEffects());
        logger.info(
                "Search contact preRoll: boardLocation={} terrain={} deck={} card={} {}",
                boardLocationId,
                terrain,
                deck,
                cid,
                line);
    }

    private void logSearchContactResolution(
            String boardLocationId,
            SearchContactDefinition rule,
            String outcomeKey,
            List<ContactEffect> appliedEffects,
            GamePlayer agent) {
        String terrain = normalizeContactSpace(rule.getRequiredSpace());
        if (terrain.isEmpty()) {
            terrain = "any";
        }
        String deck = state.getLastSearchContactDeck() != null ? state.getLastSearchContactDeck() : "?";
        String cid = state.getLastSearchContactId() != null ? state.getLastSearchContactId() : "?";
        String propLine =
                "search.rule." + deck + "." + cid + "." + terrain + "." + outcomeKey + "="
                        + formatContactEffectsForPropertyLine(appliedEffects);
        /*logger.info(
                "Search contact resolved: boardLocation={} terrain={} deck={} card={} {} investigatorCluesAfter={}",
                boardLocationId,
                terrain,
                deck,
                cid,
                propLine,
                agent.getClues());*/
    }

    private int resolveSkillDiceFor(GamePlayer agent, String skill) {
        String key = skill != null ? skill.toLowerCase(Locale.ROOT) : "observation";
        String investigatorId = resolveInvestigatorKey(agent);
        for (InvestigatorTemplate template : investigatorService.getInvestigators()) {
            if (investigatorId.equals(template.getId())) {
                return switch (key) {
                    case "lore" -> template.getLore();
                    case "influence" -> template.getInfluence();
                    case "observation" -> template.getObservation();
                    case "strength" -> template.getStrength();
                    case "will" -> template.getWill();
                    default -> template.getObservation();
                };
            }
        }
        return 1;
    }

    /**
     * Pre-roll effects must not put the board clue into the investigator's hand (e.g. sea preRoll removes the token
     * before the check). On successful resolution, {@code remove_board_clue} / {@code board_clue_pickup} also grant
     * that clue id to the investigator (EH-style "pick up the researched token").
     */
    private enum SearchContactEffectPhase {
        PRE_ROLL,
        RESOLUTION_SUCCESS,
        RESOLUTION_FAILURE
    }

    private String applySearchContactEffects(
            GamePlayer agent, Clue boardClue, List<ContactEffect> effects, SearchContactEffectPhase phase) {
        if (effects == null || effects.isEmpty()) {
            return "";
        }
        StringBuilder notes = new StringBuilder();
        for (ContactEffect e : effects) {
            if (e == null || e.getType() == null) {
                continue;
            }
            String op = e.getType().trim().toLowerCase(Locale.ROOT);
            switch (op) {
                case "board_clue_to_mystery" -> {
                    if (boardClue != null && state.getVisibleClues().contains(boardClue)) {
                        state.getVisibleClues().remove(boardClue);
                        progressCurrentMystery();
                    }
                }
                case "remove_board_clue", "board_clue_pickup" -> {
                    if (boardClue != null && state.getVisibleClues().contains(boardClue)) {
                        String bid = boardClue.getId();
                        state.getVisibleClues().remove(boardClue);
                        notes.append(" Улика ")
                                .append(bid != null && !bid.isBlank() ? bid : "?")
                                .append(" снята с поля.");
                        if (phase == SearchContactEffectPhase.RESOLUTION_SUCCESS
                                && bid != null
                                && !bid.isBlank()
                                && agent.getClues() != null
                                && !agent.getClues().contains(bid.trim())) {
                            agent.getClues().add(bid.trim());
                            notes.append(" Улика в руке следователя (жетон с поля): ").append(bid.trim()).append(".");
                        }
                    }
                }
                case "damage_health", "lose_health" -> applyHealthDelta(agent, -e.amountOr(1));
                case "damage_sanity", "lose_sanity" -> applySanityDelta(agent, -e.amountOr(1));
                case "heal_health", "restore_health" -> applyHealthDelta(agent, e.amountOr(1));
                case "heal_sanity", "restore_sanity" -> applySanityDelta(agent, e.amountOr(1));
                case "add_investigator_clue" -> {
                    String rawArg = e.getClueId();
                    boolean randomPick =
                            rawArg != null && "random".equalsIgnoreCase(rawArg.trim());
                    String clueId = rawArg;
                    if (randomPick) {
                        clueId = randomClueIdForInvestigator();
                    }
                    if (clueId != null && !clueId.isBlank()) {
                        String tid = clueId.trim();
                        List<String> hand = agent.getClues();
                        if (hand != null) {
                            if (hand.contains(tid)) {
                                notes.append(" Улика ").append(tid).append(" уже в руке (повтор не добавлен).");
                            } else {
                                hand.add(tid);
                                notes.append(" Улика в руке следователя: ").append(tid);
                                if (randomPick) {
                                    notes.append(" (случайная из колоды).");
                                } else {
                                    notes.append(".");
                                }
                            }
                        }
                    }
                }
                case "move_omen_no_doom" -> {
                    applyMoveOmenWithoutDoom(e.getClueId());
                    notes.append(" Жетон знамений → ").append(state.getCurrentOmen()).append(" (без роста безысходности).");
                }
                case "delayed" -> {
                    List<String> pool = conditionService.getConditionIdsForDelayedSearchContact();
                    if (pool.isEmpty()) {
                        notes.append(" Задержаны (нет подходящих карт состояний в данных).");
                        break;
                    }
                    String pick = pool.get(new java.security.SecureRandom().nextInt(pool.size()));
                    List<String> conds = agent.getConditionIds();
                    if (conds != null && !conds.contains(pick)) {
                        conds.add(pick);
                        notes.append(" Задержаны: карта состояния ").append(pick).append(".");
                    }
                }
                case "gain_condition" -> applySearchContactGainCondition(agent, e.getClueId(), notes);
                case "gain_asset" -> {
                    String aid = e.getClueId();
                    if (aid != null && !aid.isBlank() && agent.getAssets() != null) {
                        agent.getAssets().add(aid.trim());
                        notes.append(" Актив: ").append(aid.trim()).append(".");
                    }
                }
                case "rotate_omen_forward" -> {
                    rotateOmen();
                    notes.append(" Жетон знамений сдвинут на 1 (без роста безысходности) → ")
                            .append(state.getCurrentOmen()).append(".");
                }
                case "elder_sign_omen" -> {
                    int add = e.amountOr(1);
                    state.setElderSignTokensOnOmen(state.getElderSignTokensOnOmen() + add);
                    notes.append(" На круг знамений положено ").append(add).append(" жетон(ов) знака старцев.");
                }
                case "discard_elder_sign_omen" -> {
                    int rem = e.amountOr(1);
                    int next = Math.max(0, state.getElderSignTokensOnOmen() - rem);
                    state.setElderSignTokensOnOmen(next);
                    notes.append(" Снято ").append(rem).append(" жетон(ов) знака старцев с круга знамений.");
                }
                case "spawn_board_clue" -> {
                    spawnOneClueToken();
                    notes.append(" На поле положена дополнительная улика.");
                }
                case "shuffle_solved_mystery" -> shuffleSolvedMysteryBackIntoDeck(notes);
                case "gain_random_amnesia" -> pickRandomSearchContactCondition(
                        agent, List.of("condition18", "condition19", "condition20"), notes);
                case "gain_random_internal_injury" -> pickRandomSearchContactCondition(
                        agent, List.of("condition31", "condition32", "condition36"), notes);
                case "gain_random_back_injury" -> pickRandomSearchContactCondition(
                        agent, List.of("condition33", "condition34", "condition35"), notes);
                default -> logger.warn("Unknown search contact effect type: {}", e.getType());
            }
        }
        return notes.toString();
    }

    private void applySearchContactGainCondition(GamePlayer agent, String cidRaw, StringBuilder notes) {
        if (cidRaw == null || cidRaw.isBlank()) {
            return;
        }
        String id = cidRaw.trim();
        boolean known = conditionService.getConditions().stream().anyMatch(c -> id.equals(c.getId()));
        if (!known) {
            logger.warn("Unknown condition id on search contact: {}", id);
            return;
        }
        List<String> conds = agent.getConditionIds();
        if (conds == null) {
            return;
        }
        if (!conds.contains(id)) {
            conds.add(id);
            notes.append(" Состояние: ").append(id).append(".");
        }
    }

    private void pickRandomSearchContactCondition(GamePlayer agent, List<String> pool, StringBuilder notes) {
        if (pool == null || pool.isEmpty()) {
            return;
        }
        java.security.SecureRandom rng = new java.security.SecureRandom();
        String pick = pool.get(rng.nextInt(pool.size()));
        applySearchContactGainCondition(agent, pick, notes);
    }

    private void shuffleSolvedMysteryBackIntoDeck(StringBuilder notes) {
        if (state.getMysteriesSolved() <= 0) {
            notes.append(" Вернуть решённую тайну нельзя — нет завершённых тайн.");
            return;
        }
        List<String> hist = state.getSolvedMysteryIds();
        final String mysteryIdToRequeue;
        if (hist != null && !hist.isEmpty()) {
            mysteryIdToRequeue = hist.remove(hist.size() - 1);
        } else {
            mysteryIdToRequeue = null;
        }
        state.setMysteriesSolved(state.getMysteriesSolved() - 1);
        if (mysteryIdToRequeue != null && !mysteryIdToRequeue.isBlank()) {
            Mystery resolved = mysteryService.getMysteries().stream()
                    .filter(m -> mysteryIdToRequeue.equals(m.getId()))
                    .findFirst()
                    .orElse(null);
            if (resolved != null && mysteryDeck instanceof LinkedList<Mystery> dl) {
                dl.addFirst(resolved);
                notes.append(" Одна решённая тайна возвращена в колоду (").append(mysteryIdToRequeue).append(").");
                return;
            }
        }
        notes.append(" Счётчик решённых тайн уменьшен; точная карта в колоду не восстановлена.");
    }

    private String randomClueIdForInvestigator() {
        List<Clue> list = clueService.getClues();
        if (list == null || list.isEmpty()) {
            return null;
        }
        return list.get(new java.security.SecureRandom().nextInt(list.size())).getId();
    }

    /** As on search contact: set omen to any track space (or named SUN/MOON/RUNE) without advancing doom. */
    private void applyMoveOmenWithoutDoom(String targetRaw) {
        java.security.SecureRandom rng = new java.security.SecureRandom();
        String target;
        if (targetRaw == null || targetRaw.isBlank() || "any".equalsIgnoreCase(targetRaw.trim())) {
            target = OMEN_TRACK.get(rng.nextInt(OMEN_TRACK.size()));
        } else {
            target = targetRaw.trim().toUpperCase(Locale.ROOT);
            if (!OMEN_TRACK.contains(target)) {
                target = OMEN_TRACK.get(0);
            }
        }
        state.setCurrentOmen(target);
    }

    private static void applyHealthDelta(GamePlayer agent, int delta) {
        int max = Math.max(1, agent.getMaxHealth());
        int next = Math.min(max, Math.max(0, agent.getCurrentHealth() + delta));
        agent.setCurrentHealth(next);
    }

    private static void applySanityDelta(GamePlayer agent, int delta) {
        int max = Math.max(1, agent.getMaxSanity());
        int next = Math.min(max, Math.max(0, agent.getCurrentSanity() + delta));
        agent.setCurrentSanity(next);
    }

    private int resolveObservationFor(GamePlayer agent) {
        return resolveSkillDiceFor(agent, "observation");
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
        String solvedId = state.getActiveMysteryId();
        state.setMysteriesSolved(state.getMysteriesSolved() + 1);
        if (state.getSolvedMysteryIds() == null) {
            state.setSolvedMysteryIds(new ArrayList<>());
        }
        if (solvedId != null && !solvedId.isBlank()) {
            state.getSolvedMysteryIds().add(solvedId);
        }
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

    private boolean canContinueTravelByTicket(GamePlayer agent, String currentLocation) {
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

    private boolean canTraverseMoveLeg(GamePlayer agent, String fromId, String toId, boolean requiresTicket) {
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

    private void consumeTicketForMoveLegIfNeeded(GamePlayer agent, String fromId, String toId, boolean requiresTicket) {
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
