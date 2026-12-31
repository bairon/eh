package com.eldritch.logic;

import com.eldritch.ability.check.CheckContext;
import com.eldritch.ability.event.EventTypes;
import com.eldritch.ability.event.SimpleDomainEvent;
import com.eldritch.ability.runtime.AbilityRuntime;
import com.eldritch.ability.runtime.ResolutionContext;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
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
        SkillCheckSession session = startSessionWithRuntime(
                investigatorId,
                checkType,
                diceCount,
                activeConditions,
                0,
                runtime,
                rng
        );
        if (session.phase() == CheckPhase.REROLL_WINDOW) {
            skipRerolls(session);
        }
        return toResult(session);
    }

    public SkillCheckSession startSessionWithRuntime(String investigatorId,
                                                     String checkType,
                                                     int diceCount,
                                                     Collection<String> activeConditions,
                                                     int clueRerollsAvailable,
                                                     AbilityRuntime runtime,
                                                     Random rng) {
        int dice = Math.max(1, diceCount);
        if (runtime == null) {
            SkillCheckResult result = roll(dice, rng);
            int paidClue = Math.max(0, clueRerollsAvailable);
            CheckPhase phase = paidClue > 0 ? CheckPhase.REROLL_WINDOW : CheckPhase.FINALIZED;
            return new SkillCheckSession(
                    investigatorId,
                    checkType,
                    phase,
                    result.rolls(),
                    result.successes(),
                    result.successFaces(),
                    result.discardedConditions(),
                    0,
                    paidClue
            );
        }

        CheckContext check = new CheckContext(investigatorId, checkType, activeConditions);
        int freeRerolls = 0;

        ResolutionContext started = runtime.publish(SimpleDomainEvent.builder(EventTypes.CHECK_STARTED)
                .attr("investigatorId", investigatorId)
                .attr("checkType", checkType)
                .build(), check);
        freeRerolls += extractRerolls(started);

        if (activeConditions != null && !activeConditions.isEmpty()) {
            for (String conditionId : activeConditions) {
                ResolutionContext resolveFaces = runtime.publish(SimpleDomainEvent.builder(EventTypes.CHECK_SUCCESS_FACES_RESOLVE)
                        .attr("investigatorId", investigatorId)
                        .attr("checkType", checkType)
                        .attr("conditionId", conditionId)
                        .build(), check);
                freeRerolls += extractRerolls(resolveFaces);
            }
        } else {
            ResolutionContext resolveFaces = runtime.publish(SimpleDomainEvent.builder(EventTypes.CHECK_SUCCESS_FACES_RESOLVE)
                    .attr("investigatorId", investigatorId)
                    .attr("checkType", checkType)
                    .build(), check);
            freeRerolls += extractRerolls(resolveFaces);
        }

        List<Integer> rolls = new ArrayList<>(dice);
        for (int i = 0; i < dice; i++) {
            rolls.add(rng.nextInt(6) + 1);
        }
        applyConditionFaceRulesDirectly(activeConditions, check);
        int successes = recomputeSuccesses(rolls, check.getSuccessFaces());
        check.evaluateDiscardByRolls(rolls);
        runtime.publish(SimpleDomainEvent.builder(EventTypes.CHECK_COMPLETED)
                .attr("investigatorId", investigatorId)
                .attr("checkType", checkType)
                .attr("successes", successes)
                .build(), check);

        int paidClue = Math.max(0, clueRerollsAvailable);
        CheckPhase phase = (freeRerolls > 0 || paidClue > 0) ? CheckPhase.REROLL_WINDOW : CheckPhase.FINALIZED;
        return new SkillCheckSession(
                investigatorId,
                checkType,
                phase,
                rolls,
                successes,
                check.getSuccessFaces(),
                check.getDiscardedConditions(),
                freeRerolls,
                paidClue
        );
    }

    /**
     * Rolls dice with direct support for Blessed ({@code bless}, success on 4/5/6) and
     * Cursed ({@code cursed} / {@code condition25} / {@code cond25}, success on 6 only;
     * condition25 discards on roll 4 or 5) even when {@code runtime} is null.
     */
    public SkillCheckResult rollWithConditionRules(String investigatorId,
                                                   String checkType,
                                                   int diceCount,
                                                   Collection<String> activeConditions,
                                                   AbilityRuntime runtime,
                                                   Random rng) {
        if (runtime != null) {
            return rollWithRuntime(investigatorId, checkType, diceCount, activeConditions, runtime, rng);
        }
        int dice = Math.max(1, diceCount);
        List<Integer> rolls = new ArrayList<>(dice);
        for (int i = 0; i < dice; i++) {
            rolls.add(rng.nextInt(6) + 1);
        }
        CheckContext check = new CheckContext(investigatorId, checkType, activeConditions);
        applyConditionFaceRulesDirectly(activeConditions, check);
        int successes = recomputeSuccesses(rolls, check.getSuccessFaces());
        check.evaluateDiscardByRolls(rolls);
        return new SkillCheckResult(
                dice,
                rolls,
                successes,
                check.getSuccessFaces(),
                check.getDiscardedConditions());
    }

    private static void applyConditionFaceRulesDirectly(Collection<String> activeConditions, CheckContext check) {
        if (activeConditions == null || activeConditions.isEmpty()) {
            return;
        }
        boolean hasCurse = false;
        boolean hasBless = false;
        String curseCondId = null;
        boolean hasCond25 = false;
        String blessCondId = null;
        for (String raw : activeConditions) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String id = raw.trim().toLowerCase(java.util.Locale.ROOT);
            switch (id) {
                case "cursed" -> { hasCurse = true; curseCondId = raw.trim(); }
                case "bless" -> { hasBless = true; blessCondId = raw.trim(); }
                case "cond25", "condition25" -> { hasCurse = true; hasCond25 = true; curseCondId = raw.trim(); }
                case "condition16", "condition17" -> { hasCurse = true; curseCondId = raw.trim(); }
                case "condition22", "condition23", "condition24" -> { hasBless = true; blessCondId = raw.trim(); }
                default -> { }
            }
        }
        if (hasCurse) {
            check.setSuccessFaces(List.of(6));
            if (hasCond25 && curseCondId != null) {
                check.setDiscardOnFaces(curseCondId, List.of(4, 5));
            }
        } else if (hasBless) {
            check.setSuccessFaces(List.of(4, 5, 6));
        }
    }

    public SkillCheckSession rerollOne(SkillCheckSession session,
                                       int dieIndex,
                                       RerollSpendType spendType,
                                       Random rng) {
        if (session == null) {
            throw new IllegalArgumentException("session is required");
        }
        if (session.phase() != CheckPhase.REROLL_WINDOW) {
            throw new IllegalStateException("Reroll is only allowed in REROLL_WINDOW");
        }
        if (dieIndex < 0 || dieIndex >= session.rolls().size()) {
            throw new IllegalArgumentException("dieIndex out of bounds");
        }
        if (spendType == RerollSpendType.FREE) {
            if (session.freeRerollsLeft() <= 0) {
                throw new IllegalStateException("No free rerolls left");
            }
            session.freeRerollsLeft -= 1;
        } else {
            if (session.paidClueRerollsLeft() <= 0) {
                throw new IllegalStateException("No clue rerolls left");
            }
            session.paidClueRerollsLeft -= 1;
        }

        session.rolls.set(dieIndex, rng.nextInt(6) + 1);
        session.successes = recomputeSuccesses(session.rolls, session.successFaces);
        if (session.freeRerollsLeft <= 0 && session.paidClueRerollsLeft <= 0) {
            session.phase = CheckPhase.FINALIZED;
        }
        return session;
    }

    public SkillCheckSession skipRerolls(SkillCheckSession session) {
        if (session == null) {
            throw new IllegalArgumentException("session is required");
        }
        session.phase = CheckPhase.FINALIZED;
        return session;
    }

    public SkillCheckResult toResult(SkillCheckSession session) {
        if (session == null) {
            throw new IllegalArgumentException("session is required");
        }
        return new SkillCheckResult(
                session.rolls.size(),
                List.copyOf(session.rolls),
                session.successes,
                session.successFaces,
                session.discardedConditions
        );
    }

    private int recomputeSuccesses(List<Integer> rolls, Collection<Integer> successFaces) {
        int successes = 0;
        for (Integer roll : rolls) {
            if (successFaces.contains(roll)) {
                successes++;
            }
        }
        return successes;
    }

    private int extractRerolls(ResolutionContext context) {
        if (context == null) {
            return 0;
        }
        Object raw = context.attributes().get("rerolls");
        if (raw instanceof Number number) {
            return Math.max(0, number.intValue());
        }
        return 0;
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

    public enum CheckPhase {
        ROLL_RESOLVED,
        REROLL_WINDOW,
        FINALIZED
    }

    public enum RerollSpendType {
        FREE,
        CLUE
    }

    public static final class SkillCheckSession {
        private final String investigatorId;
        private final String checkType;
        private CheckPhase phase;
        private final List<Integer> rolls;
        private int successes;
        private final Collection<Integer> successFaces;
        private final Collection<String> discardedConditions;
        private int freeRerollsLeft;
        private int paidClueRerollsLeft;

        private SkillCheckSession(String investigatorId,
                                  String checkType,
                                  CheckPhase phase,
                                  List<Integer> rolls,
                                  int successes,
                                  Collection<Integer> successFaces,
                                  Collection<String> discardedConditions,
                                  int freeRerollsLeft,
                                  int paidClueRerollsLeft) {
            this.investigatorId = investigatorId;
            this.checkType = checkType;
            this.phase = phase;
            this.rolls = new ArrayList<>(rolls);
            this.successes = successes;
            this.successFaces = List.copyOf(successFaces);
            this.discardedConditions = List.copyOf(discardedConditions);
            this.freeRerollsLeft = Math.max(0, freeRerollsLeft);
            this.paidClueRerollsLeft = Math.max(0, paidClueRerollsLeft);
        }

        public String investigatorId() {
            return investigatorId;
        }

        public String checkType() {
            return checkType;
        }

        public CheckPhase phase() {
            return phase;
        }

        public List<Integer> rolls() {
            return Collections.unmodifiableList(rolls);
        }

        public int successes() {
            return successes;
        }

        public Collection<Integer> successFaces() {
            return successFaces;
        }

        public Collection<String> discardedConditions() {
            return discardedConditions;
        }

        public int freeRerollsLeft() {
            return freeRerollsLeft;
        }

        public int paidClueRerollsLeft() {
            return paidClueRerollsLeft;
        }
    }
}

