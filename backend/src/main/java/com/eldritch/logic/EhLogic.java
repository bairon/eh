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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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

    /*
     * !!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!
     * TODO RULES-GAP INDEX (search/location contacts) — упрощения ≠ правила EH.
     * Полный список и привязка к картам: search_contacts.properties (шапка файла).
     * GAP-ELDER-GREEN, GAP-OMEN-PLAYER, GAP-DELAYED,
     * GAP-NEAREST-SEA, GAP-NEAREST-WILD, GAP-SPELL-NAME, GAP-SHUFFLE-MYSTERY
     * Закрыто: GAP-OMEN-ROTATE (фаза мифа верна), GAP-DEVOURED (devoured_investigator),
     * GAP-AMBUSH-MONSTER (spawn_monster без боя), GAP-ARTIFACT-ASSET (изъятие из колоды),
     * GAP-OPTIONAL-FALLBACK (skipCheck), GAP-DARKPACT-DEVOURED.
     * !!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!!
     */

    private static final Logger logger = LogManager.getLogger(EhLogic.class);
    private static final int NEXT_CYCLE_DELAY_MS = 250;
    private static final int ACTIONS_PER_TURN = 2;
    private static final int MYSTERIES_TO_WIN = 3;
    private static final int MYSTERY_CLUES_TO_SOLVE = 2;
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
    private static final List<String> EXPEDITION_LOCATIONS = List.of("antarctica", "amazon", "pyramids", "himalayas", "tunguska", "africa");
    private static final Pattern STARTING_ITEMS_OR_SPLIT = Pattern.compile("\\|\\||\\|");
    public static final String CANCEL = "CANCEL";
    public static final String ACTION_MOVE = "MOVE";
    public static final String ACTION_SPECIAL = "SPECIAL_ACTION";
    /** Contact with location (city / wilderness deck) — deck not simulated yet. */
    public static final String CONTACT_LOCATION = "CONTACT_LOCATION";
    /** Contact phase: research a clue token on this space (observation check). */
    public static final String CONTACT_RESEARCH_CLUE = "CONTACT_RESEARCH_CLUE";
    /** Contact phase: resolve an in-play blue mythos rumor on this space. */
    public static final String CONTACT_RUMOR_MYTHOS = "CONTACT_RUMOR_MYTHOS";
    /** Optional offer: take Dark Pact to gain artifact T'tka Halot (artifact01). */
    public static final String SEARCH_CONTACT_ACCEPT_DARK_PACT_TTKA = "SEARCH_CONTACT_ACCEPT_DARK_PACT_TTKA";
    public static final String SEARCH_CONTACT_DECLINE_DARK_PACT_OFFER = "SEARCH_CONTACT_DECLINE_DARK_PACT_OFFER";
    /** После успеха контакта: улучшить выбранный навык (+1 куб). */
    public static final String IMPROVE_SKILL_CHOICE_LORE = "IMPROVE_SKILL_CHOICE_LORE";
    public static final String IMPROVE_SKILL_CHOICE_INFLUENCE = "IMPROVE_SKILL_CHOICE_INFLUENCE";
    public static final String IMPROVE_SKILL_CHOICE_OBSERVATION = "IMPROVE_SKILL_CHOICE_OBSERVATION";
    public static final String IMPROVE_SKILL_CHOICE_STRENGTH = "IMPROVE_SKILL_CHOICE_STRENGTH";
    public static final String IMPROVE_SKILL_CHOICE_WILL = "IMPROVE_SKILL_CHOICE_WILL";
    private static final List<String> SKILL_IMPROVE_CHOICE_OPTION_IDS = List.of(
            IMPROVE_SKILL_CHOICE_LORE,
            IMPROVE_SKILL_CHOICE_INFLUENCE,
            IMPROVE_SKILL_CHOICE_OBSERVATION,
            IMPROVE_SKILL_CHOICE_STRENGTH,
            IMPROVE_SKILL_CHOICE_WILL);
    /** Выбор одного заклинания из кандидатов после контакта: {@code GAIN_SPELL_CHOICE_<spellId>}. */
    public static final String GAIN_SPELL_CHOICE_PREFIX = "GAIN_SPELL_CHOICE_";
    public static final String PICK_LOCATION_MONSTER_DAMAGE_PREFIX = "PICK_LOC:";
    public static final String PICK_CHOSEN_MONSTER_DAMAGE_PREFIX = "PICK_MON:";
    /** GAP-DISCARD-GATE: «сбросить 1 врата на свой выбор» on a search contact (yog.contact07.sea). */
    public static final String PICK_CHOSEN_GATE_PREFIX = "PICK_GATE:";
    /** Успех контакта: улика или улучшение навыка — {@code CLUE_OR_IMPROVE:clue} / {@code CLUE_OR_IMPROVE:skill}. */
    public static final String CLUE_OR_IMPROVE_PREFIX = "CLUE_OR_IMPROVE:";
    /** Успех контакта: случайная улика или случайное заклинание — {@code CLUE_OR_SPELL:clue} / {@code CLUE_OR_SPELL:spell}. */
    public static final String CLUE_OR_SPELL_PREFIX = "CLUE_OR_SPELL:";
    public static final String PICK_ADJACENT_LOCATION_PREFIX = "PICK_ADJ:";
    /** {@code PICK_OMEN:0}…{@code PICK_OMEN:3} — позиция на круге знамений (green/blue/red/blue). */
    public static final String PICK_OMEN_TRACK_PREFIX = "PICK_OMEN:";
    public static final String MYTHOS_OPTIONAL_ACCEPT = "MYTHOS_OPTIONAL:accept";
    public static final String MYTHOS_OPTIONAL_DECLINE = "MYTHOS_OPTIONAL:decline";
    public static final String MYTHOS_SELECT_PREFIX = "MYTHOS_SELECT:";
    public static final String MYTHOS_PICK_GATE_PREFIX = "MYTHOS_PICK_GATE:";
    public static final String MYTHOS_PICK_MONSTER_PREFIX = "MYTHOS_PICK_MONSTER:";
    public static final String MYTHOS_PICK_INVESTIGATOR_PREFIX = "MYTHOS_PICK_INV:";
    public static final String RUMOR_OPTIONAL_ACCEPT = "RUMOR_OPTIONAL:accept";
    public static final String RUMOR_OPTIONAL_DECLINE = "RUMOR_OPTIONAL:decline";
    public static final String RUMOR_SELECT_PREFIX = "RUMOR_SELECT:";
    public static final String RUMOR_CLOSE_GATE = "RUMOR_CLOSE_GATE";
    public static final String RUMOR_GAIN_CLUE = "RUMOR_GAIN_CLUE";
    public static final String PICK_DISCARD_ASSET_PREFIX = "PICK_DISCARD_ASSET:";
    /** {@code SANITY_OR_DISCARD:sanity} / {@code SANITY_OR_DISCARD:madness}. */
    public static final String SANITY_OR_DISCARD_MADNESS_PREFIX = "SANITY_OR_DISCARD:";
    public static final String PICK_DISCARD_MADNESS_PREFIX = "PICK_DISCARD_MADNESS:";
    public static final String PICK_DISCARD_CONDITION_PREFIX = "PICK_DISCARD_COND:";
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
    private MythosResolver mythosResolver;

    @Autowired
    private MythosTextExecutor mythosTextExecutor;

    @Autowired
    private ReckoningExecutor reckoningExecutor;

    /** Last gate discard count/omen during a single mythos text resolution. */
    private int mythTextLastDiscardedGateCount;
    private String mythTextLastDiscardedGateOmen;
    private Mythos pendingMythosCard;
    private List<String> pendingMythosAppliedLog;
    private String pendingMythosPromptPrefix;
    private MythosPendingChoice pendingMythosChoice;
    /** When resolving a blue mythos rumor via «иной мир», close_gate solves this process. */
    private EhState.ActiveMythosProcess pendingRumorMythosProcess;
    private EhState.ActiveMythosProcess pendingRumorProcess;
    private RumorPendingChoice pendingRumorChoice;
    private List<String> pendingRumorLog;
    private boolean rumorContactSelectResolved;
    private Boolean rumorTestPassed;
    private MythosTextPhase pendingMythosTextPhase;
    private MythosTextContinuation pendingMythosContinuation;
    private String pendingMythosPickedMonsterInstanceId;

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
    private CombatEncounterService combatEncounterService;
    /** Optional search (clue) contact deck draw; null in minimal tests. */
    private SearchContactService searchContactService;
    /** Optional JSON rules for drawn search contacts; null in minimal tests. */
    private SearchContactRuleService searchContactRuleService;
    /** Optional regional / expedition / special location contact decks. */
    private ContactDeckService contactDeckService;
    /** Optional rules for drawn location contacts (branch = board location id). */
    private LocationContactRuleService locationContactRuleService;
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
        ENCOUNTERS,
        /** Mythos card drawn; waiting for player choice on text effect. */
        MYTHOS
    }

    private RoundPart roundPart = RoundPart.ACTIONS;
    /** Index 0 = lead investigator's encounter; then turn order. */
    private int encounterStepIndex;
    /**
     * When non-null: this investigator must pick an optional search-contact outcome before the encounter step ends.
     */
    private PendingSearchOffer pendingSearchOffer;
    private PendingSkillImprove pendingSkillImprove;
    private PendingSpellChoice pendingSpellChoice;
    private PendingLocationMonsterDamage pendingLocationMonsterDamage;
    private PendingChosenMonsterDamage pendingChosenMonsterDamage;
    private PendingPullMonsterCombat pendingPullMonsterCombat;
    private PendingDiscardChosenMonster pendingDiscardChosenMonster;
    /** GAP-DISCARD-GATE: waiting for the investigator to pick which gate to discard. */
    private PendingDiscardChosenGate pendingDiscardChosenGate;
    private PendingMoveChosenMonster pendingMoveChosenMonster;
    private PendingClueOrImproveSkill pendingClueOrImproveSkill;
    private PendingClueOrRandomSpell pendingClueOrRandomSpell;
    private PendingChosenAdjacentMove pendingChosenAdjacentMove;
    private PendingOmenTrackChoice pendingOmenTrackChoice;
    private PendingDiscardChosenAsset pendingDiscardChosenAsset;
    private PendingSanityOrDiscardMadness pendingSanityOrDiscardMadness;
    private PendingDiscardChosenMadness pendingDiscardChosenMadness;
    private PendingDiscardChosenCondition pendingDiscardChosenCondition;
    private PendingSpawnClueChosenLocation pendingSpawnClueChosenLocation;
    private PendingWillTestAfterImprove pendingWillTestAfterImprove;

    private record PendingSkillImprove(String agentId, int steps) {}

    private record PendingSpellChoice(String agentId, List<String> candidateSpellIds) {}

    private record PendingLocationMonsterDamage(String agentId, int damagePerMonster) {}

    private record PendingChosenMonsterDamage(String agentId, int damage) {}

    private record PendingPullMonsterCombat(String agentId) {}

    private record PendingDiscardChosenMonster(String agentId) {}

    /** GAP-DISCARD-GATE: whose turn it is to pick a gate to discard; candidates are re-read live. */
    private record PendingDiscardChosenGate(String agentId) {}

    /** {@code chosenInstanceId} null/blank — выбор монстра; иначе — выбор локации назначения. */
    private record PendingMoveChosenMonster(String agentId, String chosenInstanceId) {}

    private record PendingClueOrImproveSkill(String agentId, String skillKey, int steps) {}

    private record PendingClueOrRandomSpell(String agentId, String spellFilter) {}

    private record PendingChosenAdjacentMove(String agentId) {}

    /** Lead/active investigator picks omen wheel position without advancing doom. */
    private record PendingOmenTrackChoice(String agentId, String filterRaw) {}

    private record PendingDiscardChosenAsset(String agentId, String assetFilter) {}

    private record PendingSanityOrDiscardMadness(String agentId, int sanityHeal) {}

    private record PendingDiscardChosenMadness(String agentId) {}

    private record PendingDiscardChosenCondition(String agentId, String conditionFilter) {}

    private record PendingSpawnClueChosenLocation(String agentId) {}

    private record PendingWillTestAfterImprove(
            String agentId, String skillKey, List<ContactEffect> onFailureEffects) {}

    private record PendingSearchOffer(
            String agentId,
            String locationId,
            String clueId,
            String optionalOfferRaw,
            String optionalDeclineRaw,
            String optionalAcceptExtraRaw) {}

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
        this.pendingSkillImprove = null;
        this.pendingSpellChoice = null;
        this.pendingLocationMonsterDamage = null;
        this.pendingChosenMonsterDamage = null;
        this.pendingPullMonsterCombat = null;
        this.pendingDiscardChosenMonster = null;
        this.pendingDiscardChosenGate = null;
        this.pendingMoveChosenMonster = null;
        this.pendingClueOrImproveSkill = null;
        this.pendingClueOrRandomSpell = null;
        this.pendingChosenAdjacentMove = null;
        this.pendingOmenTrackChoice = null;
        this.pendingDiscardChosenAsset = null;
        this.pendingSanityOrDiscardMadness = null;
        this.pendingDiscardChosenMadness = null;
        this.pendingDiscardChosenCondition = null;
        this.pendingSpawnClueChosenLocation = null;
        this.pendingWillTestAfterImprove = null;
        state.clearBoardMonsters();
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
        state.setCurrentOmenTrackIndex(0);
        state.setLastMythosCardId(null);
        state.setLastMythosName(null);
        state.setLastMythosIntro(null);
        state.setLastMythosEffect(null);
        state.setMythosRestForbidden(false);
        state.setMythosReserveForbidden(false);
        state.setMythosGatesCloseForbidden(false);
        state.setMythosReckoningForceOnes(false);
        state.getActiveMythosProcesses().clear();
        state.getRumorTokens().clear();
        state.setElderSignTokensOnCurrentMythos(0);
        pendingMythosCard = null;
        pendingMythosAppliedLog = null;
        pendingMythosPromptPrefix = null;
        pendingMythosChoice = null;
        pendingRumorMythosProcess = null;
        pendingRumorProcess = null;
        pendingRumorChoice = null;
        pendingRumorLog = null;
        rumorContactSelectResolved = false;
        rumorTestPassed = null;
        pendingMythosTextPhase = null;
        pendingMythosContinuation = null;
        pendingMythosPickedMonsterInstanceId = null;
        state.setActiveMysteryId(null);
        state.setActiveMysteryProgress(0);
        state.setActiveMysteryGoal(MYSTERY_CLUES_TO_SOLVE);
        state.setReserveAssetIds(new ArrayList<>());
        state.setCurrentExpeditionLocation(null);
        state.setMysteryTokenLocations(new ArrayList<>());
        state.setElderTokensOnCurrentMystery(0);
        state.setElderTokensOnGreenOmenSpace(0);
        state.setSolvedMysteryIds(new ArrayList<>());
        state.setLastSearchContactDeck(null);
        state.setLastSearchContactId(null);
        state.setLastSearchContactAssetPath(null);
        state.setLastLocationContactDeckKey(null);
        state.setLastLocationContactId(null);
        state.setLastLocationContactAssetPath(null);

        this.depo = new Depo(
                artifactService.getArtifacts(),
                assetService.getAssets(),
                clueService.getClues(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                portalService.getPortals(),
                spellService.getSpells()
        );

        for (GamePlayer agent : agents) {
            agent.resetSkillBonuses();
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
                putInvestigatorConsoleSnapshot(moving, ctx);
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

        if (roundPart == RoundPart.MYTHOS) {
            GamePlayer chooser = pendingMythosChoice != null
                    ? findAgentById(pendingMythosChoice.agentId())
                    : leadInvestigator();
            if (chooser == null) {
                return EhDecision.autoProgress(1000);
            }
            return buildMythosPhaseDecision(chooser);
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
        putInvestigatorConsoleSnapshot(current, ctx);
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
            if (roundPart == RoundPart.MYTHOS && pendingMythosChoice != null
                    && pendingMythosChoice.agentId().equals(agent.getId())) {
                autoApplyPendingMythosChoice(agent);
                completeMythosPhaseAfterChoice();
                return;
            }
            if (pendingMoveAgentId != null && pendingMoveAgentId.equals(agent.getId())) {
                pendingMoveAgentId = null;
                state.setLastPrompt("interaction.move.timeout");
            } else if (roundPart == RoundPart.ENCOUNTERS) {
                if (encounterActivePlayer().getId().equals(agent.getId())) {
                    if (pendingSearchOffer != null && pendingSearchOffer.agentId().equals(agent.getId())) {
                        pendingSearchOffer = null;
                        state.setLastPrompt("interaction.searchContact.timeoutDeclined");
                    } else if (pendingRumorChoice != null
                            && pendingRumorChoice.agentId().equals(agent.getId())) {
                        autoApplyPendingRumorChoice(agent);
                        state.setLastPrompt("interaction.rumor.timeout");
                    } else if (pendingSpellChoice != null && pendingSpellChoice.agentId().equals(agent.getId())) {
                        autoApplyPendingSpellChoice(agent);
                        pendingSpellChoice = null;
                        state.setLastPrompt("interaction.contact.spellChoiceTimeout");
                    } else if (pendingSkillImprove != null
                            && pendingSkillImprove.agentId().equals(agent.getId())) {
                        autoApplyPendingSkillImprove(agent);
                        pendingSkillImprove = null;
                        finishSkillImproveWithOptionalFollowUpTest(agent, new StringBuilder());
                        state.setLastPrompt("interaction.contact.skillImproveTimeout");
                    } else if (pendingChosenMonsterDamage != null
                            && pendingChosenMonsterDamage.agentId().equals(agent.getId())) {
                        pendingChosenMonsterDamage = null;
                        state.setLastPrompt("interaction.contact.chosenMonsterDamageTimeout");
                    } else if (pendingPullMonsterCombat != null
                            && pendingPullMonsterCombat.agentId().equals(agent.getId())) {
                        pendingPullMonsterCombat = null;
                        state.setLastPrompt("interaction.contact.pullMonsterCombatTimeout");
                    } else if (pendingDiscardChosenMonster != null
                            && pendingDiscardChosenMonster.agentId().equals(agent.getId())) {
                        pendingDiscardChosenMonster = null;
                        state.setLastPrompt("interaction.contact.discardChosenMonsterTimeout");
                    } else if (pendingDiscardChosenGate != null
                            && pendingDiscardChosenGate.agentId().equals(agent.getId())) {
                        pendingDiscardChosenGate = null;
                        state.setLastPrompt("interaction.contact.discardChosenGateTimeout");
                    } else if (pendingMoveChosenMonster != null
                            && pendingMoveChosenMonster.agentId().equals(agent.getId())) {
                        pendingMoveChosenMonster = null;
                        state.setLastPrompt("interaction.contact.moveChosenMonsterTimeout");
                    } else if (pendingClueOrRandomSpell != null
                            && pendingClueOrRandomSpell.agentId().equals(agent.getId())) {
                        autoApplyPendingClueOrRandomSpell(agent);
                        pendingClueOrRandomSpell = null;
                        state.setLastPrompt("interaction.contact.clueOrRandomSpellTimeout");
                    } else if (pendingClueOrImproveSkill != null
                            && pendingClueOrImproveSkill.agentId().equals(agent.getId())) {
                        autoApplyPendingClueOrImproveSkill(agent);
                        pendingClueOrImproveSkill = null;
                        state.setLastPrompt("interaction.contact.clueOrImproveSkillTimeout");
                    } else if (pendingChosenAdjacentMove != null
                            && pendingChosenAdjacentMove.agentId().equals(agent.getId())) {
                        autoApplyPendingChosenAdjacentMove(agent);
                        pendingChosenAdjacentMove = null;
                        state.setLastPrompt("interaction.contact.chosenAdjacentMoveTimeout");
                    } else if (pendingOmenTrackChoice != null
                            && pendingOmenTrackChoice.agentId().equals(agent.getId())) {
                        autoApplyPendingOmenTrackChoice(agent);
                        pendingOmenTrackChoice = null;
                        state.setLastPrompt("interaction.contact.omenTrackChoiceTimeout");
                    } else if (pendingSpawnClueChosenLocation != null
                            && pendingSpawnClueChosenLocation.agentId().equals(agent.getId())) {
                        autoApplyPendingSpawnClueChosenLocation(agent);
                        pendingSpawnClueChosenLocation = null;
                        state.setLastPrompt("interaction.contact.spawnClueChosenLocationTimeout");
                    } else if (pendingDiscardChosenCondition != null
                            && pendingDiscardChosenCondition.agentId().equals(agent.getId())) {
                        autoApplyPendingDiscardChosenCondition(agent);
                        pendingDiscardChosenCondition = null;
                        state.setLastPrompt("interaction.contact.discardChosenConditionTimeout");
                    } else if (pendingDiscardChosenAsset != null
                            && pendingDiscardChosenAsset.agentId().equals(agent.getId())) {
                        autoApplyPendingDiscardChosenAsset(agent);
                        pendingDiscardChosenAsset = null;
                        state.setLastPrompt("interaction.contact.discardChosenAssetTimeout");
                    } else if (pendingDiscardChosenMadness != null
                            && pendingDiscardChosenMadness.agentId().equals(agent.getId())) {
                        autoApplyPendingDiscardChosenMadness(agent);
                        pendingDiscardChosenMadness = null;
                        state.setLastPrompt("interaction.contact.discardChosenMadnessTimeout");
                    } else if (pendingSanityOrDiscardMadness != null
                            && pendingSanityOrDiscardMadness.agentId().equals(agent.getId())) {
                        autoApplyPendingSanityOrDiscardMadness(agent);
                        pendingSanityOrDiscardMadness = null;
                        state.setLastPrompt("interaction.contact.sanityOrDiscardMadnessTimeout");
                    } else if (pendingLocationMonsterDamage != null
                            && pendingLocationMonsterDamage.agentId().equals(agent.getId())) {
                        pendingLocationMonsterDamage = null;
                        state.setLastPrompt("interaction.contact.locationMonsterDamageTimeout");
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

        if (roundPart == RoundPart.MYTHOS) {
            if (pendingMythosChoice == null || !pendingMythosChoice.agentId().equals(agentId)) {
                logger.warn("Ignoring mythos answer from non-choosing agent");
                return;
            }
            handleMythosPhaseChoice(agent, action.trim());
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

    /** Как на карте контакта: {@code observation-1}, {@code lore+1}. */
    private static String formatSearchContactSkillDisplay(String skillKey, int diceBonus) {
        String s = skillKey == null || skillKey.isBlank() ? "observation" : skillKey.trim().toLowerCase(Locale.ROOT);
        if (diceBonus == 0) {
            return s;
        }
        if (diceBonus > 0) {
            return s + "+" + diceBonus;
        }
        return s + diceBonus;
    }

    /**
     * Снимок следователя для консоли: навыки с листа, здоровье/рассудок, активы и т.д.
     * (ключ контекста {@link Interraction#CTX_INVESTIGATOR_CONSOLE}.)
     */
    private void putInvestigatorConsoleSnapshot(GamePlayer agent, Map<String, Object> ctx) {
        if (agent == null || ctx == null) {
            return;
        }
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("seatId", agent.getId());
        snap.put("investigatorId", agent.getInvestigatorId());
        snap.put("investigatorName", agent.getInvestigatorName());
        snap.put("location", agent.getLocation());
        snap.put("currentHealth", agent.getCurrentHealth());
        snap.put("maxHealth", agent.getMaxHealth());
        snap.put("currentSanity", agent.getCurrentSanity());
        snap.put("maxSanity", agent.getMaxSanity());
        snap.put("assets", agent.getAssets() != null ? List.copyOf(agent.getAssets()) : List.of());
        snap.put("spells", agent.getSpells() != null ? List.copyOf(agent.getSpells()) : List.of());
        snap.put("clues", agent.getClues() != null ? List.copyOf(agent.getClues()) : List.of());
        snap.put("conditions", agent.getConditionIds() != null ? List.copyOf(agent.getConditionIds()) : List.of());
        ensureSkillBasesSyncedForAgent(agent);
        snap.put("lore", resolveSkillDiceFor(agent, "lore"));
        snap.put("influence", resolveSkillDiceFor(agent, "influence"));
        snap.put("observation", resolveSkillDiceFor(agent, "observation"));
        snap.put("strength", resolveSkillDiceFor(agent, "strength"));
        snap.put("will", resolveSkillDiceFor(agent, "will"));
        ctx.put(Interraction.CTX_INVESTIGATOR_CONSOLE, snap);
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
            agent.syncSkillBasesFromTemplate(template);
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

    private GamePlayer leadInvestigator() {
        if (agents.isEmpty()) {
            return null;
        }
        return agents.get(leadInvestigatorIndex());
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
            if (roundPart == RoundPart.MYTHOS) {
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
        state.setLastMythosName(mythos.getName());
        state.setLastMythosIntro(mythos.getIntro());
        state.setLastMythosEffect(mythos.getEffect());
        state.setElderSignTokensOnCurrentMythos(0);
        pendingMythosCard = mythos;
        pendingMythosAppliedLog = new ArrayList<>();
        pendingMythosPromptPrefix = promptAfterEncounters;
        pendingMythosChoice = null;
        pendingMythosContinuation = null;
        MythosResolver resolver = mythosResolver != null
                ? mythosResolver
                : new MythosResolver(new MythosReferenceService());
        List<String> applied = resolver.resolve(mythos, createMythosBridge());
        pendingMythosAppliedLog.addAll(applied);
        if (pendingMythosChoice != null) {
            roundPart = RoundPart.MYTHOS;
            state.setLastPrompt("Mythos " + mythos.getId() + " (" + mythos.getName() + "): choice pending.");
            state.setLastSelectedAction("MYTHOS:pending:" + mythos.getId());
            return;
        }
        finalizeMythosPhase(mythos, applied, promptAfterEncounters);
    }

    private void finalizeMythosPhase(Mythos mythos, List<String> applied, String promptAfterEncounters) {
        String mythosLine = "Mythos " + mythos.getId() + " resolved. actions=" + applied
                + ", doom=" + state.getDoom() + "/" + state.getMaxDoom()
                + ", omen=" + state.getCurrentOmen() + ".";
        if (promptAfterEncounters != null && !promptAfterEncounters.isBlank()) {
            state.setLastPrompt(promptAfterEncounters + " → " + mythosLine);
        } else {
            state.setLastPrompt(mythosLine);
        }
        state.setLastSelectedAction("MYTHOS:" + mythos.getId());
        pendingMythosCard = null;
        pendingMythosAppliedLog = null;
        pendingMythosPromptPrefix = null;
        pendingMythosChoice = null;
        pendingMythosContinuation = null;

        if (state.getDoom() >= state.getMaxDoom()) {
            finishGame("defeat", "Doom reached " + state.getDoom() + "/" + state.getMaxDoom() + ". Investigators lose.");
        }
    }

    private void completeMythosPhaseAfterChoice() {
        if (pendingMythosCard == null) {
            roundPart = RoundPart.ACTIONS;
            return;
        }
        pendingMythosChoice = null;
        if (!continueMythosTextResolution()) {
            return;
        }
        List<String> applied = pendingMythosAppliedLog != null
                ? new ArrayList<>(pendingMythosAppliedLog)
                : new ArrayList<>();
        Mythos mythos = pendingMythosCard;
        String prefix = pendingMythosPromptPrefix;
        finalizeMythosPhase(mythos, applied, prefix);
        roundPart = RoundPart.ACTIONS;
        currentAgentIndex = leadInvestigatorIndex();
        currentTurnActionsTaken = 0;
        currentTurnUsedActions.clear();
        state.setRoundNumber(state.getRoundNumber() + 1);
        usedSpecialActionsByRound.keySet().removeIf(r -> r < state.getRoundNumber() - 1);
    }

    private boolean continueMythosTextResolution() {
        MythosTextExecutor executor = mythosTextExecutor != null
                ? mythosTextExecutor
                : new MythosTextExecutor();
        MythosGameOps ops = createMythosGameOps();
        List<String> log = pendingMythosAppliedLog != null ? pendingMythosAppliedLog : new ArrayList<>();

        if (pendingMythosContinuation != null) {
            MythosTextContinuation cont = pendingMythosContinuation;
            pendingMythosContinuation = null;
            GamePlayer agent = leadInvestigator();
            if (cont.remainingInlineExpr() != null && !cont.remainingInlineExpr().isBlank()) {
                if (!executor.applyInlineExpr(cont.remainingInlineExpr(), agent, ops, log)) {
                    return false;
                }
            }
            if (cont.remainingSegments() != null && !cont.remainingSegments().isEmpty()) {
                if (!executor.applySegments(cont.remainingSegments(), 0, cont.phase(), ops, log)) {
                    return false;
                }
            }
            if (cont.resumeAfter() == MythosResumeAfter.PROCESS_ONGOING_AND_PLACE && pendingMythosCard != null) {
                if (!executor.apply(pendingMythosCard.getText(), MythosTextPhase.PROCESS_ONGOING, ops, log)) {
                    return false;
                }
                placeMythosProcessCard(pendingMythosCard, log);
            }
        }
        return pendingMythosChoice == null;
    }

    private void placeMythosProcessCard(Mythos card, List<String> log) {
        state.getActiveMythosProcesses().add(new EhState.ActiveMythosProcess(
                card.getId(),
                card.getColor(),
                card.getText(),
                card.getProcessReckoning(),
                state.getElderSignTokensOnCurrentMythos(),
                card.getRumor(),
                rumorLocationFromMythos(card),
                card.getContact(),
                card.getTest(),
                card.getOnSuccess(),
                card.getOnTokenEnds(),
                card.getDiscard(),
                card.getOnDefeatMonster()));
        refreshMythosProcessRestrictions();
        log.add("process:" + card.getId());
    }

    private String rumorLocationFromMythos(Mythos card) {
        if (card == null || card.getSteps() == null) {
            return null;
        }
        for (MythosStep step : card.getSteps()) {
            if (step.kind() == MythosStep.Kind.RUMOR) {
                return ((MythosStep.RumorStep) step).locationId();
            }
        }
        return null;
    }

    private void pauseMythosText(
            MythosPendingChoice choice,
            MythosTextPhase phase,
            List<String> remainingSegments,
            MythosResumeAfter resumeAfter) {
        pendingMythosChoice = choice;
        pendingMythosTextPhase = phase;
        roundPart = RoundPart.MYTHOS;
        pendingMythosContinuation = new MythosTextContinuation(
                phase,
                remainingSegments != null ? List.copyOf(remainingSegments) : List.of(),
                null,
                resumeAfter);
    }

    private MythosResolutionBridge createMythosBridge() {
        return new MythosResolutionBridge() {
            @Override
            public int getInvestigatorCount() {
                return agents != null ? agents.size() : 1;
            }

            @Override
            public void advanceOmen(List<String> log) {
                applyAdvanceOmenAndDoom();
                log.add("omen");
            }

            @Override
            public void playReckoning(List<String> log) {
                playMythosReckoning(log);
            }

            @Override
            public void openGates(int count, List<String> log) {
                openGatesFromMythos(count);
                log.add("gates:" + count);
            }

            @Override
            public void monsterSurge(int monstersPerMatchingGate, List<String> log) {
                monsterSurgeFromMythos(monstersPerMatchingGate, log);
            }

            @Override
            public void spawnClues(int count, List<String> log) {
                spawnCluesFromMythos(count);
                log.add("clues:" + count);
            }

            @Override
            public void placeRumor(String locationId, List<String> log) {
                String loc = locationService != null
                        ? locationService.resolveBoardLocationId(locationId)
                        : locationId;
                if (loc == null || loc.isBlank()) {
                    loc = locationId != null ? locationId.trim() : "";
                }
                if (!loc.isBlank()) {
                    String rumorKey = pendingMythosCard != null ? pendingMythosCard.getId() : null;
                    state.getRumorTokens().add(new EhState.RumorPlacement(loc, rumorKey));
                    log.add("rumor:" + loc);
                }
            }

            @Override
            public void addElderSignTokensOnCard(Mythos card, int count, List<String> log) {
                state.addElderSignTokensOnCurrentMythos(count);
                log.add("elder_signs:" + count);
            }

            @Override
            public void placeProcessCard(Mythos card, List<String> log) {
                EhLogic.this.placeMythosProcessCard(card, log);
            }

            @Override
            public void resolveMythosText(Mythos card, MythosTextPhase phase, List<String> log) {
                resolveMythosTextOrPause(card, phase, log);
            }

            @Override
            public boolean resolveMythosTextOrPause(Mythos card, MythosTextPhase phase, List<String> log) {
                MythosTextExecutor executor = mythosTextExecutor != null
                        ? mythosTextExecutor
                        : new MythosTextExecutor();
                mythTextLastDiscardedGateCount = 0;
                mythTextLastDiscardedGateOmen = null;
                pendingMythosTextPhase = phase;
                boolean complete = true;
                if (card.getText() != null && !card.getText().isBlank()) {
                    complete = executor.apply(card.getText(), phase, createMythosGameOps(), log);
                }
                log.add("text:" + phase.name().toLowerCase(Locale.ROOT) + ":" + card.getId());
                return complete && pendingMythosChoice == null;
            }
        };
    }

    private MythosGameOps createMythosGameOps() {
        return new MythosGameOps() {
            @Override
            public int investigatorCount() {
                return agents != null ? agents.size() : 1;
            }

            @Override
            public GamePlayer leadInvestigator() {
                return agents.get(leadInvestigatorIndex());
            }

            @Override
            public List<GamePlayer> allInvestigators() {
                return agents != null ? List.copyOf(agents) : List.of();
            }

            @Override
            public int countGatesMatchingCurrentOmen() {
                return countPortalsMatchingCurrentOmen();
            }

            @Override
            public void advanceOmenTrackOnly() {
                rotateOmen();
            }

            @Override
            public void loseHealth(GamePlayer agent, int amount) {
                if (agent != null && amount > 0) {
                    applyHealthDelta(agent, -amount);
                }
            }

            @Override
            public void loseSanity(GamePlayer agent, int amount) {
                if (agent != null && amount > 0) {
                    applySanityDelta(agent, -amount);
                }
            }

            @Override
            public void gainConditionAlias(GamePlayer agent, String alias) {
                if (agent == null || alias == null || alias.isBlank()) {
                    return;
                }
                pickRandomConditionByKey(agent, alias.trim(), new StringBuilder());
            }

            @Override
            public boolean hasConditionAlias(GamePlayer agent, String alias) {
                if (agent == null || conditionService == null || alias == null || alias.isBlank()) {
                    return false;
                }
                List<String> pool = conditionService.getConditionIdsByClassificationOrName(alias.trim());
                List<String> held = agent.getConditionIds();
                if (held == null || pool.isEmpty()) {
                    return false;
                }
                for (String id : pool) {
                    if (held.contains(id)) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public boolean hasAllyAsset(GamePlayer agent) {
                if (agent == null || assetService == null || agent.getAssets() == null) {
                    return false;
                }
                for (String assetId : agent.getAssets()) {
                    if (isAllyAssetId(assetId)) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void discardOneAllyAsset(GamePlayer agent) {
                if (agent == null || agent.getAssets() == null) {
                    return;
                }
                for (String assetId : new ArrayList<>(agent.getAssets())) {
                    if (isAllyAssetId(assetId)) {
                        agent.getAssets().remove(assetId);
                        returnAssetToDepo(assetId);
                        return;
                    }
                }
            }

            @Override
            public void discardRumors(int count) {
                List<EhState.RumorPlacement> rumors = state.getRumorTokens();
                for (int i = 0; i < Math.max(0, count) && !rumors.isEmpty(); i++) {
                    rumors.remove(rumors.size() - 1);
                }
            }

            @Override
            public int rumorCount() {
                return state.getRumorTokens().size();
            }

            @Override
            public void increaseDoom(int amount) {
                if (amount > 0) {
                    state.setDoom(Math.min(state.getMaxDoom(), state.getDoom() + amount));
                }
            }

            @Override
            public int discardAllGatesMatchingCurrentOmen() {
                String omen = state.getCurrentOmen();
                List<Portal> toRemove = new ArrayList<>();
                for (Portal portal : state.getVisiblePortals()) {
                    if (portal != null && OmenTrack.symbolsMatch(resolvePortalOmen(portal), omen)) {
                        toRemove.add(portal);
                    }
                }
                for (Portal portal : toRemove) {
                    state.getVisiblePortals().remove(portal);
                    if (depo != null) {
                        depo.returnPortal(portal);
                    }
                }
                mythTextLastDiscardedGateCount = toRemove.size();
                mythTextLastDiscardedGateOmen = omen;
                return toRemove.size();
            }

            @Override
            public String omenOfGateAt(String locationId) {
                if (locationId == null) {
                    return null;
                }
                for (Portal portal : state.getVisiblePortals()) {
                    if (portal != null && locationId.equals(portal.getCityId())) {
                        return resolvePortalOmen(portal);
                    }
                }
                return null;
            }

            @Override
            public void discardGateAt(String locationId) {
                if (state.isMythosGatesCloseForbidden()) {
                    return;
                }
                if (locationId == null || locationId.isBlank()) {
                    return;
                }
                Portal found = null;
                for (Portal portal : state.getVisiblePortals()) {
                    if (portal != null && locationId.equals(portal.getCityId())) {
                        found = portal;
                        break;
                    }
                }
                if (found == null) {
                    return;
                }
                mythTextLastDiscardedGateOmen = resolvePortalOmen(found);
                mythTextLastDiscardedGateCount = 1;
                state.getVisiblePortals().remove(found);
                if (depo != null) {
                    depo.returnPortal(found);
                }
            }

            @Override
            public int lastDiscardedGateCount() {
                return mythTextLastDiscardedGateCount;
            }

            @Override
            public boolean lastDiscardedGateOmenDiffersFromCurrent() {
                if (mythTextLastDiscardedGateOmen == null) {
                    return false;
                }
                return !OmenTrack.symbolsMatch(mythTextLastDiscardedGateOmen, state.getCurrentOmen());
            }

            @Override
            public List<String> allGateLocationIds() {
                List<String> out = new ArrayList<>();
                for (Portal portal : state.getVisiblePortals()) {
                    if (portal != null && portal.getCityId() != null && !portal.getCityId().isBlank()) {
                        out.add(portal.getCityId().trim());
                    }
                }
                return out;
            }

            @Override
            public void discardAllReserve() {
                List<String> reserve = state.getReserveAssetIds();
                if (reserve == null || reserve.isEmpty()) {
                    return;
                }
                for (String assetId : new ArrayList<>(reserve)) {
                    returnAssetToDepo(assetId);
                }
                reserve.clear();
            }

            @Override
            public void setRestForbidden(boolean forbidden) {
                state.setMythosRestForbidden(forbidden);
            }

            @Override
            public void setReserveForbidden(boolean forbidden) {
                state.setMythosReserveForbidden(forbidden);
            }

            @Override
            public void playReckoning(List<String> log) {
                playMythosReckoning(log);
            }

            @Override
            public void playReckoningTwiceForMonsters(List<String> log) {
                if (!hasReckoningMonsters()) {
                    return;
                }
                playMonsterReckoningOnly(log);
                playMonsterReckoningOnly(log);
            }

            @Override
            public boolean hasReckoningMonsters() {
                for (BoardMonster m : state.getBoardMonsters()) {
                    if (m != null && !m.isDefeated()) {
                        String reckoning = resolveMonsterReckoningText(m.getDefinitionId());
                        if (reckoning != null && !reckoning.isBlank()) {
                            return true;
                        }
                    }
                }
                return false;
            }

            @Override
            public void playReckoningTwiceForMythosProcesses(List<String> log) {
                if (!hasReckoningMythosProcesses()) {
                    return;
                }
                playProcessReckoningOnly(log);
                playProcessReckoningOnly(log);
            }

            @Override
            public boolean hasReckoningMythosProcesses() {
                for (EhState.ActiveMythosProcess process : state.getActiveMythosProcesses()) {
                    if (process.getReckoningEffect() != null && !process.getReckoningEffect().isBlank()) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void playReckoningForAllConditions(List<String> log) {
                ReckoningExecutor executor = reckoningExecutor != null ? reckoningExecutor : new ReckoningExecutor();
                ReckoningGameOps ops = createReckoningGameOps();
                if (agents == null) {
                    return;
                }
                for (GamePlayer agent : agents) {
                    if (agent == null || agent.getConditionIds() == null) {
                        continue;
                    }
                    for (String conditionId : new ArrayList<>(agent.getConditionIds())) {
                        resolveCondition(conditionId).ifPresent(c ->
                                executor.executeConditionReckoning(agent, c, ops, log));
                    }
                }
            }

            @Override
            public void setReckoningAllDiceAreOne(boolean value) {
                state.setMythosReckoningForceOnes(value);
            }

            @Override
            public void playReckoningForConditionAlias(GamePlayer agent, String alias) {
                if (agent == null || alias == null || alias.isBlank() || conditionService == null) {
                    return;
                }
                ReckoningExecutor executor = reckoningExecutor != null ? reckoningExecutor : new ReckoningExecutor();
                ReckoningGameOps ops = createReckoningGameOps();
                List<String> pool = conditionService.getConditionIdsByClassificationOrName(alias.trim());
                List<String> held = agent.getConditionIds();
                if (held == null) {
                    return;
                }
                List<String> log = new ArrayList<>();
                for (String id : new ArrayList<>(held)) {
                    if (pool.contains(id)) {
                        resolveCondition(id).ifPresent(c -> executor.executeConditionReckoning(agent, c, ops, log));
                    }
                }
            }

            @Override
            public void spawnOneMonsterInEachLocationWithCultist() {
                Set<String> locations = new HashSet<>();
                for (BoardMonster m : state.getBoardMonsters()) {
                    if (m != null && !m.isDefeated() && isCultistMonster(m.getDefinitionId())) {
                        locations.add(m.getLocationId());
                    }
                }
                int players = investigatorCount();
                for (String loc : locations) {
                    String monsterId = pickRandomNormalMonsterId();
                    if (monsterId != null) {
                        spawnBoardMonster(loc, monsterId, players);
                    }
                }
            }

            @Override
            public boolean tryGroupSpendHalfInvestigatorClues() {
                return EhLogic.this.tryGroupSpendHalfInvestigatorClues();
            }

            @Override
            public void grantArtifactFromDeck(GamePlayer agent) {
                if (agent != null) {
                    EhLogic.this.grantArtifactFromDeck(agent, null, new StringBuilder());
                }
            }

            @Override
            public int rollDie() {
                return new java.security.SecureRandom().nextInt(6) + 1;
            }

            @Override
            public int runInfluenceTest(GamePlayer agent) {
                int dice = Math.max(1, resolveSkillDiceFor(agent, "influence"));
                SkillCheckService checker = skillCheckService != null ? skillCheckService : new SkillCheckService();
                return checker.roll(dice).successes();
            }

            @Override
            public void grantClues(GamePlayer agent, int count) {
                if (agent == null || count <= 0 || agent.getClues() == null) {
                    return;
                }
                for (int i = 0; i < count; i++) {
                    String clueId = pickRandomClueIdForInvestigator();
                    if (clueId != null) {
                        agent.getClues().add(clueId);
                    }
                }
            }

            @Override
            public List<BoardMonster> activeBoardMonsters() {
                return listActiveBoardMonsters();
            }

            @Override
            public void discardBoardMonster(String instanceId) {
                BoardMonster target = findBoardMonster(instanceId);
                if (target != null) {
                    state.getBoardMonsters().remove(target);
                }
            }

            @Override
            public int boardMonsterToughness(String instanceId) {
                BoardMonster target = findBoardMonster(instanceId);
                return target != null ? target.getRemainingToughness() : 0;
            }

            @Override
            public BoardMonster headlessPickMonsterToDiscard() {
                List<BoardMonster> targets = listActiveBoardMonsters();
                return targets.isEmpty() ? null : targets.get(0);
            }

            @Override
            public String headlessPickGateLocationToDiscard() {
                List<String> gates = allGateLocationIds();
                return gates.isEmpty() ? null : gates.get(0);
            }

            @Override
            public void applyDelayed(GamePlayer agent) {
                if (agent == null) {
                    return;
                }
                pickRandomConditionByKey(agent, "detained", new StringBuilder());
            }

            @Override
            public GamePlayer headlessPickInvestigatorForDelayed() {
                if (agents == null || agents.isEmpty()) {
                    return null;
                }
                int lead = leadInvestigatorIndex();
                if (agents.size() == 1) {
                    return agents.get(0);
                }
                return agents.get((lead + 1) % agents.size());
            }

            @Override
            public void discardDefeatedInvestigatorsPossessions() {
                if (agents == null) {
                    return;
                }
                for (GamePlayer agent : agents) {
                    if (!isInvestigatorDefeated(agent)) {
                        continue;
                    }
                    if (agent.getAssets() != null) {
                        agent.getAssets().clear();
                    }
                    if (agent.getClues() != null) {
                        agent.getClues().clear();
                    }
                    if (agent.getSpells() != null) {
                        agent.getSpells().clear();
                    }
                    if (agent.getConditionIds() != null) {
                        agent.getConditionIds().clear();
                    }
                }
            }

            @Override
            public void removeDefeatedInvestigatorsFromPlay() {
                // Minimal model: possessions already cleared; seat remains for now.
            }

            @Override
            public boolean isInvestigatorDefeated(GamePlayer agent) {
                return agent != null
                        && (agent.getCurrentHealth() <= 0 || agent.getCurrentSanity() <= 0);
            }

            @Override
            public void devourInvestigator(GamePlayer agent) {
                EhLogic.this.applyDevourInvestigator(agent, new StringBuilder());
            }

            @Override
            public boolean isInvestigatorDevoured(GamePlayer agent) {
                return agent != null && state.isInvestigatorDevoured(agent.getId());
            }

            @Override
            public void spawnMonstersOnExpedition(int count) {
                String loc = state.getCurrentExpeditionLocation();
                if (loc == null || loc.isBlank()) {
                    return;
                }
                int players = agents != null ? agents.size() : 1;
                for (int i = 0; i < Math.max(0, count); i++) {
                    String monsterId = pickRandomNormalMonsterId();
                    if (monsterId != null) {
                        spawnBoardMonster(loc, monsterId, players);
                    }
                }
            }

            @Override
            public void recoverAllMonsters() {
                for (BoardMonster m : state.getBoardMonsters()) {
                    if (m != null && !m.isDefeated()) {
                        healBoardMonsterToFull(m);
                    }
                }
            }

            @Override
            public void eachInvestigatorBattleMonstersOnSpace(List<String> log) {
                if (agents == null || combatEncounterService == null) {
                    return;
                }
                for (GamePlayer agent : agents) {
                    if (agent == null || agent.getLocation() == null) {
                        continue;
                    }
                    List<BoardMonster> atLoc = new ArrayList<>();
                    for (BoardMonster m : state.getBoardMonsters()) {
                        if (m != null && !m.isDefeated()
                                && agent.getLocation().equalsIgnoreCase(m.getLocationId())) {
                            atLoc.add(m);
                        }
                    }
                    for (BoardMonster target : atLoc) {
                        List<String> conditions = agent.getConditionIds() != null
                                ? List.copyOf(agent.getConditionIds())
                                : List.of();
                        try {
                            CombatEncounterService.CombatEncounterResult result =
                                    combatEncounterService.fightMonsterDefinition(
                                            resolveInvestigatorKey(agent),
                                            target.getDefinitionId(),
                                            target.getRemainingToughness(),
                                            agent,
                                            conditions);
                            agent.setCurrentHealth(Math.max(0, agent.getCurrentHealth() - result.healthLoss()));
                            agent.setCurrentSanity(Math.max(0, agent.getCurrentSanity() - result.sanityLoss()));
                            if (result.monsterDefeated()) {
                                notifyMonsterDefeatedForMythos(agent, target);
                                state.getBoardMonsters().remove(target);
                                log.add("mythos_battle:defeated:" + target.getDefinitionId());
                            } else {
                                target.setRemainingToughness(
                                        Math.max(0, target.getRemainingToughness() - result.monsterDamage()));
                                log.add("mythos_battle:survived:" + target.getDefinitionId());
                            }
                        } catch (RuntimeException ex) {
                            logger.warn("Mythos battle failed for {}: {}", target.getDefinitionId(), ex.getMessage());
                        }
                    }
                }
            }

            @Override
            public void allInvestigatorsLoseHealth(int amount) {
                if (agents == null || amount <= 0) {
                    return;
                }
                for (GamePlayer agent : agents) {
                    if (agent != null) {
                        applyHealthDelta(agent, -amount);
                    }
                }
            }

            @Override
            public void allInvestigatorsLoseSanity(int amount) {
                if (agents == null || amount <= 0) {
                    return;
                }
                for (GamePlayer agent : agents) {
                    if (agent != null) {
                        applySanityDelta(agent, -amount);
                    }
                }
            }

            @Override
            public void allInvestigatorsLoseHealthAndSanity(int amount) {
                allInvestigatorsLoseHealth(amount);
                allInvestigatorsLoseSanity(amount);
            }

            @Override
            public int countConditionsInPlayByClassification(String classification) {
                if (classification == null || classification.isBlank() || agents == null) {
                    return 0;
                }
                String want = classification.trim().toLowerCase(Locale.ROOT);
                int total = 0;
                for (GamePlayer agent : agents) {
                    if (agent == null || agent.getConditionIds() == null) {
                        continue;
                    }
                    for (String cid : agent.getConditionIds()) {
                        if (conditionMatchesClassification(cid, want)) {
                            total++;
                        }
                    }
                }
                return total;
            }

            @Override
            public void eachInvestigatorDiscardClues(int count) {
                if (agents == null || count <= 0) {
                    return;
                }
                for (GamePlayer agent : agents) {
                    if (agent != null) {
                        discardInvestigatorClues(agent, count);
                    }
                }
            }

            @Override
            public void recedeOmenTrackOnly() {
                state.setCurrentOmenTrackIndex(OmenTrack.recedeIndex(state.getCurrentOmenTrackIndex()));
            }

            @Override
            public void increaseDoomForGatesMatchingCurrentOmen() {
                int n = countPortalsMatchingCurrentOmen();
                if (n > 0) {
                    state.setDoom(Math.min(state.getMaxDoom(), state.getDoom() + n));
                }
            }

            @Override
            public void playRandomRumor() {
                if (locationService == null) {
                    return;
                }
                List<String> cities = locationService.getLocations().stream()
                        .filter(l -> l.getSpace() != null && "city".equalsIgnoreCase(l.getSpace()))
                        .map(Location::getId)
                        .filter(id -> id != null && !id.isBlank())
                        .toList();
                if (cities.isEmpty()) {
                    return;
                }
                String loc = cities.get(new java.security.SecureRandom().nextInt(cities.size()));
                state.getRumorTokens().add(new EhState.RumorPlacement(loc, null));
            }

            @Override
            public boolean hasSolvedMystery() {
                return state.getMysteriesSolved() > 0
                        || (state.getSolvedMysteryIds() != null && !state.getSolvedMysteryIds().isEmpty());
            }

            @Override
            public void shuffleSolvedMysteryBack() {
                shuffleSolvedMysteryBackIntoDeck(new StringBuilder());
            }

            @Override
            public boolean spendGroupClues(int count) {
                return spendInvestigatorCluesTotal(count);
            }

            @Override
            public void leadInvestigatorSetOmen() {
                applyOmenTrackPosition(0, new StringBuilder());
            }

            @Override
            public void grantRandomAllyToLead() {
                GamePlayer lead = leadInvestigator();
                if (lead == null || depo == null) {
                    return;
                }
                for (int i = 0; i < 8; i++) {
                    Asset asset = depo.acquireAsset();
                    if (asset == null || asset.getId() == null) {
                        break;
                    }
                    if (isAllyAssetId(asset.getId())) {
                        lead.getAssets().add(asset.getId().trim());
                        return;
                    }
                    depo.returnAsset(asset);
                }
            }

            @Override
            public void eachInvestigatorTestDieBranches(String branchesSpec, List<String> log) {
                if (branchesSpec == null || branchesSpec.isBlank() || agents == null) {
                    return;
                }
                String[] branches = branchesSpec.split(";");
                MythosTextExecutor executor = mythosTextExecutor != null
                        ? mythosTextExecutor
                        : new MythosTextExecutor();
                for (GamePlayer agent : agents) {
                    if (agent == null) {
                        continue;
                    }
                    int roll = state.isMythosReckoningForceOnes()
                            ? 1
                            : new java.security.SecureRandom().nextInt(6) + 1;
                    log.add("test_die:" + agent.getId() + "=" + roll);
                    for (String branch : branches) {
                        String b = branch.trim();
                        if (b.isEmpty()) {
                            continue;
                        }
                        int colon = b.indexOf(':');
                        if (colon <= 0) {
                            continue;
                        }
                        String range = b.substring(0, colon).trim();
                        String effect = b.substring(colon + 1).trim();
                        if (matchesDieRange(roll, range)) {
                            executor.applyInlineExpr(effect, agent, this, log);
                            break;
                        }
                    }
                }
            }

            @Override
            public void moveInvestigatorTo(GamePlayer agent, String locationId) {
                if (agent == null || locationId == null || locationId.isBlank()) {
                    return;
                }
                String loc = locationService != null
                        ? locationService.resolveBoardLocationId(locationId)
                        : locationId.trim();
                agent.setLocation(loc);
            }

            @Override
            public void healInvestigator(GamePlayer agent, int amount) {
                if (agent != null && amount > 0) {
                    applyHealthDelta(agent, amount);
                }
            }

            @Override
            public void recoverSanity(GamePlayer agent, int amount) {
                if (agent != null && amount > 0) {
                    applySanityDelta(agent, amount);
                }
            }

            @Override
            public void discardInvestigatorClues(GamePlayer agent, int count) {
                if (agent == null || count <= 0 || agent.getClues() == null) {
                    return;
                }
                for (int i = 0; i < count && !agent.getClues().isEmpty(); i++) {
                    agent.getClues().remove(agent.getClues().size() - 1);
                }
            }

            @Override
            public void discardAnyAssets(GamePlayer agent) {
                if (agent == null || agent.getAssets() == null) {
                    return;
                }
                for (String assetId : new ArrayList<>(agent.getAssets())) {
                    returnAssetToDepo(assetId);
                }
                agent.getAssets().clear();
            }

            @Override
            public int countInvestigatorAssets(GamePlayer agent) {
                return agent != null && agent.getAssets() != null ? agent.getAssets().size() : 0;
            }

            @Override
            public void grantClue(GamePlayer agent) {
                if (agent == null) {
                    return;
                }
                String clueId = randomClueIdForInvestigator();
                if (clueId != null) {
                    agent.getClues().add(clueId);
                }
            }

            @Override
            public void grantRandomAsset(GamePlayer agent) {
                if (agent == null || depo == null) {
                    return;
                }
                Asset asset = depo.acquireAsset();
                if (asset != null && asset.getId() != null) {
                    agent.getAssets().add(asset.getId().trim());
                }
            }

            @Override
            public void grantRandomSpell(GamePlayer agent) {
                if (agent == null || depo == null) {
                    return;
                }
                Spell spell = depo.acquireSpell();
                if (spell != null && spell.getId() != null) {
                    agent.getSpells().add(spell.getId().trim());
                }
            }

            @Override
            public void discardConditionByAlias(GamePlayer agent, String alias) {
                if (agent == null || agent.getConditionIds() == null || alias == null) {
                    return;
                }
                String want = alias.trim().toLowerCase(Locale.ROOT);
                for (String cid : new ArrayList<>(agent.getConditionIds())) {
                    if ("any".equals(want) || conditionMatchesAlias(cid, want)) {
                        agent.getConditionIds().remove(cid);
                        return;
                    }
                }
            }

            @Override
            public void discardInvestigatorWeapon(GamePlayer agent) {
                if (agent == null || agent.getAssets() == null || assetService == null) {
                    return;
                }
                for (String assetId : new ArrayList<>(agent.getAssets())) {
                    if (isWeaponAssetId(assetId)) {
                        agent.getAssets().remove(assetId);
                        returnAssetToDepo(assetId);
                        return;
                    }
                }
            }

            @Override
            public boolean hasWeaponAsset(GamePlayer agent) {
                if (agent == null || agent.getAssets() == null) {
                    return false;
                }
                for (String assetId : agent.getAssets()) {
                    if (isWeaponAssetId(assetId)) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void monsterAmbush(GamePlayer agent) {
                if (agent == null || agent.getLocation() == null) {
                    return;
                }
                StringBuilder notes = new StringBuilder();
                applyAmbushCombatAtInvestigator(agent, "", notes);
                for (String line : notes.toString().split("\\.")) {
                    String trimmed = line.trim();
                    if (!trimmed.isEmpty()) {
                        logger.info("Mythos monster_ambush: {}", trimmed);
                    }
                }
            }

            @Override
            public void discardMonsterFromInvestigatorLocation(GamePlayer agent) {
                if (agent == null || agent.getLocation() == null) {
                    return;
                }
                for (BoardMonster m : new ArrayList<>(state.getBoardMonsters())) {
                    if (m != null && !m.isDefeated()
                            && agent.getLocation().equalsIgnoreCase(m.getLocationId())) {
                        state.getBoardMonsters().remove(m);
                        return;
                    }
                }
            }

            @Override
            public void eachInvestigatorAtExpeditionAndNeighbors(String innerExpr, List<String> log) {
                String exp = state.getCurrentExpeditionLocation();
                if (exp == null || exp.isBlank()) {
                    return;
                }
                MythosTextExecutor executor = mythosTextExecutor != null
                        ? mythosTextExecutor
                        : new MythosTextExecutor();
                Set<String> locs = new LinkedHashSet<>();
                locs.add(exp);
                if (locationService != null) {
                    locationService.findById(exp).ifPresent(loc -> {
                        if (loc.getConnections() != null) {
                            locs.addAll(loc.getConnections());
                        }
                    });
                }
                for (GamePlayer agent : agents != null ? agents : List.<GamePlayer>of()) {
                    if (agent == null || agent.getLocation() == null) {
                        continue;
                    }
                    String at = locationService != null
                            ? locationService.resolveBoardLocationId(agent.getLocation())
                            : agent.getLocation().trim();
                    if (locs.contains(at)) {
                        executor.applyInlineExpr(innerExpr, agent, this, log);
                    }
                }
            }

            @Override
            public void removeExpeditionContacts() {
                state.setCurrentExpeditionLocation(null);
            }

            @Override
            public void spawnEpicMonster(String epicKey, String locationId) {
                spawnEpicMonsterByName(epicKey, locationId);
            }

            @Override
            public int parseDynamicCount(String token) {
                if (token == null) {
                    return 0;
                }
                return switch (token.trim().toLowerCase(Locale.ROOT)) {
                    case "injury_count" -> countConditionsInPlayByClassification("injury");
                    case "madness_count" -> countConditionsInPlayByClassification("madness");
                    case "contract_count" -> countConditionsInPlayByClassification("ordinary_agreement");
                    case "rumors_count" -> rumorCount();
                    case "half_ic_count" -> (investigatorCount() + 1) / 2;
                    default -> 0;
                };
            }

            @Override
            public boolean requestOptional(GamePlayer agent, String innerExpr, List<String> remainingSegments) {
                if (agent == null) {
                    return false;
                }
                EhLogic.this.pauseMythosText(
                        MythosPendingChoice.optional(agent.getId(), innerExpr, remainingSegments),
                        pendingMythosTextPhase != null ? pendingMythosTextPhase : MythosTextPhase.EVENT,
                        remainingSegments,
                        MythosResumeAfter.NONE);
                return true;
            }

            @Override
            public boolean requestSelect(List<String> options, GamePlayer agent, List<String> remainingSegments) {
                if (agent == null || options == null || options.isEmpty()) {
                    return false;
                }
                EhLogic.this.pauseMythosText(
                        MythosPendingChoice.select(agent.getId(), options, remainingSegments),
                        pendingMythosTextPhase != null ? pendingMythosTextPhase : MythosTextPhase.EVENT,
                        remainingSegments,
                        MythosResumeAfter.NONE);
                return true;
            }

            @Override
            public boolean requestPickGate(GamePlayer agent, List<String> remainingSegments) {
                if (agent == null || allGateLocationIds().isEmpty()) {
                    return false;
                }
                EhLogic.this.pauseMythosText(
                        MythosPendingChoice.pickGate(agent.getId(), remainingSegments),
                        pendingMythosTextPhase != null ? pendingMythosTextPhase : MythosTextPhase.EVENT,
                        remainingSegments,
                        MythosResumeAfter.NONE);
                return true;
            }

            @Override
            public boolean requestPickMonsterForDiscard(GamePlayer agent, String afterPickInlineExpr) {
                if (agent == null || listActiveBoardMonsters().isEmpty()) {
                    return false;
                }
                EhLogic.this.pauseMythosText(
                        MythosPendingChoice.pickMonster(agent.getId(), afterPickInlineExpr),
                        pendingMythosTextPhase != null ? pendingMythosTextPhase : MythosTextPhase.EVENT,
                        List.of(),
                        MythosResumeAfter.NONE);
                return true;
            }

            @Override
            public boolean requestPickInvestigatorDelayed(GamePlayer lead) {
                if (lead == null || agents == null || agents.isEmpty()) {
                    return false;
                }
                EhLogic.this.pauseMythosText(
                        MythosPendingChoice.pickInvestigatorDelayed(lead.getId()),
                        MythosTextPhase.PROCESS_ON_ENTER,
                        List.of(),
                        MythosResumeAfter.PROCESS_ONGOING_AND_PLACE);
                return true;
            }

            @Override
            public boolean isResolutionPaused() {
                return pendingMythosChoice != null;
            }
        };
    }

    private ReckoningGameOps createReckoningGameOps() {
        return new ReckoningGameOps() {
            @Override
            public boolean forceAllDiceOnes() {
                return state.isMythosReckoningForceOnes();
            }

            @Override
            public List<GamePlayer> allInvestigators() {
                return agents != null ? List.copyOf(agents) : List.of();
            }

            @Override
            public List<GamePlayer> investigatorsAtMonsterLocation(BoardMonster monster) {
                return monster != null ? investigatorsAtLocation(monster.getLocationId()) : List.of();
            }

            @Override
            public List<GamePlayer> investigatorsAtOrAdjacentTo(String locationId) {
                List<GamePlayer> out = new ArrayList<>(investigatorsAtLocation(locationId));
                if (locationService == null || locationId == null) {
                    return out;
                }
                String loc = locationService.resolveBoardLocationId(locationId);
                Optional<Location> locOpt = locationService.findById(loc);
                if (locOpt.isEmpty() || locOpt.get().getConnections() == null) {
                    return out;
                }
                Set<String> seen = new HashSet<>();
                for (GamePlayer agent : out) {
                    if (agent != null) {
                        seen.add(agent.getId());
                    }
                }
                for (String conn : locOpt.get().getConnections()) {
                    for (GamePlayer agent : investigatorsAtLocation(conn)) {
                        if (agent != null && seen.add(agent.getId())) {
                            out.add(agent);
                        }
                    }
                }
                return out;
            }

            @Override
            public List<GamePlayer> investigatorsInCity() {
                List<GamePlayer> out = new ArrayList<>();
                if (agents == null || locationService == null) {
                    return out;
                }
                for (GamePlayer agent : agents) {
                    if (agent == null || agent.getLocation() == null) {
                        continue;
                    }
                    if (locationService.findById(agent.getLocation())
                            .map(Location::getSpace)
                            .filter(space -> "city".equalsIgnoreCase(space))
                            .isPresent()) {
                        out.add(agent);
                    }
                }
                return out;
            }

            @Override
            public GamePlayer closestInvestigatorTo(String locationId) {
                List<GamePlayer> at = investigatorsAtLocation(locationId);
                if (!at.isEmpty()) {
                    return at.get(0);
                }
                if (agents == null || agents.isEmpty()) {
                    return null;
                }
                return agents.get(0);
            }

            @Override
            public void loseHealth(GamePlayer agent, int amount) {
                if (agent != null && amount > 0) {
                    applyHealthDelta(agent, -amount);
                }
            }

            @Override
            public void loseSanity(GamePlayer agent, int amount) {
                if (agent != null && amount > 0) {
                    applySanityDelta(agent, -amount);
                }
            }

            @Override
            public void increaseDoom(int amount) {
                if (amount > 0) {
                    state.setDoom(Math.min(state.getMaxDoom(), state.getDoom() + amount));
                }
            }

            @Override
            public int rollDie() {
                if (state.isMythosReckoningForceOnes()) {
                    return 1;
                }
                return new java.security.SecureRandom().nextInt(6) + 1;
            }

            @Override
            public int runSkillTest(GamePlayer agent, String skill) {
                return runReckoningSkillTest(agent, skill);
            }

            @Override
            public void gainConditionAlias(GamePlayer agent, String alias) {
                if (agent != null && alias != null && !alias.isBlank()) {
                    pickRandomConditionByKey(agent, alias.trim(), new StringBuilder());
                }
            }

            @Override
            public boolean hasConditionAlias(GamePlayer agent, String alias) {
                if (agent == null || conditionService == null || alias == null || alias.isBlank()) {
                    return false;
                }
                List<String> pool = conditionService.getConditionIdsByClassificationOrName(alias.trim());
                List<String> held = agent.getConditionIds();
                if (held == null || pool.isEmpty()) {
                    return false;
                }
                for (String id : pool) {
                    if (held.contains(id)) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public void discardAllClues(GamePlayer agent) {
                if (agent != null && agent.getClues() != null) {
                    agent.getClues().clear();
                }
            }

            @Override
            public void discardOneAllyAsset(GamePlayer agent) {
                EhLogic.this.discardOneAllyAssetForMythos(agent);
            }

            @Override
            public void moveToNearestCity(GamePlayer agent) {
                if (agent == null || agent.getLocation() == null || locationService == null) {
                    return;
                }
                locationService.findNearestLocationIdWithSpace(agent.getLocation(), "city")
                        .ifPresent(agent::setLocation);
            }

            @Override
            public void removeCondition(GamePlayer agent, String conditionId) {
                if (agent != null && agent.getConditionIds() != null && conditionId != null) {
                    agent.getConditionIds().remove(conditionId);
                }
            }

            @Override
            public void healMonsterToFull(BoardMonster monster) {
                EhLogic.this.healBoardMonsterToFull(monster);
            }

            @Override
            public String nearestLocationWithClue(BoardMonster monster) {
                return EhLogic.this.nearestBoardLocationWithClue(monster);
            }

            @Override
            public void discardClueAt(String locationId) {
                EhLogic.this.discardOneClueAt(locationId);
            }

            @Override
            public void placeClueAt(String locationId) {
                EhLogic.this.placeOneClueAt(locationId);
            }

            @Override
            public void spawnMonsterAt(String monsterKey, BoardMonster monster) {
                EhLogic.this.spawnBoardMonsterAtMonster(monsterKey, monster);
            }

            @Override
            public void openGateAt(String locationId) {
                EhLogic.this.openOneGateAt(locationId);
            }

            @Override
            public int investigatorCount() {
                return Math.max(1, EhLogic.this.investigatorCount());
            }

            @Override
            public void moveBoardMonster(BoardMonster monster, String locationId) {
                if (monster != null && locationId != null && !locationId.isBlank()) {
                    monster.setLocationId(locationId);
                }
            }

            @Override
            public void removeBoardMonster(BoardMonster monster) {
                if (monster != null) {
                    state.getBoardMonsters().remove(monster);
                }
            }

            @Override
            public void spawnEpicMonsterAt(String epicKey, String locationId) {
                EhLogic.this.spawnEpicMonsterByName(epicKey, locationId);
            }

            @Override
            public String monsterLocation(BoardMonster monster) {
                return monster != null ? monster.getLocationId() : null;
            }

            @Override
            public void fillReserveFromDeck(int count) {
                EhLogic.this.fillAssetReserveFromDeck(count);
            }

            @Override
            public void discardMythosProcess(EhState.ActiveMythosProcess process) {
                EhLogic.this.discardActiveMythosProcess(process);
            }

            @Override
            public void applyDelayed(GamePlayer agent) {
                if (agent != null) {
                    pickRandomConditionByKey(agent, "detained", new StringBuilder());
                }
            }

            @Override
            public void devourInvestigator(GamePlayer agent) {
                EhLogic.this.applyDevourInvestigator(agent, new StringBuilder());
            }

            @Override
            public void advanceOmenTrackOnly() {
                rotateOmen();
            }

            @Override
            public void discardElderTokenFromProcess(EhState.ActiveMythosProcess process, int count) {
                if (process != null && count > 0) {
                    process.setElderSignTokens(Math.max(0, process.getElderSignTokens() - count));
                }
            }

            @Override
            public void discardElderTokenForEveryMadnessOnLead(EhState.ActiveMythosProcess process) {
                GamePlayer lead = leadInvestigator();
                if (lead == null || process == null || lead.getConditionIds() == null) {
                    return;
                }
                int madness = 0;
                for (String cid : lead.getConditionIds()) {
                    if (conditionMatchesClassification(cid, "madness")) {
                        madness++;
                    }
                }
                if (madness > 0) {
                    process.setElderSignTokens(Math.max(0, process.getElderSignTokens() - madness));
                }
            }

            @Override
            public void spawnMonsterOnRumorLocation(EhState.ActiveMythosProcess process) {
                if (state.getRumorTokens().isEmpty()) {
                    return;
                }
                String loc = state.getRumorTokens().get(0).getLocationId();
                String monsterId = pickRandomNormalMonsterId();
                if (monsterId != null && loc != null) {
                    spawnBoardMonster(loc, monsterId, agents != null ? agents.size() : 1);
                }
            }

            @Override
            public void addHealthTokenToProcess(EhState.ActiveMythosProcess process) {
                if (process != null) {
                    process.addHealthTokens(1);
                }
            }

            @Override
            public int healthTokensOnProcess(EhState.ActiveMythosProcess process) {
                return process != null ? process.getHealthTokens() : 0;
            }

            @Override
            public void allInvestigatorsLoseHealth(int amount) {
                if (agents == null || amount <= 0) {
                    return;
                }
                for (GamePlayer agent : agents) {
                    if (agent != null) {
                        applyHealthDelta(agent, -amount);
                    }
                }
            }

            @Override
            public void allInvestigatorsLoseSanity(int amount) {
                if (agents == null || amount <= 0) {
                    return;
                }
                for (GamePlayer agent : agents) {
                    if (agent != null) {
                        applySanityDelta(agent, -amount);
                    }
                }
            }

            @Override
            public void allInvestigatorsDiscardAllClues() {
                if (agents == null) {
                    return;
                }
                for (GamePlayer agent : agents) {
                    if (agent != null && agent.getClues() != null) {
                        agent.getClues().clear();
                    }
                }
            }

            @Override
            public void discardAllCluesFromMap() {
                state.getVisibleClues().clear();
            }

            @Override
            public void allInvestigatorsDelayed() {
                if (agents == null) {
                    return;
                }
                for (GamePlayer agent : agents) {
                    applyDelayed(agent);
                }
            }

            @Override
            public void discardAssetsWithElderTokenPrice() {
                // RULES-GAP: elder-token-priced assets not modeled on asset cards yet.
            }

            @Override
            public void markExpeditionBlack() {
                state.setCurrentExpeditionLocation(null);
            }

            @Override
            public boolean hasActiveExpedition() {
                return state.getCurrentExpeditionLocation() != null
                        && !state.getCurrentExpeditionLocation().isBlank();
            }

            @Override
            public void loseGameIfNoExpedition() {
                if (!hasActiveExpedition()) {
                    finishGame("defeat", "Expedition lost — investigators lose.");
                }
            }

            @Override
            public void investigatorsLose(String reason) {
                finishGame("defeat", reason != null ? reason : "Investigators lose.");
            }

            @Override
            public int countGatesOnBoard() {
                return state.getVisiblePortals() != null ? state.getVisiblePortals().size() : 0;
            }

            @Override
            public void setDoomToZero() {
                state.setDoom(state.getMaxDoom());
            }

            @Override
            public int countBoardMonsters() {
                return listActiveBoardMonsters().size();
            }

            @Override
            public boolean tryGroupSpendHalfInvestigatorClues() {
                return EhLogic.this.tryGroupSpendHalfInvestigatorClues();
            }

            @Override
            public GamePlayer leadInvestigator() {
                return EhLogic.this.leadInvestigator();
            }
        };
    }

    private void discardOneAllyAssetForMythos(GamePlayer agent) {
        if (agent == null || agent.getAssets() == null) {
            return;
        }
        for (String assetId : new ArrayList<>(agent.getAssets())) {
            if (isAllyAssetId(assetId)) {
                agent.getAssets().remove(assetId);
                returnAssetToDepo(assetId);
                return;
            }
        }
    }

    private void healBoardMonsterToFull(BoardMonster monster) {
        if (monster == null || monsterService == null) {
            return;
        }
        int players = agents != null ? agents.size() : 1;
        int max = monsterService.getNormalMonsters(Locale.ENGLISH).stream()
                .filter(m -> monster.getDefinitionId().equals(m.getId()))
                .findFirst()
                .map(m -> Math.max(1, m.calculateToughness(Math.max(1, players))))
                .orElseGet(() -> monsterService.getEpicMonsters(Locale.ENGLISH).stream()
                        .filter(m -> monster.getDefinitionId().equals(m.getId()))
                        .findFirst()
                        .map(m -> Math.max(1, m.calculateToughness(Math.max(1, players))))
                        .orElse(monster.getRemainingToughness()));
        monster.setRemainingToughness(max);
    }

    /**
     * Nearest location holding a Clue, measured by graph distance from {@code monster}'s location.
     *
     * <p>The Mi-go's Reckoning sends the monster to the nearest location carrying a Clue and discards
     * that Clue, so the destination depends on board content rather than on a location type.
     */
    private String nearestBoardLocationWithClue(BoardMonster monster) {
        if (monster == null || locationService == null || state.getVisibleClues() == null) {
            return null;
        }
        Set<String> clueLocations = new HashSet<>();
        for (Clue clue : state.getVisibleClues()) {
            if (clue != null && clue.getCityId() != null && !clue.getCityId().isBlank()) {
                clueLocations.add(clue.getCityId());
            }
        }
        if (clueLocations.isEmpty()) {
            return null;
        }
        return locationService.findNearestLocationIdWhere(monster.getLocationId(),
                        loc -> loc != null && loc.getId() != null && clueLocations.contains(loc.getId()))
                .orElse(null);
    }

    /**
     * Removes one Clue from {@code locationId}. A Clue is never duplicated on the board, so the first
     * match is discarded; when the location holds none the call is a no-op.
     */
    private void discardOneClueAt(String locationId) {
        if (locationId == null || locationId.isBlank() || state.getVisibleClues() == null) {
            return;
        }
        Clue found = null;
        for (Clue clue : state.getVisibleClues()) {
            if (clue != null && locationId.equalsIgnoreCase(clue.getCityId())) {
                found = clue;
                break;
            }
        }
        if (found != null) {
            state.getVisibleClues().remove(found);
        }
    }

    /**
     * Takes one Clue out of the bank and places it on {@code locationId}.
     *
     * <p>The Nug's Reckoning orders the investigators to place a Clue on the monster's location, so
     * the Clue comes from the pool rather than from a location already on the board. The Clue keeps
     * its own {@code cityId} field untouched: the token's printed city is irrelevant once it sits on
     * a location, and only the board placement (derived from {@code locationId}) is authoritative.
     */
    private void placeOneClueAt(String locationId) {
        if (locationId == null || locationId.isBlank() || state.getVisibleClues() == null) {
            return;
        }
        Clue next = depo != null ? depo.acquireClue() : null;
        if (next == null) {
            logger.info("Clue bank empty — cannot place clue at {}", locationId);
            return;
        }
        Clue placed = new Clue(next.getId(), locationId.trim(), next.getFaceImage(), next.getBackImage());
        state.getVisibleClues().add(placed);
        logger.info("Clue {} placed at location {} by reckoning", placed.getId(), locationId);
    }

    /**
     * Spawns one non-epic monster on the board where {@code monster} currently stands.
     *
     * <p>Used by monster Reckonings that call for a specific minion (for example the Deep One that
     * Cthylla's Reckoning sends to ambush the nearest investigator).
     */
    /**
     * Opens one gate on {@code locationId} for a monster Reckoning.
     *
     * <p>{@link #openOneGateFromStack()} places a gate on the city printed on the token, which is the
     * behaviour mythos text needs. The Dunwich Horror's Reckoning instead opens the gate where the
     * monster stands, so the drawn portal is re-pointed at that location.
     */
    private void openOneGateAt(String locationId) {
        if (locationId == null || locationId.isBlank() || depo == null) {
            return;
        }
        Portal next = depo.acquirePortal();
        if (next == null) {
            return;
        }
        // A gate is positioned by its cityId, so re-pointing the drawn token is enough.
        next.setCityId(locationId.trim());
        state.getVisiblePortals().add(next);
        logger.info("Gate opened at {} by monster reckoning", locationId);
    }

    private void spawnBoardMonsterAtMonster(String monsterKey, BoardMonster monster) {
        if (monsterKey == null || monsterKey.isBlank() || monster == null) {
            return;
        }
        String loc = monster.getLocationId();
        if (loc == null || loc.isBlank()) {
            return;
        }
        spawnBoardMonster(loc, monsterKey.trim(), Math.max(1, investigatorCount()));
    }

    private void spawnEpicMonsterByName(String epicKey, String locationId) {
        if (epicKey == null || epicKey.isBlank() || monsterService == null || locationId == null) {
            return;
        }
        String key = epicKey.trim().toLowerCase(Locale.ROOT);
        String definitionId = monsterService.getEpicMonsters().stream()
                .filter(m -> m.getName() != null && key.equals(m.getName().trim().toLowerCase(Locale.ROOT)))
                .map(Monster::getId)
                .findFirst()
                .orElse(null);
        if (definitionId != null) {
            spawnBoardMonster(locationId, definitionId, agents != null ? agents.size() : 1);
        }
    }

    private void fillAssetReserveFromDeck(int count) {
        List<String> reserve = state.getReserveAssetIds();
        if (reserve == null) {
            reserve = new ArrayList<>();
            state.setReserveAssetIds(reserve);
        }
        for (int i = 0; i < Math.max(0, count); i++) {
            if (depo == null) {
                break;
            }
            Asset asset = depo.acquireAsset();
            if (asset != null && asset.getId() != null && !asset.getId().isBlank()) {
                reserve.add(asset.getId().trim());
            }
        }
    }

    private void discardActiveMythosProcess(EhState.ActiveMythosProcess process) {
        if (process == null) {
            return;
        }
        state.getActiveMythosProcesses().remove(process);
        refreshMythosProcessRestrictions();
    }

    private void refreshMythosProcessRestrictions() {
        boolean rest = false;
        boolean reserve = false;
        boolean gatesClose = false;
        for (EhState.ActiveMythosProcess process : state.getActiveMythosProcesses()) {
            String text = process.getTextEffect();
            if (text != null) {
                if (text.contains("rest_forbidden")) {
                    rest = true;
                }
                if (text.contains("reserve_forbidden")) {
                    reserve = true;
                }
            }
            String rumorKey = process.getRumorKey();
            if (rumorKey != null && "non_closeable_gates".equalsIgnoreCase(rumorKey.trim())) {
                gatesClose = true;
            }
        }
        state.setMythosRestForbidden(rest);
        state.setMythosReserveForbidden(reserve);
        state.setMythosGatesCloseForbidden(gatesClose);
    }

    private List<GamePlayer> investigatorsAtLocation(String locationId) {
        List<GamePlayer> out = new ArrayList<>();
        if (agents == null || locationId == null || locationId.isBlank()) {
            return out;
        }
        String want = locationService != null
                ? locationService.resolveBoardLocationId(locationId)
                : locationId.trim();
        for (GamePlayer agent : agents) {
            if (agent == null || agent.getLocation() == null) {
                continue;
            }
            String at = locationService != null
                    ? locationService.resolveBoardLocationId(agent.getLocation())
                    : agent.getLocation().trim();
            if (want != null && want.equals(at)) {
                out.add(agent);
            }
        }
        return out;
    }

    private int runReckoningSkillTest(GamePlayer agent, String skill) {
        if (agent == null || skill == null || skill.isBlank()) {
            return 0;
        }
        if (state.isMythosReckoningForceOnes()) {
            return 0;
        }
        int dice = Math.max(1, resolveSkillDiceFor(agent, skill.trim().toLowerCase(Locale.ROOT)));
        SkillCheckService checker = skillCheckService != null ? skillCheckService : new SkillCheckService();
        return checker.roll(dice).successes();
    }

    private Optional<Condition> resolveCondition(String conditionId) {
        if (conditionService == null || conditionId == null || conditionId.isBlank()) {
            return Optional.empty();
        }
        return conditionService.getConditions().stream()
                .filter(c -> conditionId.equals(c.getId()))
                .findFirst();
    }

    private boolean isAllyAssetId(String assetId) {
        if (assetId == null || assetId.isBlank() || assetService == null) {
            return false;
        }
        return assetService.getAssets().stream()
                .filter(a -> assetId.equals(a.getId()))
                .findFirst()
                .map(a -> a.getClassification() != null
                        && "ally".equalsIgnoreCase(a.getClassification().trim()))
                .orElse(false);
    }

    private void returnAssetToDepo(String assetId) {
        if (depo == null || assetService == null || assetId == null || assetId.isBlank()) {
            return;
        }
        assetService.getAssets().stream()
                .filter(a -> assetId.equals(a.getId()))
                .findFirst()
                .ifPresent(depo::returnAsset);
    }

    private boolean isCultistMonster(String definitionId) {
        if (definitionId == null || definitionId.isBlank() || monsterService == null) {
            return false;
        }
        return monsterService.getNormalMonsters().stream()
                .filter(m -> definitionId.equals(m.getId()))
                .map(Monster::getName)
                .anyMatch(name -> name != null && "cultist".equalsIgnoreCase(name.trim()));
    }

    private void playMonsterReckoningOnly(List<String> log) {
        ReckoningExecutor executor = reckoningExecutor != null ? reckoningExecutor : new ReckoningExecutor();
        ReckoningGameOps ops = createReckoningGameOps();
        for (BoardMonster boardMonster : new ArrayList<>(state.getBoardMonsters())) {
            if (boardMonster == null || boardMonster.isDefeated()) {
                continue;
            }
            String reckoning = resolveMonsterReckoningText(boardMonster.getDefinitionId());
            if (reckoning != null && !reckoning.isBlank()) {
                executor.executeMonsterReckoning(boardMonster, reckoning, ops, log);
            }
        }
    }

    private void playProcessReckoningOnly(List<String> log) {
        ReckoningExecutor executor = reckoningExecutor != null ? reckoningExecutor : new ReckoningExecutor();
        ReckoningGameOps ops = createReckoningGameOps();
        MythosRumorResolver.Ops rumorOps = createMythosRumorOps();
        for (EhState.ActiveMythosProcess process : new ArrayList<>(state.getActiveMythosProcesses())) {
            String effect = process.getReckoningEffect();
            if (effect != null && !effect.isBlank()) {
                executor.executeProcessReckoning(process, effect, ops, log);
            }
            MythosRumorResolver.executeOnTokenEnds(process, executor, ops, rumorOps, log);
        }
    }

    private void playAncientOneReckoningOnly(List<String> log) {
        if (state.getAncientOneId() == null || state.getAncientOneId().isBlank() || ancientOneService == null) {
            return;
        }
        ancientOneService.getAncientOnes().stream()
                .filter(a -> state.getAncientOneId().equals(a.getId()))
                .findFirst()
                .ifPresent(ao -> {
                    ReckoningExecutor executor = reckoningExecutor != null
                            ? reckoningExecutor
                            : new ReckoningExecutor();
                    String reckoning = ao.getReckoning();
                    if (reckoning != null && !reckoning.isBlank()) {
                        executor.executeAncientOneReckoning(reckoning, createReckoningGameOps(), log);
                    } else {
                        log.add("reckoning:ancient_one:" + ao.getId() + ":noop");
                    }
                });
    }
/**
     * Reckoning step «имущество» — Spec/0_EH_rules.txt L873–874 places it after Process mythos and
     * before investigator conditions. Resolves reckoning text of every asset held by any investigator.
     */
    private void playAssetReckoningOnly(ReckoningExecutor executor, ReckoningGameOps ops, List<String> log) {
        if (agents == null) {
            return;
        }
        for (GamePlayer agent : agents) {
            if (agent == null || agent.getAssets() == null || agent.getAssets().isEmpty()) {
                continue;
            }
            executor.executeAssetReckoning(agent, new ArrayList<>(agent.getAssets()), ops, log);
        }
    }

    /**
     * Reckoning order (Spec/0_EH_rules.txt L873–874):
     * monsters → Ancient One sheet → Process mythos → <b>assets</b> → investigator conditions.
     */
    private void playMythosReckoning(List<String> log) {
        playMonsterReckoningOnly(log);
        playAncientOneReckoningOnly(log);
        playProcessReckoningOnly(log);
        ReckoningExecutor executor = reckoningExecutor != null ? reckoningExecutor : new ReckoningExecutor();
        ReckoningGameOps ops = createReckoningGameOps();
        playAssetReckoningOnly(executor, ops, log);
        if (agents != null) {
            for (GamePlayer agent : agents) {
                if (agent == null || agent.getConditionIds() == null) {
                    continue;
                }
                for (String conditionId : new ArrayList<>(agent.getConditionIds())) {
                    if (!conditionHasReckoning(conditionId)) {
                        continue;
                    }
                    resolveCondition(conditionId).ifPresent(c ->
                            executor.executeConditionReckoning(agent, c, ops, log));
                }
            }
        }
        state.setMythosReckoningForceOnes(false);
        log.add("reckoning");
    }

    private String pickRandomClueIdForInvestigator() {
        return randomClueIdForInvestigator();
    }

    private boolean conditionHasReckoning(String conditionId) {
        if (conditionService == null || conditionId == null || conditionId.isBlank()) {
            return false;
        }
        return conditionService.getConditions().stream()
                .filter(c -> conditionId.equals(c.getId()))
                .findFirst()
                .map(c -> isNonBlank(c.getReckoningtest())
                        || isNonBlank(c.getReckoningchoice())
                        || isNonBlank(c.getReckoningsuccess())
                        || isNonBlank(c.getReckoningfailure())
                        || isNonBlank(c.getReckoningfinal()))
                .orElse(false);
    }

    private static boolean isNonBlank(String value) {
        return value != null && !value.isBlank();
    }

    private String resolveMonsterReckoningText(String definitionId) {
        if (definitionId == null || definitionId.isBlank() || monsterService == null) {
            return null;
        }
        String reckoning = monsterService.getNormalMonsters().stream()
                .filter(m -> definitionId.equals(m.getId()))
                .map(Monster::getReckoning)
                .filter(EhLogic::isNonBlank)
                .findFirst()
                .orElse(null);
        if (reckoning != null) {
            return reckoning;
        }
        return monsterService.getEpicMonsters().stream()
                .filter(m -> definitionId.equals(m.getId()))
                .map(Monster::getReckoning)
                .filter(EhLogic::isNonBlank)
                .findFirst()
                .orElse(null);
    }

    private void monsterSurgeFromMythos(int monstersPerMatchingGate, List<String> log) {
        List<String> gateLocations = portalLocationsMatchingCurrentOmen();
        if (gateLocations.isEmpty()) {
            openGatesFromMythos(1);
            log.add("surge:fallback_open_gate");
            return;
        }
        int perGate = Math.max(0, monstersPerMatchingGate);
        int total = gateLocations.size() * perGate;
        int players = agents != null ? agents.size() : 1;
        for (int i = 0; i < total; i++) {
            String locationId = gateLocations.get(i % gateLocations.size());
            String monsterId = pickRandomNormalMonsterId();
            if (monsterId != null) {
                spawnBoardMonster(locationId, monsterId, players);
            }
        }
        log.add("surge:" + perGate + "x" + gateLocations.size());
    }

    private String pickRandomNormalMonsterId() {
        if (monsterService == null) {
            return "monster11";
        }
        List<Monster> normals = monsterService.getNormalMonsters();
        if (normals == null || normals.isEmpty()) {
            return "monster11";
        }
        return normals.get(new java.security.SecureRandom().nextInt(normals.size())).getId();
    }

    private List<String> portalLocationsMatchingCurrentOmen() {
        List<String> out = new ArrayList<>();
        for (Portal portal : state.getVisiblePortals()) {
            if (portal == null || portal.getCityId() == null || portal.getCityId().isBlank()) {
                continue;
            }
            if (OmenTrack.symbolsMatch(resolvePortalOmen(portal), state.getCurrentOmen())) {
                out.add(portal.getCityId().trim());
            }
        }
        return out;
    }

    private void applyAdvanceOmenAndDoom() {
        rotateOmen();
        int matchingGates = countPortalsMatchingCurrentOmen();
        if (matchingGates > 0) {
            state.setDoom(Math.min(state.getMaxDoom(), state.getDoom() + matchingGates));
        }
        logger.info(
                "Omen advanced: trackIndex={} symbol={} matchingGates={} doom={}/{}",
                state.getCurrentOmenTrackIndex(),
                state.getCurrentOmen(),
                matchingGates,
                state.getDoom(),
                state.getMaxDoom());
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

    private void finishGame(String result, String prompt) {
        state.setGameResult(result);
        state.setLastPrompt(prompt);
        state.setStatus(EhStatus.FINISHED);
    }

    private void rotateOmen() {
        state.setCurrentOmenTrackIndex(OmenTrack.advanceIndex(state.getCurrentOmenTrackIndex()));
    }

    private int countPortalsMatchingCurrentOmen() {
        String omen = state.getCurrentOmen();
        int count = 0;
        for (Portal portal : state.getVisiblePortals()) {
            if (portal != null && OmenTrack.symbolsMatch(resolvePortalOmen(portal), omen)) {
                count++;
            }
        }
        return count;
    }

    /** Gate symbol from portal data ({@code portals.properties} {@code *.omen}). */
    private String resolvePortalOmen(Portal portal) {
        if (portal.getOmen() != null && !portal.getOmen().isBlank()) {
            return OmenTrack.normalizeSymbol(portal.getOmen());
        }
        if (portalService != null && portal.getCityId() != null) {
            String city = portal.getCityId().trim().toLowerCase(Locale.ROOT);
            for (Portal template : portalService.getPortals()) {
                if (template.getCityId() != null
                        && city.equals(template.getCityId().trim().toLowerCase(Locale.ROOT))) {
                    return OmenTrack.normalizeSymbol(template.getOmen());
                }
            }
        }
        return "red";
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

    public void setCombatEncounterService(CombatEncounterService combatEncounterService) {
        this.combatEncounterService = combatEncounterService;
    }

    public void setMythosResolver(MythosResolver mythosResolver) {
        this.mythosResolver = mythosResolver;
    }

    public void setMythosTextExecutor(MythosTextExecutor mythosTextExecutor) {
        this.mythosTextExecutor = mythosTextExecutor;
    }

    public void setReckoningExecutor(ReckoningExecutor reckoningExecutor) {
        this.reckoningExecutor = reckoningExecutor;
    }

    public void setSearchContactService(SearchContactService searchContactService) {
        this.searchContactService = searchContactService;
    }

    public void setSearchContactRuleService(SearchContactRuleService searchContactRuleService) {
        this.searchContactRuleService = searchContactRuleService;
    }

    public void setContactDeckService(ContactDeckService contactDeckService) {
        this.contactDeckService = contactDeckService;
    }

    public void setLocationContactRuleService(LocationContactRuleService locationContactRuleService) {
        this.locationContactRuleService = locationContactRuleService;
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

    private EhDecision buildMythosPhaseDecision(GamePlayer chooser) {
        if (pendingMythosChoice == null) {
            return EhDecision.autoProgress(1000);
        }
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("phase", "mythos_choice");
        ctx.put("mythosCardId", pendingMythosCard != null ? pendingMythosCard.getId() : null);
        ctx.put("mythosCardName", pendingMythosCard != null ? pendingMythosCard.getName() : null);
        ctx.put("choiceKind", pendingMythosChoice.kind().name());
        putInvestigatorConsoleSnapshot(chooser, ctx);
        List<String> options = buildMythosChoiceOptions(chooser);
        Interraction interraction = new Interraction(
                "interaction.mythos.title",
                "interaction.mythos.choose",
                options,
                ctx);
        state.setActiveAgentId(chooser.getId());
        state.setLastPrompt(interraction.getPrompt());
        return EhDecision.waitForInput(chooser.getId(), interraction, NEXT_CYCLE_DELAY_MS);
    }

    private List<String> buildMythosChoiceOptions(GamePlayer chooser) {
        if (pendingMythosChoice == null) {
            return List.of(CANCEL);
        }
        return switch (pendingMythosChoice.kind()) {
            case OPTIONAL -> List.of(MYTHOS_OPTIONAL_DECLINE, MYTHOS_OPTIONAL_ACCEPT);
            case SELECT -> buildMythosSelectOptions(pendingMythosChoice.selectOptions());
            case PICK_GATE -> buildMythosGateOptions();
            case PICK_MONSTER -> buildMythosMonsterOptions();
            case PICK_INVESTIGATOR -> buildMythosInvestigatorOptions(chooser);
        };
    }

    private List<String> buildMythosSelectOptions(List<String> dslOptions) {
        List<String> out = new ArrayList<>();
        out.add(CANCEL);
        for (String opt : dslOptions) {
            if ("group_spend_half_IC_clues".equalsIgnoreCase(opt)
                    && !canGroupSpendHalfInvestigatorClues()) {
                continue;
            }
            out.add(MYTHOS_SELECT_PREFIX + opt);
        }
        return out;
    }

    private List<String> buildMythosGateOptions() {
        List<String> out = new ArrayList<>();
        out.add(CANCEL);
        for (String loc : allGateLocationIds()) {
            out.add(MYTHOS_PICK_GATE_PREFIX + loc);
        }
        return out;
    }

    private List<String> buildMythosMonsterOptions() {
        List<String> out = new ArrayList<>();
        out.add(CANCEL);
        for (BoardMonster m : listActiveBoardMonsters()) {
            out.add(MYTHOS_PICK_MONSTER_PREFIX + m.getInstanceId());
        }
        return out;
    }

    private List<String> buildMythosInvestigatorOptions(GamePlayer lead) {
        List<String> out = new ArrayList<>();
        out.add(CANCEL);
        if (agents == null) {
            return out;
        }
        for (GamePlayer agent : agents) {
            if (agent != null && !agent.getId().equals(lead.getId())) {
                out.add(MYTHOS_PICK_INVESTIGATOR_PREFIX + agent.getId());
            }
        }
        if (out.size() == 1 && !agents.isEmpty()) {
            out.add(MYTHOS_PICK_INVESTIGATOR_PREFIX + agents.get(0).getId());
        }
        return out;
    }

    private boolean canGroupSpendHalfInvestigatorClues() {
        int need = (investigatorCount() + 1) / 2;
        int total = 0;
        if (agents == null) {
            return false;
        }
        for (GamePlayer agent : agents) {
            if (agent != null && agent.getClues() != null) {
                total += agent.getClues().size();
            }
        }
        return total >= need;
    }

    private boolean tryGroupSpendHalfInvestigatorClues() {
        int need = (investigatorCount() + 1) / 2;
        if (!canGroupSpendHalfInvestigatorClues()) {
            return false;
        }
        return spendInvestigatorCluesTotal(need);
    }

    private boolean tryGroupSpendHalfCluesMinusHealthTokens(int healthTokens) {
        int need = Math.max(0, (investigatorCount() + 1) / 2 - Math.max(0, healthTokens));
        if (need == 0) {
            return true;
        }
        int total = 0;
        if (agents != null) {
            for (GamePlayer agent : agents) {
                if (agent != null && agent.getClues() != null) {
                    total += agent.getClues().size();
                }
            }
        }
        if (total < need) {
            return false;
        }
        return spendInvestigatorCluesTotal(need);
    }

    private MythosRumorResolver.Ops createMythosRumorOps() {
        return new MythosRumorResolver.Ops() {
            @Override
            public int runSkillTest(GamePlayer agent, String skill) {
                return EhLogic.this.runReckoningSkillTest(agent, skill);
            }

            @Override
            public boolean tryGroupSpendHalfInvestigatorClues() {
                return EhLogic.this.tryGroupSpendHalfInvestigatorClues();
            }

            @Override
            public boolean tryGroupSpendHalfCluesMinusHealthTokens(int healthTokensOnCard) {
                return EhLogic.this.tryGroupSpendHalfCluesMinusHealthTokens(healthTokensOnCard);
            }

            @Override
            public void solveProcess(EhState.ActiveMythosProcess process, List<String> log) {
                EhLogic.this.solveActiveMythosProcess(process, log);
            }

            @Override
            public void investigatorsLose(String reason) {
                finishGame("defeat", reason != null ? reason : "Investigators lose.");
            }
        };
    }

    private void solveActiveMythosProcess(EhState.ActiveMythosProcess process, List<String> log) {
        if (process == null) {
            return;
        }
        String rumorLoc = process.getRumorLocationId();
        String mythosId = process.getMythosCardId();
        state.getActiveMythosProcesses().remove(process);
        if (rumorLoc != null && !rumorLoc.isBlank()) {
            String resolved = locationService != null
                    ? locationService.resolveBoardLocationId(rumorLoc)
                    : rumorLoc.trim();
            state.getRumorTokens().removeIf(r ->
                    r != null && resolved != null && resolved.equals(
                            locationService != null
                                    ? locationService.resolveBoardLocationId(r.getLocationId())
                                    : r.getLocationId()));
        } else if (mythosId != null) {
            state.getRumorTokens().removeIf(r -> r != null && mythosId.equals(r.getRumorKey()));
        }
        refreshMythosProcessRestrictions();
        if (log != null) {
            log.add("rumor:solved:" + mythosId);
        }
    }

    private Optional<EhState.ActiveMythosProcess> activeRumorProcessForAgent(GamePlayer agent) {
        if (agent == null) {
            return Optional.empty();
        }
        for (EhState.ActiveMythosProcess process : state.getActiveMythosProcesses()) {
            if (!MythosRumorResolver.hasResolvableRumorEncounter(process)) {
                continue;
            }
            if (agentMatchesRumorContact(agent, process)) {
                return Optional.of(process);
            }
        }
        return Optional.empty();
    }

    private boolean agentMatchesRumorContact(GamePlayer agent, EhState.ActiveMythosProcess process) {
        String contact = process.getContactSpec().trim();
        String at = resolveBoardLocationId(agent.getLocation());
        if (contact.startsWith("select(")) {
            String rumorLoc = process.getRumorLocationId();
            return rumorLoc != null && at.equals(resolveBoardLocationId(rumorLoc));
        }
        if ("expedition_location".equalsIgnoreCase(contact)) {
            String exp = state.getCurrentExpeditionLocation();
            return exp != null && !exp.isBlank() && at.equals(resolveBoardLocationId(exp));
        }
        String boardLoc = contact;
        int colon = contact.indexOf(':');
        if (colon > 0) {
            boardLoc = contact.substring(0, colon).trim();
        }
        return at.equals(resolveBoardLocationId(boardLoc));
    }

    private boolean hasGateAtLocation(String locationId) {
        if (locationId == null || locationId.isBlank() || state.getVisiblePortals() == null) {
            return false;
        }
        String want = resolveBoardLocationId(locationId);
        for (Portal portal : state.getVisiblePortals()) {
            if (portal != null && portal.getCityId() != null
                    && want.equals(resolveBoardLocationId(portal.getCityId()))) {
                return true;
            }
        }
        return false;
    }

    private boolean closeGateAtBoardLocation(String locationId) {
        if (state.isMythosGatesCloseForbidden() || locationId == null || locationId.isBlank()) {
            return false;
        }
        String want = resolveBoardLocationId(locationId);
        Portal found = null;
        for (Portal portal : state.getVisiblePortals()) {
            if (portal != null && portal.getCityId() != null
                    && want.equals(resolveBoardLocationId(portal.getCityId()))) {
                found = portal;
                break;
            }
        }
        if (found == null) {
            return false;
        }
        state.getVisiblePortals().remove(found);
        if (depo != null) {
            depo.returnPortal(found);
        }
        return true;
    }

    private boolean resolveRumorAnotherWorldContact(
            GamePlayer agent,
            EhState.ActiveMythosProcess process,
            List<String> rumorLog) {
        if (agent == null || process == null || contactDeckService == null || locationContactRuleService == null) {
            return false;
        }
        String spec = process.getContactSpec();
        if (!MythosRumorResolver.isContactAnother(spec)) {
            return false;
        }
        String boardLoc = MythosRumorResolver.contactBoardLocation(spec);
        if (!resolveBoardLocationId(agent.getLocation()).equals(resolveBoardLocationId(boardLoc))) {
            rumorLog.add("rumor:another:wrong_location");
            return false;
        }
        if (!hasGateAtLocation(agent.getLocation())) {
            rumorLog.add("rumor:another:no_gate");
            return false;
        }
        String deckKey = MythosRumorResolver.contactDeckKey(spec);
        ContactDeckService.ContactDraw draw =
                contactDeckService.drawFromDeckKey(deckKey, new java.security.SecureRandom());
        state.setLastLocationContactDeckKey(draw.deckKey());
        state.setLastLocationContactId(draw.contactId());
        state.setLastLocationContactAssetPath(draw.assetPath());
        String contactNote = " Rumor another-world " + draw.deckKey() + "/" + draw.contactId() + ".";
        String boardSpace = locationService.findById(agent.getLocation())
                .map(Location::getSpace)
                .map(EhLogic::normalizeContactSpace)
                .orElse("");
        Optional<SearchContactDefinition> rule = locationContactRuleService.findRule(
                draw.deckKey(), draw.contactId(), boardLoc, boardSpace);
        if (rule.isEmpty()) {
            rumorLog.add("rumor:another:no_rule");
            return false;
        }
        String processId = process.getMythosCardId();
        pendingRumorMythosProcess = process;
        pendingRumorProcess = process;
        pendingRumorLog = rumorLog;
        boolean advance = applyContactSkillRule(
                agent,
                boardLoc,
                null,
                contactNote,
                rule.get(),
                draw.deckKey(),
                draw.contactId(),
                "rumor_another");
        rumorLog.add("rumor:another:contact:" + draw.contactId());
        if (pendingRumorChoice != null || hasPendingContactChoiceFor(agent)) {
            return true;
        }
        if (!advance) {
            return true;
        }
        if (pendingRumorMythosProcess != null
                && pendingRumorMythosProcess.getMythosCardId().equals(processId)) {
            pendingRumorMythosProcess = null;
        }
        pendingRumorProcess = null;
        pendingRumorLog = null;
        return false;
    }

    private boolean beginRumorEncounter(
            GamePlayer agent, EhState.ActiveMythosProcess process, List<String> rumorLog) {
        pendingRumorProcess = process;
        pendingRumorLog = rumorLog != null ? rumorLog : new ArrayList<>();
        rumorContactSelectResolved = false;
        rumorTestPassed = null;
        return advanceRumorEncounter(agent);
    }

    private boolean advanceRumorEncounter(GamePlayer agent) {
        EhState.ActiveMythosProcess process = pendingRumorProcess;
        if (process == null || agent == null) {
            return false;
        }
        List<String> log = pendingRumorLog != null ? pendingRumorLog : new ArrayList<>();
        MythosRumorResolver.Ops ops = createMythosRumorOps();

        String contact = process.getContactSpec();
        if (contact != null
                && MythosRumorResolver.isSelectExpr(contact)
                && !rumorContactSelectResolved) {
            pendingRumorChoice = RumorPendingChoice.select(
                    agent.getId(), MythosRumorResolver.parseSelectOptions(contact));
            return true;
        }

        if (rumorTestPassed == null) {
            String test = process.getTestSkill();
            if (test != null && !test.isBlank()) {
                int successes = ops.runSkillTest(agent, test.trim());
                log.add("rumor:test:" + test + "=" + successes);
                rumorTestPassed = successes > 0;
                if (!rumorTestPassed) {
                    clearRumorEncounterState();
                    return false;
                }
            } else {
                rumorTestPassed = true;
            }
        }

        return offerRumorOnSuccessChoice(agent, process, ops, log);
    }

    private boolean offerRumorOnSuccessChoice(
            GamePlayer agent,
            EhState.ActiveMythosProcess process,
            MythosRumorResolver.Ops ops,
            List<String> log) {
        String onSuccess = process.getOnSuccess();
        if (onSuccess == null || onSuccess.isBlank()) {
            clearRumorEncounterState();
            return false;
        }
        Optional<String> optionalInner = MythosRumorResolver.parseOptionalInner(onSuccess);
        if (optionalInner.isPresent()) {
            pendingRumorChoice = RumorPendingChoice.optional(agent.getId(), optionalInner.get());
            return true;
        }
        if (MythosRumorResolver.isSelectExpr(onSuccess)) {
            pendingRumorChoice = RumorPendingChoice.select(
                    agent.getId(), MythosRumorResolver.parseSelectOptions(onSuccess));
            return true;
        }
        if (MythosRumorResolver.applySpendToken(onSuccess.trim(), process, ops, log)) {
            ops.solveProcess(process, log);
        }
        clearRumorEncounterState();
        return false;
    }

    private boolean beginRumorClueOrCloseGateChoice(GamePlayer agent, StringBuilder notes) {
        pendingRumorChoice = RumorPendingChoice.clueOrCloseGate(agent.getId());
        if (pendingRumorProcess == null) {
            pendingRumorProcess = pendingRumorMythosProcess;
        }
        notes.append(" Выберите: закрыть врата (снять слух) или взять улику.");
        return true;
    }

    private void handleRumorChoice(GamePlayer agent, String choice) {
        if (pendingRumorChoice == null || !pendingRumorChoice.agentId().equals(agent.getId())) {
            return;
        }
        RumorPendingChoice pending = pendingRumorChoice;
        EhState.ActiveMythosProcess process =
                pendingRumorProcess != null ? pendingRumorProcess : pendingRumorMythosProcess;
        List<String> log = pendingRumorLog != null ? pendingRumorLog : new ArrayList<>();
        MythosRumorResolver.Ops ops = createMythosRumorOps();

        if (CANCEL.equalsIgnoreCase(choice)) {
            pendingRumorChoice = null;
            pendingRumorMythosProcess = null;
            clearRumorEncounterState();
            state.setLastPrompt("Rumor choice cancelled.");
            state.setLastSelectedAction("CANCEL");
            advanceEncounterQueue();
            return;
        }

        boolean solved = false;
        switch (pending.kind()) {
            case OPTIONAL -> {
                if (RUMOR_OPTIONAL_ACCEPT.equalsIgnoreCase(choice)) {
                    if (!canAffordRumorSpendToken(pending.innerExpr(), process)) {
                        state.setLastPrompt("interaction.contact.invalidChoice");
                        state.setLastSelectedAction("INVALID");
                        return;
                    }
                    if (MythosRumorResolver.applySpendToken(pending.innerExpr(), process, ops, log)) {
                        ops.solveProcess(process, log);
                        solved = true;
                        log.add("optional:accepted");
                    } else {
                        log.add("optional:cannot_afford");
                    }
                } else if (RUMOR_OPTIONAL_DECLINE.equalsIgnoreCase(choice)) {
                    log.add("optional:declined");
                } else {
                    state.setLastPrompt("interaction.contact.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
            }
            case SELECT -> {
                if (!choice.startsWith(RUMOR_SELECT_PREFIX)) {
                    state.setLastPrompt("interaction.contact.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                String opt = choice.substring(RUMOR_SELECT_PREFIX.length()).trim();
                if (!canAffordRumorSpendToken(opt, process)) {
                    state.setLastPrompt("interaction.contact.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                if (MythosRumorResolver.applySpendToken(opt, process, ops, log)) {
                    ops.solveProcess(process, log);
                    solved = true;
                    log.add("select:" + opt);
                }
                if (process != null
                        && process.getContactSpec() != null
                        && MythosRumorResolver.isSelectExpr(process.getContactSpec())) {
                    rumorContactSelectResolved = true;
                }
            }
            case CLUE_OR_CLOSE_GATE -> {
                StringBuilder notes = new StringBuilder();
                if (RUMOR_CLOSE_GATE.equalsIgnoreCase(choice)) {
                    if (closeGateAtBoardLocation(agent.getLocation())) {
                        notes.append(" Врата закрыты.");
                        EhState.ActiveMythosProcess rumor = pendingRumorMythosProcess;
                        if (rumor != null) {
                            ops.solveProcess(rumor, log);
                            solved = true;
                        }
                    }
                } else if (RUMOR_GAIN_CLUE.equalsIgnoreCase(choice)) {
                    applyGrantInvestigatorClue(agent, "random", notes);
                    log.add("rumor:clue_instead_of_gate");
                } else {
                    state.setLastPrompt("interaction.contact.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                pendingRumorMythosProcess = null;
                state.setLastPrompt(state.getLastPrompt() + notes);
            }
            default -> {
            }
        }

        pendingRumorChoice = null;
        state.setLastSelectedAction(choice);
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }

        if (pending.kind() == RumorChoiceKind.CLUE_OR_CLOSE_GATE) {
            finishRumorEncounter(agent, process, log, solved);
            advanceEncounterQueue();
            return;
        }

        if (pending.kind() == RumorChoiceKind.OPTIONAL || pending.kind() == RumorChoiceKind.SELECT) {
            finishRumorEncounter(agent, process, log, solved);
            advanceEncounterQueue();
        }
    }

    private void finishRumorEncounter(
            GamePlayer agent,
            EhState.ActiveMythosProcess process,
            List<String> log,
            boolean solved) {
        String id = process != null ? process.getMythosCardId() : "?";
        String loc = agent != null ? agent.getLocation() : "?";
        if (solved) {
            state.setLastPrompt("Rumor solved at " + loc + ": " + id + " (" + String.join(", ", log) + ").");
        } else {
            state.setLastPrompt("Rumor encounter at " + loc + " failed or declined: " + id
                    + " (" + String.join(", ", log) + ").");
        }
        clearRumorEncounterState();
    }

    private void clearRumorEncounterState() {
        pendingRumorChoice = null;
        pendingRumorProcess = null;
        pendingRumorLog = null;
        rumorContactSelectResolved = false;
        rumorTestPassed = null;
    }

    private boolean canAffordRumorSpendToken(String token, EhState.ActiveMythosProcess process) {
        if (token == null || token.isBlank()) {
            return false;
        }
        String key = token.trim();
        if ("spend_half_IC_clues_then_discard".equalsIgnoreCase(key)) {
            return canGroupSpendHalfInvestigatorClues();
        }
        if ("spend_half_IC_clues_minus_health_tokens_then_discard".equalsIgnoreCase(key)) {
            int health = process != null ? process.getHealthTokens() : 0;
            int need = Math.max(0, (investigatorCount() + 1) / 2 - Math.max(0, health));
            if (need == 0) {
                return true;
            }
            int total = 0;
            if (agents != null) {
                for (GamePlayer agent : agents) {
                    if (agent != null && agent.getClues() != null) {
                        total += agent.getClues().size();
                    }
                }
            }
            return total >= need;
        }
        return false;
    }

    private EhDecision buildRumorChoiceDecision(GamePlayer chooser) {
        EhState.ActiveMythosProcess process =
                pendingRumorProcess != null ? pendingRumorProcess : pendingRumorMythosProcess;
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("phase", "rumor_choice");
        ctx.put("rumorMythosCardId", process != null ? process.getMythosCardId() : null);
        ctx.put("choiceKind", pendingRumorChoice.kind().name());
        putInvestigatorConsoleSnapshot(chooser, ctx);
        List<String> options = buildRumorChoiceOptions(chooser, process);
        Interraction interraction = new Interraction(
                "interaction.rumor.title",
                "interaction.rumor.choose",
                options,
                ctx);
        state.setActiveAgentId(chooser.getId());
        state.setLastPrompt(interraction.getPrompt());
        return EhDecision.waitForInput(chooser.getId(), interraction, NEXT_CYCLE_DELAY_MS);
    }

    private List<String> buildRumorChoiceOptions(GamePlayer chooser, EhState.ActiveMythosProcess process) {
        if (pendingRumorChoice == null) {
            return List.of(CANCEL);
        }
        return switch (pendingRumorChoice.kind()) {
            case OPTIONAL -> List.of(RUMOR_OPTIONAL_DECLINE, RUMOR_OPTIONAL_ACCEPT);
            case SELECT -> buildRumorSelectOptions(pendingRumorChoice.selectOptions(), process);
            case CLUE_OR_CLOSE_GATE -> List.of(CANCEL, RUMOR_CLOSE_GATE, RUMOR_GAIN_CLUE);
        };
    }

    private List<String> buildRumorSelectOptions(List<String> dslOptions, EhState.ActiveMythosProcess process) {
        List<String> out = new ArrayList<>();
        out.add(CANCEL);
        if (dslOptions != null) {
            for (String opt : dslOptions) {
                if (canAffordRumorSpendToken(opt, process)) {
                    out.add(RUMOR_SELECT_PREFIX + opt);
                }
            }
        }
        return out;
    }

    private void autoApplyPendingRumorChoice(GamePlayer agent) {
        if (pendingRumorChoice == null) {
            return;
        }
        EhState.ActiveMythosProcess process =
                pendingRumorProcess != null ? pendingRumorProcess : pendingRumorMythosProcess;
        String auto = switch (pendingRumorChoice.kind()) {
            case OPTIONAL -> canAffordRumorSpendToken(pendingRumorChoice.innerExpr(), process)
                    ? RUMOR_OPTIONAL_ACCEPT
                    : RUMOR_OPTIONAL_DECLINE;
            case SELECT -> {
                List<String> opts = buildRumorSelectOptions(pendingRumorChoice.selectOptions(), process);
                yield opts.stream().filter(o -> !CANCEL.equals(o)).findFirst().orElse(CANCEL);
            }
            case CLUE_OR_CLOSE_GATE -> hasGateAtLocation(agent.getLocation())
                    ? RUMOR_CLOSE_GATE
                    : RUMOR_GAIN_CLUE;
        };
        handleRumorChoice(agent, auto);
    }

    private String resolveBoardLocationId(String locationId) {
        if (locationId == null || locationId.isBlank()) {
            return "";
        }
        return locationService != null
                ? locationService.resolveBoardLocationId(locationId)
                : locationId.trim();
    }

    private void notifyMonsterDefeatedForMythos(GamePlayer agent, BoardMonster monster) {
        if (monster == null) {
            return;
        }
        String epicName = resolveMonsterEpicName(monster.getDefinitionId());
        if (epicName != null) {
            for (EhState.ActiveMythosProcess process : new ArrayList<>(state.getActiveMythosProcesses())) {
                if (MythosRumorResolver.epicDefeatSolvesProcess(epicName, process)) {
                    solveActiveMythosProcess(process, null);
                    return;
                }
            }
        }
        if (agent == null) {
            return;
        }
        String monsterLoc = resolveBoardLocationId(monster.getLocationId());
        for (EhState.ActiveMythosProcess process : new ArrayList<>(state.getActiveMythosProcesses())) {
            if (process.getOnDefeatMonster() == null || process.getOnDefeatMonster().isBlank()) {
                continue;
            }
            String rumorLoc = process.getRumorLocationId();
            if (rumorLoc == null || !monsterLoc.equals(resolveBoardLocationId(rumorLoc))) {
                continue;
            }
            if (!agentMatchesRumorContact(agent, process)) {
                continue;
            }
            List<String> log = new ArrayList<>();
            MythosRumorResolver.handleOnDefeatMonster(agent, monster, process, createOnDefeatMonsterOps(), log);
            if (!log.isEmpty()) {
                logger.info("Mythos ondefeatmonster {}: {}", process.getMythosCardId(), log);
            }
            return;
        }
    }

    private MythosRumorResolver.OnDefeatMonsterOps createOnDefeatMonsterOps() {
        return new MythosRumorResolver.OnDefeatMonsterOps() {
            @Override
            public boolean spendOneClue(GamePlayer agent) {
                return EhLogic.this.spendOneClueFromInvestigator(agent);
            }

            @Override
            public int monsterToughness(String definitionId) {
                return EhLogic.this.resolveMonsterToughness(definitionId);
            }

            @Override
            public int investigatorCount() {
                return EhLogic.this.investigatorCount();
            }

            @Override
            public void addMonsterTokenToProcess(EhState.ActiveMythosProcess process, int toughness) {
                if (process != null) {
                    process.addStackedMonsterToughness(toughness);
                }
            }

            @Override
            public int stackedToughnessOnProcess(EhState.ActiveMythosProcess process) {
                return process != null ? process.getStackedMonsterToughness() : 0;
            }

            @Override
            public void solveProcess(EhState.ActiveMythosProcess process, List<String> log) {
                EhLogic.this.solveActiveMythosProcess(process, log);
            }
        };
    }

    private boolean spendOneClueFromInvestigator(GamePlayer agent) {
        if (agent == null || agent.getClues() == null || agent.getClues().isEmpty()) {
            return false;
        }
        agent.getClues().remove(agent.getClues().size() - 1);
        return true;
    }

    private int resolveMonsterToughness(String definitionId) {
        if (definitionId == null || definitionId.isBlank() || monsterService == null) {
            return 0;
        }
        int players = investigatorCount();
        Optional<Monster> normal = monsterService.getNormalMonsters().stream()
                .filter(m -> definitionId.equals(m.getId()))
                .findFirst();
        if (normal.isPresent()) {
            return normal.get().calculateToughness(players);
        }
        return monsterService.getEpicMonsters().stream()
                .filter(m -> definitionId.equals(m.getId()))
                .findFirst()
                .map(m -> m.calculateToughness(players))
                .orElse(0);
    }

    private String resolveMonsterEpicName(String definitionId) {
        if (definitionId == null || definitionId.isBlank() || monsterService == null) {
            return null;
        }
        return monsterService.getEpicMonsters().stream()
                .filter(m -> definitionId.equals(m.getId()))
                .map(Monster::getName)
                .findFirst()
                .orElse(null);
    }

    private int investigatorCount() {
        return agents != null ? agents.size() : 1;
    }

    private List<String> allGateLocationIds() {
        List<String> out = new ArrayList<>();
        for (Portal portal : state.getVisiblePortals()) {
            if (portal != null && portal.getCityId() != null && !portal.getCityId().isBlank()) {
                out.add(portal.getCityId().trim());
            }
        }
        return out;
    }

    private void handleMythosPhaseChoice(GamePlayer agent, String choice) {
        if (pendingMythosChoice == null) {
            return;
        }
        MythosPendingChoice pending = pendingMythosChoice;
        MythosTextExecutor executor = mythosTextExecutor != null
                ? mythosTextExecutor
                : new MythosTextExecutor();
        MythosGameOps ops = createMythosGameOps();
        List<String> log = pendingMythosAppliedLog != null ? pendingMythosAppliedLog : new ArrayList<>();

        if (CANCEL.equalsIgnoreCase(choice)) {
            pendingMythosChoice = null;
            state.setLastPrompt("Mythos choice cancelled.");
            state.setLastSelectedAction("CANCEL");
            completeMythosPhaseAfterChoice();
            return;
        }

        switch (pending.kind()) {
            case OPTIONAL -> {
                if (MYTHOS_OPTIONAL_ACCEPT.equalsIgnoreCase(choice)) {
                    executor.applyInlineExpr(pending.innerExpr(), agent, ops, log);
                    log.add("optional:accepted");
                } else {
                    log.add("optional:declined");
                }
            }
            case SELECT -> {
                if (!choice.startsWith(MYTHOS_SELECT_PREFIX)) {
                    state.setLastPrompt("interaction.mythos.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                String opt = choice.substring(MYTHOS_SELECT_PREFIX.length()).trim();
                if ("group_spend_half_IC_clues".equalsIgnoreCase(opt)) {
                    if (!ops.tryGroupSpendHalfInvestigatorClues()) {
                        state.setLastPrompt("interaction.mythos.invalidChoice");
                        state.setLastSelectedAction("INVALID");
                        return;
                    }
                    log.add("select:group_spend_half_IC_clues");
                } else {
                    executor.applyInlineExpr(opt, agent, ops, log);
                    log.add("select:" + opt);
                }
            }
            case PICK_GATE -> {
                if (!choice.startsWith(MYTHOS_PICK_GATE_PREFIX)) {
                    state.setLastPrompt("interaction.mythos.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                String loc = choice.substring(MYTHOS_PICK_GATE_PREFIX.length()).trim();
                ops.discardGateAt(loc);
                log.add("group_select_discard_gate:" + loc);
            }
            case PICK_MONSTER -> {
                if (!choice.startsWith(MYTHOS_PICK_MONSTER_PREFIX)) {
                    state.setLastPrompt("interaction.mythos.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                String instanceId = choice.substring(MYTHOS_PICK_MONSTER_PREFIX.length()).trim();
                BoardMonster target = findBoardMonster(instanceId);
                if (target == null) {
                    state.setLastPrompt("interaction.mythos.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                int tough = target.getRemainingToughness();
                ops.discardBoardMonster(instanceId);
                log.add("select_discard_monster:" + instanceId);
                if (pending.afterPickInlineExpr() != null && !pending.afterPickInlineExpr().isBlank()) {
                    if ("lose_health:discarded_monster_toughness".equalsIgnoreCase(pending.afterPickInlineExpr())) {
                        ops.loseHealth(agent, tough);
                        log.add("lose_health:discarded_monster_toughness:" + tough);
                    } else {
                        executor.applyInlineExpr(pending.afterPickInlineExpr(), agent, ops, log);
                    }
                }
            }
            case PICK_INVESTIGATOR -> {
                if (!choice.startsWith(MYTHOS_PICK_INVESTIGATOR_PREFIX)) {
                    state.setLastPrompt("interaction.mythos.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                String pickId = choice.substring(MYTHOS_PICK_INVESTIGATOR_PREFIX.length()).trim();
                GamePlayer picked = findAgentById(pickId);
                if (picked == null) {
                    state.setLastPrompt("interaction.mythos.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                ops.applyDelayed(picked);
                log.add("delayed:" + picked.getId());
            }
            default -> {
            }
        }

        pendingMythosChoice = null;
        state.setLastSelectedAction(choice);
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }
        completeMythosPhaseAfterChoice();
    }

    private void autoApplyPendingMythosChoice(GamePlayer agent) {
        if (pendingMythosChoice == null) {
            return;
        }
        String auto = switch (pendingMythosChoice.kind()) {
            case OPTIONAL -> state.getRumorTokens().isEmpty() ? MYTHOS_OPTIONAL_DECLINE : MYTHOS_OPTIONAL_DECLINE;
            case SELECT -> {
                if (canGroupSpendHalfInvestigatorClues()) {
                    yield MYTHOS_SELECT_PREFIX + "group_spend_half_IC_clues";
                }
                yield MYTHOS_SELECT_PREFIX + "play_reckoning_twice_for_mythos";
            }
            case PICK_GATE -> {
                List<String> gates = allGateLocationIds();
                yield gates.isEmpty() ? CANCEL : MYTHOS_PICK_GATE_PREFIX + gates.get(0);
            }
            case PICK_MONSTER -> {
                List<BoardMonster> monsters = listActiveBoardMonsters();
                yield monsters.isEmpty() ? CANCEL : MYTHOS_PICK_MONSTER_PREFIX + monsters.get(0).getInstanceId();
            }
            case PICK_INVESTIGATOR -> {
                GamePlayer pick = headlessPickInvestigatorForDelayed(agent);
                yield pick == null ? CANCEL : MYTHOS_PICK_INVESTIGATOR_PREFIX + pick.getId();
            }
        };
        handleMythosPhaseChoice(agent, auto);
    }

    private GamePlayer headlessPickInvestigatorForDelayed(GamePlayer lead) {
        if (agents == null || agents.isEmpty()) {
            return null;
        }
        if (agents.size() == 1) {
            return agents.get(0);
        }
        int leadIdx = leadInvestigatorIndex();
        return agents.get((leadIdx + 1) % agents.size());
    }

    private EhDecision buildContactPhaseDecision(GamePlayer current) {
        if (pendingRumorChoice != null && pendingRumorChoice.agentId().equals(current.getId())) {
            return buildRumorChoiceDecision(current);
        }
        if (pendingSpellChoice != null && pendingSpellChoice.agentId().equals(current.getId())) {
            List<String> optionIds = pendingSpellChoice.candidateSpellIds().stream()
                    .map(id -> GAIN_SPELL_CHOICE_PREFIX + id)
                    .toList();
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "spell_choice");
            ctx.put("spellCandidates", pendingSpellChoice.candidateSpellIds());
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
            Interraction interraction = new Interraction(
                    "interaction.contact.spellChoice.title",
                    "interaction.contact.spellChoice.choose",
                    optionIds,
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingDiscardChosenMadness != null
                && pendingDiscardChosenMadness.agentId().equals(current.getId())) {
            List<String> candidates = listMadnessConditionsInHand(current);
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "discard_chosen_madness");
            ctx.put("madnessOptions", candidates);
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
            Interraction interraction = new Interraction(
                    "interaction.contact.discardChosenMadness.title",
                    "interaction.contact.discardChosenMadness.choose",
                    buildDiscardChosenMadnessOptions(candidates),
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingSanityOrDiscardMadness != null
                && pendingSanityOrDiscardMadness.agentId().equals(current.getId())) {
            int heal = pendingSanityOrDiscardMadness.sanityHeal();
            boolean canHeal = canHealSanityForContact(current, heal);
            boolean canDiscard = !listMadnessConditionsInHand(current).isEmpty();
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "sanity_or_discard_madness");
            ctx.put("sanityHeal", heal);
            ctx.put("canHealSanity", canHeal);
            ctx.put("canDiscardMadness", canDiscard);
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
            List<String> optionIds = buildSanityOrDiscardMadnessOptions(current, heal);
            Interraction interraction = new Interraction(
                    "interaction.contact.sanityOrDiscardMadness.title",
                    "interaction.contact.sanityOrDiscardMadness.choose",
                    optionIds,
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingDiscardChosenCondition != null
                && pendingDiscardChosenCondition.agentId().equals(current.getId())) {
            List<String> candidates =
                    listDiscardableConditionIds(current, pendingDiscardChosenCondition.conditionFilter());
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "discard_chosen_condition");
            ctx.put("conditionFilter", pendingDiscardChosenCondition.conditionFilter());
            ctx.put("conditionOptions", candidates);
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
            Interraction interraction = new Interraction(
                    "interaction.contact.discardChosenCondition.title",
                    "interaction.contact.discardChosenCondition.choose",
                    buildDiscardChosenConditionOptions(candidates),
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingDiscardChosenAsset != null
                && pendingDiscardChosenAsset.agentId().equals(current.getId())) {
            List<String> candidates =
                    listDiscardableAssetIds(current, pendingDiscardChosenAsset.assetFilter());
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "discard_chosen_asset");
            ctx.put("assetFilter", pendingDiscardChosenAsset.assetFilter());
            ctx.put("assetOptions", candidates);
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
            logger.info(
                    "Location contact discard_chosen_asset pending: agent={} filter={} candidates={}",
                    current.getId(),
                    pendingDiscardChosenAsset.assetFilter(),
                    candidates.size());
            Interraction interraction = new Interraction(
                    "interaction.contact.discardChosenAsset.title",
                    "interaction.contact.discardChosenAsset.choose",
                    buildDiscardChosenAssetOptions(candidates),
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingChosenAdjacentMove != null
                && pendingChosenAdjacentMove.agentId().equals(current.getId())) {
            List<String> adj = adjacentLocationIdsFrom(current.getLocation());
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "chosen_adjacent_move");
            ctx.put("adjacentLocations", adj);
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
            logger.info(
                    "Location contact move_to_chosen_adjacent pending: agent={} from={} options={}",
                    current.getId(),
                    current.getLocation(),
                    adj);
            Interraction interraction = new Interraction(
                    "interaction.contact.chosenAdjacentMove.title",
                    "interaction.contact.chosenAdjacentMove.choose",
                    buildChosenAdjacentMoveOptions(adj),
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingOmenTrackChoice != null && pendingOmenTrackChoice.agentId().equals(current.getId())) {
            List<Integer> indices = listOmenTrackChoiceIndices(pendingOmenTrackChoice.filterRaw());
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "omen_track_choice");
            ctx.put("currentOmenTrackIndex", state.getCurrentOmenTrackIndex());
            ctx.put("currentOmen", state.getCurrentOmen());
            ctx.put("omenTrackOptions", buildOmenTrackChoiceOptions(indices));
            putInvestigatorConsoleSnapshot(current, ctx);
            logger.info(
                    "Contact move_omen_no_doom pending: agent={} filter={} options={}",
                    current.getId(),
                    pendingOmenTrackChoice.filterRaw(),
                    indices);
            Interraction interraction = new Interraction(
                    "interaction.contact.omenTrackChoice.title",
                    "interaction.contact.omenTrackChoice.choose",
                    buildOmenTrackChoiceOptions(indices),
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingClueOrRandomSpell != null
                && pendingClueOrRandomSpell.agentId().equals(current.getId())) {
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "clue_or_random_spell");
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
            List<String> optionIds = List.of(
                    CANCEL,
                    CLUE_OR_SPELL_PREFIX + "clue",
                    CLUE_OR_SPELL_PREFIX + "spell");
            logger.info(
                    "Location contact clue_or_gain_random_spell pending: agent={} filter={}",
                    current.getId(),
                    pendingClueOrRandomSpell.spellFilter());
            Interraction interraction = new Interraction(
                    "interaction.contact.clueOrRandomSpell.title",
                    "interaction.contact.clueOrRandomSpell.choose",
                    optionIds,
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingClueOrImproveSkill != null
                && pendingClueOrImproveSkill.agentId().equals(current.getId())) {
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "clue_or_improve_skill");
            ctx.put("skillKey", pendingClueOrImproveSkill.skillKey());
            ctx.put("improveSteps", pendingClueOrImproveSkill.steps());
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
            List<String> optionIds = List.of(
                    CANCEL,
                    CLUE_OR_IMPROVE_PREFIX + "clue",
                    CLUE_OR_IMPROVE_PREFIX + "skill");
            logger.info(
                    "Location contact clue_or_improve_skill pending: agent={} skill={} steps={}",
                    current.getId(),
                    pendingClueOrImproveSkill.skillKey(),
                    pendingClueOrImproveSkill.steps());
            Interraction interraction = new Interraction(
                    "interaction.contact.clueOrImproveSkill.title",
                    "interaction.contact.clueOrImproveSkill.choose",
                    optionIds,
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingMoveChosenMonster != null
                && pendingMoveChosenMonster.agentId().equals(current.getId())) {
            String chosenId = pendingMoveChosenMonster.chosenInstanceId();
            if (chosenId == null || chosenId.isBlank()) {
                List<BoardMonster> targets = listActiveBoardMonsters();
                Map<String, Object> ctx = new HashMap<>();
                ctx.put("phase", "move_chosen_monster_pick");
                ctx.put("monsterOptions", targets.stream().map(this::boardMonsterChoiceLabel).toList());
                ctx.put("currentLocation", current.getLocation());
                putInvestigatorConsoleSnapshot(current, ctx);
                logger.info(
                        "Location contact move_chosen_monster pick pending: agent={} candidates={}",
                        current.getId(),
                        targets.size());
                Interraction interraction = new Interraction(
                        "interaction.contact.moveChosenMonster.pick.title",
                        "interaction.contact.moveChosenMonster.pick.choose",
                        buildChosenMonsterDamageOptions(targets),
                        ctx);
                state.setActiveAgentId(current.getId());
                state.setLastPrompt(interraction.getPrompt());
                return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
            }
            BoardMonster chosen = findBoardMonster(chosenId);
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "move_chosen_monster_dest");
            ctx.put("selectedMonster", chosen != null ? boardMonsterChoiceLabel(chosen) : chosenId);
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
            logger.info(
                    "Location contact move_chosen_monster dest pending: agent={} monster={}",
                    current.getId(),
                    chosenId);
            Interraction interraction = new Interraction(
                    "interaction.contact.moveChosenMonster.dest.title",
                    "interaction.contact.moveChosenMonster.dest.choose",
                    buildLocationMonsterDamageOptions(),
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingDiscardChosenMonster != null
                && pendingDiscardChosenMonster.agentId().equals(current.getId())) {
            List<BoardMonster> targets = listActiveBoardMonsters();
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "discard_chosen_monster");
            ctx.put("monsterOptions", targets.stream().map(this::boardMonsterChoiceLabel).toList());
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
            logger.info(
                    "Location contact discard_chosen_monster pending: agent={} candidates={}",
                    current.getId(),
                    targets.size());
            Interraction interraction = new Interraction(
                    "interaction.contact.discardChosenMonster.title",
                    "interaction.contact.discardChosenMonster.choose",
                    buildChosenMonsterDamageOptions(targets),
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingDiscardChosenGate != null
                && pendingDiscardChosenGate.agentId().equals(current.getId())) {
            List<String> gates = allGateLocationIds();
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "discard_chosen_gate");
            ctx.put("gateOptions", List.copyOf(gates));
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
            logger.info(
                    "Location contact discard_chosen_gate pending: agent={} candidates={}",
                    current.getId(),
                    gates.size());
            Interraction interraction = new Interraction(
                    "interaction.contact.discardChosenGate.title",
                    "interaction.contact.discardChosenGate.choose",
                    buildDiscardChosenGateOptions(gates),
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingPullMonsterCombat != null
                && pendingPullMonsterCombat.agentId().equals(current.getId())) {
            List<BoardMonster> targets = listNonEpicBoardMonsters();
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "pull_monster_combat");
            ctx.put("monsterOptions", targets.stream().map(this::boardMonsterChoiceLabel).toList());
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
            logger.info(
                    "Location contact pull_chosen_monster_combat pending: agent={} candidates={} invLocation={}",
                    current.getId(),
                    targets.size(),
                    current.getLocation());
            Interraction interraction = new Interraction(
                    "interaction.contact.pullMonsterCombat.title",
                    "interaction.contact.pullMonsterCombat.choose",
                    buildChosenMonsterDamageOptions(targets),
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingChosenMonsterDamage != null
                && pendingChosenMonsterDamage.agentId().equals(current.getId())) {
            List<BoardMonster> targets = listActiveBoardMonsters();
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "chosen_monster_damage");
            ctx.put("damage", pendingChosenMonsterDamage.damage());
            ctx.put("monsterOptions", targets.stream().map(this::boardMonsterChoiceLabel).toList());
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
            logger.info(
                    "Location contact chosen-monster damage pending: agent={} damage={} candidates={}",
                    current.getId(),
                    pendingChosenMonsterDamage.damage(),
                    targets.size());
            Interraction interraction = new Interraction(
                    "interaction.contact.chosenMonsterDamage.title",
                    "interaction.contact.chosenMonsterDamage.choose",
                    buildChosenMonsterDamageOptions(targets),
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingSpawnClueChosenLocation != null
                && pendingSpawnClueChosenLocation.agentId().equals(current.getId())) {
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "spawn_clue_chosen_location");
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
            Interraction interraction = new Interraction(
                    "interaction.contact.spawnClueChosenLocation.title",
                    "interaction.contact.spawnClueChosenLocation.choose",
                    buildLocationMonsterDamageOptions(),
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingLocationMonsterDamage != null
                && pendingLocationMonsterDamage.agentId().equals(current.getId())) {
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "location_monster_damage");
            ctx.put("damagePerMonster", pendingLocationMonsterDamage.damagePerMonster());
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
            Interraction interraction = new Interraction(
                    "interaction.contact.locationMonsterDamage.title",
                    "interaction.contact.locationMonsterDamage.choose",
                    buildLocationMonsterDamageOptions(),
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingSkillImprove != null && pendingSkillImprove.agentId().equals(current.getId())) {
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "skill_improve_choice");
            ctx.put("improveSteps", pendingSkillImprove.steps());
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
            Interraction interraction = new Interraction(
                    "interaction.contact.skillImprove.title",
                    "interaction.contact.skillImprove.choose",
                    SKILL_IMPROVE_CHOICE_OPTION_IDS,
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(interraction.getPrompt());
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingSearchOffer != null && pendingSearchOffer.agentId().equals(current.getId())) {
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "search_contact_optional");
            ctx.put("optionalOfferRaw", pendingSearchOffer.optionalOfferRaw());
            ctx.put("currentLocation", current.getLocation());
            putInvestigatorConsoleSnapshot(current, ctx);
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
            activeRumorProcessForAgent(current).ifPresent(process -> {
                optionIds.add(CONTACT_RUMOR_MYTHOS);
                String label = "Rumor encounter";
                if (process.getMythosCardId() != null) {
                    label = "Rumor: " + process.getMythosCardId();
                }
                contactMeta.add(contactOptionMeta(CONTACT_RUMOR_MYTHOS, label));
            });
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
        putInvestigatorConsoleSnapshot(current, ctx);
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
        if (pendingRumorChoice != null && pendingRumorChoice.agentId().equals(agent.getId())) {
            handleRumorChoice(agent, choice);
            return;
        }
        String loc = agent.getLocation();
        boolean monsters = hasMonstersAtLocation(loc);
        boolean clue = hasVisibleClueAtLocation(loc);

        if (pendingDiscardChosenMadness != null && pendingDiscardChosenMadness.agentId().equals(agent.getId())) {
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingDiscardChosenMadness = null;
                state.setLastPrompt("Сброс безумия отменён.");
                state.setLastSelectedAction("CANCEL");
            } else {
                String conditionId = conditionIdFromDiscardMadnessPickChoice(choice);
                if (conditionId == null) {
                    state.setLastPrompt("interaction.contact.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                StringBuilder notes = new StringBuilder();
                if (!discardMadnessCondition(agent, conditionId, notes)) {
                    state.setLastPrompt("Неверное состояние безумия для сброса.");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                pendingDiscardChosenMadness = null;
                state.setLastPrompt("Безумие сброшено по контакту." + notes);
                state.setLastSelectedAction(choice);
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingSanityOrDiscardMadness != null && pendingSanityOrDiscardMadness.agentId().equals(agent.getId())) {
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingSanityOrDiscardMadness = null;
                state.setLastPrompt("Выбор восстановления рассудка или сброса безумия отменён.");
                state.setLastSelectedAction("CANCEL");
            } else if (isSanityOrDiscardMadnessSanityChoice(choice)) {
                int heal = pendingSanityOrDiscardMadness.sanityHeal();
                if (!canHealSanityForContact(agent, heal)) {
                    state.setLastPrompt("Рассудок уже полный — восстановление недоступно.");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                StringBuilder notes = new StringBuilder();
                applySanityDelta(agent, heal);
                notes.append(" Рассудок +").append(heal).append(".");
                pendingSanityOrDiscardMadness = null;
                state.setLastPrompt("Контакт: рассудок восстановлен." + notes);
                state.setLastSelectedAction(choice);
            } else if (isSanityOrDiscardMadnessDiscardChoice(choice)) {
                int heal = pendingSanityOrDiscardMadness.sanityHeal();
                pendingSanityOrDiscardMadness = null;
                List<String> madness = listMadnessConditionsInHand(agent);
                if (madness.isEmpty()) {
                    state.setLastPrompt("Нет безумия в руке для сброса.");
                    state.setLastSelectedAction("INVALID");
                    return;
                } else if (madness.size() == 1) {
                    StringBuilder notes = new StringBuilder();
                    discardMadnessCondition(agent, madness.get(0), notes);
                    state.setLastPrompt("Контакт: безумие сброшено." + notes);
                    state.setLastSelectedAction(choice);
                } else {
                    pendingDiscardChosenMadness = new PendingDiscardChosenMadness(agent.getId());
                    state.setLastPrompt(
                            "Выберите безумие для сброса (PICK_DISCARD_MADNESS:<id>). Альтернатива была +"
                                    + heal
                                    + " рассудка.");
                    state.setLastSelectedAction(choice);
                    return;
                }
            } else {
                state.setLastPrompt("interaction.contact.invalidChoice");
                state.setLastSelectedAction("INVALID");
                return;
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingDiscardChosenCondition != null && pendingDiscardChosenCondition.agentId().equals(agent.getId())) {
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingDiscardChosenCondition = null;
                state.setLastPrompt("Сброс состояния отменён.");
                state.setLastSelectedAction("CANCEL");
            } else {
                String conditionId = conditionIdFromDiscardConditionPickChoice(choice);
                if (conditionId == null) {
                    state.setLastPrompt("interaction.contact.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                StringBuilder notes = new StringBuilder();
                if (!applyDiscardChosenCondition(
                        agent, conditionId, pendingDiscardChosenCondition.conditionFilter(), notes)) {
                    state.setLastPrompt("Неверное состояние для сброса.");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                pendingDiscardChosenCondition = null;
                state.setLastPrompt("Состояние сброшено по контакту." + notes);
                state.setLastSelectedAction(choice);
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingDiscardChosenAsset != null && pendingDiscardChosenAsset.agentId().equals(agent.getId())) {
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingDiscardChosenAsset = null;
                state.setLastPrompt("Сброс вещи отменён.");
                state.setLastSelectedAction("CANCEL");
            } else {
                String assetId = assetIdFromDiscardPickChoice(choice);
                if (assetId == null) {
                    state.setLastPrompt("interaction.contact.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                StringBuilder notes = new StringBuilder();
                if (!applyDiscardChosenAsset(agent, assetId, pendingDiscardChosenAsset.assetFilter(), notes)) {
                    state.setLastPrompt("Неверный актив для сброса.");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                pendingDiscardChosenAsset = null;
                state.setLastPrompt("Вещь сброшена по контакту." + notes);
                state.setLastSelectedAction(choice);
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingOmenTrackChoice != null && pendingOmenTrackChoice.agentId().equals(agent.getId())) {
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingOmenTrackChoice = null;
                state.setLastPrompt("Выбор деления круга знамений отменён.");
                state.setLastSelectedAction("CANCEL");
            } else {
                Integer idx = omenTrackIndexFromPickChoice(choice);
                List<Integer> allowed = listOmenTrackChoiceIndices(pendingOmenTrackChoice.filterRaw());
                if (idx == null || !allowed.contains(idx)) {
                    state.setLastPrompt("interaction.contact.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                StringBuilder notes = new StringBuilder();
                applyOmenTrackPosition(idx, notes);
                pendingOmenTrackChoice = null;
                state.setLastPrompt("Круг знамений обновлён." + notes);
                state.setLastSelectedAction(choice);
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingChosenAdjacentMove != null && pendingChosenAdjacentMove.agentId().equals(agent.getId())) {
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingChosenAdjacentMove = null;
                state.setLastPrompt("Переход в соседнюю локацию отменён.");
                state.setLastSelectedAction("CANCEL");
            } else {
                String dest = adjacentLocationIdFromPickChoice(choice);
                if (dest == null || !isValidMoveDestination(agent, dest)) {
                    state.setLastPrompt("interaction.contact.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                agent.setLocation(dest);
                pendingChosenAdjacentMove = null;
                state.setLastPrompt("Переход в соседнюю локацию: " + dest + ".");
                state.setLastSelectedAction(choice);
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingClueOrRandomSpell != null && pendingClueOrRandomSpell.agentId().equals(agent.getId())) {
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingClueOrRandomSpell = null;
                state.setLastPrompt("Выбор улики или заклинания отменён.");
                state.setLastSelectedAction("CANCEL");
            } else if (isClueOrSpellGainClueChoice(choice)) {
                StringBuilder notes = new StringBuilder();
                applyRandomInvestigatorClue(agent, notes);
                pendingClueOrRandomSpell = null;
                state.setLastPrompt("Контакт: улика в руке." + notes);
                state.setLastSelectedAction(choice);
            } else if (isClueOrSpellGainSpellChoice(choice)) {
                StringBuilder notes = new StringBuilder();
                grantRandomSpellFromDeck(agent, pendingClueOrRandomSpell.spellFilter(), notes);
                pendingClueOrRandomSpell = null;
                state.setLastPrompt("Контакт: заклинание получено." + notes);
                state.setLastSelectedAction(choice);
            } else {
                state.setLastPrompt("interaction.contact.invalidChoice");
                state.setLastSelectedAction("INVALID");
                return;
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingClueOrImproveSkill != null && pendingClueOrImproveSkill.agentId().equals(agent.getId())) {
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingClueOrImproveSkill = null;
                state.setLastPrompt("Выбор улики или навыка отменён.");
                state.setLastSelectedAction("CANCEL");
            } else if (isClueOrImproveGainClueChoice(choice)) {
                StringBuilder notes = new StringBuilder();
                applyRandomInvestigatorClue(agent, notes);
                pendingClueOrImproveSkill = null;
                state.setLastPrompt("Контакт: улика в руке." + notes);
                state.setLastSelectedAction(choice);
            } else if (isClueOrImproveSkillChoice(choice)) {
                StringBuilder notes = new StringBuilder();
                applySkillImprove(
                        agent,
                        pendingClueOrImproveSkill.skillKey(),
                        pendingClueOrImproveSkill.steps(),
                        notes);
                pendingClueOrImproveSkill = null;
                state.setLastPrompt("Контакт: навык улучшен." + notes);
                state.setLastSelectedAction(choice);
            } else {
                state.setLastPrompt("interaction.contact.invalidChoice");
                state.setLastSelectedAction("INVALID");
                return;
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingMoveChosenMonster != null && pendingMoveChosenMonster.agentId().equals(agent.getId())) {
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingMoveChosenMonster = null;
                state.setLastPrompt("Перемещение монстра отменено.");
                state.setLastSelectedAction("CANCEL");
            } else {
                String chosenId = pendingMoveChosenMonster.chosenInstanceId();
                if (chosenId == null || chosenId.isBlank()) {
                    String instanceId = monsterInstanceIdFromPickMonChoice(choice);
                    if (instanceId == null) {
                        state.setLastPrompt("interaction.contact.invalidChoice");
                        state.setLastSelectedAction("INVALID");
                        return;
                    }
                    BoardMonster target = findBoardMonster(instanceId);
                    if (target == null || target.isDefeated()) {
                        state.setLastPrompt("Монстр не найден на поле.");
                        state.setLastSelectedAction("INVALID");
                        return;
                    }
                    pendingMoveChosenMonster = new PendingMoveChosenMonster(agent.getId(), instanceId);
                    state.setLastPrompt(
                            "Выбран монстр "
                                    + boardMonsterChoiceLabel(target)
                                    + ". Выберите локацию назначения (PICK_LOC:<id>).");
                    state.setLastSelectedAction(choice);
                    return;
                }
                String destLoc = locationIdFromPickLocChoice(choice);
                if (destLoc == null) {
                    state.setLastPrompt("interaction.contact.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                StringBuilder notes = new StringBuilder();
                applyMoveChosenMonsterToLocation(chosenId, destLoc, notes);
                pendingMoveChosenMonster = null;
                state.setLastPrompt("Монстр перемещён по контакту." + notes);
                state.setLastSelectedAction(choice);
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingDiscardChosenMonster != null && pendingDiscardChosenMonster.agentId().equals(agent.getId())) {
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingDiscardChosenMonster = null;
                state.setLastPrompt("Сброс монстра отменён.");
                state.setLastSelectedAction("CANCEL");
            } else {
                String instanceId = monsterInstanceIdFromPickMonChoice(choice);
                if (instanceId == null) {
                    state.setLastPrompt("interaction.contact.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                StringBuilder notes = new StringBuilder();
                applyDiscardChosenMonster(instanceId, notes);
                pendingDiscardChosenMonster = null;
                state.setLastPrompt("Монстр сброшен по контакту." + notes);
                state.setLastSelectedAction(choice);
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingDiscardChosenGate != null && pendingDiscardChosenGate.agentId().equals(agent.getId())) {
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingDiscardChosenGate = null;
                state.setLastPrompt("Сброс врат отменён.");
                state.setLastSelectedAction("CANCEL");
            } else {
                String locationId = gateLocationIdFromPickChoice(choice);
                if (locationId == null) {
                    state.setLastPrompt("interaction.contact.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                StringBuilder notes = new StringBuilder();
                applyDiscardChosenGate(locationId, notes);
                pendingDiscardChosenGate = null;
                state.setLastPrompt("Врата сброшены по контакту." + notes);
                state.setLastSelectedAction(choice);
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingPullMonsterCombat != null && pendingPullMonsterCombat.agentId().equals(agent.getId())) {
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingPullMonsterCombat = null;
                state.setLastPrompt("Перемещение монстра и бой отменены.");
                state.setLastSelectedAction("CANCEL");
            } else {
                String instanceId = monsterInstanceIdFromPickMonChoice(choice);
                if (instanceId == null) {
                    state.setLastPrompt("interaction.contact.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                StringBuilder notes = new StringBuilder();
                applyPullMonsterCombat(agent, instanceId, notes);
                pendingPullMonsterCombat = null;
                state.setLastPrompt("Контакт: монстр перемещён и бой." + notes);
                state.setLastSelectedAction(choice);
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingChosenMonsterDamage != null && pendingChosenMonsterDamage.agentId().equals(agent.getId())) {
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingChosenMonsterDamage = null;
                state.setLastPrompt("Урон выбранному монстру отменён.");
                state.setLastSelectedAction("CANCEL");
            } else {
                String instanceId = monsterInstanceIdFromPickMonChoice(choice);
                if (instanceId == null) {
                    state.setLastPrompt("interaction.contact.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                StringBuilder notes = new StringBuilder();
                applyDamageToChosenMonster(agent, instanceId, pendingChosenMonsterDamage.damage(), notes);
                pendingChosenMonsterDamage = null;
                state.setLastPrompt("Урон монстру по контакту." + notes);
                state.setLastSelectedAction(choice);
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingSpawnClueChosenLocation != null && pendingSpawnClueChosenLocation.agentId().equals(agent.getId())) {
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingSpawnClueChosenLocation = null;
                state.setLastPrompt("Выкладка улики отменена.");
                state.setLastSelectedAction("CANCEL");
            } else {
                String targetLoc = locationIdFromPickLocChoice(choice);
                if (targetLoc == null) {
                    state.setLastPrompt("interaction.contact.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                StringBuilder notes = new StringBuilder();
                if (!spawnClueAtBoardLocation(targetLoc, notes)) {
                    state.setLastPrompt("Неверная локация для улики.");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                pendingSpawnClueChosenLocation = null;
                state.setLastPrompt("Улика выложена по контакту." + notes);
                state.setLastSelectedAction(choice);
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingLocationMonsterDamage != null && pendingLocationMonsterDamage.agentId().equals(agent.getId())) {
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingLocationMonsterDamage = null;
                state.setLastPrompt("Урон монстрам в выбранной локации отменён.");
                state.setLastSelectedAction("CANCEL");
            } else {
                String targetLoc = locationIdFromPickLocChoice(choice);
                if (targetLoc == null) {
                    state.setLastPrompt("interaction.contact.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                StringBuilder notes = new StringBuilder();
                applyDamageToMonstersAtLocation(
                        targetLoc, pendingLocationMonsterDamage.damagePerMonster(), notes);
                pendingLocationMonsterDamage = null;
                state.setLastPrompt("Урон монстрам по контакту." + notes);
                state.setLastSelectedAction(choice);
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingSpellChoice != null && pendingSpellChoice.agentId().equals(agent.getId())) {
            String spellId = spellIdFromGainSpellChoiceId(choice);
            if (spellId == null || !pendingSpellChoice.candidateSpellIds().contains(spellId)) {
                state.setLastPrompt("interaction.contact.invalidChoice");
                state.setLastSelectedAction("INVALID");
                return;
            }
            List<String> hand = agent.getSpells();
            if (hand != null && !hand.contains(spellId)) {
                hand.add(spellId);
            }
            pendingSpellChoice = null;
            state.setLastPrompt("Выбрано заклинание: " + spellId + ".");
            state.setLastSelectedAction(choice);
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingSkillImprove != null && pendingSkillImprove.agentId().equals(agent.getId())) {
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingSkillImprove = null;
                pendingWillTestAfterImprove = null;
                state.setLastPrompt("Улучшение навыка отменено.");
                state.setLastSelectedAction("CANCEL");
                if (state.getStatus() == EhStatus.FINISHED) {
                    return;
                }
                advanceEncounterQueue();
                return;
            }
            String skill = skillKeyFromImproveChoiceId(choice);
            if (skill == null) {
                state.setLastPrompt("interaction.contact.invalidChoice");
                state.setLastSelectedAction("INVALID");
                return;
            }
            StringBuilder notes = new StringBuilder();
            applySkillImprove(agent, skill, pendingSkillImprove.steps(), notes);
            pendingSkillImprove = null;
            finishSkillImproveWithOptionalFollowUpTest(agent, notes);
            state.setLastPrompt("Навык улучшен по контакту." + notes);
            state.setLastSelectedAction(choice);
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            if (hasPendingContactChoiceFor(agent)) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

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
            if (!hasPendingContactChoiceFor(agent)) {
                advanceEncounterQueue();
            }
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

        if (CONTACT_RUMOR_MYTHOS.equals(choice)) {
            Optional<EhState.ActiveMythosProcess> processOpt = activeRumorProcessForAgent(agent);
            if (processOpt.isEmpty()) {
                state.setLastPrompt("No active rumor encounter at this location.");
                state.setLastSelectedAction("INVALID");
                return;
            }
            EhState.ActiveMythosProcess process = processOpt.get();
            List<String> rumorLog = new ArrayList<>();
            boolean paused;
            if (MythosRumorResolver.isContactAnother(process.getContactSpec())) {
                paused = resolveRumorAnotherWorldContact(agent, process, rumorLog);
            } else {
                paused = beginRumorEncounter(agent, process, rumorLog);
            }
            if (paused) {
                state.setLastSelectedAction(CONTACT_RUMOR_MYTHOS);
                return;
            }
            boolean solved = state.getActiveMythosProcesses().stream()
                    .noneMatch(p -> process.getMythosCardId().equals(p.getMythosCardId()));
            finishRumorEncounter(agent, process, rumorLog, solved);
            state.setLastSelectedAction(CONTACT_RUMOR_MYTHOS);
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (CONTACT_LOCATION.equals(choice)) {
            final boolean[] advanceEncounter = {true};
            if (contactDeckService != null) {
                String boardLoc = locationService.resolveBoardLocationId(loc);
                contactDeckService
                        .resolveDeckKeyForBoardLocation(loc)
                        .ifPresentOrElse(
                                deckKey -> {
                                    ContactDeckService.ContactDraw draw =
                                            contactDeckService.drawFromDeckKey(deckKey, new java.security.SecureRandom());
                                    state.setLastLocationContactDeckKey(draw.deckKey());
                                    state.setLastLocationContactId(draw.contactId());
                                    state.setLastLocationContactAssetPath(draw.assetPath());
                                    String contactNote = " Location contact " + draw.deckKey() + "/" + draw.contactId()
                                            + " (" + draw.assetPath() + ").";
                                    String boardSpace = locationService.findById(loc)
                                            .map(Location::getSpace)
                                            .map(EhLogic::normalizeContactSpace)
                                            .orElse("");
                                    Optional<SearchContactDefinition> rule =
                                            locationContactRuleService != null
                                                    ? locationContactRuleService.findRule(
                                                            draw.deckKey(), draw.contactId(), boardLoc, boardSpace)
                                                    : Optional.empty();
                                    if (rule.isPresent()) {
                                        advanceEncounter[0] =
                                                applyContactSkillRule(
                                                        agent,
                                                        boardLoc,
                                                        null,
                                                        contactNote,
                                                        rule.get(),
                                                        draw.deckKey(),
                                                        draw.contactId(),
                                                        "location");
                                    } else {
                                        state.setLastPrompt("Location contact at "
                                                + loc
                                                + ": "
                                                + draw.assetPath()
                                                + " [deck="
                                                + draw.deckKey()
                                                + ", "
                                                + draw.contactId()
                                                + "] (no rule in "
                                                + LocationContactRuleService.propertiesFileName(draw.deckKey())
                                                + " for branch "
                                                + boardLoc
                                                + ").");
                                    }
                                },
                                () -> state.setLastPrompt("Location contact: no deck mapping for " + loc + "."));
            } else {
                state.setLastPrompt("Encounter: location deck resolved (stub — ContactDeckService not wired).");
            }
            state.setLastSelectedAction(CONTACT_LOCATION);
            if (advanceEncounter[0]) {
                advanceEncounterQueue();
            }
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

    private boolean hasPendingContactChoiceFor(GamePlayer agent) {
        if (agent == null) {
            return false;
        }
        String id = agent.getId();
        return (pendingSkillImprove != null && pendingSkillImprove.agentId().equals(id))
                || (pendingRumorChoice != null && pendingRumorChoice.agentId().equals(id))
                || (pendingSpellChoice != null && pendingSpellChoice.agentId().equals(id))
                || (pendingLocationMonsterDamage != null && pendingLocationMonsterDamage.agentId().equals(id))
                || (pendingChosenMonsterDamage != null && pendingChosenMonsterDamage.agentId().equals(id))
                || (pendingPullMonsterCombat != null && pendingPullMonsterCombat.agentId().equals(id))
                || (pendingDiscardChosenMonster != null && pendingDiscardChosenMonster.agentId().equals(id))
                || (pendingDiscardChosenGate != null && pendingDiscardChosenGate.agentId().equals(id))
                || (pendingMoveChosenMonster != null && pendingMoveChosenMonster.agentId().equals(id))
                || (pendingClueOrImproveSkill != null && pendingClueOrImproveSkill.agentId().equals(id))
                || (pendingClueOrRandomSpell != null && pendingClueOrRandomSpell.agentId().equals(id))
                || (pendingChosenAdjacentMove != null && pendingChosenAdjacentMove.agentId().equals(id))
                || (pendingOmenTrackChoice != null && pendingOmenTrackChoice.agentId().equals(id))
                || (pendingDiscardChosenAsset != null && pendingDiscardChosenAsset.agentId().equals(id))
                || (pendingSanityOrDiscardMadness != null && pendingSanityOrDiscardMadness.agentId().equals(id))
                || (pendingDiscardChosenMadness != null && pendingDiscardChosenMadness.agentId().equals(id))
                || (pendingDiscardChosenCondition != null && pendingDiscardChosenCondition.agentId().equals(id))
                || (pendingSpawnClueChosenLocation != null && pendingSpawnClueChosenLocation.agentId().equals(id));
    }

    private boolean isCityLocation(String locationId) {
        return locationService.findById(locationId).map(Location::isCity).orElse(false);
    }

    private boolean hasMonstersAtLocation(String locationId) {
        if (locationId == null || locationId.isBlank()) {
            return false;
        }
        String resolved = locationService.resolveBoardLocationId(locationId);
        if (resolved == null) {
            return false;
        }
        for (BoardMonster m : state.getBoardMonsters()) {
            if (m != null && !m.isDefeated() && resolved.equals(m.getLocationId())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Place a monster on the board (for mythos surge / tests). {@code definitionId} e.g. {@code monster11}.
     */
    public void spawnBoardMonster(String locationId, String definitionId, int investigatorCount) {
        if (locationId == null || locationId.isBlank() || definitionId == null || definitionId.isBlank()) {
            return;
        }
        String loc = locationService.resolveBoardLocationId(locationId);
        if (loc == null) {
            loc = locationId.trim();
        }
        int toughness = 1;
        if (monsterService != null) {
            toughness = monsterService.getNormalMonsters().stream()
                    .filter(m -> definitionId.equals(m.getId()))
                    .findFirst()
                    .map(m -> Math.max(1, m.calculateToughness(Math.max(1, investigatorCount))))
                    .orElse(1);
        }
        String instanceId = definitionId + "@" + loc + "#" + state.getBoardMonsters().size();
        state.getBoardMonsters().add(new BoardMonster(instanceId, definitionId.trim(), loc, toughness));
        logger.info(
                "Board monster spawned: instanceId={} definitionId={} location={} toughness={}",
                instanceId,
                definitionId,
                loc,
                toughness);
    }

    private int applyDamageToMonstersAtLocation(String locationId, int damage, StringBuilder notes) {
        if (locationId == null || locationId.isBlank() || damage <= 0) {
            return 0;
        }
        String loc = locationService.resolveBoardLocationId(locationId);
        if (loc == null) {
            loc = locationId.trim();
        }
        int hits = 0;
        List<BoardMonster> board = state.getBoardMonsters();
        List<BoardMonster> toRemove = new ArrayList<>();
        for (BoardMonster m : board) {
            if (m == null || m.isDefeated() || !loc.equals(m.getLocationId())) {
                continue;
            }
            hits++;
            int next = m.getRemainingToughness() - damage;
            m.setRemainingToughness(next);
            if (m.isDefeated()) {
                toRemove.add(m);
                notes.append(" Монстр ")
                        .append(m.getDefinitionId())
                        .append(" в ")
                        .append(loc)
                        .append(" побеждён (урон ")
                        .append(damage)
                        .append(").");
            } else {
                notes.append(" Монстр ")
                        .append(m.getDefinitionId())
                        .append(" в ")
                        .append(loc)
                        .append(": −")
                        .append(damage)
                        .append(" здоровья (осталось ")
                        .append(m.getRemainingToughness())
                        .append(").");
            }
        }
        board.removeAll(toRemove);
        if (hits == 0) {
            notes.append(" В локации ").append(loc).append(" нет монстров.");
        }
        return hits;
    }

    private List<BoardMonster> listNonEpicBoardMonsters() {
        return listActiveBoardMonsters().stream().filter(this::isNonEpicBoardMonster).toList();
    }

    private boolean isNonEpicBoardMonster(BoardMonster m) {
        if (m == null || monsterService == null) {
            return true;
        }
        String id = m.getDefinitionId();
        if (id == null || id.isBlank()) {
            return false;
        }
        return monsterService.getEpicMonsters().stream().noneMatch(e -> id.equals(e.getId()));
    }

    private BoardMonster findBoardMonster(String instanceId) {
        if (instanceId == null || instanceId.isBlank()) {
            return null;
        }
        for (BoardMonster m : state.getBoardMonsters()) {
            if (m != null && instanceId.equals(m.getInstanceId())) {
                return m;
            }
        }
        return null;
    }

    private void applyPullMonsterCombat(GamePlayer agent, String instanceId, StringBuilder notes) {
        // Замечание (не GAP-AMBUSH-MONSTER): «втянуть монстра в бой» — это упрощённый одноразовый
        // обмен ударами (fightMonsterDefinition), а не полный бой до исхода. Отличать от
        // spawn_monster (выложить без боя) и spawn_ambush_combat (засада с боем до исхода).
        BoardMonster target = findBoardMonster(instanceId);
        if (target == null || target.isDefeated()) {
            logger.info("Location contact pull_chosen_monster_combat: monster missing instanceId={}", instanceId);
            notes.append(" Монстр не найден на поле.");
            return;
        }
        if (!isNonEpicBoardMonster(target)) {
            logger.warn(
                    "Location contact pull_chosen_monster_combat: rejected epic monster definitionId={}",
                    target.getDefinitionId());
            notes.append(" Эпические монстры не подходят.");
            return;
        }
        String fromLoc = target.getLocationId();
        String invLoc = agent.getLocation();
        String toLoc = locationService != null ? locationService.resolveBoardLocationId(invLoc) : invLoc;
        if (toLoc == null) {
            toLoc = invLoc;
        }
        target.setLocationId(toLoc);
        logger.info(
                "Location contact pull_chosen_monster_combat: pulled {} ({}) {}→{} investigator={}",
                target.getDefinitionId(),
                target.getInstanceId(),
                fromLoc,
                toLoc,
                agent.getId());
        notes.append(" Монстр ")
                .append(target.getDefinitionId())
                .append(" перемещён из ")
                .append(fromLoc)
                .append(" в ")
                .append(toLoc)
                .append(".");
        if (combatEncounterService == null) {
            logger.warn("Location contact pull_chosen_monster_combat: CombatEncounterService not wired");
            notes.append(" Бой недоступен (CombatEncounterService не подключён).");
            return;
        }
        List<String> conditions = agent.getConditionIds() != null ? List.copyOf(agent.getConditionIds()) : List.of();
        try {
            CombatEncounterService.CombatEncounterResult result = combatEncounterService.fightMonsterDefinition(
                    resolveInvestigatorKey(agent),
                    target.getDefinitionId(),
                    target.getRemainingToughness(),
                    agent,
                    conditions);
            agent.setCurrentHealth(Math.max(0, agent.getCurrentHealth() - result.healthLoss()));
            agent.setCurrentSanity(Math.max(0, agent.getCurrentSanity() - result.sanityLoss()));
            for (String line : result.detailedLog()) {
                logger.info("Location contact pull_chosen_monster_combat combat: {}", line);
            }
            if (result.monsterDefeated()) {
                notifyMonsterDefeatedForMythos(agent, target);
                state.getBoardMonsters().remove(target);
                notes.append(" Бой: ")
                        .append(result.monsterName())
                        .append(" побеждён.");
            } else {
                target.setRemainingToughness(
                        Math.max(0, target.getRemainingToughness() - result.monsterDamage()));
                notes.append(" Бой: ")
                        .append(result.monsterName())
                        .append(" выжил (осталось ")
                        .append(target.getRemainingToughness())
                        .append(").");
            }
            notes.append(" Потери следователя: −")
                    .append(result.healthLoss())
                    .append(" здоровья, −")
                    .append(result.sanityLoss())
                    .append(" рассудка.");
        } catch (RuntimeException ex) {
            logger.warn("Location contact pull_chosen_monster_combat combat failed: {}", ex.toString());
            notes.append(" Ошибка боя: ").append(ex.getMessage());
        }
    }

    private static boolean isAmbushCombatSkillKey(String skillKey) {
        return isAmbushCombatBaseKey(ambushCombatBaseKey(skillKey));
    }

    /**
     * {@code spawn_monster[:filter]} — «выложите монстра в свою локацию» <b>без боя</b>
     * (Spec L896–903 «Наплыв монстров» и карты вида «выложите 1 монстра в свою локацию»).
     *
     * <p>Это отличается от {@code spawn_ambush_combat}, который выкладывает монстра и сразу
     * начинает бой до исхода (GAP-AMBUSH-MONSTER).
     */
    private static boolean isSpawnMonsterOnlyKey(String effectType) {
        return "spawn_monster".equals(ambushCombatBaseKey(effectType));
    }

    /**
     * Spawns a monster at the investigator's location without starting combat.
     *
     * @param monsterFilter monster id, name ({@code cultist}, {@code deep_one}, …) or empty = random non-epic
     */
    private void applySpawnMonsterOnlyAtInvestigator(GamePlayer agent, String monsterFilter, StringBuilder notes) {
        if (monsterService == null) {
            logger.warn("spawn_monster: MonsterService not wired");
            notes.append(" Выложить монстра не удалось.");
            return;
        }
        java.util.Optional<com.eldritch.game.Monster> pickedOpt = com.eldritch.game.AmbushMonsterSelector.pick(
                monsterService,
                state.getBoardMonsters(),
                monsterFilter,
                new java.security.SecureRandom());
        if (pickedOpt.isEmpty()) {
            notes.append(" Нет подходящих монстров для выставления.");
            return;
        }
        com.eldritch.game.Monster pick = pickedOpt.get();
        String invLoc = agent.getLocation();
        String boardLoc = locationService != null ? locationService.resolveBoardLocationId(invLoc) : invLoc;
        if (boardLoc == null || boardLoc.isBlank()) {
            boardLoc = invLoc;
        }
        int invCount = Math.max(1, agents != null ? agents.size() : 1);
        spawnBoardMonster(boardLoc, pick.getId(), invCount);
        notes.append(" Выложен монстр ")
                .append(pick.getName())
                .append(" (")
                .append(pick.getId())
                .append(") в ")
                .append(boardLoc)
                .append(" (без боя).");
    }

    private static boolean isAmbushCombatEffectType(String effectType) {
        return isAmbushCombatBaseKey(ambushCombatBaseKey(effectType));
    }

    private static boolean isAmbushCombatBaseKey(String baseKey) {
        if (baseKey == null || baseKey.isBlank()) {
            return false;
        }
        return "spawn_random_monster_combat".equals(baseKey) || "spawn_ambush_combat".equals(baseKey);
    }

    private static String ambushCombatBaseKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        int colon = s.indexOf(':');
        return colon < 0 ? s : s.substring(0, colon).trim();
    }

    private static String resolveAmbushMonsterFilter(String rawKey, ContactEffect effect) {
        if (effect != null && effect.getClueId() != null && !effect.getClueId().isBlank()) {
            return effect.getClueId().trim();
        }
        if (rawKey != null) {
            int colon = rawKey.indexOf(':');
            if (colon >= 0 && colon + 1 < rawKey.length()) {
                return rawKey.substring(colon + 1).trim();
            }
        }
        return "";
    }

    /**
     * Spawns a monster at the investigator's location and resolves ambush combat until one side is defeated.
     *
     * @param monsterFilter monster id, {@link com.eldritch.game.AmbushMonsterSelector#DARK_YOUNG_OR_RANDOM},
     *                      or name ({@code cultist}, {@code deep_one}, …); empty = random non-epic
     * @return {@code true} if the monster was defeated and the investigator survived
     */
    private boolean applyAmbushCombatAtInvestigator(GamePlayer agent, String monsterFilter, StringBuilder notes) {
        if (monsterService == null || combatEncounterService == null) {
            logger.warn("Ambush combat: MonsterService or CombatEncounterService not wired");
            notes.append(" Засада: бой недоступен.");
            return false;
        }
        java.util.Optional<com.eldritch.game.Monster> pickedOpt = com.eldritch.game.AmbushMonsterSelector.pick(
                monsterService,
                state.getBoardMonsters(),
                monsterFilter,
                new java.security.SecureRandom());
        if (pickedOpt.isEmpty()) {
            notes.append(" Засада: нет подходящих монстров.");
            return false;
        }
        com.eldritch.game.Monster pick = pickedOpt.get();
        String invLoc = agent.getLocation();
        String boardLoc = locationService != null ? locationService.resolveBoardLocationId(invLoc) : invLoc;
        if (boardLoc == null || boardLoc.isBlank()) {
            boardLoc = invLoc;
        }
        int invCount = Math.max(1, agents.size());
        spawnBoardMonster(boardLoc, pick.getId(), invCount);
        BoardMonster spawned = findLastBoardMonsterAt(boardLoc, pick.getId());
        if (spawned == null) {
            notes.append(" Засада: не удалось выложить монстра.");
            return false;
        }
        notes.append(" Засада: ")
                .append(pick.getName())
                .append(" (")
                .append(pick.getId())
                .append(") в ")
                .append(boardLoc)
                .append(".");
        List<String> conditions = agent.getConditionIds() != null ? List.copyOf(agent.getConditionIds()) : List.of();
        try {
            CombatEncounterService.CombatDuelResult duel = combatEncounterService.fightMonsterDefinitionUntilDeath(
                    resolveInvestigatorKey(agent),
                    pick.getId(),
                    agent.getCurrentHealth(),
                    agent.getCurrentSanity(),
                    spawned.getRemainingToughness(),
                    100,
                    conditions,
                    agent);
            for (String line : duel.detailedLog()) {
                logger.info("Ambush combat: {}", line);
            }
            agent.setCurrentHealth(Math.max(0, duel.investigatorHealthLeft()));
            agent.setCurrentSanity(Math.max(0, duel.investigatorSanityLeft()));
            if (duel.monsterDefeated()) {
                notifyMonsterDefeatedForMythos(agent, spawned);
                state.getBoardMonsters().remove(spawned);
                notes.append(" Бой: ")
                        .append(duel.monsterName())
                        .append(" побеждён (")
                        .append(duel.roundsPlayed())
                        .append(" раунд(ов)).");
            } else {
                spawned.setRemainingToughness(Math.max(0, duel.monsterHealthLeft()));
                notes.append(" Бой: ")
                        .append(duel.monsterName())
                        .append(" выжил (осталось ")
                        .append(spawned.getRemainingToughness())
                        .append(", ")
                        .append(duel.roundsPlayed())
                        .append(" раунд(ов)).");
            }
            if (duel.investigatorDefeated()) {
                notes.append(" Следователь повержен в засаде.");
            }
            return duel.monsterDefeated() && !duel.investigatorDefeated();
        } catch (RuntimeException ex) {
            logger.warn("Ambush combat failed: {}", ex.toString());
            notes.append(" Ошибка засады: ").append(ex.getMessage());
            return false;
        }
    }

    private boolean isNonEpicMonsterDefinition(String definitionId) {
        if (definitionId == null || definitionId.isBlank() || monsterService == null) {
            return false;
        }
        return monsterService.getEpicMonsters().stream().noneMatch(e -> definitionId.equals(e.getId()));
    }

    private BoardMonster findLastBoardMonsterAt(String locationId, String definitionId) {
        if (locationId == null || definitionId == null) {
            return null;
        }
        String loc = locationService != null ? locationService.resolveBoardLocationId(locationId) : locationId;
        if (loc == null) {
            loc = locationId;
        }
        BoardMonster last = null;
        for (BoardMonster m : state.getBoardMonsters()) {
            if (m == null || m.isDefeated()) {
                continue;
            }
            if (definitionId.equals(m.getDefinitionId()) && loc.equals(m.getLocationId())) {
                last = m;
            }
        }
        return last;
    }

    /**
     * TODO RULES-GAP GAP-NEAREST-SEA: BFS по connections; при нескольких sea на одной дистанции —
     * побеждает порядок обхода графа, не правило EH «ближайшее море» при ничьей.
     */
    private void moveBoardClueToNearestSea(Clue boardClue, String fromLocationId, StringBuilder notes) {
        moveBoardClueToNearestSpace(boardClue, fromLocationId, "sea", "море", notes);
    }

    private void moveBoardClueToNearestWild(Clue boardClue, String fromLocationId, StringBuilder notes) {
        moveBoardClueToNearestSpace(boardClue, fromLocationId, "wild", "глушь", notes);
    }

    private void moveBoardClueToNearestSpace(
            Clue boardClue, String fromLocationId, String spaceType, String spaceLabelRu, StringBuilder notes) {
        if (boardClue == null || locationService == null) {
            return;
        }
        String origin = fromLocationId;
        if (origin == null || origin.isBlank()) {
            origin = boardClue.getCityId();
        }
        Optional<String> nearest = locationService.findNearestLocationIdWithSpace(origin, spaceType);
        if (nearest.isEmpty()) {
            notes.append(" Ближайшая ").append(spaceLabelRu).append(" не найдена — улика остаётся на месте.");
            return;
        }
        String dest = nearest.get();
        String prev = boardClue.getCityId();
        boardClue.setCityId(dest);
        notes.append(" Улика перемещена в ближайшую ").append(spaceLabelRu).append(": ")
                .append(dest)
                .append(prev != null && !prev.isBlank() ? " (было " + prev + ")." : ".");
    }

    private void moveInvestigatorToNearestWild(GamePlayer agent, StringBuilder notes) {
        if (agent == null || locationService == null) {
            return;
        }
        Optional<String> nearest = locationService.findNearestLocationIdWithSpace(agent.getLocation(), "wild");
        if (nearest.isEmpty()) {
            notes.append(" Ближайшая глушь не найдена — следователь остаётся на месте.");
            return;
        }
        String dest = nearest.get();
        agent.setLocation(dest);
        notes.append(" Переход в ближайшую глушь: ").append(dest).append(".");
    }

    private void applyMoveChosenMonsterToLocation(String instanceId, String destLocationRaw, StringBuilder notes) {
        BoardMonster target = findBoardMonster(instanceId);
        if (target == null || target.isDefeated()) {
            logger.info("Location contact move_chosen_monster: monster missing instanceId={}", instanceId);
            notes.append(" Монстр не найден на поле.");
            return;
        }
        String dest = destLocationRaw != null ? destLocationRaw.trim() : "";
        if (locationService != null && !dest.isBlank()) {
            String resolved = locationService.resolveBoardLocationId(dest);
            if (resolved != null && !resolved.isBlank()) {
                dest = resolved;
            }
        }
        if (dest.isBlank()) {
            logger.warn("Location contact move_chosen_monster: invalid destination raw={}", destLocationRaw);
            notes.append(" Неверная локация назначения.");
            return;
        }
        String fromLoc = target.getLocationId();
        target.setLocationId(dest);
        logger.info(
                "Location contact move_chosen_monster: moved {} ({}) {}→{}",
                target.getDefinitionId(),
                target.getInstanceId(),
                fromLoc,
                dest);
        notes.append(" Монстр ")
                .append(target.getDefinitionId())
                .append(" перемещён из ")
                .append(fromLoc)
                .append(" в ")
                .append(dest)
                .append(".");
    }

    private boolean beginMoveChosenMonsterChoice(GamePlayer agent, StringBuilder notes) {
        List<BoardMonster> targets = listActiveBoardMonsters();
        logger.info(
                "Location contact move_chosen_monster: begin agent={} boardMonsters={}",
                agent.getId(),
                targets.size());
        if (targets.isEmpty()) {
            notes.append(" На поле нет монстров для перемещения.");
            return false;
        }
        pendingMoveChosenMonster = new PendingMoveChosenMonster(agent.getId(), null);
        notes.append(" Выберите монстра в любой локации для перемещения: ")
                .append(String.join(", ", targets.stream().map(this::boardMonsterChoiceLabel).toList()))
                .append(".");
        return true;
    }

    private void applyDiscardChosenMonster(String instanceId, StringBuilder notes) {
        BoardMonster target = findBoardMonster(instanceId);
        if (target == null || target.isDefeated()) {
            logger.info("Location contact discard_chosen_monster: monster missing instanceId={}", instanceId);
            notes.append(" Монстр не найден на поле.");
            return;
        }
        state.getBoardMonsters().remove(target);
        logger.info(
                "Location contact discard_chosen_monster: discarded {} ({}) from {}",
                target.getDefinitionId(),
                target.getInstanceId(),
                target.getLocationId());
        notes.append(" Сброшен монстр ")
                .append(target.getDefinitionId())
                .append(" (")
                .append(target.getInstanceId())
                .append(") из ")
                .append(target.getLocationId())
                .append(".");
    }

    private boolean beginDiscardChosenMonsterChoice(GamePlayer agent, StringBuilder notes) {
        List<BoardMonster> targets = listActiveBoardMonsters();
        logger.info(
                "Location contact discard_chosen_monster: begin agent={} boardMonsters={}",
                agent.getId(),
                targets.size());
        if (targets.isEmpty()) {
            notes.append(" На поле нет монстров для сброса.");
            return false;
        }
        pendingDiscardChosenMonster = new PendingDiscardChosenMonster(agent.getId());
        notes.append(" Выберите монстра в любой локации для сброса: ")
                .append(String.join(", ", targets.stream().map(this::boardMonsterChoiceLabel).toList()))
                .append(".");
        return true;
    }

    /**
     * GAP-DISCARD-GATE: «сбросьте 1 заклинание, чтобы сбросить 1 врата на свой выбор»
     * ({@code yog.contact07.sea}). Candidate gates are re-read from the live portal list at prompt time,
     * so a gate that closed in between simply disappears from the options.
     */
    private boolean beginDiscardChosenGateChoice(GamePlayer agent, StringBuilder notes) {
        List<String> gates = allGateLocationIds();
        logger.info(
                "Location contact discard_chosen_gate: begin agent={} gates={}",
                agent.getId(),
                gates.size());
        if (gates.isEmpty()) {
            notes.append(" На поле нет открытых врат для сброса.");
            return false;
        }
        pendingDiscardChosenGate = new PendingDiscardChosenGate(agent.getId());
        notes.append(" Выберите врата для сброса: ")
                .append(String.join(", ", gates))
                .append(".");
        return true;
    }

    /**
     * Removes the portal at {@code locationId}, reusing {@link #closeGateAtBoardLocation} so the gate
     * card goes back to the gate stack and the 「forbidden to close gates」mythos restriction still applies.
     */
    private void applyDiscardChosenGate(String locationId, StringBuilder notes) {
        if (locationId == null || locationId.isBlank()) {
            notes.append(" Локация врат не указана.");
            return;
        }
        if (!closeGateAtBoardLocation(locationId)) {
            logger.info("Location contact discard_chosen_gate: gate missing locationId={}", locationId);
            notes.append(" Врата в этой локации не найдены или закрывать их сейчас нельзя.");
            return;
        }
        logger.info("Location contact discard_chosen_gate: discarded gate at {}", locationId);
        notes.append(" Сброшены врата в локации ").append(locationId).append(".");
    }

    private boolean beginPullMonsterCombatChoice(GamePlayer agent, StringBuilder notes) {
        List<BoardMonster> targets = listNonEpicBoardMonsters();
        logger.info(
                "Location contact pull_chosen_monster_combat: begin agent={} nonEpicMonsters={}",
                agent.getId(),
                targets.size());
        if (targets.isEmpty()) {
            notes.append(" На поле нет обычных (не эпических) монстров для выбора.");
            return false;
        }
        pendingPullMonsterCombat = new PendingPullMonsterCombat(agent.getId());
        notes.append(" Выберите обычного монстра в любой локации (переместить к вам и бой): ")
                .append(String.join(", ", targets.stream().map(this::boardMonsterChoiceLabel).toList()))
                .append(".");
        return true;
    }

    private List<BoardMonster> listActiveBoardMonsters() {
        return state.getBoardMonsters().stream()
                .filter(m -> m != null && !m.isDefeated())
                .toList();
    }

    private String boardMonsterChoiceLabel(BoardMonster m) {
        return m.getDefinitionId() + "@" + m.getLocationId() + " hp=" + m.getRemainingToughness();
    }

    private boolean applyDamageToChosenMonster(GamePlayer agent, String instanceId, int damage, StringBuilder notes) {
        if (instanceId == null || instanceId.isBlank() || damage <= 0) {
            logger.warn("Location contact damage_chosen_monster: invalid instanceId={} damage={}", instanceId, damage);
            return false;
        }
        List<BoardMonster> board = state.getBoardMonsters();
        BoardMonster target = null;
        for (BoardMonster m : board) {
            if (m != null && instanceId.equals(m.getInstanceId())) {
                target = m;
                break;
            }
        }
        if (target == null || target.isDefeated()) {
            logger.info(
                    "Location contact damage_chosen_monster: monster not found or already defeated instanceId={}",
                    instanceId);
            notes.append(" Монстр ").append(instanceId).append(" не найден на поле.");
            return false;
        }
        int before = target.getRemainingToughness();
        int next = before - damage;
        target.setRemainingToughness(next);
        logger.info(
                "Location contact damage_chosen_monster: {} ({}) at {} damage={} hp {}→{} defeated={}",
                target.getDefinitionId(),
                target.getInstanceId(),
                target.getLocationId(),
                damage,
                before,
                Math.max(0, next),
                target.isDefeated());
        if (target.isDefeated()) {
            notifyMonsterDefeatedForMythos(agent, target);
            board.remove(target);
            notes.append(" Монстр ")
                    .append(target.getDefinitionId())
                    .append(" в ")
                    .append(target.getLocationId())
                    .append(" побеждён (урон ")
                    .append(damage)
                    .append(").");
        } else {
            notes.append(" Монстр ")
                    .append(target.getDefinitionId())
                    .append(" в ")
                    .append(target.getLocationId())
                    .append(": −")
                    .append(damage)
                    .append(" здоровья (осталось ")
                    .append(target.getRemainingToughness())
                    .append(").");
        }
        return true;
    }

    private boolean beginChosenMonsterDamageChoice(GamePlayer agent, int damage, StringBuilder notes) {
        List<BoardMonster> targets = listActiveBoardMonsters();
        logger.info(
                "Location contact damage_chosen_monster: begin agent={} damage={} boardMonsters={}",
                agent.getId(),
                damage,
                targets.size());
        if (targets.isEmpty()) {
            notes.append(" На поле нет монстров для выбора.");
            return false;
        }
        pendingChosenMonsterDamage = new PendingChosenMonsterDamage(agent.getId(), Math.max(1, damage));
        notes.append(" Выберите монстра в любой локации (−")
                .append(damage)
                .append(" здоровья): ")
                .append(String.join(", ", targets.stream().map(this::boardMonsterChoiceLabel).toList()))
                .append(".");
        return true;
    }

    private List<String> buildChosenMonsterDamageOptions(List<BoardMonster> targets) {
        List<String> out = new ArrayList<>();
        out.add(CANCEL);
        for (BoardMonster m : targets) {
            out.add(PICK_CHOSEN_MONSTER_DAMAGE_PREFIX + m.getInstanceId());
        }
        return out;
    }

    private static String monsterInstanceIdFromPickMonChoice(String choice) {
        if (choice == null || choice.isBlank()) {
            return null;
        }
        String prefix = PICK_CHOSEN_MONSTER_DAMAGE_PREFIX;
        if (!choice.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return null;
        }
        String id = choice.substring(prefix.length()).trim();
        return id.isEmpty() ? null : id;
    }

    /** GAP-DISCARD-GATE: build the gate-pick option list ({@code CANCEL} first, then one per open gate). */
    private List<String> buildDiscardChosenGateOptions(List<String> gateLocationIds) {
        List<String> out = new ArrayList<>();
        out.add(CANCEL);
        if (gateLocationIds != null) {
            for (String loc : gateLocationIds) {
                if (loc != null && !loc.isBlank()) {
                    out.add(PICK_CHOSEN_GATE_PREFIX + loc.trim());
                }
            }
        }
        return out;
    }

    private static String gateLocationIdFromPickChoice(String choice) {
        if (choice == null || choice.isBlank()) {
            return null;
        }
        String prefix = PICK_CHOSEN_GATE_PREFIX;
        if (!choice.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return null;
        }
        String id = choice.substring(prefix.length()).trim();
        return id.isEmpty() ? null : id;
    }

    private boolean beginSpawnClueInChosenLocationChoice(GamePlayer agent, StringBuilder notes) {
        if (locationService == null) {
            notes.append(" Выбор локации для улики недоступен.");
            return false;
        }
        pendingSpawnClueChosenLocation = new PendingSpawnClueChosenLocation(agent.getId());
        notes.append(" Выберите локацию для улики (PICK_LOC:<id>).");
        logger.info("Location contact spawn_clue_in_chosen_location: begin agent={}", agent.getId());
        return true;
    }

    private boolean spawnClueAtBoardLocation(String locationIdRaw, StringBuilder notes) {
        if (locationIdRaw == null || locationIdRaw.isBlank() || locationService == null || depo == null) {
            return false;
        }
        String resolved = locationService.resolveBoardLocationId(locationIdRaw.trim());
        if (resolved == null || resolved.isBlank()) {
            resolved = locationIdRaw.trim();
        }
        if (locationService.findById(resolved).isEmpty()) {
            return false;
        }
        Clue next = depo.acquireClue();
        if (next == null) {
            notes.append(" Нет улик в банке.");
            return false;
        }
        if (next.getId() != null
                && state.getVisibleClues().stream()
                        .anyMatch(c -> c.getId() != null && c.getId().equals(next.getId()))) {
            depo.returnClue(next);
            notes.append(" Улика уже на поле.");
            return false;
        }
        next.setCityId(resolved);
        state.getVisibleClues().add(next);
        notes.append(" Улика ")
                .append(next.getId() != null ? next.getId() : "?")
                .append(" выложена в ")
                .append(resolved)
                .append(".");
        return true;
    }

    private void autoApplyPendingSpawnClueChosenLocation(GamePlayer agent) {
        if (pendingSpawnClueChosenLocation == null || locationService == null) {
            return;
        }
        List<String> locations = locationService.getLocations().stream()
                .map(Location::getId)
                .filter(id -> id != null && !id.isBlank())
                .map(String::trim)
                .distinct()
                .sorted()
                .toList();
        if (locations.isEmpty()) {
            return;
        }
        String pick = locations.get(new java.security.SecureRandom().nextInt(locations.size()));
        StringBuilder notes = new StringBuilder();
        spawnClueAtBoardLocation(pick, notes);
        state.setLastPrompt(state.getLastPrompt() + " (таймаут: улика в " + pick + ")." + notes);
    }

    private boolean beginLocationMonsterDamageChoice(GamePlayer agent, int damage, StringBuilder notes) {
        if (locationService == null) {
            notes.append(" Выбор локации для урона монстрам недоступен.");
            return false;
        }
        pendingLocationMonsterDamage = new PendingLocationMonsterDamage(agent.getId(), Math.max(1, damage));
        notes.append(" Выберите локацию: каждый монстр там теряет ")
                .append(damage)
                .append(" здоровья.");
        return true;
    }

    private List<String> buildLocationMonsterDamageOptions() {
        List<String> out = new ArrayList<>();
        out.add(CANCEL);
        if (locationService != null) {
            locationService.getLocations().stream()
                    .map(Location::getId)
                    .filter(id -> id != null && !id.isBlank())
                    .map(String::trim)
                    .distinct()
                    .sorted(Comparator.naturalOrder())
                    .forEach(id -> out.add(PICK_LOCATION_MONSTER_DAMAGE_PREFIX + id));
        }
        return out;
    }

    private static String locationIdFromPickLocChoice(String choice) {
        if (choice == null || choice.isBlank()) {
            return null;
        }
        String prefix = PICK_LOCATION_MONSTER_DAMAGE_PREFIX;
        if (!choice.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return null;
        }
        String id = choice.substring(prefix.length()).trim();
        return id.isEmpty() ? null : id;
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
     * Subfolder under {@code static/assets/contact/search/} named like {@code ancient_ones.properties}
     * {@code ancientoneN.id} (e.g. {@code azathoth}, {@code cthulhu}).
     */
    private String resolveResearchSearchDeckFolder() {
        String ancientId = state.getAncientOneId();
        if (ancientId != null && !ancientId.isBlank()) {
            return ancientId.trim().toLowerCase(Locale.ROOT);
        }
        List<AncientOne> ancients = ancientOneService.getAncientOnes();
        if (!ancients.isEmpty() && ancients.get(0).getId() != null && !ancients.get(0).getId().isBlank()) {
            return ancients.get(0).getId().trim().toLowerCase(Locale.ROOT);
        }
        return "azathoth";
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
        return applyContactSkillRule(agent, locationId, found, contactNote, rule.get(), null, null, "search");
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

    /**
     * @return pre-roll notes, or {@code null} if the contact waits for a pre-roll player choice
     */
    private String applyContactPreRollEffects(
            GamePlayer agent,
            Clue found,
            List<ContactEffect> effects,
            String locationId,
            SearchContactDefinition rule,
            String contactNote,
            String logDeckOverride,
            String logContactOverride,
            String resolutionKind,
            String stem) {
        if (effects == null || effects.isEmpty()) {
            return "";
        }
        StringBuilder preNotesBuilder = new StringBuilder();
        boolean needsChoice = applyContactResolutionEffects(
                agent, found, effects, SearchContactEffectPhase.PRE_ROLL, preNotesBuilder);
        if (needsChoice) {
            state.setLastPrompt(
                    stem + " — выберите локацию для улики." + preNotesBuilder + contactNote
                            + searchContactResolutionSuffix(
                                    agent, rule, null, null, logDeckOverride, logContactOverride, resolutionKind));
            return null;
        }
        return preNotesBuilder.toString();
    }

    /**
     * Skill / optional flow shared by research (clue) contacts and location deck contacts.
     *
     * @param resolutionKind {@code search} or {@code location} (prompts and optional-offer behavior)
     */
    private boolean applyContactSkillRule(
            GamePlayer agent,
            String locationId,
            Clue found,
            String contactNote,
            SearchContactDefinition rule,
            String logDeckOverride,
            String logContactOverride,
            String resolutionKind) {
        String stem = "location".equals(resolutionKind) ? "Location contact" : "Search contact";
        Optional<Location> locOpt = locationService.findById(locationId);
        if (!locationMatchesContactSpace(locOpt.orElse(null), rule.getRequiredSpace())) {
            String here = locOpt.map(Location::getSpace).orElse("unknown");
            String locId = locOpt.map(Location::getId).orElse("?");
            String reqBranch = normalizeContactSpace(rule.getRequiredSpace());
            logger.warn(
                    "{} space mismatch: boardLocation={} boardSpace={} locationId={} requiredBranch={} deck={} card={}",
                    stem,
                    locationId,
                    normalizeContactSpace(here),
                    locId,
                    reqBranch.isEmpty() ? "any" : reqBranch,
                    pickLogDeck(logDeckOverride),
                    pickLogContactId(logContactOverride));
            state.setLastPrompt(stem + " cannot be resolved here (requires "
                    + rule.getRequiredSpace().trim() + "; space=" + here + ", id=" + locId + ")." + contactNote
                    + investigatorCluesFootnote(agent));
            return true;
        }
        String preNotes =
                applyContactPreRollEffects(
                        agent,
                        found,
                        rule.getPreRollEffects(),
                        locationId,
                        rule,
                        contactNote,
                        logDeckOverride,
                        logContactOverride,
                        resolutionKind,
                        stem);
        if (preNotes == null) {
            return false;
        }
        if (!rule.getPreRollEffects().isEmpty()) {
            logSearchContactPreRoll(locationId, rule, logDeckOverride, logContactOverride, resolutionKind);
        }
        if (rule.hasOptionalOffer()) {
            String offer = rule.getOptionalOffer().trim();
            Optional<SearchContactOptionalOfferParser.ParsedSpendClueOffer> spendClue =
                    SearchContactOptionalOfferParser.parseSpendClue(offer);
            if (spendClue.isPresent()) {
                this.pendingSearchOffer = new PendingSearchOffer(
                        agent.getId(),
                        locationId,
                        "",
                        offer,
                        rule.getOptionalDecline() != null ? rule.getOptionalDecline().trim() : "",
                        rule.getOptionalAcceptExtra() != null ? rule.getOptionalAcceptExtra().trim() : "");
                logger.info(
                        "{} optional spend-clue offer pending: boardLocation={} {}",
                        stem,
                        locationId,
                        searchContactRuleKeyPrefix(rule));
                state.setLastPrompt(
                        "По желанию: "
                                + SearchContactOptionalOfferParser.spendClueOfferSummaryRu(spendClue.get())
                                + ". Согласиться или отказаться."
                                + preNotes
                                + contactNote
                                + investigatorCluesFootnote(agent)
                                + searchContactResolutionSuffix(
                                        agent, rule, null, null, logDeckOverride, logContactOverride, resolutionKind));
                return false;
            }
            Optional<SearchContactOptionalOfferParser.ParsedSpendSpellOffer> spendSpell =
                    SearchContactOptionalOfferParser.parseSpendSpell(offer);
            if (spendSpell.isPresent()) {
                this.pendingSearchOffer = new PendingSearchOffer(
                        agent.getId(),
                        locationId,
                        "",
                        offer,
                        rule.getOptionalDecline() != null ? rule.getOptionalDecline().trim() : "",
                        rule.getOptionalAcceptExtra() != null ? rule.getOptionalAcceptExtra().trim() : "");
                logger.info(
                        "{} optional spend-spell offer pending: boardLocation={} {}",
                        stem,
                        locationId,
                        searchContactRuleKeyPrefix(rule));
                state.setLastPrompt(
                        "По желанию: сбросить "
                                + spendSpell.get().spellsToSpend()
                                + " заклинание(й)"
                                + ", затем "
                                + SearchContactOptionalOfferParser.spendSpellOfferSummaryRu(spendSpell.get())
                                + ". Согласиться или отказаться."
                                + preNotes
                                + contactNote
                                + searchContactResolutionSuffix(
                                        agent, rule, null, null, logDeckOverride, logContactOverride, resolutionKind));
                return false;
            }
            Optional<SearchContactOptionalOfferParser.ParsedImproveSkillOffer> improveSkill =
                    SearchContactOptionalOfferParser.parseImproveSkill(offer);
            if (improveSkill.isPresent()) {
                this.pendingSearchOffer = new PendingSearchOffer(
                        agent.getId(),
                        locationId,
                        "",
                        offer,
                        rule.getOptionalDecline() != null ? rule.getOptionalDecline().trim() : "",
                        rule.getOptionalAcceptExtra() != null ? rule.getOptionalAcceptExtra().trim() : "");
                logger.info(
                        "{} optional improve-skill offer pending: boardLocation={} {}",
                        stem,
                        locationId,
                        searchContactRuleKeyPrefix(rule));
                state.setLastPrompt(
                        "По желанию: "
                                + SearchContactOptionalOfferParser.improveSkillOfferSummaryRu(improveSkill.get())
                                + ". Согласиться или отказаться."
                                + preNotes
                                + contactNote
                                + investigatorCluesFootnote(agent)
                                + searchContactResolutionSuffix(
                                        agent, rule, null, null, logDeckOverride, logContactOverride, resolutionKind));
                return false;
            }
            Optional<SearchContactOptionalOfferParser.ParsedDelayOffer> delay =
                    SearchContactOptionalOfferParser.parseDelay(offer);
            if (delay.isPresent()) {
                if (isDelayOfferApplicable(agent, delay.get())) {
                    this.pendingSearchOffer = new PendingSearchOffer(
                            agent.getId(),
                            locationId,
                            "",
                            offer,
                            rule.getOptionalDecline() != null ? rule.getOptionalDecline().trim() : "",
                            rule.getOptionalAcceptExtra() != null ? rule.getOptionalAcceptExtra().trim() : "");
                    logger.info(
                            "{} optional delay offer pending: boardLocation={} {}",
                            stem,
                            locationId,
                            searchContactRuleKeyPrefix(rule));
                    state.setLastPrompt(
                            "По желанию: "
                                    + delayOfferSummaryForAgent(agent, delay.get())
                                    + ". Согласиться или отказаться."
                                    + preNotes
                                    + contactNote
                                    + investigatorCluesFootnote(agent)
                                    + searchContactResolutionSuffix(
                                            agent, rule, null, null, logDeckOverride, logContactOverride, resolutionKind));
                    return false;
                }
                logger.info(
                        "{} optional delay offer skipped (no applicable pay effects): boardLocation={} {}",
                        stem,
                        locationId,
                        searchContactRuleKeyPrefix(rule));
            } else {
                Optional<SearchContactOptionalOfferParser.ParsedTakeConditionOffer> takeCondition =
                        SearchContactOptionalOfferParser.parseTakeCondition(offer);
                if (takeCondition.isPresent()) {
                    this.pendingSearchOffer = new PendingSearchOffer(
                            agent.getId(),
                            locationId,
                            "",
                            offer,
                            rule.getOptionalDecline() != null ? rule.getOptionalDecline().trim() : "",
                            rule.getOptionalAcceptExtra() != null ? rule.getOptionalAcceptExtra().trim() : "");
                    logger.info(
                            "{} optional take-condition offer pending: boardLocation={} {}",
                            stem,
                            locationId,
                            searchContactRuleKeyPrefix(rule));
                    state.setLastPrompt(
                            "По желанию: "
                                    + SearchContactOptionalOfferParser.takeConditionOfferSummaryRu(takeCondition.get())
                                    + ". Согласиться или отказаться."
                                    + preNotes
                                    + contactNote
                                    + investigatorCluesFootnote(agent)
                                    + searchContactResolutionSuffix(
                                            agent, rule, null, null, logDeckOverride, logContactOverride, resolutionKind));
                    return false;
                }
            }
            if (found == null) {
                logger.warn(
                        "{} optional offer ignored (no board clue context): {}",
                        stem,
                        offer);
            } else {
                Optional<SearchContactOptionalOfferParser.ParsedAcquireOffer> parsed =
                        SearchContactOptionalOfferParser.parseAcquire(offer);
                if (parsed.isEmpty()) {
                    logger.warn("Unknown search contact optionalOffer: {}", offer);
                } else {
                    String cid = found.getId();
                    if (cid == null || cid.isBlank()) {
                        state.setLastPrompt(stem + " optional offer: clue id missing." + preNotes + contactNote
                                + searchContactResolutionSuffix(
                                        agent, rule, null, null, logDeckOverride, logContactOverride, resolutionKind));
                        return true;
                    }
                    this.pendingSearchOffer = new PendingSearchOffer(
                            agent.getId(),
                            locationId,
                            cid,
                            offer,
                            rule.getOptionalDecline() != null ? rule.getOptionalDecline().trim() : "",
                            rule.getOptionalAcceptExtra() != null ? rule.getOptionalAcceptExtra().trim() : "");
                    logger.info(
                            "Search contact optional offer pending: boardLocation={} {}",
                            locationId,
                            searchContactRuleKeyPrefix(rule));
                    state.setLastPrompt(
                            "Дополнительно: можете согласиться на эффект из контакта или отказаться. "
                                    + optionalAcquireSummaryRu(parsed.get())
                                    + preNotes + contactNote
                                    + searchContactResolutionSuffix(
                                            agent, rule, null, null, logDeckOverride, logContactOverride, resolutionKind));
                    return false;
                }
            }
        }
        if (rule.isSkipSkillCheck()) {
            StringBuilder skipNotes = new StringBuilder();
            boolean needsSkillChoice = applyContactResolutionEffects(
                    agent, found, rule.getOnSuccessEffects(), SearchContactEffectPhase.RESOLUTION_SUCCESS, skipNotes);
            logSearchContactResolution(locationId, rule, "onSuccess", rule.getOnSuccessEffects(), agent);
            state.setLastPrompt(stem + " resolved without a check at " + locationId + "." + preNotes + skipNotes
                    + contactNote
                    + searchContactResolutionSuffix(
                            agent, rule, "onSuccess", rule.getOnSuccessEffects(), logDeckOverride, logContactOverride, resolutionKind));
            return !needsSkillChoice;
        }
        String skillKey = normalizeContactSkillKey(
                rule.getSkill() == null || rule.getSkill().isBlank() ? "observation" : rule.getSkill());
        if (isAmbushCombatSkillKey(skillKey)) {
            StringBuilder combatNotes = new StringBuilder();
            String ambushFilter = resolveAmbushMonsterFilter(rule.getSkill(), null);
            boolean won = applyAmbushCombatAtInvestigator(agent, ambushFilter, combatNotes);
            if (rule.hasBranchedAfterFirstRoll()) {
                ContactCardSection sec = won ? rule.getSectionAfterFirstPass() : rule.getSectionAfterFirstFailure();
                String branchRu = won ? "секция 2 (после победы в засаде)" : "секция 3 (после провала в засаде)";
                String firstLine = " Засада: " + (won ? "победа" : "поражение") + " → " + branchRu + ".";
                return resolveContactCardSecondSection(
                        agent,
                        locationId,
                        found,
                        contactNote + firstLine + combatNotes,
                        sec,
                        rule,
                        logDeckOverride,
                        logContactOverride,
                        resolutionKind,
                        stem,
                        preNotes,
                        won ? "pass" : "fail");
            }
            if (won) {
                StringBuilder successNotes = new StringBuilder(combatNotes);
                boolean needsSkillChoice = applyContactResolutionEffects(
                        agent,
                        found,
                        rule.getOnSuccessEffects(),
                        SearchContactEffectPhase.RESOLUTION_SUCCESS,
                        successNotes);
                logSearchContactResolution(locationId, rule, "onSuccess", rule.getOnSuccessEffects(), agent);
                state.setLastPrompt(stem + " ambush won at " + locationId + "." + preNotes + successNotes + contactNote
                        + searchContactResolutionSuffix(
                                agent, rule, "onSuccess", rule.getOnSuccessEffects(), logDeckOverride, logContactOverride, resolutionKind));
                return !needsSkillChoice;
            }
            StringBuilder failureNotes = new StringBuilder(combatNotes);
            boolean needsChoice = applyContactResolutionEffects(
                    agent,
                    found,
                    rule.getOnFailureEffects(),
                    SearchContactEffectPhase.RESOLUTION_FAILURE,
                    failureNotes);
            logSearchContactResolution(locationId, rule, "onFailure", rule.getOnFailureEffects(), agent);
            state.setLastPrompt(stem + " ambush lost at " + locationId + "." + preNotes + failureNotes + contactNote
                    + searchContactResolutionSuffix(
                            agent, rule, "onFailure", rule.getOnFailureEffects(), logDeckOverride, logContactOverride, resolutionKind));
            return !needsChoice;
        }
        int diceBonus = rule.getDiceBonus();
        String skillDisplay = formatSearchContactSkillDisplay(skillKey, diceBonus);
        int dicePool = Math.max(1, resolveSkillDiceFor(agent, skillKey) + diceBonus);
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
        if (rule.hasBranchedAfterFirstRoll()) {
            ContactCardSection sec = success ? rule.getSectionAfterFirstPass() : rule.getSectionAfterFirstFailure();
            String branchRu = success ? "секция 2 (после успеха первой проверки)" : "секция 3 (после провала первой проверки)";
            String firstLine =
                    " Первая проверка: " + skillDisplay + ", rolls=" + check.rolls() + ", successes=" + check.successes()
                            + ", need " + need + " → " + branchRu + ".";
            return resolveContactCardSecondSection(
                    agent,
                    locationId,
                    found,
                    contactNote + firstLine,
                    sec,
                    rule,
                    logDeckOverride,
                    logContactOverride,
                    resolutionKind,
                    stem,
                    preNotes,
                    success ? "pass" : "fail");
        }
        if (!success) {
            StringBuilder failureNotes = new StringBuilder();
            boolean needsChoice = applyContactResolutionEffects(
                    agent,
                    found,
                    rule.getOnFailureEffects(),
                    SearchContactEffectPhase.RESOLUTION_FAILURE,
                    failureNotes);
            logSearchContactResolution(locationId, rule, "onFailure", rule.getOnFailureEffects(), agent);
            state.setLastPrompt(stem + " failed at " + locationId + " (" + skillDisplay
                    + ", rolls=" + check.rolls() + ", successes=" + check.successes() + ", need " + need + ")."
                    + preNotes + failureNotes + contactNote
                    + searchContactResolutionSuffix(
                            agent, rule, "onFailure", rule.getOnFailureEffects(), logDeckOverride, logContactOverride, resolutionKind));
            return !needsChoice;
        }
        StringBuilder successNotes = new StringBuilder();
        boolean needsSkillChoice = applyContactResolutionEffects(
                agent,
                found,
                rule.getOnSuccessEffects(),
                SearchContactEffectPhase.RESOLUTION_SUCCESS,
                successNotes);
        logSearchContactResolution(locationId, rule, "onSuccess", rule.getOnSuccessEffects(), agent);
        state.setLastPrompt(stem + " succeeded at " + locationId + " (" + skillDisplay
                + ", rolls=" + check.rolls() + ", successes=" + check.successes() + ")."
                + preNotes + successNotes + contactNote
                + searchContactResolutionSuffix(
                        agent, rule, "onSuccess", rule.getOnSuccessEffects(), logDeckOverride, logContactOverride, resolutionKind));
        return !needsSkillChoice;
    }

    /**
     * Вторая или третья секция карты контакта (после первой проверки): своя preRoll, при необходимости вторая проверка.
     */
    private boolean resolveContactCardSecondSection(
            GamePlayer agent,
            String locationId,
            Clue found,
            String contactNote,
            ContactCardSection sec,
            SearchContactDefinition rule,
            String logDeckOverride,
            String logContactOverride,
            String resolutionKind,
            String stem,
            String preNotes,
            String branchKeyForLog) {
        String pre2 =
                applyContactPreRollEffects(
                        agent,
                        found,
                        sec.getPreRollEffects(),
                        locationId,
                        rule,
                        contactNote,
                        logDeckOverride,
                        logContactOverride,
                        resolutionKind,
                        stem);
        if (pre2 == null) {
            return false;
        }
        String combinedPre = preNotes + pre2;
        if (sec.isSkipSkillCheck()) {
            StringBuilder secNotes = new StringBuilder();
            boolean needsSkillChoice = applyContactResolutionEffects(
                    agent, found, sec.getOnSuccessEffects(), SearchContactEffectPhase.RESOLUTION_SUCCESS, secNotes);
            logSearchContactResolution(locationId, rule, "onSuccess", sec.getOnSuccessEffects(), agent);
            state.setLastPrompt(stem + " «" + branchKeyForLog + "» без второй проверки at " + locationId + "." + combinedPre + secNotes
                    + contactNote
                    + searchContactResolutionSuffix(
                            agent, rule, "onSuccess", sec.getOnSuccessEffects(), logDeckOverride, logContactOverride, resolutionKind));
            return !needsSkillChoice;
        }
        String skillKey = normalizeContactSkillKey(
                sec.getSkill() == null || sec.getSkill().isBlank() ? "observation" : sec.getSkill());
        int diceBonus = sec.getDiceBonus();
        String skillDisplay = formatSearchContactSkillDisplay(skillKey, diceBonus);
        int dicePool = Math.max(1, resolveSkillDiceFor(agent, skillKey) + diceBonus);
        SkillCheckService.SkillCheckResult check;
        if (skillCheckService != null) {
            check = skillCheckService.rollWithRuntime(
                    resolveInvestigatorKey(agent),
                    skillKey,
                    dicePool,
                    List.of(),
                    abilityRuntime,
                    new java.security.SecureRandom());
        } else {
            check = new SkillCheckService().roll(dicePool);
        }
        int need2 = Math.max(1, sec.getSuccessesRequired());
        boolean success2 = check.successes() >= need2;
        if (!success2) {
            StringBuilder failureNotes = new StringBuilder();
            boolean needsChoice = applyContactResolutionEffects(
                    agent,
                    found,
                    sec.getOnFailureEffects(),
                    SearchContactEffectPhase.RESOLUTION_FAILURE,
                    failureNotes);
            logSearchContactResolution(locationId, rule, "onFailure", sec.getOnFailureEffects(), agent);
            state.setLastPrompt(stem + " «" + branchKeyForLog + "» провал второй проверки at " + locationId + " (" + skillDisplay
                    + ", rolls=" + check.rolls() + ", successes=" + check.successes() + ", need " + need2 + ")."
                    + combinedPre + failureNotes + contactNote
                    + searchContactResolutionSuffix(
                            agent, rule, "onFailure", sec.getOnFailureEffects(), logDeckOverride, logContactOverride, resolutionKind));
            return !needsChoice;
        }
        StringBuilder secSuccessNotes = new StringBuilder();
        boolean needsSkillChoice = applyContactResolutionEffects(
                agent, found, sec.getOnSuccessEffects(), SearchContactEffectPhase.RESOLUTION_SUCCESS, secSuccessNotes);
        logSearchContactResolution(locationId, rule, "onSuccess", sec.getOnSuccessEffects(), agent);
        state.setLastPrompt(stem + " «" + branchKeyForLog + "» успех второй проверки at " + locationId + " (" + skillDisplay
                + ", rolls=" + check.rolls() + ", successes=" + check.successes() + ")."
                + combinedPre + secSuccessNotes + contactNote
                + searchContactResolutionSuffix(
                        agent, rule, "onSuccess", sec.getOnSuccessEffects(), logDeckOverride, logContactOverride, resolutionKind));
        return !needsSkillChoice;
    }

    private String pickLogDeck(String logDeckOverride) {
        if (logDeckOverride != null && !logDeckOverride.isBlank()) {
            return logDeckOverride.trim();
        }
        return state.getLastSearchContactDeck() != null ? state.getLastSearchContactDeck() : "?";
    }

    private String pickLogContactId(String logContactOverride) {
        if (logContactOverride != null && !logContactOverride.isBlank()) {
            return logContactOverride.trim();
        }
        return state.getLastSearchContactId() != null ? state.getLastSearchContactId() : "?";
    }

    private static String normalizeContactSkillKey(String raw) {
        String s = raw == null || raw.isBlank() ? "observation" : raw.trim().toLowerCase(Locale.ROOT);
        if ("willpower".equals(s)) {
            return "will";
        }
        return s;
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
        String offerRaw = pendingSearchOffer.optionalOfferRaw();
        Optional<SearchContactOptionalOfferParser.ParsedSpendClueOffer> spendClue =
                SearchContactOptionalOfferParser.parseSpendClue(offerRaw);
        if (spendClue.isPresent()) {
            resolvePendingSpendClueOffer(agent, accept, spendClue.get());
            return;
        }
        Optional<SearchContactOptionalOfferParser.ParsedSpendSpellOffer> spendSpell =
                SearchContactOptionalOfferParser.parseSpendSpell(offerRaw);
        if (spendSpell.isPresent()) {
            resolvePendingSpendSpellOffer(agent, accept, spendSpell.get());
            return;
        }
        Optional<SearchContactOptionalOfferParser.ParsedImproveSkillOffer> improveSkill =
                SearchContactOptionalOfferParser.parseImproveSkill(offerRaw);
        if (improveSkill.isPresent()) {
            resolvePendingImproveSkillOffer(agent, accept, improveSkill.get());
            return;
        }
        Optional<SearchContactOptionalOfferParser.ParsedDelayOffer> delay =
                SearchContactOptionalOfferParser.parseDelay(offerRaw);
        if (delay.isPresent()) {
            resolvePendingDelayOffer(agent, accept, delay.get());
            return;
        }
        Optional<SearchContactOptionalOfferParser.ParsedTakeConditionOffer> takeCondition =
                SearchContactOptionalOfferParser.parseTakeCondition(offerRaw);
        if (takeCondition.isPresent()) {
            resolvePendingTakeConditionOffer(agent, accept, takeCondition.get());
            return;
        }
        Optional<SearchContactOptionalOfferParser.ParsedAcquireOffer> parsed =
                SearchContactOptionalOfferParser.parseAcquire(offerRaw);
        if (parsed.isEmpty()) {
            state.setLastPrompt("Search contact offer unparseable: " + offerRaw);
            return;
        }
        String locationId = pendingSearchOffer.locationId();
        String clueId = pendingSearchOffer.clueId();
        if (accept) {
            Clue board = findVisibleClueAtLocation(locationId, clueId);
            StringBuilder notes = new StringBuilder();
            if (board != null && state.getVisibleClues().contains(board)) {
                state.getVisibleClues().remove(board);
                if (clueId != null
                        && !clueId.isBlank()
                        && agent.getClues() != null
                        && !agent.getClues().contains(clueId.trim())) {
                    agent.getClues().add(clueId.trim());
                    notes.append(" Улика в руке следователя (жетон с поля): ").append(clueId.trim()).append(".");
                }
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
            String extraRaw = pendingSearchOffer.optionalAcceptExtraRaw();
            if (extraRaw != null && !extraRaw.isBlank()) {
                notes.append(applySearchContactEffects(
                        agent,
                        null,
                        SearchContactRuleService.parseEffectList(extraRaw),
                        SearchContactEffectPhase.RESOLUTION_SUCCESS));
            }
            state.setLastPrompt("Вы согласились на дополнительный эффект контакта." + notes);
        } else {
            String declineRaw = pendingSearchOffer.optionalDeclineRaw();
            if (declineRaw != null && !declineRaw.isBlank()) {
                Clue board = findVisibleClueAtLocation(locationId, clueId);
                String extra = applySearchContactEffects(
                        agent,
                        board,
                        SearchContactRuleService.parseEffectList(declineRaw),
                        SearchContactEffectPhase.PRE_ROLL);
                state.setLastPrompt("Вы отказались от дополнительного эффекта контакта." + extra);
            } else {
                state.setLastPrompt("Вы отказались от дополнительного эффекта; улика остаётся на поле.");
            }
        }
    }

    private void resolvePendingDelayOffer(
            GamePlayer agent, boolean accept, SearchContactOptionalOfferParser.ParsedDelayOffer offer) {
        if (accept) {
            StringBuilder notes = new StringBuilder();
            ContactEffect detained = new ContactEffect();
            detained.setType("delayed");
            java.util.List<ContactEffect> effects = new java.util.ArrayList<>();
            effects.add(detained);
            effects.addAll(offer.payEffects());
            boolean needsSkillChoice = applyContactResolutionEffects(
                    agent, null, effects, SearchContactEffectPhase.RESOLUTION_SUCCESS, notes);
            String extraRaw = pendingSearchOffer.optionalAcceptExtraRaw();
            if (extraRaw != null && !extraRaw.isBlank()) {
                notes.append(
                        applySearchContactEffects(
                                agent,
                                null,
                                SearchContactRuleService.parseEffectList(extraRaw),
                                SearchContactEffectPhase.RESOLUTION_SUCCESS));
            }
            state.setLastPrompt("Вы задержались по контакту." + notes + investigatorCluesFootnote(agent));
            if (needsSkillChoice) {
                return;
            }
        } else {
            String declineRaw = pendingSearchOffer.optionalDeclineRaw();
            if (declineRaw != null && !declineRaw.isBlank()) {
                String extra = applySearchContactEffects(
                        agent,
                        null,
                        SearchContactRuleService.parseEffectList(declineRaw),
                        SearchContactEffectPhase.PRE_ROLL);
                state.setLastPrompt("Вы отказались задержаться." + extra);
            } else {
                state.setLastPrompt("Вы отказались задержаться; контакт завершён без улучшения навыка.");
            }
        }
    }

    private void resolvePendingImproveSkillOffer(
            GamePlayer agent, boolean accept, SearchContactOptionalOfferParser.ParsedImproveSkillOffer offer) {
        if (accept) {
            ContactEffect improve = offer.improveEffect();
            if (!"improve_skill_choice".equalsIgnoreCase(improve.getType())) {
                state.setLastPrompt("Контакт: неподдерживаемый эффект улучшения навыка.");
                return;
            }
            int steps = Math.max(1, improve.amountOr(1));
            pendingWillTestAfterImprove = new PendingWillTestAfterImprove(
                    agent.getId(), offer.followUpSkill().trim(), offer.followUpFailureEffects());
            pendingSkillImprove = new PendingSkillImprove(agent.getId(), steps);
            state.setLastPrompt(
                    "Вы согласились улучшить навык. Выберите: LORE / INFLUENCE / OBSERVATION / STRENGTH / WILL."
                            + " Затем проверка "
                            + offer.followUpSkill()
                            + ".");
        } else {
            state.setLastPrompt("Вы отказались улучшать навык; контакт завершён без эффектов.");
        }
    }

    private void finishSkillImproveWithOptionalFollowUpTest(GamePlayer agent, StringBuilder notes) {
        if (pendingWillTestAfterImprove == null || !pendingWillTestAfterImprove.agentId().equals(agent.getId())) {
            return;
        }
        PendingWillTestAfterImprove follow = pendingWillTestAfterImprove;
        pendingWillTestAfterImprove = null;
        runFollowUpSkillTestAfterImprove(agent, follow, notes);
    }

    private void runFollowUpSkillTestAfterImprove(
            GamePlayer agent, PendingWillTestAfterImprove follow, StringBuilder notes) {
        String skillKey = normalizeContactSkillKey(follow.skillKey());
        int dicePool = Math.max(1, resolveSkillDiceFor(agent, skillKey));
        SkillCheckService.SkillCheckResult check;
        if (skillCheckService != null) {
            check = skillCheckService.rollWithRuntime(
                    resolveInvestigatorKey(agent),
                    skillKey,
                    dicePool,
                    List.of(),
                    abilityRuntime,
                    new java.security.SecureRandom());
        } else {
            check = new SkillCheckService().roll(dicePool);
        }
        int need = 1;
        boolean success = check.successes() >= need;
        notes.append(" Проверка ")
                .append(skillKey)
                .append(": rolls=")
                .append(check.rolls())
                .append(", successes=")
                .append(check.successes())
                .append(", need ")
                .append(need)
                .append(" → ")
                .append(success ? "успех" : "провал")
                .append(".");
        if (!success) {
            notes.append(
                    applySearchContactEffects(
                            agent,
                            null,
                            follow.onFailureEffects(),
                            SearchContactEffectPhase.RESOLUTION_FAILURE));
        }
    }

    private void resolvePendingTakeConditionOffer(
            GamePlayer agent, boolean accept, SearchContactOptionalOfferParser.ParsedTakeConditionOffer offer) {
        if (accept) {
            StringBuilder notes = new StringBuilder();
            boolean needsChoice = applyContactResolutionEffects(
                    agent, null, offer.payEffects(), SearchContactEffectPhase.RESOLUTION_SUCCESS, notes);
            String extraRaw = pendingSearchOffer.optionalAcceptExtraRaw();
            if (extraRaw != null && !extraRaw.isBlank()) {
                notes.append(
                        applySearchContactEffects(
                                agent,
                                null,
                                SearchContactRuleService.parseEffectList(extraRaw),
                                SearchContactEffectPhase.RESOLUTION_SUCCESS));
            }
            state.setLastPrompt("Вы приняли условие контакта." + notes + investigatorCluesFootnote(agent));
            if (needsChoice) {
                return;
            }
        } else {
            String declineRaw = pendingSearchOffer.optionalDeclineRaw();
            if (declineRaw != null && !declineRaw.isBlank()) {
                String extra = applySearchContactEffects(
                        agent,
                        null,
                        SearchContactRuleService.parseEffectList(declineRaw),
                        SearchContactEffectPhase.PRE_ROLL);
                state.setLastPrompt("Вы отказались от условия контакта." + extra);
            } else {
                state.setLastPrompt("Вы отказались от условия контакта; контакт завершён без эффектов.");
            }
        }
    }

    private void resolvePendingSpendClueOffer(
            GamePlayer agent, boolean accept, SearchContactOptionalOfferParser.ParsedSpendClueOffer offer) {
        if (accept) {
            StringBuilder notes = new StringBuilder();
            if (!spendInvestigatorClues(agent, offer.cluesToSpend(), notes)) {
                state.setLastPrompt(
                        "Недостаточно улик в руке (нужно "
                                + offer.cluesToSpend()
                                + ")."
                                + investigatorCluesFootnote(agent));
                return;
            }
            boolean needsChoice = applyContactResolutionEffects(
                    agent,
                    null,
                    offer.payEffects(),
                    SearchContactEffectPhase.RESOLUTION_SUCCESS,
                    notes);
            String extraRaw = pendingSearchOffer.optionalAcceptExtraRaw();
            if (extraRaw != null && !extraRaw.isBlank()) {
                notes.append(
                        applySearchContactEffects(
                                agent,
                                null,
                                SearchContactRuleService.parseEffectList(extraRaw),
                                SearchContactEffectPhase.RESOLUTION_SUCCESS));
            }
            state.setLastPrompt("Вы потратили улику по контакту." + notes + investigatorCluesFootnote(agent));
            if (needsChoice) {
                return;
            }
        } else {
            String declineRaw = pendingSearchOffer.optionalDeclineRaw();
            if (declineRaw != null && !declineRaw.isBlank()) {
                String extra = applySearchContactEffects(
                        agent,
                        null,
                        SearchContactRuleService.parseEffectList(declineRaw),
                        SearchContactEffectPhase.PRE_ROLL);
                state.setLastPrompt("Вы отказались от дополнительного эффекта контакта." + extra);
            } else {
                state.setLastPrompt("Вы отказались потратить улику; контакт завершён без улучшения навыка.");
            }
        }
    }

    /** Снимает {@code count} случайных улик из руки следователя. */
    private boolean spendInvestigatorClues(GamePlayer agent, int count, StringBuilder notes) {
        List<String> hand = agent.getClues();
        if (hand == null || hand.size() < count) {
            return false;
        }
        java.security.SecureRandom rng = new java.security.SecureRandom();
        for (int i = 0; i < count; i++) {
            String removed = hand.remove(rng.nextInt(hand.size()));
            notes.append(" Потрачена улика в руке: ").append(removed).append(".");
        }
        return true;
    }

    /**
     * GAP-DISCARD-GATE: resolve the {@code ?spend_spell(...)} contact offer — discard
     * {@code spellsToSpend} spell(s) from hand, then apply the paid effects.
     *
     * <p>Mirrors {@link #resolvePendingSpendClueOffer}. The card phrases the cost conditionally
     * («можете сбросить 1 заклинание, чтобы…»), so a player with an empty hand keeps the Clue from
     * the success branch and simply cannot buy the extra effect — that is the decline path, not an error.
     */
    private void resolvePendingSpendSpellOffer(
            GamePlayer agent, boolean accept, SearchContactOptionalOfferParser.ParsedSpendSpellOffer offer) {
        if (accept) {
            StringBuilder notes = new StringBuilder();
            if (!spendInvestigatorSpells(agent, offer.spellsToSpend(), notes)) {
                state.setLastPrompt(
                        "Недостаточно заклинаний в руке (нужно " + offer.spellsToSpend() + ").");
                return;
            }
            boolean needsChoice = applyContactResolutionEffects(
                    agent,
                    null,
                    offer.payEffects(),
                    SearchContactEffectPhase.RESOLUTION_SUCCESS,
                    notes);
            String extraRaw = pendingSearchOffer.optionalAcceptExtraRaw();
            if (extraRaw != null && !extraRaw.isBlank()) {
                notes.append(
                        applySearchContactEffects(
                                agent,
                                null,
                                SearchContactRuleService.parseEffectList(extraRaw),
                                SearchContactEffectPhase.RESOLUTION_SUCCESS));
            }
            state.setLastPrompt("Вы сбросили заклинание по контакту." + notes);
            if (needsChoice) {
                return;
            }
        } else {
            String declineRaw = pendingSearchOffer.optionalDeclineRaw();
            if (declineRaw != null && !declineRaw.isBlank()) {
                String extra = applySearchContactEffects(
                        agent,
                        null,
                        SearchContactRuleService.parseEffectList(declineRaw),
                        SearchContactEffectPhase.PRE_ROLL);
                state.setLastPrompt("Вы отказались от дополнительного эффекта контакта." + extra);
            } else {
                state.setLastPrompt("Вы отказались сбросить заклинание; контакт завершён без сброса врат.");
            }
        }
    }

    /**
     * Discards {@code count} spell(s) from the investigator's hand.
     *
     * <p>The card lets the player pick which spell to discard, but there is no spell-pick prompt for
     * contact costs yet (the same simplification {@code spendInvestigatorClues} makes for clues), so
     * the first spell in hand is dropped and logged by name. Raising a real pick prompt later only
     * needs this method to take an id instead of an index.
     */
    private boolean spendInvestigatorSpells(GamePlayer agent, int count, StringBuilder notes) {
        List<String> hand = agent.getSpells();
        if (hand == null || hand.size() < count) {
            return false;
        }
        for (int i = 0; i < count; i++) {
            String removed = hand.remove(0);
            notes.append(" Сброшено заклинание из руки: ").append(removed).append(".");
        }
        return true;
    }

    /**
     * Grants a specific artifact card by id, <b>removing it from the artifact deck</b> so the same
     * physical card cannot end up in two investigators' hands (GAP-ARTIFACT-ASSET).
     *
     * <p>If the card is no longer in the deck it was already taken (someone holds it or it was
     * discarded), so the grant is refused and logged rather than silently duplicating the card.
     */
    private void grantSearchContactArtifactById(GamePlayer agent, String artifactId, StringBuilder notes) {
        if (artifactId == null || artifactId.isBlank() || agent.getAssets() == null) {
            return;
        }
        String id = artifactId.trim();
        boolean known = artifactService != null
                && artifactService.getArtifacts().stream().anyMatch(a -> id.equals(a.getId()));
        if (!known) {
            logger.warn("Unknown artifact id on search contact: {}", id);
            notes.append(" Артефакт ").append(id).append(" не найден в данных.");
            return;
        }
        if (agent.getAssets().contains(id)) {
            notes.append(" Артефакт ").append(id).append(" уже у сыщика.");
            return;
        }
        Artifact taken = depo != null ? depo.acquireArtifactMatching(a -> a != null && id.equals(a.getId())) : null;
        if (depo != null && taken == null) {
            logger.info("Artifact {} already taken from the deck; grant refused", id);
            notes.append(" Артефакт ").append(id).append(" уже взят кем-то другим.");
            return;
        }
        agent.getAssets().add(id);
        notes.append(" Получен артефакт ").append(id).append(".");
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

    /**
     * «Сожранный сыщик» — Spec/flash-reference.txt L52–63:
     * <ol>
     *   <li>теряет ВСЁ имущество (активы, улики, заклинания, состояния);</li>
     *   <li>безысходность повышается на 1;</li>
     *   <li>фишка сыщика перемещается в ближайший город;</li>
     *   <li>сыщик выбывает из игры навсегда — в конце фазы Мифа игрок может взять нового.</li>
     * </ol>
     * Отличие от «побеждён»: побеждённый сыщик может вернуться в игру, сожранный — нет.
     */
    private void applyDevourInvestigator(GamePlayer agent, StringBuilder notes) {
        if (agent == null) {
            return;
        }
        String id = agent.getId();
        if (state.isInvestigatorDevoured(id)) {
            notes.append(" Сыщик уже сожран.");
            return;
        }
        if (agent.getAssets() != null) {
            agent.getAssets().clear();
        }
        if (agent.getClues() != null) {
            agent.getClues().clear();
        }
        if (agent.getSpells() != null) {
            agent.getSpells().clear();
        }
        if (agent.getConditionIds() != null) {
            agent.getConditionIds().clear();
        }
        state.addDevouredInvestigatorId(id);
        state.setDoom(Math.min(state.getMaxDoom(), state.getDoom() + 1));
        moveInvestigatorToNearestCity(agent);
        notes.append(" Сыщик сожран: имущество сброшено, безысходность +1, фишка в ближайшем городе (")
                .append(agent.getLocation())
                .append(").");
    }

    /** Moves an investigator token to the nearest city space (nearest_city; see «сожран»/«побеждён»). */
    private void moveInvestigatorToNearestCity(GamePlayer agent) {
        if (agent == null || locationService == null) {
            return;
        }
        String from = agent.getLocation();
        if (from == null || from.isBlank()) {
            return;
        }
        Optional<Location> here = locationService.findById(from);
        if (here.isPresent() && "city".equalsIgnoreCase(here.get().getSpace())) {
            return;
        }
        String nearest = locationService.findNearestLocationIdWithSpace(from, "city").orElse(null);
        if (nearest != null && !nearest.isBlank()) {
            agent.setLocation(nearest);
        }
    }


    /** {@code gain_artifact} — верх колоды; {@code gain_artifact:id}; {@code gain_artifact:tome} — книга-артефакт из колоды. */
    private void grantArtifactFromDeck(GamePlayer agent, String artifactIdRaw, StringBuilder notes) {
        if (artifactIdRaw != null && !artifactIdRaw.isBlank()) {
            String raw = artifactIdRaw.trim();
            if (isKnownArtifactId(raw)) {
                grantSearchContactArtifactById(agent, raw, notes);
                return;
            }
            grantRandomArtifactFromPool(agent, raw, notes);
            return;
        }
        if (depo != null) {
            Artifact art = depo.acquireArtifact();
            if (art != null && art.getId() != null && !art.getId().isBlank()) {
                grantSearchContactArtifactById(agent, art.getId().trim(), notes);
                return;
            }
        }
        grantRandomArtifactFromPool(agent, "", notes);
    }

    private boolean isKnownArtifactId(String id) {
        if (artifactService == null || id == null || id.isBlank()) {
            return false;
        }
        return artifactService.getArtifacts().stream().anyMatch(a -> id.equals(a.getId()));
    }

    private static boolean matchesArtifactClassification(Artifact artifact, String filterRaw) {
        if (filterRaw == null || filterRaw.isBlank()) {
            return true;
        }
        if (artifact == null || artifact.getClassification() == null) {
            return false;
        }
        String f = filterRaw.trim().toLowerCase(Locale.ROOT);
        return artifact.getClassification().stream()
                .filter(c -> c != null && !c.isBlank())
                .map(c -> c.trim().toLowerCase(Locale.ROOT))
                .anyMatch(c -> c.contains(f) || f.contains(c));
    }

    private void grantRandomArtifactFromPool(GamePlayer agent, String filterRaw, StringBuilder notes) {
        if (artifactService == null || agent.getAssets() == null) {
            return;
        }
        String f = filterRaw != null ? filterRaw.trim() : "";
        if (depo != null && !f.isBlank()) {
            Artifact fromDepo = depo.acquireArtifactMatching(a -> matchesArtifactClassification(a, f));
            if (fromDepo != null && fromDepo.getId() != null && !fromDepo.getId().isBlank()) {
                grantSearchContactArtifactById(agent, fromDepo.getId().trim(), notes);
                return;
            }
        }
        List<String> candidates = artifactService.getArtifacts().stream()
                .filter(a -> a.getId() != null && !a.getId().isBlank())
                .filter(a -> !agent.getAssets().contains(a.getId().trim()))
                .filter(a -> matchesArtifactClassification(a, f))
                .map(a -> a.getId().trim())
                .distinct()
                .toList();
        if (candidates.isEmpty()) {
            notes.append(f.isBlank()
                    ? " Нет доступных артефактов в колоде."
                    : " Нет артефактов типа «" + f + "» в колоде.");
            return;
        }
        String pick = candidates.get(new java.security.SecureRandom().nextInt(candidates.size()));
        grantSearchContactArtifactById(agent, pick, notes);
    }

    private void grantRandomArtifactFromPool(GamePlayer agent, StringBuilder notes) {
        grantRandomArtifactFromPool(agent, "", notes);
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
        String trimmed = requiredRaw.trim();
        if (loc != null && loc.getId() != null && !loc.getId().isBlank()
                && loc.getId().equalsIgnoreCase(trimmed)) {
            return true;
        }
        String req = normalizeContactSpace(trimmed);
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
                                "discard_elder_sign_omen",
                                "advance_doom",
                                "increase_doom",
                                "reduce_doom" -> t + ":" + e.amountOr(1);
                        case "add_investigator_clue", "move_omen_no_doom", "gain_condition", "gain_asset" -> {
                            String cid = e.getClueId();
                            yield (cid != null && !cid.isBlank()) ? t + ":" + cid.trim() : t;
                        }
                        case "improve_skill" -> {
                            String sk = e.getClueId();
                            int steps = e.amountOr(1);
                            if (sk != null && !sk.isBlank()) {
                                yield steps > 1 ? t + ":" + sk.trim() + ":" + steps : t + ":" + sk.trim();
                            }
                            yield t;
                        }
                        case "improve_any_skill" -> t + ":" + e.amountOr(1);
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
            GamePlayer agent,
            SearchContactDefinition rule,
            String propertyOutcomeKey,
            List<ContactEffect> applied,
            String logDeckOverride,
            String logContactOverride,
            String resolutionKind) {
        String branch = rule.getRequiredSpace() != null ? rule.getRequiredSpace().trim() : "";
        if (branch.isEmpty()) {
            branch = "any";
        }
        String deck = pickLogDeck(logDeckOverride);
        String cid = pickLogContactId(logContactOverride);
        StringBuilder sb = new StringBuilder();
        if ("location".equals(resolutionKind)) {
            sb.append(" [ветка=").append(branch);
            if (propertyOutcomeKey != null) {
                sb.append("; locationContact.")
                        .append(deck)
                        .append(".")
                        .append(cid)
                        .append(".")
                        .append(branch)
                        .append(".")
                        .append(propertyOutcomeKey)
                        .append("=")
                        .append(formatContactEffectsForPropertyLine(applied != null ? applied : List.of()));
            }
        } else {
            String terrain = normalizeContactSpace(rule.getRequiredSpace());
            String terrainKey = terrain.isEmpty() ? "any" : terrain;
            sb.append(" [местность=").append(terrainKey);
            if (propertyOutcomeKey != null) {
                sb.append("; search.rule.")
                        .append(deck)
                        .append(".")
                        .append(cid)
                        .append(".")
                        .append(terrainKey)
                        .append(".")
                        .append(propertyOutcomeKey)
                        .append("=")
                        .append(formatContactEffectsForPropertyLine(applied != null ? applied : List.of()));
            }
        }
        sb.append("]").append(investigatorCluesFootnote(agent));
        return sb.toString();
    }

    private void logSearchContactPreRoll(
            String boardLocationId,
            SearchContactDefinition rule,
            String logDeckOverride,
            String logContactOverride,
            String resolutionKind) {
        String deck = pickLogDeck(logDeckOverride);
        String cid = pickLogContactId(logContactOverride);
        if ("location".equals(resolutionKind)) {
            String b = rule.getRequiredSpace() != null ? rule.getRequiredSpace().trim() : "any";
            String line = "locationContact." + deck + "." + cid + "." + b + ".preRoll="
                    + formatContactEffectsForPropertyLine(rule.getPreRollEffects());
            logger.info(
                    "Location contact preRoll: boardLocation={} branch={} deck={} card={} {}",
                    boardLocationId,
                    b,
                    deck,
                    cid,
                    line);
            return;
        }
        String terrain = normalizeContactSpace(rule.getRequiredSpace());
        if (terrain.isEmpty()) {
            terrain = "any";
        }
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
        if (agent == null) {
            return 1;
        }
        ensureSkillBasesSyncedForAgent(agent);
        if (agent.isSkillBaseSheetSynced()) {
            return effectiveSkillDice(agent, skill);
        }
        return resolveTemplateSkillDice(agent, skill) + runtimeBonusDice(agent, skill);
    }

    private void ensureSkillBasesSyncedForAgent(GamePlayer agent) {
        if (agent == null || investigatorService == null) {
            return;
        }
        if (agent.isSkillBaseSheetSynced()) {
            return;
        }
        String key = resolveInvestigatorKey(agent);
        if (key == null || key.isBlank()) {
            return;
        }
        investigatorService.getInvestigators().stream()
                .filter(t -> key.equals(t.getId()))
                .findFirst()
                .ifPresent(agent::syncSkillBasesFromTemplate);
    }

    private static int effectiveSkillDice(GamePlayer agent, String skill) {
        String key = skill != null ? skill.toLowerCase(Locale.ROOT) : "observation";
        return switch (key) {
            case "lore" -> agent.getEffectiveLore();
            case "influence" -> agent.getEffectiveInfluence();
            case "observation" -> agent.getEffectiveObservation();
            case "strength" -> agent.getEffectiveStrength();
            case "will" -> agent.getEffectiveWill();
            default -> agent.getEffectiveObservation();
        };
    }

    private static int runtimeBonusDice(GamePlayer agent, String skill) {
        String key = skill != null ? skill.toLowerCase(Locale.ROOT) : "observation";
        return switch (key) {
            case "lore" -> agent.getBonusLore();
            case "influence" -> agent.getBonusInfluence();
            case "observation" -> agent.getBonusObservation();
            case "strength" -> agent.getBonusStrength();
            case "will" -> agent.getBonusWill();
            default -> agent.getBonusObservation();
        };
    }

    /** Sheet value from template by investigator id (без бонусов за столом). */
    private int resolveTemplateSkillDice(GamePlayer agent, String skill) {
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
     * @return {@code true} if investigator must pick a skill or spell before encounter continues
     */
    private boolean applyContactResolutionEffects(
            GamePlayer agent,
            Clue found,
            List<ContactEffect> effects,
            SearchContactEffectPhase phase,
            StringBuilder notes) {
        if (effects == null || effects.isEmpty()) {
            return false;
        }
        Optional<ContactEffect> skillChoice = effects.stream()
                .filter(e -> e != null && "improve_skill_choice".equalsIgnoreCase(e.getType()))
                .findFirst();
        Optional<ContactEffect> spellChoice = effects.stream()
                .filter(e -> e != null && "gain_spell_choice".equalsIgnoreCase(e.getType()))
                .findFirst();
        Optional<ContactEffect> locationMonsterDamage = effects.stream()
                .filter(e -> e != null && "damage_monsters_in_chosen_location".equalsIgnoreCase(e.getType()))
                .findFirst();
        Optional<ContactEffect> chosenMonsterDamage = effects.stream()
                .filter(e -> e != null && "damage_chosen_monster".equalsIgnoreCase(e.getType()))
                .findFirst();
        Optional<ContactEffect> pullMonsterCombat = effects.stream()
                .filter(e -> e != null && "pull_chosen_monster_combat".equalsIgnoreCase(e.getType()))
                .findFirst();
        Optional<ContactEffect> discardChosenMonster = effects.stream()
                .filter(e -> e != null && "discard_chosen_monster".equalsIgnoreCase(e.getType()))
                .findFirst();
        Optional<ContactEffect> discardChosenGate = effects.stream()
                .filter(e -> e != null && "discard_chosen_gate".equalsIgnoreCase(e.getType()))
                .findFirst();
        Optional<ContactEffect> moveChosenMonster = effects.stream()
                .filter(e -> e != null && "move_chosen_monster".equalsIgnoreCase(e.getType()))
                .findFirst();
        Optional<ContactEffect> clueOrImproveSkill = effects.stream()
                .filter(e -> e != null && "clue_or_improve_skill".equalsIgnoreCase(e.getType()))
                .findFirst();
        Optional<ContactEffect> clueOrGainRandomSpell = effects.stream()
                .filter(e -> e != null && "clue_or_gain_random_spell".equalsIgnoreCase(e.getType()))
                .findFirst();
        Optional<ContactEffect> clueOrCloseGate = effects.stream()
                .filter(e -> e != null && "clue_or_close_gate".equalsIgnoreCase(e.getType()))
                .findFirst();
        Optional<ContactEffect> omenTrackChoice = effects.stream()
                .filter(e -> e != null && "move_omen_no_doom".equalsIgnoreCase(e.getType()))
                .findFirst();
        Optional<ContactEffect> chosenAdjacentMove = effects.stream()
                .filter(e -> e != null && "move_to_chosen_adjacent".equalsIgnoreCase(e.getType()))
                .findFirst();
        Optional<ContactEffect> discardChosenAsset = effects.stream()
                .filter(e -> e != null && "discard_chosen_asset".equalsIgnoreCase(e.getType()))
                .findFirst();
        Optional<ContactEffect> discardChosenCondition = effects.stream()
                .filter(e -> e != null && "discard_chosen_condition".equalsIgnoreCase(e.getType()))
                .findFirst();
        Optional<ContactEffect> healSanityOrDiscardMadness = effects.stream()
                .filter(e -> e != null && "heal_sanity_or_discard_madness".equalsIgnoreCase(e.getType()))
                .findFirst();
        Optional<ContactEffect> spawnClueChosenLocation = effects.stream()
                .filter(e -> e != null && "spawn_clue_in_chosen_location".equalsIgnoreCase(e.getType()))
                .findFirst();
        List<ContactEffect> immediate = effects.stream()
                .filter(e -> e != null
                        && !"improve_skill_choice".equalsIgnoreCase(e.getType())
                        && !"gain_spell_choice".equalsIgnoreCase(e.getType())
                        && !"damage_monsters_in_chosen_location".equalsIgnoreCase(e.getType())
                        && !"damage_chosen_monster".equalsIgnoreCase(e.getType())
                        && !"pull_chosen_monster_combat".equalsIgnoreCase(e.getType())
                        && !"discard_chosen_monster".equalsIgnoreCase(e.getType())
                        && !"discard_chosen_gate".equalsIgnoreCase(e.getType())
                        && !"move_chosen_monster".equalsIgnoreCase(e.getType())
                        && !"clue_or_improve_skill".equalsIgnoreCase(e.getType())
                        && !"clue_or_gain_random_spell".equalsIgnoreCase(e.getType())
                        && !(pendingRumorMythosProcess != null
                                && "clue_or_close_gate".equalsIgnoreCase(e.getType())
                                && hasGateAtLocation(agent.getLocation()))
                        && !"move_to_chosen_adjacent".equalsIgnoreCase(e.getType())
                        && !"discard_chosen_asset".equalsIgnoreCase(e.getType())
                        && !"discard_chosen_condition".equalsIgnoreCase(e.getType())
                        && !"heal_sanity_or_discard_madness".equalsIgnoreCase(e.getType())
                        && !"spawn_clue_in_chosen_location".equalsIgnoreCase(e.getType())
                        && !"move_omen_no_doom".equalsIgnoreCase(e.getType()))
                .toList();
        notes.append(applySearchContactEffects(agent, found, immediate, phase));
        if (spellChoice.isPresent() && phase == SearchContactEffectPhase.RESOLUTION_SUCCESS) {
            if (beginSpellChoiceOffer(agent, spellChoice.get(), notes)) {
                return true;
            }
        }
        if (skillChoice.isPresent() && phase == SearchContactEffectPhase.RESOLUTION_SUCCESS) {
            int steps = Math.max(1, skillChoice.get().amountOr(1));
            pendingSkillImprove = new PendingSkillImprove(agent.getId(), steps);
            notes.append(" Выберите навык для улучшения (+")
                    .append(steps)
                    .append(" куб к проверкам).");
            return true;
        }
        if (locationMonsterDamage.isPresent() && phase == SearchContactEffectPhase.RESOLUTION_SUCCESS) {
            if (beginLocationMonsterDamageChoice(agent, locationMonsterDamage.get().amountOr(2), notes)) {
                return true;
            }
        }
        if (spawnClueChosenLocation.isPresent()
                && (phase == SearchContactEffectPhase.PRE_ROLL || isContactResolutionChoicePhase(phase))) {
            if (beginSpawnClueInChosenLocationChoice(agent, notes)) {
                return true;
            }
        }
        if (chosenMonsterDamage.isPresent() && phase == SearchContactEffectPhase.RESOLUTION_SUCCESS) {
            if (beginChosenMonsterDamageChoice(agent, chosenMonsterDamage.get().amountOr(3), notes)) {
                return true;
            }
        }
        if (pullMonsterCombat.isPresent() && phase == SearchContactEffectPhase.RESOLUTION_SUCCESS) {
            if (beginPullMonsterCombatChoice(agent, notes)) {
                return true;
            }
        }
        if (discardChosenMonster.isPresent() && phase == SearchContactEffectPhase.RESOLUTION_SUCCESS) {
            if (beginDiscardChosenMonsterChoice(agent, notes)) {
                return true;
            }
        }
        if (discardChosenGate.isPresent() && phase == SearchContactEffectPhase.RESOLUTION_SUCCESS) {
            if (beginDiscardChosenGateChoice(agent, notes)) {
                return true;
            }
        }
        if (moveChosenMonster.isPresent() && phase == SearchContactEffectPhase.RESOLUTION_SUCCESS) {
            if (beginMoveChosenMonsterChoice(agent, notes)) {
                return true;
            }
        }
        if (clueOrImproveSkill.isPresent() && phase == SearchContactEffectPhase.RESOLUTION_SUCCESS) {
            if (beginClueOrImproveSkillChoice(agent, clueOrImproveSkill.get(), notes)) {
                return true;
            }
        }
        if (clueOrGainRandomSpell.isPresent() && phase == SearchContactEffectPhase.RESOLUTION_SUCCESS) {
            if (beginClueOrGainRandomSpellChoice(agent, clueOrGainRandomSpell.get(), notes)) {
                return true;
            }
        }
        if (clueOrCloseGate.isPresent()
                && phase == SearchContactEffectPhase.RESOLUTION_SUCCESS
                && pendingRumorMythosProcess != null
                && hasGateAtLocation(agent.getLocation())) {
            if (beginRumorClueOrCloseGateChoice(agent, notes)) {
                return true;
            }
        }
        if (chosenAdjacentMove.isPresent() && phase == SearchContactEffectPhase.RESOLUTION_SUCCESS) {
            if (beginChosenAdjacentMoveChoice(agent, notes)) {
                return true;
            }
        }
        if (omenTrackChoice.isPresent() && isContactResolutionChoicePhase(phase)) {
            if (beginOmenTrackChoice(agent, omenTrackChoice.get(), notes)) {
                return true;
            }
        }
        if (discardChosenAsset.isPresent() && isContactResolutionChoicePhase(phase)) {
            if (beginDiscardChosenAssetChoice(agent, discardChosenAsset.get(), notes)) {
                return true;
            }
        }
        if (discardChosenCondition.isPresent() && isContactResolutionChoicePhase(phase)) {
            if (beginDiscardChosenConditionChoice(agent, discardChosenCondition.get(), notes)) {
                return true;
            }
        }
        if (healSanityOrDiscardMadness.isPresent() && phase == SearchContactEffectPhase.RESOLUTION_SUCCESS) {
            if (beginHealSanityOrDiscardMadnessChoice(agent, healSanityOrDiscardMadness.get(), notes)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isContactResolutionChoicePhase(SearchContactEffectPhase phase) {
        return phase == SearchContactEffectPhase.RESOLUTION_SUCCESS
                || phase == SearchContactEffectPhase.RESOLUTION_FAILURE;
    }

    private boolean beginHealSanityOrDiscardMadnessChoice(
            GamePlayer agent, ContactEffect effect, StringBuilder notes) {
        int heal = Math.max(1, effect.amountOr(3));
        boolean canHeal = canHealSanityForContact(agent, heal);
        List<String> madness = listMadnessConditionsInHand(agent);
        boolean canDiscard = !madness.isEmpty();

        if (!canHeal && !canDiscard) {
            logger.info(
                    "Location contact heal_sanity_or_discard_madness: skipped agent={} (full sanity, no madness)",
                    agent.getId());
            notes.append(" Нечего восстановить или сбросить.");
            return false;
        }
        if (canHeal && !canDiscard) {
            applySanityDelta(agent, heal);
            notes.append(" Рассудок +").append(heal).append(".");
            logger.info(
                    "Location contact heal_sanity_or_discard_madness: auto-heal agent={} sanityHeal={}",
                    agent.getId(),
                    heal);
            return false;
        }
        if (!canHeal && canDiscard) {
            if (madness.size() == 1) {
                discardMadnessCondition(agent, madness.get(0), notes);
                logger.info(
                        "Location contact heal_sanity_or_discard_madness: auto-discard agent={} condition={}",
                        agent.getId(),
                        madness.get(0));
                return false;
            }
            pendingDiscardChosenMadness = new PendingDiscardChosenMadness(agent.getId());
            notes.append(" Выберите безумие для сброса.");
            logger.info(
                    "Location contact heal_sanity_or_discard_madness: discard choice agent={} options={}",
                    agent.getId(),
                    madness.size());
            return true;
        }

        pendingSanityOrDiscardMadness = new PendingSanityOrDiscardMadness(agent.getId(), heal);
        logger.info(
                "Location contact heal_sanity_or_discard_madness: begin agent={} sanityHeal={}",
                agent.getId(),
                heal);
        notes.append(" Выберите: восстановить ")
                .append(heal)
                .append(" рассудка или сбросить одно безумие.");
        return true;
    }

    private static boolean canHealSanityForContact(GamePlayer agent, int healAmount) {
        return healAmount > 0 && agent.getCurrentSanity() < agent.getMaxSanity();
    }

    private boolean isDelayOfferApplicable(
            GamePlayer agent, SearchContactOptionalOfferParser.ParsedDelayOffer delay) {
        boolean hasUnconditional = false;
        boolean hasApplicable = false;
        for (ContactEffect e : delay.payEffects()) {
            if (e == null) {
                continue;
            }
            if ("heal_sanity_or_discard_madness".equalsIgnoreCase(e.getType())) {
                if (canHealSanityForContact(agent, Math.max(1, e.amountOr(3)))
                        || !listMadnessConditionsInHand(agent).isEmpty()) {
                    hasApplicable = true;
                }
            } else {
                hasUnconditional = true;
            }
        }
        return hasUnconditional || hasApplicable;
    }

    private String delayOfferSummaryForAgent(
            GamePlayer agent, SearchContactOptionalOfferParser.ParsedDelayOffer offer) {
        StringBuilder s = new StringBuilder("задержаться → ");
        boolean first = true;
        for (ContactEffect e : offer.payEffects()) {
            if (e == null) {
                continue;
            }
            if (!first) {
                s.append(", ");
            }
            first = false;
            if ("heal_sanity_or_discard_madness".equalsIgnoreCase(e.getType())) {
                s.append(healSanityOrDiscardMadnessSummaryFor(agent, e));
            } else {
                s.append(singleDelayPayEffectSummaryRu(e));
            }
        }
        return s.toString();
    }

    private String healSanityOrDiscardMadnessSummaryFor(GamePlayer agent, ContactEffect effect) {
        int heal = Math.max(1, effect.amountOr(3));
        boolean canHeal = canHealSanityForContact(agent, heal);
        boolean canDiscard = !listMadnessConditionsInHand(agent).isEmpty();
        if (canHeal && canDiscard) {
            return "восстановить " + heal + " рассудка или сбросить безумие";
        }
        if (canHeal) {
            return "восстановить " + heal + " рассудка";
        }
        if (canDiscard) {
            return "сбросить безумие";
        }
        return "—";
    }

    private static String singleDelayPayEffectSummaryRu(ContactEffect e) {
        if ("improve_skill_choice".equalsIgnoreCase(e.getType())) {
            int steps = Math.max(1, e.amountOr(1));
            return "улучшить один навык на выбор (+" + steps + " куб.)";
        }
        if ("improve_any_skill".equalsIgnoreCase(e.getType())) {
            int steps = Math.max(1, e.amountOr(1));
            return "улучшить любой навык (+" + steps + " куб.)";
        }
        if ("gain_spell".equalsIgnoreCase(e.getType()) || "gain_top_spell".equalsIgnoreCase(e.getType())) {
            return "взять заклинание с верха колоды";
        }
        if ("damage_chosen_monster".equalsIgnoreCase(e.getType())) {
            return "выбранный монстр в любой локации −" + Math.max(1, e.amountOr(3)) + " здоровья";
        }
        if ("discard_chosen_monster".equalsIgnoreCase(e.getType())) {
            return "сбросить выбранного монстра в любой локации";
        }
        if ("discard_chosen_gate".equalsIgnoreCase(e.getType())) {
            return "сбросить 1 врата на свой выбор";
        }
        if ("damage_monsters_in_chosen_location".equalsIgnoreCase(e.getType())) {
            return "каждый монстр в выбранной локации −" + Math.max(1, e.amountOr(2)) + " здоровья";
        }
        if ("gain_random_asset".equalsIgnoreCase(e.getType())) {
            String filter = e.getClueId() != null ? e.getClueId().trim() : "";
            if ("item-weapon".equalsIgnoreCase(filter) || filter.contains("weapon")) {
                return "взять случайное оружие из колоды активов";
            }
            if (!filter.isEmpty()) {
                return "взять случайный актив (" + filter + ") из колоды";
            }
            return "взять случайный актив из колоды";
        }
        if ("gain_artifact".equalsIgnoreCase(e.getType())) {
            return "взять артефакт из колоды";
        }
        if ("gain_random_bless".equalsIgnoreCase(e.getType())) {
            return "взять благословение";
        }
        if ("spawn_board_clue".equalsIgnoreCase(e.getType())) {
            return "выложить улику на поле";
        }
        if ("improve_skill".equalsIgnoreCase(e.getType()) && e.getClueId() != null) {
            return "улучшить " + e.getClueId();
        }
        return e.getType();
    }

    private List<String> buildSanityOrDiscardMadnessOptions(GamePlayer agent, int heal) {
        List<String> out = new ArrayList<>();
        out.add(CANCEL);
        if (canHealSanityForContact(agent, heal)) {
            out.add(SANITY_OR_DISCARD_MADNESS_PREFIX + "sanity");
        }
        if (!listMadnessConditionsInHand(agent).isEmpty()) {
            out.add(SANITY_OR_DISCARD_MADNESS_PREFIX + "madness");
        }
        return out;
    }

    private List<String> listMadnessConditionsInHand(GamePlayer agent) {
        List<String> hand = agent.getConditionIds();
        if (hand == null || hand.isEmpty() || conditionService == null) {
            return List.of();
        }
        java.util.Set<String> madnessIds = new java.util.HashSet<>(
                conditionService.getConditionIdsByClassification("madness"));
        return hand.stream()
                .filter(id -> id != null && !id.isBlank())
                .map(String::trim)
                .filter(madnessIds::contains)
                .distinct()
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    private List<String> buildDiscardChosenMadnessOptions(List<String> conditionIds) {
        List<String> out = new ArrayList<>();
        out.add(CANCEL);
        if (conditionIds != null) {
            for (String id : conditionIds) {
                if (id != null && !id.isBlank()) {
                    out.add(PICK_DISCARD_MADNESS_PREFIX + id.trim());
                }
            }
        }
        return out;
    }

    private static String conditionIdFromDiscardMadnessPickChoice(String choice) {
        if (choice == null || choice.isBlank()) {
            return null;
        }
        String prefix = PICK_DISCARD_MADNESS_PREFIX;
        if (!choice.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return null;
        }
        String id = choice.substring(prefix.length()).trim();
        return id.isEmpty() ? null : id;
    }

    private static boolean isSanityOrDiscardMadnessSanityChoice(String choice) {
        return choice != null
                && (SANITY_OR_DISCARD_MADNESS_PREFIX + "sanity").equalsIgnoreCase(choice.trim());
    }

    private static boolean isSanityOrDiscardMadnessDiscardChoice(String choice) {
        return choice != null
                && (SANITY_OR_DISCARD_MADNESS_PREFIX + "madness").equalsIgnoreCase(choice.trim());
    }

    private boolean discardMadnessCondition(GamePlayer agent, String conditionId, StringBuilder notes) {
        if (conditionId == null || conditionId.isBlank()) {
            return false;
        }
        if (!listMadnessConditionsInHand(agent).contains(conditionId.trim())) {
            logger.info(
                    "Location contact discard_madness: invalid pick agent={} conditionId={}",
                    agent.getId(),
                    conditionId);
            return false;
        }
        List<String> hand = agent.getConditionIds();
        if (hand == null || !hand.remove(conditionId.trim())) {
            return false;
        }
        logger.info(
                "Location contact discard_madness: discarded {} agent={}",
                conditionId.trim(),
                agent.getId());
        notes.append(" Сброшено безумие: ").append(conditionId.trim()).append(".");
        return true;
    }

    private void autoApplyPendingSanityOrDiscardMadness(GamePlayer agent) {
        if (pendingSanityOrDiscardMadness == null) {
            return;
        }
        int heal = pendingSanityOrDiscardMadness.sanityHeal();
        StringBuilder notes = new StringBuilder();
        if (canHealSanityForContact(agent, heal)) {
            applySanityDelta(agent, heal);
            notes.append(" Рассудок +").append(heal).append(".");
            state.setLastPrompt(state.getLastPrompt() + " (таймаут: восстановлен рассудок)." + notes);
            return;
        }
        List<String> candidates = listMadnessConditionsInHand(agent);
        if (candidates.isEmpty()) {
            return;
        }
        String pick = candidates.get(new java.security.SecureRandom().nextInt(candidates.size()));
        discardMadnessCondition(agent, pick, notes);
        state.setLastPrompt(state.getLastPrompt() + " (таймаут: сброшено " + pick + ")." + notes);
    }

    private void autoApplyPendingDiscardChosenMadness(GamePlayer agent) {
        if (pendingDiscardChosenMadness == null) {
            return;
        }
        List<String> candidates = listMadnessConditionsInHand(agent);
        if (candidates.isEmpty()) {
            return;
        }
        String pick = candidates.get(new java.security.SecureRandom().nextInt(candidates.size()));
        StringBuilder notes = new StringBuilder();
        discardMadnessCondition(agent, pick, notes);
        state.setLastPrompt(state.getLastPrompt() + " (таймаут: сброшено " + pick + ")." + notes);
    }

    private boolean beginDiscardChosenConditionChoice(
            GamePlayer agent, ContactEffect effect, StringBuilder notes) {
        String filter = effect.getClueId() != null && !effect.getClueId().isBlank()
                ? effect.getClueId().trim()
                : "boon";
        List<String> candidates = listDiscardableConditionIds(agent, filter);
        logger.info(
                "Location contact discard_chosen_condition: begin agent={} filter={} candidates={}",
                agent.getId(),
                filter,
                candidates.size());
        if (candidates.isEmpty()) {
            notes.append(" Нет «").append(filter).append("» в руке для сброса.");
            return false;
        }
        if (candidates.size() == 1) {
            applyDiscardChosenCondition(agent, candidates.get(0), filter, notes);
            return false;
        }
        pendingDiscardChosenCondition = new PendingDiscardChosenCondition(agent.getId(), filter);
        notes.append(" Выберите состояние для сброса: ").append(String.join(", ", candidates)).append(".");
        return true;
    }

    private List<String> listDiscardableConditionIds(GamePlayer agent, String filterRaw) {
        List<String> hand = agent.getConditionIds();
        if (hand == null || hand.isEmpty() || conditionService == null) {
            return List.of();
        }
        String key = filterRaw != null && !filterRaw.isBlank() ? filterRaw.trim() : "boon";
        java.util.Set<String> allowed = new java.util.HashSet<>(
                conditionService.getConditionIdsByClassificationOrName(key));
        return hand.stream()
                .filter(id -> id != null && !id.isBlank())
                .map(String::trim)
                .filter(allowed::contains)
                .distinct()
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    private List<String> buildDiscardChosenConditionOptions(List<String> conditionIds) {
        List<String> out = new ArrayList<>();
        out.add(CANCEL);
        if (conditionIds != null) {
            for (String id : conditionIds) {
                if (id != null && !id.isBlank()) {
                    out.add(PICK_DISCARD_CONDITION_PREFIX + id.trim());
                }
            }
        }
        return out;
    }

    private static String conditionIdFromDiscardConditionPickChoice(String choice) {
        if (choice == null || choice.isBlank()) {
            return null;
        }
        String prefix = PICK_DISCARD_CONDITION_PREFIX;
        if (!choice.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return null;
        }
        String id = choice.substring(prefix.length()).trim();
        return id.isEmpty() ? null : id;
    }

    private boolean applyDiscardChosenCondition(
            GamePlayer agent, String conditionId, String filterRaw, StringBuilder notes) {
        List<String> hand = agent.getConditionIds();
        if (hand == null || conditionId == null || conditionId.isBlank()) {
            return false;
        }
        String id = conditionId.trim();
        if (!listDiscardableConditionIds(agent, filterRaw).contains(id)) {
            logger.info(
                    "Location contact discard_chosen_condition: invalid pick conditionId={} filter={}",
                    id,
                    filterRaw);
            return false;
        }
        if (!hand.remove(id)) {
            return false;
        }
        logger.info(
                "Location contact discard_chosen_condition: discarded {} agent={}",
                id,
                agent.getId());
        notes.append(" Сброшено состояние: ").append(id).append(".");
        return true;
    }

    private void autoApplyPendingDiscardChosenCondition(GamePlayer agent) {
        if (pendingDiscardChosenCondition == null) {
            return;
        }
        List<String> candidates =
                listDiscardableConditionIds(agent, pendingDiscardChosenCondition.conditionFilter());
        if (candidates.isEmpty()) {
            return;
        }
        String pick = candidates.get(new java.security.SecureRandom().nextInt(candidates.size()));
        StringBuilder notes = new StringBuilder();
        applyDiscardChosenCondition(agent, pick, pendingDiscardChosenCondition.conditionFilter(), notes);
        state.setLastPrompt(state.getLastPrompt() + " (таймаут: сброшено " + pick + ")." + notes);
    }

    private boolean beginDiscardChosenAssetChoice(GamePlayer agent, ContactEffect effect, StringBuilder notes) {
        String filter = effect.getClueId() != null ? effect.getClueId().trim() : "";
        List<String> candidates = listDiscardableAssetIds(agent, filter);
        logger.info(
                "Location contact discard_chosen_asset: begin agent={} filter={} candidates={}",
                agent.getId(),
                filter.isEmpty() ? "any" : filter,
                candidates.size());
        if (candidates.isEmpty()) {
            notes.append(" Нет подходящих активов в руке для сброса.");
            return false;
        }
        pendingDiscardChosenAsset = new PendingDiscardChosenAsset(agent.getId(), filter);
        notes.append(" Выберите вещь для сброса: ").append(String.join(", ", candidates)).append(".");
        return true;
    }

    private List<String> listDiscardableAssetIds(GamePlayer agent, String filterRaw) {
        List<String> hand = agent.getAssets();
        if (hand == null || hand.isEmpty() || assetService == null) {
            return List.of();
        }
        String filter = filterRaw != null ? filterRaw.trim() : "";
        return hand.stream()
                .filter(id -> id != null && !id.isBlank())
                .map(String::trim)
                .filter(id -> assetService.getAssets().stream()
                        .filter(a -> id.equals(a.getId()))
                        .findFirst()
                        .map(a -> matchesAssetClassification(a, filter))
                        .orElse(false))
                .distinct()
                .sorted(Comparator.naturalOrder())
                .toList();
    }

    private List<String> buildDiscardChosenAssetOptions(List<String> assetIds) {
        List<String> out = new ArrayList<>();
        out.add(CANCEL);
        if (assetIds != null) {
            for (String id : assetIds) {
                if (id != null && !id.isBlank()) {
                    out.add(PICK_DISCARD_ASSET_PREFIX + id.trim());
                }
            }
        }
        return out;
    }

    private static String assetIdFromDiscardPickChoice(String choice) {
        if (choice == null || choice.isBlank()) {
            return null;
        }
        String prefix = PICK_DISCARD_ASSET_PREFIX;
        if (!choice.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return null;
        }
        String id = choice.substring(prefix.length()).trim();
        return id.isEmpty() ? null : id;
    }

    private boolean applyDiscardChosenAsset(
            GamePlayer agent, String assetId, String filterRaw, StringBuilder notes) {
        List<String> hand = agent.getAssets();
        if (hand == null || assetId == null || assetId.isBlank()) {
            return false;
        }
        String id = assetId.trim();
        if (!listDiscardableAssetIds(agent, filterRaw).contains(id)) {
            logger.info("Location contact discard_chosen_asset: invalid pick assetId={} filter={}", id, filterRaw);
            return false;
        }
        if (!hand.remove(id)) {
            return false;
        }
        logger.info("Location contact discard_chosen_asset: discarded {} agent={}", id, agent.getId());
        notes.append(" Сброшен актив: ").append(id).append(".");
        return true;
    }

    private void autoApplyPendingDiscardChosenAsset(GamePlayer agent) {
        if (pendingDiscardChosenAsset == null) {
            return;
        }
        List<String> candidates = listDiscardableAssetIds(agent, pendingDiscardChosenAsset.assetFilter());
        if (candidates.isEmpty()) {
            return;
        }
        String pick = candidates.get(new java.security.SecureRandom().nextInt(candidates.size()));
        StringBuilder notes = new StringBuilder();
        applyDiscardChosenAsset(agent, pick, pendingDiscardChosenAsset.assetFilter(), notes);
        state.setLastPrompt(state.getLastPrompt() + " (таймаут: сброшен " + pick + ")." + notes);
    }

    private boolean beginChosenAdjacentMoveChoice(GamePlayer agent, StringBuilder notes) {
        List<String> adj = adjacentLocationIdsFrom(agent.getLocation());
        logger.info(
                "Location contact move_to_chosen_adjacent: begin agent={} from={} adjacent={}",
                agent.getId(),
                agent.getLocation(),
                adj);
        if (adj.isEmpty()) {
            notes.append(" Нет соседних локаций для перехода.");
            return false;
        }
        pendingChosenAdjacentMove = new PendingChosenAdjacentMove(agent.getId());
        notes.append(" Выберите соседнюю локацию: ").append(String.join(", ", adj)).append(".");
        return true;
    }

    private List<String> buildChosenAdjacentMoveOptions(List<String> adjacentIds) {
        List<String> out = new ArrayList<>();
        out.add(CANCEL);
        if (adjacentIds != null) {
            for (String id : adjacentIds) {
                if (id != null && !id.isBlank()) {
                    out.add(PICK_ADJACENT_LOCATION_PREFIX + id.trim());
                }
            }
        }
        return out;
    }

    private static String adjacentLocationIdFromPickChoice(String choice) {
        if (choice == null || choice.isBlank()) {
            return null;
        }
        String prefix = PICK_ADJACENT_LOCATION_PREFIX;
        if (!choice.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return null;
        }
        String id = choice.substring(prefix.length()).trim();
        return id.isEmpty() ? null : id;
    }

    private void autoApplyPendingChosenAdjacentMove(GamePlayer agent) {
        if (pendingChosenAdjacentMove == null) {
            return;
        }
        List<String> adj = adjacentLocationIdsFrom(agent.getLocation());
        if (!adj.isEmpty()) {
            String pick = adj.get(new java.security.SecureRandom().nextInt(adj.size()));
            agent.setLocation(pick);
            state.setLastPrompt(state.getLastPrompt() + " (таймаут: переход в " + pick + ").");
        }
    }

    /**
     * {@code :any} or blank = any of 4 wheel positions; {@code :green|:blue|:red} = positions with that symbol;
     * {@code :0}…{@code :3} = fixed track index (single option, auto-applied).
     */
    private List<Integer> listOmenTrackChoiceIndices(String filterRaw) {
        if (filterRaw == null || filterRaw.isBlank() || "any".equalsIgnoreCase(filterRaw.trim())) {
            return List.of(0, 1, 2, 3);
        }
        String trimmed = filterRaw.trim();
        try {
            int idx = Integer.parseInt(trimmed);
            if (idx >= 0 && idx < OmenTrack.POSITION_SYMBOLS.size()) {
                return List.of(idx);
            }
        } catch (NumberFormatException ignored) {
            // symbol filter
        }
        String sym = OmenTrack.normalizeSymbol(trimmed);
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < OmenTrack.POSITION_SYMBOLS.size(); i++) {
            if (OmenTrack.POSITION_SYMBOLS.get(i).equals(sym)) {
                out.add(i);
            }
        }
        return out;
    }

    private boolean beginOmenTrackChoice(GamePlayer agent, ContactEffect effect, StringBuilder notes) {
        List<Integer> indices = listOmenTrackChoiceIndices(effect.getClueId());
        if (indices.isEmpty()) {
            notes.append(" Нет подходящих делений круга знамений.");
            return false;
        }
        if (indices.size() == 1) {
            applyOmenTrackPosition(indices.get(0), notes);
            return false;
        }
        pendingOmenTrackChoice = new PendingOmenTrackChoice(
                agent.getId(), effect.getClueId() != null ? effect.getClueId() : "any");
        notes.append(" Выберите деление круга знамений (без роста безысходности): ");
        for (int i : indices) {
            notes.append(formatOmenTrackOptionLabel(i)).append("; ");
        }
        return true;
    }

    private static String formatOmenTrackOptionLabel(int trackIndex) {
        int pos = trackIndex + 1;
        String sym = OmenTrack.symbolAtIndex(trackIndex);
        return "поз." + pos + " (" + sym + ")";
    }

    private List<String> buildOmenTrackChoiceOptions(List<Integer> indices) {
        List<String> out = new ArrayList<>();
        out.add(CANCEL);
        if (indices != null) {
            for (Integer idx : indices) {
                if (idx != null && idx >= 0 && idx < OmenTrack.POSITION_SYMBOLS.size()) {
                    out.add(PICK_OMEN_TRACK_PREFIX + idx);
                }
            }
        }
        return out;
    }

    private static Integer omenTrackIndexFromPickChoice(String choice) {
        if (choice == null || choice.isBlank()) {
            return null;
        }
        String prefix = PICK_OMEN_TRACK_PREFIX;
        if (!choice.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return null;
        }
        try {
            return Integer.parseInt(choice.substring(prefix.length()).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private void autoApplyPendingOmenTrackChoice(GamePlayer agent) {
        if (pendingOmenTrackChoice == null) {
            return;
        }
        List<Integer> indices = listOmenTrackChoiceIndices(pendingOmenTrackChoice.filterRaw());
        if (!indices.isEmpty()) {
            StringBuilder notes = new StringBuilder();
            applyOmenTrackPosition(indices.get(0), notes);
            state.setLastPrompt(
                    state.getLastPrompt()
                            + " (таймаут: "
                            + formatOmenTrackOptionLabel(indices.get(0))
                            + ")."
                            + notes);
        }
    }

    /** Sets wheel position without {@link #applyAdvanceOmenAndDoom()}. */
    private void applyOmenTrackPosition(int trackIndex, StringBuilder notes) {
        state.setCurrentOmenTrackIndex(trackIndex);
        notes.append(" Жетон знамений → поз.")
                .append(trackIndex + 1)
                .append(" (")
                .append(state.getCurrentOmen())
                .append("), без роста безысходности.");
    }

    private boolean beginClueOrGainRandomSpellChoice(GamePlayer agent, ContactEffect effect, StringBuilder notes) {
        String filter = effect.getClueId() != null ? effect.getClueId().trim() : "";
        pendingClueOrRandomSpell = new PendingClueOrRandomSpell(agent.getId(), filter);
        logger.info(
                "Location contact clue_or_gain_random_spell: begin agent={} spellFilter={}",
                agent.getId(),
                filter.isEmpty() ? "any" : filter);
        notes.append(" Выберите: случайная улика из банка улик или случайное заклинание из колоды.");
        return true;
    }

    private static boolean isClueOrSpellGainClueChoice(String choice) {
        if (choice == null || choice.isBlank()) {
            return false;
        }
        return (CLUE_OR_SPELL_PREFIX + "clue").equalsIgnoreCase(choice.trim());
    }

    private static boolean isClueOrSpellGainSpellChoice(String choice) {
        if (choice == null || choice.isBlank()) {
            return false;
        }
        return (CLUE_OR_SPELL_PREFIX + "spell").equalsIgnoreCase(choice.trim());
    }

    private void autoApplyPendingClueOrRandomSpell(GamePlayer agent) {
        if (pendingClueOrRandomSpell == null) {
            return;
        }
        StringBuilder notes = new StringBuilder();
        applyRandomInvestigatorClue(agent, notes);
        state.setLastPrompt(state.getLastPrompt() + " (таймаут: взята улика)." + notes);
    }

    private boolean beginClueOrImproveSkillChoice(GamePlayer agent, ContactEffect effect, StringBuilder notes) {
        String skill = normalizeContactSkillKey(
                effect.getClueId() == null || effect.getClueId().isBlank() ? "lore" : effect.getClueId());
        int steps = Math.max(1, effect.amountOr(1));
        pendingClueOrImproveSkill = new PendingClueOrImproveSkill(agent.getId(), skill, steps);
        logger.info(
                "Location contact clue_or_improve_skill: begin agent={} skill={} steps={}",
                agent.getId(),
                skill,
                steps);
        notes.append(" Выберите: улика в руке или улучшить ")
                .append(skill)
                .append(" (+")
                .append(steps)
                .append(" куб).");
        return true;
    }

    private static boolean isClueOrImproveGainClueChoice(String choice) {
        if (choice == null || choice.isBlank()) {
            return false;
        }
        return (CLUE_OR_IMPROVE_PREFIX + "clue").equalsIgnoreCase(choice.trim());
    }

    private static boolean isClueOrImproveSkillChoice(String choice) {
        if (choice == null || choice.isBlank()) {
            return false;
        }
        return (CLUE_OR_IMPROVE_PREFIX + "skill").equalsIgnoreCase(choice.trim());
    }

    private void applyRandomInvestigatorClue(GamePlayer agent, StringBuilder notes) {
        ContactEffect e = new ContactEffect();
        e.setType("add_investigator_clue");
        e.setClueId("random");
        notes.append(applySearchContactEffects(agent, null, List.of(e), SearchContactEffectPhase.RESOLUTION_SUCCESS));
    }

    private void autoApplyPendingClueOrImproveSkill(GamePlayer agent) {
        if (pendingClueOrImproveSkill == null) {
            return;
        }
        StringBuilder notes = new StringBuilder();
        applyRandomInvestigatorClue(agent, notes);
        state.setLastPrompt(state.getLastPrompt() + " (таймаут: взята улика)." + notes);
    }

    /**
     * Предложить {@code offerCount} случайных заклинаний из колоды (не в руке); игрок выбирает одно.
     * Фильтр в {@link ContactEffect#getClueId()} — как у {@code gain_random_spell:ritual}.
     */
    private boolean beginSpellChoiceOffer(GamePlayer agent, ContactEffect effect, StringBuilder notes) {
        int offerCount = Math.max(1, effect.amountOr(3));
        String filter = effect.getClueId() != null ? effect.getClueId() : "";
        List<String> pool = listSpellIdsAvailableFromDeck(agent, filter);
        if (pool.isEmpty()) {
            notes.append(" Нет доступных заклинаний в колоде.");
            return false;
        }
        java.util.Collections.shuffle(pool, new java.security.SecureRandom());
        int n = Math.min(offerCount, pool.size());
        List<String> candidates = List.copyOf(pool.subList(0, n));
        if (candidates.size() == 1) {
            List<String> hand = agent.getSpells();
            if (hand != null) {
                hand.add(candidates.get(0));
            }
            notes.append(" Заклинание: ").append(candidates.get(0)).append(".");
            return false;
        }
        pendingSpellChoice = new PendingSpellChoice(agent.getId(), candidates);
        notes.append(" Выберите одно заклинание: ").append(String.join(", ", candidates)).append(".");
        return true;
    }

    private List<String> listSpellIdsAvailableFromDeck(GamePlayer agent, String filterRaw) {
        if (spellService == null) {
            return List.of();
        }
        List<Spell> pool = spellService.getSpells();
        if (pool == null || pool.isEmpty()) {
            return List.of();
        }
        List<String> hand = agent.getSpells();
        if (hand == null) {
            return List.of();
        }
        String f = normalizeSpellClassificationFilter(filterRaw);
        return pool.stream()
                .filter(sp -> sp.getId() != null && !sp.getId().isBlank() && !hand.contains(sp.getId().trim()))
                .filter(sp -> matchesSpellFilter(sp, filterRaw))
                .map(sp -> sp.getId().trim())
                .distinct()
                .toList();
    }

    private static String spellIdFromGainSpellChoiceId(String choice) {
        if (choice == null || choice.isBlank()) {
            return null;
        }
        String prefix = GAIN_SPELL_CHOICE_PREFIX;
        if (!choice.startsWith(prefix)) {
            return null;
        }
        String id = choice.substring(prefix.length()).trim();
        return id.isEmpty() ? null : id;
    }

    private void autoApplyPendingSpellChoice(GamePlayer agent) {
        if (pendingSpellChoice == null || pendingSpellChoice.candidateSpellIds().isEmpty()) {
            return;
        }
        List<String> c = pendingSpellChoice.candidateSpellIds();
        String pick = c.get(new java.security.SecureRandom().nextInt(c.size()));
        List<String> hand = agent.getSpells();
        if (hand != null && !hand.contains(pick)) {
            hand.add(pick);
        }
        state.setLastPrompt(state.getLastPrompt() + " (таймаут: взято " + pick + ").");
    }

    private static String skillKeyFromImproveChoiceId(String choice) {
        if (choice == null || choice.isBlank()) {
            return null;
        }
        String prefix = "IMPROVE_SKILL_CHOICE_";
        if (!choice.toUpperCase(Locale.ROOT).startsWith(prefix)) {
            return null;
        }
        return normalizeContactSkillKey(choice.substring(prefix.length()));
    }

    private void autoApplyPendingSkillImprove(GamePlayer agent) {
        if (pendingSkillImprove == null) {
            return;
        }
        String pick = pickLowestEffectiveSkillForImproveAny(agent);
        StringBuilder notes = new StringBuilder();
        applySkillImprove(agent, pick, pendingSkillImprove.steps(), notes);
        state.setLastPrompt(state.getLastPrompt() + " (таймаут: улучшен " + pick + ")." + notes);
    }

    private String pickLowestEffectiveSkillForImproveAny(GamePlayer agent) {
        List<String> order = List.of("lore", "influence", "observation", "strength", "will");
        String bestSkill = "lore";
        int bestTotal = Integer.MAX_VALUE;
        for (String sk : order) {
            int total = resolveSkillDiceFor(agent, sk);
            if (total < bestTotal) {
                bestTotal = total;
                bestSkill = sk;
            }
        }
        return bestSkill;
    }

    private void applySkillImprove(GamePlayer agent, String skillRaw, int steps, StringBuilder notes) {
        String sk = normalizeContactSkillKey(skillRaw != null ? skillRaw : "observation");
        if (!List.of("lore", "influence", "observation", "strength", "will").contains(sk)) {
            logger.warn("Unknown skill for improve_skill: {}", skillRaw);
            return;
        }
        int add = Math.max(1, steps);
        agent.addSkillBonus(sk, add);
        notes.append(" Бонус к проверкам ").append(sk).append(": +").append(add).append(" куб(ов).");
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
        int i = 0;
        while (i < effects.size()) {
            ContactEffect e = effects.get(i);
            if (e == null || e.getType() == null) {
                i++;
                continue;
            }
            String op = e.getType().trim().toLowerCase(Locale.ROOT);
            if (isSpawnMonsterOnlyKey(op)) {
                // «Выложите монстра в свою локацию» — выставление БЕЗ боя (GAP-AMBUSH-MONSTER).
                String spawnFilter = resolveAmbushMonsterFilter(e.getType(), e);
                applySpawnMonsterOnlyAtInvestigator(agent, spawnFilter, notes);
                i++;
                continue;
            }
            if (isAmbushCombatEffectType(op)) {
                String ambushFilter = resolveAmbushMonsterFilter(e.getType(), e);
                boolean won = applyAmbushCombatAtInvestigator(agent, ambushFilter, notes);
                i++;
                if (won) {
                    List<ContactEffect> winOnly = new ArrayList<>();
                    while (i < effects.size()) {
                        ContactEffect next = effects.get(i);
                        if (next == null || next.getType() == null) {
                            i++;
                            continue;
                        }
                        if (isAmbushCombatEffectType(next.getType())) {
                            break;
                        }
                        winOnly.add(next);
                        i++;
                    }
                    if (!winOnly.isEmpty()) {
                        notes.append(applySearchContactEffects(agent, boardClue, winOnly, phase));
                    }
                } else {
                    while (i < effects.size()) {
                        ContactEffect next = effects.get(i);
                        if (next == null || next.getType() == null) {
                            i++;
                            continue;
                        }
                        if (isAmbushCombatEffectType(next.getType())) {
                            break;
                        }
                        i++;
                    }
                }
                continue;
            }
            notes.append(applySingleSearchContactEffect(agent, boardClue, e, op, phase));
            i++;
        }
        return notes.toString();
    }

    private String applySingleSearchContactEffect(
            GamePlayer agent, Clue boardClue, ContactEffect e, String op, SearchContactEffectPhase phase) {
        StringBuilder notes = new StringBuilder();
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
                    applyGrantInvestigatorClue(agent, e.getClueId(), notes);
                }
                case "close_gate" -> {
                    if (closeGateAtBoardLocation(agent.getLocation())) {
                        notes.append(" Врата закрыты.");
                        if (pendingRumorMythosProcess != null) {
                            solveActiveMythosProcess(pendingRumorMythosProcess, null);
                            pendingRumorMythosProcess = null;
                            notes.append(" Слух снят.");
                        }
                    } else {
                        notes.append(" Нет врат для закрытия.");
                    }
                }
                case "clue_or_close_gate" -> {
                    if (hasGateAtLocation(agent.getLocation())) {
                        if (closeGateAtBoardLocation(agent.getLocation())) {
                            notes.append(" Врата закрыты.");
                            if (pendingRumorMythosProcess != null) {
                                solveActiveMythosProcess(pendingRumorMythosProcess, null);
                                pendingRumorMythosProcess = null;
                                notes.append(" Слух снят.");
                            }
                        }
                    } else {
                        applyGrantInvestigatorClue(agent, "random", notes);
                    }
                }
                case "move_omen_no_doom" ->
                        logger.warn("move_omen_no_doom must be resolved via beginOmenTrackChoice, not direct apply");
                case "delayed" -> {
                    // GAP-DELAYED: на картах контактов «задержаны»/«вы задержаны» — это состояние
                    // «Заключение» (detained). Пула obstacle здесь нет: берём detained по name=,
                    // как в ConditionService.getConditionIdsByClassificationOrName("detained").
                    pickRandomConditionByKey(agent, "detained", notes);
                }
                case "gain_condition" -> applySearchContactGainCondition(agent, e.getClueId(), notes);
                case "gain_asset" -> {
                    // GAP-ARTIFACT-ASSET (closed): artifactNN — это карта из колоды артефактов,
                    // а не вещь по id. Раньше id клался в руку напрямую, из-за чего одна и та же
                    // карта могла оказаться у двух сыщиков.
                    String aid = e.getClueId();
                    if (aid != null && !aid.isBlank() && isKnownArtifactId(aid.trim())) {
                        grantArtifactFromDeck(agent, aid.trim(), notes);
                    } else if (aid != null && !aid.isBlank() && agent.getAssets() != null) {
                        agent.getAssets().add(aid.trim());
                        notes.append(" Актив: ").append(aid.trim()).append(".");
                    }
                }
                case "gain_artifact" -> grantArtifactFromDeck(agent, e.getClueId(), notes);
                case "rotate_omen_forward" -> {
                    // GAP-OMEN-ROTATE: закрыт — сдвиг жетона БЕЗ роста безысходности здесь намеренный
                    // (фаза мифа применяет doom отдельно, см. applyAdvanceOmenAndDoom).
                    rotateOmen();
                    notes.append(" Жетон знамений сдвинут на 1 (без роста безысходности) → ")
                            .append(state.getCurrentOmen()).append(".");
                }
                case "elder_sign_omen" -> {
                    // GAP-ELDER-GREEN (decided 19.09.2026): plain counter, not a per-space model.
                    // These are Elder tokens («жетоны Древних»), and the cards target the GREEN space
                    // of the Omen track — the only space any card uses — so one number is lossless and
                    // the UI just renders it on the green division. Not to be confused with the Omen
                    // token (which moves) or with Elder Signs (which the rulebook never mentions).
                    int add = e.amountOr(1);
                    state.addElderTokensOnGreenOmenSpace(add);
                    notes.append(" На зелёное деление круга знамений положено ")
                            .append(add)
                            .append(" жетон(ов) Древних (всего: ")
                            .append(state.getElderTokensOnGreenOmenSpace())
                            .append(").");
                }
                case "discard_elder_sign_omen" -> {
                    // GAP-ELDER-GREEN: снятие со счётчика зелёного деления (см. case выше).
                    int rem = e.amountOr(1);
                    state.addElderTokensOnGreenOmenSpace(-rem);
                    notes.append(" Снято ")
                            .append(rem)
                            .append(" жетон(ов) Древних с круга знамений (осталось: ")
                            .append(state.getElderTokensOnGreenOmenSpace())
                            .append(").");
                }
                case "spawn_board_clue" -> {
                    spawnOneClueToken();
                    notes.append(" На поле положена дополнительная улика.");
                }
                case "shuffle_solved_mystery" -> shuffleSolvedMysteryBackIntoDeck(notes);
                case "gain_random_amnesia" -> pickRandomConditionByKey(agent, "amnesia", notes);
                case "gain_random_internal_injury" -> pickRandomConditionByKey(agent, "internal_injury", notes);
                case "gain_random_back_injury" -> pickRandomConditionByKey(agent, "back_injury", notes);
                case "gain_random_leg_injury" -> pickRandomConditionByKey(agent, "leg_injury", notes);
                case "gain_random_injury" -> pickRandomConditionByKey(agent, "injury", notes);
                case "gain_random_bless", "gain_random_paranoia", "gain_random_debt", "gain_random_madness",
                        "gain_random_condition" ->
                        pickRandomConditionByKey(agent, e.getClueId(), notes);
                case "improve_skill" -> applySkillImprove(agent, e.getClueId(), e.amountOr(1), notes);
                case "improve_any_skill" -> {
                    int n = Math.max(1, e.amountOr(1));
                    for (int i = 0; i < n; i++) {
                        String pick = pickLowestEffectiveSkillForImproveAny(agent);
                        applySkillImprove(agent, pick, 1, notes);
                    }
                }
                case "devoured_investigator", "devoured" -> {
                    // GAP-DEVOURED (closed): «Вы сожраны» — сброс имущества, безысходность +1,
                    // фишка в ближайший город; сыщик выбывает из игры навсегда (Spec L52–63).
                    applyDevourInvestigator(agent, notes);
                }
                case "advance_doom", "increase_doom" -> {
                    int add = e.amountOr(1);
                    int next = Math.min(state.getMaxDoom(), state.getDoom() + add);
                    state.setDoom(next);
                    notes.append(" Безысходность +")
                            .append(add)
                            .append(" → ")
                            .append(next)
                            .append("/")
                            .append(state.getMaxDoom())
                            .append(".");
                }
                case "reduce_doom" -> {
                    int sub = e.amountOr(1);
                    int next = Math.max(0, state.getDoom() - sub);
                    state.setDoom(next);
                    notes.append(" Безысходность −")
                            .append(sub)
                            .append(" → ")
                            .append(next)
                            .append("/")
                            .append(state.getMaxDoom())
                            .append(".");
                }
                case "discard_random_asset" -> {
                    List<String> assets = agent.getAssets();
                    if (assets != null && !assets.isEmpty()) {
                        String removed = assets.remove(new java.security.SecureRandom().nextInt(assets.size()));
                        notes.append(" Сброшен актив: ").append(removed).append(".");
                    }
                }
                case "discard_random_spell" -> {
                    List<String> spells = agent.getSpells();
                    if (spells != null && !spells.isEmpty()) {
                        String removed = spells.remove(new java.security.SecureRandom().nextInt(spells.size()));
                        notes.append(" Сброшено заклинание: ").append(removed).append(".");
                    }
                }
                case "gain_spell", "gain_top_spell" -> grantTopSpellFromDeck(agent, e.getClueId(), notes);
                case "gain_random_spell" -> grantRandomSpellFromDeck(agent, e.getClueId(), notes);
                case "gain_reserve_or_random_asset", "gain_reserve_or_random_service" ->
                        grantReserveOrRandomAsset(agent, e.getType(), e.getClueId(), notes);
                case "gain_random_asset" -> grantRandomAssetFromDeck(agent, e.getClueId(), notes);
                case "move_to_random_adjacent" -> {
                    List<String> adj = adjacentLocationIdsFrom(agent.getLocation());
                    if (adj.isEmpty()) {
                        notes.append(" Нет соседних локаций для перехода.");
                    } else {
                        String n = adj.get(new java.security.SecureRandom().nextInt(adj.size()));
                        agent.setLocation(n);
                        notes.append(" Переход в соседнюю локацию: ").append(n).append(".");
                    }
                }
                case "move_board_clue_to_nearest_sea" ->
                        moveBoardClueToNearestSea(boardClue, agent.getLocation(), notes);
                case "move_board_clue_to_nearest_wild" ->
                        moveBoardClueToNearestWild(boardClue, agent.getLocation(), notes);
                case "move_to_nearest_wild" -> moveInvestigatorToNearestWild(agent, notes);
                default -> logger.warn("Unknown search contact effect type: {}", e.getType());
            }
        return notes.toString();
    }

    private void grantReserveOrRandomAsset(
            GamePlayer agent, String effectType, String filterRaw, StringBuilder notes) {
        String filter = filterRaw != null && !filterRaw.isBlank()
                ? filterRaw.trim()
                : ("gain_reserve_or_random_service".equalsIgnoreCase(effectType) ? "service" : "");
        List<String> res = state.getReserveAssetIds();
        if (res != null && !res.isEmpty() && agent.getAssets() != null && assetService != null) {
            for (int i = 0; i < res.size(); i++) {
                String id = res.get(i);
                if (id == null || id.isBlank()) {
                    continue;
                }
                String trimmed = id.trim();
                Optional<Asset> assetOpt = assetService.getAssets().stream()
                        .filter(a -> trimmed.equals(a.getId()))
                        .findFirst();
                if (assetOpt.isEmpty() || !matchesAssetClassification(assetOpt.get(), filter)) {
                    continue;
                }
                if (agent.getAssets().contains(trimmed)) {
                    continue;
                }
                res.remove(i);
                agent.getAssets().add(trimmed);
                notes.append(" Актив из резерва: ").append(trimmed).append(".");
                return;
            }
        }
        grantRandomAssetFromDeck(agent, filter, notes);
    }

    private static boolean matchesAssetClassification(Asset asset, String filterRaw) {
        if (filterRaw == null || filterRaw.isBlank()) {
            return true;
        }
        String c = asset.getClassification();
        if (c == null) {
            return false;
        }
        String cl = c.trim().toLowerCase(Locale.ROOT);
        String fl = filterRaw.trim().toLowerCase(Locale.ROOT);
        if ("item".equals(fl)) {
            return "item".equals(cl);
        }
        return cl.contains(fl);
    }

    private void grantRandomAssetFromDeck(GamePlayer agent, String filterRaw, StringBuilder notes) {
        if (assetService == null || agent.getAssets() == null) {
            return;
        }
        List<Asset> pool = assetService.getAssets();
        if (pool == null || pool.isEmpty()) {
            return;
        }
        String f = filterRaw != null ? filterRaw.trim().toLowerCase(Locale.ROOT) : "";
        List<Asset> candidates = pool.stream()
                .filter(a -> a.getId() != null && !a.getId().isBlank() && !agent.getAssets().contains(a.getId().trim()))
                .filter(a -> matchesAssetClassification(a, f))
                .toList();
        if (candidates.isEmpty()) {
            notes.append(" Нет подходящих активов в колоде.");
            return;
        }
        Asset pick = candidates.get(new java.security.SecureRandom().nextInt(candidates.size()));
        agent.getAssets().add(pick.getId());
        notes.append(" Актив из колоды: ").append(pick.getId()).append(".");
    }

    /**
     * Случайное заклинание из колоды, не в руке. Фильтр — подстрока {@code classification}
     * ({@code incantation} = чары, {@code ritual} = ритуал); алиасы {@code charm|charms} → incantation.
     */
    /**
     * {@code gain_spell} — draws from the top of the deck ({@link Depo#acquireSpell()}),
     * discarding cards until one matches the filter {@code :incantation|:ritual|:name}.
     *
     * <p>A filter naming a spell that is <em>also</em> the first card drawn must still be able to
     * satisfy itself: the matching card is inspected once, and if its own name matches it is taken.
     * Previously the first drawn card was skipped unconditionally, so
     * {@code gain_spell:clairvoyance} (and {@code mists_of_rlyeh}, the first card of its
     * classification) could never be granted — the loop burned 64 draws, returned all of them and
     * reported the deck as exhausted.
     */
    private void grantTopSpellFromDeck(GamePlayer agent, String filterRaw, StringBuilder notes) {
        if (depo == null) {
            return;
        }
        List<String> hand = agent.getSpells();
        if (hand == null) {
            return;
        }
        String f = normalizeSpellClassificationFilter(filterRaw);
        Spell spell = null;
        List<Spell> skipped = new ArrayList<>();
        if (f.isEmpty() && (filterRaw == null || filterRaw.isBlank())) {
            spell = depo.acquireSpell();
        } else {
            int drawn = 0;
            while (drawn < SPELL_SEARCH_LIMIT) {
                Spell s = depo.acquireSpell();
                if (s == null) {
                    break;
                }
                drawn++;
                if (matchesSpellFilter(s, filterRaw)) {
                    // The first card drawn is a legitimate candidate, so check before skipping.
                    spell = s;
                    break;
                }
                skipped.add(s);
            }
        }
        for (Spell s : skipped) {
            depo.returnSpell(s);
        }
        if (spell == null || spell.getId() == null || spell.getId().isBlank()) {
            notes.append(" Колода заклинаний пуста")
                    .append(f.isEmpty() ? "." : " (нет подходящего типа «" + filterRaw.trim() + "»).");
            return;
        }
        String id = spell.getId().trim();
        if (!hand.contains(id)) {
            hand.add(id);
        }
        notes.append(" Верхнее заклинание из колоды: ").append(id).append(".");
    }

    private void grantRandomSpellFromDeck(GamePlayer agent, String filterRaw, StringBuilder notes) {
        if (spellService == null) {
            return;
        }
        List<Spell> pool = spellService.getSpells();
        if (pool == null || pool.isEmpty()) {
            return;
        }
        List<String> hand = agent.getSpells();
        if (hand == null) {
            return;
        }
        List<String> ids = listSpellIdsAvailableFromDeck(agent, filterRaw);
        if (ids.isEmpty()) {
            String f = normalizeSpellClassificationFilter(filterRaw);
            notes.append(f.isEmpty()
                    ? " Нет доступных заклинаний для получения."
                    : " Нет заклинаний типа «" + filterRaw.trim() + "» в колоде.");
            return;
        }
        String pickId = ids.get(new java.security.SecureRandom().nextInt(ids.size()));
        hand.add(pickId);
        notes.append(" Заклинание: ").append(pickId).append(".");
    }

    /**
     * How many cards {@code gain_spell:<filter>} may draw while looking for a match, so a filter
     * matching nothing cannot cycle the whole deck indefinitely.
     */
    private static final int SPELL_SEARCH_LIMIT = 64;

    private static String normalizeSpellClassificationFilter(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String f = raw.trim().toLowerCase(Locale.ROOT);
        if ("charm".equals(f) || "charms".equals(f)) {
            return "incantation";
        }
        return f;
    }

    /**
     * Whether a drawn spell satisfies the filter.
     *
     * <p>The name comparison is match-the-first: a spell whose {@code name} matches is taken as
     * soon as it is drawn. Several names in {@code spells.properties} are declared by two
     * {@code spellNN.id} rows ({@code clairvoyance}, {@code wither}, {@code shriveling},
     * {@code conjuration}, {@code mists_of_rlyeh}, {@code instill_bravery}) — those are the
     * alternate-printing variants of one card, so either version answers to the name and the
     * earlier slot simply comes out of the deck first.
     */
    private static boolean matchesSpellFilter(Spell spell, String filterRaw) {
        if (filterRaw == null || filterRaw.isBlank()) {
            return true;
        }
        String f = filterRaw.trim().toLowerCase(Locale.ROOT);
        String name = spell.getName();
        if (name != null && f.equals(name.trim().toLowerCase(Locale.ROOT))) {
            return true;
        }
        String classification = normalizeSpellClassificationFilter(filterRaw);
        if (classification.isEmpty()) {
            return false;
        }
        String c = spell.getClassification();
        return c != null && c.toLowerCase(Locale.ROOT).contains(classification);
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

    private void pickRandomConditionByKey(GamePlayer agent, String keyRaw, StringBuilder notes) {
        String key = keyRaw;
        if (key == null || key.isBlank()) {
            logger.warn("gain_random_condition: missing classification or name");
            return;
        }
        if (conditionService == null) {
            logger.warn("gain_random_condition: no ConditionService");
            return;
        }
        List<String> pool = conditionService.getConditionIdsByClassificationOrName(key.trim());
        if (pool.isEmpty()) {
            notes.append(" Нет карт состояния (классификация/имя «").append(key.trim()).append("»).");
            return;
        }
        pickRandomSearchContactCondition(agent, pool, notes);
    }

    private boolean spendInvestigatorCluesTotal(int count) {
        if (count <= 0 || agents == null) {
            return true;
        }
        int remaining = count;
        for (GamePlayer agent : agents) {
            if (agent == null || agent.getClues() == null) {
                continue;
            }
            while (remaining > 0 && !agent.getClues().isEmpty()) {
                agent.getClues().remove(agent.getClues().size() - 1);
                remaining--;
            }
            if (remaining <= 0) {
                return true;
            }
        }
        return remaining <= 0;
    }

    private boolean conditionMatchesClassification(String conditionId, String classification) {
        if (conditionService == null || conditionId == null) {
            return false;
        }
        return conditionService.getConditions().stream()
                .filter(c -> conditionId.equals(c.getId()))
                .map(Condition::getClassification)
                .filter(Objects::nonNull)
                .anyMatch(c -> classification.equalsIgnoreCase(c.trim()));
    }

    private boolean conditionMatchesAlias(String conditionId, String alias) {
        if (conditionService == null || conditionId == null) {
            return false;
        }
        return conditionService.getConditions().stream()
                .filter(c -> conditionId.equals(c.getId()))
                .anyMatch(c -> alias.equalsIgnoreCase(c.getName())
                        || alias.equalsIgnoreCase(c.getClassification()));
    }

    private boolean isWeaponAssetId(String assetId) {
        if (assetId == null || assetId.isBlank() || assetService == null) {
            return false;
        }
        return assetService.getAssets().stream()
                .filter(a -> assetId.equals(a.getId()))
                .findFirst()
                .map(a -> a.getClassification() != null
                        && a.getClassification().toLowerCase(Locale.ROOT).contains("weapon"))
                .orElse(false);
    }

    private static boolean matchesDieRange(int roll, String range) {
        if (range == null || range.isBlank()) {
            return false;
        }
        if (range.contains("_")) {
            String[] parts = range.split("_");
            if (parts.length == 2) {
                try {
                    int lo = Integer.parseInt(parts[0].trim());
                    int hi = Integer.parseInt(parts[1].trim());
                    return roll >= lo && roll <= hi;
                } catch (NumberFormatException ignored) {
                    return false;
                }
            }
        }
        try {
            return roll == Integer.parseInt(range.trim());
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private void shuffleSolvedMysteryBackIntoDeck(StringBuilder notes) {
        // TODO RULES-GAP GAP-SHUFFLE-MYSTERY: всегда последняя решённая тайна, не выбор игрока из стека.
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

    private void applyGrantInvestigatorClue(GamePlayer agent, String rawArg, StringBuilder notes) {
        if (agent == null) {
            return;
        }
        boolean randomPick = rawArg != null && "random".equalsIgnoreCase(rawArg.trim());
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
                        notes.append(" (случайная из банка улик).");
                    } else {
                        notes.append(".");
                    }
                }
            }
        } else if (randomPick) {
            notes.append(" Банк улик пуст — улика не получена.");
        }
    }

    private String randomClueIdForInvestigator() {
        if (depo != null) {
            Clue clue = depo.acquireClue();
            if (clue != null && clue.getId() != null && !clue.getId().isBlank()) {
                logger.info("Clue drawn from bank for investigator hand: {}", clue.getId());
                return clue.getId().trim();
            }
            logger.info("Clue bank empty — cannot draw random clue for investigator");
            return null;
        }
        List<Clue> list = clueService != null ? clueService.getClues() : List.of();
        if (list.isEmpty()) {
            return null;
        }
        logger.warn("Depo not wired; random clue id fallback from clue data catalog");
        return list.get(new java.security.SecureRandom().nextInt(list.size())).getId();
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
