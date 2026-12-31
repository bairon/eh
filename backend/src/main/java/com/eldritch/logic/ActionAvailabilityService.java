package com.eldritch.logic;

import com.eldritch.logic.player.GamePlayer;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class ActionAvailabilityService {

    public static final String ACTION_TRADE = "TRADE";

    public List<ActionOption> buildOptions(GamePlayer agent,
                                           int adjacentCount,
                                           boolean hasManualSpecialAction,
                                           boolean specialUsedThisRound,
                                           boolean canRest,
                                           boolean canPrepareForTravel,
                                           int remainingActions,
                                           List<String> usedActionsThisTurn) {
        return buildOptions(agent, adjacentCount, hasManualSpecialAction, specialUsedThisRound,
                canRest, null, canPrepareForTravel, canRest, false, false, false,
                remainingActions, usedActionsThisTurn);
    }

    public List<ActionOption> buildOptions(GamePlayer agent,
                                           int adjacentCount,
                                           boolean hasManualSpecialAction,
                                           boolean specialUsedThisRound,
                                           boolean canRestByMonsters,
                                           Boolean canRestByMythos,
                                           boolean canPrepareForTravel,
                                           boolean canAcquireAssetByLocation,
                                           boolean canTradeHere,
                                           boolean hasConditionAction,
                                           boolean reserveForbiddenByMythos,
                                           int remainingActions,
                                           List<String> usedActionsThisTurn) {
        List<ActionOption> out = new ArrayList<>();
        List<String> used = usedActionsThisTurn != null ? usedActionsThisTurn : List.of();
        boolean mythosRestForbidden = Boolean.FALSE.equals(canRestByMythos);

        if (remainingActions <= 0) {
            out.add(ActionOption.disabled(EhLogic.ACTION_MOVE, "Move", "No actions remaining this turn"));
            out.add(ActionOption.disabled("REST", "Rest", "No actions remaining this turn"));
            out.add(ActionOption.disabled(ACTION_TRADE, "Trade", "No actions remaining this turn"));
            out.add(ActionOption.disabled("PREPARE_FOR_TRAVEL", "Prepare for travel", "No actions remaining this turn"));
            out.add(ActionOption.disabled("ACQUIRE_ASSET", "Acquire asset", "No actions remaining this turn"));
            out.add(ActionOption.disabled(EhLogic.ACTION_SPECIAL, "Special action", "No actions remaining this turn"));
            return out;
        }

        if (used.contains(EhLogic.ACTION_MOVE)) {
            out.add(ActionOption.disabled(EhLogic.ACTION_MOVE, "Move", "Action already used this turn"));
        } else if (adjacentCount > 0) {
            out.add(ActionOption.enabled(EhLogic.ACTION_MOVE, "Move"));
        } else {
            out.add(ActionOption.disabled(EhLogic.ACTION_MOVE, "Move", "No connected destinations"));
        }

        if (used.contains("REST")) {
            out.add(ActionOption.disabled("REST", "Rest", "Action already used this turn"));
        } else if (mythosRestForbidden) {
            out.add(ActionOption.disabled("REST", "Rest", "Rest is forbidden by an active Mythos card"));
        } else if (canRestByMonsters) {
            out.add(ActionOption.enabled("REST", "Rest"));
        } else {
            out.add(ActionOption.disabled("REST", "Rest", "Cannot rest while monsters are here"));
        }

        if (used.contains(ACTION_TRADE)) {
            out.add(ActionOption.disabled(ACTION_TRADE, "Trade", "Action already used this turn"));
        } else if (canTradeHere) {
            out.add(ActionOption.enabled(ACTION_TRADE, "Trade"));
        } else {
            out.add(ActionOption.disabled(ACTION_TRADE, "Trade", "No other investigator in this location"));
        }

        if (used.contains("PREPARE_FOR_TRAVEL")) {
            out.add(ActionOption.disabled("PREPARE_FOR_TRAVEL", "Prepare for travel", "Action already used this turn"));
        } else if (canPrepareForTravel) {
            out.add(ActionOption.enabled("PREPARE_FOR_TRAVEL", "Prepare for travel"));
        } else {
            out.add(ActionOption.disabled("PREPARE_FOR_TRAVEL", "Prepare for travel", "Available only in city locations"));
        }

        if (used.contains("ACQUIRE_ASSET")) {
            out.add(ActionOption.disabled("ACQUIRE_ASSET", "Acquire asset", "Action already used this turn"));
        } else if (!canAcquireAssetByLocation) {
            out.add(ActionOption.disabled("ACQUIRE_ASSET", "Acquire asset", "Available only in city locations without monsters"));
        } else if (reserveForbiddenByMythos) {
            out.add(ActionOption.disabled("ACQUIRE_ASSET", "Acquire asset", "Acquiring assets is forbidden by an active Mythos card"));
        } else {
            out.add(ActionOption.enabled("ACQUIRE_ASSET", "Acquire asset"));
        }

        if (used.contains(EhLogic.ACTION_SPECIAL)) {
            out.add(ActionOption.disabled(EhLogic.ACTION_SPECIAL, "Special action", "Action already used this turn"));
        } else if (hasManualSpecialAction || hasConditionAction) {
            if (specialUsedThisRound && !hasConditionAction) {
                out.add(ActionOption.disabled(EhLogic.ACTION_SPECIAL, "Special action", "Already used this round"));
            } else {
                out.add(ActionOption.enabled(EhLogic.ACTION_SPECIAL, "Special action"));
            }
        } else {
            out.add(ActionOption.disabled(EhLogic.ACTION_SPECIAL, "Special action", "No special action configured"));
        }

        String skipLabel = remainingActions >= 2
                ? "Пропустить все действия в этом ходу (перейти дальше)"
                : "Пропустить оставшееся действие (перейти дальше)";
        out.add(ActionOption.enabled(EhLogic.SKIP_ACTIONS, skipLabel));

        return out;
    }
}

