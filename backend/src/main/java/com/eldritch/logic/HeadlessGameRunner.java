package com.eldritch.logic;

import com.eldritch.ability.combat.CombatResolver;
import com.eldritch.ability.runtime.AbilityRuntime;
import com.eldritch.ability.rule.AbilityRuleService;
import com.eldritch.ancientone.AncientOneService;
import com.eldritch.game.*;
import com.eldritch.investigator.AgentInvestigatorLocationService;
import com.eldritch.investigator.InvestigatorService;
import com.eldritch.investigator.InvestigatorTemplate;
import com.eldritch.lobby.BotAgent;
import com.eldritch.lobby.ConsoleHumanAgent;
import com.eldritch.logic.player.GamePlayer;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Backend-only simulation runner for EH gameplay loop.
 *
 * This runner intentionally does not use WebSocket/UI classes. It drives the same
 * {@link EhLogic} decision cycle and lets injected bot agents pick from offered options.
 */
@Service
public class HeadlessGameRunner {
    public enum Mode {
        BOT_VS_BOT,
        /** One human at the console; no other investigators in the session. */
        HUMAN_SOLO,
        HUMAN_VS_BOT
    }
    public record SimulationSummary(int stepsPlayed, int roundNumber, EhStatus status, String gameResult) {}

    private final AncientOneService ancientOneService;
    private final ArtifactService artifactService;
    private final AssetService assetService;
    private final ClueService clueService;
    private final ConditionService conditionService;
    private final InvestigatorService investigatorService;
    private final LocationService locationService;
    private final MonsterService monsterService;
    private final MysteryService mysteryService;
    private final MythosService mythosService;
    private final PortalService portalService;
    private final SpellService spellService;
    private final AgentInvestigatorLocationService locationBootstrap;
    private final AbilityRuntime abilityRuntime;
    private final CombatResolver combatResolver;
    private final AbilityRuleService abilityRuleService;
    private final ActionAvailabilityService actionAvailabilityService;
    private final SkillCheckService skillCheckService;
    private final SearchContactService searchContactService;
    private final SearchContactRuleService searchContactRuleService;
    private final ContactDeckService contactDeckService;
    private final LocationContactRuleService locationContactRuleService;
    private final CombatEncounterService combatEncounterService;
    private final MythosResolver mythosResolver;

    public HeadlessGameRunner(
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
            SpellService spellService,
            AgentInvestigatorLocationService locationBootstrap,
            AbilityRuntime abilityRuntime,
            CombatResolver combatResolver,
            AbilityRuleService abilityRuleService,
            ActionAvailabilityService actionAvailabilityService,
            SkillCheckService skillCheckService,
            SearchContactService searchContactService,
            SearchContactRuleService searchContactRuleService,
            ContactDeckService contactDeckService,
            LocationContactRuleService locationContactRuleService,
            CombatEncounterService combatEncounterService,
            MythosResolver mythosResolver
    ) {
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
        this.locationBootstrap = locationBootstrap;
        this.abilityRuntime = abilityRuntime;
        this.combatResolver = combatResolver;
        this.abilityRuleService = abilityRuleService;
        this.actionAvailabilityService = actionAvailabilityService;
        this.skillCheckService = skillCheckService;
        this.searchContactService = searchContactService;
        this.searchContactRuleService = searchContactRuleService;
        this.contactDeckService = contactDeckService;
        this.locationContactRuleService = locationContactRuleService;
        this.combatEncounterService = combatEncounterService;
        this.mythosResolver = mythosResolver;
    }

    public SimulationSummary runSimulation(Mode mode, int maxSteps) {
        return runSimulation(mode, maxSteps, true, null);
    }

    public SimulationSummary runSimulation(Mode mode, int maxSteps, boolean verbose) {
        return runSimulation(mode, maxSteps, verbose, null);
    }

    public SimulationSummary runSimulation(Mode mode, int maxSteps, boolean verbose, String ancientOneId) {
        List<InvestigatorTemplate> templates = investigatorService.getInvestigators();
        if (templates.isEmpty()) {
            throw new IllegalStateException("Need at least one investigator template to run headless simulation");
        }
        if (mode != Mode.HUMAN_SOLO && templates.size() < 2) {
            throw new IllegalStateException("Need at least two investigator templates for this mode");
        }

        List<GamePlayer> agents = new ArrayList<>();
        GamePlayer first;
        if (mode == Mode.HUMAN_VS_BOT || mode == Mode.HUMAN_SOLO) {
            first = new ConsoleHumanAgent("human-1", "Human");
        } else {
            first = new BotAgent("bot-1", "Bot One");
        }
        first.setInvestigatorId(templates.get(0).getId());
        locationBootstrap.applyStartingLocationFromInvestigator(first);
        agents.add(first);
        if (mode != Mode.HUMAN_SOLO) {
            BotAgent bot2 = new BotAgent("bot-2", "Bot Two");
            bot2.setInvestigatorId(templates.get(1).getId());
            locationBootstrap.applyStartingLocationFromInvestigator(bot2);
            agents.add(bot2);
        }

        EhState state = new EhState();
        EhLogic logic = new EhLogic(
                null,
                state,
                agents,
                ancientOneService,
                artifactService,
                assetService,
                clueService,
                conditionService,
                investigatorService,
                locationService,
                monsterService,
                mysteryService,
                mythosService,
                portalService,
                spellService
        );
        logic.setAbilityRuntime(abilityRuntime);
        logic.setCombatResolver(combatResolver);
        logic.setAbilityRuleService(abilityRuleService);
        logic.setActionAvailabilityService(actionAvailabilityService);
        logic.setSkillCheckService(skillCheckService);
        logic.setSearchContactService(searchContactService);
        if (searchContactRuleService != null) {
            searchContactRuleService.setLocale(Locale.forLanguageTag("ru"));
        }
        if (locationContactRuleService != null) {
            locationContactRuleService.setLocale(Locale.forLanguageTag("ru"));
        }
        logic.setSearchContactRuleService(searchContactRuleService);
        logic.setContactDeckService(contactDeckService);
        logic.setLocationContactRuleService(locationContactRuleService);
        logic.setCombatEncounterService(combatEncounterService);
        logic.setMythosResolver(mythosResolver);
        logic.setMythosTextExecutor(new MythosTextExecutor());
        logic.setReckoningExecutor(new ReckoningExecutor());
        if (ancientOneId != null && !ancientOneId.isBlank()) {
            logic.setGameStartConfig(new GameStartConfig(ancientOneId.trim().toLowerCase(Locale.ROOT), false));
        }
        logic.init();

        if (verbose) {
            System.out.println("=== Запуск партии Eldritch Horror (headless) ===");
            System.out.println("Режим: " + mode
                    + " | Древний: " + MysteryRuleEvaluator.ancientOneTitleRu(state.getAncientOneId())
                    + " (" + state.getAncientOneId() + ", безысходность=" + state.getDoom() + "/" + state.getMaxDoom() + ")");
            if (mode == Mode.HUMAN_SOLO) {
                System.out.println(
                        "Игроки: соло - " + first.getNickname() + " (" + first.getInvestigatorId() + ")");
            } else {
                GamePlayer second = agents.get(1);
                System.out.println("Игроки: " + first.getNickname() + " (" + first.getInvestigatorId() + ") vs "
                        + second.getNickname() + " (" + second.getInvestigatorId() + ")");
            }
        }
        int steps = 0;
        while (logic.inProgress() && steps < Math.max(1, maxSteps)) {
            steps++;
            EhDecision decision = logic.decideNextStep();
            if (decision == null) {
                continue;
            }
            switch (decision.getType()) {
                case WAIT_FOR_INPUT -> {
                    GamePlayer agent = agents.stream()
                            .filter(a -> a.getId().equals(decision.getAgentId()))
                            .findFirst()
                            .orElse(null);
                    if (agent == null) {
                        logic.applyAgentAnswer(decision.getAgentId(), null);
                        break;
                    }
                    String answer;
                    if (agent instanceof ConsoleHumanAgent || agent instanceof BotAgent) {
                        answer = agent.requestInteraction(decision.getInterraction()).join();
                    } else {
                        answer = agent.requestInteraction(decision.getInterraction())
                                .orTimeout(1, TimeUnit.SECONDS)
                                .exceptionally(ex -> "")
                                .join();
                    }
                    logic.applyAgentAnswer(agent.getId(), answer);
                    if (verbose) {
                        String resolvedPrompt = state.getLastPrompt();
                        if (resolvedPrompt != null && resolvedPrompt.startsWith("interaction.")) {
                            resolvedPrompt = resolveReadablePrompt(resolvedPrompt);
                        }
                        System.out.println("step=" + steps
                                + " round=" + state.getRoundNumber()
                                + " active=" + state.getActiveAgentId()
                                + " answer=" + answer
                                + " prompt=" + safeConsoleText(resolvedPrompt));
                    }
                }
                case AUTO_PROGRESS -> {
                    // no-op in headless MVP
                }
                case GAME_OVER -> {
                    if (verbose) {
                        System.out.println("Сигнал завершения игры получен.");
                    }
                }
            }
        }
        if (verbose) {
            System.out.println("=== Партия завершена ===");
            String resultRu = "victory".equalsIgnoreCase(state.getGameResult())
                    ? "победа"
                    : ("defeat".equalsIgnoreCase(state.getGameResult()) ? "поражение" : String.valueOf(state.getGameResult()));
            System.out.println("steps=" + steps
                    + ", round=" + state.getRoundNumber()
                    + ", status=" + state.getStatus()
                    + ", result=" + state.getGameResult() + " (" + resultRu + ")");
            if (state.getGameEndReasonRu() != null && !state.getGameEndReasonRu().isBlank()) {
                System.out.println("Причина: " + safeConsoleText(state.getGameEndReasonRu()));
            }
            if (state.getLastPrompt() != null && !state.getLastPrompt().isBlank()) {
                System.out.println("Итог: " + safeConsoleText(state.getLastPrompt()));
            }
            List<String> log = state.getGameLog();
            if (log != null && !log.isEmpty()) {
                int from = Math.max(0, log.size() - 8);
                System.out.println("Последние события:");
                for (int i = from; i < log.size(); i++) {
                    System.out.println("  - " + safeConsoleText(log.get(i)));
                }
            }
        }
        return new SimulationSummary(steps, state.getRoundNumber(), state.getStatus(), state.getGameResult());
    }

    private static String safeConsoleText(String text) {
        if (text == null) {
            return null;
        }
        return text
                .replace('\u2014', '-')
                .replace('\u2013', '-')
                .replace('\u2212', '-')
                .replace('\u2192', '>')
                .replace('\u00AB', '"')
                .replace('\u00BB', '"');
    }

    private static String resolveReadablePrompt(String key) {
        return EhLogic.resolveReadablePromptRu(key);
    }

    public void runTwoBotSimulation(int maxSteps) {
        runSimulation(Mode.BOT_VS_BOT, maxSteps);
    }
}

