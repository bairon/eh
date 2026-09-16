package com.eldritch.game;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Resolves a mythos card per EH rules: only printed icons, in order, then text effect.
 */
@Service
public class MythosResolver {

    private final MythosReferenceService referenceService;

    public MythosResolver(MythosReferenceService referenceService) {
        this.referenceService = referenceService;
    }

    public List<String> resolve(Mythos card, MythosResolutionBridge bridge) {
        if (card == null || bridge == null) {
            return List.of();
        }
        List<String> log = new ArrayList<>();
        String stage = card.getColor();
        int players = bridge.getInvestigatorCount();

        for (MythosStep step : card.getSteps()) {
            resolveStep(step, stage, players, card, bridge, log);
        }

        if (card.getTextSubtype() == MythosTextSubtype.PROCESS) {
            if (card.hasTextEffect()) {
                if (!bridge.resolveMythosTextOrPause(card, MythosTextPhase.PROCESS_ON_ENTER, log)) {
                    return List.copyOf(log);
                }
                if (!bridge.resolveMythosTextOrPause(card, MythosTextPhase.PROCESS_ONGOING, log)) {
                    return List.copyOf(log);
                }
            }
            bridge.placeProcessCard(card, log);
        } else if (card.hasTextEffect()) {
            if (!bridge.resolveMythosTextOrPause(card, MythosTextPhase.EVENT, log)) {
                return List.copyOf(log);
            }
        }
        return List.copyOf(log);
    }

    private void resolveStep(
            MythosStep step,
            String stage,
            int players,
            Mythos card,
            MythosResolutionBridge bridge,
            List<String> log) {
        switch (step.kind()) {
            case OMEN -> bridge.advanceOmen(log);
            case RECKONING -> bridge.playReckoning(log);
            case GATES -> {
                int count = countFor(step, stage, players, MythosReferenceService.Metric.GATES);
                bridge.openGates(count, log);
            }
            case SURGE -> {
                int perGate = countFor(step, stage, players, MythosReferenceService.Metric.SURGE);
                bridge.monsterSurge(perGate, log);
            }
            case CLUES -> {
                int count = countFor(step, stage, players, MythosReferenceService.Metric.CLUES);
                bridge.spawnClues(count, log);
            }
            case RUMOR -> bridge.placeRumor(((MythosStep.RumorStep) step).locationId(), log);
            case ELDER_SIGNS -> bridge.addElderSignTokensOnCard(
                    card, ((MythosStep.ElderSignsStep) step).count(), log);
            default -> log.add("unsupported_step:" + step.kind());
        }
    }

    private int countFor(
            MythosStep step,
            String stage,
            int players,
            MythosReferenceService.Metric metric) {
        Integer explicit = step.explicitCount();
        if (explicit != null) {
            return explicit;
        }
        return referenceService.resolve(stage, players, metric);
    }
}
