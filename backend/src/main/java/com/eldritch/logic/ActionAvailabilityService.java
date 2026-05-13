package com.eldritch.logic;

import com.eldritch.logic.player.GamePlayer;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class ActionAvailabilityService {

    public List<ActionOption> buildOptions(GamePlayer agent,
                                           int adjacentCount,
                                           boolean hasManualSpecialAction,
                                           boolean specialUsedThisRound,
                                           boolean canRest,
                                           boolean canPrepareForTravel,
                                           int remainingActions,
                                           List<String> usedActionsThisTurn) {
        List<ActionOption> out = new ArrayList<>();
        if (remainingActions <= 0) {
            out.add(ActionOption.disabled(EhLogic.ACTION_MOVE, "Move", "No actions remaining this turn"));
            out.add(ActionOption.disabled("REST", "Rest", "No actions remaining this turn"));
            out.add(ActionOption.disabled("PREPARE_FOR_TRAVEL", "Prepare for travel", "No actions remaining this turn"));
            out.add(ActionOption.disabled("ACQUIRE_ASSET", "Acquire asset", "No actions remaining this turn"));
            out.add(ActionOption.disabled(EhLogic.ACTION_SPECIAL, "Special action", "No actions remaining this turn"));
            return out;
        }

        if (usedActionsThisTurn.contains(EhLogic.ACTION_MOVE)) {
            out.add(ActionOption.disabled(EhLogic.ACTION_MOVE, "Move", "Action already used this turn"));
        } else if (adjacentCount > 0) {
            out.add(ActionOption.enabled(EhLogic.ACTION_MOVE, "Move"));
        } else {
            out.add(ActionOption.disabled(EhLogic.ACTION_MOVE, "Move", "No connected destinations"));
        }

        if (usedActionsThisTurn.contains("REST")) {
            out.add(ActionOption.disabled("REST", "Rest", "Action already used this turn"));
        } else if (canRest) {
            out.add(ActionOption.enabled("REST", "Rest"));
        } else {
            out.add(ActionOption.disabled("REST", "Rest", "Cannot rest while monsters are here"));
        }

        if (usedActionsThisTurn.contains("PREPARE_FOR_TRAVEL")) {
            out.add(ActionOption.disabled("PREPARE_FOR_TRAVEL", "Prepare for travel", "Action already used this turn"));
        } else if (canPrepareForTravel) {
            out.add(ActionOption.enabled("PREPARE_FOR_TRAVEL", "Prepare for travel"));
        } else {
            out.add(ActionOption.disabled("PREPARE_FOR_TRAVEL", "Prepare for travel", "Available only in city locations"));
        }

        if (usedActionsThisTurn.contains("ACQUIRE_ASSET")) {
            out.add(ActionOption.disabled("ACQUIRE_ASSET", "Acquire asset", "Action already used this turn"));
        } else if (canPrepareForTravel) {
            out.add(ActionOption.enabled("ACQUIRE_ASSET", "Acquire asset"));
        } else {
            out.add(ActionOption.disabled("ACQUIRE_ASSET", "Acquire asset", "Available only in city locations"));
        }

        if (usedActionsThisTurn.contains(EhLogic.ACTION_SPECIAL)) {
            out.add(ActionOption.disabled(EhLogic.ACTION_SPECIAL, "Special action", "Action already used this turn"));
        } else if (!hasManualSpecialAction) {
            out.add(ActionOption.disabled(EhLogic.ACTION_SPECIAL, "Special action", "No special action configured"));
        } else if (specialUsedThisRound) {
            out.add(ActionOption.disabled(EhLogic.ACTION_SPECIAL, "Special action", "Already used this round"));
        } else {
            out.add(ActionOption.enabled(EhLogic.ACTION_SPECIAL, "Special action"));
        }

        return out;
    }
}

