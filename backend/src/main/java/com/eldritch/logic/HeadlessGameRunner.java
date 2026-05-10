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
import com.eldritch.lobby.EhAgent;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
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
            SkillCheckService skillCheckService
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
    }

    public SimulationSummary runSimulation(Mode mode, int maxSteps) {
        return runSimulation(mode, maxSteps, true);
    }

    public SimulationSummary runSimulation(Mode mode, int maxSteps, boolean verbose) {
        List<InvestigatorTemplate> templates = investigatorService.getInvestigators();
        if (templates.size() < 2) {
            throw new IllegalStateException("Need at least two investigators to run headless simulation");
        }

        List<EhAgent> agents = new ArrayList<>();
        EhAgent first;
        if (mode == Mode.HUMAN_VS_BOT) {
            first = new ConsoleHumanAgent("human-1", "Human");
        } else {
            first = new BotAgent("bot-1", "Bot One");
        }
        BotAgent bot2 = new BotAgent("bot-2", "Bot Two");
        first.setInvestigatorId(templates.get(0).getId());
        bot2.setInvestigatorId(templates.get(1).getId());
        locationBootstrap.applyStartingLocationFromInvestigator(first);
        locationBootstrap.applyStartingLocationFromInvestigator(bot2);
        agents.add(first);
        agents.add(bot2);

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
        logic.init();

        if (verbose) {
            System.out.println("=== Headless EH Simulation Start ===");
            System.out.println("Mode: " + mode);
            System.out.println("Players: " + first.getNickname() + " (" + first.getInvestigatorId() + ") vs "
                    + bot2.getNickname() + " (" + bot2.getInvestigatorId() + ")");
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
                    EhAgent agent = agents.stream()
                            .filter(a -> a.getId().equals(decision.getAgentId()))
                            .findFirst()
                            .orElse(null);
                    if (agent == null) {
                        logic.applyAgentAnswer(decision.getAgentId(), null);
                        break;
                    }
                    String answer = agent.interract(decision.getInterraction())
                            .orTimeout(1, TimeUnit.SECONDS)
                            .exceptionally(ex -> "")
                            .join();
                    logic.applyAgentAnswer(agent.getId(), answer);
                    if (verbose) {
                        System.out.println("step=" + steps
                                + " round=" + state.getRoundNumber()
                                + " active=" + state.getActiveAgentId()
                                + " answer=" + answer
                                + " prompt=" + state.getLastPrompt());
                    }
                }
                case AUTO_PROGRESS -> {
                    // no-op in headless MVP
                }
                case GAME_OVER -> {
                    if (verbose) {
                        System.out.println("Game over signal received.");
                    }
                }
            }
        }
        if (verbose) {
            System.out.println("=== Headless EH Simulation End ===");
            System.out.println("steps=" + steps + ", round=" + state.getRoundNumber() + ", status=" + state.getStatus());
        }
        return new SimulationSummary(steps, state.getRoundNumber(), state.getStatus(), state.getGameResult());
    }

    public void runTwoBotSimulation(int maxSteps) {
        runSimulation(Mode.BOT_VS_BOT, maxSteps);
    }
}

