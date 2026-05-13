package com.eldritch.investigator;

import com.eldritch.game.LocationService;
import com.eldritch.logic.player.InvestigatorRuntime;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Fills {@link InvestigatorRuntime#getLocation()} and {@link InvestigatorRuntime#getHomeCity()} from
 * {@code investigators.properties} ({@code investigator*.location}) and {@link LocationService}.
 */
@Service
public class AgentInvestigatorLocationService {

    private final InvestigatorService investigatorService;
    private final LocationService locationService;

    public AgentInvestigatorLocationService(InvestigatorService investigatorService, LocationService locationService) {
        this.investigatorService = investigatorService;
        this.locationService = locationService;
    }

    public void applyStartingLocationFromInvestigator(InvestigatorRuntime agent) {
        if (agent.getInvestigatorId() == null || agent.getInvestigatorId().isBlank()) {
            return;
        }
        Optional<InvestigatorTemplate> template = investigatorService.getInvestigators().stream()
                .filter(t -> t.getId().equals(agent.getInvestigatorId()))
                .findFirst();
        if (template.isEmpty()) {
            return;
        }
        String raw = template.get().getLocation();
        if (raw != null && !raw.isBlank()) {
            String resolved = locationService.resolveBoardLocationId(raw);
            if (agent.getHomeCity() == null || agent.getHomeCity().isBlank()) {
                agent.setHomeCity(resolved);
            }
            if (agent.getLocation() == null || agent.getLocation().isBlank()) {
                agent.setLocation(resolved);
            }
        }
        applyStatsFromTemplateIfMissing(agent, template.get());
    }

    private void applyStatsFromTemplateIfMissing(InvestigatorRuntime agent, InvestigatorTemplate t) {
        int mh = t.getMaxHealth();
        int ms = t.getMaxSanity();

        if (agent.getMaxHealth() <= 0) {
            agent.setMaxHealth(mh);
        }
        if (agent.getMaxSanity() <= 0) {
            agent.setMaxSanity(ms);
        }
        if (agent.getCurrentHealth() <= 0) {
            agent.setCurrentHealth(agent.getMaxHealth() > 0 ? agent.getMaxHealth() : mh);
        }
        if (agent.getCurrentSanity() <= 0) {
            agent.setCurrentSanity(agent.getMaxSanity() > 0 ? agent.getMaxSanity() : ms);
        }
    }
}
