package com.eldritch.lobby;

import com.eldritch.ability.combat.CombatResolver;
import com.eldritch.ability.runtime.AbilityRuntime;
import com.eldritch.ability.rule.AbilityRuleService;
import com.eldritch.ancientone.AncientOneService;
import com.eldritch.game.*;
import com.eldritch.investigator.AgentInvestigatorLocationService;
import com.eldritch.investigator.InvestigatorService;
import com.eldritch.logic.ActionAvailabilityService;
import com.eldritch.logic.CombatEncounterService;
import com.eldritch.logic.EhLogic;
import com.eldritch.logic.EhState;
import com.eldritch.logic.SkillCheckService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class EhServerFactory {
    private final SimpMessagingTemplate messagingTemplate;
    private final EldritchAgentsProperties agentSettings;
    private final AgentInvestigatorLocationService agentInvestigatorLocationService;

    private AncientOneService ancientOneService;
    private ArtifactService artifactService;
    private AssetService assetService;
    private ClueService clueService;
    private ConditionService conditionService;
    private InvestigatorService investigatorService;
    private LocationService locationService;
    private MonsterService monsterService;
    private MysteryService mysteryService;
    private MythosService mythosService;
    private PortalService portalService;
    private SpellService spellService;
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

    @Autowired
    public EhServerFactory(
            SimpMessagingTemplate messagingTemplate,
            EldritchAgentsProperties agentSettings,
            AgentInvestigatorLocationService agentInvestigatorLocationService,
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
        this.messagingTemplate = messagingTemplate;
        this.agentSettings = agentSettings;
        this.agentInvestigatorLocationService = agentInvestigatorLocationService;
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

    public EhServer createServer(String lobbyId) {
        EhState state = new EhState();
        List<EhAgent> agents = new ArrayList<>();

        EhLogic ehLogic = new EhLogic(
                null, // server will be set after creation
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

        int actionTimeoutMs = Math.multiplyExact(agentSettings.getActionTimeoutSeconds(), 1000);
        EhServer server = new EhServer(
                messagingTemplate,
                lobbyId,
                agents,
                actionTimeoutMs,
                agentSettings.getDefaultLocation(),
                agentSettings.getDefaultHomeCity(),
                agentInvestigatorLocationService);
        ehLogic.setServer(server);
        ehLogic.setAbilityRuntime(abilityRuntime);
        ehLogic.setCombatResolver(combatResolver);
        ehLogic.setAbilityRuleService(abilityRuleService);
        ehLogic.setActionAvailabilityService(actionAvailabilityService);
        ehLogic.setSkillCheckService(skillCheckService);
        ehLogic.setSearchContactService(searchContactService);
        ehLogic.setSearchContactRuleService(searchContactRuleService);
        ehLogic.setContactDeckService(contactDeckService);
        ehLogic.setLocationContactRuleService(locationContactRuleService);
        ehLogic.setCombatEncounterService(combatEncounterService);
        ehLogic.setMythosResolver(mythosResolver);
        ehLogic.setMythosTextExecutor(new MythosTextExecutor());
        ehLogic.setReckoningExecutor(new ReckoningExecutor());
        server.setEhLogic(ehLogic);

        return server;
    }
}