package com.eldritch.logic;

import com.eldritch.ability.combat.CombatResolver;
import com.eldritch.ability.rule.AbilityRuleService;
import com.eldritch.ability.runtime.AbilityRuntime;
import com.eldritch.ability.runtime.EffectRegistry;
import com.eldritch.ability.runtime.StateApplier;
import com.eldritch.ability.runtime.TriggerEngine;
import com.eldritch.ability.runtime.executors.*;
import com.eldritch.ancientone.AncientOne;
import com.eldritch.ancientone.AncientOneService;
import com.eldritch.game.*;
import com.eldritch.investigator.AgentInvestigatorLocationService;
import com.eldritch.investigator.InvestigatorService;
import com.eldritch.lobby.EhAgent;
import com.eldritch.lobby.EhLobby;
import com.eldritch.lobby.EhLobbyController;
import com.eldritch.lobby.EhLobbyFactory;
import com.eldritch.lobby.EhLobbyManager;
import com.eldritch.lobby.EhServer;
import com.eldritch.lobby.EhServerFactory;
import com.eldritch.lobby.EldritchAgentsProperties;
import com.eldritch.security.CustomAuthenticationProvider;
import com.eldritch.user.UserRepository;
import com.eldritch.user.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class Stage1CoreStabilityTest {

    @Test
    void depoConstructorDoesNotMutateCallerLists() {
        List<Portal> portals = new ArrayList<>(new PortalService().getPortals());
        List<String> originalOrder = portals.stream().map(Portal::getCityId).toList();

        new Depo(portals, Collections.emptyList(), Collections.emptyList(), Collections.emptyList());

        List<String> afterOrder = portals.stream().map(Portal::getCityId).toList();
        assertEquals(originalOrder, afterOrder, "Depo must copy input lists before shuffling");
    }

    @Test
    void monsterToughnessScalesWithInvestigatorCountForEpicMonsters() {
        MonsterService monsterService = new MonsterService();
        Monster cthulhu = monsterService.findById("monster01");
        assertNotNull(cthulhu);
        assertTrue(cthulhu.isToughnessScalesWithInvestigators());
        // monster01 (epic_cthulhu) has toughnessbase=investigators_count, toughnessmodifier=3 -> 2 players + 3 = 5
        assertEquals(5, cthulhu.calculateToughness(2));
        assertEquals(4, cthulhu.calculateToughness(1));
    }

    @Test
    void spawnBoardMonsterComputesEpicMonsterToughnessAndFindsEpicMonsters() {
        AncientOneService ancientOneService = new AncientOneService();
        MonsterService monsterService = new MonsterService();
        LocationService locationService = new LocationService();
        InvestigatorService investigatorService = new InvestigatorService();

        List<EhAgent> agents = List.of(
                new com.eldritch.lobby.BotAgent("p1", "P1"),
                new com.eldritch.lobby.BotAgent("p2", "P2"),
                new com.eldritch.lobby.BotAgent("p3", "P3")
        );
        agents.get(0).setInvestigatorId("jim");
        agents.get(1).setInvestigatorId("diana");
        agents.get(2).setInvestigatorId("mark");

        EhState state = new EhState();
        EhLogic logic = new EhLogic(
                null,
                state,
                agents,
                ancientOneService,
                new ArtifactService(),
                new AssetService(),
                new ClueService(),
                new ConditionService(),
                investigatorService,
                locationService,
                monsterService,
                new MysteryService(),
                new MythosService(),
                new PortalService(),
                new SpellService()
        );

        // Spawn epic Cthulhu (monster01, investigators_count + 3) with 3 investigators -> toughness must be 6, not 1!
        logic.spawnBoardMonster("arkham", "monster01", 3);
        assertEquals(1, state.getBoardMonsters().size());
        assertEquals(6, state.getBoardMonsters().get(0).getRemainingToughness());

        // Spawn Zombie Horde (monster09, flat 5) -> toughness must be 5
        logic.spawnBoardMonster("london", "monster09", 3);
        assertEquals(2, state.getBoardMonsters().size());
        assertEquals(5, state.getBoardMonsters().get(1).getRemainingToughness());
    }

    @Test
    void ancientOnesLoadCultistsProfile() {
        AncientOneService service = new AncientOneService();
        AncientOne cthulhu = service.findById("cthulhu").orElseThrow();
        assertNotNull(cthulhu.getCultistsProfile());
        assertEquals(-1, cthulhu.getCultistsProfile().strength());
        assertEquals(1, cthulhu.getCultistsProfile().horror());
        assertEquals(1, cthulhu.getCultistsProfile().damage());
        assertEquals(1, cthulhu.getCultistsProfile().toughness());
    }

    @Test
    void condition25CurseRuleMatchesActualConditionId() {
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
        AbilityRuleService rules = new AbilityRuleService(
                new ObjectMapper(),
                new PathMatchingResourcePatternResolver(),
                registry,
                "classpath*:ability-rules/**/*.json");
        rules.load();
        AbilityRuntime runtime = new AbilityRuntime(new TriggerEngine(rules, registry), new StateApplier());
        SkillCheckService service = new SkillCheckService();

        Random rngRoll4 = new Random() {
            @Override
            public int nextInt(int bound) {
                return Math.min(bound - 1, 3); // rolls 4
            }
        };
        SkillCheckService.SkillCheckResult result = service.rollWithRuntime(
                "jim", "will", 1, List.of("condition25"), runtime, rngRoll4);
        assertEquals(0, result.successes());
        assertTrue(result.successFaces().contains(6));
        assertFalse(result.successFaces().contains(5));
        assertTrue(result.discardedConditions().contains("condition25"),
                "discardedConditions must contain actual conditionId 'condition25': " + result.discardedConditions());
    }

    @Test
    void mysteryServiceHandlesNullAncientOneWithoutNpe() {
        MysteryService service = new MysteryService();
        assertTrue(service.getMysteriesForAncientOne(null).isEmpty());
        assertTrue(service.getMysteriesForAncientOne("").isEmpty());
    }

    @Test
    void lobbyControllerReturnsUnauthorizedInsteadOfNpeWhenUnauthenticated() {
        SimpMessagingTemplate messaging = mock(SimpMessagingTemplate.class);
        EldritchAgentsProperties props = new EldritchAgentsProperties();
        AgentInvestigatorLocationService locBootstrap = new AgentInvestigatorLocationService(
                new InvestigatorService(), new LocationService());
        AbilityRuntime runtime = new AbilityRuntime(null, new StateApplier());
        CombatResolver resolver = new CombatResolver(runtime);
        AbilityRuleService rules = new AbilityRuleService(
                new ObjectMapper(), new PathMatchingResourcePatternResolver(), new EffectRegistry(),
                "classpath*:ability-rules/**/*.json");
        EhServerFactory serverFactory = new EhServerFactory(
                messaging, props, locBootstrap,
                new AncientOneService(), new ArtifactService(), new AssetService(),
                new ClueService(), new ConditionService(), new InvestigatorService(),
                new LocationService(), new MonsterService(), new MysteryService(),
                new MythosService(), new PortalService(), new SpellService(),
                runtime, resolver, rules, new ActionAvailabilityService(),
                new SkillCheckService(), new SearchContactService(),
                new SearchContactRuleService(), new ContactDeckService(),
                new LocationContactRuleService(),
                new CombatEncounterService(new MonsterService(), new InvestigatorService(), resolver, runtime, new SkillCheckService()),
                new MythosResolver(new MythosReferenceService())
        );
        EhLobbyFactory lobbyFactory = new EhLobbyFactory(messaging, serverFactory);
        EhLobbyManager manager = new EhLobbyManager(lobbyFactory);
        UserService userService = new UserService();
        EhLobbyController controller = new EhLobbyController(manager, messaging, userService);

        MockHttpSession anonSession = new MockHttpSession();
        assertEquals(HttpStatus.UNAUTHORIZED, controller.join(java.util.Map.of("lobbyId", "x"), anonSession).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, controller.leave(anonSession).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, controller.kick(java.util.Map.of("kickUserId", "y"), anonSession).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, controller.start(anonSession).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, controller.gameState(anonSession).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, controller.answer(java.util.Map.of("interactionId", "i", "answer", "a"), anonSession).getStatusCode());
    }

    @Test
    void ehServerNullSafetyAndCleanStop() {
        AgentInvestigatorLocationService locBootstrap = new AgentInvestigatorLocationService(
                new InvestigatorService(), new LocationService());
        List<EhAgent> agents = new ArrayList<>();
        EhServer server = new EhServer(null, "lobby-1", agents, 1000, null, null, locBootstrap);
        assertFalse(server.isStarted());
        assertFalse(server.isRunning());
        assertEquals(EhStatus.LOBBY, server.getStatus());
        assertDoesNotThrow(server::stopServer);
    }
}
