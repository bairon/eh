package com.eldritch.logic;

import com.eldritch.ability.combat.CombatResolver;
import com.eldritch.ability.rule.AbilityRuleService;
import com.eldritch.ability.runtime.AbilityRuntime;
import com.eldritch.ability.runtime.EffectRegistry;
import com.eldritch.ability.runtime.StateApplier;
import com.eldritch.ability.runtime.TriggerEngine;
import com.eldritch.ability.runtime.executors.DiscardConditionOnFacesExecutor;
import com.eldritch.ability.runtime.executors.GrantRerollExecutor;
import com.eldritch.ability.runtime.executors.ModifyMonsterDamageExecutor;
import com.eldritch.ability.runtime.executors.ModifyMonsterHorrorExecutor;
import com.eldritch.ability.runtime.executors.ModifySkillPoolExecutor;
import com.eldritch.ability.runtime.executors.MoveEntityExecutor;
import com.eldritch.ability.runtime.executors.SetSuccessFacesExecutor;
import com.eldritch.ancientone.AncientOne;
import com.eldritch.ancientone.AncientOneService;
import com.eldritch.game.ArtifactService;
import com.eldritch.game.AssetService;
import com.eldritch.game.ClueService;
import com.eldritch.game.ConditionService;
import com.eldritch.game.LocationService;
import com.eldritch.game.MonsterService;
import com.eldritch.game.MysteryService;
import com.eldritch.game.MythosService;
import com.eldritch.game.PortalService;
import com.eldritch.game.SearchContactRuleService;
import com.eldritch.game.SearchContactService;
import com.eldritch.game.SpellService;
import com.eldritch.investigator.AgentInvestigatorLocationService;
import com.eldritch.investigator.InvestigatorService;
import com.eldritch.investigator.InvestigatorTemplate;
import com.eldritch.lobby.BotAgent;
import com.eldritch.lobby.EhAgent;
import com.eldritch.lobby.EhServer;
import com.eldritch.logic.player.GamePlayer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RandomServerInitializationTest {
    private static final Pattern OR_SPLIT = Pattern.compile("\\|\\||\\|");

    @Test
    void createsServerWithRandomInvestigatorsAndAncientAndPrintsInitializedState() {
        SecureRandom random = new SecureRandom();

        InvestigatorService investigatorService = new InvestigatorService();
        LocationService locationService = new LocationService();
        AgentInvestigatorLocationService locationBootstrap = new AgentInvestigatorLocationService(investigatorService, locationService);
        AncientOneService ancientOneService = new AncientOneService();

        List<InvestigatorTemplate> investigators = investigatorService.getInvestigators();
        int i1 = random.nextInt(investigators.size());
        int i2;
        do {
            i2 = random.nextInt(investigators.size());
        } while (i2 == i1);

        InvestigatorTemplate first = investigators.get(i1);
        InvestigatorTemplate second = investigators.get(i2);

        List<AncientOne> ancients = ancientOneService.getAncientOnes();
        AncientOne selectedAncient = ancients.get(random.nextInt(ancients.size()));

        List<EhAgent> agents = new ArrayList<>();
        BotAgent a1 = new BotAgent("bot-a", "Bot A");
        BotAgent a2 = new BotAgent("bot-b", "Bot B");
        a1.setInvestigatorId(first.getId());
        a2.setInvestigatorId(second.getId());
        locationBootstrap.applyStartingLocationFromInvestigator(a1);
        locationBootstrap.applyStartingLocationFromInvestigator(a2);
        agents.add(a1);
        agents.add(a2);

        EhState state = new EhState();
        EhServer server = new EhServer(
                null,
                "test-lobby",
                agents,
                1000,
                null,
                null,
                locationBootstrap
        );

        EhLogic logic = new EhLogic(
                server,
                state,
                agents,
                ancientOneService,
                new ArtifactService(),
                new AssetService(),
                new ClueService(),
                new ConditionService(),
                investigatorService,
                locationService,
                new MonsterService(),
                new MysteryService(),
                new MythosService(),
                new PortalService(),
                new SpellService()
        );
        logic.setAbilityRuntime(createRuntime());
        logic.setCombatResolver(new CombatResolver(logic.getAbilityRuntime()));
        logic.setAbilityRuleService(createRuleService());
        logic.setActionAvailabilityService(new ActionAvailabilityService());
        logic.setSkillCheckService(new SkillCheckService());
        logic.setSearchContactService(new SearchContactService());
        logic.setSearchContactRuleService(new SearchContactRuleService());
        logic.setGameStartConfig(new GameStartConfig(selectedAncient.getId(), false));
        server.setEhLogic(logic);

        logic.init();

        System.out.println("=== Random Server Initialization Snapshot ===");
        System.out.println("Ancient: " + state.getAncientOneId() + ", doom=" + state.getDoom() + "/" + state.getMaxDoom());
        System.out.println("Investigators: " + first.getId() + " @ " + a1.getLocation() + ", " + second.getId() + " @ " + a2.getLocation());
        System.out.println(" - " + first.getId() + " start assets=" + a1.getAssets() + ", spells=" + a1.getSpells() + ", clues=" + a1.getClues());
        System.out.println(" - " + second.getId() + " start assets=" + a2.getAssets() + ", spells=" + a2.getSpells() + ", clues=" + a2.getClues());
        System.out.println("Reserve assets: " + state.getReserveAssetIds());
        System.out.println("Expedition location: " + state.getCurrentExpeditionLocation());
        System.out.println("Current mystery: " + state.getActiveMysteryId()
                + " progress=" + state.getActiveMysteryProgress() + "/" + state.getActiveMysteryGoal());
        System.out.println("Visible portals=" + state.getVisiblePortals().size() + ", clues=" + state.getVisibleClues().size());
        System.out.println("Mythos deck remaining: " + state.getMythosDeckRemaining());
        System.out.println("=== End Snapshot ===");

        assertEquals(EhStatus.ONGOING, state.getStatus());
        assertEquals(selectedAncient.getId(), state.getAncientOneId());
        assertNotNull(state.getActiveMysteryId());
        assertTrue(state.getMythosDeckRemaining() > 0);
        assertTrue(state.getReserveAssetIds().size() >= 1 && state.getReserveAssetIds().size() <= 4,
                "reserve size=" + state.getReserveAssetIds().size());
        assertLoadoutMatchesTemplate(first, a1);
        assertLoadoutMatchesTemplate(second, a2);
    }

    private static AbilityRuntime createRuntime() {
        AbilityRuleService ruleService = createRuleService();
        return new AbilityRuntime(new TriggerEngine(ruleService, createRegistry()), new StateApplier());
    }

    private static AbilityRuleService createRuleService() {
        AbilityRuleService ruleService = new AbilityRuleService(
                new ObjectMapper(),
                new PathMatchingResourcePatternResolver(),
                createRegistry(),
                "classpath*:ability-rules/**/*.json");
        ruleService.load();
        return ruleService;
    }

    private static EffectRegistry createRegistry() {
        EffectRegistry registry = new EffectRegistry();
        registry.register(List.of(
                new ModifyMonsterHorrorExecutor(),
                new ModifyMonsterDamageExecutor(),
                new ModifySkillPoolExecutor(),
                new GrantRerollExecutor(),
                new MoveEntityExecutor(),
                new SetSuccessFacesExecutor(),
                new DiscardConditionOnFacesExecutor()
        ));
        return registry;
    }

    private static void assertLoadoutMatchesTemplate(InvestigatorTemplate template, GamePlayer agent) {
        assertPropertyMatches(template.getAssets(), agent.getAssets(), "assets", template.getId());
        assertPropertyMatches(template.getSpells(), agent.getSpells(), "spells", template.getId());
        assertPropertyMatches(template.getClues(), agent.getClues(), "clues", template.getId());
    }

    private static void assertPropertyMatches(String raw, List<String> actual, String property, String investigatorId) {
        if (raw == null || raw.isBlank()) {
            assertTrue(actual.isEmpty(), investigatorId + " expected empty " + property + " but got " + actual);
            return;
        }

        String[] andGroups = raw.split(",");
        int expectedItems = 0;
        for (String andGroup : andGroups) {
            if (andGroup == null || andGroup.isBlank()) {
                continue;
            }
            List<String> alternatives = splitAlternatives(andGroup);
            if (alternatives.isEmpty()) {
                continue;
            }
            expectedItems++;
            boolean matchesAny = actual.stream().anyMatch(alternatives::contains);
            assertTrue(matchesAny,
                    investigatorId + " expected one of " + alternatives + " in " + property + " but got " + actual);
        }
        assertEquals(expectedItems, actual.size(),
                investigatorId + " expected " + expectedItems + " " + property + " item(s) but got " + actual);
    }

    private static List<String> splitAlternatives(String rawGroup) {
        List<String> out = new ArrayList<>();
        String[] options = OR_SPLIT.split(rawGroup);
        for (String option : options) {
            if (option == null) {
                continue;
            }
            String normalized = option.trim();
            if (!normalized.isBlank()) {
                out.add(normalized);
            }
        }
        return out;
    }
}

