package com.eldritch.ability.check;

import java.util.*;

public class CheckContext {
    private final String investigatorId;
    private final String checkType;
    private final Set<String> activeConditions = new LinkedHashSet<>();
    private Set<Integer> successFaces = new LinkedHashSet<>(Set.of(5, 6));
    private final Map<String, Set<Integer>> discardConditionOnFaces = new LinkedHashMap<>();
    private final Set<String> discardedConditions = new LinkedHashSet<>();

    public CheckContext(String investigatorId, String checkType, Collection<String> activeConditions) {
        this.investigatorId = investigatorId;
        this.checkType = checkType;
        if (activeConditions != null) {
            this.activeConditions.addAll(activeConditions);
        }
    }

    public String getInvestigatorId() {
        return investigatorId;
    }

    public String getCheckType() {
        return checkType;
    }

    public Set<String> getActiveConditions() {
        return Collections.unmodifiableSet(activeConditions);
    }

    public Set<Integer> getSuccessFaces() {
        return Collections.unmodifiableSet(successFaces);
    }

    public void setSuccessFaces(Collection<Integer> faces) {
        LinkedHashSet<Integer> next = new LinkedHashSet<>();
        if (faces != null) {
            for (Integer f : faces) {
                if (f != null && f >= 1 && f <= 6) {
                    next.add(f);
                }
            }
        }
        if (!next.isEmpty()) {
            this.successFaces = next;
        }
    }

    public void setDiscardOnFaces(String conditionId, Collection<Integer> faces) {
        if (conditionId == null || conditionId.isBlank()) {
            return;
        }
        LinkedHashSet<Integer> parsed = new LinkedHashSet<>();
        if (faces != null) {
            for (Integer f : faces) {
                if (f != null && f >= 1 && f <= 6) {
                    parsed.add(f);
                }
            }
        }
        if (!parsed.isEmpty()) {
            discardConditionOnFaces.put(conditionId, parsed);
        }
    }

    public void evaluateDiscardByRolls(List<Integer> rolls) {
        if (rolls == null || rolls.isEmpty()) {
            return;
        }
        for (Map.Entry<String, Set<Integer>> entry : discardConditionOnFaces.entrySet()) {
            for (Integer roll : rolls) {
                if (entry.getValue().contains(roll)) {
                    discardedConditions.add(resolveActiveConditionId(entry.getKey()));
                    break;
                }
            }
        }
    }

    private String resolveActiveConditionId(String ruleConditionId) {
        if (activeConditions.contains(ruleConditionId)) {
            return ruleConditionId;
        }
        if ("cond25".equalsIgnoreCase(ruleConditionId) && activeConditions.contains("condition25")) {
            return "condition25";
        }
        if ("condition25".equalsIgnoreCase(ruleConditionId) && activeConditions.contains("cond25")) {
            return "cond25";
        }
        return ruleConditionId;
    }

    public Set<String> getDiscardedConditions() {
        return Collections.unmodifiableSet(discardedConditions);
    }
}

