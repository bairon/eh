package com.eldritch.logic;

import com.eldritch.ability.check.CheckContext;
import com.eldritch.ability.event.EventTypes;
import com.eldritch.ability.event.SimpleDomainEvent;
import com.eldritch.ability.runtime.AbilityRuntime;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Random;

@Service
public class SkillCheckService {

    private final Random random = new SecureRandom();

    public SkillCheckResult roll(int diceCount) {
        return roll(diceCount, random);
    }

    public SkillCheckResult roll(int diceCount, Random rng) {
        int dice = Math.max(1, diceCount);
        List<Integer> rolls = new ArrayList<>(dice);
        int successes = 0;
        for (int i = 0; i < dice; i++) {
            int value = rng.nextInt(6) + 1;
            rolls.add(value);
            if (value >= 5) {
                successes++;
            }
        }
        return new SkillCheckResult(dice, rolls, successes, List.of(5, 6), List.of());
    }

    public SkillCheckResult rollWithRuntime(String investigatorId,
                                            String checkType,
                                            int diceCount,
                                            Collection<String> activeConditions,
                                            AbilityRuntime runtime,
                                            Random rng) {
        if (runtime == null) {
            return roll(diceCount, rng);
        }
        CheckContext check = new CheckContext(investigatorId, checkType, activeConditions);
        runtime.publish(SimpleDomainEvent.builder(EventTypes.CHECK_STARTED)
                .attr("investigatorId", investigatorId)
                .attr("checkType", checkType)
                .build(), check);
        if (activeConditions != null) {
            for (String conditionId : activeConditions) {
                runtime.publish(SimpleDomainEvent.builder(EventTypes.CHECK_SUCCESS_FACES_RESOLVE)
                        .attr("investigatorId", investigatorId)
                        .attr("checkType", checkType)
                        .attr("conditionId", conditionId)
                        .build(), check);
            }
        } else {
            runtime.publish(SimpleDomainEvent.builder(EventTypes.CHECK_SUCCESS_FACES_RESOLVE)
                    .attr("investigatorId", investigatorId)
                    .attr("checkType", checkType)
                    .build(), check);
        }

        int dice = Math.max(1, diceCount);
        List<Integer> rolls = new ArrayList<>(dice);
        int successes = 0;
        for (int i = 0; i < dice; i++) {
            int value = rng.nextInt(6) + 1;
            rolls.add(value);
            if (check.getSuccessFaces().contains(value)) {
                successes++;
            }
        }
        check.evaluateDiscardByRolls(rolls);
        runtime.publish(SimpleDomainEvent.builder(EventTypes.CHECK_COMPLETED)
                .attr("investigatorId", investigatorId)
                .attr("checkType", checkType)
                .attr("successes", successes)
                .build(), check);
        return new SkillCheckResult(dice, rolls, successes, check.getSuccessFaces(), check.getDiscardedConditions());
    }

    public record SkillCheckResult(int diceCount,
                                   List<Integer> rolls,
                                   int successes,
                                   Collection<Integer> successFaces,
                                   Collection<String> discardedConditions) {
        public boolean isSuccess() {
            return successes > 0;
        }
    }
}

