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
    public static final String ACTION_TRADE = "TRADE";
    public static final String ACTION_SPECIAL = "SPECIAL_ACTION";
    /** Action phase: voluntarily forfeit remaining actions this turn and advance. */
    public static final String SKIP_ACTIONS = "SKIP_ACTIONS";
    /** Contact with location (city / wilderness deck). */
    public static final String CONTACT_LOCATION = "CONTACT_LOCATION";
    /** Contact phase: research a clue token on this space (observation check). */
    public static final String CONTACT_RESEARCH_CLUE = "CONTACT_RESEARCH_CLUE";
    /** Contact phase: enter an open Gate token (Other World encounter). */
    public static final String CONTACT_OTHER_WORLD_GATE = "CONTACT_OTHER_WORLD_GATE";
    /** Contact phase: resolve the current Expedition token if on expedition location. */
    public static final String CONTACT_EXPEDITION = "CONTACT_EXPEDITION";
    /** Contact phase: recover a defeated investigator at the same space. */
    public static final String CONTACT_DEFEATED_INVESTIGATOR_PREFIX = "CONTACT_DEFEATED_INVESTIGATOR:";
    /** Contact phase: resolve an in-play blue mythos rumor on this space. */
    public static final String CONTACT_RUMOR_MYTHOS = "CONTACT_RUMOR_MYTHOS";
    /** Contact phase: interact with an active mystery / Elder token on this space. */
    public static final String CONTACT_MYSTERY = "CONTACT_MYSTERY";
    /** Yog-Sothoth awakened Final Mystery contact («Ключ и Врата», {@code yog2.png}). */
    public static final String CONTACT_KEY_AND_GATE = "CONTACT_KEY_AND_GATE";
    /** Contact phase: skip remaining bonus contact after clearing monsters. */
    public static final String CONTACT_PASS = "CONTACT_PASS";
    /** Optional offer: take Dark Pact to gain artifact T'tka Halot (artifact01). */
    public static final String SEARCH_CONTACT_ACCEPT_DARK_PACT_TTKA = "SEARCH_CONTACT_ACCEPT_DARK_PACT_TTKA";
    public static final String SEARCH_CONTACT_DECLINE_DARK_PACT_OFFER = "SEARCH_CONTACT_DECLINE_DARK_PACT_OFFER";
    /** Generic optional search-contact offer accept/decline. */
    public static final String SEARCH_CONTACT_ACCEPT_OFFER = "SEARCH_CONTACT_ACCEPT_OFFER";
    public static final String SEARCH_CONTACT_DECLINE_OFFER = "SEARCH_CONTACT_DECLINE_OFFER";
    /** Mystery token contact optional spend-clue offer (e.g. azathoth_myst01: spend 2 clues after passing observation). */
    public static final String MYSTERY_SPEND_CLUE_ACCEPT = "MYSTERY_SPEND_CLUE:accept";
    public static final String MYSTERY_SPEND_CLUE_DECLINE = "MYSTERY_SPEND_CLUE:decline";
    /** Mythos condition reckoning choice prefix (e.g. Debt: gain_dark_pact vs increase_doom_1). */
    public static final String RECKONING_CONDITION_PREFIX = "RECKONING_COND:";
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
    public static final String MYTHOS_PICK_OMEN_PREFIX = "MYTHOS_PICK_OMEN:";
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
    /** Placeholder / alias to initiate mandatory monster combat during Encounter Phase. */
    public static final String CONTACT_COMBAT_PENDING = "CONTACT_COMBAT_PENDING";
    /** Acquire assets prompt prefixes. */
    public static final String ACQUIRE_ASSET_CREDIT = "ACQUIRE_ASSET_CREDIT";
    public static final String ACQUIRE_ASSET_DONE = "ACQUIRE_ASSET_DONE";
    public static final String ACQUIRE_ASSET_BUY_PREFIX = "ACQUIRE_BUY:";
    public static final String ACQUIRE_ASSET_DISCARD_PREFIX = "ACQUIRE_DISCARD:";
    /** Prepare for travel ticket choice prefix. */
    public static final String PREPARE_TICKET_PREFIX = "PREPARE_TICKET:";
    /** Trade action prefixes. */
    public static final String TRADE_PARTNER_PREFIX = "TRADE_PARTNER:";
    public static final String TRADE_GIVE_PREFIX = "TRADE_GIVE:";
    public static final String TRADE_TAKE_PREFIX = "TRADE_TAKE:";
    public static final String TRADE_DONE = "TRADE_DONE";
    /** Шкатулка с секретом (asset21) optional rest choice during Action Phase. */
    public static final String PUZZLE_BOX_OPEN = "PUZZLE_BOX_OPEN";
    public static final String PUZZLE_BOX_SKIP = "PUZZLE_BOX_SKIP";
    public static final String PUZZLE_BOX_ACCEPT_FAIL = "PUZZLE_BOX_ACCEPT_FAIL";
    public static final String PUZZLE_BOX_REROLL_CLUE_PREFIX = "PUZZLE_BOX_REROLL_CLUE:";
    public static final String PUZZLE_BOX_REROLL_FOCUS_PREFIX = "PUZZLE_BOX_REROLL_FOCUS:";
    /** Interactive clue/focus die reroll on contact skill checks (Spec/0_EH_rules.txt L1298-1301). */
    public static final String CONTACT_REROLL_CLUE_PREFIX = "CONTACT_REROLL_CLUE:";
    public static final String CONTACT_REROLL_FOCUS_PREFIX = "CONTACT_REROLL_FOCUS:";
    public static final String CONTACT_REROLL_ACCEPT_FAIL = "CONTACT_REROLL_ACCEPT_FAIL";
    /** Condition action during Action Phase. */
    public static final String CONDITION_ACTION_PREFIX = "CONDITION_ACTION:";
    /** Cast an action-phase spell or activate a component card during Action Phase. */
    public static final String CAST_SPELL_PREFIX = "CAST_SPELL:";
    /** Cast a contact-phase spell (Mists of R'lyeh spell09/10, Clairvoyance spell01/02) during Encounter Phase. */
    public static final String CAST_CONTACT_SPELL_PREFIX = "CAST_CONTACT_SPELL:";
    /** Choose a clue location for Clairvoyance (Ясновидение) research encounter. */
    public static final String CONTACT_CLAIRVOYANCE_PREFIX = "CONTACT_CLAIRVOYANCE:";
    public static final String COMPONENT_ACTION_PREFIX = "COMPONENT_ACTION:";
    /** Pass lead token after Mythos Phase / pick replacement investigator. */
    public static final String PASS_LEAD_PREFIX = "PASS_LEAD:";
    public static final String KEEP_LEAD = "KEEP_LEAD";
    public static final String REPLACE_INVESTIGATOR_PREFIX = "REPLACE_INVESTIGATOR:";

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
    /** Exact world-destroyed / awakening defeat text produced mid-Mythos so finalizeMythosPhase never drops it. */
    private String pendingAwakeningDefeatText;
    /** Exact Russian game-end reason (victory/defeat) produced mid-Mythos or mid-turn so summaries never overwrite it. */
    private String pendingGameEndReason;
    /** Tracks Mythos influence test outcomes (e.g. green_myth_17 «Покупка информации») for clean Russian output. */
    private String lastMythosInfluenceAgentName;
    private int lastMythosInfluenceSuccesses;
    private String lastMythosInfluenceSummaryRu;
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
    private MythosPendingChoice deferredMythosChoiceAfterReckoning;
    private MythosTextContinuation deferredMythosContinuationAfterReckoning;
    private String pendingMythosPreChoiceSummaryRu;
    private String pendingMythosPickedMonsterInstanceId;
    private final List<String> pendingEventNotes = new ArrayList<>();
    private final java.util.Deque<PendingConditionReckoningChoice> pendingConditionReckoningChoices = new java.util.ArrayDeque<>();
    private PendingConditionReckoningChoice activeConditionReckoningChoice;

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
    private CardEffectService cardEffectService;
    private SpellCastingService spellCastingService;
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
    private PendingMysterySpendClueOffer pendingMysterySpendClueOffer;
    private String lastMythosAmbushSummaryRu;
    private String lastGroupSpendCluesSummaryRu;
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

    // --- Stage 2 interactive states ---
    private PendingAcquireAsset pendingAcquireAsset;
    private PendingPrepareTravel pendingPrepareTravel;
    private PendingTrade pendingTrade;
    private PendingConditionAction pendingConditionAction;
    private PendingPuzzleBoxRest pendingPuzzleBoxRest;
    private PendingPuzzleBoxReroll pendingPuzzleBoxReroll;
    private PendingContactSkillReroll pendingContactSkillReroll;
    private InteractiveCombatEngine.PendingCombatState pendingCombatState;
    private PendingClairvoyanceLocationChoice pendingClairvoyanceLocationChoice;
    private final Set<String> agentsClearedMonstersForBonusContact = new HashSet<>();
    private final Set<String> agentsUsedContactSpellsThisEncounter = new HashSet<>();
    private final Set<String> agentsIgnoringMonstersForContact = new HashSet<>();
    private final Set<String> agentsUsedDefeatedRecoveryThisTurn = new HashSet<>();
    private PendingLeadTokenChoice pendingLeadTokenChoice;
    private final Queue<String> pendingReplacementAgentIds = new LinkedList<>();
    private boolean waitingForBonusContactAfterCombat = false;
    private PendingBranchedSecondSection pendingBranchedSecondSection;

    private record PendingClairvoyanceLocationChoice(String agentId, List<String> clueLocationIds) {}

    private record PendingPuzzleBoxRest(String agentId, String restSummary) {}

    private static final class PendingPuzzleBoxReroll {
        final String agentId;
        final String restSummary;
        final int dicePool;
        final List<Integer> currentRolls;
        int rerollsPerformed;
        final StringBuilder rerollHistoryNotes = new StringBuilder();

        PendingPuzzleBoxReroll(String agentId, String restSummary, int dicePool, List<Integer> currentRolls) {
            this.agentId = agentId;
            this.restSummary = restSummary;
            this.dicePool = dicePool;
            this.currentRolls = new ArrayList<>(currentRolls);
        }
    }

    private enum ContactCheckStage {
        FIRST_CHECK,
        SECOND_CHECK
    }

    private static final class PendingContactSkillReroll {
        final String agentId;
        final String locationId;
        final Clue found;
        final String contactNote;
        final ContactCardSection sec;
        final SearchContactDefinition rule;
        final String logDeckOverride;
        final String logContactOverride;
        final String resolutionKind;
        final String stem;
        final String preNotes;
        final String branchKeyForLog;
        final ContactCheckStage stage;
        final String skillKey;
        final int diceBonus;
        final int dicePool;
        final String skillDisplayRu;
        final int successesRequired;
        final String cardTextRu;
        final List<Integer> currentRolls;
        int rerollsPerformed;
        final StringBuilder rerollHistoryNotes = new StringBuilder();

        PendingContactSkillReroll(
                String agentId,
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
                String branchKeyForLog,
                ContactCheckStage stage,
                String skillKey,
                int diceBonus,
                int dicePool,
                String skillDisplayRu,
                int successesRequired,
                String cardTextRu,
                List<Integer> currentRolls) {
            this.agentId = agentId;
            this.locationId = locationId;
            this.found = found;
            this.contactNote = contactNote;
            this.sec = sec;
            this.rule = rule;
            this.logDeckOverride = logDeckOverride;
            this.logContactOverride = logContactOverride;
            this.resolutionKind = resolutionKind;
            this.stem = stem;
            this.preNotes = preNotes;
            this.branchKeyForLog = branchKeyForLog;
            this.stage = stage;
            this.skillKey = skillKey;
            this.diceBonus = diceBonus;
            this.dicePool = dicePool;
            this.skillDisplayRu = skillDisplayRu;
            this.successesRequired = successesRequired;
            this.cardTextRu = cardTextRu;
            this.currentRolls = new ArrayList<>(currentRolls);
        }
    }

    private record PendingBranchedSecondSection(
            String agentId,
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
            String branchKeyForLog) {}

    private static final class PendingAcquireAsset {
        final String agentId;
        int remainingBudget;
        final List<String> purchasedIds = new ArrayList<>();
        String discardedId;
        boolean creditAvailable;
        boolean creditTaken;

        PendingAcquireAsset(String agentId, int successes, boolean creditAvailable) {
            this.agentId = agentId;
            this.remainingBudget = Math.max(0, successes);
            this.creditAvailable = creditAvailable;
        }
    }

    private static final class PendingPrepareTravel {
        final String agentId;
        final boolean canTrain;
        final boolean canShip;

        PendingPrepareTravel(String agentId, boolean canTrain, boolean canShip) {
            this.agentId = agentId;
            this.canTrain = canTrain;
            this.canShip = canShip;
        }
    }

    private static final class PendingTrade {
        final String agentId;
        String partnerId;

        PendingTrade(String agentId, String partnerId) {
            this.agentId = agentId;
            this.partnerId = partnerId;
        }
    }

    private record PendingConditionAction(String agentId, List<String> candidateConditionIds) {}

    private record PendingLeadTokenChoice(String leadAgentId) {}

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

    /** Source of a Doom increase so awakened Ancient One cards (Cthulhu / Shub / Yog) can intercept it. */
    private enum DoomIncreaseSource {
        OPEN_GATES,
        OTHER
    }

    /** Lead/active investigator picks omen wheel position without advancing doom. */
    private record PendingOmenTrackChoice(String agentId, String filterRaw) {}

    private record PendingDiscardChosenAsset(String agentId, String assetFilter) {}

    private record PendingSanityOrDiscardMadness(String agentId, int sanityHeal) {}

    private record PendingDiscardChosenMadness(String agentId) {}

    private record PendingDiscardChosenCondition(String agentId, String conditionFilter) {}

    private record PendingSpawnClueChosenLocation(String agentId) {}

    private record PendingWillTestAfterImprove(
            String agentId, String skillKey, List<ContactEffect> onFailureEffects) {}

    private record PendingConditionReckoningChoice(
            String agentId,
            String conditionId,
            String conditionName,
            List<String> options,
            boolean discardConditionAfter,
            String detainedSkillTestRaw,
            String detainedFailureRaw) {
        PendingConditionReckoningChoice(
                String agentId,
                String conditionId,
                String conditionName,
                List<String> options,
                boolean discardConditionAfter) {
            this(agentId, conditionId, conditionName, options, discardConditionAfter, null, null);
        }
    }

    private record PendingSearchOffer(
            String agentId,
            String locationId,
            String clueId,
            String optionalOfferRaw,
            String optionalDeclineRaw,
            String optionalAcceptExtraRaw) {}

    private record PendingMysterySpendClueOffer(
            String agentId,
            String locationId,
            String mysteryId,
            String mysteryTitleRu,
            int cluesToSpend,
            String preNotes) {}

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
        this.cardEffectService = new CardEffectService(assetService, conditionService);
        this.spellCastingService = new SpellCastingService(
                spellService != null ? spellService : new SpellService(),
                skillCheckService != null ? skillCheckService : new SkillCheckService());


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
        this.pendingAcquireAsset = null;
        this.pendingPrepareTravel = null;
        this.pendingTrade = null;
        this.pendingConditionAction = null;
        this.pendingPuzzleBoxRest = null;
        this.pendingPuzzleBoxReroll = null;
        this.pendingContactSkillReroll = null;
        this.pendingCombatState = null;
        this.pendingClairvoyanceLocationChoice = null;
        this.agentsClearedMonstersForBonusContact.clear();
        this.agentsUsedContactSpellsThisEncounter.clear();
        this.agentsIgnoringMonstersForContact.clear();
        this.agentsUsedDefeatedRecoveryThisTurn.clear();
        this.pendingLeadTokenChoice = null;
        this.pendingReplacementAgentIds.clear();
        this.waitingForBonusContactAfterCombat = false;
        this.pendingBranchedSecondSection = null;
        this.pendingMysterySpendClueOffer = null;
        this.lastMythosAmbushSummaryRu = null;
        this.lastGroupSpendCluesSummaryRu = null;
        this.lastMythosInfluenceAgentName = null;
        this.lastMythosInfluenceSuccesses = 0;
        this.lastMythosInfluenceSummaryRu = null;
        this.pendingAwakeningDefeatText = null;
        this.pendingEventNotes.clear();
        this.pendingConditionReckoningChoices.clear();
        this.activeConditionReckoningChoice = null;
        state.clearGameLog();
        state.setLastOutcome(null);
        state.setGameEndReasonRu(null);
        state.setAncientOneAwakened(false);
        state.setFinalMysteryProgress(0);
        state.setFinalMysteryGoal(MysteryRuleEvaluator.FINAL_MYSTERY_GOAL);
        state.setFinalMysterySolved(false);
        state.setAwakenedCountdown(0);
        state.setElderTokensOnAncientOneSheet(0);
        state.setSanityTokensOnAncientOneSheet(0);
        state.setGateTokensOnAncientOneSheet(0);
        state.setElderTokensOnBoardLocations(new ArrayList<>());
        state.getDefeatedEpicMonsterNames().clear();
        state.setClueTokensOnMystery(0);
        state.setMonsterTokensOnMystery(0);
        state.setGateTokensOnMystery(0);
        state.setCurrentPhase("ACTIONS");
        state.setLeadAgentId(null);
        state.setTicketsBankTrain(8);
        state.setTicketsBankShip(12);
        if (agents != null) {
            for (GamePlayer agent : agents) {
                if (agent != null) {
                    agent.setFocusTokens(0);
                    agent.setDefeated(false);
                    agent.setDefeatCause(null);
                    agent.setEliminated(false);
                    agent.setDelayedToken(false);
                    agent.getRetainedAssets().clear();
                    agent.getRetainedSpells().clear();
                    agent.getRetainedClues().clear();
                    agent.getRetainedTickets().clear();
                    agent.getArtifacts().clear();
                    agent.getFlippedSpellIds().clear();
                    agent.resetRoundActionTracking();
                }
            }
        }
        state.clearBoardMonsters();
        if (state.getInvestigators() == null) {
            state.setInvestigators(new ArrayList<>());
        } else {
            state.getInvestigators().clear();
        }
        this.currentAgentIndex = leadInvestigatorIndex();
        GamePlayer initialLead = leadInvestigator();
        state.setLeadAgentId(initialLead != null ? initialLead.getId() : null);
        this.currentTurnActionsTaken = 0;
        this.currentTurnUsedActions.clear();
        this.roundPart = RoundPart.ACTIONS;
        this.encounterStepIndex = 0;
        state.setRoundNumber(1);
        state.setCurrentPhase("ACTIONS");
        state.appendLog("Партия начата. Ведущий сыщик: " + (initialLead != null ? formatInvestigatorActorName(initialLead) : "?") + ".");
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
        deferredMythosChoiceAfterReckoning = null;
        deferredMythosContinuationAfterReckoning = null;
        pendingMythosPreChoiceSummaryRu = null;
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
                monsterService != null ? monsterService.getNormalMonsters() : Collections.emptyList(),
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
        // Azathoth setup (azathoth1.png): «Положите 1 жетон Древних на зелёное деление круга знамений.»
        if (isAzathoth()) {
            state.setElderTokensOnGreenOmenSpace(Math.max(1, state.getElderTokensOnGreenOmenSpace()));
        }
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

        if (!InvestigatorLifecycleService.hasAnyActiveInvestigator(agents)) {
            checkAllInvestigatorsDefeated();
            if (!inProgress()) {
                return EhDecision.gameOver();
            }
            if (roundPart != RoundPart.MYTHOS) {
                beginMythosPhaseFromDefeatedTable("Все сыщики побеждены; переходим к фазе Мифа для замены сыщика.");
            }
        }

        if (agents.isEmpty()) {
            return EhDecision.autoProgress(1000);
        }

        if (roundPart == RoundPart.MYTHOS) {
            if (!pendingReplacementAgentIds.isEmpty()) {
                return buildReplacementInvestigatorDecision();
            }
            if (pendingLeadTokenChoice != null) {
                return buildPassLeadTokenDecision();
            }
            GamePlayer chooser = pendingMythosChoice != null
                    ? findAgentById(pendingMythosChoice.agentId())
                    : leadInvestigator();
            if (chooser == null) {
                preparePostMythosPhaseTransitions();
                if (!inProgress()) {
                    return EhDecision.gameOver();
                }
                if (!pendingReplacementAgentIds.isEmpty()) {
                    return buildReplacementInvestigatorDecision();
                }
                if (pendingLeadTokenChoice != null) {
                    return buildPassLeadTokenDecision();
                }
                startNextRoundAfterMythos();
                return EhDecision.autoProgress(1000);
            }
            if (pendingMythosChoice == null && activeConditionReckoningChoice == null) {
                preparePostMythosPhaseTransitions();
                if (!inProgress()) {
                    return EhDecision.gameOver();
                }
                if (!pendingReplacementAgentIds.isEmpty()) {
                    return buildReplacementInvestigatorDecision();
                }
                if (pendingLeadTokenChoice != null) {
                    return buildPassLeadTokenDecision();
                }
                startNextRoundAfterMythos();
                return EhDecision.autoProgress(NEXT_CYCLE_DELAY_MS);
            }
            return buildMythosPhaseDecision(chooser);
        }

        if (roundPart == RoundPart.ACTIONS && pendingMoveAgentId != null) {
            GamePlayer moving = findAgentById(pendingMoveAgentId);
            if (moving == null || !isAgentActiveForTurn(moving)) {
                pendingMoveAgentId = null;
                pendingMoveLegs = 0;
            } else {
                boolean requiresTicket = pendingMoveLegs > 0;
                List<String> options = buildMoveDestinationOptions(moving, requiresTicket);
                List<Map<String, Object>> moveLabels = buildMoveOptionLabelsRu(moving, requiresTicket);
                List<String> unreachableLabels = buildUnreachableMoveLabelsRu(moving, requiresTicket);
                Map<String, Object> ctx = new HashMap<>();
                ctx.put("phase", "move_destination");
                ctx.put("locationId", moving.getLocation());
                ctx.put("currentLocationName", resolveLocationDisplayNameRu(moving.getLocation()));
                ctx.put("currentLocationFromRu", formatLocationFromRu(moving.getLocation()));
                ctx.put("moveLeg", pendingMoveLegs + 1);
                ctx.put("requiresTicket", requiresTicket);
                ctx.put("moveOptionLabels", moveLabels);
                ctx.put("unreachableMoveLabels", unreachableLabels);
                putInvestigatorConsoleSnapshot(moving, ctx);
                String promptText;
                if (!requiresTicket) {
                    promptText = "Перемещение " + formatLocationFromRu(moving.getLocation())
                            + " (1-й переход бесплатно): выберите соседнюю локацию или CANCEL.";
                } else {
                    String ticketsRu = formatTicketsListRu(moving.getTickets());
                    promptText = "Вы " + formatLocationPrepositionalRu(moving.getLocation())
                            + " (ваши билеты: " + ticketsRu + "): выберите следующую доступную остановку или CANCEL для завершения движения.";
                    if (!unreachableLabels.isEmpty()) {
                        promptText += " Недоступно с текущими билетами: " + String.join(", ", unreachableLabels) + ".";
                    }
                }
                state.setActiveAgentId(moving.getId());
                state.setLastPrompt(promptText);
                return EhDecision.waitForInput(
                        moving.getId(),
                        new Interraction(
                                "interaction.move.title",
                                promptText,
                                options,
                                ctx),
                        NEXT_CYCLE_DELAY_MS);
            }
        }

        if (roundPart == RoundPart.ENCOUNTERS) {
            return buildContactPhaseDecision(encounterActivePlayer());
        }

        GamePlayer current = getCurrentActionPlayer();
        if (!isAgentActiveForTurn(current)) {
            if (!InvestigatorLifecycleService.hasAnyActiveInvestigator(agents)) {
                checkAllInvestigatorsDefeated();
                if (!inProgress()) {
                    return EhDecision.gameOver();
                }
                if (!pendingReplacementAgentIds.isEmpty()) {
                    roundPart = RoundPart.MYTHOS;
                    state.setCurrentPhase("MYTHOS");
                    return buildReplacementInvestigatorDecision();
                }
                if (pendingLeadTokenChoice != null) {
                    roundPart = RoundPart.MYTHOS;
                    state.setCurrentPhase("MYTHOS");
                    return buildPassLeadTokenDecision();
                }
                if (roundPart == RoundPart.MYTHOS && (pendingMythosChoice != null || activeConditionReckoningChoice != null)) {
                    GamePlayer chooser = pendingMythosChoice != null
                            ? findAgentById(pendingMythosChoice.agentId())
                            : leadInvestigator();
                    if (chooser != null) {
                        return buildMythosPhaseDecision(chooser);
                    }
                }
                if (roundPart != RoundPart.MYTHOS) {
                    beginMythosPhaseFromDefeatedTable("Все сыщики побеждены; переходим к фазе Мифа для замены сыщика.");
                    if (!inProgress()) {
                        return EhDecision.gameOver();
                    }
                    if (!pendingReplacementAgentIds.isEmpty()) {
                        return buildReplacementInvestigatorDecision();
                    }
                    if (pendingLeadTokenChoice != null) {
                        return buildPassLeadTokenDecision();
                    }
                    if (roundPart == RoundPart.MYTHOS && (pendingMythosChoice != null || activeConditionReckoningChoice != null)) {
                        GamePlayer chooser = pendingMythosChoice != null
                                ? findAgentById(pendingMythosChoice.agentId())
                                : leadInvestigator();
                        if (chooser != null) {
                            return buildMythosPhaseDecision(chooser);
                        }
                    }
                    if (InvestigatorLifecycleService.hasAnyActiveInvestigator(agents)) {
                        current = getCurrentActionPlayer();
                    } else {
                        return EhDecision.autoProgress(NEXT_CYCLE_DELAY_MS);
                    }
                } else {
                    return EhDecision.autoProgress(NEXT_CYCLE_DELAY_MS);
                }
            } else {
                advanceToNextActionInvestigator();
                if (!inProgress()) {
                    return EhDecision.gameOver();
                }
                if (roundPart == RoundPart.ENCOUNTERS) {
                    return buildContactPhaseDecision(encounterActivePlayer());
                }
                if (roundPart == RoundPart.MYTHOS) {
                    if (!pendingReplacementAgentIds.isEmpty()) {
                        return buildReplacementInvestigatorDecision();
                    }
                    if (pendingLeadTokenChoice != null) {
                        return buildPassLeadTokenDecision();
                    }
                    GamePlayer chooser = pendingMythosChoice != null
                            ? findAgentById(pendingMythosChoice.agentId())
                            : leadInvestigator();
                    if (chooser != null && (pendingMythosChoice != null || activeConditionReckoningChoice != null)) {
                        return buildMythosPhaseDecision(chooser);
                    }
                    return EhDecision.autoProgress(NEXT_CYCLE_DELAY_MS);
                }
                current = getCurrentActionPlayer();
            }
        }
        if (current.isDelayedToken()) {
            current.setDelayedToken(false);
            String who = current.getNickname() != null && !current.getNickname().isBlank() ? current.getNickname() : current.getId();
            String msg = "Сыщик " + who + " поднимается (больше не задержан) и пропускает фазу действий.";
            state.setLastPrompt(msg);
            state.appendLog(msg);
            currentTurnActionsTaken = ACTIONS_PER_TURN;
            completeAction(current, "STAND_UP", msg);
            if (!inProgress()) {
                return EhDecision.gameOver();
            }
            if (roundPart == RoundPart.ENCOUNTERS) {
                return buildContactPhaseDecision(encounterActivePlayer());
            }
            current = getCurrentActionPlayer();
        }

        if (pendingPrepareTravel != null && pendingPrepareTravel.agentId.equals(current.getId())) {
            return buildPrepareTravelChoiceDecision(current);
        }
        if (pendingAcquireAsset != null && pendingAcquireAsset.agentId.equals(current.getId())) {
            return buildAcquireAssetDecision(current);
        }
        if (pendingTrade != null && pendingTrade.agentId.equals(current.getId())) {
            return buildTradeDecision(current);
        }
        if (pendingConditionAction != null && pendingConditionAction.agentId.equals(current.getId())) {
            return buildConditionActionDecision(current);
        }
        if (pendingPuzzleBoxRest != null && pendingPuzzleBoxRest.agentId().equals(current.getId())) {
            return buildPuzzleBoxRestDecision(current);
        }
        if (pendingPuzzleBoxReroll != null && pendingPuzzleBoxReroll.agentId.equals(current.getId())) {
            return buildPuzzleBoxRerollDecision(current);
        }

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
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }
        pendingEventNotes.clear();
        GamePlayer agent = findAgentById(agentId);
        if (agent == null) {
            logger.warn("Cannot apply action for unknown agent {}", agentId);
            state.setLastSelectedAction("INVALID_AGENT");
            return;
        }

        if (action == null || action.isBlank()) {
            state.setLastSelectedAction("TIMEOUT");
            logger.warn("Agent {} action timeout", agent.getId());
            if (roundPart == RoundPart.MYTHOS) {
                if (!pendingReplacementAgentIds.isEmpty()
                        && pendingReplacementAgentIds.peek().equals(agent.getId())) {
                    autoReplaceNextDefeatedInvestigator();
                    return;
                }
                if (pendingLeadTokenChoice != null
                        && pendingLeadTokenChoice.leadAgentId().equals(agent.getId())) {
                    autoPassLeadToken();
                    return;
                }
                if (pendingMythosChoice != null
                        && pendingMythosChoice.agentId().equals(agent.getId())) {
                    autoApplyPendingMythosChoice(agent);
                    completeMythosPhaseAfterChoice();
                    return;
                }
            }
            if (pendingMoveAgentId != null && pendingMoveAgentId.equals(agent.getId())) {
                pendingMoveAgentId = null;
                pendingMoveLegs = 0;
                state.setLastPrompt("interaction.move.timeout");
            } else if (pendingPrepareTravel != null && pendingPrepareTravel.agentId.equals(agent.getId())) {
                autoCompletePrepareTravel(agent);
            } else if (pendingAcquireAsset != null && pendingAcquireAsset.agentId.equals(agent.getId())) {
                finishAcquireAssetAction(agent);
            } else if (pendingTrade != null && pendingTrade.agentId.equals(agent.getId())) {
                pendingTrade = null;
                completeAction(agent, ACTION_TRADE, "Trade timed out.");
            } else if (pendingConditionAction != null && pendingConditionAction.agentId().equals(agent.getId())) {
                pendingConditionAction = null;
                completeAction(agent, ACTION_SPECIAL, "Condition action timed out.");
            } else if (pendingPuzzleBoxRest != null && pendingPuzzleBoxRest.agentId().equals(agent.getId())) {
                completePuzzleBoxRestChoice(agent, PUZZLE_BOX_SKIP, true);
            } else if (pendingPuzzleBoxReroll != null && pendingPuzzleBoxReroll.agentId.equals(agent.getId())) {
                resolvePendingPuzzleBoxReroll(agent, PUZZLE_BOX_ACCEPT_FAIL, true);
            } else if (roundPart == RoundPart.ENCOUNTERS) {
                GamePlayer expected = encounterActivePlayer();
                if (expected != null && expected.getId().equals(agent.getId())) {
                    if (pendingContactSkillReroll != null && pendingContactSkillReroll.agentId.equals(agent.getId())) {
                        resolvePendingContactSkillRerollTimeout(agent);
                        return;
                    } else if (pendingCombatState != null && pendingCombatState.getAgentId().equals(agent.getId())) {
                        autoResolvePendingCombatTimeout(agent);
                        return;
                    } else if (pendingClairvoyanceLocationChoice != null
                            && pendingClairvoyanceLocationChoice.agentId().equals(agent.getId())) {
                        autoApplyPendingClairvoyanceLocation(agent);
                        if (state.getStatus() == EhStatus.FINISHED || hasPendingContactChoiceFor(agent)) {
                            return;
                        }
                        advanceEncounterQueue();
                        return;
                    } else if (pendingSearchOffer != null && pendingSearchOffer.agentId().equals(agent.getId())) {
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
                    } else if (pendingMysterySpendClueOffer != null
                            && pendingMysterySpendClueOffer.agentId().equals(agent.getId())) {
                        PendingMysterySpendClueOffer offer = pendingMysterySpendClueOffer;
                        pendingMysterySpendClueOffer = null;
                        String msg = "Контакт тайны «" + offer.mysteryTitleRu() + "» (таймаут): улики не потрачены, жетон Древних остался на поле.";
                        state.setLastPrompt(msg);
                        state.setLastOutcome(msg);
                        state.appendLog(msg);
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
            if (expected == null || !expected.getId().equals(agentId)) {
                logger.warn("Ignoring encounter answer from non-active agent: agentId={} expected={} activeAgentId={} action={} lastPrompt={} stepIdx={} leadIdx={} agents={}",
                        agentId,
                        expected != null ? expected.getId() : "null",
                        state.getActiveAgentId(),
                        action,
                        state.getLastPrompt(),
                        encounterStepIndex,
                        leadInvestigatorIndex(),
                        agents != null ? agents.size() : 0);
                return;
            }
            handleContactPhaseChoice(agent, action.trim());
            return;
        }

        if (roundPart == RoundPart.MYTHOS) {
            if (!pendingReplacementAgentIds.isEmpty()) {
                if (!pendingReplacementAgentIds.peek().equals(agentId)) {
                    logger.warn("Ignoring replacement answer from non-pending agent");
                    return;
                }
                handleReplacementInvestigatorChoice(agent, action.trim());
                return;
            }
            if (pendingLeadTokenChoice != null) {
                if (!pendingLeadTokenChoice.leadAgentId().equals(agentId)) {
                    logger.warn("Ignoring lead token answer from non-lead agent");
                    return;
                }
                handleLeadTokenChoice(agent, action.trim());
                return;
            }
            if (pendingMythosChoice == null || !pendingMythosChoice.agentId().equals(agentId)) {
                logger.warn("Ignoring mythos answer from non-choosing agent");
                return;
            }
            handleMythosPhaseChoice(agent, action.trim());
            return;
        }

        if (agent.isDefeated() || agent.isEliminated()) {
            if (!InvestigatorLifecycleService.hasAnyActiveInvestigator(agents)) {
                checkAllInvestigatorsDefeated();
                if (inProgress() && roundPart != RoundPart.MYTHOS) {
                    beginMythosPhaseFromDefeatedTable("Все сыщики побеждены; переходим к фазе Мифа для замены сыщика.");
                }
            } else if (roundPart == RoundPart.ACTIONS) {
                advanceToNextActionInvestigator();
            }
            return;
        }

        if (pendingPrepareTravel != null && pendingPrepareTravel.agentId.equals(agentId)) {
            handlePrepareTravelChoice(agent, action.trim());
            return;
        }
        if (pendingAcquireAsset != null && pendingAcquireAsset.agentId.equals(agentId)) {
            handleAcquireAssetChoice(agent, action.trim());
            return;
        }
        if (pendingTrade != null && pendingTrade.agentId.equals(agentId)) {
            handleTradeChoice(agent, action.trim());
            return;
        }
        if (roundPart == RoundPart.ACTIONS && pendingPuzzleBoxRest != null && pendingPuzzleBoxRest.agentId().equals(agentId)) {
            handlePuzzleBoxRestChoice(agent, action.trim());
            return;
        }
        if (roundPart == RoundPart.ACTIONS && pendingPuzzleBoxReroll != null && pendingPuzzleBoxReroll.agentId.equals(agentId)) {
            handlePuzzleBoxRerollChoice(agent, action.trim());
            return;
        }
        String trimmedAction = action.trim();
        if (trimmedAction.regionMatches(true, 0, CAST_CONTACT_SPELL_PREFIX, 0, CAST_CONTACT_SPELL_PREFIX.length())) {
            if (roundPart == RoundPart.ENCOUNTERS) {
                handleContactPhaseChoice(agent, trimmedAction);
            } else {
                state.setLastPrompt("Заклинание фазы контактов можно разыграть только в фазе контактов.");
                state.setLastSelectedAction("INVALID");
            }
            return;
        }
        if (trimmedAction.regionMatches(true, 0, CAST_SPELL_PREFIX, 0, CAST_SPELL_PREFIX.length())) {
            String spellId = trimmedAction.substring(CAST_SPELL_PREFIX.length()).trim();
            if (roundPart == RoundPart.ENCOUNTERS) {
                handleContactPhaseChoice(agent, CAST_CONTACT_SPELL_PREFIX + spellId);
            } else {
                castActionPhaseSpell(agent, spellId);
            }
            return;
        }
        if (trimmedAction.regionMatches(true, 0, COMPONENT_ACTION_PREFIX, 0, COMPONENT_ACTION_PREFIX.length())) {
            String cardId = trimmedAction.substring(COMPONENT_ACTION_PREFIX.length()).trim();
            activateComponentActionCard(agent, cardId);
            return;
        }
        if (roundPart == RoundPart.ACTIONS && pendingConditionAction != null && pendingConditionAction.agentId().equals(agentId)) {
            handleConditionActionChoice(agent, action.trim());
            return;
        }

        if (roundPart == RoundPart.ACTIONS && pendingMoveAgentId != null) {
            if (!agentId.equals(pendingMoveAgentId)) {
                logger.warn("Ignoring action from non-moving agent");
                return;
            }
            if (CANCEL.equalsIgnoreCase(action.trim())) {
                if (pendingMoveLegs > 0) {
                    pendingMoveAgentId = null;
                    pendingMoveLegs = 0;
                    String movedName = formatInvestigatorActorName(agent);
                    emitActionCompleted(agent, ACTION_MOVE);
                    String doneMsg = movedName + " завершил перемещение (локация: "
                            + resolveLocationDisplayNameRu(agent.getLocation()) + ").";
                    completeAction(agent, ACTION_MOVE, doneMsg);
                } else {
                    pendingMoveAgentId = null;
                    pendingMoveLegs = 0;
                    state.setLastPrompt("Перемещение отменено.");
                    state.setLastOutcome("Перемещение отменено.");
                    state.setLastSelectedAction("CANCEL");
                }
                return;
            }
            if (!isValidMoveDestination(agent, action.trim())) {
                String msg = "Нельзя переместиться в эту локацию. Выберите соседнюю локацию или CANCEL.";
                state.setLastPrompt(msg);
                state.setLastOutcome(msg);
                state.setLastSelectedAction("INVALID");
                return;
            }
            String nextId = locationService.resolveBoardLocationId(action.trim());
            if (nextId == null) {
                String msg = "Неизвестная локация назначения.";
                state.setLastPrompt(msg);
                state.setLastOutcome(msg);
                state.setLastSelectedAction("INVALID");
                return;
            }
            String from = agent.getLocation();
            boolean requiresTicket = pendingMoveLegs > 0;
            if (!canTraverseMoveLeg(agent, from, nextId, requiresTicket)) {
                String msg = buildCannotTraverseMessageRu(agent, from, nextId);
                state.setLastPrompt(msg);
                state.setLastOutcome(msg);
                state.setLastSelectedAction("INVALID");
                return;
            }
            String spentNote = consumeTicketForMoveLegIfNeeded(agent, from, nextId, requiresTicket);
            if (pendingMoveLegs == 0) {
                emitActionStarted(agent, ACTION_MOVE);
            }
            agent.setLocation(nextId);
            StringBuilder entryNotes = new StringBuilder();
            onInvestigatorEnteredLocation(agent, nextId, entryNotes);
            pendingMoveLegs++;
            String name = formatInvestigatorActorName(agent);
            if (state.getStatus() == EhStatus.FINISHED || agent.isDefeated()) {
                pendingMoveAgentId = null;
                pendingMoveLegs = 0;
                if (state.getStatus() != EhStatus.FINISHED) {
                    advanceToNextActionInvestigator();
                }
                return;
            }
            if (canContinueTravelByTicket(agent, nextId)) {
                String contMsg = name + " переместился " + formatLocationAccusativeRu(nextId) + "." + spentNote + entryNotes
                        + " Выберите следующую остановку или CANCEL, чтобы завершить движение.";
                state.setLastPrompt(contMsg);
                state.setLastOutcome(contMsg);
                state.appendLog(contMsg);
                state.setLastSelectedAction("MOVE:" + nextId);
                return;
            }
            pendingMoveAgentId = null;
            pendingMoveLegs = 0;
            emitActionCompleted(agent, ACTION_MOVE);
            completeAction(agent, ACTION_MOVE,
                    name + " переместился " + formatLocationAccusativeRu(nextId) + "." + spentNote + entryNotes);
            return;
        }

        if (roundPart == RoundPart.ACTIONS
                && pendingMoveAgentId == null
                && pendingPrepareTravel == null
                && pendingAcquireAsset == null
                && pendingTrade == null
                && pendingConditionAction == null
                && pendingPuzzleBoxRest == null
                && pendingPuzzleBoxReroll == null) {
            String upperAction = trimmedAction.toUpperCase(Locale.ROOT);
            if (SKIP_ACTIONS.equalsIgnoreCase(trimmedAction)
                    || "END_TURN".equals(upperAction)
                    || "SKIP_TURN".equals(upperAction)
                    || "PASS_ACTIONS".equals(upperAction)
                    || CANCEL.equalsIgnoreCase(trimmedAction)) {
                if (getCurrentActionPlayer() != null && getCurrentActionPlayer().getId().equals(agentId)) {
                    skipRemainingActionsInActionPhase(agent);
                }
                return;
            }
        }
        if (ACTION_MOVE.equals(action.trim())) {
            if (currentTurnActionsTaken >= ACTIONS_PER_TURN) {
                state.setLastPrompt("Нет оставшихся действий в этом ходу.");
                state.setLastSelectedAction("NO_ACTIONS_LEFT");
                return;
            }
            if (currentTurnUsedActions.contains(ACTION_MOVE)) {
                state.setLastPrompt("Перемещение уже использовано в этом ходу.");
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
            state.setLastPrompt("Перемещение " + formatLocationFromRu(agent.getLocation())
                    + " (1-й переход бесплатно): выберите соседнюю локацию или CANCEL.");
            return;
        }
        if (ACTION_SPECIAL.equals(action.trim())) {
            if (!getCurrentActionPlayer().getId().equals(agentId)) {
                logger.warn("SPECIAL_ACTION from agent other than current turn");
                return;
            }
            if (currentTurnUsedActions.contains(ACTION_SPECIAL)) {
                state.setLastPrompt("Special action already used this turn.");
                state.setLastSelectedAction("DUPLICATE_ACTION");
                return;
            }
            if (currentTurnActionsTaken >= ACTIONS_PER_TURN) {
                state.setLastPrompt("No actions remaining this turn.");
                state.setLastSelectedAction("NO_ACTIONS_LEFT");
                return;
            }
            if (!executeSpecialAction(agent)) {
                return;
            }
            if (pendingConditionAction != null) {
                // Wait for player to pick which condition action to execute.
                state.setLastSelectedAction(ACTION_SPECIAL);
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
        if (pendingPrepareTravel != null || pendingAcquireAsset != null || pendingTrade != null
                || pendingPuzzleBoxRest != null || pendingPuzzleBoxReroll != null) {
            state.setLastSelectedAction(action);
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
            combatResolver.resolveActionStarted(resolveInvestigatorKey(agent), action, state, agents);
        } catch (RuntimeException e) {
            logger.warn("ability runtime emit action.started failed: {}", e.toString());
        }
    }

    private void emitActionCompleted(GamePlayer agent, String action) {
        if (combatResolver == null) {
            return;
        }
        try {
            combatResolver.resolveActionCompleted(resolveInvestigatorKey(agent), action, state, agents);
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
        String invNameRu = resolveLocalizedStaticName(agent.getInvestigatorId(), agent.getInvestigatorName());
        snap.put("investigatorName", invNameRu);
        snap.put("location", agent.getLocation());
        snap.put("locationName", resolveLocationDisplayNameRu(agent.getLocation()));
        snap.put("currentHealth", agent.getCurrentHealth());
        snap.put("maxHealth", agent.getMaxHealth());
        snap.put("currentSanity", agent.getCurrentSanity());
        snap.put("maxSanity", agent.getMaxSanity());
        boolean agentDefeated = agent.isDefeated();
        List<String> heldAssetsAll = !agentDefeated && agent.getAssets() != null ? List.copyOf(agent.getAssets()) : List.of();
        List<String> heldArtifacts = new ArrayList<>();
        if (!agentDefeated && agent.getArtifacts() != null) {
            for (String a : agent.getArtifacts()) {
                if (a != null && !a.isBlank() && !heldArtifacts.contains(a.trim())) {
                    heldArtifacts.add(a.trim());
                }
            }
        }
        List<String> regularAssets = new ArrayList<>();
        for (String a : heldAssetsAll) {
            if (a == null || a.isBlank()) {
                continue;
            }
            String trimmed = a.trim();
            if (trimmed.toLowerCase(Locale.ROOT).startsWith("artifact")) {
                if (!heldArtifacts.contains(trimmed)) {
                    heldArtifacts.add(trimmed);
                }
            } else {
                regularAssets.add(trimmed);
            }
        }
        List<String> assetNames = regularAssets.stream().map(this::resolveAssetDisplayNameRu).toList();
        List<String> retainedAssets = agent.getRetainedAssets() != null ? List.copyOf(agent.getRetainedAssets()) : List.of();
        List<String> retainedAssetNames = retainedAssets.stream().map(this::resolveAssetDisplayNameRu).toList();
        List<String> artifacts = List.copyOf(heldArtifacts);
        List<String> artifactNames = artifacts.stream().map(this::resolveArtifactDisplayNameRu).toList();
        List<String> spells = agent.getSpells() != null ? List.copyOf(agent.getSpells()) : List.of();
        List<String> spellNames = spells.stream()
                .map(id -> resolveSpellDisplayNameRu(id)
                        + (agent.getFlippedSpellIds() != null && agent.getFlippedSpellIds().contains(id) ? " [перевёрнуто]" : ""))
                .toList();
        List<String> clues = agent.getClues() != null ? List.copyOf(agent.getClues()) : List.of();
        List<String> conditions = agent.getConditionIds() != null ? List.copyOf(agent.getConditionIds()) : List.of();
        List<String> conditionNames = conditions.stream().map(this::resolveConditionDisplayNameRu).toList();
        List<String> tickets = agent.getTickets() != null ? List.copyOf(agent.getTickets()) : List.of();
        snap.put("assets", regularAssets);
        snap.put("assetNames", assetNames);
        snap.put("retainedAssets", retainedAssets);
        snap.put("retainedAssetNames", retainedAssetNames);
        snap.put("artifacts", artifacts);
        snap.put("artifactNames", artifactNames);
        snap.put("spells", spells);
        snap.put("spellNames", spellNames);
        snap.put("clues", clues);
        snap.put("conditions", conditions);
        snap.put("conditionNames", conditionNames);
        snap.put("tickets", tickets);
        snap.put("focusTokens", agent.getFocusTokens());
        snap.put("delayedToken", agent.isDelayedToken());
        snap.put("defeated", agent.isDefeated());
        ensureSkillBasesSyncedForAgent(agent);
        snap.put("lore", resolveSkillDiceFor(agent, "lore"));
        snap.put("influence", resolveSkillDiceFor(agent, "influence"));
        snap.put("observation", resolveSkillDiceFor(agent, "observation"));
        snap.put("strength", resolveSkillDiceFor(agent, "strength"));
        snap.put("will", resolveSkillDiceFor(agent, "will"));
        ctx.put(Interraction.CTX_INVESTIGATOR_CONSOLE, snap);
        putBoardConsoleState(ctx);
    }

    private void putBoardConsoleState(Map<String, Object> ctx) {
        if (ctx == null || state == null) {
            return;
        }
        ctx.put("roundNumber", state.getRoundNumber());
        ctx.put("currentPhase", state.getCurrentPhase());
        ctx.put("leadAgentId", state.getLeadAgentId());
        String ancientId = state.getAncientOneId();
        ctx.put("ancientOneId", ancientId);
        ctx.put("ancientOneName", MysteryRuleEvaluator.ancientOneTitleRu(ancientId));
        ctx.put("doom", state.getDoom());
        ctx.put("maxDoom", state.getMaxDoom());
        ctx.put("currentOmen", state.getCurrentOmen());
        ctx.put("currentOmenRu", MysteryRuleEvaluator.omenSymbolRu(state.getCurrentOmen()));
        ctx.put("ancientOneAwakened", state.isAncientOneAwakened());
        ctx.put("awakenedCountdown", state.getAwakenedCountdown());
        ctx.put("elderTokensOnGreenOmenSpace", state.getElderTokensOnGreenOmenSpace());
        ctx.put("elderTokensOnAncientOneSheet", state.getElderTokensOnAncientOneSheet());
        ctx.put("sanityTokensOnAncientOneSheet", state.getSanityTokensOnAncientOneSheet());
        ctx.put("gateTokensOnAncientOneSheet", state.getGateTokensOnAncientOneSheet());
        List<String> boardElderLocsRu = new ArrayList<>();
        for (String locId : state.getElderTokensOnBoardLocations()) {
            if (locId != null && !locId.isBlank()) {
                boardElderLocsRu.add(resolveLocationDisplayNameRu(locId));
            }
        }
        ctx.put("elderTokensOnBoardLocationsRu", boardElderLocsRu);
        ctx.put("awakenedAncientOneSummaryRu", buildAncientOneSheetStatusRu());
        ctx.put("activeRumorSummariesRu", buildActiveRumorSummariesRu());
        ctx.put("gatesCloseForbidden", state.isMythosGatesCloseForbidden());
        ctx.put("gameResult", state.getGameResult());
        ctx.put("gameEndReasonRu", state.getGameEndReasonRu());
        ctx.put("mysteriesSolved", state.getMysteriesSolved());
        ctx.put("mysteriesToWin", state.getMysteriesToWin());
        ctx.put("finalMysteryProgress", state.getFinalMysteryProgress());
        ctx.put("finalMysteryGoal", state.getFinalMysteryGoal());
        ctx.put("currentExpeditionLocation", state.getCurrentExpeditionLocation());
        ctx.put("currentExpeditionLocationName", resolveLocationDisplayNameRu(state.getCurrentExpeditionLocation()));

        String mystId = state.getActiveMysteryId();
        ctx.put("activeMysteryId", mystId);
        ctx.put("activeMysteryTitle", MysteryRuleEvaluator.mysteryTitleRu(mystId));
        ctx.put("activeMysteryProgress", state.getActiveMysteryProgress());
        ctx.put("activeMysteryGoal", state.getActiveMysteryGoal());
        ctx.put("activeMysteryObjectiveRu", activeMysteryObjectiveRu());
        ctx.put("mysteryTokenLocations", mysteryTokenLocationLabelsRu());

        List<String> gateLabels = new ArrayList<>();
        if (state.getVisiblePortals() != null) {
            for (Portal p : state.getVisiblePortals()) {
                if (p != null && p.getCityId() != null && !p.getCityId().isBlank()) {
                    gateLabels.add(resolveLocationDisplayNameRu(p.getCityId())
                            + " [" + MysteryRuleEvaluator.omenSymbolRu(resolvePortalOmen(p)) + "]");
                }
            }
        }
        ctx.put("visibleGateLabels", gateLabels);

        List<String> monsterLabels = new ArrayList<>();
        if (state.getBoardMonsters() != null) {
            for (BoardMonster bm : state.getBoardMonsters()) {
                if (bm != null && !bm.isDefeated()) {
                    monsterLabels.add(resolveMonsterDisplayName(bm.getDefinitionId())
                            + " — " + formatLocationPrepositionalRu(bm.getLocationId())
                            + " (стойкость " + bm.getRemainingToughness() + ")");
                }
            }
        }
        ctx.put("boardMonsterLabels", monsterLabels);

        List<String> visibleClueLabels = new ArrayList<>();
        if (state.getVisibleClues() != null) {
            for (Clue c : state.getVisibleClues()) {
                if (c != null && c.getCityId() != null && !c.getCityId().isBlank()) {
                    String locName = resolveLocationDisplayNameRu(c.getCityId());
                    visibleClueLabels.add(locName);
                }
            }
        }
        ctx.put("visibleClueLabels", visibleClueLabels);
        ctx.put("visibleClueLocations", visibleClueLocations());
        ctx.put("lastOutcome", state.getLastOutcome());
        List<String> recentLog = state.getGameLog();
        if (recentLog != null && !recentLog.isEmpty()) {
            int from = Math.max(0, recentLog.size() - 20);
            ctx.put("recentLog", new ArrayList<>(recentLog.subList(from, recentLog.size())));
            ctx.put("recentLogTotalSize", recentLog.size());
        } else {
            ctx.put("recentLog", List.of());
            ctx.put("recentLogTotalSize", 0);
        }
    }

    private List<ActionOption> buildActionOptionObjects(GamePlayer current) {
        int adjacentCount = adjacentLocationIdsFrom(current.getLocation()).size();
        boolean hasSpecial = getManualSpecialRuleForAgent(current) != null;
        boolean specialUsed = wasSpecialUsedThisRound(resolveInvestigatorKey(current));
        boolean canRestByMonsters = !hasMonstersAtLocation(current.getLocation());
        boolean canRestByMythos = !state.isMythosRestForbidden();
        boolean isCity = isCityLocation(current.getLocation());
        boolean canPrepare = isCity && canPrepareTravelAt(current);
        boolean canAcquireByLoc = isCity && canAcquireAssetAt(current);
        boolean canTradeHere = !coLocatedTradePartners(current).isEmpty();
        boolean hasCondAction = !listActionableConditions(current).isEmpty();
        int remaining = ACTIONS_PER_TURN - currentTurnActionsTaken;
        if (actionAvailabilityService == null) {
            return buildActionOptionsFallback(current);
        }
        List<ActionOption> options = actionAvailabilityService.buildOptions(
                current,
                adjacentCount,
                hasSpecial,
                specialUsed,
                canRestByMonsters,
                canRestByMythos,
                canPrepare,
                canAcquireByLoc,
                canTradeHere,
                hasCondAction,
                state.isMythosReserveForbidden(),
                remaining,
                new ArrayList<>(currentTurnUsedActions));
        return localizeActionOptionsRu(options, current);
    }

    private List<ActionOption> localizeActionOptionsRu(List<ActionOption> raw, GamePlayer current) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        boolean isCity = current != null && isCityLocation(current.getLocation());
        boolean maxTickets = current != null && current.getTickets() != null && current.getTickets().size() >= 2;
        boolean monstersHere = current != null && hasMonstersAtLocation(current.getLocation());
        int remActions = Math.max(0, ACTIONS_PER_TURN - currentTurnActionsTaken);
        List<ActionOption> out = new ArrayList<>(raw.size());
        for (ActionOption opt : raw) {
            if (opt == null) {
                continue;
            }
            String id = opt.getId();
            String label = switch (id != null ? id : "") {
                case ACTION_MOVE -> "Перемещение";
                case "REST" -> buildRestActionLabelRu(current);
                case ActionAvailabilityService.ACTION_TRADE -> "Обмен";
                case "PREPARE_FOR_TRAVEL" -> "Подготовка к путешествию (получить билет)";
                case "ACQUIRE_ASSET" -> "Приобретение активов";
                case ACTION_SPECIAL -> "Особое действие";
                case SKIP_ACTIONS -> remActions >= 2
                        ? "Пропустить все действия в этом ходу (перейти дальше)"
                        : "Пропустить оставшееся действие (перейти дальше)";
                default -> opt.getLabel();
            };
            if (opt.isEnabled()) {
                out.add(ActionOption.enabled(id, label));
            } else {
                String reasonRu;
                if ("PREPARE_FOR_TRAVEL".equals(id)) {
                    if (!isCity) {
                        reasonRu = "Доступно только в городе";
                    } else if (maxTickets) {
                        reasonRu = "Уже максимальное количество билетов (2)";
                    } else {
                        reasonRu = "В этом городе нет доступных билетов";
                    }
                } else if ("ACQUIRE_ASSET".equals(id)) {
                    if (!isCity) {
                        reasonRu = "Доступно только в городе";
                    } else if (state.isMythosReserveForbidden()) {
                        reasonRu = "Приобретение активов запрещено картой Мифа";
                    } else if (monstersHere) {
                        reasonRu = "Нельзя приобретать активы, пока в локации есть монстры";
                    } else if (state.getReserveAssetIds().isEmpty()) {
                        reasonRu = "Резерв активов пуст";
                    } else {
                        reasonRu = localizeActionReasonRu(opt.getReasonIfDisabled());
                    }
                } else {
                    reasonRu = localizeActionReasonRu(opt.getReasonIfDisabled());
                }
                out.add(ActionOption.disabled(id, label, reasonRu));
            }
        }
        return out;
    }

    private static String localizeActionReasonRu(String reason) {
        if (reason == null || reason.isBlank()) {
            return "Недоступно";
        }
        String r = reason.trim().toLowerCase(Locale.ROOT);
        if (r.contains("no actions remaining")) return "Нет оставшихся действий в этом ходу";
        if (r.contains("already used this turn")) return "Действие уже использовано в этом ходу";
        if (r.contains("no connected destinations")) return "Нет связанных соседних локаций";
        if (r.contains("monsters")) return "Нельзя выполнять, пока в локации есть монстры";
        if (r.contains("rest is forbidden")) return "Отдых запрещён активной картой Мифа";
        if (r.contains("no other investigator")) return "В локации нет других сыщиков для обмена";
        if (r.contains("city locations without monsters")) return "Доступно только в городе без монстров";
        if (r.contains("city locations")) return "Доступно только в городе";
        if (r.contains("acquiring assets is forbidden")) return "Приобретение активов запрещено картой Мифа";
        if (r.contains("already used this round")) return "Уже использовано в этом раунде";
        if (r.contains("no special action configured")) return "Нет доступного особого действия";
        return reason;
    }

    private static boolean hasAssetId(GamePlayer agent, String assetId) {
        if (agent == null || assetId == null || assetId.isBlank()) {
            return false;
        }
        String want = assetId.trim();
        if (agent.getAssets() != null && agent.getAssets().stream().anyMatch(a -> a != null && want.equalsIgnoreCase(a.trim()))) {
            return true;
        }
        return agent.getArtifacts() != null && agent.getArtifacts().stream().anyMatch(a -> a != null && want.equalsIgnoreCase(a.trim()));
    }

    private String buildRestActionLabelRu(GamePlayer agent) {
        String base = "Отдых (+1 здоровье, +1 рассудок";
        boolean hasBible = hasAssetId(agent, "asset20");
        boolean hasBox = hasAssetId(agent, "asset21");
        if (hasBible && hasBox) {
            return base + ", +1 рассудок от Библии короля Якова; можно открыть Шкатулку с секретом)";
        }
        if (hasBox) {
            return base + "; можно открыть Шкатулку с секретом)";
        }
        if (hasBible) {
            return base + ", +1 рассудок от Библии короля Якова)";
        }
        return base + ")";
    }

    private List<ActionOption> buildActionOptionsFallback(GamePlayer current) {
        List<ActionOption> options = new ArrayList<>();
        if (adjacentLocationIdsFrom(current.getLocation()).isEmpty()) {
            options.add(ActionOption.disabled(ACTION_MOVE, "Перемещение", "Нет связанных соседних локаций"));
        } else {
            options.add(ActionOption.enabled(ACTION_MOVE, "Перемещение"));
        }
        options.add(!hasMonstersAtLocation(current.getLocation())
                ? ActionOption.enabled("REST", buildRestActionLabelRu(current))
                : ActionOption.disabled("REST", "Отдых", "Нельзя отдыхать, пока в локации есть монстры"));
        if (isCityLocation(current.getLocation())) {
            options.add(ActionOption.enabled("PREPARE_FOR_TRAVEL", "Подготовка к путешествию (получить билет)"));
            options.add(ActionOption.enabled("ACQUIRE_ASSET", "Приобретение активов"));
        } else {
            options.add(ActionOption.disabled("PREPARE_FOR_TRAVEL", "Подготовка к путешествию", "Доступно только в городе"));
            options.add(ActionOption.disabled("ACQUIRE_ASSET", "Приобретение активов", "Доступно только в городе"));
        }
        if (hasAvailableSpecialAction(current)) {
            options.add(ActionOption.enabled(ACTION_SPECIAL, "Особое действие"));
        } else {
            options.add(ActionOption.disabled(ACTION_SPECIAL, "Особое действие", "Недоступно"));
        }
        int rem = Math.max(0, ACTIONS_PER_TURN - currentTurnActionsTaken);
        if (rem > 0) {
            options.add(ActionOption.enabled(SKIP_ACTIONS, rem >= 2
                    ? "Пропустить все действия в этом ходу"
                    : "Пропустить оставшееся действие (перейти дальше)"));
        }
        return options;
    }

    private boolean hasAvailableSpecialAction(GamePlayer agent) {
        boolean hasRule = getManualSpecialRuleForAgent(agent) != null
                && !wasSpecialUsedThisRound(resolveInvestigatorKey(agent));
        boolean hasCondAction = !listActionableConditions(agent).isEmpty();
        return hasRule || hasCondAction;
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
        List<String> actionableConds = listActionableConditions(agent);
        if (rule == null && actionableConds.isEmpty()) {
            state.setLastPrompt("У этого сыщика нет доступного особого действия или действия состояния.");
            return false;
        }
        String investigatorId = resolveInvestigatorKey(agent);
        if (rule != null && wasSpecialUsedThisRound(investigatorId) && actionableConds.isEmpty()) {
            state.setLastPrompt("Особое действие уже использовано в этом раунде.");
            return false;
        }
        if (actionableConds.size() == 1 && rule == null) {
            return executeConditionAction(agent, actionableConds.get(0));
        }
        if (!actionableConds.isEmpty()) {
            pendingConditionAction = new PendingConditionAction(agent.getId(), actionableConds);
            state.setLastPrompt("Выберите действие состояния для выполнения.");
            return true;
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
        state.setLastPrompt("Сыщик " + name + " использовал особое действие: " + rule.getActionKey() + ".");
        return true;
    }

    public String getPendingMoveAgentId() {
        return pendingMoveAgentId;
    }

    private List<String> buildMoveDestinationOptions(GamePlayer agent) {
        return buildMoveDestinationOptions(agent, false);
    }

    private List<String> buildMoveDestinationOptions(GamePlayer agent, boolean requiresTicket) {
        List<String> out = new ArrayList<>();
        out.add(CANCEL);
        Location from = locationService != null ? locationService.findById(agent.getLocation()).orElse(null) : null;
        for (String dest : adjacentLocationIdsFrom(agent.getLocation())) {
            if (!requiresTicket || from == null || canAffordConnection(agent, from, dest, true)) {
                out.add(dest);
            }
        }
        return out;
    }

    private List<Map<String, Object>> buildMoveOptionLabelsRu(GamePlayer agent, boolean requiresTicket) {
        List<Map<String, Object>> labels = new ArrayList<>();
        labels.add(mythosOrActionOptionMeta(CANCEL, requiresTicket
                ? "Завершить перемещение в этой локации"
                : "Отменить перемещение"));
        Location from = locationService != null ? locationService.findById(agent.getLocation()).orElse(null) : null;
        for (String dest : adjacentLocationIdsFrom(agent.getLocation())) {
            if (requiresTicket && from != null && !canAffordConnection(agent, from, dest, true)) {
                continue;
            }
            String locName = resolveLocationDisplayNameRu(dest);
            String routeDesc = describeMoveRouteRu(agent, from, dest, requiresTicket);
            labels.add(mythosOrActionOptionMeta(dest, locName + " (" + routeDesc + ")"));
        }
        return labels;
    }

    private List<String> buildUnreachableMoveLabelsRu(GamePlayer agent, boolean requiresTicket) {
        List<String> out = new ArrayList<>();
        if (!requiresTicket) {
            return out;
        }
        Location from = locationService != null ? locationService.findById(agent.getLocation()).orElse(null) : null;
        if (from == null) {
            return out;
        }
        for (String dest : adjacentLocationIdsFrom(agent.getLocation())) {
            if (!canAffordConnection(agent, from, dest, true)) {
                String needRu = describeRequiredTicketRu(from, dest);
                out.add(resolveLocationDisplayNameRu(dest) + " [" + needRu + "]");
            }
        }
        return out;
    }

    private String describeMoveRouteRu(GamePlayer agent, Location from, String destId, boolean requiresTicket) {
        if (from == null) {
            return requiresTicket ? "нужен билет" : "1-й переход бесплатно";
        }
        boolean isTrain = from.hasTrainConnectionTo(destId);
        boolean isShip = from.hasShipConnectionTo(destId);
        boolean isUncharted = !isTrain && !isShip && isUnchartedConnection(from, destId);
        if (!requiresTicket) {
            String kind = (isTrain && isShip) ? "поезд/корабль"
                    : (isTrain ? "поезд" : (isShip ? "корабль" : (isUncharted ? "пеший путь" : "путь")));
            return kind + " - 1-й переход бесплатно";
        }
        if (isUncharted) {
            return "пеший путь - бесплатно";
        }
        if (isTrain && isShip) {
            boolean hasTrain = agent != null && agent.getTickets() != null && agent.getTickets().contains("train");
            boolean hasShip = agent != null && agent.getTickets() != null && agent.getTickets().contains("ship");
            if (hasTrain && !hasShip) return "поезд - потратить билет на поезд";
            if (hasShip && !hasTrain) return "корабль - потратить билет на корабль";
            return "поезд или корабль - потратить билет на поезд или корабль";
        }
        if (isTrain) {
            return "поезд - потратить билет на поезд";
        }
        if (isShip) {
            return "корабль - потратить билет на корабль";
        }
        return "путь";
    }

    private String describeRequiredTicketRu(Location from, String destId) {
        boolean isTrain = from.hasTrainConnectionTo(destId);
        boolean isShip = from.hasShipConnectionTo(destId);
        if (isTrain && isShip) {
            return "нужен билет на поезд или корабль";
        }
        if (isTrain) {
            return "нужен билет на поезд";
        }
        if (isShip) {
            return "нужен билет на корабль";
        }
        return "нужен билет";
    }

    private String formatTicketsListRu(List<String> tickets) {
        if (tickets == null || tickets.isEmpty()) {
            return "нет";
        }
        return tickets.stream()
                .map(t -> "train".equalsIgnoreCase(t) ? "поезд" : ("ship".equalsIgnoreCase(t) ? "корабль" : t))
                .reduce((a, b) -> a + ", " + b)
                .orElse("нет");
    }

    private boolean isUnchartedConnection(Location from, String toId) {
        if (from == null || toId == null || toId.isBlank()) {
            return false;
        }
        if (from.hasUnchartedConnectionTo(toId)) {
            return true;
        }
        if (locationService != null) {
            String resolved = locationService.resolveBoardLocationId(toId);
            if (resolved != null && from.hasUnchartedConnectionTo(resolved)) {
                return true;
            }
        }
        return false;
    }

    private boolean canAffordConnection(GamePlayer agent, Location from, String toId, boolean requiresTicket) {
        if (!requiresTicket || from == null) {
            return true;
        }
        boolean isTrain = from.hasTrainConnectionTo(toId);
        boolean isShip = from.hasShipConnectionTo(toId);
        boolean isUncharted = isUnchartedConnection(from, toId);
        if (isUncharted && !isTrain && !isShip) {
            return true;
        }
        List<String> tickets = agent != null ? agent.getTickets() : List.of();
        if (isTrain && tickets.contains("train")) {
            return true;
        }
        if (isShip && tickets.contains("ship")) {
            return true;
        }
        return false;
    }

    private String buildCannotTraverseMessageRu(GamePlayer agent, String fromId, String toId) {
        Location from = locationService != null ? locationService.findById(fromId).orElse(null) : null;
        String destAcc = formatLocationAccusativeRu(toId);
        String ticketsRu = formatTicketsListRu(agent != null ? agent.getTickets() : List.of());
        if (from == null) {
            return "Нельзя переместиться " + destAcc + ".";
        }
        String needRu = describeRequiredTicketRu(from, toId);
        String fromName = resolveLocationDisplayNameRu(fromId);
        return "Нельзя переместиться из локации \"" + fromName + "\" " + destAcc + ": для этого маршрута (" + needRu
                + ", 2-й и последующие переходы платные). Ваши билеты: " + ticketsRu + ". Выберите доступную остановку или CANCEL.";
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

    public void initializeBoardSetup() {
        List<Portal> portals = new ArrayList<>();
        List<Clue> clues = new ArrayList<>();

        int initialPortals = initialPortalCountForPlayers(agents.size());
        int initialClues = initialClueCountForPlayers(agents.size());
        state.setVisiblePortals(portals);
        for (int i = 0; i < initialPortals; i++) {
            Portal portal = depo.acquirePortal();
            if (portal != null) {
                portals.add(portal);
                // Spec/0_EH_rules.txt L444–452 & flash-reference.txt L137–139: opening a starting gate spawns a monster in that space.
                if (portal.getCityId() != null && !portal.getCityId().isBlank()) {
                    String monsterId = pickRandomNormalMonsterId();
                    spawnBoardMonster(portal.getCityId(), monsterId, Math.max(1, agents.size()));
                }
            }
        }

        Set<String> heldClueIds = new HashSet<>();
        if (agents != null) {
            for (GamePlayer a : agents) {
                if (a != null && a.getClues() != null) {
                    for (String cid : a.getClues()) {
                        if (cid != null && !cid.isBlank()) {
                            heldClueIds.add(cid.trim());
                        }
                    }
                }
            }
        }
        int clueAttempts = 0;
        int maxClueAttempts = Math.max(32, clueService != null ? clueService.getClues().size() * 2 : 64);
        while (clues.size() < initialClues && clueAttempts < maxClueAttempts) {
            clueAttempts++;
            Clue clue = depo.acquireClue();
            if (clue == null) {
                break;
            }
            String cid = clue.getId() != null ? clue.getId().trim() : "";
            boolean alreadyVisible = clues.stream().anyMatch(c -> cid.equals(c.getId()));
            if (heldClueIds.contains(cid) || alreadyVisible) {
                depo.returnClue(clue);
                continue;
            }
            clues.add(clue);
        }

        state.setVisiblePortals(portals);
        state.setVisibleClues(clues);
        logger.info("Initial board setup complete: portals={}, clues={}, monsters={}",
                portals.size(), clues.size(), state.getBoardMonsters().size());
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
            if (agent.getMaxHealth() <= 0 && template.getMaxHealth() > 0) {
                agent.setMaxHealth(template.getMaxHealth());
            }
            if (agent.getCurrentHealth() <= 0 && agent.getMaxHealth() > 0) {
                agent.setCurrentHealth(agent.getMaxHealth());
            }
            if (agent.getMaxSanity() <= 0 && template.getMaxSanity() > 0) {
                agent.setMaxSanity(template.getMaxSanity());
            }
            if (agent.getCurrentSanity() <= 0 && agent.getMaxSanity() > 0) {
                agent.setCurrentSanity(agent.getMaxSanity());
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
        int n = agents.size();
        if (n == 0) {
            return 0;
        }
        String leadId = state != null ? state.getLeadAgentId() : null;
        if (leadId != null && !leadId.isBlank()) {
            for (int i = 0; i < n; i++) {
                GamePlayer a = agents.get(i);
                if (a != null && leadId.equals(a.getId()) && !a.isEliminated()) {
                    return i;
                }
            }
        }
        for (int i = 0; i < n; i++) {
            GamePlayer a = agents.get(i);
            if (a != null && a.isMaster() && !a.isEliminated()) {
                return i;
            }
        }
        for (int i = 0; i < n; i++) {
            GamePlayer a = agents.get(i);
            if (a != null && !a.isEliminated()) {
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

    /** True when this seat can currently take actions or resolve an encounter. */
    private boolean isAgentActiveForTurn(GamePlayer agent) {
        return agent != null && !agent.isEliminated() && !agent.isDefeated();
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
        int n = agents.size();
        if (n == 0) {
            return null;
        }
        int start = leadInvestigatorIndex();
        for (int step = encounterStepIndex; step < n; step++) {
            GamePlayer candidate = agents.get((start + step) % n);
            if (isAgentActiveForTurn(candidate)) {
                return candidate;
            }
        }
        return agents.get((start + (encounterStepIndex % n)) % n);
    }

    private void clearPendingActionPhaseState() {
        pendingMoveAgentId = null;
        pendingMoveLegs = 0;
        pendingPrepareTravel = null;
        pendingAcquireAsset = null;
        pendingTrade = null;
        pendingConditionAction = null;
        pendingPuzzleBoxRest = null;
        pendingPuzzleBoxReroll = null;
    }

    private void beginEncounterPhaseAfterActions() {
        clearPendingActionPhaseState();
        if (!InvestigatorLifecycleService.hasAnyActiveInvestigator(agents)) {
            checkAllInvestigatorsDefeated();
            if (!inProgress()) {
                return;
            }
            beginMythosPhaseFromDefeatedTable("Все сыщики побеждены; переходим к фазе Мифа для замены сыщика.");
            return;
        }
        roundPart = RoundPart.ENCOUNTERS;
        state.setCurrentPhase("ENCOUNTERS");
        encounterStepIndex = 0;
        currentTurnActionsTaken = 0;
        currentTurnUsedActions.clear();
        agentsUsedContactSpellsThisEncounter.clear();
        agentsIgnoringMonstersForContact.clear();
        pendingClairvoyanceLocationChoice = null;
        // Advance past any incapacitated investigators at the start of encounter phase.
        while (encounterStepIndex < agents.size() && !isAgentActiveForTurn(encounterActivePlayer())) {
            encounterStepIndex++;
        }
        if (encounterStepIndex >= agents.size()) {
            checkAllInvestigatorsDefeated();
            if (!inProgress()) {
                return;
            }
            beginMythosPhaseFromDefeatedTable("Все сыщики побеждены; переходим к фазе Мифа для замены сыщика.");
            return;
        }
        String prevPrompt = state.getLastPrompt();
        String phaseMsg = resolveInteractionText("interaction.encounter.phaseStarted");
        if (prevPrompt != null && !prevPrompt.isBlank()
                && !prevPrompt.startsWith("interaction.")
                && !"Game initialized".equals(prevPrompt.trim())) {
            String combined = prevPrompt.trim() + " " + phaseMsg;
            state.setLastPrompt(combined);
            state.setLastOutcome(combined);
            state.appendLog(phaseMsg);
        } else {
            state.setLastPrompt(phaseMsg);
            state.setLastOutcome(phaseMsg);
        }
    }

    private void beginMythosPhaseFromDefeatedTable(String reason) {
        clearPendingActionPhaseState();
        agentsClearedMonstersForBonusContact.clear();
        agentsUsedContactSpellsThisEncounter.clear();
        agentsIgnoringMonstersForContact.clear();
        pendingClairvoyanceLocationChoice = null;
        waitingForBonusContactAfterCombat = false;
        pendingBranchedSecondSection = null;
        pendingContactSkillReroll = null;
        pendingMysterySpendClueOffer = null;
        lastMythosAmbushSummaryRu = null;
        lastGroupSpendCluesSummaryRu = null;
        roundPart = RoundPart.MYTHOS;
        state.setCurrentPhase("MYTHOS");
        currentAgentIndex = leadInvestigatorIndex();
        currentTurnActionsTaken = 0;
        currentTurnUsedActions.clear();
        for (GamePlayer a : agents) {
            if (a != null) {
                a.resetRoundActionTracking();
            }
        }
        String promptAfterEncounters = state.getLastPrompt();
        String existingOutcome = state.getLastOutcome();
        if (promptAfterEncounters != null && !promptAfterEncounters.isBlank()
                && !promptAfterEncounters.startsWith("interaction.")
                && (existingOutcome == null || existingOutcome.isBlank()
                        || existingOutcome.startsWith("interaction.")
                        || !existingOutcome.contains(promptAfterEncounters.trim()))) {
            state.setLastOutcome(promptAfterEncounters.trim());
        }
        if (reason != null && !reason.isBlank()
                && !state.getGameLog().contains(reason.trim())) {
            state.appendLog(reason);
        }
        resolveMythosPhase(promptAfterEncounters);
        if (state.getStatus() == EhStatus.FINISHED) {
            roundPart = RoundPart.ACTIONS;
            return;
        }
        if (roundPart == RoundPart.MYTHOS) {
            return;
        }
        preparePostMythosPhaseTransitions();
        if (state.getStatus() == EhStatus.FINISHED) {
            roundPart = RoundPart.ACTIONS;
            return;
        }
        if (hasPendingPostMythosChoice()) {
            roundPart = RoundPart.MYTHOS;
            state.setCurrentPhase("MYTHOS");
            return;
        }
        startNextRoundAfterMythos();
    }

    /** Action-phase timeout: forfeit remainder of this investigator's actions and advance. */
    private void skipCurrentInvestigatorTurnOnTimeout() {
        currentTurnActionsTaken = 0;
        currentTurnUsedActions.clear();
        advanceToNextActionInvestigator();
    }

    private void advanceToNextActionInvestigator() {
        if (!InvestigatorLifecycleService.hasAnyActiveInvestigator(agents)) {
            checkAllInvestigatorsDefeated();
            if (!inProgress()) {
                return;
            }
            beginMythosPhaseFromDefeatedTable("Все сыщики побеждены; переходим к фазе Мифа для замены сыщика.");
            return;
        }
        int n = agents.size();
        if (n == 0) {
            return;
        }
        if (currentAgentIndex == actionPhaseLastSeatIndex()) {
            beginEncounterPhaseAfterActions();
            return;
        }
        for (int step = 1; step <= n; step++) {
            int nextIdx = (currentAgentIndex + step) % n;
            GamePlayer next = agents.get(nextIdx);
            if (nextIdx == leadInvestigatorIndex() && step > 0) {
                // Wrapped around back to lead -> action phase complete
                beginEncounterPhaseAfterActions();
                return;
            }
            if (isAgentActiveForTurn(next)) {
                currentAgentIndex = nextIdx;
                currentTurnActionsTaken = 0;
                currentTurnUsedActions.clear();
                return;
            }
        }
        beginEncounterPhaseAfterActions();
    }

    /** After one investigator's encounter is fully resolved, go to next or mythos. */
    private void advanceEncounterQueue() {
        advanceToNextEncounterInvestigator();
    }

    private void advanceToNextEncounterInvestigator() {
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }
        if (!InvestigatorLifecycleService.hasAnyActiveInvestigator(agents)) {
            checkAllInvestigatorsDefeated();
            if (!inProgress()) {
                return;
            }
            beginMythosPhaseFromDefeatedTable("Все сыщики побеждены; переходим к фазе Мифа для замены сыщика.");
            return;
        }
        GamePlayer prevEncounterPlayer = encounterActivePlayer();
        if (prevEncounterPlayer != null) {
            agentsUsedContactSpellsThisEncounter.remove(prevEncounterPlayer.getId());
            agentsIgnoringMonstersForContact.remove(prevEncounterPlayer.getId());
        }
        pendingClairvoyanceLocationChoice = null;
        encounterStepIndex++;
        while (encounterStepIndex < agents.size() && !isAgentActiveForTurn(encounterActivePlayer())) {
            encounterStepIndex++;
        }
        if (encounterStepIndex >= agents.size()) {
            encounterStepIndex = 0;
            roundPart = RoundPart.MYTHOS;
            state.setCurrentPhase("MYTHOS");
            currentAgentIndex = leadInvestigatorIndex();
            currentTurnActionsTaken = 0;
            currentTurnUsedActions.clear();
            for (GamePlayer a : agents) {
                if (a != null) {
                    a.resetRoundActionTracking();
                }
            }
            agentsClearedMonstersForBonusContact.clear();
            agentsUsedContactSpellsThisEncounter.clear();
            agentsIgnoringMonstersForContact.clear();
            agentsUsedDefeatedRecoveryThisTurn.clear();
            waitingForBonusContactAfterCombat = false;
            String promptAfterEncounters = state.getLastPrompt();
            String existingOutcome = state.getLastOutcome();
            if (promptAfterEncounters != null && !promptAfterEncounters.isBlank()
                    && !promptAfterEncounters.startsWith("interaction.")) {
                if (existingOutcome == null || existingOutcome.isBlank() || existingOutcome.startsWith("interaction.")) {
                    state.setLastOutcome(promptAfterEncounters.trim());
                } else if (!existingOutcome.contains(promptAfterEncounters.trim())) {
                    state.setLastOutcome(existingOutcome.trim() + " " + promptAfterEncounters.trim());
                }
            }
            resolveMythosPhase(promptAfterEncounters);
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            if (roundPart == RoundPart.MYTHOS) {
                return;
            }
            // Post-Mythos Phase: check investigator replacements & lead token transfer!
            preparePostMythosPhaseTransitions();
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            if (hasPendingPostMythosChoice()) {
                roundPart = RoundPart.MYTHOS;
                state.setCurrentPhase("MYTHOS");
                return;
            }
            startNextRoundAfterMythos();
        }
    }

    private void startNextRoundAfterMythos() {
        roundPart = RoundPart.ACTIONS;
        state.setCurrentPhase("ACTIONS");
        currentAgentIndex = leadInvestigatorIndex();
        currentTurnActionsTaken = 0;
        currentTurnUsedActions.clear();
        state.setRoundNumber(state.getRoundNumber() + 1);
        usedSpecialActionsByRound.keySet().removeIf(r -> r < state.getRoundNumber() - 1);
        for (GamePlayer a : agents) {
            if (a != null) {
                a.resetRoundActionTracking();
            }
        }
        agentsClearedMonstersForBonusContact.clear();
        agentsUsedContactSpellsThisEncounter.clear();
        agentsIgnoringMonstersForContact.clear();
        pendingClairvoyanceLocationChoice = null;
        agentsUsedDefeatedRecoveryThisTurn.clear();
        waitingForBonusContactAfterCombat = false;
        pendingBranchedSecondSection = null;
        pendingContactSkillReroll = null;
        pendingMysterySpendClueOffer = null;
        lastMythosAmbushSummaryRu = null;
        lastGroupSpendCluesSummaryRu = null;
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

        int[] s1 = selected != null && selected.getMythosStage1() != null ? selected.getMythosStage1()
                : new int[] {MYTHOS_STAGE_1_GREEN, MYTHOS_STAGE_1_YELLOW, MYTHOS_STAGE_1_BLUE};
        int[] s2 = selected != null && selected.getMythosStage2() != null ? selected.getMythosStage2()
                : new int[] {MYTHOS_STAGE_2_GREEN, MYTHOS_STAGE_2_YELLOW, MYTHOS_STAGE_2_BLUE};
        int[] s3 = selected != null && selected.getMythosStage3() != null ? selected.getMythosStage3()
                : new int[] {MYTHOS_STAGE_3_GREEN, MYTHOS_STAGE_3_YELLOW, MYTHOS_STAGE_3_BLUE};

        mythosDeck.clear();
        List<Mythos> yellow = new ArrayList<>(mythosService.getYellowMythos());
        List<Mythos> green = new ArrayList<>(mythosService.getGreenMythos());
        List<Mythos> blue = new ArrayList<>(mythosService.getBlueMythos());
        Collections.shuffle(yellow);
        Collections.shuffle(green);
        Collections.shuffle(blue);
        List<Mythos> stage1 = buildMythosStage(yellow, green, blue, s1[0], s1[1], s1[2]);
        List<Mythos> stage2 = buildMythosStage(yellow, green, blue, s2[0], s2[1], s2[2]);
        List<Mythos> stage3 = buildMythosStage(yellow, green, blue, s3[0], s3[1], s3[2]);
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
            finishGame("defeat", "Колода Мифа опустела. Сыщики проиграли.");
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
        deferredMythosChoiceAfterReckoning = null;
        deferredMythosContinuationAfterReckoning = null;
        activeConditionReckoningChoice = null;
        lastGroupSpendCluesSummaryRu = null;
        lastMythosInfluenceAgentName = null;
        lastMythosInfluenceSuccesses = 0;
        lastMythosInfluenceSummaryRu = null;
        pendingConditionReckoningChoices.clear();
        MythosResolver resolver = mythosResolver != null
                ? mythosResolver
                : new MythosResolver(new MythosReferenceService());
        List<String> applied = resolver.resolve(mythos, createMythosBridge());
        pendingMythosAppliedLog.addAll(applied);
        if (state.getStatus() == EhStatus.FINISHED) {
            pendingConditionReckoningChoices.clear();
            pendingMythosChoice = null;
            pendingMythosContinuation = null;
            deferredMythosChoiceAfterReckoning = null;
            deferredMythosContinuationAfterReckoning = null;
            activeConditionReckoningChoice = null;
            finalizeMythosPhase(mythos, applied, promptAfterEncounters);
            return;
        }
        if (!pendingConditionReckoningChoices.isEmpty()) {
            if (pendingMythosChoice != null) {
                deferredMythosChoiceAfterReckoning = pendingMythosChoice;
                deferredMythosContinuationAfterReckoning = pendingMythosContinuation;
                pendingMythosChoice = null;
                pendingMythosContinuation = null;
            }
            promoteNextConditionReckoningChoice();
        } else if (pendingMythosChoice == null && !pendingConditionReckoningChoices.isEmpty()) {
            promoteNextConditionReckoningChoice();
        }
        if (pendingMythosChoice != null) {
            roundPart = RoundPart.MYTHOS;
            logAlreadyAppliedMythosStepsBeforeChoice(mythos, applied, promptAfterEncounters);
            if (activeConditionReckoningChoice != null) {
                state.setLastPrompt(buildConditionReckoningPromptRu(activeConditionReckoningChoice));
            } else {
                String effectText = mythos.getEffect() != null && !mythos.getEffect().isBlank()
                        ? " - " + mythos.getEffect().trim()
                        : "";
                String choicePrompt = "Фаза мифа: " + mythos.getId() + " (" + mythos.getName() + ")" + effectText;
                if (promptAfterEncounters != null && !promptAfterEncounters.isBlank()
                        && !promptAfterEncounters.startsWith("interaction.")) {
                    state.setLastPrompt("[Контакт: " + promptAfterEncounters.trim() + "] " + choicePrompt);
                } else {
                    state.setLastPrompt(choicePrompt);
                }
            }
            state.setLastSelectedAction("MYTHOS:pending:" + mythos.getId());
            return;
        }
        finalizeMythosPhase(mythos, applied, promptAfterEncounters);
    }

    private void logAlreadyAppliedMythosStepsBeforeChoice(
            Mythos mythos,
            List<String> applied,
            String promptAfterEncounters) {
        if (mythos == null || applied == null || applied.isEmpty()) {
            return;
        }
        String appliedRu = formatMythosAppliedRu(applied);
        if (appliedRu == null || appliedRu.isBlank() || "без дополнительных эффектов".equals(appliedRu)) {
            return;
        }
        String mythLabel = (mythos.getName() != null && !mythos.getName().isBlank())
                ? ("«" + mythos.getName().trim() + "» (" + mythos.getId() + ")")
                : mythos.getId();
        String preChoiceMsg = "Фаза Мифа " + mythLabel + " (до выбора): " + appliedRu + ".";
        pendingMythosPreChoiceSummaryRu = appliedRu;
        state.appendLog(preChoiceMsg);
        String existingOutcome = state.getLastOutcome();
        if (existingOutcome != null && !existingOutcome.isBlank() && !existingOutcome.startsWith("interaction.")) {
            if (!existingOutcome.contains(preChoiceMsg)) {
                state.setLastOutcome(existingOutcome.trim() + " " + preChoiceMsg);
            }
        } else if (promptAfterEncounters != null && !promptAfterEncounters.isBlank()
                && !promptAfterEncounters.startsWith("interaction.")) {
            state.setLastOutcome(promptAfterEncounters.trim() + " " + preChoiceMsg);
        } else {
            state.setLastOutcome(preChoiceMsg);
        }
    }

    private void finalizeMythosPhase(Mythos mythos, List<String> applied, String promptAfterEncounters) {
        String mythLabel = (mythos.getName() != null && !mythos.getName().isBlank())
                ? ("«" + mythos.getName().trim() + "» (" + mythos.getId() + ")")
                : mythos.getId();
        String appliedRu = formatMythosAppliedRu(applied);
        String mythosLine = "Миф " + mythLabel + " разыгран: " + appliedRu
                + " | безысходность=" + state.getDoom() + "/" + state.getMaxDoom()
                + ", знамение=" + MysteryRuleEvaluator.omenSymbolRu(state.getCurrentOmen()) + ".";
        String combined;
        if (promptAfterEncounters != null && !promptAfterEncounters.isBlank()
                && !promptAfterEncounters.startsWith("interaction.")) {
            combined = promptAfterEncounters.trim() + " -> " + mythosLine;
        } else {
            combined = mythosLine;
        }
        String preMythosOutcome = state.getLastOutcome();
        String endReason = pendingGameEndReason != null && !pendingGameEndReason.isBlank()
                ? pendingGameEndReason
                : (state.getGameEndReasonRu() != null && !state.getGameEndReasonRu().isBlank() ? state.getGameEndReasonRu() : null);
        if (endReason != null && !endReason.isBlank()) {
            pendingGameEndReason = null;
            String promptWithDefeat = combined + " " + endReason;
            String outcomeWithDefeat = (preMythosOutcome != null && !preMythosOutcome.isBlank()
                    && !preMythosOutcome.startsWith("interaction.")
                    && !preMythosOutcome.contains(endReason))
                    ? (preMythosOutcome.trim() + " " + endReason + " -> " + mythosLine)
                    : (endReason + " -> " + mythosLine);
            state.setLastPrompt(promptWithDefeat);
            state.setLastOutcome(outcomeWithDefeat);
        } else if (pendingAwakeningDefeatText != null && !pendingAwakeningDefeatText.isBlank()) {
            String defeatText = pendingAwakeningDefeatText;
            pendingAwakeningDefeatText = null;
            String promptWithDefeat = combined + " " + defeatText;
            String outcomeWithDefeat = (preMythosOutcome != null && !preMythosOutcome.isBlank()
                    && !preMythosOutcome.startsWith("interaction.")
                    && !preMythosOutcome.contains(defeatText))
                    ? (preMythosOutcome.trim() + " " + defeatText + " -> " + mythosLine)
                    : (defeatText + " -> " + mythosLine);
            state.setLastPrompt(promptWithDefeat);
            state.setLastOutcome(outcomeWithDefeat);
        } else if (state.getStatus() == EhStatus.FINISHED && preMythosOutcome != null && !preMythosOutcome.isBlank()
                && !preMythosOutcome.startsWith("interaction.")) {
            state.setLastPrompt(combined + " " + preMythosOutcome.trim());
            state.setLastOutcome(preMythosOutcome.trim() + " -> " + mythosLine);
        } else {
            state.setLastPrompt(combined);
            if (preMythosOutcome != null && !preMythosOutcome.isBlank()
                    && !preMythosOutcome.startsWith("interaction.")
                    && promptAfterEncounters != null && !promptAfterEncounters.isBlank()
                    && !preMythosOutcome.trim().equals(promptAfterEncounters.trim())
                    && preMythosOutcome.contains(promptAfterEncounters.trim())) {
                state.setLastOutcome(preMythosOutcome.trim() + " -> " + mythosLine);
            } else {
                state.setLastOutcome(combined);
            }
        }
        state.appendLog(mythosLine);
        state.setLastSelectedAction("MYTHOS:" + mythos.getId());
        roundPart = RoundPart.ACTIONS;
        pendingMythosCard = null;
        pendingMythosAppliedLog = null;
        pendingMythosPromptPrefix = null;
        pendingMythosChoice = null;
        pendingMythosContinuation = null;

        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }

        // Check Mystery DSL solved= condition at Mythos completion (mysteries.properties: when_mythos_completed:...)
        evaluateMysterySolvedAfterMythos();
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }

        // Spec/0_EH_rules.txt L1573–1580 & Ancient One cards: Ancient One Awakening!
        if ((!state.isAncientOneAwakened() && state.getDoom() >= state.getMaxDoom())
                || (isAzathoth() && state.isAncientOneAwakened() && state.getStatus() != EhStatus.FINISHED)) {
            awakenAncientOne(combined);
            return;
        }
    }

    private void awakenAncientOne() {
        awakenAncientOne(null);
    }

    /**
     * Triggers Ancient One Awakening strictly per the Ancient One's printed front & back card
     * ({@code azathoth1/2.png}, {@code cthulhu1/2.png}, {@code shub1/2.png}, {@code yog1/2.png})
     * and {@code Spec/0_EH_rules.txt} L1566–1650.
     */
    private void awakenAncientOne(String priorContextRu) {
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }
        String priorOutcome = state.getLastOutcome();
        String preservedPrior = (priorContextRu != null && !priorContextRu.isBlank() && !priorContextRu.startsWith("interaction."))
                ? priorContextRu.trim()
                : ((priorOutcome != null && !priorOutcome.isBlank() && !priorOutcome.startsWith("interaction.")) ? priorOutcome.trim() : null);

        state.setAncientOneAwakened(true);
        state.setDoom(state.getMaxDoom());
        state.setAwakenedCountdown(0);
        state.setElderTokensOnAncientOneSheet(0);
        state.setSanityTokensOnAncientOneSheet(0);
        state.setGateTokensOnAncientOneSheet(0);

        String ancientRu = MysteryRuleEvaluator.ancientOneTitleRu(state.getAncientOneId());
        String awakeningMsg;

        // 1. AZATHOTH (azathoth1.png & azathoth2.png):
        //    «Когда Азатот пробуждается, переверните этот лист и зачитайте рассказ „Мир уничтожен!“» -> Сыщики проиграли.
        if (isAzathoth()) {
            state.setFinalMysteryGoal(0);
            String story = "Азатот пробудился! " + MysteryRuleEvaluator.azathothWorldDestroyedStoryRu();
            String fullDefeat = (preservedPrior != null && !preservedPrior.isBlank() && !preservedPrior.contains(story))
                    ? (preservedPrior + " " + story)
                    : story;
            logger.info("Ancient One awakened (Azathoth world destroyed): doom={}/{}", state.getDoom(), state.getMaxDoom());
            pendingAwakeningDefeatText = fullDefeat;
            finishGame("defeat", fullDefeat);
            return;
        }

        // Eliminate already-defeated/devoured investigators on awakening (Spec/0_EH_rules.txt L1617–1619)
        for (GamePlayer agent : agents) {
            if (agent != null && agent.isDefeated() && !agent.isEliminated()) {
                agent.setEliminated(true);
                state.appendLog("Сыщик " + formatInvestigatorActorName(agent) + " выбыл из игры при Пробуждении Древнего.");
            }
        }
        checkAllInvestigatorsDefeated();
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }

        // 2. CTHULHU (cthulhu2.png — «Поднявшийся из моря» / «Безумие из глубин»):
        //    Эпический Ктулху выкладывается в локацию 3 только когда разгаданы 3 тайны (или сразу, если уже разгаданы).
        if (isCthulhu()) {
            state.setFinalMysteryGoal(1);
            state.setFinalMysteryProgress(0);
            state.setFinalMysterySolved(false);
            awakeningMsg = "ДРЕВНИЙ ПРОБУДИЛСЯ (Ктулху — «Поднявшийся из моря»)! "
                    + "Теперь при росте безысходности на лист Ктулху кладётся 1 жетон рассудка. "
                    + "Когда будут разгаданы 3 тайны, из глубин в локации 3 поднимется эпический Ктулху — победите его для победы!";
            if (state.getMysteriesSolved() >= state.getMysteriesToWin()) {
                spawnEpicCthulhuForFinalMystery();
                state.setActiveMysteryId("final_cthulhu_mystery");
                state.setActiveMysteryGoal(1);
                state.setActiveMysteryProgress(0);
                awakeningMsg = "ДРЕВНИЙ ПРОБУДИЛСЯ (Ктулху — «Поднявшийся из моря»)! "
                        + "Из глубин в локации 3 (южная часть Тихого океана) поднялся эпический Ктулху! "
                        + "Победите Ктулху, чтобы разгадать Последнюю тайну и победить! "
                        + "При росте безысходности вместо неё на лист Ктулху кладётся 1 жетон рассудка.";
            }
        }
        // 3. SHUB-NIGGURATH (shub2.png — «Шуб-Ниггурат пробуждается!» / «Битва в чащах»):
        //    Выложите эпического монстра Шуб-Ниггурат в Сердце Африки, затем переместите туда всех козлиных отродий, упырей и тёмную молодь.
        else if (isShub()) {
            state.setFinalMysteryGoal(1);
            state.setFinalMysteryProgress(0);
            state.setFinalMysterySolved(false);
            int movedBrood = spawnEpicShubAndGatherBrood();
            state.setActiveMysteryId("final_shub_mystery");
            state.setActiveMysteryGoal(1);
            state.setActiveMysteryProgress(0);
            int monstersAtShub = countActiveMonstersAtLocation("africa");
            if (monstersAtShub >= 6) {
                String defeatMsg = "ДРЕВНИЙ ПРОБУДИЛСЯ (Шуб-Ниггурат — «Битва в чащах»)! "
                        + "В Сердце Африки собралось монстров: " + monstersAtShub + " (6 или больше, считая Шуб-Ниггурат). Сыщики проиграли!";
                String fullDefeat = (preservedPrior != null && !preservedPrior.isBlank() && !preservedPrior.contains(defeatMsg))
                        ? (preservedPrior + " " + defeatMsg)
                        : defeatMsg;
                logger.info("Ancient One awakened (Shub-Niggurath defeat: {} monsters in africa)", monstersAtShub);
                finishGame("defeat", fullDefeat);
                return;
            }
            awakeningMsg = "ДРЕВНИЙ ПРОБУДИЛСЯ (Шуб-Ниггурат — «Битва в чащах»)! "
                    + "В Сердце Африки (africa) явилась эпическая Шуб-Ниггурат"
                    + (movedBrood > 0 ? (" (к ней перемещено монстров: " + movedBrood + ")") : "")
                    + " (монстров в локации: " + monstersAtShub + "/6). "
                    + "Победите Шуб-Ниггурат для победы! При росте безысходности вместо неё в локацию Шуб-Ниггурат выкладывается монстр.";
        }
        // 4. YOG-SOTHOTH (yog2.png — «Ключ и Врата» / «Таящийся у порога»):
        //    Врата на лист Йог-Сотота (3 врат -> поражение). После 3 тайн — особый контакт «Ключ и Врата».
        else if (isYog()) {
            int halfIc = MysteryRuleEvaluator.halfInvestigatorCount(investigatorCount());
            state.setFinalMysteryGoal(halfIc);
            state.setFinalMysteryProgress(0);
            state.setFinalMysterySolved(false);
            if (state.getMysteriesSolved() >= state.getMysteriesToWin()) {
                state.setActiveMysteryId("final_yog_mystery");
                state.setActiveMysteryGoal(halfIc);
                state.setActiveMysteryProgress(0);
            }
            awakeningMsg = "ДРЕВНИЙ ПРОБУДИЛСЯ (Йог-Сотот — «Ключ и Врата» / «Таящийся у порога»)! "
                    + "При росте безысходности на лист Йог-Сотота кладутся врата (при 3 вратах — поражение). "
                    + "Когда будут разгаданы 3 тайны, сыщики в локациях с вратами смогут пройти особый контакт «Ключ и Врата» "
                    + "(нужно жетонов Древних на листе: " + halfIc + ").";
        } else {
            state.setFinalMysteryGoal(MysteryRuleEvaluator.FINAL_MYSTERY_GOAL);
            awakeningMsg = "ДРЕВНИЙ ПРОБУДИЛСЯ (" + ancientRu + ")! "
                    + "Разгадайте оставшиеся тайны и Последнюю тайну.";
        }

        String fullMsg = (preservedPrior != null && !preservedPrior.isBlank() && !preservedPrior.contains(awakeningMsg))
                ? (preservedPrior + " " + awakeningMsg)
                : awakeningMsg;
        state.setLastPrompt(fullMsg);
        state.setLastOutcome(fullMsg);
        state.appendLog(awakeningMsg);
        logger.info("Ancient One awakened: id={} awakened=true", state.getAncientOneId());
    }

    private boolean isAzathoth() {
        return state != null && "azathoth".equalsIgnoreCase(state.getAncientOneId());
    }

    private boolean isCthulhu() {
        return state != null && "cthulhu".equalsIgnoreCase(state.getAncientOneId());
    }

    private boolean isShub() {
        return state != null && "shub".equalsIgnoreCase(state.getAncientOneId());
    }

    private boolean isYog() {
        return state != null && "yog".equalsIgnoreCase(state.getAncientOneId());
    }

    private AncientOne currentAncientOne() {
        if (ancientOneService == null || state == null || state.getAncientOneId() == null) {
            return null;
        }
        return ancientOneService.findById(state.getAncientOneId()).orElse(null);
    }

    private List<String> buildActiveRumorSummariesRu() {
        List<String> out = new ArrayList<>();
        if (state == null || state.getActiveMythosProcesses() == null) {
            return out;
        }
        for (EhState.ActiveMythosProcess process : state.getActiveMythosProcesses()) {
            if (process == null) {
                continue;
            }
            String id = process.getMythosCardId();
            String title = describeMythosProcessTitleOnlyRu(id);
            StringBuilder sb = new StringBuilder();
            sb.append("«").append(title).append("» (").append(id).append(")");
            String ends = process.getOnTokenEnds();
            boolean hasTokenEndsLoss = ends != null && "lost".equalsIgnoreCase(ends.trim());
            if (process.getElderSignTokens() > 0) {
                sb.append(" — жетоны Древних: ").append(process.getElderSignTokens());
            } else if (hasTokenEndsLoss) {
                sb.append(" — жетоны Древних: 0");
            }
            if (process.getHealthTokens() > 0) {
                sb.append(sb.indexOf(" — ") >= 0 ? ", жетоны здоровья: " : " — жетоны здоровья: ").append(process.getHealthTokens());
            }
            String rumorLoc = process.getRumorLocationId();
            if (rumorLoc != null && !rumorLoc.isBlank()) {
                sb.append(sb.indexOf(" — ") >= 0 ? ", локация: " : " — локация: ").append(resolveLocationDisplayNameRu(rumorLoc));
            }
            String discard = process.getDiscardCondition();
            if (discard != null && discard.toLowerCase(Locale.ROOT).startsWith("defeat:")) {
                String epicName = discard.substring("defeat:".length()).trim();
                String defId = MysteryRuleEvaluator.epicMonsterDefinitionIdForName(epicName);
                String epicRu = resolveMonsterDisplayName(defId);
                String epicLoc = findBoardMonsterLocationByDefinitionId(defId);
                sb.append(" (победите эпического монстра ").append(epicRu);
                if (epicLoc != null && !epicLoc.isBlank()) {
                    sb.append(" ").append(formatLocationPrepositionalRu(epicLoc));
                }
                sb.append(")");
            } else if (process.getContactSpec() != null && !process.getContactSpec().isBlank()) {
                String contactLoc = MythosRumorResolver.contactBoardLocation(process.getContactSpec());
                if (contactLoc != null && !contactLoc.isBlank()
                        && !"expedition_location".equalsIgnoreCase(contactLoc)
                        && !contactLoc.startsWith("select(")
                        && (rumorLoc == null || !contactLoc.equalsIgnoreCase(rumorLoc.trim()))) {
                    sb.append(", контакт ").append(formatLocationPrepositionalRu(contactLoc));
                }
            }
            String rumorKey = process.getRumorKey();
            if (rumorKey != null && "non_closeable_gates".equalsIgnoreCase(rumorKey.trim())) {
                sb.append(" [врата нельзя закрывать!]");
            } else if (hasTokenEndsLoss) {
                sb.append(" [если жетоны закончатся — поражение!]");
            }
            out.add(sb.toString());
        }
        return out;
    }

    private boolean isRumorProcess(EhState.ActiveMythosProcess process) {
        if (process == null) {
            return false;
        }
        if ("blue".equalsIgnoreCase(process.getStageColor())) {
            return true;
        }
        return (process.getRumorKey() != null && !process.getRumorKey().isBlank())
                || (process.getRumorLocationId() != null && !process.getRumorLocationId().isBlank())
                || (process.getDiscardCondition() != null && !process.getDiscardCondition().isBlank())
                || (process.getOnTokenEnds() != null && !process.getOnTokenEnds().isBlank())
                || (process.getContactSpec() != null && !process.getContactSpec().isBlank())
                || (process.getOnDefeatMonster() != null && !process.getOnDefeatMonster().isBlank());
    }

    private String findBoardMonsterLocationByDefinitionId(String definitionId) {
        if (definitionId == null || state == null || state.getBoardMonsters() == null) {
            return null;
        }
        for (BoardMonster bm : state.getBoardMonsters()) {
            if (bm != null && !bm.isDefeated() && definitionId.equalsIgnoreCase(bm.getDefinitionId())) {
                return bm.getLocationId();
            }
        }
        return null;
    }

    private String buildAncientOneSheetStatusRu() {
        if (state == null) {
            return "";
        }
        if (state.isAncientOneAwakened()) {
            if (isCthulhu()) {
                return "жетоны рассудка на листе Ктулху: " + state.getSanityTokensOnAncientOneSheet();
            }
            if (isShub()) {
                String shubLoc = findEpicShubLocationId();
                int count = countActiveMonstersAtLocation(shubLoc);
                return "монстров в локации Шуб-Ниггурат (" + resolveLocationDisplayNameRu(shubLoc) + "): " + count + "/6";
            }
            if (isYog()) {
                return "врата на листе Йог-Сотота: " + state.getGateTokensOnAncientOneSheet() + "/3"
                        + "; жетоны Древних на листе: " + state.getElderTokensOnAncientOneSheet() + "/" + Math.max(1, state.getFinalMysteryGoal());
            }
            if (isAzathoth()) {
                return "Мир уничтожен!";
            }
        } else {
            if (isAzathoth() && state.getElderTokensOnGreenOmenSpace() > 0) {
                return "жетоны Древних на зелёном делении круга знамений: " + state.getElderTokensOnGreenOmenSpace();
            }
            if (isCthulhu() && !state.getElderTokensOnBoardLocations().isEmpty()) {
                return "жетоны Древних на поле: " + String.join(", ", state.getElderTokensOnBoardLocations().stream().map(this::resolveLocationDisplayNameRu).toList());
            }
        }
        return "";
    }

    private void spawnEpicCthulhuForFinalMystery() {
        boolean alreadyOnBoard = state.getBoardMonsters().stream()
                .anyMatch(m -> m != null && !m.isDefeated() && "monster01".equalsIgnoreCase(m.getDefinitionId()));
        if (alreadyOnBoard) {
            return;
        }
        String targetLoc = "location03";
        if (locationService != null && locationService.findById(targetLoc).isEmpty()) {
            targetLoc = "arkham";
        }
        spawnBoardMonster(targetLoc, "monster01", investigatorCount());
    }

    private int spawnEpicShubAndGatherBrood() {
        boolean alreadyOnBoard = state.getBoardMonsters().stream()
                .anyMatch(m -> m != null && !m.isDefeated() && "monster29".equalsIgnoreCase(m.getDefinitionId()));
        if (!alreadyOnBoard) {
            String targetLoc = "africa";
            if (locationService != null && locationService.findById(targetLoc).isEmpty()) {
                targetLoc = "location15";
            }
            spawnBoardMonster(targetLoc, "monster29", investigatorCount());
        }
        String shubLoc = findEpicShubLocationId();
        int moved = 0;
        if (state.getBoardMonsters() != null) {
            for (BoardMonster bm : state.getBoardMonsters()) {
                if (bm == null || bm.isDefeated()) {
                    continue;
                }
                Monster def = monsterService != null ? monsterService.findById(bm.getDefinitionId()) : null;
                String name = def != null && def.getName() != null ? def.getName().trim().toLowerCase(Locale.ROOT) : "";
                if ("goat-spawn".equals(name) || "ghoul".equals(name) || "dark_young".equals(name)
                        || "monster20".equals(bm.getDefinitionId()) || "monster21".equals(bm.getDefinitionId())
                        || "monster17".equals(bm.getDefinitionId()) || "monster18".equals(bm.getDefinitionId())
                        || "monster12".equals(bm.getDefinitionId())) {
                    if (!shubLoc.equalsIgnoreCase(bm.getLocationId())) {
                        bm.setLocationId(shubLoc);
                        moved++;
                    }
                }
            }
        }
        return moved;
    }

    private String findEpicShubLocationId() {
        if (state != null && state.getBoardMonsters() != null) {
            for (BoardMonster bm : state.getBoardMonsters()) {
                if (bm != null && !bm.isDefeated() && "monster29".equalsIgnoreCase(bm.getDefinitionId())) {
                    return bm.getLocationId() != null && !bm.getLocationId().isBlank() ? bm.getLocationId() : "africa";
                }
            }
        }
        return "africa";
    }

    private int countActiveMonstersAtLocation(String locationId) {
        if (locationId == null || state == null || state.getBoardMonsters() == null) {
            return 0;
        }
        String resolved = resolveBoardLocationId(locationId);
        int count = 0;
        for (BoardMonster bm : state.getBoardMonsters()) {
            if (bm != null && !bm.isDefeated()) {
                String bmLoc = resolveBoardLocationId(bm.getLocationId());
                if (resolved != null && resolved.equalsIgnoreCase(bmLoc)) {
                    count++;
                }
            }
        }
        return count;
    }

    private boolean hasBoardElderTokenAtLocation(String locationId) {
        if (locationId == null || state == null) {
            return false;
        }
        String resolved = resolveBoardLocationId(locationId);
        if (resolved == null || resolved.isBlank()) {
            return false;
        }
        for (String loc : state.getElderTokensOnBoardLocations()) {
            if (loc != null && resolved.equalsIgnoreCase(resolveBoardLocationId(loc))) {
                return true;
            }
        }
        return false;
    }

    private void addBoardElderTokenAtLocation(String locationId) {
        if (locationId == null || locationId.isBlank() || state == null) {
            return;
        }
        String resolved = resolveBoardLocationId(locationId);
        if (resolved == null || resolved.isBlank()) {
            return;
        }
        if (!hasBoardElderTokenAtLocation(resolved)) {
            state.getElderTokensOnBoardLocations().add(resolved);
        }
    }

    /**
     * Central Doom increase handler enforcing awakened Ancient One back-sheet rules:
     * <ul>
     *   <li>Cthulhu ({@code cthulhu2.png}): instead of raising Doom, add {@code amount} Sanity tokens to Cthulhu sheet.</li>
     *   <li>Shub-Niggurath ({@code shub2.png}): instead of raising Doom, spawn {@code amount} monsters at Shub's location; >=6 monsters = defeat.</li>
     *   <li>Yog-Sothoth ({@code yog2.png}): instead of raising Doom, place gates onto Yog's sheet (from open gates if {@code OPEN_GATES}, else from stack); >=3 gates = defeat.</li>
     * </ul>
     */
    private String increaseDoomByRule(int amount, DoomIncreaseSource source, StringBuilder notes) {
        int add = Math.max(0, amount);
        if (add == 0) {
            return "";
        }
        if (!state.isAncientOneAwakened()) {
            int before = state.getDoom();
            int next = Math.min(state.getMaxDoom(), before + add);
            state.setDoom(next);
            String msg = " Безысходность +" + (next - before) + " → " + next + "/" + state.getMaxDoom() + ".";
            if (notes != null) {
                notes.append(msg);
            }
            if (state.getStatus() == EhStatus.ONGOING && next >= state.getMaxDoom() && !state.isAncientOneAwakened()) {
                awakenAncientOne(null);
            }
            return msg;
        }
        // Awakened Ancient One back-sheet Doom replacement rules!
        if (isCthulhu()) {
            state.addSanityTokensOnAncientOneSheet(add);
            String msg = " Ктулху (Безумие из глубин): вместо роста безысходности на лист Ктулху положено жетонов рассудка: "
                    + add + " (всего: " + state.getSanityTokensOnAncientOneSheet() + ").";
            if (notes != null) {
                notes.append(msg);
            }
            state.appendLog(msg.trim());
            return msg;
        }
        if (isShub()) {
            String shubLoc = findEpicShubLocationId();
            for (int i = 0; i < add; i++) {
                String monsterId = pickRandomNormalMonsterId();
                spawnBoardMonster(shubLoc, monsterId, investigatorCount());
            }
            int totalAtShub = countActiveMonstersAtLocation(shubLoc);
            String msg = " Шуб-Ниггурат (Чёрная Коза Чащоб): вместо роста безысходности "
                    + formatLocationPrepositionalRu(shubLoc) + " выложено монстров: " + add
                    + " (всего в локации: " + totalAtShub + "/6).";
            if (notes != null) {
                notes.append(msg);
            }
            state.appendLog(msg.trim());
            if (totalAtShub >= 6 && state.getStatus() == EhStatus.ONGOING) {
                finishGame("defeat", "В локации (" + resolveLocationDisplayNameRu(shubLoc)
                        + ") рядом с пробуждённой Шуб-Ниггурат собралось " + totalAtShub
                        + " монстров (6 или больше). Сыщики проиграли.");
            }
            return msg;
        }
        if (isYog()) {
            int placed = 0;
            if (source == DoomIncreaseSource.OPEN_GATES && state.getVisiblePortals() != null) {
                for (int i = 0; i < add && !state.getVisiblePortals().isEmpty(); i++) {
                    state.getVisiblePortals().remove(state.getVisiblePortals().size() - 1);
                    state.addGateTokensOnAncientOneSheet(1);
                    placed++;
                }
            } else {
                state.addGateTokensOnAncientOneSheet(add);
                placed = add;
            }
            String sourceDesc = source == DoomIncreaseSource.OPEN_GATES ? "открытые врата с поля" : "врата из стопки";
            String msg = " Йог-Сотот (Таящийся у порога): вместо роста безысходности на лист Йог-Сотота положено (" + sourceDesc + "): "
                    + placed + " (всего врат на листе: " + state.getGateTokensOnAncientOneSheet() + "/3).";
            if (notes != null) {
                notes.append(msg);
            }
            state.appendLog(msg.trim());
            if (state.getGateTokensOnAncientOneSheet() >= 3 && state.getStatus() == EhStatus.ONGOING) {
                finishGame("defeat", "На листе пробуждённого Йог-Сотота оказалось " + state.getGateTokensOnAncientOneSheet()
                        + " врат (3 или больше). Сыщики проиграли.");
            }
            return msg;
        }
        // Generic fallback if unknown Ancient One
        int next = Math.min(state.getMaxDoom(), state.getDoom() + add);
        state.setDoom(next);
        return " Безысходность → " + next + "/" + state.getMaxDoom() + ".";
    }

    private String formatMythosAppliedRu(List<String> applied) {
        if (applied == null || applied.isEmpty()) {
            return "без дополнительных эффектов";
        }
        List<String> out = new ArrayList<>();
        boolean hasReadableReckoning = false;
        boolean hasConditionReckoningDetail = false;
        boolean hasReadableRumor = applied.stream()
                .anyMatch(x -> x != null && x.trim().toLowerCase(Locale.ROOT).startsWith("process:"));
        boolean hasExpeditionLogAlready = applied.stream()
                .anyMatch(x -> x != null && (x.trim().startsWith("Текущие контакты экспедиции убраны")
                        || x.trim().startsWith("Жетон экспедиции перемещён")));
        boolean hasAllLoseHealthSanity = applied.stream()
                .anyMatch(x -> x != null && x.trim().toLowerCase(Locale.ROOT).startsWith("all_lose_health_sanity:"));
        for (String raw : applied) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String t = raw.trim();
            if (t.startsWith("Расплата ") || t.startsWith("ДРЕВНИЙ ") || t.startsWith("Пробуждённый ")
                    || t.startsWith("Расплата Древнего") || t.startsWith("Слух «")) {
                out.add(t.endsWith(".") ? t.substring(0, t.length() - 1) : t);
                if (t.startsWith("Расплата состояния")) {
                    hasConditionReckoningDetail = true;
                }
                if (t.startsWith("Слух «")) {
                    hasReadableRumor = true;
                }
                hasReadableReckoning = true;
            }
        }
        for (String raw : applied) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String t = raw.trim();
            String low = t.toLowerCase(Locale.ROOT);
            if (t.startsWith("Расплата ") || t.startsWith("ДРЕВНИЙ ") || t.startsWith("Пробуждённый ")
                    || t.startsWith("Расплата Древнего") || t.startsWith("Слух «")
                    || t.startsWith("Текущие контакты экспедиции убраны")
                    || t.startsWith("Жетон экспедиции перемещён")) {
                continue;
            }
            if ("omen".equals(low)) {
                out.add("знамение сдвинуто (" + MysteryRuleEvaluator.omenSymbolRu(state.getCurrentOmen()) + ")");
            } else if ("set_omen".equals(low)) {
                out.add("жетон знамений установлен на " + formatOmenTrackOptionLabel(state.getCurrentOmenTrackIndex()));
            } else if (low.startsWith("set_omen:")) {
                int idx = parseIntSafe(t.substring("set_omen:".length()), state.getCurrentOmenTrackIndex());
                out.add("жетон знамений установлен на " + formatOmenTrackOptionLabel(idx));
            } else if (low.startsWith("omen_kept:")) {
                int idx = parseIntSafe(t.substring("omen_kept:".length()), state.getCurrentOmenTrackIndex());
                out.add("знамение оставлено без изменений (" + formatOmenTrackOptionLabel(idx) + ")");
            } else if ("recede_omen".equals(low)) {
                out.add("жетон знамений сдвинут назад на " + formatOmenTrackOptionLabel(state.getCurrentOmenTrackIndex()));
            } else if (low.startsWith("gates:")) {
                out.add("открыто врат: " + t.substring("gates:".length()));
            } else if (low.startsWith("clues:")) {
                out.add("выложено улик: " + t.substring("clues:".length()));
            } else if (low.startsWith("surge:fallback_open_gate")) {
                out.add("наплыв монстров (открыты врата, так как нет врат с текущим знамением)");
            } else if (low.startsWith("surge:")) {
                out.add("наплыв монстров (" + t.substring("surge:".length()) + " на врата)");
            } else if (low.startsWith("elder_signs:")) {
                out.add("жетоны Древних: " + t.substring("elder_signs:".length()));
            } else if (low.startsWith("rumor:ontokenends:lost:")) {
                String cid = t.substring("rumor:ontokenends:lost:".length()).trim();
                out.add("слух «" + describeMythosProcessTitleOnlyRu(cid) + "» (" + cid + ") провален (0 жетонов Древних) — сыщики проиграли!");
            } else if (low.startsWith("rumor:ontokenends:") || low.startsWith("rumor:another:") || low.startsWith("rumor:test:") || low.startsWith("rumor:clue_instead_of_gate")
                    || low.startsWith("rumor:spend_half_clues") || low.startsWith("rumor:ondefeat:")) {
                // internal rumor markers
            } else if (low.startsWith("rumor:solved:")) {
                String cid = t.substring("rumor:solved:".length()).trim();
                out.add("слух «" + describeMythosProcessTitleOnlyRu(cid) + "» прекращён");
            } else if (low.startsWith("replaced_rumor:")) {
                String cid = t.substring("replaced_rumor:".length()).trim();
                out.add("предыдущий слух «" + describeMythosProcessTitleOnlyRu(cid) + "» (" + cid + ") сброшен");
            } else if (low.startsWith("rumor:")) {
                if (!hasReadableRumor) {
                    out.add("слух " + formatLocationPrepositionalRu(t.substring("rumor:".length())));
                }
            } else if (low.startsWith("process:")) {
                String pid = t.substring("process:".length()).trim();
                hasReadableRumor = true;
                EhState.ActiveMythosProcess proc = state.getActiveMythosProcesses().stream()
                        .filter(p -> p != null && pid.equalsIgnoreCase(p.getMythosCardId()))
                        .findFirst().orElse(null);
                String locHint = (proc != null && proc.getRumorLocationId() != null && !proc.getRumorLocationId().isBlank())
                        ? (" " + formatLocationPrepositionalRu(proc.getRumorLocationId()))
                        : "";
                out.add(describeMythosProcessRu(pid) + locHint);
            } else if (low.startsWith("select:")) {
                String sel = t.substring("select:".length()).trim();
                if ("group_spend_half_IC_clues".equalsIgnoreCase(sel)) {
                    if (lastGroupSpendCluesSummaryRu != null && !lastGroupSpendCluesSummaryRu.isBlank()) {
                        out.add(lastGroupSpendCluesSummaryRu);
                        lastGroupSpendCluesSummaryRu = null;
                    } else {
                        int need = MysteryRuleEvaluator.halfInvestigatorCount(investigatorCount());
                        out.add("совместно потрачено улик: " + need + " (половина сыщиков)");
                    }
                } else if ("play_reckoning_twice_for_mythos".equalsIgnoreCase(sel)) {
                    out.add("эффекты расплаты карт Мифа разыграны дважды");
                } else if ("discard_elder_token".equalsIgnoreCase(sel)) {
                    out.add("сброшен 1 жетон Древних со слуха");
                } else if ("gain_debt&discard_condition:any".equalsIgnoreCase(sel)) {
                    out.add("взято состояние Долг, сброшено 1 состояние");
                } else {
                    String described = describeMythosSelectOptionRu(sel);
                    String lowDesc = lowerFirstRu(described);
                    boolean alreadyPresent = out.stream().anyMatch(existing ->
                            existing.equalsIgnoreCase(described) || existing.equalsIgnoreCase(lowDesc));
                    if (!alreadyPresent) {
                        out.add("выбран вариант: " + lowDesc);
                    }
                }
            } else if (low.startsWith("test_die:")) {
                String body = t.substring("test_die:".length()).trim();
                int eq = body.indexOf('=');
                if (eq > 0) {
                    String who = formatAgentDisplayName(body.substring(0, eq).trim());
                    out.add("бросок кубика (" + who + "): " + body.substring(eq + 1).trim());
                } else {
                    out.add("бросок кубика: " + body);
                }
            } else if (low.startsWith("monster_ambush:")) {
                String whoId = t.substring("monster_ambush:".length()).trim();
                String who = formatAgentDisplayName(whoId);
                if (lastMythosAmbushSummaryRu != null && !lastMythosAmbushSummaryRu.isBlank()) {
                    out.add("засада (" + who + "): " + lastMythosAmbushSummaryRu);
                    lastMythosAmbushSummaryRu = null;
                } else {
                    out.add("засада монстра (" + who + ")");
                }
            } else if ("all_dice_is_1".equals(low)) {
                out.add("при расплате состояний все кубики считаются выпавшими на 1");
            } else if ("play_reckoning_for_all_conditions".equals(low)) {
                if (!hasConditionReckoningDetail) {
                    out.add("разыграна расплата всех состояний");
                }
            } else if (low.startsWith("optional:accepted")) {
                out.add("принято предложение карты Мифа");
            } else if ("optional:declined".equals(low) || "optional:cannot_afford".equals(low)) {
                out.add("отказ от предложения карты Мифа");
            } else if ("grant_random_ally".equals(low)) {
                out.add("ведущий сыщик получил случайного союзника");
            } else if (low.startsWith("gain_artifact:")) {
                String who = formatAgentDisplayName(t.substring("gain_artifact:".length()).trim());
                out.add("сыщик " + who + " получил случайный артефакт");
            } else if ("discard_defeated_investigators_possessions".equals(low)) {
                boolean anyDefeated = agents != null && agents.stream().anyMatch(a -> a != null && a.isDefeated());
                if (anyDefeated) {
                    out.add("сброшено имущество побеждённых сыщиков");
                }
            } else if ("remove_defeated_investigators_from_play".equals(low)) {
                boolean anyDefeated = agents != null && agents.stream().anyMatch(a -> a != null && a.isDefeated());
                if (anyDefeated) {
                    out.add("фишки побеждённых сыщиков убраны с поля");
                }
            } else if (low.startsWith("gain_cursed:")) {
                String who = formatAgentDisplayName(t.substring("gain_cursed:".length()).trim());
                out.add(who + " получает Проклятие");
            } else if (low.startsWith("gain_bless:")) {
                String who = formatAgentDisplayName(t.substring("gain_bless:".length()).trim());
                out.add(who + " получает Благословение");
            } else if (low.startsWith("gain_detained:")) {
                String who = formatAgentDisplayName(t.substring("gain_detained:".length()).trim());
                out.add(who + " получает Заключение");
            } else if (low.startsWith("spawn:epic_")) {
                String rest = t.substring("spawn:".length()).trim();
                int colon = rest.indexOf(':');
                String epicName = colon >= 0 ? rest.substring(0, colon).trim() : rest;
                String locId = colon >= 0 ? rest.substring(colon + 1).trim() : "";
                String epicDefId = MysteryRuleEvaluator.epicMonsterDefinitionIdForName(epicName);
                String epicRu = resolveMonsterDisplayName(epicDefId);
                if (!locId.isBlank()) {
                    out.add("на поле явился эпический монстр " + epicRu + " " + formatLocationPrepositionalRu(locId));
                } else {
                    out.add("на поле явился эпический монстр " + epicRu);
                }
            } else if (low.startsWith("devoured_investigator:")) {
                out.add("сыщик " + formatAgentDisplayName(t.substring("devoured_investigator:".length()).trim()) + " сожран");
            } else if (low.startsWith("discard_any_monster_from_current_location:")) {
                out.add("монстр в локации сыщика сброшен");
            } else if ("remove_all_current_exp_contacts".equals(low)) {
                if (!hasExpeditionLogAlready) {
                    out.add("текущие контакты экспедиции убраны; жетон экспедиции перемещён " + formatLocationAccusativeRu(state.getCurrentExpeditionLocation()));
                }
            } else if (low.startsWith("spend_clues:half_ic_count:")) {
                out.add("сыщики совместно потратили улики (" + t.substring("spend_clues:half_ic_count:".length()) + ")");
            } else if (low.startsWith("delayed:")) {
                out.add("задержан сыщик: " + formatAgentDisplayName(t.substring("delayed:".length()).trim()));
            } else if (low.startsWith("discard:bless")) {
                out.add("сбросить Благословение");
            } else if (low.startsWith("discard:cursed")) {
                out.add("сбросить Проклятие");
            } else if (low.startsWith("all_lose_health_sanity:")) {
                int n = parseIntSafe(t.substring("all_lose_health_sanity:".length()), 2);
                out.add("все сыщики теряют " + n + " здоровья и " + n + " рассудка");
            } else if (low.startsWith("each_investigator_in_location:")) {
                String scope = t.substring("each_investigator_in_location:".length()).trim();
                if ("exp_location_and_neighbors".equalsIgnoreCase(scope)) {
                    out.add("проверены сыщики в локации экспедиции и соседних локациях");
                } else {
                    out.add("проверены сыщики в локациях (" + scope + ")");
                }
            } else if (low.startsWith("test:influence:gain_clues:")) {
                if (lastMythosInfluenceSummaryRu != null && !lastMythosInfluenceSummaryRu.isBlank()) {
                    out.add(lastMythosInfluenceSummaryRu);
                    lastMythosInfluenceSummaryRu = null;
                } else {
                    int gained = parseIntSafe(t.substring("test:influence:gain_clues:".length()), 0);
                    out.add("проверка влияния (" + (lastMythosInfluenceAgentName != null ? lastMythosInfluenceAgentName : "ведущий сыщик")
                            + "): получено улик: " + gained);
                }
            } else if (low.startsWith("text:event:")) {
                String cardId = t.substring("text:event:".length()).trim();
                if (out.isEmpty()) {
                    out.add("событие " + cardId);
                }
            } else if (low.equals("reckoning") || low.startsWith("reckoning:ancient_one:") || low.startsWith("reckoning:condition:")) {
                if (!hasReadableReckoning && !hasConditionReckoningDetail && low.startsWith("reckoning:condition:")) {
                    out.add("расплата состояния");
                } else if (!hasReadableReckoning && low.startsWith("reckoning:ancient_one:increase_doom:")) {
                    out.add("расплата Древнего: безысходность выросла");
                } else if (!hasReadableReckoning && low.startsWith("reckoning:ancient_one:")) {
                    out.add("расплата Древнего");
                }
            } else if (low.startsWith("reckoning:monster:")) {
                if (!hasReadableReckoning) {
                    String body = t.substring("reckoning:monster:".length()).trim();
                    if (body.startsWith("test_die:")) {
                        out.add("расплата монстра (бросок кубика: " + body.substring("test_die:".length()) + ")");
                    } else if (body.startsWith("increase_doom:")) {
                        out.add("расплата монстра: безысходность +" + body.substring("increase_doom:".length()));
                    } else if (body.startsWith("move_to_clue:")) {
                        String[] p = body.split(":");
                        if (p.length >= 3) {
                            out.add("расплата монстра: " + resolveMonsterDisplayName(p[1]) + " переместился к улике " + formatLocationAccusativeRu(p[2]));
                        } else {
                            out.add("расплата монстра: перемещение к улике");
                        }
                    } else if (body.startsWith("lose_health:cursed:")) {
                        out.add("сыщики с Проклятием теряют здоровье (" + body.substring("lose_health:cursed:".length()) + ")");
                    } else if (body.startsWith("discard:")) {
                        out.add("монстр сброшен по расплате");
                    } else if (body.startsWith("lose_health_and_sanity:")) {
                        out.add("сыщики теряют 1 здоровье и 1 рассудок");
                    } else if (body.startsWith("place_clue:")) {
                        out.add("на поле выложена улика");
                    } else if (body.startsWith("move_closer:")) {
                        out.add("монстр приблизился к сыщику");
                    }
                }
            } else if (low.startsWith("reckoning:process:")) {
                if (!hasReadableReckoning) {
                    String body = t.substring("reckoning:process:".length()).trim();
                    if ("spawn_monster".equalsIgnoreCase(body)) {
                        out.add("расплата слуха: выложен монстр");
                    } else if (body.startsWith("select:group_spend_half_IC_clues")) {
                        out.add("расплата слуха: совместно потрачены улики (половина сыщиков)");
                    } else if (body.startsWith("select:discard_elder_token") || "discard_elder_token".equalsIgnoreCase(body)) {
                        out.add("расплата слуха: сброшен 1 жетон Древних");
                    } else if (body.startsWith("discard_elder_token:")) {
                        out.add("расплата слуха: сброшено жетонов Древних (" + body.substring("discard_elder_token:".length()) + ")");
                    } else if (body.startsWith("monsters_4_doom_max")) {
                        out.add("расплата слуха: монстров на поле не меньше 4, безысходность поднята до максимума");
                    } else if (body.startsWith("increase_doom:gates_count:")) {
                        out.add("расплата слуха: безысходность +" + body.substring("increase_doom:gates_count:".length()) + " (за открытые врата)");
                    } else if (!body.startsWith("discard:")) {
                        out.add("расплата слуха: " + body.replace('_', ' '));
                    }
                }
            } else if (low.startsWith("reckoning:gain_health_sanity_2:")) {
                if (!hasConditionReckoningDetail && !hasAllLoseHealthSanity) {
                    String who = formatAgentDisplayName(t.substring("reckoning:gain_health_sanity_2:".length()).trim());
                    out.add("сыщик " + who + " восстановил 2 здоровья и 2 рассудка");
                }
            } else if (low.startsWith("reckoning:lose_health_and_sanity:")) {
                if (!hasConditionReckoningDetail) {
                    out.add("сыщики потеряли " + t.substring("reckoning:lose_health_and_sanity:".length()) + " здоровья и рассудка");
                }
            } else if (low.startsWith("reckoning:lose_health:")) {
                if (!hasConditionReckoningDetail) {
                    out.add("сыщики потеряли " + t.substring("reckoning:lose_health:".length()) + " здоровья");
                }
            } else if (low.startsWith("reckoning:lose_sanity:")) {
                if (!hasConditionReckoningDetail) {
                    out.add("сыщики потеряли " + t.substring("reckoning:lose_sanity:".length()) + " рассудка");
                }
            } else if (low.startsWith("reckoning:discard_all_items_but_one:")) {
                String who = formatAgentDisplayName(t.substring("reckoning:discard_all_items_but_one:".length()).trim());
                out.add(who + " сбросил все активы кроме одного");
            } else if (low.startsWith("reckoning:move_to_nearest_city:")) {
                String who = formatAgentDisplayName(t.substring("reckoning:move_to_nearest_city:".length()).trim());
                out.add(who + " перемещён в ближайший город");
            } else if (low.startsWith("reckoning:move_to_nearest_wild:")) {
                String who = formatAgentDisplayName(t.substring("reckoning:move_to_nearest_wild:".length()).trim());
                out.add(who + " перемещён в ближайшую глушь");
            } else if (low.startsWith("reckoning:move_to:")) {
                String[] p = t.substring("reckoning:move_to:".length()).split(":");
                if (p.length >= 2) {
                    out.add("сыщик " + formatAgentDisplayName(p[1].trim()) + " перемещён " + formatLocationAccusativeRu(p[0].trim()));
                } else {
                    out.add("перемещение по Мифу");
                }
            } else if (low.startsWith("each_investigator_discard_clues:")) {
                int cnt = parseIntSafe(t.substring("each_investigator_discard_clues:".length()), 0);
                if (cnt > 0) {
                    out.add("сброс улик у сыщиков: " + cnt);
                }
            } else if (low.startsWith("lose_health_sanity:")) {
                out.add("потеря здоровья и рассудка: " + t.substring("lose_health_sanity:".length()));
            } else if (low.startsWith("lose_sanity:")) {
                out.add("потеря рассудка: " + t.substring("lose_sanity:".length()));
            } else if (low.startsWith("lose_health:")) {
                out.add("урон от Мифа: " + t.substring("lose_health:".length()));
            } else if (low.startsWith("play_rumor:") || "if:parse_error".equals(low)) {
                // already summarized or internal error
            } else if (!low.startsWith("text:")) {
                out.add(t);
            }
        }
        return out.isEmpty() ? "эффекты применены" : String.join("; ", out);
    }

    private static String lowerFirstRu(String s) {
        if (s == null || s.isBlank()) {
            return "";
        }
        return Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    private String extractRumorCardIdFromReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return "";
        }
        String trimmed = reason.trim();
        if (trimmed.startsWith("Mythos rumor failed:")) {
            return trimmed.substring("Mythos rumor failed:".length()).trim();
        }
        int gOpen = trimmed.indexOf('«');
        int gClose = gOpen >= 0 ? trimmed.indexOf('»', gOpen) : -1;
        if (gOpen >= 0 && gClose > gOpen) {
            String inside = trimmed.substring(gOpen + 1, gClose).trim();
            if (inside.contains("myth_")) {
                return inside;
            }
        }
        int open = trimmed.lastIndexOf('(');
        int close = open >= 0 ? trimmed.indexOf(')', open) : -1;
        if (open >= 0 && close > open) {
            String inside = trimmed.substring(open + 1, close).trim();
            if (inside.contains("myth_")) {
                return inside;
            }
        }
        if (state != null && state.getActiveMythosProcesses() != null) {
            for (EhState.ActiveMythosProcess p : state.getActiveMythosProcesses()) {
                if (p != null && p.getMythosCardId() != null && p.getMythosCardId().contains("myth_")
                        && p.getElderSignTokens() <= 0 && "lost".equalsIgnoreCase(p.getOnTokenEnds())) {
                    return p.getMythosCardId().trim();
                }
            }
        }
        return trimmed;
    }

    private String describeMythosProcessTitleOnlyRu(String processId) {
        if (processId == null || processId.isBlank()) {
            return "Слух";
        }
        String title = null;
        if (mythosService != null) {
            for (Mythos m : mythosService.getBlueMythos()) {
                if (processId.equalsIgnoreCase(m.getId()) && m.getName() != null && !m.getName().isBlank()) {
                    title = m.getName().trim();
                    break;
                }
            }
            if (title == null) {
                for (Mythos m : mythosService.getGreenMythos()) {
                    if (processId.equalsIgnoreCase(m.getId()) && m.getName() != null && !m.getName().isBlank()) {
                        title = m.getName().trim();
                        break;
                    }
                }
            }
        }
        return title != null ? title : processId.trim();
    }

    private String describeMythosProcessRu(String processId) {
        if (processId == null || processId.isBlank()) {
            return "процесс Мифа";
        }
        String title = null;
        if (mythosService != null) {
            for (Mythos m : mythosService.getBlueMythos()) {
                if (processId.equalsIgnoreCase(m.getId()) && m.getName() != null && !m.getName().isBlank()) {
                    title = m.getName().trim();
                    break;
                }
            }
            if (title == null) {
                for (Mythos m : mythosService.getGreenMythos()) {
                    if (processId.equalsIgnoreCase(m.getId()) && m.getName() != null && !m.getName().isBlank()) {
                        title = m.getName().trim();
                        break;
                    }
                }
            }
        }
        if (title != null) {
            return "слух «" + title + "» (" + processId + ") в игре";
        }
        return "процесс Мифа (" + processId + ")";
    }

    private static int parseIntSafe(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void completeMythosPhaseAfterChoice() {
        if (pendingMythosCard == null) {
            if (hasPendingPostMythosChoice()) {
                roundPart = RoundPart.MYTHOS;
                state.setCurrentPhase("MYTHOS");
                return;
            }
            roundPart = RoundPart.ACTIONS;
            return;
        }
        pendingMythosChoice = null;
        if (!continueMythosTextResolution()) {
            return;
        }
        if (pendingMythosChoice == null && !pendingConditionReckoningChoices.isEmpty()) {
            promoteNextConditionReckoningChoice();
            roundPart = RoundPart.MYTHOS;
            state.setCurrentPhase("MYTHOS");
            state.setLastPrompt(buildConditionReckoningPromptRu(activeConditionReckoningChoice));
            return;
        }
        if (pendingMythosChoice == null && deferredMythosChoiceAfterReckoning != null) {
            pendingMythosChoice = deferredMythosChoiceAfterReckoning;
            pendingMythosContinuation = deferredMythosContinuationAfterReckoning;
            deferredMythosChoiceAfterReckoning = null;
            deferredMythosContinuationAfterReckoning = null;
            roundPart = RoundPart.MYTHOS;
            state.setCurrentPhase("MYTHOS");
            if (pendingMythosCard != null && pendingMythosChoice.kind() == MythosChoiceKind.PICK_OMEN) {
                String effectText = pendingMythosCard.getEffect() != null && !pendingMythosCard.getEffect().isBlank()
                        ? " - " + pendingMythosCard.getEffect().trim()
                        : "";
                state.setLastPrompt("Фаза мифа: " + pendingMythosCard.getId() + " (" + pendingMythosCard.getName() + ")" + effectText);
            }
            return;
        }
        List<String> applied = pendingMythosAppliedLog != null
                ? new ArrayList<>(pendingMythosAppliedLog)
                : new ArrayList<>();
        Mythos mythos = pendingMythosCard;
        String prefix = pendingMythosPromptPrefix;
        finalizeMythosPhase(mythos, applied, prefix);
        if (state.getStatus() == EhStatus.FINISHED) {
            roundPart = RoundPart.ACTIONS;
            return;
        }
        preparePostMythosPhaseTransitions();
        if (state.getStatus() == EhStatus.FINISHED) {
            roundPart = RoundPart.ACTIONS;
            return;
        }
        if (hasPendingPostMythosChoice()) {
            roundPart = RoundPart.MYTHOS;
            state.setCurrentPhase("MYTHOS");
            return;
        }
        startNextRoundAfterMythos();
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
        String rumorLoc = rumorLocationFromMythos(card);
        // Rules Reference «Rumor»: at most one Rumor Mythos card may be in play at a time; new rumor replaces old rumor.
        if (isRumorMythosCard(card, rumorLoc)) {
            List<EhState.ActiveMythosProcess> existingRumors = state.getActiveMythosProcesses().stream()
                    .filter(this::isRumorProcess)
                    .toList();
            for (EhState.ActiveMythosProcess oldRumor : existingRumors) {
                discardActiveMythosProcess(oldRumor);
                log.add("replaced_rumor:" + oldRumor.getMythosCardId());
            }
        }
        state.getActiveMythosProcesses().add(new EhState.ActiveMythosProcess(
                card.getId(),
                card.getColor(),
                card.getText(),
                card.getProcessReckoning(),
                state.getElderSignTokensOnCurrentMythos(),
                card.getRumor(),
                rumorLoc,
                card.getContact(),
                card.getTest(),
                card.getOnSuccess(),
                card.getOnTokenEnds(),
                card.getDiscard(),
                card.getOnDefeatMonster()));
        refreshMythosProcessRestrictions();
        log.add("process:" + card.getId());
    }

    private boolean isRumorMythosCard(Mythos card, String rumorLoc) {
        if (card == null) {
            return false;
        }
        if ("blue".equalsIgnoreCase(card.getColor())) {
            return true;
        }
        return rumorLoc != null
                || isNonBlank(card.getRumor())
                || isNonBlank(card.getDiscard())
                || isNonBlank(card.getOnTokenEnds())
                || isNonBlank(card.getContact())
                || isNonBlank(card.getOnDefeatMonster());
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
                if (agents == null) {
                    return List.of();
                }
                List<GamePlayer> active = new ArrayList<>();
                for (GamePlayer a : agents) {
                    if (a != null && !a.isEliminated() && !a.isDefeated()) {
                        active.add(a);
                    }
                }
                return active.isEmpty() ? new ArrayList<>(agents) : active;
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
                    increaseDoomByRule(amount, DoomIncreaseSource.OTHER, null);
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
                int successes = skillCheckService == null
                        ? new SkillCheckService().roll(dice).successes()
                        : rollSkillCheckForAgent(agent, "influence", dice).successes();
                lastMythosInfluenceAgentName = agent != null ? formatAgentDisplayName(agent.getId()) : "сыщик";
                lastMythosInfluenceSuccesses = successes;
                return successes;
            }

            @Override
            public void grantClues(GamePlayer agent, int count) {
                if (agent == null || count <= 0 || agent.getClues() == null) {
                    if (agent != null) {
                        lastMythosInfluenceSummaryRu = "проверка влияния (" + formatAgentDisplayName(agent.getId()) + "): успехов=0, улики не получены";
                    }
                    return;
                }
                int granted = 0;
                for (int i = 0; i < count; i++) {
                    String clueId = pickRandomClueIdForInvestigator();
                    if (clueId != null) {
                        agent.getClues().add(clueId);
                        granted++;
                    }
                }
                lastMythosInfluenceSummaryRu = "проверка влияния (" + formatAgentDisplayName(agent.getId())
                        + "): успехов=" + lastMythosInfluenceSuccesses + ", получено улик: " + granted;
            }

            @Override
            public List<BoardMonster> activeBoardMonsters() {
                return listActiveBoardMonsters();
            }

            @Override
            public void discardBoardMonster(String instanceId) {
                BoardMonster target = findBoardMonster(instanceId);
                if (target != null && isNonEpicBoardMonster(target)) {
                    state.getBoardMonsters().remove(target);
                    returnNormalMonsterToDepo(target.getDefinitionId());
                }
            }

            @Override
            public int boardMonsterToughness(String instanceId) {
                BoardMonster target = findBoardMonster(instanceId);
                return target != null ? target.getRemainingToughness() : 0;
            }

            @Override
            public BoardMonster headlessPickMonsterToDiscard() {
                List<BoardMonster> targets = listNonEpicBoardMonsters();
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
                    returnAgentPossessionsToDepo(agent);
                }
            }

            @Override
            public void removeDefeatedInvestigatorsFromPlay() {
                if (agents == null) {
                    return;
                }
                for (GamePlayer agent : agents) {
                    if (agent != null && isInvestigatorDefeated(agent)) {
                        agent.setDefeated(true);
                        if (agent.getDefeatCause() == null) {
                            agent.setDefeatCause(agent.getCurrentSanity() <= 0 ? "sanity" : "health");
                        }
                    }
                }
                checkAllInvestigatorsDefeated();
            }

            @Override
            public boolean isInvestigatorDefeated(GamePlayer agent) {
                return agent != null
                        && (agent.isDefeated() || agent.getCurrentHealth() <= 0 || agent.getCurrentSanity() <= 0);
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
                    if (agent != null && !agent.isEliminated() && !agent.isDefeated()) {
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
                    increaseDoomByRule(n, DoomIncreaseSource.OPEN_GATES, null);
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
                if (lead == null) {
                    return;
                }
                String allyId = null;
                if (depo != null) {
                    Asset ally = depo.acquireAssetMatching(a -> a != null && a.getId() != null && isAllyAssetId(a.getId()));
                    if (ally != null && ally.getId() != null && !ally.getId().isBlank()) {
                        allyId = ally.getId().trim();
                    }
                }
                if (allyId == null && assetService != null) {
                    List<String> allies = assetService.getAssets().stream()
                            .filter(a -> a != null && a.getId() != null && isAllyAssetId(a.getId()))
                            .map(a -> a.getId().trim())
                            .toList();
                    if (!allies.isEmpty()) {
                        allyId = allies.get(new java.security.SecureRandom().nextInt(allies.size()));
                    }
                }
                if (allyId == null) {
                    return;
                }
                if (lead.isDefeated() && lead.getRetainedAssets() != null) {
                    lead.getRetainedAssets().add(allyId);
                } else if (lead.getAssets() != null) {
                    lead.getAssets().add(allyId);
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
                    if (agent == null || agent.isEliminated() || agent.isDefeated()) {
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
                onInvestigatorEnteredLocation(agent, loc, null);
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
                    if (agent.isDefeated() && agent.getRetainedClues() != null) {
                        agent.getRetainedClues().add(clueId);
                    } else if (agent.getClues() != null) {
                        agent.getClues().add(clueId);
                    }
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
                String summary = notes.toString().trim();
                if (!summary.isEmpty()) {
                    lastMythosAmbushSummaryRu = summary;
                }
                for (String line : summary.split("\\.")) {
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
                if (state.getCurrentExpeditionLocation() != null && !state.getCurrentExpeditionLocation().isBlank()) {
                    advanceExpeditionLocation(false);
                    String msg = "Текущие контакты экспедиции убраны; жетон экспедиции перемещён в "
                            + resolveLocationDisplayNameRu(state.getCurrentExpeditionLocation()) + ".";
                    state.appendLog(msg);
                } else {
                    state.setCurrentExpeditionLocation("location01");
                }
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
                if (agent == null || listNonEpicBoardMonsters().isEmpty()) {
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
            public boolean requestOmenChoiceForLead(List<String> remainingSegments) {
                GamePlayer lead = leadInvestigator();
                if (lead == null || agents == null || agents.isEmpty()) {
                    return false;
                }
                EhLogic.this.pauseMythosText(
                        MythosPendingChoice.pickOmen(lead.getId(), remainingSegments),
                        pendingMythosTextPhase != null ? pendingMythosTextPhase : MythosTextPhase.EVENT,
                        remainingSegments,
                        MythosResumeAfter.NONE);
                return true;
            }

            @Override
            public boolean canGroupSpendHalfInvestigatorClues() {
                return EhLogic.this.canGroupSpendHalfInvestigatorClues();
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
                GamePlayer best = null;
                int bestDist = Integer.MAX_VALUE;
                for (GamePlayer candidate : agents) {
                    if (!isAgentActiveForTurn(candidate) || candidate.getLocation() == null) {
                        continue;
                    }
                    int dist = boardGraphDistance(locationId, candidate.getLocation());
                    if (dist < bestDist) {
                        bestDist = dist;
                        best = candidate;
                    }
                }
                return best != null ? best : agents.get(0);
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
                    increaseDoomByRule(amount, DoomIncreaseSource.OTHER, null);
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
                    if (agent != null && !agent.isEliminated() && !agent.isDefeated()) {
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
                    if (agent != null && !agent.isEliminated() && !agent.isDefeated()) {
                        applyDelayed(agent);
                    }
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

            @Override
            public void discardItems(GamePlayer agent, int count) {
                if (agent == null || count <= 0 || agent.getAssets() == null) {
                    return;
                }
                int removed = 0;
                while (removed < count && !agent.getAssets().isEmpty()) {
                    String id = agent.getAssets().remove(agent.getAssets().size() - 1);
                    returnAssetCardToDepo(id);
                    removed++;
                }
            }

            @Override
            public void otherInvestigatorsInLocationLoseHealth(GamePlayer agent, int amount) {
                if (agent == null || amount <= 0 || agents == null) {
                    return;
                }
                String loc = resolveBoardLocationId(agent.getLocation());
                for (GamePlayer other : agents) {
                    if (other != null && other != agent && isAgentActiveForTurn(other)
                            && Objects.equals(loc, resolveBoardLocationId(other.getLocation()))) {
                        applyHealthDelta(other, -amount);
                    }
                }
            }

            @Override
            public boolean isAgentAtSea(GamePlayer agent) {
                if (agent == null || locationService == null || agent.getLocation() == null) {
                    return false;
                }
                return locationService.findById(agent.getLocation())
                        .map(Location::getSpace)
                        .map(s -> "sea".equalsIgnoreCase(s.trim()))
                        .orElse(false);
            }

            @Override
            public void devourSelectedInvestigator(GamePlayer agent) {
                if (agents != null) {
                    for (GamePlayer other : agents) {
                        if (other != null && other != agent && isAgentActiveForTurn(other)) {
                            applyDevourInvestigator(other, new StringBuilder());
                            return;
                        }
                    }
                }
                applyDevourInvestigator(agent, new StringBuilder());
            }

            @Override
            public void openGateForEverySpell(GamePlayer agent) {
                int spells = agent != null && agent.getSpells() != null ? agent.getSpells().size() : 1;
                for (int i = 0; i < Math.max(1, spells); i++) {
                    if (!openOneGateFromStack()) {
                        increaseDoomByRule(1, DoomIncreaseSource.OPEN_GATES, null);
                    }
                }
            }

            @Override
            public void discardOneBoardMonster() {
                for (BoardMonster bm : new ArrayList<>(state.getBoardMonsters())) {
                    if (bm != null && !InteractiveCombatEngine.isMonsterEpic(monsterService != null ? monsterService.findById(bm.getDefinitionId()) : null)) {
                        state.getBoardMonsters().remove(bm);
                        return;
                    }
                }
            }

            @Override
            public void moveMonsterCloserToNearestInvestigator(BoardMonster monster) {
                if (monster == null || locationService == null) {
                    return;
                }
                GamePlayer nearest = closestInvestigatorTo(monster.getLocationId());
                if (nearest == null || nearest.getLocation() == null) {
                    return;
                }
                List<String> adj = adjacentLocationIdsFrom(monster.getLocationId());
                String best = monster.getLocationId();
                int bestDist = boardGraphDistance(monster.getLocationId(), nearest.getLocation());
                for (String neighbor : adj) {
                    int d = boardGraphDistance(neighbor, nearest.getLocation());
                    if (d < bestDist) {
                        bestDist = d;
                        best = neighbor;
                    }
                }
                if (best != null && !best.equals(monster.getLocationId())) {
                    monster.setLocationId(best);
                }
            }

            @Override
            public void healHealthAndSanity(GamePlayer agent, int health, int sanity) {
                if (agent != null) {
                    applyHealthDelta(agent, health);
                    applySanityDelta(agent, sanity);
                }
            }

            @Override
            public void discardAnyMonster() {
                discardOneBoardMonster();
            }
        };
    }

    private int boardGraphDistance(String fromId, String toId) {
        if (fromId == null || toId == null) {
            return Integer.MAX_VALUE / 4;
        }
        String start = resolveBoardLocationId(fromId);
        String goal = resolveBoardLocationId(toId);
        if (Objects.equals(start, goal)) {
            return 0;
        }
        if (locationService == null || start == null || goal == null) {
            return Integer.MAX_VALUE / 4;
        }
        Queue<String> queue = new LinkedList<>();
        Map<String, Integer> dist = new HashMap<>();
        queue.add(start);
        dist.put(start, 0);
        while (!queue.isEmpty()) {
            String cur = queue.poll();
            int d = dist.get(cur);
            for (String next : adjacentLocationIdsFrom(cur)) {
                if (!dist.containsKey(next)) {
                    if (Objects.equals(next, goal)) {
                        return d + 1;
                    }
                    dist.put(next, d + 1);
                    queue.add(next);
                }
            }
        }
        return Integer.MAX_VALUE / 4;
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
        int players = investigatorCount();
        int max = resolveMonsterToughness(monster.getDefinitionId());
        if (max <= 0) {
            max = monster.getRemainingToughness();
        }
        monster.setRemainingToughness(Math.max(1, max));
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
        String skillKey = skill.trim().toLowerCase(Locale.ROOT);
        int dice = Math.max(1, resolveSkillDiceFor(agent, skillKey));
        return rollSkillCheckForAgent(agent, skillKey, dice).successes();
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
        List<String> monsterPartsRu = new ArrayList<>();
        for (BoardMonster boardMonster : new ArrayList<>(state.getBoardMonsters())) {
            if (boardMonster == null || boardMonster.isDefeated()) {
                continue;
            }
            String reckoning = resolveMonsterReckoningText(boardMonster.getDefinitionId());
            if (reckoning != null && !reckoning.isBlank()) {
                int before = log.size();
                executor.executeMonsterReckoning(boardMonster, reckoning, ops, log);
                List<String> added = log.subList(before, log.size());
                String mName = resolveMonsterDisplayName(boardMonster.getDefinitionId());
                String summary = summarizeMonsterReckoningLinesRu(mName, added);
                if (!summary.isBlank()) {
                    monsterPartsRu.add(summary);
                }
            } else if (isShub() && isCultistMonster(boardMonster.getDefinitionId())) {
                // Shub-Niggurath Cultist reckoning (shub1.png front / shub2.png back)
                if (!state.isAncientOneAwakened()) {
                    if (boardMonster.getLocationId() != null && !boardMonster.getLocationId().isBlank()) {
                        String spawnId = new java.security.SecureRandom().nextBoolean() ? "monster20" : "monster12";
                        spawnBoardMonster(boardMonster.getLocationId(), spawnId, investigatorCount());
                        state.getBoardMonsters().remove(boardMonster);
                        String mName = resolveMonsterDisplayName(spawnId);
                        monsterPartsRu.add("культист (вызвано: " + mName + ", культист сброшен)");
                    }
                } else {
                    String shubLoc = findEpicShubLocationId();
                    if (boardMonster.getLocationId() != null && !boardMonster.getLocationId().equalsIgnoreCase(shubLoc)) {
                        String nextLoc = adjacentLocationIdsFrom(boardMonster.getLocationId()).stream()
                                .filter(id -> id.equalsIgnoreCase(shubLoc))
                                .findFirst()
                                .orElseGet(() -> {
                                    Optional<String> nearest = locationService != null
                                            ? locationService.findNearestLocationIdWhere(boardMonster.getLocationId(), l -> l != null && shubLoc.equalsIgnoreCase(l.getId()))
                                            : Optional.empty();
                                    if (nearest.isPresent()) {
                                        List<String> adj = adjacentLocationIdsFrom(boardMonster.getLocationId());
                                        return adj.isEmpty() ? boardMonster.getLocationId() : adj.get(0);
                                    }
                                    return boardMonster.getLocationId();
                                });
                        if (nextLoc != null && !nextLoc.equalsIgnoreCase(boardMonster.getLocationId())) {
                            boardMonster.setLocationId(nextLoc);
                            monsterPartsRu.add("культист (приблизился к Шуб-Ниггурат: " + resolveLocationDisplayNameRu(nextLoc) + ")");
                        }
                    }
                }
            }
        }
        if (!monsterPartsRu.isEmpty()) {
            log.add("Расплата монстров: " + String.join("; ", monsterPartsRu) + ".");
        }
    }

    private String summarizeMonsterReckoningLinesRu(String monsterName, List<String> added) {
        if (added == null || added.isEmpty()) {
            return "";
        }
        List<String> events = new ArrayList<>();
        for (String raw : added) {
            if (raw == null || raw.isBlank() || raw.startsWith("Расплата ")) {
                continue;
            }
            String t = raw.trim();
            if (t.startsWith("reckoning:monster:test_die:")) {
                events.add("бросок кубика " + t.substring("reckoning:monster:test_die:".length()));
            } else if (t.startsWith("reckoning:monster:increase_doom:")) {
                events.add("безысходность +" + t.substring("reckoning:monster:increase_doom:".length()));
            } else if (t.startsWith("reckoning:monster:move_to_clue:")) {
                String rest = t.substring("reckoning:monster:move_to_clue:".length());
                int colon = rest.indexOf(':');
                String dest = colon >= 0 ? rest.substring(colon + 1) : "";
                events.add("переместился к улике " + formatLocationAccusativeRu(dest));
            } else if (t.startsWith("reckoning:monster:lose_health:cursed:")) {
                events.add("сыщики с Проклятием теряют здоровье (" + t.substring("reckoning:monster:lose_health:cursed:".length()) + ")");
            } else if (t.startsWith("reckoning:monster:lose_health_and_sanity:")) {
                events.add("сыщики рядом теряют 1 здоровье и 1 рассудок");
            } else if (t.startsWith("reckoning:monster:lose_health:")) {
                events.add("сыщики в локации теряют " + t.substring("reckoning:monster:lose_health:".length()) + " здоровья");
            } else if (t.startsWith("reckoning:monster:lose_sanity:")) {
                events.add("сыщики в локации теряют " + t.substring("reckoning:monster:lose_sanity:".length()) + " рассудка");
            } else if (t.startsWith("reckoning:monster:discard:")) {
                events.add("сброшен с поля");
            } else if (t.startsWith("reckoning:monster:place_clue:")) {
                events.add("выложена улика " + formatLocationPrepositionalRu(t.substring("reckoning:monster:place_clue:".length())));
            } else if (t.startsWith("reckoning:monster:move_closer:")) {
                events.add("приблизился к ближайшему сыщику");
            } else if (t.startsWith("reckoning:monster:spawn:")) {
                events.add("вызван монстр");
            }
        }
        if (events.isEmpty()) {
            return "";
        }
        return monsterName + " (" + String.join(", ", events) + ")";
    }

    private void playProcessReckoningOnly(List<String> log) {
        ReckoningExecutor executor = reckoningExecutor != null ? reckoningExecutor : new ReckoningExecutor();
        ReckoningGameOps ops = createReckoningGameOps();
        MythosRumorResolver.Ops rumorOps = createMythosRumorOps();
        for (EhState.ActiveMythosProcess process : new ArrayList<>(state.getActiveMythosProcesses())) {
            int before = log.size();
            String effect = process.getReckoningEffect();
            if (effect != null && !effect.isBlank()) {
                executor.executeProcessReckoning(process, effect, ops, log);
            }
            MythosRumorResolver.executeOnTokenEnds(process, executor, ops, rumorOps, log);
            List<String> added = log.subList(before, log.size());
            String rumorTitle = describeMythosProcessTitleOnlyRu(process.getMythosCardId());
            List<String> parts = new ArrayList<>();
            for (String raw : added) {
                if (raw == null || raw.isBlank() || raw.startsWith("Расплата ")) {
                    continue;
                }
                String t = raw.trim();
                if (t.startsWith("reckoning:process:spawn_monster")) {
                    parts.add("выложен монстр в локацию слуха");
                } else if (t.startsWith("reckoning:process:select:group_spend_half_IC_clues")) {
                    parts.add(lastGroupSpendCluesSummaryRu != null && !lastGroupSpendCluesSummaryRu.isBlank()
                            ? lastGroupSpendCluesSummaryRu
                            : "сыщики совместно потратили улики (половина сыщиков)");
                } else if (t.startsWith("reckoning:process:select:discard_elder_token")
                        || t.equals("reckoning:process:discard_elder_token")) {
                    parts.add("сброшен 1 жетон Древних (осталось на слухе: " + process.getElderSignTokens() + ")");
                } else if (t.startsWith("reckoning:process:discard_elder_token:")) {
                    parts.add("сброшено жетонов Древних со слуха: " + t.substring("reckoning:process:discard_elder_token:".length())
                            + " (осталось: " + process.getElderSignTokens() + ")");
                } else if (t.startsWith("reckoning:process:advance_omen")) {
                    parts.add("жетон знамений сдвинут на " + MysteryRuleEvaluator.omenSymbolRu(state.getCurrentOmen()));
                } else if (t.startsWith("reckoning:process:monsters_4_doom_max")) {
                    parts.add("монстров на поле >= 4 — безысходность поднята до " + state.getDoom() + "/" + state.getMaxDoom());
                } else if (t.startsWith("reckoning:process:increase_doom:gates_count:")) {
                    parts.add("безысходность +" + t.substring("reckoning:process:increase_doom:gates_count:".length()) + " (за открытые врата)");
                } else if (t.startsWith("reckoning:process:lose_health:")) {
                    parts.add("сыщики теряют " + t.substring("reckoning:process:lose_health:".length()) + " здоровья");
                } else if (t.startsWith("reckoning:process:lose_sanity:")) {
                    parts.add("сыщики теряют " + t.substring("reckoning:process:lose_sanity:".length()) + " рассудка");
                } else if (t.startsWith("reckoning:process:lost")) {
                    parts.add("катастрофический исход слуха");
                } else if (t.startsWith("rumor:ontokenends:lost:")) {
                    parts.add("слух провален (0 жетонов Древних) — сыщики проиграли!");
                } else if (t.startsWith("rumor:ontokenends:")) {
                    parts.add("эффект окончания жетонов слуха: " + t.substring("rumor:ontokenends:".length()).replace('_', ' '));
                } else if (t.startsWith("rumor:solved:")) {
                    parts.add("слух прекращён!");
                }
            }
            if (!parts.isEmpty()) {
                String msg = "Расплата слуха «" + rumorTitle + "» (" + process.getMythosCardId() + "): " + String.join(", ", parts) + ".";
                if (state.getStatus() != EhStatus.FINISHED) {
                    state.setLastOutcome(msg);
                }
                log.add(msg);
            }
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
                    String aoName = MysteryRuleEvaluator.ancientOneTitleRu(ao.getId());
                    String id = ao.getId().trim().toLowerCase(Locale.ROOT);
                    StringBuilder notes = new StringBuilder();

                    // Awakened back-sheet Reckonings (cthulhu2.png, shub2.png, yog2.png)
                    if (state.isAncientOneAwakened()) {
                        if ("cthulhu".equals(id)) {
                            // cthulhu2.png: «[Расплата]: Каждый сыщик теряет 1 рассудок за каждый жетон рассудка на этом листе.
                            // Затем, если все сыщики выбыли из игры, сыщики проиграли.»
                            int tokens = state.getSanityTokensOnAncientOneSheet();
                            if (tokens > 0 && agents != null) {
                                List<String> affected = new ArrayList<>();
                                for (GamePlayer inv : agents) {
                                    if (isAgentActiveForTurn(inv)) {
                                        applySanityDelta(inv, -tokens, notes);
                                        affected.add(formatAgentDisplayName(inv.getId()));
                                    }
                                }
                                if (!affected.isEmpty()) {
                                    String msg = "Расплата Древнего (" + aoName + " — Безумие из глубин): "
                                            + String.join(", ", affected) + " теряют рассудок (по " + tokens + " за жетоны на листе; всего на листе: " + tokens + ").";
                                    state.setLastOutcome(msg);
                                    log.add(msg);
                                }
                            }
                            checkAllInvestigatorsDefeated();
                            return;
                        }
                        if ("shub".equals(id)) {
                            // shub2.png: «[Расплата]: Каждый сыщик в локации, где находится Шуб-Ниггурат, немедленно вступает с ней в боевой контакт.»
                            String shubLoc = findEpicShubLocationId();
                            BoardMonster epicShub = state.getBoardMonsters().stream()
                                    .filter(m -> m != null && !m.isDefeated() && "monster29".equalsIgnoreCase(m.getDefinitionId()))
                                    .findFirst()
                                    .orElse(null);
                            if (epicShub != null && agents != null) {
                                List<String> ambushed = new ArrayList<>();
                                for (GamePlayer inv : new ArrayList<>(agents)) {
                                    if (isAgentActiveForTurn(inv) && shubLoc.equalsIgnoreCase(resolveBoardLocationId(inv.getLocation()))) {
                                        int strPool = Math.max(1, resolveSkillDiceFor(inv, "strength") - 3);
                                        SkillCheckService.SkillCheckResult will = rollSkillCheckForAgent(inv, "will", Math.max(1, resolveSkillDiceFor(inv, "will") + 4));
                                        int sanLoss = Math.max(0, 1 - will.successes());
                                        if (sanLoss > 0) {
                                            applySanityDelta(inv, -sanLoss, notes);
                                        }
                                        if (isAgentActiveForTurn(inv)) {
                                            SkillCheckService.SkillCheckResult str = rollSkillCheckForAgent(inv, "strength", strPool);
                                            int hpLoss = Math.max(0, 5 - str.successes());
                                            if (hpLoss > 0) {
                                                applyHealthDelta(inv, -hpLoss, notes);
                                            }
                                            if (str.successes() > 0) {
                                                epicShub.setRemainingToughness(Math.max(0, epicShub.getRemainingToughness() - str.successes()));
                                            }
                                        }
                                        ambushed.add(formatAgentDisplayName(inv.getId()));
                                    }
                                }
                                if (!ambushed.isEmpty()) {
                                    String msg = "Расплата Древнего (" + aoName + " — Битва в чащах): "
                                            + String.join(", ", ambushed) + " вступают в боевой контакт с Шуб-Ниггурат"
                                            + (notes.length() > 0 ? ("." + notes) : ".");
                                    state.setLastOutcome(msg);
                                    log.add(msg);
                                    if (epicShub.isDefeated()) {
                                        state.getBoardMonsters().remove(epicShub);
                                        onEpicMonsterDefeatedForMystery("epic_shub_niggurath", "monster29");
                                    }
                                }
                            }
                            return;
                        }
                        if ("yog".equals(id)) {
                            // yog2.png: «[Расплата]: Каждый сыщик в локации с вратами кладёт эти врата на лист Йог-Сотота, если не сбросит 1 заклинание.»
                            if (agents != null) {
                                List<String> details = new ArrayList<>();
                                for (GamePlayer inv : agents) {
                                    if (!isAgentActiveForTurn(inv) || !hasVisiblePortalAtLocation(inv.getLocation())) {
                                        continue;
                                    }
                                    if (inv.getSpells() != null && !inv.getSpells().isEmpty()) {
                                        String discarded = inv.getSpells().remove(inv.getSpells().size() - 1);
                                        returnSpellCardToDepo(discarded);
                                        details.add(formatAgentDisplayName(inv.getId()) + " сбросил заклинание");
                                    } else {
                                        if (removeVisiblePortalAtLocation(inv.getLocation())) {
                                            state.addGateTokensOnAncientOneSheet(1);
                                            details.add(formatAgentDisplayName(inv.getId()) + " положил врата на лист Йог-Сотота (всего: " + state.getGateTokensOnAncientOneSheet() + "/3)");
                                        }
                                    }
                                }
                                if (!details.isEmpty()) {
                                    String msg = "Расплата Древнего (" + aoName + " — Таящийся у порога): " + String.join("; ", details) + ".";
                                    state.setLastOutcome(msg);
                                    log.add(msg);
                                    if (state.getGateTokensOnAncientOneSheet() >= 3 && state.getStatus() == EhStatus.ONGOING) {
                                        finishGame("defeat", "На листе пробуждённого Йог-Сотота оказалось " + state.getGateTokensOnAncientOneSheet()
                                                + " врат (3 или больше). Сыщики проиграли.");
                                    }
                                }
                            }
                            return;
                        }
                        if ("azathoth".equals(id)) {
                            return;
                        }
                    }

                    // Front-sheet Reckonings per Ancient One cards (azathoth1.png, cthulhu1.png, shub1.png, yog1.png)
                    if ("cthulhu".equals(id)) {
                        // cthulhu1.png: «[Расплата]: Каждый сыщик в морской локации, где нет жетона Древних, кладёт жетон Древних в свою локацию.»
                        if (agents != null) {
                            List<String> placed = new ArrayList<>();
                            for (GamePlayer inv : agents) {
                                if (!isAgentActiveForTurn(inv) || inv.getLocation() == null || locationService == null) {
                                    continue;
                                }
                                boolean isSea = locationService.findById(inv.getLocation())
                                        .map(Location::getSpace)
                                        .map(s -> "sea".equalsIgnoreCase(s.trim()))
                                        .orElse(false);
                                if (isSea && !hasBoardElderTokenAtLocation(inv.getLocation())) {
                                    addBoardElderTokenAtLocation(inv.getLocation());
                                    placed.add(formatAgentDisplayName(inv.getId()) + " (" + resolveLocationDisplayNameRu(inv.getLocation()) + ")");
                                }
                            }
                            if (!placed.isEmpty()) {
                                String msg = "Расплата Древнего (" + aoName + "): жетон Древних выложен в морские локации — " + String.join(", ", placed) + ".";
                                state.setLastOutcome(msg);
                                log.add(msg);
                            }
                        }
                        return;
                    }
                    if ("shub".equals(id)) {
                        // shub1.png: «[Расплата]: Выложите 1 монстра в случайную локацию. Затем, если на поле 10 или больше монстров, повысьте безысходность на 2.»
                        String randomLoc = pickRandomBoardLocationId();
                        String spawnedId = pickRandomNormalMonsterId();
                        if (randomLoc != null && spawnedId != null) {
                            spawnBoardMonster(randomLoc, spawnedId, investigatorCount());
                            int totalMonsters = listActiveBoardMonsters().size();
                            String msg = "Расплата Древнего (" + aoName + "): в локации " + resolveLocationDisplayNameRu(randomLoc)
                                    + " выложен монстр " + resolveMonsterDisplayName(spawnedId) + " (монстров на поле: " + totalMonsters + ").";
                            if (totalMonsters >= 10) {
                                increaseDoomByRule(2, DoomIncreaseSource.OTHER, notes);
                                msg += notes;
                            }
                            state.setLastOutcome(msg);
                            log.add(msg);
                        }
                        return;
                    }
                    if ("yog".equals(id)) {
                        // yog1.png: «[Расплата]: Каждый сыщик в локации с вратами повышает безысходность на 1, если не сбросит 1 заклинание.»
                        if (agents != null) {
                            List<String> details = new ArrayList<>();
                            int doomToAdd = 0;
                            for (GamePlayer inv : agents) {
                                if (!isAgentActiveForTurn(inv) || !hasVisiblePortalAtLocation(inv.getLocation())) {
                                    continue;
                                }
                                if (inv.getSpells() != null && !inv.getSpells().isEmpty()) {
                                    String discarded = inv.getSpells().remove(inv.getSpells().size() - 1);
                                    returnSpellCardToDepo(discarded);
                                    details.add(formatAgentDisplayName(inv.getId()) + " сбросил заклинание");
                                } else {
                                    doomToAdd++;
                                    details.add(formatAgentDisplayName(inv.getId()) + " повышает безысходность");
                                }
                            }
                            if (!details.isEmpty()) {
                                if (doomToAdd > 0) {
                                    increaseDoomByRule(doomToAdd, DoomIncreaseSource.OPEN_GATES, notes);
                                }
                                String msg = "Расплата Древнего (" + aoName + "): " + String.join("; ", details)
                                        + (notes.length() > 0 ? ("." + notes) : ".");
                                state.setLastOutcome(msg);
                                log.add(msg);
                            }
                        }
                        return;
                    }

                    // Azathoth front (azathoth1.png): increase_doom:1
                    ReckoningExecutor executor = reckoningExecutor != null
                            ? reckoningExecutor
                            : new ReckoningExecutor();
                    String reckoning = ao.getReckoning();
                    if (reckoning != null && !reckoning.isBlank()) {
                        int logBefore = log.size();
                        executor.executeAncientOneReckoning(reckoning, createReckoningGameOps(), log);
                        String descRu = describeAncientOneReckoningRu(ao.getId(), reckoning, log.subList(logBefore, log.size()));
                        if (descRu != null && !descRu.isBlank()) {
                            String msg = "Расплата Древнего (" + aoName + "): " + descRu;
                            if (state.getStatus() != EhStatus.FINISHED) {
                                state.setLastOutcome(msg);
                            }
                            log.add(msg);
                        }
                    } else {
                        log.add("reckoning:ancient_one:" + ao.getId() + ":noop");
                    }
                });
    }

    private boolean removeVisiblePortalAtLocation(String locationId) {
        if (locationId == null || state.getVisiblePortals() == null) {
            return false;
        }
        String resolved = resolveBoardLocationId(locationId);
        for (int i = 0; i < state.getVisiblePortals().size(); i++) {
            Portal p = state.getVisiblePortals().get(i);
            if (p != null && resolved != null && resolved.equalsIgnoreCase(resolveBoardLocationId(p.getCityId()))) {
                state.getVisiblePortals().remove(i);
                return true;
            }
        }
        return false;
    }

    private String pickRandomBoardLocationId() {
        List<String> candidates = new ArrayList<>();
        if (locationService != null) {
            for (Location loc : locationService.getLocations()) {
                if (loc != null && loc.getId() != null && !loc.getId().isBlank()) {
                    candidates.add(loc.getId().trim());
                }
            }
        }
        if (candidates.isEmpty()) {
            candidates = List.of("arkham", "london", "rome", "istanbul", "tokyo", "shanghai", "sanfrancisco", "buenosaires", "sydney");
        }
        return candidates.get(new java.security.SecureRandom().nextInt(candidates.size()));
    }

    private String describeAncientOneReckoningRu(String ancientId, String rawReckoning, List<String> added) {
        if (rawReckoning == null) {
            return "";
        }
        String r = rawReckoning.trim().toLowerCase(Locale.ROOT);
        if (r.startsWith("increase_doom")) {
            return "безысходность выросла до " + state.getDoom() + "/" + state.getMaxDoom();
        }
        if (r.startsWith("all_investigators_lose_sanity")) {
            return "все сыщики теряют рассудок";
        }
        if (r.startsWith("all_investigators_lose_health")) {
            return "все сыщики теряют здоровье";
        }
        if (r.contains("advance_omen")) {
            return "жетон знамений сдвинут на " + MysteryRuleEvaluator.omenSymbolRu(state.getCurrentOmen());
        }
        return r;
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

    private void promoteNextConditionReckoningChoice() {
        PendingConditionReckoningChoice next = pendingConditionReckoningChoices.pollFirst();
        activeConditionReckoningChoice = next;
        if (next == null) {
            pendingMythosChoice = null;
            return;
        }
        List<String> optTokens = new ArrayList<>();
        for (String opt : next.options()) {
            if (opt != null && !opt.isBlank()) {
                optTokens.add(RECKONING_CONDITION_PREFIX + opt.trim());
            }
        }
        pendingMythosChoice = MythosPendingChoice.select(next.agentId(), optTokens, List.of());
    }

    private String buildConditionReckoningPromptRu(PendingConditionReckoningChoice choice) {
        String condRu = resolveConditionDisplayNameRu(choice.conditionId());
        String who = formatAgentDisplayName(choice.agentId());
        if (choice.detainedSkillTestRaw() != null && !choice.detainedSkillTestRaw().isBlank()) {
            return "Расплата состояния (" + who + "): " + condRu
                    + " — потратить 1 улику или пройти проверку " + formatSkillGenitiveRu(choice.detainedSkillTestRaw())
                    + " (при провале: " + describeDetainedFailureRu(choice.detainedFailureRaw()) + "), затем сбросить карту.";
        }
        return "Расплата состояния (" + who + "): " + condRu + " - выберите эффект расплаты.";
    }

    private String describeDetainedFailureRu(String failureRaw) {
        if (failureRaw == null || failureRaw.isBlank()) {
            return "негативный эффект";
        }
        List<String> parts = new ArrayList<>();
        for (String part : MythosTextExecutor.splitTopLevel(failureRaw.trim(), '&')) {
            String t = part.trim().toLowerCase(Locale.ROOT);
            if (t.startsWith("lose_health_")) {
                parts.add("потеря " + parseIntSafe(t.substring("lose_health_".length()), 2) + " здоровья");
            } else if (t.startsWith("lose_sanity_")) {
                parts.add("потеря " + parseIntSafe(t.substring("lose_sanity_".length()), 2) + " рассудка");
            } else if (t.startsWith("gain_")) {
                String alias = t.substring("gain_".length()).trim();
                parts.add("состояние " + resolveConditionDisplayNameRu(alias));
            } else if (!t.isBlank()) {
                parts.add(t.replace('_', ' '));
            }
        }
        return parts.isEmpty() ? "негативный эффект" : String.join(" и ", parts);
    }

    private String formatAgentDisplayName(String agentId) {
        GamePlayer a = findAgentById(agentId);
        if (a == null) {
            return agentId != null ? agentId : "?";
        }
        if (a.getInvestigatorId() != null && !a.getInvestigatorId().isBlank()) {
            return resolveLocalizedStaticName(a.getInvestigatorId(), a.getInvestigatorId());
        }
        return a.getNickname() != null && !a.getNickname().isBlank() ? a.getNickname() : a.getId();
    }

    /**
     * Reckoning order (Spec/0_EH_rules.txt L873-874):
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
                    Condition c = resolveCondition(conditionId).orElse(null);
                    if (c == null) {
                        continue;
                    }
                    if (isNonBlank(c.getReckoningchoice()) && c.getReckoningchoice().contains("|")) {
                        List<String> choices = MythosTextExecutor.splitTopLevel(c.getReckoningchoice().trim(), '|');
                        if (choices.size() >= 2) {
                            boolean discardAfter = "discard".equalsIgnoreCase(c.getReckoningfinal());
                            pendingConditionReckoningChoices.addLast(new PendingConditionReckoningChoice(
                                    agent.getId(), c.getId(), c.getName(), choices, discardAfter));
                            log.add("reckoning:condition:" + c.getId() + ":choice_pending:" + agent.getId());
                            continue;
                        }
                    }
                    if (isNonBlank(c.getReckoningtest())
                            && c.getReckoningtest().trim().toLowerCase(Locale.ROOT).startsWith("spend_clue|")
                            && !state.isMythosReckoningForceOnes()
                            && agent.getClues() != null && !agent.getClues().isEmpty()) {
                        String rawTest = c.getReckoningtest().trim();
                        String skillPart = rawTest.substring(rawTest.indexOf('|') + 1).trim();
                        boolean discardAfter = "discard".equalsIgnoreCase(c.getReckoningfinal());
                        pendingConditionReckoningChoices.addLast(new PendingConditionReckoningChoice(
                                agent.getId(),
                                c.getId(),
                                c.getName(),
                                List.of("spend_clue", "test"),
                                discardAfter,
                                skillPart,
                                c.getReckoningfailure()));
                        log.add("reckoning:condition:" + c.getId() + ":detained_choice_pending:" + agent.getId());
                        continue;
                    }
                    int logBefore = log.size();
                    int hpBefore = agent.getCurrentHealth();
                    int sanBefore = agent.getCurrentSanity();
                    int doomBefore = state.getDoom();
                    List<String> condsBefore = new ArrayList<>(agent.getConditionIds());
                    executor.executeConditionReckoning(agent, c, ops, log);
                    List<String> deltaLogs = log.subList(logBefore, log.size());
                    String condSummary = describeConditionReckoningDeltaRu(
                            agent, c, hpBefore, sanBefore, doomBefore, condsBefore, deltaLogs);
                    if (!condSummary.isBlank()) {
                        String msg = "Расплата состояния (" + formatAgentDisplayName(agent.getId()) + "): " + condSummary;
                        state.setLastOutcome(msg);
                        log.add(msg);
                    }
                }
            }
        }
        state.setMythosReckoningForceOnes(false);
        log.add("reckoning");
    }

    private String describeConditionReckoningDeltaRu(
            GamePlayer agent,
            Condition c,
            int hpBefore,
            int sanBefore,
            int doomBefore,
            List<String> condsBefore,
            List<String> deltaLogs) {
        List<String> parts = new ArrayList<>();
        String testSummary = extractConditionReckoningTestSummaryRu(c, deltaLogs);
        if (!testSummary.isBlank()) {
            parts.add(testSummary);
        }
        if (agent.getCurrentHealth() != hpBefore) {
            parts.add("здоровье " + hpBefore + " -> " + agent.getCurrentHealth() + "/" + agent.getMaxHealth());
        }
        if (agent.getCurrentSanity() != sanBefore) {
            parts.add("рассудок " + sanBefore + " -> " + agent.getCurrentSanity() + "/" + agent.getMaxSanity());
        }
        if (state.getDoom() != doomBefore) {
            parts.add("безысходность " + doomBefore + " -> " + state.getDoom() + "/" + state.getMaxDoom());
        }
        List<String> condsNow = agent.getConditionIds() != null ? agent.getConditionIds() : List.of();
        for (String addedCond : condsNow) {
            if (!condsBefore.contains(addedCond)) {
                parts.add("получено " + resolveConditionDisplayNameRu(addedCond));
            }
        }
        for (String removedCond : condsBefore) {
            if (!condsNow.contains(removedCond)) {
                parts.add("сброшено " + resolveConditionDisplayNameRu(removedCond));
            }
        }
        if (parts.isEmpty() && deltaLogs != null && !deltaLogs.isEmpty()) {
            String condRu = resolveConditionDisplayNameRu(c.getId());
            return condRu + " - проверка выполнена (без изменений)";
        }
        if (parts.isEmpty()) {
            return "";
        }
        return resolveConditionDisplayNameRu(c.getId()) + " - " + String.join(", ", parts) + ".";
    }

    private String extractConditionReckoningTestSummaryRu(Condition c, List<String> deltaLogs) {
        if (c == null || deltaLogs == null || deltaLogs.isEmpty()) {
            return "";
        }
        String prefix = "reckoning:condition:" + c.getId() + ":test:";
        for (String line : deltaLogs) {
            if (line == null) {
                continue;
            }
            String t = line.trim();
            if (t.startsWith(prefix)) {
                String rest = t.substring(prefix.length());
                int succIdx = rest.indexOf(":successes=");
                String rawTest = succIdx >= 0 ? rest.substring(0, succIdx) : rest;
                int successes = succIdx >= 0 ? parseIntSafe(rest.substring(succIdx + ":successes=".length()), 0) : 0;
                if (rawTest.contains("|") && rawTest.toLowerCase(Locale.ROOT).startsWith("spend_clue")) {
                    String spentCluePrefix = "reckoning:condition:" + c.getId() + ":spent_clue:";
                    for (String l2 : deltaLogs) {
                        if (l2 != null && l2.trim().startsWith(spentCluePrefix)) {
                            String spentId = l2.trim().substring(spentCluePrefix.length()).trim();
                            return spentId.isBlank() ? "потрачена 1 улика" : ("потрачена улика " + spentId);
                        }
                    }
                    String skillPart = rawTest.substring(rawTest.indexOf('|') + 1).trim();
                    return successes > 0 ? "потрачена 1 улика" : ("проверка " + formatSkillGenitiveRu(skillPart) + " провалена");
                }
                boolean isDieRoll = rawTest.startsWith("die_");
                String testRu = isDieRoll
                        ? "бросок кубика"
                        : ("проверка " + formatSkillGenitiveRu(rawTest));
                if (successes > 0) {
                    return testRu + (isDieRoll ? " пройден" : " пройдена") + " (успехов: " + successes + ")";
                }
                return testRu + (isDieRoll ? " провален" : " провалена") + " (успехов: 0)";
            }
        }
        return "";
    }

    private String formatSkillGenitiveRu(String skillRaw) {
        if (skillRaw == null || skillRaw.isBlank()) {
            return "навыка";
        }
        String s = skillRaw.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("lore")) return s.replaceFirst("lore", "знания");
        if (s.startsWith("influence")) return s.replaceFirst("influence", "влияния");
        if (s.startsWith("observation")) return s.replaceFirst("observation", "наблюдения");
        if (s.startsWith("strength")) return s.replaceFirst("strength", "силы");
        if (s.startsWith("will")) return s.replaceFirst("will", "воли");
        return formatSkillNameRu(skillRaw);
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
            increaseDoomByRule(matchingGates, DoomIncreaseSource.OPEN_GATES, null);
        }
        // Azathoth front sheet (azathoth1.png): «Когда жетон знамений передвигается на зелёное деление круга,
        // повысьте безысходность на 1 за каждый жетон Древних на этом делении.»
        if (!state.isAncientOneAwakened() && isAzathoth() && state.getCurrentOmenTrackIndex() == 0) {
            int elderOnGreen = state.getElderTokensOnGreenOmenSpace();
            if (elderOnGreen > 0) {
                increaseDoomByRule(elderOnGreen, DoomIncreaseSource.OTHER, null);
            }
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
            Portal opened = openOneGateReturningPortal();
            if (opened == null) {
                increaseDoomByRule(1, DoomIncreaseSource.OPEN_GATES, null);
            } else if (opened.getCityId() != null && !opened.getCityId().isBlank()) {
                // Spec/0_EH_rules.txt L913–914: when a gate opens, a monster appears in the same space.
                String monsterId = pickRandomNormalMonsterId();
                spawnBoardMonster(opened.getCityId(), monsterId, Math.max(1, investigatorCount()));
            }
        }
    }

    private boolean openOneGateFromStack() {
        return openOneGateReturningPortal() != null;
    }

    private Portal openOneGateReturningPortal() {
        if (depo == null) {
            return null;
        }
        int maxAttempts = Math.max(1, portalService != null ? portalService.getPortals().size() : 9);
        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            Portal next = depo.acquirePortal();
            if (next == null) {
                return null;
            }
            boolean alreadyVisible = state.getVisiblePortals().stream()
                    .anyMatch(p -> p.getCityId() != null && p.getCityId().equals(next.getCityId()));
            if (alreadyVisible) {
                depo.returnPortal(next);
                continue;
            }
            state.getVisiblePortals().add(next);
            return next;
        }
        return null;
    }

    private void spawnCluesFromMythos(int count) {
        for (int i = 0; i < Math.max(0, count); i++) {
            spawnOneClueToken();
        }
    }

    private void spawnOneClueToken() {
        if (depo == null) {
            return;
        }
        int maxAttempts = Math.max(1, clueService != null ? clueService.getClues().size() : 36);
        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            Clue next = depo.acquireClue();
            if (next == null) {
                return;
            }
            boolean alreadyVisible = state.getVisibleClues().stream()
                    .anyMatch(c -> c.getId() != null && c.getId().equals(next.getId()));
            boolean cityOccupied = next.getCityId() != null && !next.getCityId().isBlank()
                    && state.getVisibleClues().stream()
                    .anyMatch(c -> next.getCityId().equalsIgnoreCase(c.getCityId()));
            if (alreadyVisible || cityOccupied) {
                depo.returnClue(next);
                continue;
            }
            state.getVisibleClues().add(next);
            return;
        }
    }

    private void finishGame(String result, String prompt) {
        String cleanPrompt = prompt != null ? prompt.trim() : "";
        state.setGameResult(result);
        state.setGameEndReasonRu(cleanPrompt);
        state.setLastPrompt(cleanPrompt);
        state.setLastOutcome(cleanPrompt);
        state.appendLog(cleanPrompt);
        pendingGameEndReason = cleanPrompt;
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
        if (players <= 2) {
            return 1;
        }
        if (players <= 4) {
            return 2;
        }
        return 3;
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
                return applyRest(agent);
            case "PREPARE_FOR_TRAVEL":
                return applyPrepareForTravel(agent);
            case "ACQUIRE_ASSET":
                return applyAcquireAssets(agent);
            case ACTION_TRADE:
                return applyTrade(agent);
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

    public void finishAsStopped() {
        if (state.getStatus() == EhStatus.ONGOING) {
            finishGame("stopped", "Game stopped by server.");
        }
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

    public InvestigatorService getInvestigatorService() {
        return this.investigatorService;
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
        this.spellCastingService = new SpellCastingService(
                this.spellService != null ? this.spellService : new SpellService(),
                this.skillCheckService != null ? this.skillCheckService : new SkillCheckService());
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
        this.spellCastingService = new SpellCastingService(
                this.spellService != null ? this.spellService : new SpellService(),
                this.skillCheckService != null ? this.skillCheckService : new SkillCheckService());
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
        state.setLastOutcome(prompt);
        state.appendLog(prompt);
        logger.debug("Agent {} selected action {}", agent.getId(), actionKey);
        if (!InvestigatorLifecycleService.hasAnyActiveInvestigator(agents)) {
            checkAllInvestigatorsDefeated();
            if (!inProgress()) {
                return;
            }
        }
        if (currentTurnActionsTaken >= ACTIONS_PER_TURN) {
            advanceToNextActionInvestigator();
        }
    }

    private void skipRemainingActionsInActionPhase(GamePlayer agent) {
        clearPendingActionPhaseState();
        String who = formatInvestigatorActorName(agent);
        String skipMsg = "Сыщик " + who + " пропустил оставшиеся действия.";
        currentTurnActionsTaken = ACTIONS_PER_TURN;
        currentTurnUsedActions.clear();
        state.setLastSelectedAction(SKIP_ACTIONS);
        state.appendLog(skipMsg);
        logger.debug("Agent {} skipped remaining action-phase actions", agent.getId());
        advanceToNextActionInvestigator();
        if (!inProgress()) {
            return;
        }
        if (roundPart == RoundPart.ENCOUNTERS) {
            String phaseMsg = resolveInteractionText("interaction.encounter.phaseStarted");
            String combined = skipMsg + " " + phaseMsg;
            state.setLastPrompt(combined);
            state.setLastOutcome(combined);
            state.appendLog(phaseMsg);
        } else if (roundPart == RoundPart.MYTHOS) {
            String prev = state.getLastPrompt();
            if (prev != null && !prev.isBlank() && !prev.startsWith("interaction.") && !prev.contains(skipMsg)) {
                state.setLastPrompt(skipMsg + " " + prev);
            }
            state.setLastOutcome(state.getLastPrompt());
        } else {
            state.setLastPrompt(skipMsg);
            state.setLastOutcome(skipMsg);
        }
    }

    private void returnAgentPossessionsToDepo(GamePlayer agent) {
        if (agent == null) {
            return;
        }
        if (agent.getAssets() != null) {
            for (String id : new ArrayList<>(agent.getAssets())) {
                returnAssetCardToDepo(id);
            }
            agent.getAssets().clear();
        }
        if (agent.getSpells() != null) {
            for (String id : new ArrayList<>(agent.getSpells())) {
                returnSpellCardToDepo(id);
            }
            agent.getSpells().clear();
        }
        if (agent.getClues() != null) {
            for (String id : new ArrayList<>(agent.getClues())) {
                returnClueCardToDepo(id);
            }
            agent.getClues().clear();
        }
        if (agent.getConditionIds() != null) {
            for (String id : new ArrayList<>(agent.getConditionIds())) {
                returnConditionCardToDepo(id);
            }
            agent.getConditionIds().clear();
        }
    }

    private void returnAssetCardToDepo(String id) {
        if (id == null || id.isBlank() || depo == null) {
            return;
        }
        String trimmed = id.trim();
        if (trimmed.startsWith("artifact") && artifactService != null) {
            artifactService.getArtifacts().stream()
                    .filter(a -> trimmed.equals(a.getId()))
                    .findFirst()
                    .ifPresent(depo::returnArtifact);
        } else if (assetService != null) {
            assetService.getAssets().stream()
                    .filter(a -> trimmed.equals(a.getId()))
                    .findFirst()
                    .ifPresent(depo::returnAsset);
        }
    }

    private void returnSpellCardToDepo(String id) {
        if (id == null || id.isBlank() || depo == null || spellService == null) {
            return;
        }
        String trimmed = id.trim();
        spellService.getSpells().stream()
                .filter(s -> trimmed.equals(s.getId()))
                .findFirst()
                .ifPresent(depo::returnSpell);
    }

    private void returnClueCardToDepo(String id) {
        if (id == null || id.isBlank() || depo == null || clueService == null) {
            return;
        }
        String trimmed = id.trim();
        clueService.getClues().stream()
                .filter(c -> trimmed.equals(c.getId()))
                .findFirst()
                .ifPresent(depo::returnClue);
    }

    // =========================================================================
    // Stage 2: Action Phase mechanics (Acquire Assets, Trade, Prepare, Conditions)
    //          & Post-Mythos Lead Token / Investigator Replacement
    // =========================================================================

    private boolean canPrepareTravelAt(GamePlayer agent) {
        if (agent == null || locationService == null) {
            return false;
        }
        if (agent.getTickets() != null && agent.getTickets().size() >= 2) {
            return false;
        }
        Location current = locationService.findById(agent.getLocation()).orElse(null);
        if (current == null || !current.isCity()) {
            return false;
        }
        boolean hasTrain = current.getTrain() != null && !current.getTrain().isBlank() && state.getTicketsBankTrain() > 0;
        boolean hasShip = current.getShip() != null && !current.getShip().isBlank() && state.getTicketsBankShip() > 0;
        return hasTrain || hasShip;
    }

    private boolean canAcquireAssetAt(GamePlayer agent) {
        if (agent == null || locationService == null) {
            return false;
        }
        if (state.isMythosReserveForbidden() || state.getReserveAssetIds().isEmpty()) {
            return false;
        }
        Location current = locationService.findById(agent.getLocation()).orElse(null);
        return current != null && current.isCity() && !hasMonstersAtLocation(agent.getLocation());
    }

    private List<GamePlayer> coLocatedTradePartners(GamePlayer agent) {
        if (agent == null || agent.getLocation() == null || agents == null) {
            return List.of();
        }
        String loc = locationService != null ? locationService.resolveBoardLocationId(agent.getLocation()) : agent.getLocation();
        List<GamePlayer> partners = new ArrayList<>();
        for (GamePlayer other : agents) {
            if (other == null || other.getId().equals(agent.getId()) || !isAgentActiveForTurn(other)) {
                continue;
            }
            String otherLoc = locationService != null ? locationService.resolveBoardLocationId(other.getLocation()) : other.getLocation();
            if (Objects.equals(loc, otherLoc)) {
                partners.add(other);
            }
        }
        return partners;
    }

    private List<String> listActionableConditions(GamePlayer agent) {
        if (agent == null || agent.getConditionIds() == null || agent.getConditionIds().isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String condId : agent.getConditionIds()) {
            Condition c = conditionService != null ? conditionService.findById(condId) : null;
            if (c == null) {
                continue;
            }
            String act = c.getAction() != null ? c.getAction().trim().toLowerCase(Locale.ROOT) : "";
            boolean isBlessing = "boon".equalsIgnoreCase(c.getClassification())
                    || "bless".equalsIgnoreCase(c.getName());
            if (!isBlessing && ("local".equals(act) || "gain_bless_curse".equals(act) || "discard".equals(act))) {
                out.add(condId);
            }
        }
        return out;
    }

    private EhDecision buildPrepareTravelChoiceDecision(GamePlayer agent) {
        List<String> opts = new ArrayList<>();
        List<Map<String, Object>> labels = new ArrayList<>();
        opts.add(CANCEL);
        labels.add(mythosOrActionOptionMeta(CANCEL, "Отмена"));
        if (pendingPrepareTravel.canTrain) {
            opts.add(PREPARE_TICKET_PREFIX + "train");
            labels.add(mythosOrActionOptionMeta(PREPARE_TICKET_PREFIX + "train", "Взять билет на поезд"));
        }
        if (pendingPrepareTravel.canShip) {
            opts.add(PREPARE_TICKET_PREFIX + "ship");
            labels.add(mythosOrActionOptionMeta(PREPARE_TICKET_PREFIX + "ship", "Взять билет на корабль"));
        }
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("phase", "prepare_travel_choice");
        ctx.put("currentLocation", agent.getLocation());
        ctx.put("optionLabels", labels);
        putInvestigatorConsoleSnapshot(agent, ctx);
        Interraction interraction = new Interraction(
                "interaction.prepareTravel.title",
                "interaction.prepareTravel.chooseTicket",
                opts,
                ctx);
        state.setActiveAgentId(agent.getId());
        state.setLastPrompt("Подготовка к путешествию: выберите билет на поезд или корабль.");
        return EhDecision.waitForInput(agent.getId(), interraction, NEXT_CYCLE_DELAY_MS);
    }

    private void handlePrepareTravelChoice(GamePlayer agent, String choice) {
        if (CANCEL.equalsIgnoreCase(choice)) {
            pendingPrepareTravel = null;
            state.setLastPrompt("Подготовка к путешествию отменена.");
            state.setLastSelectedAction("CANCEL");
            return;
        }
        String ticket = null;
        if ((PREPARE_TICKET_PREFIX + "train").equalsIgnoreCase(choice) && pendingPrepareTravel.canTrain) {
            ticket = "train";
        } else if ((PREPARE_TICKET_PREFIX + "ship").equalsIgnoreCase(choice) && pendingPrepareTravel.canShip) {
            ticket = "ship";
        } else {
            state.setLastPrompt("Invalid ticket choice.");
            state.setLastSelectedAction("INVALID");
            return;
        }
        String grantNote = grantTravelTicket(agent, ticket);
        pendingPrepareTravel = null;
        String actor = formatInvestigatorActorName(agent);
        completeAction(agent, "PREPARE_FOR_TRAVEL",
                "Сыщик " + actor + " подготовился к путешествию и получил билет " + ("train".equals(ticket) ? "на поезд" : "на корабль") + "." + grantNote);
    }

    private void autoCompletePrepareTravel(GamePlayer agent) {
        if (pendingPrepareTravel == null) {
            return;
        }
        String ticket = pendingPrepareTravel.canTrain ? "train" : "ship";
        grantTravelTicket(agent, ticket);
        pendingPrepareTravel = null;
        String who = formatInvestigatorActorName(agent);
        String contMsg = "Сыщик " + who + " подготовился к путешествию и получил билет "
                + ("train".equals(ticket) ? "на поезд" : "на корабль") + " (таймаут).";
        completeAction(agent, "PREPARE_FOR_TRAVEL", contMsg);
    }

    /** Full implementation of Acquire Assets per {@code Spec/0_EH_rules.txt} L655–712 &amp; {@code Spec/flash-reference.txt} L31–41. */
    private boolean applyAcquireAssets(GamePlayer agent) {
        if (state.isMythosReserveForbidden()) {
            state.setLastPrompt("Нельзя приобретать активы: запрещено активной картой Мифа.");
            return false;
        }
        Location current = locationService.findById(agent.getLocation()).orElse(null);
        if (current == null || !current.isCity()) {
            state.setLastPrompt("Приобретение активов доступно только в городах.");
            return false;
        }
        if (hasMonstersAtLocation(agent.getLocation())) {
            state.setLastPrompt("Нельзя приобретать активы, пока в локации есть монстры.");
            return false;
        }
        if (state.getReserveAssetIds().isEmpty()) {
            state.setLastPrompt("Резерв активов пуст.");
            return false;
        }
        int influencePool = Math.max(1, resolveSkillDiceFor(agent, "influence"));
        SkillCheckService.SkillCheckResult check = rollSkillCheckForAgent(agent, "influence", influencePool);
        int successes = computeAcquireAssetSuccesses(agent, check);
        boolean hasDebt = hasConditionNamed(agent, "debt");
        boolean hasFineClothes = agent.getAssets() != null && agent.getAssets().contains("asset03");
        if (hasFineClothes) {
            long sixes = check.rolls().stream().filter(r -> r == 6).count();
            successes += (int) sixes; // Fine Clothes: each 6 counts as 2 successes
        }
        pendingAcquireAsset = new PendingAcquireAsset(agent.getId(), successes, !hasDebt);
        String acqPrompt = "Приобретение активов: проверка влияния, броски=" + check.rolls()
                + ", успехов=" + pendingAcquireAsset.remainingBudget + ".";
        state.setLastPrompt(acqPrompt);
        state.setLastOutcome(acqPrompt);
        state.appendLog(acqPrompt);
        return true;
    }

    private int computeAcquireAssetSuccesses(GamePlayer agent, SkillCheckService.SkillCheckResult check) {
        return check.successes();
    }

    private boolean hasConditionNamed(GamePlayer agent, String name) {
        if (agent == null || agent.getConditionIds() == null || name == null) {
            return false;
        }
        for (String id : agent.getConditionIds()) {
            if (id != null && id.equalsIgnoreCase(name)) {
                return true;
            }
            Condition c = conditionService != null ? conditionService.findById(id) : null;
            if (c != null && c.getName() != null && c.getName().equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    private EhDecision buildAcquireAssetDecision(GamePlayer agent) {
        List<String> opts = new ArrayList<>();
        List<Map<String, Object>> optionLabels = new ArrayList<>();
        PendingAcquireAsset pending = pendingAcquireAsset;
        if (pending.creditAvailable && !pending.creditTaken) {
            opts.add(ACQUIRE_ASSET_CREDIT);
            optionLabels.add(mythosOrActionOptionMeta(
                    ACQUIRE_ASSET_CREDIT,
                    "Взять кредит (+2 успеха, взять состояние Долг)"));
        }
        List<Map<String, Object>> affordable = new ArrayList<>();
        List<Map<String, Object>> reserveDetails = new ArrayList<>();
        for (String assetId : state.getReserveAssetIds()) {
            int cost = resolveAssetCost(assetId);
            String assetName = resolveAssetShortNameRu(assetId);
            String assetDesc = resolveAssetDescriptionRu(assetId);
            Map<String, Object> rMeta = new LinkedHashMap<>();
            rMeta.put("id", assetId);
            rMeta.put("name", assetName);
            rMeta.put("cost", cost);
            rMeta.put("description", assetDesc);
            reserveDetails.add(rMeta);

            if (cost <= pending.remainingBudget && !pending.purchasedIds.contains(assetId)) {
                String buyOpt = ACQUIRE_ASSET_BUY_PREFIX + assetId;
                opts.add(buyOpt);
                String buyLabel = "Купить: " + assetName + " (" + assetId + ", цена " + cost + ")"
                        + (assetDesc != null && !assetDesc.isBlank() ? " - " + assetDesc : "");
                optionLabels.add(mythosOrActionOptionMeta(buyOpt, buyLabel));
                Map<String, Object> meta = new HashMap<>();
                meta.put("id", assetId);
                meta.put("name", assetName);
                meta.put("cost", cost);
                affordable.add(meta);
            }
        }
        if (pending.purchasedIds.isEmpty()) {
            for (String assetId : state.getReserveAssetIds()) {
                if (!pending.purchasedIds.contains(assetId)) {
                    String discardOpt = ACQUIRE_ASSET_DISCARD_PREFIX + assetId;
                    opts.add(discardOpt);
                    int cost = resolveAssetCost(assetId);
                    String assetName = resolveAssetShortNameRu(assetId);
                    optionLabels.add(mythosOrActionOptionMeta(
                            discardOpt,
                            "Сбросить из резерва (если не покупаете карты): " + assetName + " (" + assetId + ", цена " + cost + ")"));
                }
            }
        }
        opts.add(ACQUIRE_ASSET_DONE);
        optionLabels.add(mythosOrActionOptionMeta(ACQUIRE_ASSET_DONE, "Завершить приобретение активов"));

        Map<String, Object> ctx = new HashMap<>();
        ctx.put("phase", "acquire_asset");
        ctx.put("remainingBudget", pending.remainingBudget);
        ctx.put("creditAvailable", pending.creditAvailable && !pending.creditTaken);
        ctx.put("reserveAssetIds", new ArrayList<>(state.getReserveAssetIds()));
        ctx.put("reserveDetails", reserveDetails);
        ctx.put("affordableAssets", affordable);
        ctx.put("acquireOptionLabels", optionLabels);
        putInvestigatorConsoleSnapshot(agent, ctx);
        Interraction interraction = new Interraction(
                "interaction.acquireAsset.title",
                "interaction.acquireAsset.choose",
                opts,
                ctx);
        state.setActiveAgentId(agent.getId());
        state.setLastPrompt("Приобретение активов (осталось успехов: " + pending.remainingBudget + ").");
        return EhDecision.waitForInput(agent.getId(), interraction, NEXT_CYCLE_DELAY_MS);
    }

    private void handleAcquireAssetChoice(GamePlayer agent, String choice) {
        PendingAcquireAsset pending = pendingAcquireAsset;
        if (pending == null) {
            return;
        }
        if (ACQUIRE_ASSET_CREDIT.equalsIgnoreCase(choice) && pending.creditAvailable && !pending.creditTaken) {
            pending.creditTaken = true;
            pending.remainingBudget += 2;
            List<String> debtPool = conditionService != null ? conditionService.getConditionIdsByName("debt") : List.of();
            if (!debtPool.isEmpty() && !hasConditionNamed(agent, "debt")) {
                String debtId = debtPool.get(new java.security.SecureRandom().nextInt(debtPool.size()));
                agent.getConditionIds().add(debtId);
            }
            String creditMsg = "Взято состояние Долг (+2 успеха для приобретения активов). Осталось успехов: "
                    + pending.remainingBudget + ".";
            state.setLastPrompt(creditMsg);
            state.setLastOutcome(creditMsg);
            state.setLastSelectedAction(choice);
            return;
        }
        if (choice.regionMatches(true, 0, ACQUIRE_ASSET_BUY_PREFIX, 0, ACQUIRE_ASSET_BUY_PREFIX.length())) {
            String assetId = choice.substring(ACQUIRE_ASSET_BUY_PREFIX.length()).trim();
            if (!state.getReserveAssetIds().contains(assetId)) {
                state.setLastPrompt("Актив отсутствует в резерве.");
                state.setLastSelectedAction("INVALID");
                return;
            }
            if (cardEffectService != null && CardEffectService.isAllyId(assetId) && !cardEffectService.canGainAlly(agent)) {
                state.setLastPrompt("Нельзя иметь больше 4 союзников одновременно.");
                state.setLastSelectedAction("INVALID");
                return;
            }
            int cost = resolveAssetCost(assetId);
            if (cost > pending.remainingBudget) {
                state.setLastPrompt("Недостаточно оставшихся успехов для покупки " + resolveAssetDisplayNameRu(assetId)
                        + " (цена " + cost + ").");
                state.setLastSelectedAction("INVALID");
                return;
            }
            state.getReserveAssetIds().remove(assetId);
            pending.remainingBudget -= cost;
            pending.purchasedIds.add(assetId);
            if (agent.getAssets() != null && !agent.getAssets().contains(assetId)) {
                agent.getAssets().add(assetId);
            }
            StringBuilder immNotes = new StringBuilder();
            if (cardEffectService != null) {
                cardEffectService.applyImmediateServiceAsset(agent, assetId, state, immNotes);
            }
            state.setLastPrompt("Приобретён актив: " + resolveAssetDisplayNameRu(assetId)
                    + " (цена " + cost + ")." + immNotes);
            state.setLastSelectedAction(choice);
            if (!hasMoreAffordableReserveAsset(pending)) {
                finishAcquireAssetAction(agent);
            }
            return;
        }
        if (choice.regionMatches(true, 0, ACQUIRE_ASSET_DISCARD_PREFIX, 0, ACQUIRE_ASSET_DISCARD_PREFIX.length())
                && pending.purchasedIds.isEmpty()) {
            String assetId = choice.substring(ACQUIRE_ASSET_DISCARD_PREFIX.length()).trim();
            if (!state.getReserveAssetIds().remove(assetId)) {
                state.setLastPrompt("Актив отсутствует в резерве.");
                state.setLastSelectedAction("INVALID");
                return;
            }
            returnAssetCardToDepo(assetId);
            pending.discardedId = assetId;
            state.setLastPrompt("Сброшен из резерва: " + resolveAssetDisplayNameRu(assetId) + ".");
            state.setLastSelectedAction(choice);
            finishAcquireAssetAction(agent);
            return;
        }
        if (ACQUIRE_ASSET_DONE.equalsIgnoreCase(choice) || CANCEL.equalsIgnoreCase(choice)) {
            finishAcquireAssetAction(agent);
            return;
        }
        state.setLastPrompt("Неверный вариант приобретения активов.");
        state.setLastSelectedAction("INVALID");
    }

    private boolean hasMoreAffordableReserveAsset(PendingAcquireAsset pending) {
        for (String assetId : state.getReserveAssetIds()) {
            if (!pending.purchasedIds.contains(assetId) && resolveAssetCost(assetId) <= pending.remainingBudget) {
                return true;
            }
        }
        return false;
    }

    private void finishAcquireAssetAction(GamePlayer agent) {
        PendingAcquireAsset pending = pendingAcquireAsset;
        pendingAcquireAsset = null;
        refillAssetReserve();
        String who = formatInvestigatorActorName(agent);
        String summary;
        if (pending != null && !pending.purchasedIds.isEmpty()) {
            String acquiredNames = pending.purchasedIds.stream()
                    .map(this::resolveAssetDisplayNameRu)
                    .reduce((a, b) -> a + ", " + b)
                    .orElse("");
            summary = who + " приобрёл активы: " + acquiredNames + ". Резерв пополнен ("
                    + state.getReserveAssetIds().size() + ").";
        } else if (pending != null && pending.discardedId != null && !pending.discardedId.isBlank()) {
            summary = who + " сбросил из резерва: " + resolveAssetDisplayNameRu(pending.discardedId)
                    + ". Резерв пополнен (" + state.getReserveAssetIds().size() + ").";
        } else {
            summary = who + " завершил приобретение активов без покупок и сбросов. Резерв: "
                    + state.getReserveAssetIds().size() + ".";
        }
        emitActionCompleted(agent, "ACQUIRE_ASSET");
        completeAction(agent, "ACQUIRE_ASSET", summary);
    }

    private void refillAssetReserve() {
        if (depo == null) {
            return;
        }
        int guard = 0;
        while (state.getReserveAssetIds().size() < RESERVE_ASSET_COUNT && guard < 64) {
            guard++;
            Asset drawn = depo.acquireAsset();
            if (drawn == null) {
                break;
            }
            String id = drawn.getId();
            if (id == null || id.isBlank() || state.getReserveAssetIds().contains(id)) {
                continue;
            }
            state.getReserveAssetIds().add(id.trim());
        }
    }

    private int resolveAssetCost(String assetId) {
        if (assetId == null || assetService == null) {
            return 1;
        }
        return assetService.getAssets().stream()
                .filter(a -> assetId.equals(a.getId()))
                .findFirst()
                .map(Asset::getCost)
                .orElse(1);
    }

    private String resolveAssetName(String assetId) {
        if (assetId == null || assetService == null) {
            return String.valueOf(assetId);
        }
        return assetService.getAssets().stream()
                .filter(a -> assetId.equals(a.getId()))
                .findFirst()
                .map(Asset::getName)
                .orElse(assetId);
    }

    /** Full implementation of Trade action per {@code Spec/0_EH_rules.txt} L613–618 &amp; {@code Spec/flash-reference.txt} L19–22. */
    private boolean applyTrade(GamePlayer agent) {
        List<GamePlayer> partners = coLocatedTradePartners(agent);
        if (partners.isEmpty()) {
            state.setLastPrompt("В этой локации нет другого сыщика для обмена.");
            return false;
        }
        pendingTrade = new PendingTrade(agent.getId(), partners.size() == 1 ? partners.get(0).getId() : null);
        state.setLastPrompt("Обмен: выберите сыщика и предметы для передачи.");
        return true;
    }

    private EhDecision buildTradeDecision(GamePlayer agent) {
        List<String> opts = new ArrayList<>();
        opts.add(CANCEL);
        List<Map<String, Object>> itemsMeta = new ArrayList<>();
        if (pendingTrade.partnerId == null) {
            for (GamePlayer partner : coLocatedTradePartners(agent)) {
                opts.add(TRADE_PARTNER_PREFIX + partner.getId());
                itemsMeta.add(Map.of("agentId", partner.getId(), "nickname",
                        partner.getNickname() != null ? partner.getNickname() : partner.getId()));
            }
        } else {
            GamePlayer partner = findAgentById(pendingTrade.partnerId);
            if (partner == null || !isAgentActiveForTurn(partner)) {
                pendingTrade = null;
                completeAction(agent, ACTION_TRADE, "Trade partner no longer available.");
                return EhDecision.autoProgress(NEXT_CYCLE_DELAY_MS);
            }
            opts.add(TRADE_DONE);
            addTradeItemOptions(opts, agent, TRADE_GIVE_PREFIX);
            addTradeItemOptions(opts, partner, TRADE_TAKE_PREFIX);
            itemsMeta.add(Map.of("partnerId", partner.getId(), "partnerName",
                    partner.getNickname() != null ? partner.getNickname() : partner.getId()));
        }
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("phase", "trade");
        ctx.put("partnerId", pendingTrade.partnerId);
        ctx.put("tradeInfo", itemsMeta);
        putInvestigatorConsoleSnapshot(agent, ctx);
        Interraction interraction = new Interraction(
                "interaction.trade.title",
                "interaction.trade.choose",
                opts,
                ctx);
        state.setActiveAgentId(agent.getId());
        state.setLastPrompt(interraction.getPrompt());
        return EhDecision.waitForInput(agent.getId(), interraction, NEXT_CYCLE_DELAY_MS);
    }

    private void addTradeItemOptions(List<String> opts, GamePlayer source, String prefix) {
        if (source.getAssets() != null) {
            for (String id : source.getAssets()) {
                opts.add(prefix + "asset:" + id);
            }
        }
        if (source.getClues() != null) {
            for (String id : source.getClues()) {
                opts.add(prefix + "clue:" + id);
            }
        }
        if (source.getSpells() != null) {
            for (String id : source.getSpells()) {
                opts.add(prefix + "spell:" + id);
            }
        }
        if (source.getTickets() != null) {
            for (String t : source.getTickets()) {
                opts.add(prefix + "ticket:" + t);
            }
        }
    }

    private void handleTradeChoice(GamePlayer agent, String choice) {
        if (CANCEL.equalsIgnoreCase(choice) || TRADE_DONE.equalsIgnoreCase(choice)) {
            pendingTrade = null;
            emitActionCompleted(agent, ACTION_TRADE);
            completeAction(agent, ACTION_TRADE, "Сыщик " + formatAgentDisplayName(agent.getId()) + " завершил обмен.");
            return;
        }
        if (pendingTrade.partnerId == null) {
            if (choice.regionMatches(true, 0, TRADE_PARTNER_PREFIX, 0, TRADE_PARTNER_PREFIX.length())) {
                String pid = choice.substring(TRADE_PARTNER_PREFIX.length()).trim();
                boolean valid = coLocatedTradePartners(agent).stream().anyMatch(p -> p.getId().equals(pid));
                if (!valid) {
                    state.setLastPrompt("Неверный выбор партнёра для обмена.");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                pendingTrade.partnerId = pid;
                state.setLastSelectedAction(choice);
                return;
            }
            state.setLastPrompt("Выберите сыщика для обмена.");
            state.setLastSelectedAction("INVALID");
            return;
        }
        GamePlayer partner = findAgentById(pendingTrade.partnerId);
        if (partner == null) {
            pendingTrade = null;
            completeAction(agent, ACTION_TRADE, "Партнёр по обмену покинул локацию.");
            return;
        }
        boolean give = choice.regionMatches(true, 0, TRADE_GIVE_PREFIX, 0, TRADE_GIVE_PREFIX.length());
        boolean take = choice.regionMatches(true, 0, TRADE_TAKE_PREFIX, 0, TRADE_TAKE_PREFIX.length());
        if (!give && !take) {
            state.setLastPrompt("Неверный выбор предмета для обмена.");
            state.setLastSelectedAction("INVALID");
            return;
        }
        String payload = choice.substring((give ? TRADE_GIVE_PREFIX : TRADE_TAKE_PREFIX).length());
        int colon = payload.indexOf(':');
        if (colon <= 0 || colon >= payload.length() - 1) {
            state.setLastPrompt("Неверный формат предмета обмена.");
            state.setLastSelectedAction("INVALID");
            return;
        }
        String kind = payload.substring(0, colon).trim().toLowerCase(Locale.ROOT);
        String itemId = payload.substring(colon + 1).trim();
        GamePlayer from = give ? agent : partner;
        GamePlayer to = give ? partner : agent;
        if (transferTradeItem(from, to, kind, itemId)) {
            String msg = "Передано (" + kind + ") '" + itemId + "' от " + from.getId() + " к " + to.getId() + ".";
            state.setLastPrompt(msg);
            state.appendLog(msg);
            state.setLastSelectedAction(choice);
        } else {
            state.setLastPrompt("Предмет недоступен для обмена.");
            state.setLastSelectedAction("INVALID");
        }
    }

    private boolean transferTradeItem(GamePlayer from, GamePlayer to, String kind, String itemId) {
        return switch (kind) {
            case "asset" -> {
                if (from.getAssets() != null && from.getAssets().remove(itemId)) {
                    to.getAssets().add(itemId);
                    yield true;
                }
                yield false;
            }
            case "clue" -> {
                if (from.getClues() != null && !from.getClues().isEmpty()
                        && (itemId.isEmpty() || from.getClues().contains(itemId))) {
                    String actual = itemId.isEmpty() ? from.getClues().get(0) : itemId;
                    from.getClues().remove(actual);
                    to.getClues().add(actual);
                    yield true;
                }
                yield false;
            }
            case "spell" -> {
                if (from.getSpells() != null && from.getSpells().remove(itemId)) {
                    to.getSpells().add(itemId);
                    yield true;
                }
                yield false;
            }
            case "ticket" -> {
                if (from.getTickets() != null && from.getTickets().remove(itemId) && to.getTickets().size() < 2) {
                    to.getTickets().add(itemId);
                    yield true;
                }
                yield false;
            }
            default -> false;
        };
    }

    private EhDecision buildConditionActionDecision(GamePlayer agent) {
        List<String> opts = new ArrayList<>();
        List<Map<String, Object>> labels = new ArrayList<>();
        opts.add(CANCEL);
        labels.add(mythosOrActionOptionMeta(CANCEL, "Отмена"));
        for (String condId : pendingConditionAction.candidateConditionIds()) {
            String opt = CONDITION_ACTION_PREFIX + condId;
            opts.add(opt);
            labels.add(mythosOrActionOptionMeta(opt, "Выполнить действие: " + resolveConditionDisplayNameRu(condId)));
        }
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("phase", "condition_action");
        ctx.put("candidateConditions", pendingConditionAction.candidateConditionIds());
        ctx.put("optionLabels", labels);
        putInvestigatorConsoleSnapshot(agent, ctx);
        Interraction interraction = new Interraction(
                "interaction.conditionAction.title",
                "interaction.conditionAction.choose",
                opts,
                ctx);
        state.setActiveAgentId(agent.getId());
        state.setLastPrompt("Выберите состояние для выполнения особого действия.");
        return EhDecision.waitForInput(agent.getId(), interraction, NEXT_CYCLE_DELAY_MS);
    }

    private void castActionPhaseSpell(GamePlayer agent, String spellId) {
        if (currentTurnActionsTaken >= ACTIONS_PER_TURN) {
            state.setLastPrompt("Нет оставшихся действий в этом ходу.");
            state.setLastSelectedAction("NO_ACTIONS_LEFT");
            return;
        }
        if (agent.getSpells() == null || !agent.getSpells().contains(spellId) || spellCastingService == null) {
            state.setLastPrompt("Заклинание " + resolveSpellDisplayNameRu(spellId) + " отсутствует в руке.");
            state.setLastSelectedAction("INVALID");
            return;
        }
        com.eldritch.game.Spell spell = spellService != null ? spellService.findById(spellId) : null;
        if (spell == null || !"action".equalsIgnoreCase(spell.getPhase())) {
            state.setLastPrompt("Заклинание " + resolveSpellDisplayNameRu(spellId) + " нельзя разыграть в фазе действий.");
            state.setLastSelectedAction("INVALID");
            return;
        }
        SpellCastingService.SpellTestSpec spec = SpellCastingService.parseSpellTest(spell.getTest());
        int baseDice = Math.max(1, resolveSkillDiceFor(agent, spec.skill()));
        boolean alreadyFlipped = agent.getFlippedSpellIds() != null && agent.getFlippedSpellIds().contains(spellId);
        SpellCastingService.SpellCastOutcome outcome = spellCastingService.castSpell(
                agent, spellId, "action", baseDice, agent.getCurrentHealth(), agent.getCurrentSanity(), alreadyFlipped);
        if (outcome.flippedNow() && agent.getFlippedSpellIds() != null && !agent.getFlippedSpellIds().contains(spellId)) {
            agent.getFlippedSpellIds().add(spellId);
        }
        if (outcome.castSucceeded()) {
            applyActionSpellEffects(agent, outcome.appliedEffects(), outcome.castSuccesses());
        }
        completeAction(agent, CAST_SPELL_PREFIX + spellId, outcome.summary());
    }

    private void applyActionSpellEffects(GamePlayer agent, List<String> effects, int successes) {
        if (effects == null) {
            return;
        }
        StringBuilder notes = new StringBuilder();
        for (String eff : effects) {
            String low = eff != null ? eff.toLowerCase(Locale.ROOT) : "";
            if (low.contains("gain_asset")) {
                int budget = Math.max(1, successes);
                for (String reserveId : new ArrayList<>(state.getReserveAssetIds())) {
                    if (budget <= 0) {
                        break;
                    }
                    int cost = resolveAssetCost(reserveId);
                    if (cost <= budget && agent.getAssets() != null && !agent.getAssets().contains(reserveId)) {
                        state.getReserveAssetIds().remove(reserveId);
                        agent.getAssets().add(reserveId);
                        budget -= cost;
                        notes.append(" Получен актив из резерва: ").append(resolveAssetDisplayNameRu(reserveId)).append(".");
                    }
                }
                refillAssetReserve();
            } else if ("gain_clue".equals(low)) {
                applyRandomInvestigatorClue(agent, notes);
            }
        }
        if (!notes.isEmpty()) {
            state.setLastPrompt(state.getLastPrompt() + notes);
            state.appendLog(notes.toString());
        }
    }

    private void activateComponentActionCard(GamePlayer agent, String cardId) {
        if (currentTurnActionsTaken >= ACTIONS_PER_TURN) {
            state.setLastPrompt("Нет оставшихся действий в этом ходу.");
            state.setLastSelectedAction("NO_ACTIONS_LEFT");
            return;
        }
        if (cardEffectService == null) {
            state.setLastPrompt("Действия карт недоступны.");
            state.setLastSelectedAction("INVALID");
            return;
        }
        if (agent.getUsedComponentActionsThisRound().contains(cardId)) {
            state.setLastPrompt("Действие карты " + cardId + " уже использовано в этом раунде.");
            state.setLastSelectedAction("DUPLICATE_ACTION");
            return;
        }
        StringBuilder notes = new StringBuilder();
        if (!cardEffectService.executeComponentAction(agent, cardId, state, agents, depo, notes)) {
            state.setLastPrompt("У карты " + cardId + " нет активного действия.");
            state.setLastSelectedAction("INVALID");
            return;
        }
        agent.getUsedComponentActionsThisRound().add(cardId);
        completeAction(agent, COMPONENT_ACTION_PREFIX + cardId, "Действие карты (" + cardId + "):" + notes);
    }

    private void handleConditionActionChoice(GamePlayer agent, String choice) {
        if (CANCEL.equalsIgnoreCase(choice)) {
            pendingConditionAction = null;
            state.setLastPrompt("Действие состояния отменено.");
            state.setLastSelectedAction("CANCEL");
            return;
        }
        if (!choice.regionMatches(true, 0, CONDITION_ACTION_PREFIX, 0, CONDITION_ACTION_PREFIX.length())) {
            state.setLastPrompt("Неверный выбор действия состояния.");
            state.setLastSelectedAction("INVALID");
            return;
        }
        String condId = choice.substring(CONDITION_ACTION_PREFIX.length()).trim();
        if (!pendingConditionAction.candidateConditionIds().contains(condId)) {
            state.setLastPrompt("Это состояние недоступно для действия.");
            state.setLastSelectedAction("INVALID");
            return;
        }
        pendingConditionAction = null;
        executeConditionAction(agent, condId);
        completeAction(agent, ACTION_SPECIAL, state.getLastPrompt());
    }

    private boolean executeConditionAction(GamePlayer agent, String condId) {
        Condition c = conditionService != null ? conditionService.findById(condId) : null;
        if (c == null || !agent.getConditionIds().contains(condId)) {
            state.setLastPrompt("Состояние " + condId + " отсутствует в руке.");
            return false;
        }
        String act = c.getAction() != null ? c.getAction().trim().toLowerCase(Locale.ROOT) : "";
        if ("local".equals(act) || "discard".equals(act)) {
            String test = c.getBasetest() != null && !c.getBasetest().isBlank() ? c.getBasetest().trim().toLowerCase(Locale.ROOT) : "influence";
            int pool = Math.max(1, resolveSkillDiceFor(agent, test));
            SkillCheckService.SkillCheckResult check = rollSkillCheckForAgent(agent, test, pool);
            boolean passed = check.successes() >= 1;
            String condRu = resolveConditionDisplayNameRu(condId);
            if (passed && c.getBasesuccess() != null && c.getBasesuccess().toLowerCase(Locale.ROOT).contains("discard")) {
                agent.getConditionIds().remove(condId);
                returnConditionCardToDepo(condId);
                String msg = "Действие состояния (" + condRu + "): проверка " + formatSkillNameRu(test)
                        + " пройдена (" + check.rolls() + "), состояние сброшено.";
                state.setLastPrompt(msg);
                state.setLastOutcome(msg);
            } else {
                String msg = "Действие состояния (" + condRu + "): проверка " + formatSkillNameRu(test)
                        + " (" + check.rolls() + ") - " + (passed ? "успех, состояние остаётся" : "провал, состояние остаётся") + ".";
                state.setLastPrompt(msg);
                state.setLastOutcome(msg);
            }
            return true;
        }
        if ("gain_bless_curse".equals(act)) {
            String baseSuccess = c.getBasesuccess() != null ? c.getBasesuccess().toLowerCase(Locale.ROOT) : "discard";
            String baseFailure = c.getBasefailure() != null ? c.getBasefailure().toLowerCase(Locale.ROOT) : "";
            agent.getConditionIds().remove(condId);
            returnConditionCardToDepo(condId);
            if ("flip".equals(baseSuccess) || "flip".equals(baseFailure)) {
                boolean wasBless = "bless".equalsIgnoreCase(c.getName()) || "boon".equalsIgnoreCase(c.getClassification());
                String targetName = wasBless ? "bless" : "cursed";
                String targetRu = wasBless ? "Благословение" : "Проклятие";
                pickRandomConditionByKey(agent, targetName, new StringBuilder());
                String msg = "Состояние " + resolveConditionDisplayNameRu(condId) + " заменено на " + targetRu + ".";
                state.setLastPrompt(msg);
                state.setLastOutcome(msg);
            } else {
                String msg = "Сброшено состояние " + resolveConditionDisplayNameRu(condId) + " действием.";
                state.setLastPrompt(msg);
                state.setLastOutcome(msg);
            }
            return true;
        }
        return false;
    }

    // --- Post-Mythos Replacement & Lead Token Transfer (Spec/0_EH_rules.txt L570-572, L1462-1469) ---

    private void preparePostMythosPhaseTransitions() {
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }
        checkAllInvestigatorsDefeated();
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }
        pendingReplacementAgentIds.clear();
        pendingLeadTokenChoice = null;

        // Ancient One awakened -> defeated/devoured investigators are permanently eliminated (0_EH_rules.txt L1617-1619)
        if (state.isAncientOneAwakened()) {
            for (GamePlayer agent : agents) {
                if (agent != null && agent.isDefeated() && !agent.isEliminated()) {
                    agent.setEliminated(true);
                    state.appendLog("Сыщик " + formatInvestigatorActorName(agent) + " окончательно выбыл из игры (Древний пробудился).");
                }
            }
            checkAllInvestigatorsDefeated();
            return;
        }

        // Otherwise queue defeated seats to pick new investigators (0_EH_rules.txt L1462-1469)
        for (GamePlayer agent : agents) {
            if (agent != null && agent.isDefeated() && !agent.isEliminated()) {
                List<InvestigatorTemplate> avail = InvestigatorLifecycleService.availableReplacementTemplates(
                        agent, agents, investigatorService);
                if (!avail.isEmpty()) {
                    if (!pendingReplacementAgentIds.contains(agent.getId())) {
                        pendingReplacementAgentIds.add(agent.getId());
                    }
                } else {
                    // No free investigator left in roster -> seat eliminated
                    agent.setEliminated(true);
                    state.appendLog("Свободных сыщиков не осталось; место " + formatAgentDisplayName(agent.getId()) + " выбыло из игры.");
                }
            }
        }
        checkAllInvestigatorsDefeated();
        if (pendingReplacementAgentIds.isEmpty()) {
            prepareLeadTokenChoiceIfNeeded();
        }
    }

    private void prepareLeadTokenChoiceIfNeeded() {
        List<GamePlayer> eligible = new ArrayList<>();
        for (GamePlayer a : agents) {
            if (isAgentActiveForTurn(a)) {
                eligible.add(a);
            }
        }
        if (eligible.size() <= 1) {
            if (eligible.size() == 1) {
                state.setLeadAgentId(eligible.get(0).getId());
            }
            pendingLeadTokenChoice = null;
            return;
        }
        GamePlayer lead = leadInvestigator();
        if (lead != null && isAgentActiveForTurn(lead)) {
            pendingLeadTokenChoice = new PendingLeadTokenChoice(lead.getId());
        } else {
            state.setLeadAgentId(eligible.get(0).getId());
            pendingLeadTokenChoice = null;
        }
    }

    private boolean hasPendingPostMythosChoice() {
        return !pendingReplacementAgentIds.isEmpty() || pendingLeadTokenChoice != null;
    }

    private EhDecision buildReplacementInvestigatorDecision() {
        String seatId = pendingReplacementAgentIds.peek();
        GamePlayer seat = findAgentById(seatId);
        List<InvestigatorTemplate> avail = InvestigatorLifecycleService.availableReplacementTemplates(
                seat, agents, investigatorService);
        List<String> opts = new ArrayList<>();
        List<Map<String, Object>> labels = new ArrayList<>();
        for (InvestigatorTemplate t : avail) {
            String optId = REPLACE_INVESTIGATOR_PREFIX + t.getId();
            opts.add(optId);
            String name = resolveLocalizedStaticName(t.getId(), t.getId());
            String locName = resolveLocationDisplayNameRu(
                    locationService != null ? locationService.resolveBoardLocationId(t.getLocation()) : t.getLocation());
            labels.add(mythosOrActionOptionMeta(optId, name + " (" + t.getId() + ", старт: " + locName + ")"));
        }
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("phase", "replace_investigator");
        ctx.put("candidates", avail.stream().map(InvestigatorTemplate::getId).toList());
        ctx.put("replacementLabels", labels);
        putInvestigatorConsoleSnapshot(seat, ctx);
        Interraction interraction = new Interraction(
                "interaction.replaceInvestigator.title",
                "interaction.replaceInvestigator.choose",
                opts,
                ctx);
        state.setActiveAgentId(seatId);
        state.setLastPrompt("Ваш сыщик побеждён - в конце фазы Мифа выберите нового свободного сыщика.");
        return EhDecision.waitForInput(seatId, interraction, NEXT_CYCLE_DELAY_MS);
    }

    private void handleReplacementInvestigatorChoice(GamePlayer agent, String choice) {
        if (!choice.regionMatches(true, 0, REPLACE_INVESTIGATOR_PREFIX, 0, REPLACE_INVESTIGATOR_PREFIX.length())) {
            state.setLastPrompt("Invalid replacement investigator choice.");
            state.setLastSelectedAction("INVALID");
            return;
        }
        String newInvId = choice.substring(REPLACE_INVESTIGATOR_PREFIX.length()).trim();
        List<InvestigatorTemplate> avail = InvestigatorLifecycleService.availableReplacementTemplates(
                agent, agents, investigatorService);
        boolean valid = avail.stream().anyMatch(t -> newInvId.equals(t.getId()));
        if (!valid) {
            state.setLastPrompt("Investigator " + newInvId + " is not available.");
            state.setLastSelectedAction("INVALID");
            return;
        }
        StringBuilder notes = new StringBuilder();
        InvestigatorLifecycleService.replaceInvestigator(
                agent, newInvId, state, investigatorService, null, depo, notes);
        String replaceMsg = "Вместо побеждённого сыщика в игру вступает "
                + resolveLocalizedStaticName(newInvId, newInvId)
                + " (" + newInvId + ", локация: " + resolveLocationDisplayNameRu(agent.getLocation()) + ").";
        state.setLastPrompt(replaceMsg);
        state.setLastOutcome(replaceMsg);
        state.appendLog(replaceMsg);
        pendingReplacementAgentIds.poll();
        state.setLastSelectedAction(choice);
        if (pendingReplacementAgentIds.isEmpty()) {
            prepareLeadTokenChoiceIfNeeded();
            if (!hasPendingPostMythosChoice()) {
                startNextRoundAfterMythos();
            }
        }
    }

    private void autoReplaceNextDefeatedInvestigator() {
        String seatId = pendingReplacementAgentIds.poll();
        GamePlayer seat = findAgentById(seatId);
        if (seat != null) {
            List<InvestigatorTemplate> avail = InvestigatorLifecycleService.availableReplacementTemplates(
                    seat, agents, investigatorService);
            if (!avail.isEmpty()) {
                String newId = avail.get(0).getId();
                InvestigatorLifecycleService.replaceInvestigator(
                        seat, newId, state, investigatorService, null, depo, new StringBuilder());
                String replaceMsg = "Вместо побеждённого сыщика в игру вступает "
                        + resolveLocalizedStaticName(newId, newId)
                        + " (" + newId + ", локация: " + resolveLocationDisplayNameRu(seat.getLocation()) + ").";
                state.setLastPrompt(replaceMsg);
                state.setLastOutcome(replaceMsg);
                state.appendLog(replaceMsg);
            }
        }
        if (pendingReplacementAgentIds.isEmpty()) {
            prepareLeadTokenChoiceIfNeeded();
            if (!hasPendingPostMythosChoice()) {
                startNextRoundAfterMythos();
            }
        }
    }

    private EhDecision buildPassLeadTokenDecision() {
        String leadId = pendingLeadTokenChoice.leadAgentId();
        List<String> opts = new ArrayList<>();
        List<Map<String, Object>> labels = new ArrayList<>();
        opts.add(KEEP_LEAD);
        labels.add(mythosOrActionOptionMeta(KEEP_LEAD, "Оставить жетон ведущего сыщика себе"));
        for (GamePlayer a : agents) {
            if (isAgentActiveForTurn(a) && !a.getId().equals(leadId)) {
                String opt = PASS_LEAD_PREFIX + a.getId();
                opts.add(opt);
                labels.add(mythosOrActionOptionMeta(opt,
                        "Передать жетон ведущего: " + (a.getNickname() != null ? a.getNickname() : a.getId())));
            }
        }
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("phase", "pass_lead_token");
        ctx.put("currentLeadId", leadId);
        ctx.put("optionLabels", labels);
        putInvestigatorConsoleSnapshot(findAgentById(leadId), ctx);
        Interraction interraction = new Interraction(
                "interaction.passLeadToken.title",
                "interaction.passLeadToken.choose",
                opts,
                ctx);
        state.setActiveAgentId(leadId);
        state.setLastPrompt("Жетон ведущего сыщика: оставьте себе или передайте другому сыщику.");
        return EhDecision.waitForInput(leadId, interraction, NEXT_CYCLE_DELAY_MS);
    }

    private void handleLeadTokenChoice(GamePlayer agent, String choice) {
        if (PASS_LEAD_PREFIX.regionMatches(true, 0, choice, 0, PASS_LEAD_PREFIX.length())) {
            String targetId = choice.substring(PASS_LEAD_PREFIX.length()).trim();
            GamePlayer target = findAgentById(targetId);
            if (target == null || !isAgentActiveForTurn(target)) {
                state.setLastPrompt("Invalid lead token target.");
                state.setLastSelectedAction("INVALID");
                return;
            }
            state.setLeadAgentId(target.getId());
            state.appendLog("Lead Investigator token passed from " + agent.getId() + " to " + target.getId() + ".");
        } else {
            state.setLeadAgentId(agent.getId());
            state.appendLog("Lead Investigator token kept by " + agent.getId() + ".");
        }
        pendingLeadTokenChoice = null;
        state.setLastSelectedAction(choice);
        startNextRoundAfterMythos();
    }

    private void autoPassLeadToken() {
        if (pendingLeadTokenChoice != null) {
            state.appendLog("Lead Investigator token remains with " + pendingLeadTokenChoice.leadAgentId() + " (timeout).");
            pendingLeadTokenChoice = null;
        }
        startNextRoundAfterMythos();
    }

    // =========================================================================
    // Stage 2: Interactive Monster Combat, Gate (Other World), Expedition,
    //          and Defeated Ally Contact during Encounter Phase
    // =========================================================================

    private List<BoardMonster> listActiveBoardMonstersAt(String locationId) {
        if (locationId == null || locationId.isBlank()) {
            return List.of();
        }
        String resolved = resolveBoardLocationId(locationId);
        List<BoardMonster> out = new ArrayList<>();
        for (BoardMonster bm : state.getBoardMonsters()) {
            if (bm != null && !bm.isDefeated() && Objects.equals(resolved, resolveBoardLocationId(bm.getLocationId()))) {
                out.add(bm);
            }
        }
        return out;
    }

    private String resolveMonsterDisplayName(String definitionId) {
        if (definitionId == null || monsterService == null) {
            return String.valueOf(definitionId);
        }
        String id = definitionId.trim();
        Locale ru = Locale.forLanguageTag("ru");
        for (Monster m : monsterService.getNormalMonsters(ru)) {
            if (id.equals(m.getId())) {
                return m.getLocalizedName();
            }
        }
        for (Monster m : monsterService.getEpicMonsters(ru)) {
            if (id.equals(m.getId())) {
                return m.getLocalizedName();
            }
        }
        Monster m = monsterService.findById(id);
        return m != null ? m.getLocalizedName() : definitionId;
    }

    private EhDecision buildPendingCombatDecision(GamePlayer agent) {
        InteractiveCombatEngine.PendingCombatState cs = pendingCombatState;
        BoardMonster bm = findBoardMonster(cs.getTargetMonsterInstanceId());
        String monsterRu = bm != null ? resolveMonsterDisplayName(bm.getDefinitionId()) : "монстром";
        Monster monster = bm != null && monsterService != null ? monsterService.findById(bm.getDefinitionId()) : null;
        List<String> opts;
        List<Map<String, Object>> optionLabels = new ArrayList<>();
        String prompt;
        if (cs.getStep() == InteractiveCombatEngine.Step.WILL_REROLL) {
            opts = InteractiveCombatEngine.buildWillRerollOptions(
                    cs, monster, agent.getClues().size(), agent.getFocusTokens());
            prompt = "Бой с монстром " + monsterRu
                    + ": проверка воли, броски " + cs.getCurrentRolls() + " (успехов=" + cs.getCurrentSuccesses()
                    + "). Перебросить кубик или продолжить.";
            optionLabels.add(mythosOrActionOptionMeta(
                    InteractiveCombatEngine.OPT_CONTINUE_WILL,
                    "Продолжить бой (принять результат воли: успехов " + cs.getCurrentSuccesses() + ")"));
            for (String opt : opts) {
                Integer dieIdx = parseCombatDieIndexSafe(opt, InteractiveCombatEngine.PREFIX_REROLL_WILL_CLUE);
                if (dieIdx != null && dieIdx < cs.getCurrentRolls().size()) {
                    optionLabels.add(mythosOrActionOptionMeta(opt,
                            "Перебросить кубик #" + (dieIdx + 1) + " (выпало " + cs.getCurrentRolls().get(dieIdx)
                                    + ") - потратить улику (улик: " + agent.getClues().size() + ")"));
                } else {
                    dieIdx = parseCombatDieIndexSafe(opt, InteractiveCombatEngine.PREFIX_REROLL_WILL_FOCUS);
                    if (dieIdx != null && dieIdx < cs.getCurrentRolls().size()) {
                        optionLabels.add(mythosOrActionOptionMeta(opt,
                                "Перебросить кубик #" + (dieIdx + 1) + " (выпало " + cs.getCurrentRolls().get(dieIdx)
                                        + ") - потратить 1 фокус (фокус: " + agent.getFocusTokens() + ")"));
                    }
                }
            }
        } else if (cs.getStep() == InteractiveCombatEngine.Step.STRENGTH_REROLL) {
            opts = InteractiveCombatEngine.buildStrengthRerollOptions(
                    cs, monster, agent.getClues().size(), agent.getFocusTokens());
            prompt = "Бой с монстром " + monsterRu
                    + ": проверка силы, броски " + cs.getCurrentRolls() + " (успехов=" + cs.getCurrentSuccesses()
                    + "). Перебросить кубик или продолжить.";
            optionLabels.add(mythosOrActionOptionMeta(
                    InteractiveCombatEngine.OPT_CONTINUE_STRENGTH,
                    "Продолжить бой (принять результат силы: успехов " + cs.getCurrentSuccesses() + ")"));
            for (String opt : opts) {
                Integer dieIdx = parseCombatDieIndexSafe(opt, InteractiveCombatEngine.PREFIX_REROLL_STRENGTH_CLUE);
                if (dieIdx != null && dieIdx < cs.getCurrentRolls().size()) {
                    optionLabels.add(mythosOrActionOptionMeta(opt,
                            "Перебросить кубик #" + (dieIdx + 1) + " (выпало " + cs.getCurrentRolls().get(dieIdx)
                                    + ") - потратить улику (улик: " + agent.getClues().size() + ")"));
                } else {
                    dieIdx = parseCombatDieIndexSafe(opt, InteractiveCombatEngine.PREFIX_REROLL_STRENGTH_FOCUS);
                    if (dieIdx != null && dieIdx < cs.getCurrentRolls().size()) {
                        optionLabels.add(mythosOrActionOptionMeta(opt,
                                "Перебросить кубик #" + (dieIdx + 1) + " (выпало " + cs.getCurrentRolls().get(dieIdx)
                                        + ") - потратить 1 фокус (фокус: " + agent.getFocusTokens() + ")"));
                    }
                }
            }
        } else {
            List<BoardMonster> monstersHere = listActiveBoardMonstersAt(agent.getLocation());
            opts = new ArrayList<>();
            for (BoardMonster m : monstersHere) {
                String optId = InteractiveCombatEngine.fightOptionId(m);
                opts.add(optId);
                String mName = resolveMonsterDisplayName(m.getDefinitionId());
                optionLabels.add(mythosOrActionOptionMeta(optId, "Бой с монстром: " + mName + " (стойкость " + m.getRemainingToughness() + ")"));
            }
            prompt = "Выберите монстра для боя.";
        }
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("phase", "combat_encounter");
        ctx.put("combatStep", cs.getStep().name());
        ctx.put("targetMonsterInstanceId", cs.getTargetMonsterInstanceId());
        ctx.put("currentRolls", cs.getCurrentRolls());
        ctx.put("currentSuccesses", cs.getCurrentSuccesses());
        ctx.put("options", opts);
        ctx.put("optionLabels", optionLabels);
        putInvestigatorConsoleSnapshot(agent, ctx);
        Interraction interraction = new Interraction("interaction.combat.title", prompt, opts, ctx);
        state.setActiveAgentId(agent.getId());
        state.setLastPrompt(prompt);
        state.setLastOutcome(prompt);
        return EhDecision.waitForInput(agent.getId(), interraction, NEXT_CYCLE_DELAY_MS);
    }

    private static Integer parseCombatDieIndexSafe(String opt, String prefix) {
        if (opt == null || !opt.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return null;
        }
        try {
            return Integer.parseInt(opt.substring(prefix.length()).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private void startMonsterCombatRound(GamePlayer agent, BoardMonster target) {
        if (agent == null || target == null) {
            return;
        }
        String monsterRu = resolveMonsterDisplayName(target.getDefinitionId());
        Monster monster = monsterService != null ? monsterService.findById(target.getDefinitionId()) : null;
        if (monster == null) {
            // Unknown monster definition: remove gracefully
            state.getBoardMonsters().remove(target);
            advanceEncounterQueue();
            return;
        }
        StringBuilder combatLog = new StringBuilder();
        // Epic Wind Walker special: before Will test spend 1 clue or lose 1 health and 1 sanity
        if (monster.getSpecial() != null
                && monster.getSpecial().toLowerCase(Locale.ROOT).contains("before_will_test_spend_clue_or_lose_sanity_health_1")) {
            if (!agent.getClues().isEmpty()) {
                String spent = agent.getClues().remove(agent.getClues().size() - 1);
                returnClueCardToDepo(spent);
                combatLog.append(" Ходящий по ветру: потрачена 1 улика.");
            } else {
                applyHealthDelta(agent, -1, combatLog);
                applySanityDelta(agent, -1, combatLog);
                combatLog.append(" Ходящий по ветру: потеряно 1 здоровье и 1 рассудок.");
                if (state.getStatus() == EhStatus.FINISHED || agent.isDefeated()) {
                    String msg = "Бой с монстром " + monsterRu + ":" + combatLog;
                    state.setLastPrompt(msg);
                    state.setLastOutcome(msg);
                    pendingCombatState = null;
                    advanceEncounterQueue();
                    return;
                }
            }
        }

        InteractiveCombatEngine.PendingCombatState cs =
                new InteractiveCombatEngine.PendingCombatState(agent.getId(), InteractiveCombatEngine.Step.WILL_REROLL);
        cs.setTargetMonsterInstanceId(target.getInstanceId());
        cs.resetRerolls();

        Monster.DerivedProfile derived = monster.resolveDerived(resolveCurrentCultistsProfile());
        int willMod = derived != null ? derived.will() : (monster.getTestWillModifier() != null ? monster.getTestWillModifier() : 0);
        InteractiveCombatEngine.WeaponCombatBonuses bonuses = InteractiveCombatEngine.computeCombatBonuses(agent.getAssets());
        int willPool = Math.max(1, resolveSkillDiceFor(agent, "will") + willMod + bonuses.bestWillBonus());
        SkillCheckService.SkillCheckResult willCheck = rollSkillCheckForAgent(agent, "will", willPool);

        cs.setCurrentDicePool(willPool);
        cs.setCurrentRolls(willCheck.rolls());
        cs.setCurrentSuccesses(willCheck.successes());
        pendingCombatState = cs;

        List<String> rerollOpts = InteractiveCombatEngine.buildWillRerollOptions(
                cs, monster, agent.getClues().size(), agent.getFocusTokens());
        if (rerollOpts.size() > 1 && willCheck.successes() == 0) {
            String msg = "Бой с монстром " + monsterRu + ": проверка воли, броски "
                    + willCheck.rolls() + " (успехов=0)." + combatLog;
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
        } else {
            // Auto-continue when player has no useful reroll (e.g., already succeeded or no clues/focus)
            applyWillOutcomeAndProceed(agent, combatLog);
        }
    }

    private void handlePendingCombatChoice(GamePlayer agent, String choice) {
        InteractiveCombatEngine.PendingCombatState cs = pendingCombatState;
        if (cs == null) {
            advanceEncounterQueue();
            return;
        }
        BoardMonster bm = findBoardMonster(cs.getTargetMonsterInstanceId());
        Monster monster = bm != null && monsterService != null ? monsterService.findById(bm.getDefinitionId()) : null;
        if (bm == null || monster == null) {
            pendingCombatState = null;
            advanceEncounterQueue();
            return;
        }
        if (cs.getStep() == InteractiveCombatEngine.Step.WILL_REROLL) {
            int clueIdx = InteractiveCombatEngine.parseRerollDieIndex(choice, InteractiveCombatEngine.PREFIX_REROLL_WILL_CLUE);
            int focusIdx = InteractiveCombatEngine.parseRerollDieIndex(choice, InteractiveCombatEngine.PREFIX_REROLL_WILL_FOCUS);
            if (clueIdx >= 0 && clueIdx < cs.getCurrentRolls().size() && !agent.getClues().isEmpty()
                    && !InteractiveCombatEngine.forbidsClueRerolls(monster)) {
                String spent = agent.getClues().remove(agent.getClues().size() - 1);
                returnClueCardToDepo(spent);
                rerollCombatDie(cs, agent, monster, clueIdx);
                state.setLastSelectedAction(choice);
                return;
            }
            if (focusIdx >= 0 && focusIdx < cs.getCurrentRolls().size() && agent.getFocusTokens() > 0) {
                agent.addFocusTokens(-1);
                rerollCombatDie(cs, agent, monster, focusIdx);
                state.setLastSelectedAction(choice);
                return;
            }
            if (InteractiveCombatEngine.OPT_CONTINUE_WILL.equalsIgnoreCase(choice)) {
                applyWillOutcomeAndProceed(agent, new StringBuilder());
                state.setLastSelectedAction(choice);
                return;
            }
            state.setLastPrompt("Недоступный выбор в бою.");
            state.setLastSelectedAction("INVALID");
            return;
        }
        if (cs.getStep() == InteractiveCombatEngine.Step.STRENGTH_REROLL) {
            int clueIdx = InteractiveCombatEngine.parseRerollDieIndex(choice, InteractiveCombatEngine.PREFIX_REROLL_STRENGTH_CLUE);
            int focusIdx = InteractiveCombatEngine.parseRerollDieIndex(choice, InteractiveCombatEngine.PREFIX_REROLL_STRENGTH_FOCUS);
            if (clueIdx >= 0 && clueIdx < cs.getCurrentRolls().size() && !agent.getClues().isEmpty()
                    && !InteractiveCombatEngine.forbidsClueRerolls(monster)) {
                String spent = agent.getClues().remove(agent.getClues().size() - 1);
                returnClueCardToDepo(spent);
                rerollCombatDie(cs, agent, monster, clueIdx);
                state.setLastSelectedAction(choice);
                return;
            }
            if (focusIdx >= 0 && focusIdx < cs.getCurrentRolls().size() && agent.getFocusTokens() > 0) {
                agent.addFocusTokens(-1);
                rerollCombatDie(cs, agent, monster, focusIdx);
                state.setLastSelectedAction(choice);
                return;
            }
            if (InteractiveCombatEngine.OPT_CONTINUE_STRENGTH.equalsIgnoreCase(choice)) {
                finishStrengthCombatRound(agent, new StringBuilder());
                state.setLastSelectedAction(choice);
                return;
            }
            state.setLastPrompt("Недоступный выбор в бою.");
            state.setLastSelectedAction("INVALID");
            return;
        }
        pendingCombatState = null;
    }

    private void rerollCombatDie(InteractiveCombatEngine.PendingCombatState cs,
                                 GamePlayer agent,
                                 Monster monster,
                                 int dieIndex) {
        List<Integer> rolls = new ArrayList<>(cs.getCurrentRolls());
        int newVal = new java.security.SecureRandom().nextInt(6) + 1;
        rolls.set(dieIndex, newVal);
        cs.setCurrentRolls(rolls);
        cs.incrementRerolls();
        List<String> activeConds = agent.getConditionIds() != null ? agent.getConditionIds() : List.of();
        java.util.Collection<Integer> faces = List.of(5, 6);
        if (activeConds.stream().anyMatch(c -> c.equalsIgnoreCase("cursed") || c.equalsIgnoreCase("condition25")
                || c.equalsIgnoreCase("cond25") || c.equalsIgnoreCase("condition16") || c.equalsIgnoreCase("condition17"))) {
            faces = List.of(6);
        } else if (activeConds.stream().anyMatch(c -> c.equalsIgnoreCase("bless") || c.equalsIgnoreCase("condition22")
                || c.equalsIgnoreCase("condition23") || c.equalsIgnoreCase("condition24"))) {
            faces = List.of(4, 5, 6);
        }
        int succ = 0;
        for (int r : rolls) {
            if (faces.contains(r)) {
                succ++;
            }
        }
        cs.setCurrentSuccesses(succ);
        // If we reached successes or exhausted rerolls, immediately finish this step so bots never stall
        if (cs.getStep() == InteractiveCombatEngine.Step.WILL_REROLL) {
            if (succ > 0 || InteractiveCombatEngine.buildWillRerollOptions(cs, monster, agent.getClues().size(), agent.getFocusTokens()).size() <= 1) {
                applyWillOutcomeAndProceed(agent, new StringBuilder());
            }
        } else if (cs.getStep() == InteractiveCombatEngine.Step.STRENGTH_REROLL) {
            if (succ > 0 || InteractiveCombatEngine.buildStrengthRerollOptions(cs, monster, agent.getClues().size(), agent.getFocusTokens()).size() <= 1) {
                finishStrengthCombatRound(agent, new StringBuilder());
            }
        }
    }

    private void applyWillOutcomeAndProceed(GamePlayer agent, StringBuilder combatLog) {
        InteractiveCombatEngine.PendingCombatState cs = pendingCombatState;
        BoardMonster bm = cs != null ? findBoardMonster(cs.getTargetMonsterInstanceId()) : null;
        String monsterRu = bm != null ? resolveMonsterDisplayName(bm.getDefinitionId()) : "монстром";
        Monster monster = bm != null && monsterService != null ? monsterService.findById(bm.getDefinitionId()) : null;
        if (cs == null || bm == null || monster == null) {
            pendingCombatState = null;
            advanceEncounterQueue();
            return;
        }
        Monster.DerivedProfile derived = monster.resolveDerived(resolveCurrentCultistsProfile());
        int horror = derived != null ? derived.horror() : (monster.getHorror() != null ? monster.getHorror() : 0);
        int willSuccesses = cs.getCurrentSuccesses();
        int sanityLoss = Math.max(0, horror - willSuccesses);
        cs.setWillCheckFailed(sanityLoss > 0);

        combatLog.append(" Воля ").append(cs.getCurrentRolls()).append(" (успехов=").append(willSuccesses)
                .append("): потеря рассудка ").append(sanityLoss).append(".");

        String special = monster.getSpecial() != null ? monster.getSpecial().toLowerCase(Locale.ROOT) : "";
        if (sanityLoss > 0) {
            applySanityDelta(agent, -sanityLoss, combatLog);
            if (special.contains("if_will_test_fail_gain:cursed")) {
                pickRandomConditionByKey(agent, "cursed", combatLog);
            }
            if (special.contains("if_will_test_fail_lose_health_1")) {
                applyHealthDelta(agent, -1, combatLog);
            }
        }
        if (special.contains("sanity_loss_to_ancient_one") && sanityLoss > 0) {
            state.addElderTokensOnCurrentMystery(sanityLoss);
        }

        if (state.getStatus() == EhStatus.FINISHED || agent.isDefeated()) {
            pendingCombatState = null;
            String msg = "Бой с монстром " + monsterRu + ":" + combatLog;
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            advanceEncounterQueue();
            return;
        }

        // Special: Ghost (if_test_will_success_monster_success_burn) — if Will succeeds, monster takes damage = will successes
        if (special.contains("if_test_will_success_monster_success_burn") && willSuccesses > 0) {
            bm.setRemainingToughness(bm.getRemainingToughness() - willSuccesses);
            if (bm.isDefeated()) {
                completeMonsterCombatVictory(agent, bm, monster, combatLog);
                return;
            }
        }

        // Special: Spinner of Webs / Vampire — if Will test failed, skip Strength test!
        if (cs.isWillCheckFailed() && InteractiveCombatEngine.skipsStrengthOnWillFailure(monster)) {
            String msg = "Бой с монстром " + monsterRu + ":" + combatLog + " Проверка силы пропущена.";
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.appendLog(msg);
            finishCombatCheckRemainingMonstersOrBonusContact(agent, combatLog);
            return;
        }

        // Azathoth front sheet cultists (azathoth1.png):
        // «После проверки [ужаса]: потеряйте 1 здоровье, и вы побеждаете этого монстра.»
        boolean isCultist = monster.isDerivedProfile() || isCultistMonster(bm.getDefinitionId());
        if (isCultist && !state.isAncientOneAwakened() && isAzathoth()) {
            combatLog.append(" Культист Азатота: после проверки ужаса потеряно 1 здоровье, культист побеждён.");
            applyHealthDelta(agent, -1, combatLog);
            if (state.getStatus() == EhStatus.FINISHED || agent.isDefeated()) {
                pendingCombatState = null;
                String msg = "Бой с монстром " + monsterRu + ":" + combatLog;
                state.setLastPrompt(msg);
                state.setLastOutcome(msg);
                state.appendLog(msg);
                advanceEncounterQueue();
                return;
            }
            completeMonsterCombatVictory(agent, bm, monster, combatLog);
            return;
        }

        // Ancient One cultist special effects BEFORE Strength check (cthulhu1/2.png, yog2.png)
        if (isCultist) {
            AncientOne curAo = currentAncientOne();
            String cultistSpecial = curAo != null
                    ? (state.isAncientOneAwakened() ? curAo.getAwakenedCultistsSpecial() : curAo.getCultistsSpecial())
                    : null;
            if (cultistSpecial == null || cultistSpecial.isBlank()) {
                if (isCthulhu()) {
                    cultistSpecial = state.isAncientOneAwakened() ? "before_strength_lose_2_sanity" : "before_strength_lose_1_sanity";
                } else if (isYog() && state.isAncientOneAwakened()) {
                    cultistSpecial = "before_strength_lose_1_sanity_per_spell";
                }
            }
            if (cultistSpecial != null && !cultistSpecial.isBlank()) {
                String sp = cultistSpecial.trim().toLowerCase(Locale.ROOT);
                if (sp.contains("before_strength_lose_2_sanity")) {
                    combatLog.append(" Перед проверкой силы потеряно 2 рассудка (культист Ктулху).");
                    applySanityDelta(agent, -2, combatLog);
                } else if (sp.contains("before_strength_lose_1_sanity_per_spell")) {
                    int spellCount = agent.getSpells() != null ? agent.getSpells().size() : 0;
                    if (spellCount > 0) {
                        combatLog.append(" Перед проверкой силы потеряно рассудка: ").append(spellCount)
                                .append(" (по числу заклинаний, культист Йог-Сотота).");
                        applySanityDelta(agent, -spellCount, combatLog);
                    }
                } else if (sp.contains("before_strength_lose_1_sanity")) {
                    combatLog.append(" Перед проверкой силы потеряно 1 рассудок (культист Ктулху).");
                    applySanityDelta(agent, -1, combatLog);
                }
                if (state.getStatus() == EhStatus.FINISHED || agent.isDefeated()) {
                    pendingCombatState = null;
                    String msg = "Бой с монстром " + monsterRu + ":" + combatLog;
                    state.setLastPrompt(msg);
                    state.setLastOutcome(msg);
                    state.appendLog(msg);
                    advanceEncounterQueue();
                    return;
                }
            }
        }

        // Roll Strength check
        cs.setStep(InteractiveCombatEngine.Step.STRENGTH_REROLL);
        cs.resetRerolls();
        int strMod = derived != null ? derived.strength() : (monster.getTestStrengthModifier() != null ? monster.getTestStrengthModifier() : 0);
        InteractiveCombatEngine.WeaponCombatBonuses bonuses = InteractiveCombatEngine.computeCombatBonuses(agent.getAssets());
        int strPool = Math.max(1, resolveSkillDiceFor(agent, "strength") + strMod + bonuses.bestStrengthBonus());
        SkillCheckService.SkillCheckResult strCheck = rollSkillCheckForAgent(agent, "strength", strPool);
        cs.setCurrentDicePool(strPool);
        cs.setCurrentRolls(strCheck.rolls());
        cs.setCurrentSuccesses(strCheck.successes());

        List<String> strRerollOpts = InteractiveCombatEngine.buildStrengthRerollOptions(
                cs, monster, agent.getClues().size(), agent.getFocusTokens());
        if (strRerollOpts.size() > 1 && strCheck.successes() == 0) {
            String msg = "Бой с монстром " + monsterRu + ":" + combatLog
                    + " Проверка силы, броски " + strCheck.rolls() + " (успехов=0). Перебросить кубик или продолжить.";
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
        } else {
            finishStrengthCombatRound(agent, combatLog);
        }
    }

    private void finishStrengthCombatRound(GamePlayer agent, StringBuilder combatLog) {
        InteractiveCombatEngine.PendingCombatState cs = pendingCombatState;
        BoardMonster bm = cs != null ? findBoardMonster(cs.getTargetMonsterInstanceId()) : null;
        String monsterRu = bm != null ? resolveMonsterDisplayName(bm.getDefinitionId()) : "монстром";
        Monster monster = bm != null && monsterService != null ? monsterService.findById(bm.getDefinitionId()) : null;
        if (cs == null || bm == null || monster == null) {
            pendingCombatState = null;
            advanceEncounterQueue();
            return;
        }
        Monster.DerivedProfile derived = monster.resolveDerived(resolveCurrentCultistsProfile());
        int damage = derived != null ? derived.damage() : (monster.getDamage() != null ? monster.getDamage() : 0);
        InteractiveCombatEngine.WeaponCombatBonuses bonuses = InteractiveCombatEngine.computeCombatBonuses(agent.getAssets());
        if (bonuses.reducesMonsterDamageBy1() && damage > 1) {
            damage--;
        }
        int strSuccesses = cs.getCurrentSuccesses();
        int healthLoss = Math.max(0, damage - strSuccesses);
        int monsterDamage = strSuccesses;
        String special = monster.getSpecial() != null ? monster.getSpecial().toLowerCase(Locale.ROOT) : "";

        combatLog.append(" Сила ").append(cs.getCurrentRolls()).append(" (успехов=").append(strSuccesses)
                .append("): потеря здоровья ").append(healthLoss).append(", урон монстру ").append(monsterDamage).append(".");

        if (healthLoss > 0) {
            // Maniac / Zombie Horde: may discard 1 Ally instead of losing 1 health
            if (special.contains("discard_ally_or_lose_health") || special.contains("if_you_lose_health_discard_ally_1")) {
                if (agent.getAssets() != null && agent.getAssets().stream().anyMatch(this::isAllyAssetId)) {
                    discardOneAllyAssetForMythos(agent);
                    combatLog.append(" Вместо 1 урона здоровья сброшен 1 союзник.");
                    healthLoss = Math.max(0, healthLoss - 1);
                }
            }
            if (healthLoss > 0) {
                applyHealthDelta(agent, -healthLoss, combatLog);
                if (special.contains("if_you_lose_health_gain_paranoia")) {
                    pickRandomConditionByKey(agent, "paranoia", combatLog);
                }
            }
        }
        if (state.getStatus() == EhStatus.FINISHED || agent.isDefeated()) {
            pendingCombatState = null;
            String msg = "Бой с монстром " + monsterRu + ":" + combatLog;
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            advanceEncounterQueue();
            return;
        }

        if (!InteractiveCombatEngine.isInvulnerable(monster, state.getMysteriesSolved())) {
            bm.setRemainingToughness(bm.getRemainingToughness() - monsterDamage);
        } else {
            combatLog.append(" Монстр неуязвим, пока не разгаданы 3 тайны.");
        }

        // Star Vampire special: after Strength test roll 1 die, 5-6 defeats monster
        if (special.contains("after_strength_test_roll_die_5_6_defeat") && bm.getRemainingToughness() > 0) {
            int bonusDie = new java.security.SecureRandom().nextInt(6) + 1;
            combatLog.append(" Бросок Звёздного вампира=").append(bonusDie);
            if (bonusDie >= 5) {
                bm.setRemainingToughness(0);
            }
        }

        if (bm.isDefeated()) {
            completeMonsterCombatVictory(agent, bm, monster, combatLog);
            return;
        }

        // Vampire special: if investigator lost health and monster undefeated, monster heals 2
        if (healthLoss > 0 && special.contains("if_lose_health_if_undefeated_monster_recover_by_2")) {
            healBoardMonsterToFull(bm);
            combatLog.append(" Вампир восстановил стойкость.");
        }

        pendingCombatState = null;
        String msg = "Бой с монстром " + monsterRu + ":" + combatLog
                + " Монстр выжил (осталось стойкости: " + bm.getRemainingToughness() + ").";
        state.setLastPrompt(msg);
        state.setLastOutcome(msg);
        state.appendLog(msg);
        finishCombatCheckRemainingMonstersOrBonusContact(agent, combatLog);
    }

    private void completeMonsterCombatVictory(GamePlayer agent, BoardMonster bm, Monster monster, StringBuilder combatLog) {
        String monsterRu = resolveMonsterDisplayName(bm.getDefinitionId());
        state.getBoardMonsters().remove(bm);
        if (!InteractiveCombatEngine.isMonsterEpic(monster) && depo != null && monsterService != null) {
            Monster poolEntry = monsterService.getNormalMonsters().stream()
                    .filter(m -> bm.getDefinitionId().equals(m.getId()))
                    .findFirst()
                    .orElse(null);
            if (poolEntry != null) {
                depo.returnMonster(poolEntry);
            }
        }
        combatLog.append(" Побеждён монстр ").append(monsterRu).append(" (").append(bm.getDefinitionId()).append(").");
        applyMonsterOnDefeatEffects(agent, monster, combatLog);
        notifyMonsterDefeatedForMythos(agent, bm);
        boolean isCultist = monster.isDerivedProfile() || isCultistMonster(bm.getDefinitionId());
        if (isCultist && !state.isAncientOneAwakened() && isYog()) {
            // Yog-Sothoth front sheet cultists (yog1.png):
            // «Победив этого монстра в ходе боевого контакта, потеряйте 1 рассудок и возьмите 1 заклинание.»
            combatLog.append(" Культист Йог-Сотота: потеряно 1 рассудок и получено 1 заклинание.");
            applySanityDelta(agent, -1, combatLog);
            grantRandomSpellToAgentFromDeck(agent, combatLog);
        }
        if (InteractiveCombatEngine.isMonsterEpic(monster)) {
            onEpicMonsterDefeatedForMystery(monster.getName(), bm.getDefinitionId());
        } else if (state.getActiveMysteryId() != null && !state.getActiveMysteryId().startsWith("final_")) {
            state.addMonsterTokensOnMystery(1);
        }
        pendingCombatState = null;
        String msg = "Победа в бою с монстром " + monsterRu + ":" + combatLog;
        state.setLastPrompt(msg);
        state.setLastOutcome(msg);
        state.appendLog(msg);
        finishCombatCheckRemainingMonstersOrBonusContact(agent, combatLog);
    }

    private void applyMonsterOnDefeatEffects(GamePlayer agent, Monster monster, StringBuilder combatLog) {
        if (agent == null || monster == null || monster.getOnDefeat() == null || monster.getOnDefeat().isBlank()) {
            return;
        }
        String onDefeat = monster.getOnDefeat().trim().toLowerCase(Locale.ROOT);
        if (onDefeat.contains("gain_axe")) {
            grantAssetById(agent, "asset25", combatLog);
        } else if (onDefeat.contains("gain_random_artifact")) {
            grantRandomArtifactToAgent(agent, combatLog);
        } else if (onDefeat.contains("recover_sanity_1")) {
            applySanityDelta(agent, 1, combatLog);
        } else if (onDefeat.contains("discard:cursed")) {
            agent.getConditionIds().removeIf(c -> {
                boolean match = c != null && (c.equalsIgnoreCase("cursed") || c.equalsIgnoreCase("condition25")
                        || c.equalsIgnoreCase("condition16") || c.equalsIgnoreCase("condition17"));
                if (match) {
                    returnConditionCardToDepo(c);
                }
                return match;
            });
            combatLog.append(" Сброшено состояние Проклятие.");
        }
    }

    private void grantAssetById(GamePlayer agent, String assetId, StringBuilder notes) {
        if (agent == null || assetId == null || agent.getAssets() == null) {
            return;
        }
        if (!agent.getAssets().contains(assetId)) {
            agent.getAssets().add(assetId);
            notes.append(" Получен актив: ").append(resolveAssetDisplayNameRu(assetId)).append(".");
        }
    }

    private void grantRandomArtifactToAgent(GamePlayer agent, StringBuilder notes) {
        if (agent == null) {
            return;
        }
        if (depo != null) {
            Artifact drawn = depo.acquireArtifact();
            if (drawn != null && drawn.getId() != null && !drawn.getId().isBlank()) {
                grantArtifactAlreadyTakenFromDepo(agent, drawn, notes);
                return;
            }
            notes.append(" Колода артефактов пуста.");
            return;
        }
        grantRandomArtifactFromPool(agent, "", notes);
    }

    private void grantRandomSpellToAgentFromDeck(GamePlayer agent, StringBuilder notes) {
        if (agent == null) {
            return;
        }
        String spellId = null;
        if (depo != null) {
            Spell drawn = depo.acquireSpell();
            if (drawn != null && drawn.getId() != null && !drawn.getId().isBlank()) {
                spellId = drawn.getId().trim();
            }
        }
        if (spellId == null && spellService != null && !spellService.getSpells().isEmpty()) {
            List<Spell> list = spellService.getSpells();
            Spell drawn = list.get(new java.security.SecureRandom().nextInt(list.size()));
            if (drawn != null && drawn.getId() != null && !drawn.getId().isBlank()) {
                spellId = drawn.getId().trim();
            }
        }
        if (spellId != null && agent.getSpells() != null) {
            agent.getSpells().add(spellId);
            notes.append(" Получено заклинание: ").append(resolveSpellDisplayNameRu(spellId)).append(".");
        }
    }

    private void finishCombatCheckRemainingMonstersOrBonusContact(GamePlayer agent, StringBuilder combatLog) {
        if (state.getStatus() == EhStatus.FINISHED || agent.isDefeated()) {
            advanceEncounterQueue();
            return;
        }
        List<BoardMonster> remaining = listActiveBoardMonstersAt(agent.getLocation());
        if (!remaining.isEmpty()) {
            // Investigator MUST fight remaining monsters at this location (0_EH_rules.txt L776-777)
            return;
        }
        // All monsters at location cleared! Grant bonus contact per 0_EH_rules.txt L782-783
        agentsClearedMonstersForBonusContact.add(agent.getId());
        waitingForBonusContactAfterCombat = true;
        String updated = state.getLastPrompt() + " Локация очищена от монстров - выберите дополнительный контакт или пропустите.";
        state.setLastPrompt(updated);
        state.setLastOutcome(updated);
    }

    private void autoResolvePendingCombatTimeout(GamePlayer agent) {
        InteractiveCombatEngine.PendingCombatState cs = pendingCombatState;
        if (cs == null) {
            advanceEncounterQueue();
            return;
        }
        if (cs.getStep() == InteractiveCombatEngine.Step.WILL_REROLL) {
            applyWillOutcomeAndProceed(agent, new StringBuilder());
        } else if (cs.getStep() == InteractiveCombatEngine.Step.STRENGTH_REROLL) {
            finishStrengthCombatRound(agent, new StringBuilder());
        } else {
            List<BoardMonster> monstersHere = listActiveBoardMonstersAt(agent.getLocation());
            if (!monstersHere.isEmpty()) {
                startMonsterCombatRound(agent, monstersHere.get(0));
            } else {
                pendingCombatState = null;
                advanceEncounterQueue();
            }
        }
    }

    private boolean hasVisiblePortalAtLocation(String locationId) {
        if (locationId == null || locationId.isBlank()) {
            return false;
        }
        String resolved = resolveBoardLocationId(locationId);
        for (Portal p : state.getVisiblePortals()) {
            if (p != null && p.getCityId() != null && resolved.equals(resolveBoardLocationId(p.getCityId()))) {
                return true;
            }
        }
        return false;
    }

    private void handleOtherWorldGateEncounter(GamePlayer agent, String loc) {
        if (!hasVisiblePortalAtLocation(loc)) {
            state.setLastPrompt("No gate token at this location.");
            return;
        }
        String resolvedLoc = resolveBoardLocationId(loc);
        boolean ruleApplied = false;
        boolean pausedForChoice = false;
        if (contactDeckService != null && locationContactRuleService != null) {
            ContactDeckService.ContactDraw draw = contactDeckService.drawFromDeckKey("another", new java.security.SecureRandom());
            state.setLastLocationContactDeckKey(draw.deckKey());
            state.setLastLocationContactId(draw.contactId());
            state.setLastLocationContactAssetPath(draw.assetPath());
            Optional<SearchContactDefinition> rule = locationContactRuleService.findRule(
                    draw.deckKey(), draw.contactId(), resolvedLoc, "any");
            if (rule.isPresent()) {
                ruleApplied = true;
                pausedForChoice = !applyContactSkillRule(
                        agent, resolvedLoc, null, " Other World contact " + draw.contactId() + ".",
                        rule.get(), draw.deckKey(), draw.contactId(), "another");
            }
        }
        if (pausedForChoice) {
            return;
        }
        // Fallback Other World Lore-1 test when no another-deck rule matched
        if (!ruleApplied) {
            int lorePool = Math.max(1, resolveSkillDiceFor(agent, "lore") - 1);
            SkillCheckService.SkillCheckResult check = rollSkillCheckForAgent(agent, "lore", lorePool);
            StringBuilder notes = new StringBuilder();
            if (check.isSuccess()) {
                if (closeGateAtBoardLocation(resolvedLoc)) {
                    state.setDoom(Math.max(0, state.getDoom() - 1));
                    onGateClosedForMystery(agent, resolvedLoc);
                    notes.append(" Other World success (lore-1 ").append(check.rolls()).append("): closed gate at ")
                            .append(resolvedLoc).append(", Doom -1 (").append(state.getDoom()).append("/").append(state.getMaxDoom()).append(").");
                } else {
                    applyRandomInvestigatorClue(agent, notes);
                    notes.append(describeCannotCloseGateReasonRu(resolvedLoc)).append(" Вместо этого получена улика.");
                }
            } else {
                applySanityDelta(agent, -2, notes);
                notes.append(" Other World failed (lore-1 ").append(check.rolls()).append("): lost 2 Sanity.");
            }
            state.setLastPrompt(state.getLastPrompt() + notes);
            state.appendLog(state.getLastPrompt());
        }
    }

    private void onGateClosedForMystery(GamePlayer agent, String locationId) {
        if (state.getActiveMysteryId() == null) {
            return;
        }
        state.addGateTokensOnMystery(1);
        if (state.getActiveMysteryId().startsWith("yog_myst02")) {
            if (agent != null && agent.getSpells() != null && agent.getSpells().size() >= 2) {
                state.addElderTokensOnCurrentMystery(1);
            }
        } else if (state.getActiveMysteryId().startsWith("azathoth_myst03")) {
            if (agent != null && agent.getClues() != null && !agent.getClues().isEmpty()) {
                agent.getClues().remove(agent.getClues().size() - 1);
                state.addElderTokensOnCurrentMystery(1);
                state.appendLog("Тайна «Врата открываются»: потрачена 1 улика, жетон Древних +1 на тайне.");
            }
        }
        syncActiveMysteryProgressAndGoal();
    }

    private boolean isAtCurrentExpeditionLocation(String locationId) {
        if (locationId == null || state.getCurrentExpeditionLocation() == null) {
            return false;
        }
        return Objects.equals(resolveBoardLocationId(locationId), resolveBoardLocationId(state.getCurrentExpeditionLocation()));
    }

    private void handleExpeditionEncounter(GamePlayer agent, String loc) {
        String resolvedLoc = resolveBoardLocationId(loc);
        if (!isAtCurrentExpeditionLocation(resolvedLoc)) {
            state.setLastPrompt("No active expedition at this location.");
            return;
        }
        if (contactDeckService != null) {
            String deckKey = "expedition:" + resolvedLoc;
            ContactDeckService.ContactDraw draw = contactDeckService.drawFromDeckKey(deckKey, new java.security.SecureRandom());
            state.setLastLocationContactDeckKey(draw.deckKey());
            state.setLastLocationContactId(draw.contactId());
            state.setLastLocationContactAssetPath(draw.assetPath());
            String boardSpace = locationService.findById(resolvedLoc)
                    .map(Location::getSpace)
                    .map(EhLogic::normalizeContactSpace)
                    .orElse("wild");
            Optional<SearchContactDefinition> rule = locationContactRuleService != null
                    ? locationContactRuleService.findRule(draw.deckKey(), draw.contactId(), resolvedLoc, boardSpace)
                    : Optional.empty();
            if (rule.isPresent()) {
                boolean paused = !applyContactSkillRule(
                        agent, resolvedLoc, null, " [экспедиция " + draw.contactId() + "]",
                        rule.get(), draw.deckKey(), draw.contactId(), "expedition");
                if (paused) {
                    advanceExpeditionLocation();
                    return;
                }
            } else {
                // Fallback expedition lore test: pass -> gain 1 clue & 1 focus; fail -> lose 1 health
                int lorePool = Math.max(1, resolveSkillDiceFor(agent, "lore"));
                SkillCheckService.SkillCheckResult check = rollSkillCheckForAgent(agent, "lore", lorePool);
                StringBuilder notes = new StringBuilder();
                if (check.isSuccess()) {
                    applyRandomInvestigatorClue(agent, notes);
                    agent.addFocusTokens(1);
                    String msg = "Экспедиция (успех) " + formatLocationPrepositionalRu(resolvedLoc)
                            + " (броски=" + check.rolls() + ")." + notes;
                    state.setLastPrompt(msg);
                    state.setLastOutcome(msg);
                    state.appendLog(msg);
                } else {
                    applyHealthDelta(agent, -1, notes);
                    String msg = "Экспедиция (провал) " + formatLocationPrepositionalRu(resolvedLoc)
                            + " (броски=" + check.rolls() + ")." + notes;
                    state.setLastPrompt(msg);
                    state.setLastOutcome(msg);
                    state.appendLog(msg);
                }
            }
        }
        advanceExpeditionLocation();
    }

    private void advanceExpeditionLocation() {
        advanceExpeditionLocation(true);
    }

    private void advanceExpeditionLocation(boolean logMove) {
        String cur = state.getCurrentExpeditionLocation();
        int idx = EXPEDITION_LOCATIONS.indexOf(cur);
        if (idx >= 0 && !EXPEDITION_LOCATIONS.isEmpty()) {
            String next = EXPEDITION_LOCATIONS.get((idx + 1) % EXPEDITION_LOCATIONS.size());
            state.setCurrentExpeditionLocation(next);
            if (logMove) {
                state.appendLog("Жетон экспедиции перемещён в " + resolveLocationDisplayNameRu(next) + ".");
            }
        }
    }

    private List<GamePlayer> defeatedAlliesAtSameLocation(GamePlayer agent) {
        if (agent == null || agent.getLocation() == null || agents == null) {
            return List.of();
        }
        String loc = resolveBoardLocationId(agent.getLocation());
        List<GamePlayer> out = new ArrayList<>();
        for (GamePlayer other : agents) {
            if (other == null || other.getId().equals(agent.getId())) {
                continue;
            }
            if (other.isDefeated() && !other.isEliminated()
                    && Objects.equals(loc, resolveBoardLocationId(other.getLocation()))) {
                out.add(other);
            }
        }
        return out;
    }

    /** Contact with a defeated investigator in the same space per {@code Spec/0_EH_rules.txt} L821–824, L1375–1408. */
    private void handleDefeatedInvestigatorContact(GamePlayer rescuer, String defeatedSeatId) {
        GamePlayer defeated = findAgentById(defeatedSeatId);
        if (defeated == null || !defeated.isDefeated() || !Objects.equals(
                resolveBoardLocationId(rescuer.getLocation()), resolveBoardLocationId(defeated.getLocation()))) {
            state.setLastPrompt("Defeated investigator not at this location.");
            return;
        }
        boolean sanityCause = "sanity".equalsIgnoreCase(defeated.getDefeatCause());
        String skill = sanityCause ? "will" : "strength";
        int pool = Math.max(1, resolveSkillDiceFor(rescuer, skill));
        SkillCheckService.SkillCheckResult check = rollSkillCheckForAgent(rescuer, skill, pool);
        StringBuilder notes = new StringBuilder();

        if (check.isSuccess() || !agentsUsedDefeatedRecoveryThisTurn.contains(defeated.getId())) {
            agentsUsedDefeatedRecoveryThisTurn.add(defeated.getId());
            // Recover retained possessions
            if (!defeated.getRetainedAssets().isEmpty()) {
                rescuer.getAssets().addAll(defeated.getRetainedAssets());
                notes.append(" Recovered assets ").append(defeated.getRetainedAssets()).append(".");
                defeated.getRetainedAssets().clear();
            }
            if (!defeated.getRetainedSpells().isEmpty()) {
                rescuer.getSpells().addAll(defeated.getRetainedSpells());
                notes.append(" Recovered spells ").append(defeated.getRetainedSpells()).append(".");
                defeated.getRetainedSpells().clear();
            }
            if (!defeated.getRetainedClues().isEmpty()) {
                rescuer.getClues().addAll(defeated.getRetainedClues());
                notes.append(" Recovered clues ").append(defeated.getRetainedClues()).append(".");
                defeated.getRetainedClues().clear();
            }
            if (!defeated.getRetainedTickets().isEmpty()) {
                for (String t : defeated.getRetainedTickets()) {
                    if (rescuer.getTickets().size() < 2) {
                        rescuer.getTickets().add(t);
                    }
                }
                notes.append(" Recovered tickets ").append(defeated.getRetainedTickets()).append(".");
                defeated.getRetainedTickets().clear();
            }
            state.setDoom(Math.max(0, state.getDoom() - 1));
            notes.append(" Doom -1 (").append(state.getDoom()).append("/").append(state.getMaxDoom()).append(").");
        }
        String msg = "Contact with defeated investigator " + defeated.getId() + " (" + skill + " " + check.rolls()
                + ")." + notes;
        state.setLastPrompt(msg);
        state.appendLog(msg);
    }

    private EhDecision buildMythosPhaseDecision(GamePlayer chooser) {
        if (pendingMythosChoice == null) {
            return EhDecision.autoProgress(1000);
        }
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("phase", "mythos_choice");
        ctx.put("mythosCardId", pendingMythosCard != null ? pendingMythosCard.getId() : null);
        ctx.put("mythosCardName", pendingMythosCard != null ? pendingMythosCard.getName() : null);
        ctx.put("mythosCardIntro", pendingMythosCard != null ? pendingMythosCard.getIntro() : null);
        ctx.put("mythosCardEffect", pendingMythosCard != null ? pendingMythosCard.getEffect() : null);
        ctx.put("choiceKind", pendingMythosChoice.kind().name());
        List<String> options = buildMythosChoiceOptions(chooser);
        ctx.put("mythosOptionLabels", buildMythosOptionLabels(chooser, options));
        putInvestigatorConsoleSnapshot(chooser, ctx);
        Interraction interraction = new Interraction(
                "interaction.mythos.title",
                "interaction.mythos.choose",
                options,
                ctx);
        state.setActiveAgentId(chooser.getId());
        if (activeConditionReckoningChoice != null) {
            String condPrompt = buildConditionReckoningPromptRu(activeConditionReckoningChoice);
            ctx.put("mythosCardEffect", condPrompt);
            state.setLastPrompt(condPrompt);
        } else if (pendingMythosChoice.kind() == MythosChoiceKind.PICK_OMEN) {
            String cardTitle = pendingMythosCard != null && pendingMythosCard.getName() != null && !pendingMythosCard.getName().isBlank()
                    ? ("«" + pendingMythosCard.getName().trim() + "» (" + pendingMythosCard.getId() + ")")
                    : (pendingMythosCard != null ? pendingMythosCard.getId() : "");
            String omenPrompt = "Фаза мифа: " + cardTitle + " - ведущий сыщик ("
                    + formatInvestigatorActorName(chooser) + ") выбирает положение жетона знамений (без роста безысходности).";
            if (pendingMythosPromptPrefix != null && !pendingMythosPromptPrefix.isBlank()
                    && !pendingMythosPromptPrefix.startsWith("interaction.")) {
                state.setLastPrompt("[Контакт: " + pendingMythosPromptPrefix.trim() + "] " + omenPrompt);
            } else {
                state.setLastPrompt(omenPrompt);
            }
        } else if (pendingMythosCard != null) {
            String cardTitle = pendingMythosCard.getName() != null && !pendingMythosCard.getName().isBlank()
                    ? ("«" + pendingMythosCard.getName().trim() + "» (" + pendingMythosCard.getId() + ")")
                    : pendingMythosCard.getId();
            String effect = pendingMythosCard.getEffect() != null ? pendingMythosCard.getEffect().trim() : "";
            state.setLastPrompt("Фаза мифа: " + cardTitle + (effect.isEmpty() ? "" : " - " + effect) + " Выберите вариант.");
        } else {
            state.setLastPrompt("Фаза мифа: выберите вариант.");
        }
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
            case PICK_OMEN -> List.of(
                    CANCEL,
                    MYTHOS_PICK_OMEN_PREFIX + 0,
                    MYTHOS_PICK_OMEN_PREFIX + 1,
                    MYTHOS_PICK_OMEN_PREFIX + 2,
                    MYTHOS_PICK_OMEN_PREFIX + 3);
        };
    }

    private List<String> buildMythosSelectOptions(List<String> dslOptions) {
        List<String> out = new ArrayList<>();
        if (activeConditionReckoningChoice != null) {
            for (String opt : dslOptions) {
                if (opt != null && !opt.isBlank()) {
                    out.add(opt.trim());
                }
            }
            return out;
        }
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
        for (BoardMonster m : listNonEpicBoardMonsters()) {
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
        if (!canGroupSpendHalfInvestigatorClues() || agents == null) {
            return false;
        }
        int remaining = need;
        List<String> spentDetails = new ArrayList<>();
        for (GamePlayer agent : agents) {
            if (agent == null || agent.getClues() == null || remaining <= 0) {
                continue;
            }
            int spentHere = 0;
            while (remaining > 0 && !agent.getClues().isEmpty()) {
                agent.getClues().remove(agent.getClues().size() - 1);
                remaining--;
                spentHere++;
            }
            if (spentHere > 0) {
                spentDetails.add(formatInvestigatorActorName(agent) + " потратил(а) " + spentHere + " ул. (осталось " + agent.getClues().size() + ")");
            }
        }
        if (remaining > 0) {
            return false;
        }
        lastGroupSpendCluesSummaryRu = "совместно потрачены улики (половина сыщиков): " + String.join(", ", spentDetails);
        return true;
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
                String localized = reason;
                if (reason != null && (reason.startsWith("Mythos rumor failed:") || reason.contains("провален"))) {
                    String cardId = extractRumorCardIdFromReason(reason);
                    String title = describeMythosProcessTitleOnlyRu(cardId);
                    localized = "Слух «" + title + "» (" + cardId + ") провален (на карте закончились жетоны Древних) — сыщики проиграли!";
                    List<EhState.ActiveMythosProcess> failed = state.getActiveMythosProcesses().stream()
                            .filter(p -> p != null && cardId.equalsIgnoreCase(p.getMythosCardId()))
                            .toList();
                    for (EhState.ActiveMythosProcess p : failed) {
                        discardActiveMythosProcess(p);
                    }
                    state.getRumorTokens().removeIf(r -> r != null && cardId.equalsIgnoreCase(r.getRumorKey()));
                }
                finishGame("defeat", localized != null ? localized : "Сыщики проиграли.");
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

    private String describeCannotCloseGateReasonRu(String locationId) {
        if (state.isMythosGatesCloseForbidden()) {
            String rumorDescRu = "активный слух запрещает закрывать врата";
            if (state.getActiveMythosProcesses() != null) {
                for (EhState.ActiveMythosProcess process : state.getActiveMythosProcesses()) {
                    if (process != null && process.getRumorKey() != null
                            && "non_closeable_gates".equalsIgnoreCase(process.getRumorKey().trim())) {
                        String id = process.getMythosCardId();
                        rumorDescRu = "действует слух «" + describeMythosProcessTitleOnlyRu(id) + "» (" + id + "), запрещающий закрывать врата";
                        break;
                    }
                }
            }
            if (hasGateAtLocation(locationId)) {
                return " Врата " + formatLocationPrepositionalRu(locationId) + " нельзя закрыть: " + rumorDescRu + ".";
            }
            return " Нет врат для закрытия (" + rumorDescRu + ").";
        }
        return " Нет врат для закрытия.";
    }

    private String buildRumorContactOptionLabelRu(EhState.ActiveMythosProcess process) {
        if (process == null) {
            return "Контакт слуха";
        }
        String id = process.getMythosCardId();
        String title = describeMythosProcessTitleOnlyRu(id);
        if (MythosRumorResolver.isContactAnother(process.getContactSpec())) {
            return "Контакт слуха «" + title + "» (" + id + "): древний портал Му (контакт в Ином мире)";
        }
        if (process.getTestSkill() != null && !process.getTestSkill().isBlank()) {
            return "Контакт слуха «" + title + "» (" + id + "): проверка " + formatSkillGenitiveRu(process.getTestSkill());
        }
        return "Контакт слуха «" + title + "» (" + id + ")";
    }

    private boolean resolveRumorAnotherWorldContact(
            GamePlayer agent,
            EhState.ActiveMythosProcess process,
            List<String> rumorLog) {
        if (agent == null || process == null) {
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
        // blue/myth05.png («Расколотая реальность»): «войти в древний портал, созданный давно умершим чародеем
        // с континента Му: он разыгрывает контакт в Ином мире» — открытые врата в локации НЕ требуются!
        String processId = process.getMythosCardId();
        String processTitle = describeMythosProcessTitleOnlyRu(processId);
        pendingRumorMythosProcess = process;
        pendingRumorProcess = process;
        pendingRumorLog = rumorLog;
        if (contactDeckService != null && locationContactRuleService != null) {
            String deckKey = MythosRumorResolver.contactDeckKey(spec);
            ContactDeckService.ContactDraw draw =
                    contactDeckService.drawFromDeckKey(deckKey, new java.security.SecureRandom());
            state.setLastLocationContactDeckKey(draw.deckKey());
            state.setLastLocationContactId(draw.contactId());
            state.setLastLocationContactAssetPath(draw.assetPath());
            String contactNote = " [древний портал Му — контакт в Ином мире " + draw.deckKey() + "/" + draw.contactId() + "]";
            String boardSpace = locationService.findById(agent.getLocation())
                    .map(Location::getSpace)
                    .map(EhLogic::normalizeContactSpace)
                    .orElse("");
            Optional<SearchContactDefinition> rule = locationContactRuleService.findRule(
                    draw.deckKey(), draw.contactId(), boardLoc, boardSpace);
            if (rule.isPresent()) {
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
        }
        // Fallback Other World Lore-1 test for ancient Mu portal when contactDeckService/rule is unavailable
        int lorePool = Math.max(1, resolveSkillDiceFor(agent, "lore") - 1);
        SkillCheckService.SkillCheckResult check = rollSkillCheckForAgent(agent, "lore", lorePool);
        StringBuilder notes = new StringBuilder();
        String locRu = resolveLocationDisplayNameRu(boardLoc);
        if (check.isSuccess()) {
            EhState.ActiveMythosProcess rumor = pendingRumorMythosProcess;
            if (rumor != null && rumor.getMythosCardId().equals(processId)) {
                solveActiveMythosProcess(rumor, rumorLog);
                pendingRumorMythosProcess = null;
                notes.append(" Древний портал Му (знание-1 ").append(check.rolls())
                        .append("): контакт в Ином мире удался — слух «").append(processTitle)
                        .append("» (").append(processId).append(") прекращён!");
                state.getVisiblePortals().removeIf(p -> p != null && p.getCityId() != null
                        && resolveBoardLocationId(boardLoc).equals(resolveBoardLocationId(p.getCityId())));
            }
        } else {
            applySanityDelta(agent, -2, notes);
            notes.append(" Древний портал Му (знание-1 ").append(check.rolls())
                    .append("): проверка провалена, потеряно 2 рассудка — слух «")
                    .append(processTitle).append("» (").append(processId).append(") в локации ")
                    .append(locRu).append(" остаётся в игре.");
        }
        String msg = "Контакт слуха «" + processTitle + "» (" + processId + ") в локации " + locRu + ":" + notes;
        state.setLastPrompt(msg);
        state.setLastOutcome(msg);
        state.appendLog(msg);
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
        boolean isAnotherRumor = pendingRumorProcess != null
                && MythosRumorResolver.isContactAnother(pendingRumorProcess.getContactSpec());
        if (isAnotherRumor) {
            String title = describeMythosProcessTitleOnlyRu(pendingRumorProcess.getMythosCardId());
            notes.append(" Выберите: прекратить слух «").append(title).append("» вместо закрытия врат или взять улику.");
        } else {
            notes.append(" Выберите: закрыть врата (снять слух) или взять улику.");
        }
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
                EhState.ActiveMythosProcess rumor = pendingRumorMythosProcess != null ? pendingRumorMythosProcess : pendingRumorProcess;
                if (RUMOR_CLOSE_GATE.equalsIgnoreCase(choice)) {
                    if (rumor != null && MythosRumorResolver.isContactAnother(rumor.getContactSpec())) {
                        String title = describeMythosProcessTitleOnlyRu(rumor.getMythosCardId());
                        String rid = rumor.getMythosCardId();
                        ops.solveProcess(rumor, log);
                        pendingRumorMythosProcess = null;
                        solved = true;
                        notes.append(" Слух «").append(title).append("» (").append(rid).append(") прекращён вместо закрытия врат.");
                    } else if (closeGateAtBoardLocation(agent.getLocation())) {
                        notes.append(" Врата закрыты.");
                        if (rumor != null) {
                            ops.solveProcess(rumor, log);
                            solved = true;
                        }
                    } else {
                        notes.append(describeCannotCloseGateReasonRu(agent.getLocation()));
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
                String outcomeMsg = "Контакт слуха:" + notes;
                state.setLastPrompt(outcomeMsg);
                state.setLastOutcome(outcomeMsg);
                state.appendLog(outcomeMsg);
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
        String title = describeMythosProcessTitleOnlyRu(id);
        String loc = agent != null ? resolveLocationDisplayNameRu(agent.getLocation()) : "?";
        String existingPrompt = state.getLastPrompt();
        if (solved && existingPrompt != null && existingPrompt.contains("прекращён слух")) {
            state.setLastOutcome(existingPrompt);
            state.appendLog(existingPrompt);
            clearRumorEncounterState();
            return;
        }
        String msg;
        if (solved) {
            msg = "Контакт слуха «" + title + "» (" + id + ") в локации " + loc + " успешен — слух прекращён.";
        } else {
            String reasonRu = describeRumorEncounterFailureRu(log);
            msg = "Контакт слуха «" + title + "» (" + id + ") в локации " + loc + ": " + reasonRu;
        }
        state.setLastPrompt(msg);
        state.setLastOutcome(msg);
        state.appendLog(msg);
        clearRumorEncounterState();
    }

    private String describeRumorEncounterFailureRu(List<String> log) {
        if (log != null) {
            for (String entry : log) {
                if (entry == null) continue;
                String t = entry.trim().toLowerCase(Locale.ROOT);
                if (t.startsWith("rumor:another:no_gate")) {
                    return "в этой локации нет открытых врат — контакт не состоялся, слух остаётся в игре.";
                }
                if (t.startsWith("rumor:another:wrong_location")) {
                    return "сыщик находится не в локации слуха — контакт не состоялся.";
                }
                if (t.startsWith("rumor:another:no_rule")) {
                    return "не удалось найти правило карты контакта в Ином мире — слух остаётся в игре.";
                }
                if (t.startsWith("rumor:test:")) {
                    String body = entry.trim().substring("rumor:test:".length());
                    return "проверка (" + body + ") провалена — слух остаётся в игре.";
                }
                if (t.contains("declined") || t.contains("отмен")) {
                    return "сыщик отказался от выполнения контакта — слух остаётся в игре.";
                }
                if (t.contains("no_clue") || t.contains("cannot_afford")) {
                    return "недостаточно улик для выполнения условия слуха — слух остаётся в игре.";
                }
            }
        }
        return "контакт не привёл к прекращению слуха — слух остаётся в игре.";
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
        Monster monster = monsterService.findById(definitionId);
        if (monster == null) {
            return 0;
        }
        return calculateBoardMonsterToughness(monster, players);
    }

    private int calculateBoardMonsterToughness(Monster monster, int investigatorCount) {
        if (monster == null) {
            return 1;
        }
        int players = Math.max(1, investigatorCount);
        if (monster.isDerivedProfile()) {
            Monster.DerivedProfile cultists = resolveCurrentCultistsProfile();
            if (cultists != null) {
                return Math.max(1, cultists.toughness());
            }
            Monster.DerivedProfile fallback = monster.resolveDerived(null);
            return fallback != null ? Math.max(1, fallback.toughness()) : 1;
        }
        return Math.max(1, monster.calculateToughness(players));
    }

    private Monster.DerivedProfile resolveCurrentCultistsProfile() {
        if (ancientOneService == null || state == null || state.getAncientOneId() == null) {
            return null;
        }
        boolean awakened = state.isAncientOneAwakened();
        return ancientOneService.findById(state.getAncientOneId())
                .map(ao -> awakened ? ao.getAwakenedCultistsProfile() : ao.getCultistsProfile())
                .orElse(null);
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

        if (activeConditionReckoningChoice != null) {
            handleConditionReckoningChoice(agent, choice, log);
            return;
        }

        if (CANCEL.equalsIgnoreCase(choice)) {
            pendingMythosChoice = null;
            state.setLastPrompt("Выбор в фазе Мифа отменён.");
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
                if (target == null || target.isDefeated()) {
                    state.setLastPrompt("interaction.mythos.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                if (!isNonEpicBoardMonster(target)) {
                    state.setLastPrompt("Эпического монстра нельзя сбросить с поля по правилам.");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                int tough = target.getRemainingToughness();
                String mName = resolveMonsterDisplayName(target.getDefinitionId());
                String locName = resolveLocationDisplayNameRu(target.getLocationId());
                state.getBoardMonsters().remove(target);
                returnNormalMonsterToDepo(target.getDefinitionId());
                String cardLabel = pendingMythosCard != null && pendingMythosCard.getName() != null
                        ? ("«" + pendingMythosCard.getName().trim() + "»")
                        : "";
                String discardSummary = "Сброшен монстр " + mName + " в " + locName + " (стойкость " + tough + ").";
                log.add("select_discard_monster:" + instanceId);
                StringBuilder inlineNotes = new StringBuilder();
                if (pending.afterPickInlineExpr() != null && !pending.afterPickInlineExpr().isBlank()) {
                    if ("lose_health:discarded_monster_toughness".equalsIgnoreCase(pending.afterPickInlineExpr())) {
                        int hpBefore = agent.getCurrentHealth();
                        ops.loseHealth(agent, tough);
                        int hpAfter = agent.getCurrentHealth();
                        String hpMsg = formatInvestigatorActorName(agent);
                        inlineNotes.append(" ").append(hpMsg).append(" теряет ").append(tough)
                                .append(" здоровья (").append(hpBefore).append(" -> ").append(hpAfter)
                                .append("/").append(agent.getMaxHealth()).append(").");
                        log.add("lose_health:discarded_monster_toughness:" + tough);
                    } else {
                        executor.applyInlineExpr(pending.afterPickInlineExpr(), agent, ops, log);
                    }
                }
                String eventMsg = "Миф " + cardLabel + ": " + discardSummary + inlineNotes;
                state.appendLog(eventMsg);
                state.setLastOutcome(eventMsg);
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
            case PICK_OMEN -> {
                if (CANCEL.equalsIgnoreCase(choice)) {
                    log.add("omen_kept:" + state.getCurrentOmenTrackIndex());
                    break;
                }
                if (!choice.startsWith(MYTHOS_PICK_OMEN_PREFIX)) {
                    state.setLastPrompt("interaction.mythos.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
                try {
                    int idx = Integer.parseInt(choice.substring(MYTHOS_PICK_OMEN_PREFIX.length()).trim());
                    if (idx < 0 || idx >= OmenTrack.POSITION_SYMBOLS.size()) {
                        state.setLastPrompt("interaction.mythos.invalidChoice");
                        state.setLastSelectedAction("INVALID");
                        return;
                    }
                    state.setCurrentOmenTrackIndex(idx);
                    log.add("set_omen:" + idx);
                } catch (NumberFormatException ex) {
                    state.setLastPrompt("interaction.mythos.invalidChoice");
                    state.setLastSelectedAction("INVALID");
                    return;
                }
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

    private void handleConditionReckoningChoice(GamePlayer agent, String choice, List<String> log) {
        PendingConditionReckoningChoice active = activeConditionReckoningChoice;
        String chosenToken;
        if (choice != null && choice.regionMatches(true, 0, RECKONING_CONDITION_PREFIX, 0, RECKONING_CONDITION_PREFIX.length())) {
            chosenToken = choice.substring(RECKONING_CONDITION_PREFIX.length()).trim();
        } else if (choice != null && !CANCEL.equalsIgnoreCase(choice) && !choice.isBlank()) {
            chosenToken = choice.trim();
        } else {
            // On cancel/timeout, prefer non-catastrophic option (detained test / increase_doom_1) over clue spend or dark pact.
            chosenToken = active.options().stream()
                    .filter(o -> "test".equalsIgnoreCase(o) || "increase_doom_1".equalsIgnoreCase(o))
                    .findFirst()
                    .orElse(active.options().get(active.options().size() - 1));
        }

        String condRu = resolveConditionDisplayNameRu(active.conditionId());
        StringBuilder outcome = new StringBuilder("Расплата состояния \"").append(condRu).append("\": ");
        if (active.detainedSkillTestRaw() != null && !active.detainedSkillTestRaw().isBlank()) {
            if ("spend_clue".equalsIgnoreCase(chosenToken) && agent.getClues() != null && !agent.getClues().isEmpty()) {
                String spentId = agent.getClues().remove(agent.getClues().size() - 1);
                outcome.append("потрачена улика ").append(spentId != null && !spentId.isBlank() ? spentId : "1");
                log.add("reckoning:condition:" + active.conditionId() + ":spent_clue:" + spentId);
            } else {
                int hpBefore = agent.getCurrentHealth();
                int sanBefore = agent.getCurrentSanity();
                List<String> condsBefore = agent.getConditionIds() != null ? new ArrayList<>(agent.getConditionIds()) : List.of();
                String rawTest = active.detainedSkillTestRaw().trim();
                String skillKey = parseReckoningSkillKey(rawTest);
                int mod = parseReckoningSkillModifier(rawTest);
                int rawSucc = runReckoningSkillTest(agent, skillKey);
                int succ = Math.max(0, rawSucc + mod);
                log.add("reckoning:condition:" + active.conditionId() + ":test:" + rawTest + ":successes=" + succ);
                String testGenRu = formatSkillGenitiveRu(skillKey) + (mod < 0 ? " " + mod : "");
                if (succ > 0) {
                    outcome.append("проверка ").append(testGenRu).append(" пройдена (успехов: ").append(succ).append(")");
                } else {
                    List<String> failLog = new ArrayList<>();
                    if (isNonBlank(active.detainedFailureRaw())) {
                        ReckoningExecutor executor = reckoningExecutor != null ? reckoningExecutor : new ReckoningExecutor();
                        executor.executeConditionTokensPublic(agent, active.detainedFailureRaw(), createReckoningGameOps(), failLog);
                    }
                    List<String> failDetails = new ArrayList<>();
                    if (agent.getCurrentHealth() != hpBefore) {
                        failDetails.add("здоровье " + hpBefore + " -> " + agent.getCurrentHealth() + "/" + agent.getMaxHealth());
                    }
                    if (agent.getCurrentSanity() != sanBefore) {
                        failDetails.add("рассудок " + sanBefore + " -> " + agent.getCurrentSanity() + "/" + agent.getMaxSanity());
                    }
                    List<String> condsNow = agent.getConditionIds() != null ? agent.getConditionIds() : List.of();
                    for (String added : condsNow) {
                        if (!condsBefore.contains(added)) {
                            failDetails.add("получено " + resolveConditionDisplayNameRu(added));
                        }
                    }
                    outcome.append("проверка ").append(testGenRu).append(" провалена (успехов: 0)");
                    if (!failDetails.isEmpty()) {
                        outcome.append(", ").append(String.join(", ", failDetails));
                    }
                    log.addAll(failLog);
                }
            }
        } else if ("gain_dark_pact".equalsIgnoreCase(chosenToken)) {
            StringBuilder condNotes = new StringBuilder();
            pickRandomConditionByKey(agent, "dark_pact", condNotes);
            outcome.append("получено состояние Тёмный пакт").append(condNotes);
            log.add("reckoning:condition:" + active.conditionId() + ":choice:gain_dark_pact:" + agent.getId());
        } else if ("increase_doom_1".equalsIgnoreCase(chosenToken)) {
            int before = state.getDoom();
            int next = Math.min(state.getMaxDoom(), before + 1);
            state.setDoom(next);
            outcome.append("безысходность +1 (").append(next).append("/").append(state.getMaxDoom()).append(")");
            log.add("reckoning:condition:" + active.conditionId() + ":choice:increase_doom_1:" + agent.getId());
        } else {
            ReckoningExecutor executor = reckoningExecutor != null ? reckoningExecutor : new ReckoningExecutor();
            executor.executeConditionTokenPublic(agent, chosenToken, createReckoningGameOps(), log);
            outcome.append("применён эффект ").append(chosenToken);
        }
        if (active.discardConditionAfter() && agent.getConditionIds() != null) {
            boolean removed = agent.getConditionIds().removeIf(c -> active.conditionId().equalsIgnoreCase(c));
            if (removed) {
                returnConditionCardToDepo(active.conditionId());
                outcome.append(", состояние сброшено");
            }
        }
        outcome.append(".");
        String msg = outcome.toString();
        state.appendLog(msg);
        String prevOutcomeBeforeCond = state.getLastOutcome();
        if (prevOutcomeBeforeCond != null && prevOutcomeBeforeCond.contains("(до выбора)")) {
            state.setLastOutcome(prevOutcomeBeforeCond.trim() + " " + msg);
        } else {
            state.setLastOutcome(msg);
        }
        log.add(msg);

        activeConditionReckoningChoice = null;
        pendingMythosChoice = null;
        state.setLastSelectedAction(choice != null ? choice : (RECKONING_CONDITION_PREFIX + chosenToken));
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }
        completeMythosPhaseAfterChoice();
    }

    private static String parseReckoningSkillKey(String rawTest) {
        if (rawTest == null || rawTest.isBlank()) {
            return "will";
        }
        String s = rawTest.trim().toLowerCase(Locale.ROOT);
        int idx = s.indexOf('-');
        return idx > 0 ? s.substring(0, idx).trim() : s;
    }

    private static int parseReckoningSkillModifier(String rawTest) {
        if (rawTest == null || rawTest.isBlank()) {
            return 0;
        }
        String s = rawTest.trim().toLowerCase(Locale.ROOT);
        int idx = s.indexOf('-');
        if (idx > 0 && idx + 1 < s.length()) {
            return -parseIntSafe(s.substring(idx + 1).trim(), 1);
        }
        return 0;
    }

    private void autoApplyPendingMythosChoice(GamePlayer agent) {
        if (pendingMythosChoice == null) {
            return;
        }
        if (activeConditionReckoningChoice != null) {
            String safeOpt = activeConditionReckoningChoice.options().stream()
                    .filter(o -> "increase_doom_1".equalsIgnoreCase(o))
                    .findFirst()
                    .orElse(activeConditionReckoningChoice.options().get(activeConditionReckoningChoice.options().size() - 1));
            handleConditionReckoningChoice(agent, RECKONING_CONDITION_PREFIX + safeOpt,
                    pendingMythosAppliedLog != null ? pendingMythosAppliedLog : new ArrayList<>());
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
                List<BoardMonster> monsters = listNonEpicBoardMonsters();
                yield monsters.isEmpty() ? CANCEL : MYTHOS_PICK_MONSTER_PREFIX + monsters.get(0).getInstanceId();
            }
            case PICK_INVESTIGATOR -> {
                GamePlayer pick = headlessPickInvestigatorForDelayed(agent);
                yield pick == null ? CANCEL : MYTHOS_PICK_INVESTIGATOR_PREFIX + pick.getId();
            }
            case PICK_OMEN -> MYTHOS_PICK_OMEN_PREFIX + state.getCurrentOmenTrackIndex();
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
        if (pendingContactSkillReroll != null && pendingContactSkillReroll.agentId.equals(current.getId())) {
            return buildContactSkillRerollDecision(current);
        }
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
            List<String> omenOpts = buildOmenTrackChoiceOptions(indices);
            List<Map<String, Object>> omenLabels = new ArrayList<>();
            omenLabels.add(mythosOrActionOptionMeta(CANCEL, "Отмена"));
            for (int idx : indices) {
                String optId = PICK_OMEN_TRACK_PREFIX + idx;
                omenLabels.add(mythosOrActionOptionMeta(optId, "Поставить знамение: " + formatOmenTrackOptionLabel(idx)));
            }
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "omen_track_choice");
            ctx.put("currentOmenTrackIndex", state.getCurrentOmenTrackIndex());
            ctx.put("currentOmen", state.getCurrentOmen());
            ctx.put("omenTrackOptions", omenOpts);
            ctx.put("optionLabels", omenLabels);
            putInvestigatorConsoleSnapshot(current, ctx);
            logger.info(
                    "Contact move_omen_no_doom pending: agent={} filter={} options={}",
                    current.getId(),
                    pendingOmenTrackChoice.filterRaw(),
                    indices);
            Interraction interraction = new Interraction(
                    "interaction.contact.omenTrackChoice.title",
                    "interaction.contact.omenTrackChoice.choose",
                    omenOpts,
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt("Выберите деление круга знамений (без роста безысходности): "
                    + indices.stream().map(EhLogic::formatOmenTrackOptionLabel).reduce((a, b) -> a + "; " + b).orElse("") + ".");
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
        if (pendingMysterySpendClueOffer != null && pendingMysterySpendClueOffer.agentId().equals(current.getId())) {
            PendingMysterySpendClueOffer offer = pendingMysterySpendClueOffer;
            int have = current.getClues() != null ? current.getClues().size() : 0;
            List<String> opts = List.of(MYSTERY_SPEND_CLUE_DECLINE, MYSTERY_SPEND_CLUE_ACCEPT);
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "mystery_spend_clue_optional");
            ctx.put("currentLocation", current.getLocation());
            ctx.put("optionLabels", List.of(
                    mythosOrActionOptionMeta(MYSTERY_SPEND_CLUE_DECLINE, "Не тратить улики (жетон Древних остаётся на поле)"),
                    mythosOrActionOptionMeta(MYSTERY_SPEND_CLUE_ACCEPT,
                            "Потратить " + offer.cluesToSpend() + " ул. и положить 1 жетон Древних на карту тайны (у вас: " + have + ")")));
            putInvestigatorConsoleSnapshot(current, ctx);
            Interraction interraction = new Interraction(
                    "interaction.contact.mysterySpendClue.title",
                    "interaction.contact.mysterySpendClue.choose",
                    opts,
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt(offer.preNotes() + " Успех! Вы можете потратить " + offer.cluesToSpend()
                    + " ул., чтобы положить 1 жетон Древних на карту тайны «" + offer.mysteryTitleRu() + "» (у вас улик: " + have + ").");
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingSearchOffer != null && pendingSearchOffer.agentId().equals(current.getId())) {
            String offerRaw = pendingSearchOffer.optionalOfferRaw();
            boolean isDarkPactTtka = offerRaw != null
                    && (offerRaw.toLowerCase(Locale.ROOT).contains("dark_pact_ttka_halot")
                            || offerRaw.toLowerCase(Locale.ROOT).contains("acquire(dark_pact"));
            String acceptOpt = isDarkPactTtka ? SEARCH_CONTACT_ACCEPT_DARK_PACT_TTKA : SEARCH_CONTACT_ACCEPT_OFFER;
            String declineOpt = isDarkPactTtka ? SEARCH_CONTACT_DECLINE_DARK_PACT_OFFER : SEARCH_CONTACT_DECLINE_OFFER;
            String acceptLabel;
            if (isDarkPactTtka) {
                acceptLabel = "Принять Тёмный пакт и взять артефакт Т'тка Халот";
            } else {
                acceptLabel = buildSearchOfferAcceptLabelRu(offerRaw);
            }
            Map<String, Object> ctx = new HashMap<>();
            ctx.put("phase", "search_contact_optional");
            ctx.put("optionalOfferRaw", offerRaw != null ? offerRaw : "");
            ctx.put("optionalOfferSummaryRu", acceptLabel);
            ctx.put("currentLocation", current.getLocation());
            ctx.put("optionLabels", List.of(
                    mythosOrActionOptionMeta(acceptOpt, acceptLabel),
                    mythosOrActionOptionMeta(declineOpt, "Отказаться")));
            putInvestigatorConsoleSnapshot(current, ctx);
            Interraction interraction = new Interraction(
                    "interaction.searchContact.optional.title",
                    "interaction.searchContact.optional.choose",
                    List.of(acceptOpt, declineOpt),
                    ctx);
            state.setActiveAgentId(current.getId());
            state.setLastPrompt("Предложение контакта: " + acceptLabel + ". Согласиться или отказаться.");
            return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
        }
        if (pendingCombatState != null && pendingCombatState.getAgentId().equals(current.getId())) {
            return buildPendingCombatDecision(current);
        }
        if (pendingClairvoyanceLocationChoice != null && pendingClairvoyanceLocationChoice.agentId().equals(current.getId())) {
            return buildClairvoyanceLocationDecision(current);
        }
        String loc = current.getLocation();
        List<String> optionIds = new ArrayList<>();
        List<Map<String, Object>> contactMeta = new ArrayList<>();
        List<BoardMonster> monstersHere = listActiveBoardMonstersAt(loc);
        boolean usedBonusContact = agentsClearedMonstersForBonusContact.contains(current.getId());
        boolean ignoringMonsters = agentsIgnoringMonstersForContact.contains(current.getId());
        boolean monstersMustBeFought = !monstersHere.isEmpty() && !usedBonusContact && !ignoringMonsters;
        if (monstersMustBeFought) {
            for (BoardMonster bm : monstersHere) {
                String optId = InteractiveCombatEngine.fightOptionId(bm);
                optionIds.add(optId);
                String mName = resolveMonsterDisplayName(bm.getDefinitionId());
                contactMeta.add(contactOptionMeta(optId,
                        "Бой с монстром: " + mName + " (стойкость " + bm.getRemainingToughness() + ")"));
            }
            optionIds.add(CONTACT_COMBAT_PENDING);
            contactMeta.add(contactOptionMeta(CONTACT_COMBAT_PENDING, "Сразиться с ближайшим монстром в этой локации"));
            addAvailableContactSpellOptions(current, true, optionIds, contactMeta);
        } else {
            boolean canHaveNormalContact = monstersHere.isEmpty() || ignoringMonsters;
            boolean atCurrentExpedition = isAtCurrentExpeditionLocation(loc);
            String resolvedLoc = resolveBoardLocationId(loc);
            String deckKeyHere = contactDeckService != null
                    ? contactDeckService.resolveDeckKeyForBoardLocation(loc).orElse("")
                    : "";
            boolean expeditionDeckSameAsLocation = atCurrentExpedition
                    && deckKeyHere.equalsIgnoreCase("expedition:" + resolvedLoc);
            if (canHaveNormalContact && !expeditionDeckSameAsLocation) {
                optionIds.add(CONTACT_LOCATION);
                String locContactLabel = deckKeyHere.startsWith("expedition:")
                        ? ("Контакт в локации: " + resolveLocationDisplayNameRu(loc) + " (экспедиционная колода [" + deckKeyHere + "])")
                        : ("Контакт в локации: " + resolveLocationDisplayNameRu(loc) + " (колода [" + deckKeyHere + "])");
                contactMeta.add(contactOptionMeta(CONTACT_LOCATION, locContactLabel));
            }
            activeRumorProcessForAgent(current).ifPresent(process -> {
                optionIds.add(CONTACT_RUMOR_MYTHOS);
                String label = buildRumorContactOptionLabelRu(process);
                contactMeta.add(contactOptionMeta(CONTACT_RUMOR_MYTHOS, label));
            });
            if (hasVisibleClueAtLocation(loc)) {
                optionIds.add(CONTACT_RESEARCH_CLUE);
                String searchDeck = resolveResearchSearchDeckFolder();
                contactMeta.add(contactOptionMeta(CONTACT_RESEARCH_CLUE,
                        "Исследовать улику (поисковый контакт, колода " + searchDeck + ")"));
            }
            if (hasVisiblePortalAtLocation(loc)) {
                optionIds.add(CONTACT_OTHER_WORLD_GATE);
                contactMeta.add(contactOptionMeta(CONTACT_OTHER_WORLD_GATE, "Войти во врата (контакт в Ином мире)"));
            }
            if (atCurrentExpedition) {
                optionIds.add(CONTACT_EXPEDITION);
                String expLocName = resolveLocationDisplayNameRu(state.getCurrentExpeditionLocation());
                String expLabel = expeditionDeckSameAsLocation
                        ? ("Экспедиционный контакт (" + expLocName + ", переместит жетон экспедиции)")
                        : ("Экспедиционный контакт (" + expLocName + ")");
                contactMeta.add(contactOptionMeta(CONTACT_EXPEDITION, expLabel));
            }
            if (canHaveNormalContact && hasActiveMysteryTokenAtLocation(loc)) {
                optionIds.add(CONTACT_MYSTERY);
                Mystery curMyst = findCurrentMystery();
                String mTitle = MysteryRuleEvaluator.mysteryTitleRu(state.getActiveMysteryId());
                int clueCount = current.getClues() != null ? current.getClues().size() : 0;
                int needClues = cluesNeededForActiveMysteryContact(curMyst);
                boolean optCluesForTest = isOptionalSpendCluesAfterMysteryTest(curMyst, state.getActiveMysteryId());
                String reqHint;
                if (optCluesForTest) {
                    reqHint = "для жетона Древних нужно 2 ул., у вас: " + clueCount + ")";
                } else if (needClues > 0 && clueCount < needClues) {
                    reqHint = "нужно улик: " + needClues + ", у вас " + clueCount + " - недостаточно улик)";
                } else {
                    reqHint = "у вас улик: " + clueCount + ")";
                }
                contactMeta.add(contactOptionMeta(CONTACT_MYSTERY,
                        "Контакт тайны («" + mTitle + "», " + reqHint));
            }
            // Yog-Sothoth Final Mystery «Ключ и Врата» (yog2.png):
            // «Если разгаданы 3 тайны, сыщик, находящийся в локации с вратами, в качестве контакта может бросить вызов Йог-Сототу — вступить в особый контакт „Ключ и Врата“.»
            if (canHaveNormalContact
                    && state.isAncientOneAwakened()
                    && isYog()
                    && state.getMysteriesSolved() >= state.getMysteriesToWin()
                    && hasVisiblePortalAtLocation(loc)) {
                optionIds.add(CONTACT_KEY_AND_GATE);
                int halfIc = Math.max(1, state.getFinalMysteryGoal());
                contactMeta.add(contactOptionMeta(CONTACT_KEY_AND_GATE,
                        "Особый контакт «Ключ и Врата» (вызов Йог-Сототу; жетоны Древних на листе: "
                                + state.getElderTokensOnAncientOneSheet() + "/" + halfIc + ")"));
            }
            for (GamePlayer defeatedAlly : defeatedAlliesAtSameLocation(current)) {
                String optId = CONTACT_DEFEATED_INVESTIGATOR_PREFIX + defeatedAlly.getId();
                optionIds.add(optId);
                contactMeta.add(contactOptionMeta(optId,
                        "Контакт с побеждённым сыщиком (" + defeatedAlly.getId() + ", причина=" + defeatedAlly.getDefeatCause() + ")"));
            }
            if (waitingForBonusContactAfterCombat) {
                optionIds.add(CONTACT_PASS);
                contactMeta.add(contactOptionMeta(CONTACT_PASS, "Пропустить дополнительный контакт после боя"));
            } else if (ignoringMonsters) {
                optionIds.add(CONTACT_PASS);
                contactMeta.add(contactOptionMeta(CONTACT_PASS, "Пропустить контакт после «Туманы Р'льеха»"));
            }
            addAvailableContactSpellOptions(current, false, optionIds, contactMeta);
            if (optionIds.isEmpty()) {
                optionIds.add(CONTACT_PASS);
                contactMeta.add(contactOptionMeta(CONTACT_PASS, "Пропустить контакт"));
            }
        }
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("phase", "encounter");
        ctx.put("contactOptions", contactMeta);
        ctx.put("currentLocation", loc);
        ctx.put("currentLocationName", resolveLocationDisplayNameRu(loc));
        ctx.put("activeMysteryId", state.getActiveMysteryId());
        ctx.put("activeMysteryProgress", state.getActiveMysteryProgress());
        ctx.put("activeMysteryGoal", state.getActiveMysteryGoal());
        ctx.put("bonusContactAfterCombat", waitingForBonusContactAfterCombat);
        if (ignoringMonsters) {
            ctx.put("ignoringMonstersForContact", true);
        }
        putInvestigatorConsoleSnapshot(current, ctx);
        Interraction interraction = new Interraction(
                "interaction.contact.title",
                "interaction.contact.choose",
                optionIds,
                ctx);
        state.setActiveAgentId(current.getId());
        state.setLastPrompt("Фаза контактов (" + resolveLocationDisplayNameRu(loc) + "): выберите контакт.");
        return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
    }

    private static Map<String, Object> contactOptionMeta(String id, String label) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", id);
        m.put("label", label);
        return m;
    }

    private void handleContactPhaseChoice(GamePlayer agent, String choice) {
        if (pendingContactSkillReroll != null && pendingContactSkillReroll.agentId.equals(agent.getId())) {
            handleContactSkillRerollChoice(agent, choice);
            return;
        }
        if (pendingCombatState != null && pendingCombatState.getAgentId().equals(agent.getId())) {
            handlePendingCombatChoice(agent, choice);
            return;
        }
        if (pendingClairvoyanceLocationChoice != null && pendingClairvoyanceLocationChoice.agentId().equals(agent.getId())) {
            handleClairvoyanceLocationChoice(agent, choice);
            return;
        }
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
            String prevOutcome = state.getLastOutcome();
            if (prevOutcome == null || prevOutcome.isBlank() || prevOutcome.startsWith("interaction.")) {
                prevOutcome = null;
            }
            if (CANCEL.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                pendingOmenTrackChoice = null;
                String cancelMsg = "Выбор деления круга знамений отменён.";
                state.setLastPrompt(cancelMsg);
                state.setLastOutcome((prevOutcome != null && !prevOutcome.isBlank() && !prevOutcome.startsWith("interaction."))
                        ? (prevOutcome + " " + cancelMsg)
                        : cancelMsg);
                state.appendLog(cancelMsg);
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
                String updateMsg = "Круг знамений обновлён." + notes;
                state.setLastPrompt(updateMsg);
                state.setLastOutcome((prevOutcome != null && !prevOutcome.isBlank() && !prevOutcome.startsWith("interaction."))
                        ? (prevOutcome + " " + updateMsg)
                        : updateMsg);
                state.appendLog(updateMsg);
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
                StringBuilder entryNotes = new StringBuilder();
                onInvestigatorEnteredLocation(agent, dest, entryNotes);
                pendingChosenAdjacentMove = null;
                state.setLastPrompt("Переход в соседнюю локацию: " + dest + "." + entryNotes);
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
                pendingBranchedSecondSection = null;
                return;
            }
            if (hasPendingContactChoiceFor(agent)) {
                return;
            }
            if (pendingBranchedSecondSection != null && pendingBranchedSecondSection.agentId().equals(agent.getId())) {
                if (resumePendingBranchedSecondSection(agent)) {
                    advanceEncounterQueue();
                }
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingMysterySpendClueOffer != null && pendingMysterySpendClueOffer.agentId().equals(agent.getId())) {
            PendingMysterySpendClueOffer offer = pendingMysterySpendClueOffer;
            pendingMysterySpendClueOffer = null;
            if (MYSTERY_SPEND_CLUE_ACCEPT.equalsIgnoreCase(choice != null ? choice.trim() : "")) {
                List<String> hand = agent.getClues();
                if (hand == null || hand.size() < offer.cluesToSpend()) {
                    String msg = "Контакт тайны «" + offer.mysteryTitleRu() + "»: недостаточно улик (нужно "
                            + offer.cluesToSpend() + "). Жетон Древних остался на поле.";
                    state.setLastPrompt(msg);
                    state.setLastOutcome(msg);
                    state.appendLog(msg);
                } else {
                    for (int i = 0; i < offer.cluesToSpend(); i++) {
                        hand.remove(hand.size() - 1);
                    }
                    boolean removedBoardLoc = removeMysteryElderTokenAtLocation(offer.locationId());
                    state.addElderTokensOnCurrentMystery(1);
                    syncActiveMysteryProgressAndGoal();
                    String msg = "Контакт тайны «" + offer.mysteryTitleRu() + "» " + formatLocationPrepositionalRu(offer.locationId())
                            + ": " + offer.preNotes() + " Потрачено улик: " + offer.cluesToSpend() + " (осталось " + hand.size() + ")."
                            + (removedBoardLoc ? " Жетон Древних перенесён на карту тайны" : " Жетон Древних добавлен на карту тайны")
                            + " (" + state.getElderTokensOnCurrentMystery() + "/" + state.getActiveMysteryGoal() + ").";
                    state.setLastPrompt(msg);
                    state.setLastOutcome(msg);
                    state.appendLog(msg);
                }
                state.setLastSelectedAction(MYSTERY_SPEND_CLUE_ACCEPT);
            } else {
                String msg = "Контакт тайны «" + offer.mysteryTitleRu() + "» " + formatLocationPrepositionalRu(offer.locationId())
                        + ": " + offer.preNotes() + " Вы решили не тратить " + offer.cluesToSpend()
                        + " ул. — жетон Древних остался на поле.";
                state.setLastPrompt(msg);
                state.setLastOutcome(msg);
                state.appendLog(msg);
                state.setLastSelectedAction(MYSTERY_SPEND_CLUE_DECLINE);
            }
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
            return;
        }

        if (pendingSearchOffer != null && pendingSearchOffer.agentId().equals(agent.getId())) {
            if (SEARCH_CONTACT_ACCEPT_DARK_PACT_TTKA.equals(choice) || SEARCH_CONTACT_ACCEPT_OFFER.equals(choice)) {
                resolvePendingSearchOffer(agent, true);
            } else if (SEARCH_CONTACT_DECLINE_DARK_PACT_OFFER.equals(choice) || SEARCH_CONTACT_DECLINE_OFFER.equals(choice)) {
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

        if (choice != null && choice.regionMatches(true, 0, CAST_CONTACT_SPELL_PREFIX, 0, CAST_CONTACT_SPELL_PREFIX.length())) {
            String spellId = choice.substring(CAST_CONTACT_SPELL_PREFIX.length()).trim();
            castContactPhaseSpell(agent, spellId);
            return;
        }

        if (choice != null && choice.regionMatches(true, 0, InteractiveCombatEngine.PREFIX_FIGHT_MONSTER, 0,
                InteractiveCombatEngine.PREFIX_FIGHT_MONSTER.length())) {
            String instanceId = InteractiveCombatEngine.parseFightOptionId(choice);
            List<BoardMonster> monstersHere = listActiveBoardMonstersAt(loc);
            BoardMonster target = monstersHere.stream()
                    .filter(m -> m.getInstanceId().equals(instanceId))
                    .findFirst()
                    .orElse(null);
            if (target == null) {
                state.setLastPrompt("Monster not found at this location.");
                state.setLastSelectedAction("INVALID");
                return;
            }
            startMonsterCombatRound(agent, target);
            state.setLastSelectedAction(choice);
            return;
        }

        if (monsters && !agentsClearedMonstersForBonusContact.contains(agent.getId())
                && !agentsIgnoringMonstersForContact.contains(agent.getId())) {
            if (CONTACT_COMBAT_PENDING.equals(choice)) {
                List<BoardMonster> monstersHere = listActiveBoardMonstersAt(loc);
                if (monstersHere.isEmpty()) {
                    advanceEncounterQueue();
                    return;
                }
                startMonsterCombatRound(agent, monstersHere.get(0));
                state.setLastSelectedAction(CONTACT_COMBAT_PENDING);
                return;
            }
            state.setLastPrompt("interaction.contact.invalidChoice");
            state.setLastSelectedAction("INVALID");
            return;
        }

        if (CONTACT_PASS.equals(choice)) {
            waitingForBonusContactAfterCombat = false;
            state.setLastPrompt("Сыщик " + formatAgentDisplayName(agent.getId()) + " пропустил контакт.");
            state.setLastSelectedAction(CONTACT_PASS);
            advanceEncounterQueue();
            return;
        }

        if (CONTACT_OTHER_WORLD_GATE.equals(choice)) {
            handleOtherWorldGateEncounter(agent, loc);
            state.setLastSelectedAction(CONTACT_OTHER_WORLD_GATE);
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            if (!hasPendingContactChoiceFor(agent)) {
                advanceEncounterQueue();
            }
            return;
        }

        if (CONTACT_EXPEDITION.equals(choice)) {
            handleExpeditionEncounter(agent, loc);
            state.setLastSelectedAction(CONTACT_EXPEDITION);
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            if (!hasPendingContactChoiceFor(agent)) {
                advanceEncounterQueue();
            }
            return;
        }

        if (choice != null && choice.regionMatches(true, 0, CONTACT_DEFEATED_INVESTIGATOR_PREFIX, 0,
                CONTACT_DEFEATED_INVESTIGATOR_PREFIX.length())) {
            String allySeatId = choice.substring(CONTACT_DEFEATED_INVESTIGATOR_PREFIX.length()).trim();
            handleDefeatedInvestigatorContact(agent, allySeatId);
            state.setLastSelectedAction(choice);
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            advanceEncounterQueue();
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

        if (CONTACT_MYSTERY.equals(choice)) {
            boolean resolved = handleMysteryTokenContact(agent, loc);
            state.setLastSelectedAction(CONTACT_MYSTERY);
            if (state.getStatus() == EhStatus.FINISHED) {
                return;
            }
            if (resolved && !hasPendingContactChoiceFor(agent)) {
                advanceEncounterQueue();
            }
            return;
        }

        if (CONTACT_KEY_AND_GATE.equals(choice)) {
            handleKeyAndGateContact(agent, loc);
            state.setLastSelectedAction(CONTACT_KEY_AND_GATE);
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
                                    String contactNote = " [карта " + draw.deckKey() + "/" + draw.contactId() + "]";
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
                                        String msg = "Контакт в локации " + formatLocationPrepositionalRu(loc)
                                                + ": " + draw.deckKey() + "/" + draw.contactId() + " (нет правила для ветки "
                                                + boardLoc + ").";
                                        state.setLastPrompt(msg);
                                        state.setLastOutcome(msg);
                                        state.appendLog(msg);
                                    }
                                },
                                () -> {
                                    String msg = "Контакт в локации: нет колоды для " + resolveLocationDisplayNameRu(loc) + ".";
                                    state.setLastPrompt(msg);
                                    state.setLastOutcome(msg);
                                    state.appendLog(msg);
                                });
            } else {
                String msg = "Контакт в локации " + formatLocationPrepositionalRu(loc) + " (колода не подключена).";
                state.setLastPrompt(msg);
                state.setLastOutcome(msg);
                state.appendLog(msg);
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
        return (pendingContactSkillReroll != null && pendingContactSkillReroll.agentId.equals(id))
                || (pendingCombatState != null && pendingCombatState.getAgentId().equals(id))
                || (pendingClairvoyanceLocationChoice != null && pendingClairvoyanceLocationChoice.agentId().equals(id))
                || (pendingMysterySpendClueOffer != null && pendingMysterySpendClueOffer.agentId().equals(id))
                || (pendingSkillImprove != null && pendingSkillImprove.agentId().equals(id))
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

    private void addAvailableContactSpellOptions(
            GamePlayer agent,
            boolean monstersMustBeFought,
            List<String> optionIds,
            List<Map<String, Object>> contactMeta) {
        if (agent == null || agent.getSpells() == null || agent.getSpells().isEmpty()) {
            return;
        }
        if (agentsUsedContactSpellsThisEncounter.contains(agent.getId())) {
            return;
        }
        boolean hasVisibleBoardClue = state.getVisibleClues() != null && !state.getVisibleClues().isEmpty();
        Set<String> seen = new HashSet<>();
        for (String rawId : agent.getSpells()) {
            if (rawId == null || rawId.isBlank()) {
                continue;
            }
            String spellId = rawId.trim();
            if (!seen.add(spellId.toLowerCase(Locale.ROOT))) {
                continue;
            }
            Spell spell = spellService != null ? spellService.findById(spellId) : null;
            if (spell == null || !"contact".equalsIgnoreCase(spell.getPhase())) {
                continue;
            }
            String optId = CAST_CONTACT_SPELL_PREFIX + spellId;
            if (isMistsOfRlyehSpell(spellId, spell)) {
                if (monstersMustBeFought) {
                    optionIds.add(optId);
                    contactMeta.add(contactOptionMeta(optId,
                            "Заклинание «Туманы Р'льеха» (" + spellId + "): проверка Наблюдения — при успехе выбрать контакт без боя с монстрами"));
                }
            } else if (isClairvoyanceSpell(spellId, spell)) {
                if (hasVisibleBoardClue) {
                    optionIds.add(optId);
                    contactMeta.add(contactOptionMeta(optId,
                            "Заклинание «Ясновидение» (" + spellId + "): проверка Воли — при успехе поисковый контакт в локации с уликой (игнорируя монстров)"));
                }
            }
        }
    }

    private static boolean isMistsOfRlyehSpell(String spellId, Spell spell) {
        if ("spell09".equalsIgnoreCase(spellId) || "spell10".equalsIgnoreCase(spellId)) {
            return true;
        }
        if (spell == null || spell.getName() == null) {
            return false;
        }
        String n = spell.getName().trim().toLowerCase(Locale.ROOT);
        return "mists_of_rlyeh".equals(n) || "туманы р'льеха".equals(n);
    }

    private static boolean isClairvoyanceSpell(String spellId, Spell spell) {
        if ("spell01".equalsIgnoreCase(spellId) || "spell02".equalsIgnoreCase(spellId)) {
            return true;
        }
        if (spell == null || spell.getName() == null) {
            return false;
        }
        String n = spell.getName().trim().toLowerCase(Locale.ROOT);
        return "clairvoyance".equals(n) || "ясновидение".equals(n);
    }

    private EhDecision buildClairvoyanceLocationDecision(GamePlayer current) {
        List<String> clueLocs = visibleClueLocations();
        List<String> allowed = pendingClairvoyanceLocationChoice != null
                ? pendingClairvoyanceLocationChoice.clueLocationIds()
                : clueLocs;
        List<String> options = new ArrayList<>();
        List<Map<String, Object>> optionLabels = new ArrayList<>();
        for (String locId : allowed) {
            if (locId == null || locId.isBlank()) {
                continue;
            }
            String optId = CONTACT_CLAIRVOYANCE_PREFIX + locId;
            options.add(optId);
            String locName = resolveLocationDisplayNameRu(locId);
            boolean hasMonsters = hasMonstersAtLocation(locId);
            String lbl = "Поисковый контакт (Ясновидение): " + locName
                    + (hasMonsters ? " [монстры в локации игнорируются]" : "");
            optionLabels.add(mythosOrActionOptionMeta(optId, lbl));
        }
        if (options.isEmpty()) {
            options.add(CONTACT_PASS);
            optionLabels.add(mythosOrActionOptionMeta(CONTACT_PASS, "Нет доступных улик на поле — пропустить контакт"));
        }
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("phase", "contact_clairvoyance_choice");
        ctx.put("clueLocationIds", allowed);
        ctx.put("optionLabels", optionLabels);
        ctx.put("currentLocation", current.getLocation());
        ctx.put("currentLocationName", resolveLocationDisplayNameRu(current.getLocation()));
        putInvestigatorConsoleSnapshot(current, ctx);
        Interraction interraction = new Interraction(
                "interaction.contact.title",
                "Ясновидение: выберите локацию с уликой для поискового контакта (монстры игнорируются).",
                options,
                ctx);
        state.setActiveAgentId(current.getId());
        state.setLastPrompt("Ясновидение: выберите локацию с уликой для поискового контакта.");
        return EhDecision.waitForInput(current.getId(), interraction, NEXT_CYCLE_DELAY_MS);
    }

    private void castContactPhaseSpell(GamePlayer agent, String spellId) {
        if (agent == null) {
            state.setLastSelectedAction("INVALID");
            return;
        }
        if (spellId == null || spellId.isBlank() || agent.getSpells() == null || !agent.getSpells().contains(spellId)) {
            String msg = "Заклинание " + resolveSpellDisplayNameRu(spellId) + " отсутствует в руке.";
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.setLastSelectedAction("INVALID");
            return;
        }
        if (agentsUsedContactSpellsThisEncounter.contains(agent.getId())) {
            String msg = "Сыщик " + formatInvestigatorActorName(agent) + " уже использовал заклинание в этой фазе контактов.";
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.setLastSelectedAction("INVALID");
            return;
        }
        Spell spell = spellService != null ? spellService.findById(spellId) : null;
        if (spell == null || !"contact".equalsIgnoreCase(spell.getPhase())) {
            String msg = "Заклинание " + resolveSpellDisplayNameRu(spellId) + " нельзя разыграть в фазе контактов.";
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.setLastSelectedAction("INVALID");
            return;
        }
        boolean isMists = isMistsOfRlyehSpell(spellId, spell);
        boolean isClairvoy = isClairvoyanceSpell(spellId, spell);
        List<BoardMonster> monstersHere = listActiveBoardMonstersAt(agent.getLocation());
        boolean usedBonusContact = agentsClearedMonstersForBonusContact.contains(agent.getId());
        boolean ignoringMonsters = agentsIgnoringMonstersForContact.contains(agent.getId());
        if (isMists && (monstersHere.isEmpty() || usedBonusContact || ignoringMonsters)) {
            String msg = "Заклинание «Туманы Р'льеха» (" + spellId + ") применяется, когда в вашей локации есть монстры.";
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.setLastSelectedAction("INVALID");
            return;
        }
        List<String> boardClueLocs = visibleClueLocations();
        if (isClairvoy && boardClueLocs.isEmpty()) {
            String msg = "Заклинание «Ясновидение» (" + spellId + "): на поле нет улик для выбора.";
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.setLastSelectedAction("INVALID");
            return;
        }

        agentsUsedContactSpellsThisEncounter.add(agent.getId());
        String normalizedSpellId = spellId.trim();
        state.setLastSelectedAction(CAST_CONTACT_SPELL_PREFIX + normalizedSpellId);

        SpellCastingService.SpellTestSpec spec = SpellCastingService.parseSpellTest(spell.getTest());
        int baseDice = Math.max(1, resolveSkillDiceFor(agent, spec.skill()));
        SpellCastingService.ContactSpellCastResult res = spellCastingService.castContactSpell(agent, normalizedSpellId, baseDice);

        String spellNameRu = resolveSpellDisplayNameRu(normalizedSpellId);
        String skillGenRu = formatSkillGenitiveRu(res.skillKey());
        String who = formatInvestigatorActorName(agent);
        StringBuilder msg = new StringBuilder();
        msg.append("Сыщик ").append(who).append(" разыграл заклинание ").append(spellNameRu)
                .append(" (проверка ").append(skillGenRu)
                .append(", броски=").append(res.castRolls())
                .append(", успехов=").append(res.castSuccesses()).append(" из ").append(res.requiredSuccesses())
                .append(") — ").append(res.castSucceeded() ? "успех" : "провал").append(".");
        msg.append(" Оборот карты (").append(res.backSideEffectRu()).append(").");

        StringBuilder effectNotes = new StringBuilder();
        if (res.healthDelta() != 0) {
            applyHealthDelta(agent, res.healthDelta(), effectNotes);
        }
        if (!agent.isDefeated() && !agent.isEliminated() && res.sanityDelta() != 0) {
            applySanityDelta(agent, res.sanityDelta(), effectNotes);
        }
        if (res.conditionToGainAlias() != null && !res.conditionToGainAlias().isBlank()) {
            applyContactSpellConditionGain(agent, res.conditionToGainAlias(), effectNotes);
        }
        if (res.discardSpellInsteadOfCondition()) {
            if (agent.getSpells() != null) {
                agent.getSpells().remove(normalizedSpellId);
            }
            if (agent.getFlippedSpellIds() != null) {
                agent.getFlippedSpellIds().remove(normalizedSpellId);
            }
        } else if (agent.getFlippedSpellIds() != null) {
            // Двусторонняя карта: «Затем переверните эту карту» — возвращается лицом вверх в руку.
            agent.getFlippedSpellIds().remove(normalizedSpellId);
        }
        for (int i = 0; i < res.cluesToGain(); i++) {
            applyRandomInvestigatorClue(agent, effectNotes);
        }
        if (!effectNotes.isEmpty()) {
            msg.append(effectNotes);
        }

        logger.info("Contact spell cast: agent={} spell={} skill={} rolls={} successes={} passed={}",
                agent.getId(), normalizedSpellId, res.skillKey(), res.castRolls(), res.castSuccesses(), res.castSucceeded());

        if (state.getStatus() == EhStatus.FINISHED || agent.isDefeated() || agent.isEliminated()) {
            String fullMsg = msg.toString().trim();
            state.setLastPrompt(fullMsg);
            state.setLastOutcome(fullMsg);
            state.appendLog(fullMsg);
            if (state.getStatus() != EhStatus.FINISHED) {
                advanceEncounterQueue();
            }
            return;
        }

        if (isMists) {
            if (res.castSucceeded()) {
                agentsIgnoringMonstersForContact.add(agent.getId());
                msg.append(" Монстры в локации игнорируются в этом контакте — выберите доступный контакт.");
            } else {
                msg.append(" Туман не сработал — необходимо вступить в бой с монстром в локации.");
            }
            String fullMsg = msg.toString().trim();
            state.setLastPrompt(fullMsg);
            state.setLastOutcome(fullMsg);
            state.appendLog(fullMsg);
            return;
        }

        if (isClairvoy) {
            if (res.castSucceeded()) {
                pendingClairvoyanceLocationChoice = new PendingClairvoyanceLocationChoice(agent.getId(), boardClueLocs);
                msg.append(" Выберите локацию с уликой для поискового контакта (монстры игнорируются).");
            } else {
                msg.append(" Ясновидение не сработало — выберите контакт как обычно.");
            }
            String fullMsg = msg.toString().trim();
            state.setLastPrompt(fullMsg);
            state.setLastOutcome(fullMsg);
            state.appendLog(fullMsg);
        }
    }

    private void handleClairvoyanceLocationChoice(GamePlayer agent, String choice) {
        PendingClairvoyanceLocationChoice pending = pendingClairvoyanceLocationChoice;
        if (pending == null || agent == null) {
            return;
        }
        String raw = choice != null ? choice.trim() : "";
        if (CONTACT_PASS.equalsIgnoreCase(raw)) {
            pendingClairvoyanceLocationChoice = null;
            state.setLastSelectedAction(CONTACT_PASS);
            advanceEncounterQueue();
            return;
        }
        String targetRaw = raw.regionMatches(true, 0, CONTACT_CLAIRVOYANCE_PREFIX, 0, CONTACT_CLAIRVOYANCE_PREFIX.length())
                ? raw.substring(CONTACT_CLAIRVOYANCE_PREFIX.length()).trim()
                : raw;
        String resolvedTarget = resolveBoardLocationId(targetRaw);
        if (resolvedTarget == null || !pending.clueLocationIds().contains(resolvedTarget)) {
            String msg = "Неверная локация для Ясновидения. Выберите локацию с уликой: "
                    + String.join(", ", pending.clueLocationIds().stream().map(this::resolveLocationDisplayNameRu).toList()) + ".";
            state.setLastPrompt(msg);
            state.setLastSelectedAction("INVALID");
            return;
        }
        pendingClairvoyanceLocationChoice = null;
        String prevOutcome = state.getLastOutcome();
        boolean advance = applyResearchClueAtLocation(agent, resolvedTarget);
        String resMsg = state.getLastPrompt();
        if (prevOutcome != null && !prevOutcome.isBlank() && !prevOutcome.startsWith("interaction.")
                && resMsg != null && !resMsg.isBlank() && !resMsg.contains("Ясновидение")) {
            String combined = prevOutcome.trim() + " -> Ясновидение (" + resolveLocationDisplayNameRu(resolvedTarget) + "): " + resMsg.trim();
            state.setLastPrompt(combined);
            state.setLastOutcome(combined);
        }
        state.setLastSelectedAction(CONTACT_CLAIRVOYANCE_PREFIX + resolvedTarget);
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }
        if (advance && !hasPendingContactChoiceFor(agent)) {
            advanceEncounterQueue();
        }
    }

    private void autoApplyPendingClairvoyanceLocation(GamePlayer agent) {
        PendingClairvoyanceLocationChoice pending = pendingClairvoyanceLocationChoice;
        pendingClairvoyanceLocationChoice = null;
        if (pending == null || agent == null || pending.clueLocationIds().isEmpty()) {
            state.setLastPrompt("Ясновидение (таймаут): нет доступных локаций с уликой.");
            return;
        }
        String firstLoc = pending.clueLocationIds().get(0);
        boolean advance = applyResearchClueAtLocation(agent, firstLoc);
        String note = "Ясновидение (таймаут): выбран поисковый контакт в локации "
                + resolveLocationDisplayNameRu(firstLoc) + ".";
        state.setLastPrompt(note + " " + (state.getLastPrompt() != null ? state.getLastPrompt() : ""));
        state.setLastOutcome(state.getLastPrompt());
        state.setLastSelectedAction(CONTACT_CLAIRVOYANCE_PREFIX + firstLoc);
        if (!advance) {
            // Keep any pending follow-up contact choice (e.g. search offer) intact.
            return;
        }
    }

    private void applyContactSpellConditionGain(GamePlayer agent, String conditionAlias, StringBuilder notes) {
        if (agent == null || conditionAlias == null || conditionAlias.isBlank()) {
            return;
        }
        String id;
        String ruName;
        if ("paranoia".equalsIgnoreCase(conditionAlias)) {
            id = findConditionIdByNameOrDefault("paranoia", "condition06");
            ruName = "Паранойя";
        } else {
            id = findConditionIdByNameOrDefault("hallucinations", "condition07");
            ruName = "Галлюцинации";
        }
        if (agent.getConditionIds() != null && !agent.getConditionIds().contains(id)) {
            agent.getConditionIds().add(id);
            if (notes != null) {
                notes.append(" Получено состояние: ").append(ruName).append(" (").append(id).append(").");
            }
        }
    }

    private String findConditionIdByNameOrDefault(String nameKey, String defaultId) {
        if (conditionService != null) {
            for (Condition c : conditionService.getConditions()) {
                if (c != null && c.getId() != null && c.getName() != null
                        && nameKey.equalsIgnoreCase(c.getName().trim())) {
                    return c.getId().trim();
                }
            }
        }
        return defaultId;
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
        String loc = locationService != null ? locationService.resolveBoardLocationId(locationId) : null;
        if (loc == null) {
            loc = locationId.trim();
        }
        int players = Math.max(1, investigatorCount);
        int toughness = 1;
        if (monsterService != null) {
            Monster def = monsterService.findById(definitionId.trim());
            if (def != null) {
                toughness = calculateBoardMonsterToughness(def, players);
            }
        }
        String instanceId = definitionId.trim() + "@" + loc + "#" + state.getBoardMonsters().size();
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
        int hpBefore = agent.getCurrentHealth();
        int sanBefore = agent.getCurrentSanity();
        spawnBoardMonster(boardLoc, pick.getId(), invCount);
        BoardMonster spawned = findLastBoardMonsterAt(boardLoc, pick.getId());
        if (spawned == null) {
            notes.append(" Засада: не удалось выложить монстра.");
            return false;
        }
        String monsterRu = resolveMonsterDisplayName(pick.getId());
        notes.append(" Засада: ")
                .append(monsterRu)
                .append(" ")
                .append(formatLocationPrepositionalRu(boardLoc))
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
                        .append(resolveMonsterDisplayName(pick.getId()))
                        .append(" побеждён (")
                        .append(duel.roundsPlayed())
                        .append(" раунд(ов)).");
            } else {
                spawned.setRemainingToughness(Math.max(0, duel.monsterHealthLeft()));
                notes.append(" Бой: ")
                        .append(resolveMonsterDisplayName(pick.getId()))
                        .append(" выжил (осталось ")
                        .append(spawned.getRemainingToughness())
                        .append(", ")
                        .append(duel.roundsPlayed())
                        .append(" раунд(ов)).");
            }
            if (agent.getCurrentHealth() != hpBefore) {
                notes.append(" [Здоровье ").append(formatInvestigatorActorName(agent)).append(": ")
                        .append(hpBefore).append(" -> ").append(agent.getCurrentHealth()).append("/").append(agent.getMaxHealth()).append("]");
            }
            if (agent.getCurrentSanity() != sanBefore) {
                notes.append(" [Рассудок ").append(formatInvestigatorActorName(agent)).append(": ")
                        .append(sanBefore).append(" -> ").append(agent.getCurrentSanity()).append("/").append(agent.getMaxSanity()).append("]");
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
        onInvestigatorEnteredLocation(agent, dest, notes);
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
            logger.info("Location contact discard_chosen_gate: gate missing or forbidden locationId={}", locationId);
            notes.append(describeCannotCloseGateReasonRu(locationId));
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
        if (m == null) {
            return "?";
        }
        return resolveMonsterDisplayName(m.getDefinitionId()) + " " + formatLocationPrepositionalRu(m.getLocationId())
                + " (стойкость " + m.getRemainingToughness() + ", " + m.getInstanceId() + ")";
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

    private int puzzleBoxDicePool(GamePlayer agent) {
        int baseObs = Math.max(1, resolveSkillDiceFor(agent, "observation"));
        return Math.max(1, baseObs - 2);
    }

    private boolean applyRest(GamePlayer agent) {
        if (state.isMythosRestForbidden()) {
            state.setLastPrompt("Нельзя отдыхать: запрещено активной картой Мифа.");
            return false;
        }
        if (hasMonstersAtLocation(agent.getLocation())) {
            state.setLastPrompt("Нельзя отдыхать, пока в этой локации есть монстры.");
            return false;
        }
        int hpBefore = agent.getCurrentHealth();
        int sanBefore = agent.getCurrentSanity();
        boolean hasKingJamesBible = hasAssetId(agent, "asset20");
        if (agent.getCurrentHealth() < agent.getMaxHealth()) {
            agent.setCurrentHealth(agent.getCurrentHealth() + 1);
        }
        if (agent.getCurrentSanity() < agent.getMaxSanity()) {
            agent.setCurrentSanity(agent.getCurrentSanity() + 1);
        }
        if (hasKingJamesBible && agent.getCurrentSanity() < agent.getMaxSanity()) {
            agent.setCurrentSanity(agent.getCurrentSanity() + 1);
        }
        agent.addFocusTokens(1);
        StringBuilder restNotes = new StringBuilder();
        if (agent.getCurrentHealth() > hpBefore) {
            restNotes.append(" Здоровье +1 (").append(agent.getCurrentHealth()).append("/").append(agent.getMaxHealth()).append(").");
        }
        if (agent.getCurrentSanity() > sanBefore) {
            int sanGain = agent.getCurrentSanity() - sanBefore;
            restNotes.append(" Рассудок +").append(sanGain).append(" (").append(agent.getCurrentSanity()).append("/").append(agent.getMaxSanity()).append(")");
            if (hasKingJamesBible) {
                restNotes.append(" [вкл. +1 от Библии короля Якова]");
            }
            restNotes.append(".");
        } else if (hasKingJamesBible) {
            restNotes.append(" Рассудок на максимуме (Библия короля Якова).");
        }
        tryRecoverRestCondition(agent, restNotes);
        String restSummary = "Сыщик " + formatInvestigatorActorName(agent) + " отдохнул."
                + (restNotes.isEmpty() ? " Здоровье и рассудок уже на максимуме." : restNotes.toString());
        if (hasAssetId(agent, "asset21")) {
            pendingPuzzleBoxRest = new PendingPuzzleBoxRest(agent.getId(), restSummary);
            int pool = puzzleBoxDicePool(agent);
            state.setLastPrompt(restSummary + " У вас есть Шкатулка с секретом (asset21): можно пройти проверку Наблюдения - 2 (кубиков: "
                    + pool + "), чтобы попытаться открыть её (при успехе сбросьте шкатулку и возьмите 1 артефакт).");
            state.setLastOutcome(restSummary);
            state.appendLog(restSummary);
            return true;
        }
        state.setLastPrompt(restSummary);
        return true;
    }

    private EhDecision buildPuzzleBoxRestDecision(GamePlayer agent) {
        int baseObs = Math.max(1, resolveSkillDiceFor(agent, "observation"));
        int pool = Math.max(1, baseObs - 2);
        List<String> opts = new ArrayList<>();
        List<Map<String, Object>> labels = new ArrayList<>();
        opts.add(PUZZLE_BOX_OPEN);
        labels.add(mythosOrActionOptionMeta(PUZZLE_BOX_OPEN,
                "Попробовать открыть Шкатулку с секретом (проверка Наблюдение - 2, кубиков: " + pool + ")"));
        opts.add(PUZZLE_BOX_SKIP);
        labels.add(mythosOrActionOptionMeta(PUZZLE_BOX_SKIP,
                "Не открывать Шкатулку с секретом"));
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("phase", "rest_puzzle_box");
        ctx.put("optionLabels", labels);
        ctx.put("observationDice", baseObs);
        ctx.put("puzzleBoxPool", pool);
        putInvestigatorConsoleSnapshot(agent, ctx);
        Interraction interraction = new Interraction(
                "interaction.puzzleBoxRest.title",
                "interaction.puzzleBoxRest.choose",
                opts,
                ctx);
        state.setActiveAgentId(agent.getId());
        state.setLastPrompt("Отдых выполнен. У вас есть Шкатулка с секретом (asset21): пройти проверку Наблюдения - 2 (кубиков: "
                + pool + "), чтобы попытаться открыть её и получить 1 артефакт?");
        return EhDecision.waitForInput(agent.getId(), interraction, NEXT_CYCLE_DELAY_MS);
    }

    private void handlePuzzleBoxRestChoice(GamePlayer agent, String choice) {
        pendingPuzzleBoxReroll = null;
        String upper = choice != null ? choice.trim().toUpperCase(Locale.ROOT) : "";
        if (PUZZLE_BOX_OPEN.equals(upper) || "OPEN_PUZZLE_BOX".equals(upper) || "TRY_PUZZLE_BOX".equals(upper) || "OPEN".equals(upper)) {
            completePuzzleBoxRestChoice(agent, PUZZLE_BOX_OPEN, false);
            return;
        }
        if (PUZZLE_BOX_SKIP.equals(upper) || CANCEL.equalsIgnoreCase(choice) || "SKIP".equals(upper) || "DECLINE".equals(upper) || "NO".equals(upper)) {
            completePuzzleBoxRestChoice(agent, PUZZLE_BOX_SKIP, false);
            return;
        }
        state.setLastPrompt("Неверный выбор. Выберите PUZZLE_BOX_OPEN или PUZZLE_BOX_SKIP.");
        state.setLastSelectedAction("INVALID");
    }

    private void completePuzzleBoxRestChoice(GamePlayer agent, String decision, boolean timedOut) {
        PendingPuzzleBoxRest pending = pendingPuzzleBoxRest;
        pendingPuzzleBoxRest = null;
        pendingPuzzleBoxReroll = null;
        String restSummary = pending != null && pending.restSummary() != null && !pending.restSummary().isBlank()
                ? pending.restSummary()
                : ("Сыщик " + formatInvestigatorActorName(agent) + " отдохнул.");
        if (PUZZLE_BOX_OPEN.equalsIgnoreCase(decision) && hasAssetId(agent, "asset21")) {
            int dicePool = puzzleBoxDicePool(agent);
            SkillCheckService.SkillCheckResult check = rollSkillCheckForAgent(agent, "observation", dicePool);
            List<Integer> rolls = check.rolls() != null ? new ArrayList<>(check.rolls()) : new ArrayList<>();
            int successes = countSuccessesForAgentRolls(agent, rolls);
            if (successes >= 1) {
                finishPuzzleBoxRestOutcome(agent, restSummary, dicePool, rolls, successes, "");
                return;
            }
            if (!timedOut && canOfferDieReroll(agent, rolls)) {
                pendingPuzzleBoxReroll = new PendingPuzzleBoxReroll(agent.getId(), restSummary, dicePool, rolls);
                String rerollPrompt = buildPuzzleBoxRerollPromptRu(agent, pendingPuzzleBoxReroll, successes);
                state.setLastPrompt(rerollPrompt);
                state.setLastOutcome(rerollPrompt);
                state.appendLog(restSummary + " Проверка Наблюдения - 2 для «Шкатулки с секретом»: броски "
                        + rolls + " (успехов: 0). Можно перебросить кубик за улику или жетон фокуса.");
                state.setLastSelectedAction(PUZZLE_BOX_OPEN);
                return;
            }
            finishPuzzleBoxRestOutcome(agent, restSummary, dicePool, rolls, 0, "");
            return;
        }
        String msg = restSummary + (timedOut
                ? " Шкатулка с секретом не открывалась (таймаут)."
                : " Шкатулка с секретом не открывалась.");
        state.setLastPrompt(msg);
        state.setLastOutcome(msg);
        completeAction(agent, "REST", msg);
    }

    private EhDecision buildPuzzleBoxRerollDecision(GamePlayer agent) {
        PendingPuzzleBoxReroll reroll = pendingPuzzleBoxReroll;
        int successes = countSuccessesForAgentRolls(agent, reroll.currentRolls);
        List<String> opts = new ArrayList<>();
        List<Map<String, Object>> labels = new ArrayList<>();
        appendDieRerollOptionsRu(agent, reroll.currentRolls, successes, 1,
                PUZZLE_BOX_REROLL_CLUE_PREFIX, PUZZLE_BOX_REROLL_FOCUS_PREFIX,
                PUZZLE_BOX_ACCEPT_FAIL, "Принять провал (шкатулка остаётся у сыщика)",
                opts, labels);
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("phase", "rest_puzzle_box_reroll");
        ctx.put("optionLabels", labels);
        ctx.put("currentRolls", List.copyOf(reroll.currentRolls));
        ctx.put("cluesInHand", agent.getClues() != null ? agent.getClues().size() : 0);
        ctx.put("focusTokens", agent.getFocusTokens());
        putInvestigatorConsoleSnapshot(agent, ctx);
        Interraction interraction = new Interraction(
                "interaction.puzzleBoxReroll.title",
                "interaction.puzzleBoxReroll.choose",
                opts,
                ctx);
        state.setActiveAgentId(agent.getId());
        state.setLastPrompt(buildPuzzleBoxRerollPromptRu(agent, reroll, successes));
        return EhDecision.waitForInput(agent.getId(), interraction, NEXT_CYCLE_DELAY_MS);
    }

    private String buildPuzzleBoxRerollPromptRu(GamePlayer agent, PendingPuzzleBoxReroll reroll, int successes) {
        int cluesCount = agent.getClues() != null ? agent.getClues().size() : 0;
        int focusCount = agent.getFocusTokens();
        String hist = reroll.rerollHistoryNotes.length() > 0 ? reroll.rerollHistoryNotes.toString() : "";
        return "Шкатулка с секретом (Наблюдение - 2): броски " + reroll.currentRolls + " (успехов: " + successes + ", нужно 1)."
                + hist + " Улик в руке: " + cluesCount + ", фокус: " + focusCount
                + ". Выберите кубик для переброса за улику/фокус или примите провал.";
    }

    private void handlePuzzleBoxRerollChoice(GamePlayer agent, String choice) {
        String trimmed = choice != null ? choice.trim() : "";
        String upper = trimmed.toUpperCase(Locale.ROOT);
        if (PUZZLE_BOX_ACCEPT_FAIL.equals(upper) || CANCEL.equalsIgnoreCase(trimmed)
                || "ACCEPT".equals(upper) || "CONTINUE".equals(upper) || "SKIP".equals(upper)) {
            resolvePendingPuzzleBoxReroll(agent, PUZZLE_BOX_ACCEPT_FAIL, false);
            return;
        }
        if (parseDieRerollIndex(trimmed, PUZZLE_BOX_REROLL_CLUE_PREFIX) != null
                || parseDieRerollIndex(trimmed, PUZZLE_BOX_REROLL_FOCUS_PREFIX) != null) {
            resolvePendingPuzzleBoxReroll(agent, trimmed, false);
            return;
        }
        state.setLastPrompt("Неверный выбор переброса. Выберите кубик для переброса или PUZZLE_BOX_ACCEPT_FAIL.");
        state.setLastSelectedAction("INVALID");
    }

    private void resolvePendingPuzzleBoxReroll(GamePlayer agent, String choice, boolean timedOut) {
        PendingPuzzleBoxReroll reroll = pendingPuzzleBoxReroll;
        if (reroll == null) {
            return;
        }
        String trimmed = choice != null ? choice.trim() : "";
        Integer clueIdx = !timedOut ? parseDieRerollIndex(trimmed, PUZZLE_BOX_REROLL_CLUE_PREFIX) : null;
        Integer focusIdx = !timedOut ? parseDieRerollIndex(trimmed, PUZZLE_BOX_REROLL_FOCUS_PREFIX) : null;
        boolean didReroll = false;
        if (clueIdx != null && clueIdx >= 0 && clueIdx < reroll.currentRolls.size()
                && agent.getClues() != null && !agent.getClues().isEmpty()) {
            String spentClue = agent.getClues().remove(agent.getClues().size() - 1);
            returnClueCardToDepo(spentClue);
            int oldVal = reroll.currentRolls.get(clueIdx);
            int newVal = rollSingleDieForAgent(agent, "observation");
            reroll.currentRolls.set(clueIdx, newVal);
            reroll.rerollsPerformed++;
            String note = " Переброс кубика #" + (clueIdx + 1) + " за улику (" + spentClue + "): " + oldVal + " -> " + newVal + ".";
            reroll.rerollHistoryNotes.append(note);
            state.appendLog("Шкатулка с секретом: " + note.trim());
            didReroll = true;
        } else if (focusIdx != null && focusIdx >= 0 && focusIdx < reroll.currentRolls.size()
                && agent.getFocusTokens() > 0) {
            agent.addFocusTokens(-1);
            int oldVal = reroll.currentRolls.get(focusIdx);
            int newVal = rollSingleDieForAgent(agent, "observation");
            reroll.currentRolls.set(focusIdx, newVal);
            reroll.rerollsPerformed++;
            String note = " Переброс кубика #" + (focusIdx + 1) + " за фокус: " + oldVal + " -> " + newVal + ".";
            reroll.rerollHistoryNotes.append(note);
            state.appendLog("Шкатулка с секретом: " + note.trim());
            didReroll = true;
        }
        int successes = countSuccessesForAgentRolls(agent, reroll.currentRolls);
        if (didReroll && successes >= 1) {
            pendingPuzzleBoxReroll = null;
            String hist = reroll.rerollHistoryNotes.length() > 0 ? reroll.rerollHistoryNotes.toString() : "";
            state.setLastSelectedAction(trimmed);
            finishPuzzleBoxRestOutcome(agent, reroll.restSummary, reroll.dicePool, reroll.currentRolls, successes, hist);
            return;
        }
        if (didReroll && canOfferDieReroll(agent, reroll.currentRolls)) {
            String prompt = buildPuzzleBoxRerollPromptRu(agent, reroll, successes);
            state.setLastPrompt(prompt);
            state.setLastOutcome(prompt);
            state.setLastSelectedAction(trimmed);
            return;
        }
        pendingPuzzleBoxReroll = null;
        String hist = reroll.rerollHistoryNotes.length() > 0 ? reroll.rerollHistoryNotes.toString() : "";
        state.setLastSelectedAction(timedOut ? "TIMEOUT" : trimmed);
        finishPuzzleBoxRestOutcome(agent, reroll.restSummary, reroll.dicePool, reroll.currentRolls, successes, hist);
    }

    private void finishPuzzleBoxRestOutcome(GamePlayer agent,
                                            String restSummary,
                                            int dicePool,
                                            List<Integer> rolls,
                                            int successes,
                                            String rerollHist) {
        String rollsStr = rolls != null ? rolls.toString() : "[]";
        String msg;
        if (successes >= 1 && hasAssetId(agent, "asset21")) {
            discardAssetFromAgentAndReturnToDepo(agent, "asset21");
            StringBuilder artifactNotes = new StringBuilder();
            grantRandomArtifactToAgent(agent, artifactNotes);
            msg = restSummary
                    + " Проверка Наблюдения - 2 для «Шкатулки с секретом» пройдена (кубиков: " + dicePool
                    + ", броски: " + rollsStr + ", успехов: " + successes + ")." + rerollHist
                    + " Шкатулка с секретом сброшена." + artifactNotes;
        } else {
            msg = restSummary
                    + " Проверка Наблюдения - 2 для «Шкатулки с секретом» провалена (кубиков: " + dicePool
                    + ", броски: " + rollsStr + ", успехов: " + successes + ")." + rerollHist
                    + " Шкатулка с секретом остаётся у сыщика.";
        }
        state.setLastPrompt(msg);
        state.setLastOutcome(msg);
        completeAction(agent, "REST", msg);
    }

    private List<Integer> successFacesForAgent(GamePlayer agent) {
        List<String> activeConds = agent != null && agent.getConditionIds() != null ? agent.getConditionIds() : List.of();
        boolean hasCurse = false;
        boolean hasBless = false;
        for (String c : activeConds) {
            if (c == null) {
                continue;
            }
            String id = c.trim().toLowerCase(Locale.ROOT);
            if ("cursed".equals(id) || "condition25".equals(id) || "cond25".equals(id)
                    || "condition16".equals(id) || "condition17".equals(id)) {
                hasCurse = true;
            } else if ("bless".equals(id) || "condition22".equals(id) || "condition23".equals(id) || "condition24".equals(id)) {
                hasBless = true;
            }
        }
        if (hasCurse) {
            return List.of(6);
        }
        if (hasBless) {
            return List.of(4, 5, 6);
        }
        return List.of(5, 6);
    }

    private int countSuccessesForAgentRolls(GamePlayer agent, List<Integer> rolls) {
        if (rolls == null || rolls.isEmpty()) {
            return 0;
        }
        List<Integer> faces = successFacesForAgent(agent);
        int succ = 0;
        for (Integer r : rolls) {
            if (r != null && faces.contains(r)) {
                succ++;
            }
        }
        return succ;
    }

    private int rollSingleDieForAgent(GamePlayer agent, String skillKey) {
        List<String> activeConditions = agent != null && agent.getConditionIds() != null
                ? new ArrayList<>(agent.getConditionIds())
                : List.of();
        SkillCheckService svc = skillCheckService != null ? skillCheckService : new SkillCheckService();
        SkillCheckService.SkillCheckResult res = svc.rollWithConditionRules(
                resolveInvestigatorKey(agent),
                skillKey != null && !skillKey.isBlank() ? skillKey : "observation",
                1,
                activeConditions,
                abilityRuntime,
                new java.security.SecureRandom());
        if (agent != null && res.discardedConditions() != null && !res.discardedConditions().isEmpty()
                && agent.getConditionIds() != null) {
            for (String discarded : res.discardedConditions()) {
                boolean removed = agent.getConditionIds().removeIf(c ->
                        c != null && (c.equalsIgnoreCase(discarded)
                                || ("cond25".equalsIgnoreCase(discarded) && "condition25".equalsIgnoreCase(c))
                                || ("condition25".equalsIgnoreCase(discarded) && "cond25".equalsIgnoreCase(c))));
                if (removed) {
                    returnConditionCardToDepo(discarded);
                    state.appendLog("Condition " + discarded + " discarded on reroll " + res.rolls() + ".");
                }
            }
        }
        if (res.rolls() == null || res.rolls().isEmpty()) {
            return 1;
        }
        return res.rolls().get(0);
    }

    private List<Integer> nonSuccessDieIndices(GamePlayer agent, List<Integer> rolls) {
        List<Integer> out = new ArrayList<>();
        if (rolls == null || rolls.isEmpty()) {
            return out;
        }
        List<Integer> faces = successFacesForAgent(agent);
        for (int i = 0; i < rolls.size(); i++) {
            Integer v = rolls.get(i);
            if (v == null || !faces.contains(v)) {
                out.add(i);
            }
        }
        if (out.isEmpty()) {
            for (int i = 0; i < rolls.size(); i++) {
                out.add(i);
            }
        }
        return out;
    }

    private boolean canOfferDieReroll(GamePlayer agent, List<Integer> rolls) {
        if (agent == null || rolls == null || rolls.isEmpty()) {
            return false;
        }
        boolean hasClues = agent.getClues() != null && !agent.getClues().isEmpty();
        boolean hasFocus = agent.getFocusTokens() > 0;
        return hasClues || hasFocus;
    }

    private Integer parseDieRerollIndex(String choice, String prefix) {
        if (choice == null || prefix == null || !choice.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return null;
        }
        try {
            return Integer.parseInt(choice.substring(prefix.length()).trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private void appendDieRerollOptionsRu(GamePlayer agent,
                                           List<Integer> rolls,
                                           int currentSuccesses,
                                           int need,
                                           String cluePrefix,
                                           String focusPrefix,
                                           String acceptFailId,
                                           String acceptFailLabel,
                                           List<String> opts,
                                           List<Map<String, Object>> labels) {
        boolean hasClues = agent.getClues() != null && !agent.getClues().isEmpty();
        int cluesCount = hasClues ? agent.getClues().size() : 0;
        int focusCount = agent.getFocusTokens();
        List<Integer> rerollable = nonSuccessDieIndices(agent, rolls);
        if (currentSuccesses < need) {
            if (hasClues) {
                for (int idx : rerollable) {
                    String id = cluePrefix + idx;
                    opts.add(id);
                    labels.add(mythosOrActionOptionMeta(id,
                            "Перебросить кубик #" + (idx + 1) + " (выпало " + rolls.get(idx)
                                    + ") - потратить 1 улику (улик: " + cluesCount + ")"));
                }
            }
            if (focusCount > 0) {
                for (int idx : rerollable) {
                    String id = focusPrefix + idx;
                    opts.add(id);
                    labels.add(mythosOrActionOptionMeta(id,
                            "Перебросить кубик #" + (idx + 1) + " (выпало " + rolls.get(idx)
                                    + ") - потратить 1 фокус (фокус: " + focusCount + ")"));
                }
            }
        }
        opts.add(acceptFailId);
        labels.add(mythosOrActionOptionMeta(acceptFailId, acceptFailLabel));
    }

    private void discardAssetFromAgentAndReturnToDepo(GamePlayer agent, String assetId) {
        if (agent == null || assetId == null || assetId.isBlank()) {
            return;
        }
        String want = assetId.trim();
        if (agent.getAssets() != null) {
            for (int i = 0; i < agent.getAssets().size(); i++) {
                String cur = agent.getAssets().get(i);
                if (cur != null && want.equalsIgnoreCase(cur.trim())) {
                    agent.getAssets().remove(i);
                    break;
                }
            }
        }
        if (depo != null && assetService != null) {
            assetService.getAssets().stream()
                    .filter(a -> a != null && want.equalsIgnoreCase(a.getId()))
                    .findFirst()
                    .ifPresent(depo::returnAsset);
        }
    }

    private void tryRecoverRestCondition(GamePlayer agent, StringBuilder notes) {
        if (conditionService == null || agent == null || agent.getConditionIds() == null || agent.getConditionIds().isEmpty()) {
            return;
        }
        List<String> restConds = new ArrayList<>();
        for (String condId : agent.getConditionIds()) {
            Condition c = conditionService.findById(condId);
            if (c != null && "rest".equalsIgnoreCase(c.getAction())) {
                restConds.add(condId);
            }
        }
        if (restConds.isEmpty()) {
            return;
        }
        java.security.SecureRandom rng = new java.security.SecureRandom();
        for (String condId : restConds) {
            int die = rng.nextInt(6) + 1;
            if (die >= 5) {
                agent.getConditionIds().remove(condId);
                returnConditionCardToDepo(condId);
                notes.append(" Discarded condition ").append(condId).append(" on rest roll ").append(die).append(".");
            }
        }
    }

    private boolean applyPrepareForTravel(GamePlayer agent) {
        if (agent.getTickets() != null && agent.getTickets().size() >= 2) {
            state.setLastPrompt("У сыщика уже максимум билетов (2) — подготовка к путешествию недоступна.");
            return false;
        }
        Location current = locationService.findById(agent.getLocation()).orElse(null);
        if (current == null || !current.isCity()) {
            state.setLastPrompt("Подготовка к путешествию доступна только в городах.");
            return false;
        }
        boolean canTrain = current.getTrain() != null && !current.getTrain().isBlank()
                && state.getTicketsBankTrain() > 0;
        boolean canShip = current.getShip() != null && !current.getShip().isBlank()
                && state.getTicketsBankShip() > 0;
        if (!canTrain && !canShip) {
            state.setLastPrompt("В этом городе нет доступных маршрутов или билетов.");
            return false;
        }
        if (canTrain && canShip) {
            pendingPrepareTravel = new PendingPrepareTravel(agent.getId(), true, true);
            state.setLastPrompt("Выберите билет на поезд или на корабль.");
            return true;
        }
        String ticket = canTrain ? "train" : "ship";
        String grantNote = grantTravelTicket(agent, ticket);
        state.setLastPrompt("Сыщик " + formatInvestigatorActorName(agent)
                + " подготовился к путешествию и получил билет " + ("train".equals(ticket) ? "на поезд" : "на корабль") + "."
                + grantNote);
        return true;
    }

    private String grantTravelTicket(GamePlayer agent, String ticketType) {
        if ("train".equalsIgnoreCase(ticketType) && state.getTicketsBankTrain() > 0) {
            state.setTicketsBankTrain(state.getTicketsBankTrain() - 1);
        } else if ("ship".equalsIgnoreCase(ticketType) && state.getTicketsBankShip() > 0) {
            state.setTicketsBankShip(state.getTicketsBankShip() - 1);
        }
        agent.getTickets().add(ticketType);
        StringBuilder note = new StringBuilder(" (билеты: ")
                .append(agent.getTickets().stream().map(t -> "train".equalsIgnoreCase(t) ? "поезд" : "корабль").reduce((a, b) -> a + ", " + b).orElse("нет"))
                .append(").");
        while (agent.getTickets().size() > 2) {
            String removed = agent.getTickets().remove(0);
            returnTicketToBank(removed);
            note.append(" Лишний билет (").append("train".equalsIgnoreCase(removed) ? "поезд" : "корабль").append(") сброшен (максимум 2).");
        }
        return note.toString();
    }

    private void returnTicketToBank(String ticketType) {
        if ("train".equalsIgnoreCase(ticketType)) {
            state.setTicketsBankTrain(state.getTicketsBankTrain() + 1);
        } else if ("ship".equalsIgnoreCase(ticketType)) {
            state.setTicketsBankShip(state.getTicketsBankShip() + 1);
        }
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
        return applyResearchClueAtLocation(agent, locationId);
    }

    private boolean applyResearchClueAtLocation(GamePlayer agent, String locationId) {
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
        String contactNote = " [поисковый контакт " + searchDraw.deckFolder()
                + "/" + searchDraw.contactId() + "]";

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
        int dicePool = Math.max(1, resolveObservationFor(agent) - 1);
        SkillCheckService.SkillCheckResult check = rollSkillCheckForAgent(agent, "observation", dicePool);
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
        String stem = "search".equals(resolutionKind)
                ? "Поисковый контакт"
                : ("expedition".equals(resolutionKind)
                        ? "Экспедиционный контакт"
                        : (("another".equals(resolutionKind) || "rumor_another".equals(resolutionKind))
                                ? "Контакт в Ином мире"
                                : "Контакт в локации"));
        String locPrep = formatLocationPrepositionalRu(locationId);
        String cardTextRu = resolveContactCardTextRu(rule);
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
                        "Location contact optional spend-clue offer pending: boardLocation={} {}",
                        locationId,
                        searchContactRuleKeyPrefix(rule));
                String offerMsg = "По желанию: "
                        + SearchContactOptionalOfferParser.spendClueOfferSummaryRu(spendClue.get())
                        + ". Согласиться или отказаться." + preNotes + contactNote;
                state.setLastPrompt(offerMsg);
                state.setLastOutcome(offerMsg);
                state.appendLog(offerMsg);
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
                        "Location contact optional spend-spell offer pending: boardLocation={} {}",
                        locationId,
                        searchContactRuleKeyPrefix(rule));
                String offerMsg = "По желанию: сбросить "
                        + spendSpell.get().spellsToSpend()
                        + " заклинание(й)"
                        + ", затем "
                        + SearchContactOptionalOfferParser.spendSpellOfferSummaryRu(spendSpell.get())
                        + ". Согласиться или отказаться." + preNotes + contactNote;
                state.setLastPrompt(offerMsg);
                state.setLastOutcome(offerMsg);
                state.appendLog(offerMsg);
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
                        "Location contact optional improve-skill offer pending: boardLocation={} {}",
                        locationId,
                        searchContactRuleKeyPrefix(rule));
                String offerMsg = "По желанию: "
                        + SearchContactOptionalOfferParser.improveSkillOfferSummaryRu(improveSkill.get())
                        + ". Согласиться или отказаться." + preNotes + contactNote;
                state.setLastPrompt(offerMsg);
                state.setLastOutcome(offerMsg);
                state.appendLog(offerMsg);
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
                            "Location contact optional delay offer pending: boardLocation={} {}",
                            locationId,
                            searchContactRuleKeyPrefix(rule));
                    String offerMsg = "По желанию: "
                            + delayOfferSummaryForAgent(agent, delay.get())
                            + ". Согласиться или отказаться." + preNotes + contactNote;
                    state.setLastPrompt(offerMsg);
                    state.setLastOutcome(offerMsg);
                    state.appendLog(offerMsg);
                    return false;
                }
                logger.info(
                        "Location contact optional delay offer skipped (no applicable pay effects): boardLocation={} {}",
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
                            "Location contact optional take-condition offer pending: boardLocation={} {}",
                            locationId,
                            searchContactRuleKeyPrefix(rule));
                    state.setLastPrompt(
                            "По желанию: "
                                    + SearchContactOptionalOfferParser.takeConditionOfferSummaryRu(takeCondition.get())
                                    + ". Согласиться или отказаться."
                                    + preNotes
                                    + contactNote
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
                        state.setLastPrompt(stem + " предложение контакта: отсутствует id улики." + preNotes + contactNote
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
                    String offerMsg = "Предложение контакта (" + cid + "): " + optionalAcquireSummaryRu(parsed.get()).trim()
                            + ". Согласиться или отказаться." + preNotes + contactNote;
                    state.setLastPrompt(offerMsg);
                    state.setLastOutcome(offerMsg);
                    state.appendLog(offerMsg);
                    return false;
                }
            }
        }
        if (rule.isSkipSkillCheck()) {
            StringBuilder skipNotes = new StringBuilder();
            boolean needsSkillChoice = applyContactResolutionEffects(
                    agent, found, rule.getOnSuccessEffects(), SearchContactEffectPhase.RESOLUTION_SUCCESS, skipNotes);
            logSearchContactResolution(locationId, rule, "onSuccess", rule.getOnSuccessEffects(), agent);
            String msg = stem + " без проверки " + locPrep + "." + cardTextRu + preNotes + skipNotes
                    + contactNote
                    + searchContactResolutionSuffix(
                            agent, rule, "onSuccess", rule.getOnSuccessEffects(), logDeckOverride, logContactOverride, resolutionKind);
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.appendLog(msg);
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
                String firstLine = " Засада: " + (won ? "победа" : "поражение") + " -> " + branchRu + ".";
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
                String msg = stem + " (засада отбита) " + locPrep + "." + cardTextRu + preNotes + successNotes + contactNote
                        + searchContactResolutionSuffix(
                                agent, rule, "onSuccess", rule.getOnSuccessEffects(), logDeckOverride, logContactOverride, resolutionKind);
                state.setLastPrompt(msg);
                state.setLastOutcome(msg);
                state.appendLog(msg);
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
            String msg = stem + " (засада - поражение) " + locPrep + "." + cardTextRu + preNotes + failureNotes + contactNote
                    + searchContactResolutionSuffix(
                            agent, rule, "onFailure", rule.getOnFailureEffects(), logDeckOverride, logContactOverride, resolutionKind);
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.appendLog(msg);
            return !needsChoice;
        }
        int diceBonus = rule.getDiceBonus();
        String skillDisplay = formatSearchContactSkillDisplay(skillKey, diceBonus);
        int dicePool = Math.max(1, resolveSkillDiceFor(agent, skillKey) + diceBonus);
        SkillCheckService.SkillCheckResult check = rollSkillCheckForAgent(agent, skillKey, dicePool);
        List<Integer> rolls = check.rolls() != null ? new ArrayList<>(check.rolls()) : new ArrayList<>();
        int successes = countSuccessesForAgentRolls(agent, rolls);
        int need = Math.max(1, rule.getSuccessesRequired());
        boolean success = successes >= need;
        if (!success && canOfferDieReroll(agent, rolls)) {
            pendingContactSkillReroll = new PendingContactSkillReroll(
                    agent.getId(),
                    locationId,
                    found,
                    contactNote,
                    null,
                    rule,
                    logDeckOverride,
                    logContactOverride,
                    resolutionKind,
                    stem,
                    preNotes,
                    null,
                    ContactCheckStage.FIRST_CHECK,
                    skillKey,
                    diceBonus,
                    dicePool,
                    formatSkillNameRu(skillDisplay),
                    need,
                    cardTextRu,
                    rolls);
            String prompt = buildContactSkillRerollPromptRu(agent, pendingContactSkillReroll, successes);
            state.setLastPrompt(prompt);
            state.setLastOutcome(prompt);
            state.appendLog(stem + " (" + formatLocationPrepositionalRu(locationId) + "): проверка "
                    + formatSkillNameRu(skillDisplay) + ", броски " + rolls + ", успехов " + successes
                    + " (нужно " + need + ") — можно перебросить кубик за улику или фокус.");
            return false;
        }
        return resolveContactFirstCheckOutcome(
                agent,
                locationId,
                found,
                contactNote,
                rule,
                logDeckOverride,
                logContactOverride,
                resolutionKind,
                stem,
                preNotes,
                skillDisplay,
                rolls,
                successes,
                need,
                cardTextRu,
                "");
    }

    private boolean resolveContactFirstCheckOutcome(
            GamePlayer agent,
            String locationId,
            Clue found,
            String contactNote,
            SearchContactDefinition rule,
            String logDeckOverride,
            String logContactOverride,
            String resolutionKind,
            String stem,
            String preNotes,
            String skillDisplay,
            List<Integer> rolls,
            int successes,
            int need,
            String cardTextRu,
            String rerollNotes) {
        String locPrep = formatLocationPrepositionalRu(locationId);
        String hist = rerollNotes != null ? rerollNotes : "";
        boolean success = successes >= need;
        if (rule.hasBranchedAfterFirstRoll()) {
            ContactCardSection sec = success ? rule.getSectionAfterFirstPass() : rule.getSectionAfterFirstFailure();
            String branchRu = success ? "секция 2 (после успеха первой проверки)" : "секция 3 (после провала первой проверки)";
            String firstLine =
                    " Первая проверка: " + formatSkillNameRu(skillDisplay) + ", броски=" + rolls + ", успехов=" + successes
                            + ", нужно " + need + hist + " -> " + branchRu + "." + cardTextRu;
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
            String msg = stem + " (провал) " + locPrep + " (" + formatSkillNameRu(skillDisplay)
                    + ", броски=" + rolls + ", успехов=" + successes + ", нужно " + need + ")." + hist
                    + cardTextRu + preNotes + failureNotes + contactNote
                    + investigatorCluesFootnote(agent);
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.appendLog(msg);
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
        String msg = stem + " (успех) " + locPrep + " (" + formatSkillNameRu(skillDisplay)
                + ", броски=" + rolls + ", успехов=" + successes + ")." + hist
                + cardTextRu + preNotes + successNotes + contactNote
                + investigatorCluesFootnote(agent);
        state.setLastPrompt(msg);
        state.setLastOutcome(msg);
        state.appendLog(msg);
        return !needsSkillChoice;
    }

    /**
     * Вторая или третья секция карты контакта (после первой проверки): своя preRoll, при необходимости вторая проверка.
     */
    private boolean resumePendingBranchedSecondSection(GamePlayer agent) {
        PendingBranchedSecondSection pending = pendingBranchedSecondSection;
        pendingBranchedSecondSection = null;
        if (pending == null || agent == null) {
            return true;
        }
        return resolveContactCardSecondSection(
                agent,
                pending.locationId(),
                pending.found(),
                pending.contactNote(),
                pending.sec(),
                pending.rule(),
                pending.logDeckOverride(),
                pending.logContactOverride(),
                pending.resolutionKind(),
                pending.stem(),
                pending.preNotes(),
                pending.branchKeyForLog());
    }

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
            pendingBranchedSecondSection = new PendingBranchedSecondSection(
                    agent.getId(), locationId, found, contactNote, sec, rule,
                    logDeckOverride, logContactOverride, resolutionKind, stem, preNotes, branchKeyForLog);
            return false;
        }
        String combinedPre = preNotes + pre2;
        String locPrep = formatLocationPrepositionalRu(locationId);
        String branchRu = localizeContactBranchKeyRu(branchKeyForLog);
        String secTextRu = resolveContactCardSectionTextRu(sec);
        if (sec.isSkipSkillCheck()) {
            StringBuilder secNotes = new StringBuilder();
            boolean needsSkillChoice = applyContactResolutionEffects(
                    agent, found, sec.getOnSuccessEffects(), SearchContactEffectPhase.RESOLUTION_SUCCESS, secNotes);
            logSearchContactResolution(locationId, rule, "onSuccess", sec.getOnSuccessEffects(), agent);
            String msg = stem + " (" + branchRu + ") без второй проверки " + locPrep + "." + secTextRu + combinedPre + secNotes
                    + contactNote
                    + searchContactResolutionSuffix(
                            agent, rule, "onSuccess", sec.getOnSuccessEffects(), logDeckOverride, logContactOverride, resolutionKind);
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.appendLog(msg);
            return !needsSkillChoice;
        }
        String skillKey = normalizeContactSkillKey(
                sec.getSkill() == null || sec.getSkill().isBlank() ? "observation" : sec.getSkill());
        int diceBonus = sec.getDiceBonus();
        String skillDisplayKey = formatSearchContactSkillDisplay(skillKey, diceBonus);
        String skillDisplay = formatSkillNameRu(skillDisplayKey);
        int dicePool = Math.max(1, resolveSkillDiceFor(agent, skillKey) + diceBonus);
        SkillCheckService.SkillCheckResult check = rollSkillCheckForAgent(agent, skillKey, dicePool);
        List<Integer> rolls = check.rolls() != null ? new ArrayList<>(check.rolls()) : new ArrayList<>();
        int successes2 = countSuccessesForAgentRolls(agent, rolls);
        int need2 = Math.max(1, sec.getSuccessesRequired());
        boolean success2 = successes2 >= need2;
        if (!success2 && canOfferDieReroll(agent, rolls)) {
            pendingContactSkillReroll = new PendingContactSkillReroll(
                    agent.getId(),
                    locationId,
                    found,
                    contactNote,
                    sec,
                    rule,
                    logDeckOverride,
                    logContactOverride,
                    resolutionKind,
                    stem,
                    combinedPre,
                    branchKeyForLog,
                    ContactCheckStage.SECOND_CHECK,
                    skillKey,
                    diceBonus,
                    dicePool,
                    skillDisplay,
                    need2,
                    secTextRu,
                    rolls);
            String prompt = buildContactSkillRerollPromptRu(agent, pendingContactSkillReroll, successes2);
            state.setLastPrompt(prompt);
            state.setLastOutcome(prompt);
            state.appendLog(stem + " (" + branchRu + ", " + formatLocationPrepositionalRu(locationId) + "): проверка "
                    + skillDisplay + ", броски " + rolls + ", успехов " + successes2
                    + " (нужно " + need2 + ") — можно перебросить кубик за улику или фокус.");
            return false;
        }
        return resolveContactSecondCheckOutcome(
                agent,
                locationId,
                found,
                contactNote,
                sec,
                rule,
                logDeckOverride,
                logContactOverride,
                resolutionKind,
                stem,
                combinedPre,
                branchKeyForLog,
                skillDisplay,
                rolls,
                successes2,
                need2,
                secTextRu,
                "");
    }

    private boolean resolveContactSecondCheckOutcome(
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
            String combinedPre,
            String branchKeyForLog,
            String skillDisplay,
            List<Integer> rolls,
            int successes2,
            int need2,
            String secTextRu,
            String rerollNotes) {
        String locPrep = formatLocationPrepositionalRu(locationId);
        String branchRu = localizeContactBranchKeyRu(branchKeyForLog);
        String hist = rerollNotes != null ? rerollNotes : "";
        boolean success2 = successes2 >= need2;
        if (!success2) {
            StringBuilder failureNotes = new StringBuilder();
            boolean needsChoice = applyContactResolutionEffects(
                    agent,
                    found,
                    sec.getOnFailureEffects(),
                    SearchContactEffectPhase.RESOLUTION_FAILURE,
                    failureNotes);
            logSearchContactResolution(locationId, rule, "onFailure", sec.getOnFailureEffects(), agent);
            String msg = stem + " (" + branchRu + ") - провал второй проверки " + locPrep + " (" + skillDisplay
                    + ", броски=" + rolls + ", успехов=" + successes2 + ", нужно " + need2 + ")." + hist
                    + secTextRu + combinedPre + failureNotes + contactNote
                    + searchContactResolutionSuffix(
                            agent, rule, "onFailure", sec.getOnFailureEffects(), logDeckOverride, logContactOverride, resolutionKind);
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.appendLog(msg);
            return !needsChoice;
        }
        StringBuilder secSuccessNotes = new StringBuilder();
        boolean needsSkillChoice = applyContactResolutionEffects(
                agent, found, sec.getOnSuccessEffects(), SearchContactEffectPhase.RESOLUTION_SUCCESS, secSuccessNotes);
        logSearchContactResolution(locationId, rule, "onSuccess", sec.getOnSuccessEffects(), agent);
        String msg = stem + " (" + branchRu + ") - успех второй проверки " + locPrep + " (" + skillDisplay
                + ", броски=" + rolls + ", успехов=" + successes2 + ")." + hist
                + secTextRu + combinedPre + secSuccessNotes + contactNote
                + searchContactResolutionSuffix(
                        agent, rule, "onSuccess", sec.getOnSuccessEffects(), logDeckOverride, logContactOverride, resolutionKind);
        state.setLastPrompt(msg);
        state.setLastOutcome(msg);
        state.appendLog(msg);
        return !needsSkillChoice;
    }

    private EhDecision buildContactSkillRerollDecision(GamePlayer agent) {
        PendingContactSkillReroll reroll = pendingContactSkillReroll;
        int currentSuccesses = countSuccessesForAgentRolls(agent, reroll.currentRolls);
        List<String> opts = new ArrayList<>();
        List<Map<String, Object>> labels = new ArrayList<>();
        appendDieRerollOptionsRu(
                agent,
                reroll.currentRolls,
                currentSuccesses,
                reroll.successesRequired,
                CONTACT_REROLL_CLUE_PREFIX,
                CONTACT_REROLL_FOCUS_PREFIX,
                CONTACT_REROLL_ACCEPT_FAIL,
                "Принять результат проверки (не перебрасывать, продолжить)",
                opts,
                labels);
        Map<String, Object> ctx = new HashMap<>();
        ctx.put("phase", "contact_skill_reroll");
        ctx.put("optionLabels", labels);
        ctx.put("skillKey", reroll.skillKey);
        ctx.put("skillDisplayRu", reroll.skillDisplayRu);
        ctx.put("currentRolls", List.copyOf(reroll.currentRolls));
        ctx.put("successes", currentSuccesses);
        ctx.put("successesRequired", reroll.successesRequired);
        ctx.put("cluesInHand", agent.getClues() != null ? agent.getClues().size() : 0);
        ctx.put("focusTokens", agent.getFocusTokens());
        ctx.put("currentLocation", agent.getLocation());
        putInvestigatorConsoleSnapshot(agent, ctx);
        Interraction interraction = new Interraction(
                "interaction.contact.skillReroll.title",
                "interaction.contact.skillReroll.choose",
                opts,
                ctx);
        state.setActiveAgentId(agent.getId());
        state.setLastPrompt(buildContactSkillRerollPromptRu(agent, reroll, currentSuccesses));
        return EhDecision.waitForInput(agent.getId(), interraction, NEXT_CYCLE_DELAY_MS);
    }

    private String buildContactSkillRerollPromptRu(GamePlayer agent, PendingContactSkillReroll reroll, int currentSuccesses) {
        int cluesCount = agent.getClues() != null ? agent.getClues().size() : 0;
        int focusCount = agent.getFocusTokens();
        String locPrep = formatLocationPrepositionalRu(reroll.locationId);
        String branchRu = reroll.stage == ContactCheckStage.SECOND_CHECK
                ? " (" + localizeContactBranchKeyRu(reroll.branchKeyForLog) + ")"
                : "";
        String hist = reroll.rerollHistoryNotes.length() > 0 ? reroll.rerollHistoryNotes.toString() : "";
        return reroll.stem + branchRu + " " + locPrep + ": проверка (" + reroll.skillDisplayRu
                + ") — броски " + reroll.currentRolls + ", успехов " + currentSuccesses
                + " (нужно " + reroll.successesRequired + ")." + hist
                + " Улик в руке: " + cluesCount + ", фокус: " + focusCount
                + ". Выберите кубик для переброса за улику/фокус или примите провал.";
    }

    private void resolvePendingContactSkillRerollTimeout(GamePlayer agent) {
        if (pendingContactSkillReroll == null) {
            return;
        }
        finishResolvedContactSkillCheckAfterReroll(agent, CONTACT_REROLL_ACCEPT_FAIL, true);
    }

    private void handleContactSkillRerollChoice(GamePlayer agent, String choice) {
        String trimmed = choice != null ? choice.trim() : "";
        String upper = trimmed.toUpperCase(Locale.ROOT);
        if (CONTACT_REROLL_ACCEPT_FAIL.equals(upper) || CANCEL.equalsIgnoreCase(trimmed)
                || "ACCEPT".equals(upper) || "CONTINUE".equals(upper) || "DECLINE".equals(upper)) {
            finishResolvedContactSkillCheckAfterReroll(agent, CONTACT_REROLL_ACCEPT_FAIL, false);
            return;
        }
        if (parseDieRerollIndex(trimmed, CONTACT_REROLL_CLUE_PREFIX) != null
                || parseDieRerollIndex(trimmed, CONTACT_REROLL_FOCUS_PREFIX) != null) {
            finishResolvedContactSkillCheckAfterReroll(agent, trimmed, false);
            return;
        }
        state.setLastPrompt("Неверный выбор переброса. Выберите кубик для переброса или CONTACT_REROLL_ACCEPT_FAIL.");
        state.setLastSelectedAction("INVALID");
    }

    private void finishResolvedContactSkillCheckAfterReroll(GamePlayer agent, String choice, boolean timedOut) {
        PendingContactSkillReroll reroll = pendingContactSkillReroll;
        if (reroll == null) {
            return;
        }
        String trimmed = choice != null ? choice.trim() : "";
        Integer clueIdx = !timedOut ? parseDieRerollIndex(trimmed, CONTACT_REROLL_CLUE_PREFIX) : null;
        Integer focusIdx = !timedOut ? parseDieRerollIndex(trimmed, CONTACT_REROLL_FOCUS_PREFIX) : null;
        boolean didReroll = false;
        if (clueIdx != null && clueIdx >= 0 && clueIdx < reroll.currentRolls.size()
                && agent.getClues() != null && !agent.getClues().isEmpty()) {
            String spentClue = agent.getClues().remove(agent.getClues().size() - 1);
            returnClueCardToDepo(spentClue);
            int oldVal = reroll.currentRolls.get(clueIdx);
            int newVal = rollSingleDieForAgent(agent, reroll.skillKey);
            reroll.currentRolls.set(clueIdx, newVal);
            reroll.rerollsPerformed++;
            String note = " Переброс кубика #" + (clueIdx + 1) + " за улику (" + spentClue + "): " + oldVal + " -> " + newVal + ".";
            reroll.rerollHistoryNotes.append(note);
            state.appendLog("Переброс в контакте (" + reroll.skillDisplayRu + "):" + note);
            didReroll = true;
        } else if (focusIdx != null && focusIdx >= 0 && focusIdx < reroll.currentRolls.size()
                && agent.getFocusTokens() > 0) {
            agent.addFocusTokens(-1);
            int oldVal = reroll.currentRolls.get(focusIdx);
            int newVal = rollSingleDieForAgent(agent, reroll.skillKey);
            reroll.currentRolls.set(focusIdx, newVal);
            reroll.rerollsPerformed++;
            String note = " Переброс кубика #" + (focusIdx + 1) + " за фокус: " + oldVal + " -> " + newVal + ".";
            reroll.rerollHistoryNotes.append(note);
            state.appendLog("Переброс в контакте (" + reroll.skillDisplayRu + "):" + note);
            didReroll = true;
        }

        int currentSuccesses = countSuccessesForAgentRolls(agent, reroll.currentRolls);
        if (didReroll && currentSuccesses < reroll.successesRequired && canOfferDieReroll(agent, reroll.currentRolls)) {
            String prompt = buildContactSkillRerollPromptRu(agent, reroll, currentSuccesses);
            state.setLastPrompt(prompt);
            state.setLastOutcome(prompt);
            state.setLastSelectedAction(trimmed);
            return;
        }

        pendingContactSkillReroll = null;
        state.setLastSelectedAction(timedOut ? "TIMEOUT" : trimmed);
        String hist = reroll.rerollHistoryNotes.length() > 0 ? reroll.rerollHistoryNotes.toString() : "";
        boolean resolved;
        if (reroll.stage == ContactCheckStage.FIRST_CHECK) {
            String skillDisplayKey = formatSearchContactSkillDisplay(reroll.skillKey, reroll.diceBonus);
            resolved = resolveContactFirstCheckOutcome(
                    agent,
                    reroll.locationId,
                    reroll.found,
                    reroll.contactNote,
                    reroll.rule,
                    reroll.logDeckOverride,
                    reroll.logContactOverride,
                    reroll.resolutionKind,
                    reroll.stem,
                    reroll.preNotes,
                    skillDisplayKey,
                    reroll.currentRolls,
                    currentSuccesses,
                    reroll.successesRequired,
                    reroll.cardTextRu,
                    hist);
        } else {
            resolved = resolveContactSecondCheckOutcome(
                    agent,
                    reroll.locationId,
                    reroll.found,
                    reroll.contactNote,
                    reroll.sec,
                    reroll.rule,
                    reroll.logDeckOverride,
                    reroll.logContactOverride,
                    reroll.resolutionKind,
                    reroll.stem,
                    reroll.preNotes,
                    reroll.branchKeyForLog,
                    reroll.skillDisplayRu,
                    reroll.currentRolls,
                    currentSuccesses,
                    reroll.successesRequired,
                    reroll.cardTextRu,
                    hist);
        }
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }
        if ("rumor_another".equals(reroll.resolutionKind) && !hasPendingContactChoiceFor(agent)) {
            if (pendingRumorMythosProcess != null
                    && reroll.rule != null
                    && pendingRumorMythosProcess.getMythosCardId().equals(state.getLastLocationContactId())) {
                pendingRumorMythosProcess = null;
            }
            pendingRumorProcess = null;
            pendingRumorLog = null;
        }
        if (resolved && !hasPendingContactChoiceFor(agent)) {
            advanceEncounterQueue();
        }
    }

    private static String localizeContactBranchKeyRu(String branchKeyForLog) {
        if (branchKeyForLog == null || branchKeyForLog.isBlank()) {
            return "ветка контакта";
        }
        return switch (branchKeyForLog.trim().toLowerCase(Locale.ROOT)) {
            case "pass" -> "успех первой проверки";
            case "fail" -> "провал первой проверки";
            default -> branchKeyForLog.trim();
        };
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

    private String buildSearchOfferAcceptLabelRu(String offerRaw) {
        if (offerRaw == null || offerRaw.isBlank()) {
            return "Принять предложение контакта";
        }
        Optional<SearchContactOptionalOfferParser.ParsedSpendClueOffer> spendClue =
                SearchContactOptionalOfferParser.parseSpendClue(offerRaw);
        if (spendClue.isPresent()) {
            return SearchContactOptionalOfferParser.spendClueOfferSummaryRu(spendClue.get());
        }
        Optional<SearchContactOptionalOfferParser.ParsedSpendSpellOffer> spendSpell =
                SearchContactOptionalOfferParser.parseSpendSpell(offerRaw);
        if (spendSpell.isPresent()) {
            return SearchContactOptionalOfferParser.spendSpellOfferSummaryRu(spendSpell.get());
        }
        Optional<SearchContactOptionalOfferParser.ParsedImproveSkillOffer> improveSkill =
                SearchContactOptionalOfferParser.parseImproveSkill(offerRaw);
        if (improveSkill.isPresent()) {
            return SearchContactOptionalOfferParser.improveSkillOfferSummaryRu(improveSkill.get());
        }
        Optional<SearchContactOptionalOfferParser.ParsedTakeConditionOffer> takeCondition =
                SearchContactOptionalOfferParser.parseTakeCondition(offerRaw);
        if (takeCondition.isPresent()) {
            return SearchContactOptionalOfferParser.takeConditionOfferSummaryRu(takeCondition.get());
        }
        Optional<SearchContactOptionalOfferParser.ParsedAcquireOffer> acquire =
                SearchContactOptionalOfferParser.parseAcquire(offerRaw);
        if (acquire.isPresent()) {
            String summary = optionalAcquireSummaryRu(acquire.get()).trim();
            return summary.isBlank() ? "Получить награду по контакту" : ("Согласиться:" + summary);
        }
        return "Принять предложение контакта";
    }

    private String optionalAcquireSummaryRu(SearchContactOptionalOfferParser.ParsedAcquireOffer offer) {
        StringBuilder s = new StringBuilder();
        for (SearchContactOptionalOfferParser.AcquireStep step : offer.steps()) {
            switch (step) {
                case SearchContactOptionalOfferParser.ConditionGrant cg ->
                        s.append(" [состояние: ").append(resolveConditionDisplayNameRu(cg.conditionId())).append("]");
                case SearchContactOptionalOfferParser.ArtifactById ai ->
                        s.append(" [артефакт: ").append(resolveArtifactDisplayNameRu(ai.artifactId())).append("]");
                case SearchContactOptionalOfferParser.ArtifactByName an -> {
                    String artName = "ttka_halot".equalsIgnoreCase(an.artifactName()) ? "Т'тка Халот" : an.artifactName();
                    s.append(" [артефакт: ").append(artName).append("]");
                }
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
                if (clueId != null && !clueId.isBlank() && agent.getClues() != null) {
                    agent.getClues().add(clueId.trim());
                    notes.append(" Улика получена в руку (жетон с поля): ").append(clueId.trim())
                            .append(" (всего улик: ").append(agent.getClues().size()).append(").");
                    onInvestigatorGainedClueForMystery(agent, notes);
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
        SkillCheckService.SkillCheckResult check = rollSkillCheckForAgent(agent, skillKey, dicePool);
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
            // Check artifact availability BEFORE consuming the investigator's clue so an empty deck never wastes clues.
            for (ContactEffect e : offer.payEffects()) {
                if (e != null && "gain_artifact".equalsIgnoreCase(e.getType())
                        && !hasObtainableArtifactForAgent(agent, e.getClueId())) {
                    state.setLastPrompt("Нет доступных артефактов для получения - улика не потрачена."
                            + investigatorCluesFootnote(agent));
                    return;
                }
            }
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
            String msg = "Вы потратили улику по контакту." + notes + investigatorCluesFootnote(agent);
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.appendLog(msg);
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
                String msg = "Вы отказались от дополнительного эффекта контакта." + extra;
                state.setLastPrompt(msg);
                state.setLastOutcome(msg);
                state.appendLog(msg);
            } else {
                String msg = "Вы отказались потратить улику; контакт завершён без дополнительного эффекта.";
                state.setLastPrompt(msg);
                state.setLastOutcome(msg);
                state.appendLog(msg);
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
            notes.append(" Артефакт ").append(resolveArtifactDisplayNameRu(id)).append(" уже у сыщика.");
            return;
        }
        Artifact taken = depo != null ? depo.acquireArtifactMatching(a -> a != null && id.equals(a.getId())) : null;
        if (depo != null && taken == null) {
            logger.info("Artifact {} already taken from the deck; grant refused", id);
            notes.append(" Артефакт ").append(resolveArtifactDisplayNameRu(id)).append(" уже взят кем-то другим.");
            return;
        }
        agent.getAssets().add(id);
        if (agent.getArtifacts() != null && !agent.getArtifacts().contains(id)) {
            agent.getArtifacts().add(id);
        }
        notes.append(" Получен артефакт: ").append(resolveArtifactDisplayNameRu(id)).append(".");
    }

    private void grantArtifactAlreadyTakenFromDepo(GamePlayer agent, Artifact alreadyTaken, StringBuilder notes) {
        if (agent == null || agent.getAssets() == null || alreadyTaken == null || alreadyTaken.getId() == null || alreadyTaken.getId().isBlank()) {
            return;
        }
        String id = alreadyTaken.getId().trim();
        if (agent.getAssets().contains(id) || (agent.getArtifacts() != null && agent.getArtifacts().contains(id))) {
            if (depo != null) {
                depo.returnArtifact(alreadyTaken);
            }
            notes.append(" Артефакт ").append(resolveArtifactDisplayNameRu(id)).append(" уже у сыщика.");
            return;
        }
        agent.getAssets().add(id);
        if (agent.getArtifacts() != null && !agent.getArtifacts().contains(id)) {
            agent.getArtifacts().add(id);
        }
        notes.append(" Получен артефакт: ").append(resolveArtifactDisplayNameRu(id)).append(".");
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
        if (state.isInvestigatorDevoured(agent.getId()) && agent.isDefeated()) {
            notes.append(" Сыщик уже сожран.");
            return;
        }
        InvestigatorLifecycleService.devourInvestigator(
                agent,
                state,
                agents,
                locationService,
                depo,
                assetService,
                spellService,
                clueService,
                this::returnConditionCardToDepo,
                notes);
        checkAllInvestigatorsDefeated();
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
                grantArtifactAlreadyTakenFromDepo(agent, art, notes);
                return;
            }
        }
        grantRandomArtifactFromPool(agent, "", notes);
    }

    private boolean hasObtainableArtifactForAgent(GamePlayer agent, String artifactIdOrFilter) {
        if (agent == null || artifactService == null) {
            return false;
        }
        List<String> held = agent.getAssets() != null ? agent.getAssets() : List.of();
        String raw = artifactIdOrFilter != null ? artifactIdOrFilter.trim() : "";
        if (isKnownArtifactId(raw)) {
            if (held.contains(raw)) {
                return false;
            }
            return depo == null || depo.hasArtifactId(raw);
        }
        List<Artifact> source = depo != null ? depo.peekArtifacts() : artifactService.getArtifacts();
        return source.stream()
                .filter(a -> a != null && a.getId() != null && !a.getId().isBlank())
                .filter(a -> !held.contains(a.getId().trim()))
                .anyMatch(a -> matchesArtifactClassification(a, raw));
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
                grantArtifactAlreadyTakenFromDepo(agent, fromDepo, notes);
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
                logger.info(
                        "Location contact rule resolved: deck={} card={} branch={} {}={}",
                        deck,
                        cid,
                        branch,
                        propertyOutcomeKey,
                        formatContactEffectsForPropertyLine(applied != null ? applied : List.of()));
            }
        } else {
            String terrain = normalizeContactSpace(rule.getRequiredSpace());
            String terrainKey = terrain.isEmpty() ? "any" : terrain;
            sb.append(" [местность=").append(terrainKey);
            if (propertyOutcomeKey != null) {
                logger.info(
                        "Search contact rule resolved: deck={} card={} terrain={} {}={}",
                        deck,
                        cid,
                        terrainKey,
                        propertyOutcomeKey,
                        formatContactEffectsForPropertyLine(applied != null ? applied : List.of()));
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
        int base;
        if (agent.isSkillBaseSheetSynced()) {
            base = effectiveSkillDice(agent, skill);
        } else {
            base = resolveTemplateSkillDice(agent, skill) + runtimeBonusDice(agent, skill);
        }
        // Passive Ally / Artifact bonuses (max 1 per skill)
        if (cardEffectService != null) {
            boolean inOtherWorld = state != null && "another".equalsIgnoreCase(state.getLastLocationContactDeckKey());
            base += cardEffectService.passiveSkillBonus(agent, skill, inOtherWorld);
        }
        // AbilityRuntime modify_skill_pool contribution for this investigator
        if (abilityRuntime != null && skill != null && !skill.isBlank()) {
            try {
                com.eldritch.ability.check.CheckContext checkCtx =
                        new com.eldritch.ability.check.CheckContext(
                                resolveInvestigatorKey(agent),
                                skill.trim().toLowerCase(Locale.ROOT),
                                agent.getConditionIds() != null ? agent.getConditionIds() : List.of());
                com.eldritch.ability.runtime.ResolutionContext resCtx = abilityRuntime.publish(
                        com.eldritch.ability.event.SimpleDomainEvent.builder(com.eldritch.ability.event.EventTypes.CHECK_STARTED)
                                .attr("investigatorId", resolveInvestigatorKey(agent))
                                .attr("checkType", skill.trim().toLowerCase(Locale.ROOT))
                                .build(),
                        checkCtx);
                Object poolDelta = resCtx.attributes().get("skill_pool." + skill.trim().toLowerCase(Locale.ROOT));
                if (poolDelta instanceof Number n) {
                    base += n.intValue();
                }
            } catch (RuntimeException e) {
                logger.debug("ability runtime skill_pool lookup skipped: {}", e.toString());
            }
        }
        return Math.max(1, base);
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
                                && (hasGateAtLocation(agent.getLocation())
                                        || MythosRumorResolver.isContactAnother(pendingRumorMythosProcess.getContactSpec())))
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
                && (hasGateAtLocation(agent.getLocation())
                        || MythosRumorResolver.isContactAnother(pendingRumorMythosProcess.getContactSpec()))) {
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
        StringBuilder s = new StringBuilder("задержаться -> ");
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
        return "нет доступного эффекта";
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
            return "выбранный монстр в любой локации -" + Math.max(1, e.amountOr(3)) + " здоровья";
        }
        if ("discard_chosen_monster".equalsIgnoreCase(e.getType())) {
            return "сбросить выбранного монстра в любой локации";
        }
        if ("discard_chosen_gate".equalsIgnoreCase(e.getType())) {
            return "сбросить 1 врата на свой выбор";
        }
        if ("damage_monsters_in_chosen_location".equalsIgnoreCase(e.getType())) {
            return "каждый монстр в выбранной локации -" + Math.max(1, e.amountOr(2)) + " здоровья";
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
        notes.append(" Сброшено безумие: ").append(resolveConditionDisplayNameRu(conditionId.trim())).append(".");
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
        notes.append(" Сброшено состояние: ").append(resolveConditionDisplayNameRu(id)).append(".");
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
        return "поз." + pos + " (" + MysteryRuleEvaluator.omenSymbolRu(sym) + ")";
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
        String prevOutcome = state.getLastOutcome();
        if (prevOutcome == null || prevOutcome.isBlank() || prevOutcome.startsWith("interaction.")) {
            prevOutcome = null;
        }
        List<Integer> indices = listOmenTrackChoiceIndices(pendingOmenTrackChoice.filterRaw());
        if (!indices.isEmpty()) {
            StringBuilder notes = new StringBuilder();
            applyOmenTrackPosition(indices.get(0), notes);
            String msg = "Круг знамений обновлён (таймаут: " + formatOmenTrackOptionLabel(indices.get(0)) + ")." + notes;
            state.setLastPrompt(msg);
            state.setLastOutcome((prevOutcome != null && !prevOutcome.isBlank() && !prevOutcome.startsWith("interaction."))
                    ? (prevOutcome + " " + msg)
                    : msg);
            state.appendLog(msg);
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
        // Azathoth front sheet (azathoth1.png): landing on green division raises Doom +1 per Elder token on green space!
        if (!state.isAncientOneAwakened() && isAzathoth() && trackIndex == 0) {
            int elderOnGreen = state.getElderTokensOnGreenOmenSpace();
            if (elderOnGreen > 0) {
                increaseDoomByRule(elderOnGreen, DoomIncreaseSource.OTHER, notes);
            }
        }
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
        notes.append(" Улучшен навык ").append(formatSkillNameRu(sk)).append(" (+").append(add).append(" куб.).");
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
                        state.addClueTokensOnMystery(1);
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
                                && agent.getClues() != null) {
                            agent.getClues().add(bid.trim());
                            notes.append(" Улика получена в руку: ").append(bid.trim())
                                    .append(" (всего улик: ").append(agent.getClues().size()).append(").");
                            onInvestigatorGainedClueForMystery(agent, notes);
                        }
                    }
                }
                case "damage_health", "lose_health" -> applyHealthDelta(agent, -e.amountOr(1), notes);
                case "damage_sanity", "lose_sanity" -> applySanityDelta(agent, -e.amountOr(1), notes);
                case "heal_health", "restore_health" -> applyHealthDelta(agent, e.amountOr(1), notes);
                case "heal_sanity", "restore_sanity" -> applySanityDelta(agent, e.amountOr(1), notes);
                case "add_investigator_clue" -> {
                    applyGrantInvestigatorClue(agent, e.getClueId(), notes);
                }
                case "close_gate" -> {
                    if (pendingRumorMythosProcess != null
                            && MythosRumorResolver.isContactAnother(pendingRumorMythosProcess.getContactSpec())) {
                        EhState.ActiveMythosProcess rumor = pendingRumorMythosProcess;
                        String rumorTitle = describeMythosProcessTitleOnlyRu(rumor.getMythosCardId());
                        String rumorId = rumor.getMythosCardId();
                        solveActiveMythosProcess(rumor, null);
                        pendingRumorMythosProcess = null;
                        pendingRumorProcess = null;
                        pendingRumorLog = null;
                        notes.append(" Вместо закрытия врат прекращён слух «").append(rumorTitle)
                                .append("» (").append(rumorId).append(").");
                    } else if (closeGateAtBoardLocation(agent.getLocation())) {
                        state.setDoom(Math.max(0, state.getDoom() - 1));
                        onGateClosedForMystery(agent, agent.getLocation());
                        notes.append(" Врата закрыты (безысходность -1).");
                        if (pendingRumorMythosProcess != null) {
                            solveActiveMythosProcess(pendingRumorMythosProcess, null);
                            pendingRumorMythosProcess = null;
                            notes.append(" Слух снят.");
                        }
                    } else {
                        notes.append(describeCannotCloseGateReasonRu(agent.getLocation()));
                    }
                }
                case "clue_or_close_gate" -> {
                    if (pendingRumorMythosProcess != null
                            && MythosRumorResolver.isContactAnother(pendingRumorMythosProcess.getContactSpec())) {
                        EhState.ActiveMythosProcess rumor = pendingRumorMythosProcess;
                        String rumorTitle = describeMythosProcessTitleOnlyRu(rumor.getMythosCardId());
                        String rumorId = rumor.getMythosCardId();
                        solveActiveMythosProcess(rumor, null);
                        pendingRumorMythosProcess = null;
                        pendingRumorProcess = null;
                        pendingRumorLog = null;
                        notes.append(" Вместо закрытия врат прекращён слух «").append(rumorTitle)
                                .append("» (").append(rumorId).append(").");
                    } else if (hasGateAtLocation(agent.getLocation())) {
                        if (closeGateAtBoardLocation(agent.getLocation())) {
                            state.setDoom(Math.max(0, state.getDoom() - 1));
                            onGateClosedForMystery(agent, agent.getLocation());
                            notes.append(" Врата закрыты (безысходность -1).");
                            if (pendingRumorMythosProcess != null) {
                                solveActiveMythosProcess(pendingRumorMythosProcess, null);
                                pendingRumorMythosProcess = null;
                                notes.append(" Слух снят.");
                            }
                        } else {
                            notes.append(describeCannotCloseGateReasonRu(agent.getLocation()));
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
                case "gain_random_hallucination", "gain_random_hallucinations" -> pickRandomConditionByKey(agent, "hallucinations", notes);
                case "gain_random_internal_injury" -> pickRandomConditionByKey(agent, "internal_injury", notes);
                case "gain_random_back_injury" -> pickRandomConditionByKey(agent, "back_injury", notes);
                case "gain_random_leg_injury" -> pickRandomConditionByKey(agent, "leg_injury", notes);
                case "gain_random_injury" -> pickRandomConditionByKey(agent, "injury", notes);
                case "gain_random_bless" -> pickRandomConditionByKey(agent, "bless", notes);
                case "gain_random_paranoia" -> pickRandomConditionByKey(agent, "paranoia", notes);
                case "gain_random_debt" -> pickRandomConditionByKey(agent, "debt", notes);
                case "gain_random_madness" -> pickRandomConditionByKey(agent, "madness", notes);
                case "gain_random_cursed" -> pickRandomConditionByKey(agent, "cursed", notes);
                case "gain_random_detained" -> pickRandomConditionByKey(agent, "detained", notes);
                case "gain_random_condition" -> pickRandomConditionByKey(agent, e.getClueId() != null ? e.getClueId() : "madness", notes);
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
                    increaseDoomByRule(add, DoomIncreaseSource.OTHER, notes);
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
                        onInvestigatorEnteredLocation(agent, n, notes);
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
                notes.append(" Актив из резерва: ").append(resolveAssetDisplayNameRu(trimmed)).append(".");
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
        notes.append(" Актив из колоды: ").append(resolveAssetDisplayNameRu(pick.getId())).append(".");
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
        notes.append(" Верхнее заклинание из колоды: ").append(resolveSpellDisplayNameRu(id)).append(".");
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
        notes.append(" Заклинание: ").append(resolveSpellDisplayNameRu(pickId)).append(".");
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
            notes.append(" Состояние: ").append(resolveConditionDisplayNameRu(id)).append(".");
        } else {
            notes.append(" Состояние ").append(resolveConditionDisplayNameRu(id)).append(" уже есть у сыщика.");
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
                hand.add(tid);
                notes.append(" Улика в руке следователя: ").append(tid)
                        .append(" (всего улик: ").append(hand.size()).append(")");
                if (randomPick) {
                    notes.append(" (случайная из банка улик).");
                } else {
                    notes.append(".");
                }
                onInvestigatorGainedClueForMystery(agent, notes);
            }
        } else if (randomPick) {
            notes.append(" Банк улик пуст - улика не получена.");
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

    private void applyHealthDelta(GamePlayer agent, int delta) {
        applyHealthDelta(agent, delta, null);
    }

    private void applyHealthDelta(GamePlayer agent, int delta, StringBuilder notes) {
        if (agent == null || agent.isEliminated()) {
            return;
        }
        int max = Math.max(1, agent.getMaxHealth());
        int before = agent.getCurrentHealth();
        int next = Math.min(max, Math.max(0, before + delta));
        agent.setCurrentHealth(next);
        if (next != before) {
            String who = formatInvestigatorActorName(agent);
            String deltaNote = " [Здоровье " + who + ": " + before + " -> " + next + "/" + max + "]";
            if (notes != null) {
                notes.append(deltaNote);
            }
            pendingEventNotes.add("Здоровье " + who + ": " + before + " -> " + next + "/" + max);
        }
        if (next <= 0 && !agent.isDefeated()) {
            StringBuilder localNotes = notes != null ? notes : new StringBuilder();
            int noteStart = localNotes.length();
            InvestigatorLifecycleService.defeatInvestigator(
                    agent,
                    "health",
                    state,
                    agents,
                    locationService,
                    this::returnConditionCardToDepo,
                    localNotes);
            String defeatText = localNotes.substring(noteStart).trim();
            if (!defeatText.isEmpty()) {
                pendingEventNotes.add(defeatText);
                state.setLastOutcome(defeatText);
            }
            if (!state.isAncientOneAwakened() && state.getStatus() == EhStatus.ONGOING && state.getDoom() >= state.getMaxDoom()) {
                awakenAncientOne(defeatText.isEmpty() ? null : defeatText);
            }
            checkAllInvestigatorsDefeated();
        }
    }

    private void applySanityDelta(GamePlayer agent, int delta) {
        applySanityDelta(agent, delta, null);
    }

    private void applySanityDelta(GamePlayer agent, int delta, StringBuilder notes) {
        if (agent == null || agent.isEliminated()) {
            return;
        }
        int max = Math.max(1, agent.getMaxSanity());
        int before = agent.getCurrentSanity();
        int next = Math.min(max, Math.max(0, before + delta));
        agent.setCurrentSanity(next);
        if (next != before) {
            String who = formatInvestigatorActorName(agent);
            String deltaNote = " [Рассудок " + who + ": " + before + " -> " + next + "/" + max + "]";
            if (notes != null) {
                notes.append(deltaNote);
            }
            pendingEventNotes.add("Рассудок " + who + ": " + before + " -> " + next + "/" + max);
        }
        if (next <= 0 && !agent.isDefeated()) {
            StringBuilder localNotes = notes != null ? notes : new StringBuilder();
            int noteStart = localNotes.length();
            InvestigatorLifecycleService.defeatInvestigator(
                    agent,
                    "sanity",
                    state,
                    agents,
                    locationService,
                    this::returnConditionCardToDepo,
                    localNotes);
            String defeatText = localNotes.substring(noteStart).trim();
            if (!defeatText.isEmpty()) {
                pendingEventNotes.add(defeatText);
                state.setLastOutcome(defeatText);
            }
            if (!state.isAncientOneAwakened() && state.getStatus() == EhStatus.ONGOING && state.getDoom() >= state.getMaxDoom()) {
                awakenAncientOne(defeatText.isEmpty() ? null : defeatText);
            }
            checkAllInvestigatorsDefeated();
        }
    }

    private void returnConditionCardToDepo(String conditionId) {
        if (conditionId == null || conditionId.isBlank() || depo == null || conditionService == null) {
            return;
        }
        Condition cond = conditionService.findById(conditionId);
        if (cond != null) {
            depo.returnCondition(cond);
        }
    }

    /**
     * Per {@code Spec/0_EH_rules.txt} L999, L1462-1469, L1617-1626 and {@code Spec/flash-reference.txt} L52-55:
     * defeated investigators may be replaced at the end of the Mythos Phase unless the Ancient One has awakened
     * (in which case defeated seats are eliminated) or no free replacement investigator remains.
     */
    private boolean canReplaceDefeatedSeats() {
        if (state == null || state.isAncientOneAwakened() || investigatorService == null || agents == null || agents.isEmpty()) {
            return false;
        }
        boolean hasReplaceableDefeated = false;
        Set<String> activeInvIds = new HashSet<>();
        for (GamePlayer a : agents) {
            if (a == null || a.isEliminated()) {
                continue;
            }
            if (a.isDefeated()) {
                hasReplaceableDefeated = true;
            } else if (a.getInvestigatorId() != null && !a.getInvestigatorId().isBlank()) {
                activeInvIds.add(a.getInvestigatorId().trim());
            }
        }
        if (!hasReplaceableDefeated) {
            return false;
        }
        List<InvestigatorTemplate> allTemplates = investigatorService.getInvestigators();
        if (allTemplates == null || allTemplates.isEmpty()) {
            return false;
        }
        for (InvestigatorTemplate t : allTemplates) {
            if (t != null && t.getId() != null && !t.getId().isBlank() && !activeInvIds.contains(t.getId().trim())) {
                return true;
            }
        }
        return false;
    }

    private void checkAllInvestigatorsDefeated() {
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }
        if (InvestigatorLifecycleService.hasAnyActiveInvestigator(agents)) {
            return;
        }
        if (canReplaceDefeatedSeats()) {
            return;
        }
        StringBuilder reason = new StringBuilder("Игра окончена (поражение): ");
        if (state.isAncientOneAwakened()) {
            reason.append("все сыщики выбыли из игры после Пробуждения Древнего.");
        } else {
            reason.append("все сыщики побеждены или выбыли из игры.");
        }
        String cause = buildDefeatCauseSuffix();
        if (!cause.isEmpty()) {
            reason.append(" Причина: ").append(cause);
        }
        finishGame("defeat", reason.toString());
    }

    private String buildDefeatCauseSuffix() {
        if (!pendingEventNotes.isEmpty()) {
            return String.join("; ", pendingEventNotes);
        }
        if (state.getLastOutcome() != null && !state.getLastOutcome().isBlank()
                && !state.getLastOutcome().startsWith("Игра окончена")) {
            return state.getLastOutcome().trim();
        }
        String log = state.getGameLog().isEmpty() ? "" : state.getGameLog().get(state.getGameLog().size() - 1);
        return log != null && !log.isBlank() ? log : "";
    }

    /**
     * Rolls a skill check for {@code agent} applying active conditions (including Blessed / Cursed /
     * {@code condition25}) and actually removing any {@code discardedConditions} from the agent's hand.
     */
    private SkillCheckService.SkillCheckResult rollSkillCheckForAgent(GamePlayer agent,
                                                                      String skill,
                                                                      int dicePool) {
        List<String> activeConditions = agent != null && agent.getConditionIds() != null
                ? new ArrayList<>(agent.getConditionIds())
                : List.of();
        SkillCheckService svc = skillCheckService != null ? skillCheckService : new SkillCheckService();
        SkillCheckService.SkillCheckResult res = svc.rollWithConditionRules(
                resolveInvestigatorKey(agent),
                skill,
                Math.max(1, dicePool),
                activeConditions,
                abilityRuntime,
                new java.security.SecureRandom());
        if (agent != null && res.discardedConditions() != null && !res.discardedConditions().isEmpty()
                && agent.getConditionIds() != null) {
            for (String discarded : res.discardedConditions()) {
                boolean removed = agent.getConditionIds().removeIf(c ->
                        c != null && (c.equalsIgnoreCase(discarded)
                                || ("cond25".equalsIgnoreCase(discarded) && "condition25".equalsIgnoreCase(c))
                                || ("condition25".equalsIgnoreCase(discarded) && "cond25".equalsIgnoreCase(c))));
                if (removed) {
                    returnConditionCardToDepo(discarded);
                    state.appendLog("Condition " + discarded + " discarded on roll " + res.rolls() + ".");
                }
            }
        }
        return res;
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
        progressCurrentMystery(1);
    }

    private void progressCurrentMystery(int delta) {
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }
        if (state.isAncientOneAwakened() && state.getMysteriesSolved() >= state.getMysteriesToWin()) {
            advanceFinalMystery(Math.max(1, delta));
            return;
        }
        if (state.getActiveMysteryId() == null) {
            activateNextMystery();
            if (state.getActiveMysteryId() == null) {
                if (state.isAncientOneAwakened()) {
                    advanceFinalMystery(Math.max(1, delta));
                }
                return;
            }
        }
        state.setActiveMysteryProgress(state.getActiveMysteryProgress() + Math.max(1, delta));
        if (state.getActiveMysteryProgress() < state.getActiveMysteryGoal()) {
            return;
        }
        solveCurrentMystery();
    }

    private void solveCurrentMystery() {
        String solvedId = state.getActiveMysteryId();
        String solvedTitle = MysteryRuleEvaluator.mysteryTitleRu(solvedId);
        state.setMysteriesSolved(state.getMysteriesSolved() + 1);
        if (state.getSolvedMysteryIds() == null) {
            state.setSolvedMysteryIds(new ArrayList<>());
        }
        String solvedMsg = ">>> Тайна разгадана: «" + solvedTitle + "» (" + solvedId + ") [решено "
                + state.getMysteriesSolved() + "/" + state.getMysteriesToWin() + "]!";
        if (solvedId != null && !solvedId.isBlank()) {
            state.getSolvedMysteryIds().add(solvedId);
            state.appendLog(solvedMsg);
        }
        if (state.getMysteriesSolved() >= state.getMysteriesToWin()) {
            if (!state.isAncientOneAwakened()) {
                finishGame("victory", "Сыщики разгадали " + state.getMysteriesSolved() + " тайны и победили! " + solvedMsg);
                return;
            }
            // Ancient One has awakened: each card defines its own Final Mystery!
            if (isCthulhu()) {
                if (state.getFinalMysteryProgress() >= 1
                        || state.isEpicMonsterDefeated("epic_cthulhu")) {
                    state.setFinalMysterySolved(true);
                    finishGame("victory", solvedMsg + " Эпический Ктулху побеждён! Последняя тайна «Поднявшийся из моря» разгадана — сыщики победили!");
                    return;
                }
                spawnEpicCthulhuForFinalMystery();
                state.setActiveMysteryId("final_cthulhu_mystery");
                state.setFinalMysteryGoal(1);
                state.setActiveMysteryGoal(1);
                state.setFinalMysteryProgress(0);
                state.setActiveMysteryProgress(0);
                String finalMsg = "Все " + state.getMysteriesToWin()
                        + " обычные тайны разгаданы! Ктулху поднялся из глубин в локации 3 (южная часть Тихого океана) — победите его, чтобы победить!";
                state.appendLog(finalMsg);
                appendOutcomeAndPrompt(solvedMsg + " " + finalMsg);
                return;
            }
            if (isShub()) {
                if (state.getFinalMysteryProgress() >= 1
                        || state.isEpicMonsterDefeated("epic_shub_niggurath")) {
                    state.setFinalMysterySolved(true);
                    finishGame("victory", solvedMsg + " Эпическая Шуб-Ниггурат побеждена! Последняя тайна «Битва в чащах» разгадана — сыщики победили!");
                    return;
                }
                state.setActiveMysteryId("final_shub_mystery");
                state.setFinalMysteryGoal(1);
                state.setActiveMysteryGoal(1);
                state.setFinalMysteryProgress(0);
                state.setActiveMysteryProgress(0);
                String finalMsg = "Все " + state.getMysteriesToWin()
                        + " обычные тайны разгаданы! Победите эпическую Шуб-Ниггурат, чтобы разгадать Последнюю тайну и победить!";
                state.appendLog(finalMsg);
                appendOutcomeAndPrompt(solvedMsg + " " + finalMsg);
                return;
            }
            if (isYog()) {
                int halfIc = MysteryRuleEvaluator.halfInvestigatorCount(investigatorCount());
                state.setActiveMysteryId("final_yog_mystery");
                state.setFinalMysteryGoal(halfIc);
                state.setActiveMysteryGoal(halfIc);
                state.setFinalMysteryProgress(state.getElderTokensOnAncientOneSheet());
                state.setActiveMysteryProgress(state.getElderTokensOnAncientOneSheet());
                String finalMsg = "Все " + state.getMysteriesToWin()
                        + " обычные тайны разгаданы! В локации с вратами доступен особый контакт «Ключ и Врата» (жетоны Древних на листе: "
                        + state.getElderTokensOnAncientOneSheet() + "/" + halfIc + ")!";
                state.appendLog(finalMsg);
                appendOutcomeAndPrompt(solvedMsg + " " + finalMsg);
                return;
            }
            String finalMsg = "Все " + state.getMysteriesToWin()
                    + " обычные тайны разгаданы! Теперь разгадайте Последнюю тайну ("
                    + state.getFinalMysteryProgress() + "/" + state.getFinalMysteryGoal()
                    + "), чтобы изгнать Древнего!";
            state.appendLog(finalMsg);
            state.setActiveMysteryId("final_" + state.getAncientOneId() + "_mystery");
            state.setActiveMysteryProgress(0);
            state.setActiveMysteryGoal(Math.max(1, state.getFinalMysteryGoal()));
            appendOutcomeAndPrompt(solvedMsg + " " + finalMsg);
            return;
        }
        activateNextMystery();
        applyCurrentMysteryOnPlay();
        String nextId = state.getActiveMysteryId();
        String nextMsg = nextId != null
                ? (" Новая тайна: «" + MysteryRuleEvaluator.mysteryTitleRu(nextId) + "» (" + nextId + ") - " + activeMysteryObjectiveRu() + ".")
                : "";
        appendOutcomeAndPrompt(solvedMsg + nextMsg);
    }

    private void appendOutcomeAndPrompt(String addition) {
        if (addition == null || addition.isBlank()) {
            return;
        }
        String prevOutcome = state.getLastOutcome();
        state.setLastOutcome((prevOutcome != null && !prevOutcome.isBlank()
                && !prevOutcome.startsWith("interaction.")
                && !prevOutcome.contains(addition))
                ? (prevOutcome.trim() + " " + addition)
                : addition);
        String prevPrompt = state.getLastPrompt();
        state.setLastPrompt((prevPrompt != null && !prevPrompt.isBlank() && !prevPrompt.contains(addition))
                ? (prevPrompt + " " + addition)
                : addition);
    }

    /**
     * Advances the Ancient One's Final Mystery after awakening ({@code Spec/0_EH_rules.txt} L1628–1633).
     */
    public void advanceFinalMystery(int delta) {
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }
        if (!state.isAncientOneAwakened()) {
            progressCurrentMystery(delta);
            return;
        }
        int next = state.getFinalMysteryProgress() + Math.max(1, delta);
        state.setFinalMysteryProgress(next);
        state.setActiveMysteryProgress(next);
        int goal = Math.max(1, state.getFinalMysteryGoal());
        if (next >= goal) {
            state.setFinalMysterySolved(true);
            String title = MysteryRuleEvaluator.mysteryTitleRu("final_" + state.getAncientOneId() + "_mystery");
            finishGame("victory", "Сыщики разгадали Последнюю тайну «" + title + "» (" + next + "/" + goal
                    + ") и одолели пробуждённого Древнего (" + MysteryRuleEvaluator.ancientOneTitleRu(state.getAncientOneId()) + ")!");
        } else {
            String msg = "Прогресс Последней тайны: " + next + "/" + goal + ".";
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.appendLog(msg);
        }
    }

    private void evaluateMysterySolvedAfterMythos() {
        if (state.getActiveMysteryId() == null || mysteryService == null) {
            return;
        }
        syncActiveMysteryProgressAndGoal();
        Mystery current = mysteryService.getMysteries().stream()
                .filter(m -> state.getActiveMysteryId().equals(m.getId()))
                .findFirst()
                .orElse(null);
        if (current != null && MysteryRuleEvaluator.isMysterySolved(current, state, investigatorCount(), true)) {
            solveCurrentMystery();
        }
    }

    private void onEpicMonsterDefeatedForMystery(String epicName, String definitionId) {
        if (epicName != null && !epicName.isBlank()) {
            state.addDefeatedEpicMonsterName(epicName);
        }
        if (state.getStatus() == EhStatus.FINISHED) {
            return;
        }
        String awakenEpic = MysteryRuleEvaluator.awakeningEpicMonsterName(state.getAncientOneId());
        if (state.isAncientOneAwakened()
                && (awakenEpic.equalsIgnoreCase(epicName) || (definitionId != null && MysteryRuleEvaluator.epicMonsterDefinitionIdForName(awakenEpic).equalsIgnoreCase(definitionId)))) {
            if (isShub()) {
                // shub2.png: «Если Шуб-Ниггурат побеждена, последняя тайна разгадана и сыщики побеждают.»
                state.setFinalMysteryProgress(1);
                state.setActiveMysteryProgress(1);
                state.setFinalMysterySolved(true);
                finishGame("victory", "Эпическая Шуб-Ниггурат побеждена! Последняя тайна «Битва в чащах» разгадана — сыщики победили!");
                return;
            }
            if (isCthulhu()) {
                // cthulhu2.png: «Когда разгаданы 3 тайны, Ктулху поднимется из глубин... Если Ктулху побеждён, последняя тайна разгадана и сыщики побеждают.»
                state.setFinalMysteryProgress(1);
                state.setActiveMysteryProgress(1);
                if (state.getMysteriesSolved() >= state.getMysteriesToWin()) {
                    state.setFinalMysterySolved(true);
                    finishGame("victory", "Эпический Ктулху побеждён! Последняя тайна «Поднявшийся из моря» разгадана — сыщики победили!");
                }
                return;
            }
            advanceFinalMystery(1);
            return;
        }
        if (state.getActiveMysteryId() == null || mysteryService == null) {
            return;
        }
        syncActiveMysteryProgressAndGoal();
        Mystery current = mysteryService.getMysteries().stream()
                .filter(m -> state.getActiveMysteryId().equals(m.getId()))
                .findFirst()
                .orElse(null);
        if (current != null && MysteryRuleEvaluator.isSolvedByDefeatingEpic(current, epicName)) {
            solveCurrentMystery();
        }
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
        state.setMysteryTokenLocations(new ArrayList<>());
        state.setElderTokensOnCurrentMystery(0);
        state.setClueTokensOnMystery(0);
        state.setMonsterTokensOnMystery(0);
        state.setGateTokensOnMystery(0);
        state.getDefeatedEpicMonsterNames().clear();
        syncActiveMysteryProgressAndGoal();
    }

    private void applyCurrentMysteryOnPlay() {
        if (state.getActiveMysteryId() == null || state.getActiveMysteryId().isBlank() || mysteryService == null) {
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
            syncActiveMysteryProgressAndGoal();
            return;
        }
        String normalized = onPlay.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("spawn_mystery_token:")) {
            String location = onPlay.substring("spawn_mystery_token:".length()).trim();
            if (!location.isBlank()) {
                String resolved = resolveBoardLocationId(location);
                state.setMysteryTokenLocations(new ArrayList<>(List.of(resolved != null ? resolved : location)));
            }
            syncActiveMysteryProgressAndGoal();
            return;
        }
        if (normalized.startsWith("spawn_elder_tokens_random:")) {
            // Spec / card «Истинное имя» (azathoth_myst04): Elder tokens are placed on RANDOM BOARD LOCATIONS,
            // NOT directly onto the mystery card itself!
            int amount = MysteryRuleEvaluator.halfInvestigatorCount(agents != null ? agents.size() : 1);
            List<String> locs = new ArrayList<>();
            if (locationService != null) {
                List<String> allLocs = locationService.getLocations().stream()
                        .map(Location::getId)
                        .filter(id -> id != null && !id.isBlank())
                        .distinct()
                        .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
                Collections.shuffle(allLocs, new java.security.SecureRandom());
                for (int i = 0; i < amount && i < allLocs.size(); i++) {
                    locs.add(allLocs.get(i));
                }
            }
            state.setMysteryTokenLocations(locs);
            state.setElderTokensOnCurrentMystery(0);
            syncActiveMysteryProgressAndGoal();
            return;
        }
        if (normalized.startsWith("spawn_elder_token:")) {
            String raw = onPlay.substring("spawn_elder_token:".length());
            List<String> locations = new ArrayList<>();
            for (String token : raw.split(",")) {
                String location = resolveBoardLocationId(token.trim());
                if (location != null && !location.isBlank()) {
                    locations.add(location);
                }
            }
            state.setMysteryTokenLocations(locations);
            syncActiveMysteryProgressAndGoal();
            return;
        }
        if (normalized.startsWith("for_each_investigator(spawn_elder_token_in_closest_sea)")) {
            List<String> locs = new ArrayList<>();
            if (agents != null && locationService != null) {
                for (GamePlayer a : agents) {
                    if (a != null && !a.isEliminated() && a.getLocation() != null) {
                        locationService.findNearestLocationIdWhere(a.getLocation(),
                                l -> l != null && "sea".equalsIgnoreCase(l.getSpace()))
                                .ifPresent(sea -> {
                                    if (!locs.contains(sea)) {
                                        locs.add(sea);
                                    }
                                });
                    }
                }
            }
            state.setMysteryTokenLocations(locs);
            syncActiveMysteryProgressAndGoal();
            return;
        }
        if (normalized.startsWith("spawn:epic_")) {
            String[] parts = onPlay.substring("spawn:".length()).trim().split(":");
            String epicName = parts[0].trim().toLowerCase(Locale.ROOT);
            String epicDefId = MysteryRuleEvaluator.epicMonsterDefinitionIdForName(epicName);
            String loc;
            if (parts.length >= 2 && !parts[1].isBlank()) {
                String resolved = resolveBoardLocationId(parts[1].trim());
                loc = resolved != null ? resolved : parts[1].trim();
            } else {
                List<String> seas = locationService != null
                        ? locationService.getLocations().stream()
                                .filter(l -> "sea".equalsIgnoreCase(l.getSpace()))
                                .map(Location::getId)
                                .toList()
                        : List.of("location03");
                loc = seas.isEmpty() ? "location03" : seas.get(new java.security.SecureRandom().nextInt(seas.size()));
            }
            boolean alreadyOnBoard = state.getBoardMonsters().stream()
                    .anyMatch(m -> epicDefId.equalsIgnoreCase(m.getDefinitionId()));
            if (!alreadyOnBoard) {
                spawnBoardMonster(loc, epicDefId, investigatorCount());
            }
            syncActiveMysteryProgressAndGoal();
            return;
        }
        if (normalized.contains("move_clues_to_closest_sea")) {
            relocateVisibleCluesToType("sea");
            syncActiveMysteryProgressAndGoal();
            return;
        }
        if (normalized.contains("move_clues_to_closest_wild")) {
            relocateVisibleCluesToType("wild");
            syncActiveMysteryProgressAndGoal();
        }
    }

    private void relocateVisibleCluesToType(String spaceType) {
        if (spaceType == null || spaceType.isBlank() || state.getVisibleClues().isEmpty() || locationService == null) {
            return;
        }
        List<Location> targets = locationService.getLocations().stream()
                .filter(l -> l.getSpace() != null && spaceType.equalsIgnoreCase(l.getSpace()))
                .toList();
        if (targets.isEmpty()) {
            return;
        }
        for (int i = 0; i < state.getVisibleClues().size(); i++) {
            Clue clue = state.getVisibleClues().get(i);
            String nearest = clue.getCityId() != null
                    ? locationService.findNearestLocationIdWhere(clue.getCityId(),
                            l -> l != null && spaceType.equalsIgnoreCase(l.getSpace())).orElse(null)
                    : null;
            if (nearest != null) {
                clue.setCityId(nearest);
            } else {
                clue.setCityId(targets.get(i % targets.size()).getId());
            }
        }
    }

    private boolean canContinueTravelByTicket(GamePlayer agent, String currentLocation) {
        Location from = locationService.findById(currentLocation).orElse(null);
        if (from == null) {
            return false;
        }
        List<String> tickets = agent != null && agent.getTickets() != null ? agent.getTickets() : List.of();
        for (String next : adjacentLocationIdsFrom(currentLocation)) {
            if (isUnchartedConnection(from, next) && !from.hasTrainConnectionTo(next) && !from.hasShipConnectionTo(next)) {
                return true;
            }
            String type = connectionTicketType(from, next);
            if (type != null && tickets.contains(type)) {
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
        return canAffordConnection(agent, from, toId, true);
    }

    private String consumeTicketForMoveLegIfNeeded(GamePlayer agent, String fromId, String toId, boolean requiresTicket) {
        if (!requiresTicket) {
            return "";
        }
        Location from = locationService.findById(fromId).orElse(null);
        if (from == null) {
            return "";
        }
        boolean isTrain = from.hasTrainConnectionTo(toId);
        boolean isShip = from.hasShipConnectionTo(toId);
        if (isTrain && agent.getTickets().remove("train")) {
            return " (потрачен билет на поезд)";
        }
        if (isShip && agent.getTickets().remove("ship")) {
            return " (потрачен билет на корабль)";
        }
        if (isUnchartedConnection(from, toId)) {
            return " (пеший переход - бесплатно)";
        }
        return "";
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

    /** Package-private test hook to trigger current mystery onPlay effects deterministically. */
    void applyCurrentMysteryOnPlayForTest() {
        applyCurrentMysteryOnPlay();
    }

    /** Package-private test hook to set a specific active mystery without leaving it duplicated in mysteryDeck. */
    void setActiveMysteryForTest(String mysteryId) {
        state.setActiveMysteryId(mysteryId);
        if (mysteryId != null) {
            mysteryDeck.removeIf(m -> m != null && mysteryId.equals(m.getId()));
        }
        state.setElderTokensOnCurrentMystery(0);
        state.setClueTokensOnMystery(0);
        state.setMonsterTokensOnMystery(0);
        state.setGateTokensOnMystery(0);
        state.setMysteryTokenLocations(new ArrayList<>());
        syncActiveMysteryProgressAndGoal();
    }

    /** Package-private test hook to inject a deterministic Mythos deck in regression tests. */
    void setMythosDeckForTest(List<Mythos> cards) {
        mythosDeck.clear();
        if (cards != null) {
            mythosDeck.addAll(cards);
        }
        state.setMythosDeckRemaining(mythosDeck.size());
    }

    /** Package-private test hook to invoke rule-aware Doom increase. */
    void increaseDoomForTest(int amount) {
        increaseDoomByRule(amount, DoomIncreaseSource.OTHER, null);
    }

    /** Package-private test hook to invoke rule-aware open-gates Doom increase. */
    void increaseDoomForOpenGatesForTest(int amount) {
        increaseDoomByRule(amount, DoomIncreaseSource.OPEN_GATES, null);
    }

    /** Package-private test hook to progress the active mystery. */
    void progressActiveMysteryForTest(int delta) {
        progressCurrentMystery(delta);
    }

    /** Package-private test hook to notify epic monster defeat for mystery / Final Mystery. */
    void defeatEpicMonsterForTest(String epicName, String definitionId) {
        onEpicMonsterDefeatedForMystery(epicName, definitionId);
    }

    /** Package-private test hook to advance Omen track and trigger Doom/Azathoth rules. */
    void applyAdvanceOmenForTest() {
        applyAdvanceOmenAndDoom();
    }

    /** Package-private test hook to recompute active Mythos process restrictions. */
    void refreshMythosRestrictionsForTest() {
        refreshMythosProcessRestrictions();
    }

    private static volatile Map<String, String> ruStaticCache;
    private static volatile Map<String, String> enStaticCache;

    private static Map<String, String> ruStaticMap() {
        Map<String, String> cached = ruStaticCache;
        if (cached != null) {
            return cached;
        }
        java.util.Properties p = com.eldritch.staticdata.ConfigService.getProperties("static_data_ru.properties");
        Map<String, String> m = new HashMap<>();
        for (String key : p.stringPropertyNames()) {
            m.put(key, p.getProperty(key));
        }
        cached = Collections.unmodifiableMap(m);
        ruStaticCache = cached;
        return cached;
    }

    private static Map<String, String> enStaticMap() {
        Map<String, String> cached = enStaticCache;
        if (cached != null) {
            return cached;
        }
        java.util.Properties p = com.eldritch.staticdata.ConfigService.getProperties("static_data.properties");
        Map<String, String> m = new HashMap<>();
        for (String key : p.stringPropertyNames()) {
            m.put(key, p.getProperty(key));
        }
        cached = Collections.unmodifiableMap(m);
        enStaticCache = cached;
        return cached;
    }

    private String resolveInteractionText(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim();
        if (!trimmed.startsWith("interaction.")) {
            return trimmed;
        }
        String resolved = ruStaticMap().get(trimmed);
        if (resolved != null && !resolved.isBlank()) {
            return resolved;
        }
        resolved = enStaticMap().get(trimmed);
        return (resolved != null && !resolved.isBlank()) ? resolved : trimmed;
    }

    private String resolveLocationDisplayNameRu(String locationId) {
        if (locationId == null || locationId.isBlank()) {
            return "неизвестная локация";
        }
        String resolved = locationService != null ? locationService.resolveBoardLocationId(locationId) : locationId.trim();
        String key = (resolved != null && !resolved.isBlank()) ? resolved : locationId.trim();
        Map<String, String> ruStatic = ruStaticMap();
        String direct = ruStatic.get(key + ".name");
        if (direct != null && !direct.isBlank()) {
            String clean = direct.trim();
            // Numbered board locations (location01..location21) keep their id in parentheses for clarity.
            if (key.startsWith("location") && clean.indexOf('(') < 0) {
                return clean + " (" + key + ")";
            }
            return clean;
        }
        String uncharted = null;
        String space = null;
        if (locationService != null) {
            Location loc = locationService.findById(key).orElse(null);
            if (loc != null) {
                space = loc.getSpace();
                if (loc.getUncharted() != null && !loc.getUncharted().isBlank()) {
                    uncharted = loc.getUncharted().trim().split(",")[0].trim();
                }
            }
        }
        String regionRu = uncharted != null ? ruStatic.get(uncharted + ".name") : null;
        if (regionRu != null && !regionRu.isBlank()) {
            String kindRu = "city".equalsIgnoreCase(space) ? "город"
                    : ("sea".equalsIgnoreCase(space) ? "море" : ("wild".equalsIgnoreCase(space) ? "глушь" : "локация"));
            return kindRu + " (" + regionRu.trim() + ", " + key + ")";
        }
        return key;
    }

    /** Prepositional phrase with «в»: e.g. {@code в Стамбуле}, {@code в Пирамидах}, {@code в локации "Западная Сибирь (location16)"}. */
    private String formatLocationPrepositionalRu(String locationId) {
        if (locationId == null || locationId.isBlank()) {
            return "в неизвестной локации";
        }
        String resolved = locationService != null ? locationService.resolveBoardLocationId(locationId) : locationId.trim();
        String key = (resolved != null && !resolved.isBlank()) ? resolved.trim().toLowerCase(Locale.ROOT) : "";
        return switch (key) {
            case "rome" -> "в Риме";
            case "london" -> "в Лондоне";
            case "istanbul" -> "в Стамбуле";
            case "buenosaires" -> "в Буэнос-Айресе";
            case "arkham" -> "в Аркхэме";
            case "sanfrancisco" -> "в Сан-Франциско";
            case "antarctica" -> "в Антарктиде";
            case "tunguska" -> "в Тунгуске";
            case "tokyo" -> "в Токио";
            case "pyramids" -> "в Пирамидах";
            case "himalayas" -> "в Гималаях";
            case "africa" -> "в Сердце Африки";
            case "sydney" -> "в Сиднее";
            case "amazon" -> "в Амазонке";
            case "shanghai" -> "в Шанхае";
            case "location01" -> "на Аляске (location01)";
            case "location02" -> "в Тихом океане (запад)";
            case "location03" -> "в южной части Тихого океана (location03)";
            case "location04" -> "в Северо-Западной глуши (location04)";
            case "location05" -> "в Среднем Западе (location05)";
            case "location06" -> "в Центральной Америке (location06)";
            case "location07" -> "в Панаме (location07)";
            case "location08" -> "в Карибском море (location08)";
            case "location09" -> "в Гренландии (location09)";
            case "location10" -> "в Западной Африке (location10)";
            case "location11" -> "в Южной Атлантике (location11)";
            case "location12" -> "в море Уэдделла (location12)";
            case "location13" -> "в Северном море (location13)";
            case "location14" -> "в Восточной Европе (location14)";
            case "location15" -> "в Южной Африке (location15)";
            case "location16" -> "в Западной Сибири (location16)";
            case "location17" -> "в Индии (location17)";
            case "location18" -> "в Индийском океане (location18)";
            case "location19" -> "на Дальнем Востоке (location19)";
            case "location20" -> "в Юго-Восточной Азии (location20)";
            case "location21" -> "в Австралийской глуши (location21)";
            default -> "в локации \"" + resolveLocationDisplayNameRu(locationId) + "\"";
        };
    }

    /** Accusative phrase with «в»: e.g. {@code в Стамбул}, {@code в Тунгуску}, {@code в локацию "Западная Сибирь (location16)"}. */
    private String formatLocationAccusativeRu(String locationId) {
        if (locationId == null || locationId.isBlank()) {
            return "в неизвестную локацию";
        }
        String resolved = locationService != null ? locationService.resolveBoardLocationId(locationId) : locationId.trim();
        String key = (resolved != null && !resolved.isBlank()) ? resolved.trim().toLowerCase(Locale.ROOT) : "";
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
            default -> "в локацию \"" + resolveLocationDisplayNameRu(locationId) + "\"";
        };
    }

    /** Phrase with «из»: e.g. {@code из Стамбула}, {@code из Тунгуски}, {@code из локации "Западная Сибирь (location16)"}. */
    private String formatLocationFromRu(String locationId) {
        if (locationId == null || locationId.isBlank()) {
            return "из неизвестной локации";
        }
        String resolved = locationService != null ? locationService.resolveBoardLocationId(locationId) : locationId.trim();
        String key = (resolved != null && !resolved.isBlank()) ? resolved.trim().toLowerCase(Locale.ROOT) : "";
        return switch (key) {
            case "rome" -> "из Рима";
            case "london" -> "из Лондона";
            case "istanbul" -> "из Стамбула";
            case "buenosaires" -> "из Буэнос-Айреса";
            case "arkham" -> "из Аркхэма";
            case "sanfrancisco" -> "из Сан-Франциско";
            case "antarctica" -> "из Антарктиды";
            case "tunguska" -> "из Тунгуски";
            case "tokyo" -> "из Токио";
            case "pyramids" -> "из Пирамид";
            case "himalayas" -> "из Гималаев";
            case "africa" -> "из Сердца Африки";
            case "sydney" -> "из Сиднея";
            case "amazon" -> "из Амазонки";
            case "shanghai" -> "из Шанхая";
            case "location01" -> "с Аляски (location01)";
            case "location02" -> "из западной части Тихого океана (location02)";
            case "location03" -> "из южной части Тихого океана (location03)";
            case "location04" -> "из Северо-Западной глуши (location04)";
            case "location05" -> "из Среднего Запада (location05)";
            case "location06" -> "из Центральной Америки (location06)";
            case "location07" -> "из Панамы (location07)";
            case "location08" -> "из Карибского моря (location08)";
            case "location09" -> "из Гренландии (location09)";
            case "location10" -> "из Западной Африки (location10)";
            case "location11" -> "из Южной Атлантики (location11)";
            case "location12" -> "из моря Уэдделла (location12)";
            case "location13" -> "из Северного моря (location13)";
            case "location14" -> "из Восточной Европы (location14)";
            case "location15" -> "из Южной Африки (location15)";
            case "location16" -> "из Западной Сибири (location16)";
            case "location17" -> "из Индии (location17)";
            case "location18" -> "из Индийского океана (location18)";
            case "location19" -> "с Дальнего Востока (location19)";
            case "location20" -> "из Юго-Восточной Азии (location20)";
            case "location21" -> "из Австралийской глуши (location21)";
            default -> "из локации \"" + resolveLocationDisplayNameRu(locationId) + "\"";
        };
    }

    private String formatInvestigatorActorName(GamePlayer agent) {
        if (agent == null) {
            return "?";
        }
        String nick = agent.getNickname() != null ? agent.getNickname().trim() : "";
        if (!nick.isEmpty() && !"Human".equalsIgnoreCase(nick) && !"Bot One".equalsIgnoreCase(nick) && !"Bot Two".equalsIgnoreCase(nick)) {
            return nick;
        }
        return formatAgentDisplayName(agent.getId());
    }

    private String resolveLocalizedStaticName(String id, String fallback) {
        if (id == null || id.isBlank()) {
            return fallback != null ? fallback : "?";
        }
        String key = id.trim();
        String name = ruStaticMap().get(key + ".name");
        if (name != null && !name.isBlank()) {
            return name.trim();
        }
        return (fallback != null && !fallback.isBlank()) ? fallback.trim() : key;
    }

    private String resolveAssetShortNameRu(String assetId) {
        if (assetId == null || assetId.isBlank()) {
            return "?";
        }
        String id = assetId.trim();
        if (id.startsWith("artifact")) {
            return resolveArtifactDisplayNameRu(id);
        }
        Asset a = assetService != null ? assetService.getAssets().stream().filter(x -> id.equals(x.getId())).findFirst().orElse(null) : null;
        if (a != null && a.getName() != null && !a.getName().isBlank()) {
            return assetNameRu(a.getName().trim(), id);
        }
        return id;
    }

    private String resolveAssetDisplayNameRu(String assetId) {
        if (assetId == null || assetId.isBlank()) {
            return "?";
        }
        String id = assetId.trim();
        if (id.startsWith("artifact")) {
            return resolveArtifactDisplayNameRu(id);
        }
        String shortName = resolveAssetShortNameRu(id);
        if (!shortName.equals(id)) {
            return shortName + " (" + id + ")";
        }
        return id;
    }

    private String resolveAssetDescriptionRu(String assetId) {
        if (assetId == null || assetId.isBlank() || assetService == null) {
            return "";
        }
        Asset a = assetService.getAssets().stream().filter(x -> assetId.trim().equals(x.getId())).findFirst().orElse(null);
        if (a == null) {
            return "";
        }
        String cls = a.getClassification() != null ? a.getClassification().trim().toLowerCase(Locale.ROOT) : "";
        String bonus = a.getBonus() != null ? a.getBonus().trim().toLowerCase(Locale.ROOT) : "";
        if (cls.contains("ally")) {
            if (bonus.contains("if_monster_defeated")) {
                return "Союзник (при победе над монстром: +1 рассудок и 1 улика)";
            }
            if (bonus.contains("lore")) return "Союзник (+1 куб к знанию)";
            if (bonus.contains("influence")) return "Союзник (+1 куб к влиянию)";
            if (bonus.contains("observation")) return "Союзник (+1 куб к наблюдению)";
            if (bonus.contains("strength")) return "Союзник (+1 куб к силе)";
            if (bonus.contains("will")) return "Союзник (+1 куб к воле)";
            return "Союзник";
        }
        if (cls.contains("weapon")) {
            return "Оружие (бонус в бою)";
        }
        if (cls.contains("service")) {
            return "Услуга (срабатывает сразу)";
        }
        if (cls.contains("trinket")) {
            return "Безделушка";
        }
        if (cls.contains("tome")) {
            return "Книга";
        }
        if (cls.contains("item")) {
            return "Вещь";
        }
        return "";
    }

    private String assetNameRu(String rawName, String fallbackId) {
        return switch (rawName.toLowerCase(Locale.ROOT)) {
            case "arcane_scholar" -> "Учёный-оккультист";
            case "fishing_net" -> "Рыболовная сеть";
            case "fine_clothes" -> "Дорогая одежда";
            case "agency_quarantine" -> "Карантин";
            case "private_care" -> "Частная клиника";
            case "wireless_report" -> "Радиограмма";
            case "arcane_manuscripts" -> "Оккультные рукописи";
            case "lucky_cigarette_case" -> "Портсигар";
            case "lucky_rabbits_foot" -> "Кроличья лапка";
            case "cat_burglar" -> "Вор-домушник";
            case "delivery_service" -> "Служба доставки";
            case "personal_assistant" -> "Личный помощник";
            case "private_investigator" -> "Частный детектив";
            case "hired_muscle" -> "Телохранитель";
            case "vatican_missionary" -> "Ватиканский миссионер";
            case "silver_twilight_ritual" -> "Ритуал Серебряного Сумеречья";
            case "sanctuary" -> "Убежище";
            case "charter_flight" -> "Чартерный рейс";
            case "king_james_bible" -> "Библия короля Якова";
            case "puzzle_box" -> "Шкатулка с секретом";
            case "bandages" -> "Бинты";
            case "whiskey" -> "Виски";
            case "double_barreled_shotgun" -> "Двуствольное ружьё";
            case "axe" -> "Топор";
            case "bull_whip" -> "Кнут";
            case "dynamite" -> "Динамит";
            case "witch_doctor" -> "Знахарь";
            case "holy_cross" -> "Святой крест";
            case "carabine_rifle" -> "Карабин";
            case "spirit_dagger" -> "Кинжал душ";
            case ".18_derringer" -> "Дерринджер";
            case "kerosene" -> "Керосин";
            case "lodge_researcher" -> "Исследователь Ложи";
            case "protective_amulet" -> "Защитный амулет";
            case ".45_automatic" -> "Пистолет 45-го калибра";
            case ".38_revolver" -> "Револьвер 38-го калибра";
            case "holy_water" -> "Святая вода";
            case "urban_guide" -> "Городской проводник";
            case "pocket_watch" -> "Карманные часы";
            default -> rawName.replace('_', ' ') + " (" + fallbackId + ")";
        };
    }

    String resolveArtifactDisplayNameRu(String artifactId) {
        if (artifactId == null || artifactId.isBlank()) {
            return "?";
        }
        String id = artifactId.trim();
        String lower = id.toLowerCase(Locale.ROOT);
        String canonicalName = null;
        if (artifactService != null) {
            Artifact a = artifactService.getArtifacts().stream().filter(x -> id.equals(x.getId())).findFirst().orElse(null);
            if (a != null && a.getName() != null && !a.getName().isBlank()) {
                canonicalName = a.getName().trim().toLowerCase(Locale.ROOT);
            }
        }
        String key = canonicalName != null ? canonicalName : lower;
        String ru = switch (key) {
            case "ttka_halot", "ttkahalot", "artifact01" -> "Т'тка Халот";
            case "gate_box", "artifact02" -> "Шкатулка врат";
            case "flute_of_the_outer_gods", "artifact03" -> "Флейта Внешних богов";
            case "the_silver_key", "artifact04" -> "Серебряный ключ";
            case "ruby_of_rlyeh", "artifact05" -> "Рубин Р'льеха";
            case "pallid_mask", "artifact06" -> "Бледная маска";
            case "necronomicon", "artifact07" -> "Некрономикон";
            case "de_vermis_mysteriis", "artifact08" -> "De Vermis Mysteriis";
            case "cultes_des_goules", "artifact09" -> "Cultes des Goules";
            case "sword_of_saint_jerome", "artifact10" -> "Меч святого Иеронима";
            case "lightning_gun", "artifact11" -> "Молниемет";
            case "migo_brain_case", "artifact12" -> "Контейнер мозга Ми-го";
            case "grotesque_statue", "artifact13" -> "Причудливая статуя";
            case "glass_of_mortlan", "artifact14" -> "Бокал Мортлана";
            default -> null;
        };
        if (ru != null) {
            return canonicalName != null ? (ru + " (" + id + ")") : ru;
        }
        if (canonicalName != null) {
            return canonicalName.replace('_', ' ') + " (" + id + ")";
        }
        return id;
    }

    String resolveSpellDisplayNameRu(String spellId) {
        if (spellId == null || spellId.isBlank()) {
            return "?";
        }
        String id = spellId.trim();
        Spell s = spellService != null ? spellService.getSpells().stream().filter(x -> id.equals(x.getId())).findFirst().orElse(null) : null;
        if (s != null && s.getName() != null && !s.getName().isBlank()) {
            String n = s.getName().trim().toLowerCase(Locale.ROOT);
            String ru = switch (n) {
                case "mists_of_rlyeh" -> "Туманы Р'льеха";
                case "clairvoyance" -> "Ясновидение";
                case "wither" -> "Иссушение";
                case "shriveling" -> "Увядание";
                case "conjuration" -> "Заклинание вещей";
                case "instill_bravery" -> "Вселение отваги";
                default -> s.getName().replace('_', ' ');
            };
            return ru + " (" + id + ")";
        }
        return id;
    }

    private String resolveConditionDisplayNameRu(String conditionId) {
        if (conditionId == null || conditionId.isBlank()) {
            return "?";
        }
        String id = conditionId.trim();
        Condition c = conditionService != null ? conditionService.findById(id) : null;
        if (c != null && c.getName() != null && !c.getName().isBlank()) {
            String n = c.getName().trim().toLowerCase(Locale.ROOT);
            String ru = switch (n) {
                case "debt" -> "Долг";
                case "bless", "boon" -> "Благословение";
                case "cursed", "curse" -> "Проклятие";
                case "dark_pact" -> "Тёмный пакт";
                case "amnesia" -> "Амнезия";
                case "paranoia" -> "Паранойя";
                case "hallucinations" -> "Галлюцинации";
                case "detained" -> "Заключение";
                case "injury" -> "Травма";
                case "leg_injury" -> "Травма ноги";
                case "back_injury" -> "Травма спины";
                case "internal_injury" -> "Внутренняя травма";
                default -> c.getName().replace('_', ' ');
            };
            return ru + " (" + id + ")";
        }
        return id;
    }

    private static volatile Map<String, String> ruCardCache;

    private static Map<String, String> ruCardMap() {
        Map<String, String> cached = ruCardCache;
        if (cached != null) {
            return cached;
        }
        Map<String, String> m = new HashMap<>();
        for (String file : List.of("cards.properties", "cards_en.properties", "cards_ru.properties")) {
            try {
                java.util.Properties p = com.eldritch.staticdata.ConfigService.getProperties(file);
                for (String key : p.stringPropertyNames()) {
                    m.put(key, p.getProperty(key));
                }
            } catch (RuntimeException ignored) {
                // optional bundle
            }
        }
        cached = Collections.unmodifiableMap(m);
        ruCardCache = cached;
        return cached;
    }

    private String resolveContactCardTextRu(SearchContactDefinition rule) {
        if (rule == null) {
            return "";
        }
        String key = rule.getDescriptionKey() != null && !rule.getDescriptionKey().isBlank()
                ? rule.getDescriptionKey().trim()
                : (rule.getDescription() != null && rule.getDescription().trim().startsWith("card.")
                        ? rule.getDescription().trim()
                        : "");
        if (!key.isEmpty()) {
            String resolved = ruCardMap().get(key);
            if (resolved != null && !resolved.isBlank()) {
                return " Текст карты: " + localizeCardProseRu(resolved.trim());
            }
            return "";
        }
        if (rule.getDescription() == null || rule.getDescription().isBlank()) {
            return "";
        }
        String desc = rule.getDescription().trim();
        if (desc.indexOf(' ') < 0) {
            return "";
        }
        return " Текст карты: " + localizeCardProseRu(desc);
    }

    private String resolveContactCardSectionTextRu(ContactCardSection sec) {
        if (sec == null || sec.getDescription() == null || sec.getDescription().isBlank()) {
            return "";
        }
        String desc = sec.getDescription().trim();
        if (desc.startsWith("card.")) {
            String resolved = ruCardMap().get(desc);
            if (resolved != null && !resolved.isBlank()) {
                return " Текст секции: " + localizeCardProseRu(resolved.trim());
            }
            return "";
        }
        if (desc.indexOf(' ') < 0) {
            return "";
        }
        return " Текст секции: " + localizeCardProseRu(desc);
    }

    /** Localizes raw English skill words left inside Russian card translations (e.g. {@code (influence)} -> {@code (влияние)}). */
    static String localizeCardProseRu(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        boolean hasCyrillic = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch >= '\u0400' && ch <= '\u04FF') {
                hasCyrillic = true;
                break;
            }
        }
        if (!hasCyrillic) {
            return text;
        }
        return text
                .replaceAll("(?iu)(улучш[а-яё]+)\\s+will\\b", "$1 волю")
                .replaceAll("(?iu)(улучш[а-яё]+)\\s+strength\\b", "$1 силу")
                .replaceAll("(?iu)(улучш[а-яё]+)\\s+lore\\b", "$1 знание")
                .replaceAll("(?iu)(улучш[а-яё]+)\\s+influence\\b", "$1 влияние")
                .replaceAll("(?iu)(улучш[а-яё]+)\\s+observation\\b", "$1 наблюдение")
                .replaceAll("(?i)\\binfluence\\b", "влияние")
                .replaceAll("(?i)\\bobservation\\b", "наблюдение")
                .replaceAll("(?i)\\bstrength\\b", "сила")
                .replaceAll("(?i)\\bwill\\b", "воля")
                .replaceAll("(?i)\\blore\\b", "знание");
    }

    private String formatSkillNameRu(String skillDisplay) {
        if (skillDisplay == null || skillDisplay.isBlank()) {
            return "наблюдение";
        }
        String s = skillDisplay.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("lore")) return s.replaceFirst("lore", "знание");
        if (s.startsWith("influence")) return s.replaceFirst("influence", "влияние");
        if (s.startsWith("observation")) return s.replaceFirst("observation", "наблюдение");
        if (s.startsWith("strength")) return s.replaceFirst("strength", "сила");
        if (s.startsWith("will")) return s.replaceFirst("will", "воля");
        return skillDisplay;
    }

    private static Map<String, Object> mythosOrActionOptionMeta(String id, String label) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("label", label);
        return m;
    }

    private List<Map<String, Object>> buildMythosOptionLabels(GamePlayer chooser, List<String> options) {
        List<Map<String, Object>> labels = new ArrayList<>();
        if (options == null) {
            return labels;
        }
        boolean loseHealthByMonsterToughness = pendingMythosChoice != null
                && "lose_health:discarded_monster_toughness".equalsIgnoreCase(pendingMythosChoice.afterPickInlineExpr());
        for (String opt : options) {
            if (opt == null || opt.isBlank()) {
                continue;
            }
            String lbl;
            if (CANCEL.equalsIgnoreCase(opt)) {
                if (pendingMythosChoice != null && pendingMythosChoice.kind() == MythosChoiceKind.PICK_OMEN) {
                    lbl = "Оставить текущее знамение (" + formatOmenTrackOptionLabel(state.getCurrentOmenTrackIndex()) + ")";
                } else {
                    lbl = "Отказаться / отменить";
                }
            } else if (opt.regionMatches(true, 0, MYTHOS_PICK_OMEN_PREFIX, 0, MYTHOS_PICK_OMEN_PREFIX.length())) {
                int idx = parseIntSafe(opt.substring(MYTHOS_PICK_OMEN_PREFIX.length()), 0);
                lbl = "Установить знамение: " + formatOmenTrackOptionLabel(idx);
            } else if (MYTHOS_OPTIONAL_ACCEPT.equalsIgnoreCase(opt)) {
                lbl = "Принять предложение";
            } else if (MYTHOS_OPTIONAL_DECLINE.equalsIgnoreCase(opt)) {
                lbl = "Отказаться";
            } else if (opt.regionMatches(true, 0, RECKONING_CONDITION_PREFIX, 0, RECKONING_CONDITION_PREFIX.length())) {
                String inner = opt.substring(RECKONING_CONDITION_PREFIX.length()).trim();
                if (activeConditionReckoningChoice != null && activeConditionReckoningChoice.detainedSkillTestRaw() != null) {
                    String condRu = resolveConditionDisplayNameRu(activeConditionReckoningChoice.conditionId());
                    if ("spend_clue".equalsIgnoreCase(inner)) {
                        int clueCount = chooser != null && chooser.getClues() != null ? chooser.getClues().size() : 0;
                        lbl = "Потратить 1 улику и сбросить «" + condRu + "» (улик: " + clueCount + ")";
                    } else if ("test".equalsIgnoreCase(inner)) {
                        String sk = activeConditionReckoningChoice.detainedSkillTestRaw();
                        lbl = "Не тратить улику: пройти проверку " + formatSkillGenitiveRu(sk)
                                + " (при провале: " + describeDetainedFailureRu(activeConditionReckoningChoice.detainedFailureRaw())
                                + "), затем сбросить «" + condRu + "»";
                    } else {
                        lbl = describeMythosSelectOptionRu(inner);
                    }
                } else {
                    lbl = describeMythosSelectOptionRu(inner);
                }
            } else if (opt.regionMatches(true, 0, MYTHOS_SELECT_PREFIX, 0, MYTHOS_SELECT_PREFIX.length())) {
                String inner = opt.substring(MYTHOS_SELECT_PREFIX.length()).trim();
                lbl = describeMythosSelectOptionRu(inner);
                if ("discard_any_monster_from_current_location".equalsIgnoreCase(inner)
                        && (chooser == null || !hasMonstersAtLocation(chooser.getLocation()))) {
                    lbl += " (в вашей локации нет монстров)";
                } else if ("lose_health:3".equalsIgnoreCase(inner) && chooser != null) {
                    lbl += " (у вас " + chooser.getCurrentHealth() + "/" + chooser.getMaxHealth() + ")";
                }
            } else if (opt.regionMatches(true, 0, MYTHOS_PICK_MONSTER_PREFIX, 0, MYTHOS_PICK_MONSTER_PREFIX.length())) {
                String instId = opt.substring(MYTHOS_PICK_MONSTER_PREFIX.length()).trim();
                BoardMonster bm = findBoardMonster(instId);
                if (bm != null) {
                    String mName = resolveMonsterDisplayName(bm.getDefinitionId());
                    String locName = resolveLocationDisplayNameRu(bm.getLocationId());
                    int tough = bm.getRemainingToughness();
                    lbl = "Сбросить монстра: " + mName + " в " + locName + " (стойкость " + tough + ")";
                    if (loseHealthByMonsterToughness && chooser != null) {
                        lbl += " -> вы потеряете " + tough + " здоровья (у вас "
                                + chooser.getCurrentHealth() + "/" + chooser.getMaxHealth() + ")";
                    }
                } else {
                    lbl = "Сбросить монстра: " + instId;
                }
            } else if (opt.regionMatches(true, 0, MYTHOS_PICK_GATE_PREFIX, 0, MYTHOS_PICK_GATE_PREFIX.length())) {
                String locId = opt.substring(MYTHOS_PICK_GATE_PREFIX.length()).trim();
                String symRu = state.getVisiblePortals().stream()
                        .filter(p -> p != null && locId.equalsIgnoreCase(p.getCityId()))
                        .findFirst()
                        .map(p -> MysteryRuleEvaluator.omenSymbolRu(resolvePortalOmen(p)))
                        .orElse("?");
                lbl = "Сбросить врата: " + resolveLocationDisplayNameRu(locId) + " (символ: " + symRu + ")";
            } else if (opt.regionMatches(true, 0, MYTHOS_PICK_INVESTIGATOR_PREFIX, 0, MYTHOS_PICK_INVESTIGATOR_PREFIX.length())) {
                String invId = opt.substring(MYTHOS_PICK_INVESTIGATOR_PREFIX.length()).trim();
                GamePlayer picked = findAgentById(invId);
                String disp = picked != null && picked.getInvestigatorId() != null
                        ? resolveLocalizedStaticName(picked.getInvestigatorId(), invId)
                        : invId;
                lbl = "Задержать сыщика: " + disp + " (" + invId + ")";
            } else if ("all_lose_health_sanity:2".equalsIgnoreCase(opt) && chooser != null) {
                lbl = "Потерять 2 здоровья и 2 рассудка (у вас " + chooser.getCurrentHealth() + "/" + chooser.getMaxHealth()
                        + " и " + chooser.getCurrentSanity() + "/" + chooser.getMaxSanity() + ")";
            } else if ("discard:bless".equalsIgnoreCase(opt)) {
                lbl = "Сбросить состояние Благословение";
            } else if ("discard:cursed".equalsIgnoreCase(opt)) {
                lbl = "Сбросить состояние Проклятие";
            } else if ("discard:any".equalsIgnoreCase(opt)) {
                lbl = "Сбросить 1 состояние";
            } else {
                lbl = opt;
            }
            labels.add(mythosOrActionOptionMeta(opt, lbl));
        }
        return labels;
    }

    private String describeMythosSelectOptionRu(String dslOpt) {
        if (dslOpt == null || dslOpt.isBlank()) {
            return "Выбрать вариант";
        }
        String low = dslOpt.trim().toLowerCase(Locale.ROOT);
        if (low.startsWith("recover_health:")) {
            return "Восстановить " + parseIntSafe(low.substring("recover_health:".length()), 2) + " здоровья";
        }
        if (low.startsWith("recover_sanity:")) {
            return "Восстановить " + parseIntSafe(low.substring("recover_sanity:".length()), 2) + " рассудка";
        }
        if (low.startsWith("lose_health:")) {
            return "Потерять " + parseIntSafe(low.substring("lose_health:".length()), 1) + " здоровья";
        }
        if (low.startsWith("lose_sanity:")) {
            return "Потерять " + parseIntSafe(low.substring("lose_sanity:".length()), 1) + " рассудка";
        }
        if (low.startsWith("increase_doom:")) {
            return "Повысить безысходность на " + parseIntSafe(low.substring("increase_doom:".length()), 1);
        }
        return switch (low) {
            case "discard_any_monster_from_current_location" -> "Сбросить монстра в своей локации";
            case "delayed" -> "Стать задержанным (взять Заключение)";
            case "gain_debt&discard_condition:any" -> "Взять Долг, чтобы сбросить 1 состояние";
            case "gain_dark_pact" -> "Взять состояние Тёмный пакт (состояние Долг будет сброшено)";
            case "increase_doom_1" -> "Повысить безысходность на 1 (состояние Долг будет сброшено)";
            case "increase_doom_2" -> "Повысить безысходность на 2";
            case "group_spend_half_ic_clues" -> "Совместно потратить улики (половина сыщиков вверх)";
            case "play_reckoning_twice_for_mythos" -> "Разыграть эффекты расплаты карт Мифа дважды";
            case "spend_half_ic_clues_then_discard" -> "Потратить улики (половина сыщиков), чтобы снять слух";
            case "spend_half_ic_clues_minus_health_tokens_then_discard" -> "Потратить улики (половина сыщиков за вычетом жетонов здоровья), чтобы снять слух";
            case "discard_elder_token" -> "Сбросить 1 жетон Древних со слуха";
            case "all_lose_health_sanity:2" -> "Все сыщики теряют 2 здоровья и 2 рассудка";
            case "discard:bless" -> "Сбросить Благословение";
            case "discard_solved_mystery" -> "Замешать последнюю разгаданную тайну обратно в колоду";
            case "spend_clues:half_ic_count" -> "Совместно потратить улики (половина сыщиков вверх)";
            case "main_investigator_gain:dark_pact" -> "Ведущий сыщик берёт состояние Тёмный пакт";
            case "gain_clue" -> "Взять 1 улику";
            case "gain_asset" -> "Взять 1 случайный актив";
            case "gain_spell" -> "Взять 1 случайное заклинание";
            case "lose_sanity:2&gain_madness" -> "Потерять 2 рассудка и взять Безумие";
            case "discard_clue" -> "Сбросить 1 улику";
            default -> dslOpt.replace('&', ' ').replace('_', ' ');
        };
    }

    private void returnNormalMonsterToDepo(String definitionId) {
        if (depo == null || monsterService == null || definitionId == null || definitionId.isBlank()) {
            return;
        }
        Monster poolEntry = monsterService.getNormalMonsters().stream()
                .filter(m -> definitionId.trim().equals(m.getId()))
                .findFirst()
                .orElse(null);
        if (poolEntry != null) {
            depo.returnMonster(poolEntry);
        }
    }

    private Mystery findCurrentMystery() {
        if (state == null || state.getActiveMysteryId() == null || mysteryService == null) {
            return null;
        }
        return mysteryService.getMysteries().stream()
                .filter(m -> state.getActiveMysteryId().equals(m.getId()))
                .findFirst()
                .orElse(null);
    }

    private void syncActiveMysteryProgressAndGoal() {
        if (state == null || state.getActiveMysteryId() == null || state.getActiveMysteryId().isBlank()) {
            return;
        }
        String id = state.getActiveMysteryId().trim().toLowerCase(Locale.ROOT);
        int halfIc = MysteryRuleEvaluator.halfInvestigatorCount(investigatorCount());
        if (id.startsWith("final_")) {
            state.setActiveMysteryGoal(Math.max(1, state.getFinalMysteryGoal()));
            state.setActiveMysteryProgress(state.getFinalMysteryProgress());
            return;
        }
        Mystery current = findCurrentMystery();
        String solved = (current != null && current.getSolvedCondition() != null)
                ? current.getSolvedCondition().trim().toLowerCase(Locale.ROOT)
                : "";
        if (solved.contains("elder_token_count:half_ic_count")) {
            state.setActiveMysteryGoal(halfIc);
            state.setActiveMysteryProgress(state.getElderTokensOnCurrentMystery());
        } else if (solved.contains("clue_token_count:half_ic_count")) {
            state.setActiveMysteryGoal(halfIc);
            state.setActiveMysteryProgress(state.getClueTokensOnMystery());
        } else if (solved.contains("monster_token_count:half_ic_count")) {
            state.setActiveMysteryGoal(halfIc);
            state.setActiveMysteryProgress(state.getMonsterTokensOnMystery());
        } else if (solved.contains("gate_token_count:half_ic_count")) {
            state.setActiveMysteryGoal(halfIc);
            state.setActiveMysteryProgress(state.getGateTokensOnMystery());
        } else if (solved.contains("defeated:")) {
            state.setActiveMysteryGoal(1);
            int idx = solved.indexOf("defeated:");
            String target = solved.substring(idx + "defeated:".length()).trim();
            state.setActiveMysteryProgress(state.isEpicMonsterDefeated(target) ? 1 : 0);
        } else {
            state.setActiveMysteryGoal(halfIc);
        }
    }

    private String activeMysteryObjectiveRu() {
        if (state == null || state.getActiveMysteryId() == null || state.getActiveMysteryId().isBlank()) {
            return "нет активной тайны";
        }
        String id = state.getActiveMysteryId().trim().toLowerCase(Locale.ROOT);
        if (id.startsWith("final_")) {
            if (isCthulhu()) {
                return "после 3 тайн победить эпического Ктулху в локации 3 (прогресс: " + state.getFinalMysteryProgress() + "/1)";
            }
            if (isShub()) {
                return "победить эпическую Шуб-Ниггурат в Сердце Африки (монстров в локации: " + countActiveMonstersAtLocation(findEpicShubLocationId()) + "/6)";
            }
            if (isYog()) {
                return "пройти особый контакт «Ключ и Врата» в локации с вратами (жетоны Древних на листе: "
                        + state.getElderTokensOnAncientOneSheet() + "/" + Math.max(1, state.getFinalMysteryGoal())
                        + "; врата на листе Йог-Сотота: " + state.getGateTokensOnAncientOneSheet() + "/3)";
            }
            return MysteryRuleEvaluator.finalMysteryObjectiveRu(state.getAncientOneId(), investigatorCount());
        }
        Mystery current = findCurrentMystery();
        String solved = (current != null && current.getSolvedCondition() != null)
                ? current.getSolvedCondition().trim().toLowerCase(Locale.ROOT)
                : "";
        int halfIc = MysteryRuleEvaluator.halfInvestigatorCount(investigatorCount());
        if (solved.contains("elder_token_count:half_ic_count")) {
            String boardTokens = mysteryTokenLocationLabelsRu();
            String suffix = boardTokens.isEmpty() ? "" : "; жетоны на поле: " + boardTokens;
            return "жетоны Древних на тайне: " + state.getElderTokensOnCurrentMystery() + "/" + halfIc + suffix;
        }
        if (solved.contains("clue_token_count:half_ic_count")) {
            return "улики на тайне: " + state.getClueTokensOnMystery() + "/" + halfIc;
        }
        if (solved.contains("monster_token_count:half_ic_count")) {
            return "жетоны монстров на тайне: " + state.getMonsterTokensOnMystery() + "/" + halfIc;
        }
        if (solved.contains("gate_token_count:half_ic_count")) {
            return "жетоны врат на тайне: " + state.getGateTokensOnMystery() + "/" + halfIc;
        }
        if (solved.contains("defeated:")) {
            return "победить эпического монстра (прогресс: " + state.getActiveMysteryProgress() + "/1)";
        }
        return "прогресс: " + state.getActiveMysteryProgress() + "/" + state.getActiveMysteryGoal();
    }

    private String mysteryTokenLocationLabelsRu() {
        if (state == null || state.getMysteryTokenLocations() == null || state.getMysteryTokenLocations().isEmpty()) {
            return "";
        }
        return state.getMysteryTokenLocations().stream()
                .filter(loc -> loc != null && !loc.isBlank())
                .map(this::resolveLocationDisplayNameRu)
                .reduce((a, b) -> a + ", " + b)
                .orElse("");
    }

    private boolean hasActiveMysteryTokenAtLocation(String locationId) {
        if (state == null || locationId == null || state.getActiveMysteryId() == null || state.getMysteryTokenLocations() == null) {
            return false;
        }
        String resolved = resolveBoardLocationId(locationId);
        if (resolved == null || resolved.isBlank()) {
            return false;
        }
        return state.getMysteryTokenLocations().stream()
                .anyMatch(loc -> resolved.equalsIgnoreCase(resolveBoardLocationId(loc)));
    }

    private int cluesNeededForActiveMysteryContact(Mystery current) {
        if (current == null || current.getContact() == null || current.getContact().isBlank()) {
            return 1;
        }
        String contactSpec = current.getContact().trim().toLowerCase(Locale.ROOT);
        if (contactSpec.contains("spend_clues:2") || contactSpec.contains("2&")) {
            return 2;
        }
        if (contactSpec.contains("spend_clue")) {
            return 1;
        }
        return 0;
    }

    private boolean isOptionalSpendCluesAfterMysteryTest(Mystery current, String mysteryId) {
        if (current == null) {
            return false;
        }
        String contactSpec = current.getContact() != null ? current.getContact().trim().toLowerCase(Locale.ROOT) : "";
        String successSpec = current.getOnSuccess() != null ? current.getOnSuccess().trim().toLowerCase(Locale.ROOT) : "";
        boolean hasTest = contactSpec.contains("test:observation") || contactSpec.contains("test:lore");
        if (!hasTest) {
            return false;
        }
        return successSpec.contains("spend_clues:2")
                || successSpec.contains("spend_clue:2")
                || "azathoth_myst01".equalsIgnoreCase(mysteryId)
                || "shub_myst01".equalsIgnoreCase(mysteryId);
    }

    private boolean removeMysteryElderTokenAtLocation(String locationId) {
        List<String> tokenLocs = state.getMysteryTokenLocations();
        if (tokenLocs == null || locationId == null || locationId.isBlank()) {
            return false;
        }
        for (int i = 0; i < tokenLocs.size(); i++) {
            if (locationId.equalsIgnoreCase(resolveBoardLocationId(tokenLocs.get(i)))) {
                tokenLocs.remove(i);
                return true;
            }
        }
        return false;
    }

    private boolean handleMysteryTokenContact(GamePlayer agent, String loc) {
        String resolvedLoc = resolveBoardLocationId(loc);
        Mystery current = findCurrentMystery();
        String mysteryId = state.getActiveMysteryId();
        String title = MysteryRuleEvaluator.mysteryTitleRu(mysteryId);
        String locPrep = formatLocationPrepositionalRu(resolvedLoc);
        StringBuilder notes = new StringBuilder();

        // Determine if skill test is specified by the mystery card (e.g. tunguska:test:observation)
        String contactSpec = current != null && current.getContact() != null ? current.getContact().trim().toLowerCase(Locale.ROOT) : "";
        int cluesNeeded = cluesNeededForActiveMysteryContact(current);
        List<String> hand = agent.getClues();
        int haveClues = hand != null ? hand.size() : 0;
        boolean hasSkillCheck = contactSpec.contains("test:observation") || contactSpec.contains("test:lore") || "special".equals(contactSpec);
        boolean optionalSpend2CluesAfterTest = isOptionalSpendCluesAfterMysteryTest(current, mysteryId);
        if (!hasSkillCheck && cluesNeeded > 0 && haveClues < cluesNeeded) {
            String msg = "Контакт тайны «" + title + "» " + locPrep
                    + ": для размещения жетона Древних на карте нужно потратить " + cluesNeeded
                    + " ул. (у вас: " + haveClues + "). Выберите другой контакт.";
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.appendLog(msg);
            return false;
        }

        boolean passed = true;
        if (contactSpec.contains("test:observation") || "special".equals(contactSpec)) {
            int pool = Math.max(1, resolveSkillDiceFor(agent, "observation"));
            SkillCheckService.SkillCheckResult check = rollSkillCheckForAgent(agent, "observation", pool);
            passed = check.successes() >= 1;
            notes.append("Проверка наблюдения ").append(check.rolls())
                    .append(" (успехов=").append(check.successes()).append(").");
        } else if (contactSpec.contains("test:lore")) {
            int pool = Math.max(1, resolveSkillDiceFor(agent, "lore"));
            SkillCheckService.SkillCheckResult check = rollSkillCheckForAgent(agent, "lore", pool);
            passed = check.successes() >= 1;
            notes.append("Проверка знания ").append(check.rolls())
                    .append(" (успехов=").append(check.successes()).append(").");
        }

        if (!passed) {
            String msg = "Контакт тайны «" + title + "» " + locPrep
                    + ": " + notes + " Провал - жетон остался на поле.";
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.appendLog(msg);
            return true;
        }

        if (optionalSpend2CluesAfterTest) {
            // Per azathoth_myst01 («Семя султана демонов»): passing observation lets the investigator MAY spend 2 clues to place 1 Elder token.
            int cost = 2;
            if (haveClues >= cost) {
                pendingMysterySpendClueOffer = new PendingMysterySpendClueOffer(
                        agent.getId(), resolvedLoc, mysteryId, title, cost, notes.toString().trim());
                return true;
            }
            String msg = "Контакт тайны «" + title + "» " + locPrep
                    + ": " + notes + " Успех! Найден таинственный метеорит, но чтобы положить жетон Древних на карту тайны, нужно потратить "
                    + cost + " улики (у вас: " + haveClues + "). Жетон Древних остался на поле.";
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.appendLog(msg);
            return true;
        }

        if (cluesNeeded > 0 && haveClues < cluesNeeded) {
            String msg = "Контакт тайны «" + title + "» " + locPrep
                    + ": " + notes + " Для размещения жетона Древних на карте нужно потратить " + cluesNeeded
                    + " ул. (у вас: " + haveClues + ").";
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.appendLog(msg);
            return false;
        }

        for (int i = 0; i < cluesNeeded; i++) {
            hand.remove(hand.size() - 1);
        }
        boolean removedBoardLoc = removeMysteryElderTokenAtLocation(resolvedLoc);
        state.addElderTokensOnCurrentMystery(1);
        syncActiveMysteryProgressAndGoal();
        String msg = "Контакт тайны «" + title + "» " + locPrep
                + ": " + notes + " Потрачено улик: " + cluesNeeded + " (осталось " + hand.size() + ")."
                + (removedBoardLoc ? " Жетон Древних перенесён на карту тайны" : " Жетон Древних добавлен на карту тайны")
                + " (" + state.getElderTokensOnCurrentMystery() + "/" + state.getActiveMysteryGoal() + ").";
        state.setLastPrompt(msg);
        state.setLastOutcome(msg);
        state.appendLog(msg);
        return true;
    }

    /**
     * Applies Ancient One card effects when an investigator enters a new board location:
     * <ul>
     *   <li>Cthulhu front ({@code cthulhu1.png}): «Войдя в локацию с жетоном Древних, сыщик теряет 1 рассудок и задержан.»</li>
     *   <li>Cthulhu back ({@code cthulhu2.png}): «Войдя в локацию с жетоном Древних, сыщик задержан, теряет 1 рассудок и кладёт 1 жетон рассудка на этот лист.»</li>
     * </ul>
     */
    private void onInvestigatorEnteredLocation(GamePlayer agent, String destLoc, StringBuilder notes) {
        if (agent == null || destLoc == null || destLoc.isBlank() || !isCthulhu()) {
            return;
        }
        if (!hasBoardElderTokenAtLocation(destLoc)) {
            return;
        }
        boolean awakened = state.isAncientOneAwakened();
        agent.setDelayedToken(true);
        if (agent.getConditionIds() != null && !agent.getConditionIds().contains("condition26")) {
            agent.getConditionIds().add("condition26");
        }
        StringBuilder local = new StringBuilder();
        applySanityDelta(agent, -1, local);
        String locRu = resolveLocationDisplayNameRu(destLoc);
        String msg;
        if (awakened) {
            state.addSanityTokensOnAncientOneSheet(1);
            msg = " Ктулху (Безумие из глубин): войдя в локацию с жетоном Древних (" + locRu
                    + "), сыщик задержан, теряет 1 рассудок и на лист Ктулху положен 1 жетон рассудка (всего: "
                    + state.getSanityTokensOnAncientOneSheet() + ")." + local;
        } else {
            msg = " Ктулху: войдя в локацию с жетоном Древних (" + locRu
                    + "), сыщик теряет 1 рассудок и задержан." + local;
        }
        if (notes != null) {
            notes.append(msg);
        }
        state.appendLog(msg.trim());
    }

    /**
     * Yog-Sothoth awakened Final Mystery contact «Ключ и Врата» ({@code yog2.png}):
     * «Если разгаданы 3 тайны, сыщик, находящийся в локации с вратами, в качестве контакта может бросить вызов Йог-Сототу —
     * вступить в особый контакт „Ключ и Врата“. Если число жетонов Древних на этом листе равно половине [числа сыщиков],
     * последняя тайна разгадана и сыщики побеждают.»
     */
    private void handleKeyAndGateContact(GamePlayer agent, String loc) {
        String resolvedLoc = resolveBoardLocationId(loc);
        String locPrep = formatLocationPrepositionalRu(resolvedLoc);
        String agentName = formatAgentDisplayName(agent.getId());
        int pool = Math.max(1, resolveSkillDiceFor(agent, "lore"));
        SkillCheckService.SkillCheckResult check = rollSkillCheckForAgent(agent, "lore", pool);
        boolean success = check.successes() >= 1;
        int halfIc = Math.max(1, state.getFinalMysteryGoal());
        if (success) {
            state.addElderTokensOnAncientOneSheet(1);
            int count = state.getElderTokensOnAncientOneSheet();
            state.setFinalMysteryProgress(count);
            state.setActiveMysteryProgress(count);
            if (count >= halfIc) {
                state.setFinalMysterySolved(true);
                finishGame("victory", "Особый контакт «Ключ и Врата» " + locPrep + " (" + agentName
                        + ", знание " + check.rolls() + ", успехов=" + check.successes()
                        + "): на лист Йог-Сотота положен жетон Древних (" + count + "/" + halfIc
                        + ")! Последняя тайна «Ключ и Врата» разгадана — сыщики победили!");
                return;
            }
            String msg = "Особый контакт «Ключ и Врата» " + locPrep + " (" + agentName
                    + ", знание " + check.rolls() + ", успехов=" + check.successes()
                    + "): успех! На лист Йог-Сотота положен 1 жетон Древних (" + count + "/" + halfIc + ").";
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.appendLog(msg);
        } else {
            String msg = "Особый контакт «Ключ и Врата» " + locPrep + " (" + agentName
                    + ", знание " + check.rolls() + ", успехов=" + check.successes()
                    + "): провал — жетон Древних не получен.";
            state.setLastPrompt(msg);
            state.setLastOutcome(msg);
            state.appendLog(msg);
        }
    }

    public static String resolveReadablePromptRu(String key) {
        if (key == null || key.isBlank()) {
            return "";
        }
        String trimmed = key.trim();
        return switch (trimmed) {
            case "interaction.encounter.phaseStarted" ->
                    "Фаза действий завершена - фаза контактов (у каждого один контакт, первым ведущий сыщик).";
            case "interaction.action.choose" -> "Выберите следующее действие.";
            case "interaction.action.title" -> "Фаза действий";
            case "interaction.move.selectDestination" -> "Выберите соседнюю локацию для перемещения.";
            case "interaction.move.title" -> "Перемещение";
            case "interaction.contact.choose" -> "Выберите контакт в фазе контактов.";
            case "interaction.contact.invalidChoice" -> "Недоступный вариант контакта.";
            case "interaction.mythos.choose" -> "Выберите вариант в фазе Мифа.";
            case "interaction.conditionAction.choose" -> "Выберите состояние для выполнения особого действия.";
            case "interaction.acquireAsset.choose" -> "Выберите актив из резерва или завершите приобретение.";
            case "interaction.trade.choose" -> "Выберите предмет для обмена с сыщиком в локации.";
            default -> trimmed;
        };
    }

    private void onInvestigatorGainedClueForMystery(GamePlayer agent, StringBuilder notes) {
        Mystery current = findCurrentMystery();
        if (current == null || current.getWhen() == null || current.getWhen().isBlank()) {
            return;
        }
        String when = current.getWhen().trim().toLowerCase(Locale.ROOT);
        if (when.startsWith("gain_clue:")) {
            state.addClueTokensOnMystery(1);
            syncActiveMysteryProgressAndGoal();
            if (notes != null) {
                notes.append(" Тайна «").append(MysteryRuleEvaluator.mysteryTitleRu(state.getActiveMysteryId()))
                        .append("»: отмечена улика (").append(state.getClueTokensOnMystery())
                        .append("/").append(state.getActiveMysteryGoal()).append(").");
            }
        }
    }
}
