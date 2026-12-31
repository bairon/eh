package com.eldritch.ability.runtime;

import com.eldritch.ability.check.CheckContext;
import com.eldritch.ability.combat.CombatSnapshot;
import com.eldritch.ability.event.DomainEvent;
import com.eldritch.ability.rule.AbilityRule;
import com.eldritch.ability.rule.EffectSpec;
import com.eldritch.ability.rule.TriggerSpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Heart of the ability runtime.
 *
 * <p>For every published {@link DomainEvent} it:</p>
 * <ol>
 *   <li>asks the {@link AbilityRuleProvider} for the active rule set,</li>
 *   <li>matches each rule's triggers against the event,</li>
 *   <li>orders matched rules deterministically by {@link AbilityRule#getPriority()} (asc) +
 *       {@code abilityId} (asc) for stable results,</li>
 *   <li>applies effects via {@link EffectRegistry} into a single {@link ResolutionContext}.</li>
 * </ol>
 *
 * <p>The engine is fail-soft: any single rule/effect failure is logged and skipped so that
 * a misconfigured rule cannot derail combat resolution.</p>
 */
@Component
public class TriggerEngine {

    private static final Logger log = LoggerFactory.getLogger(TriggerEngine.class);

    private final AbilityRuleProvider ruleProvider;
    private final EffectRegistry effectRegistry;

    @Autowired
    public TriggerEngine(AbilityRuleProvider ruleProvider, EffectRegistry effectRegistry) {
        this.ruleProvider = ruleProvider;
        this.effectRegistry = effectRegistry;
    }

    /** Convenience overload for events that have no combat snapshot in flight. */
    public ResolutionContext resolve(DomainEvent event) {
        return resolve(event, null, null);
    }

    public ResolutionContext resolve(DomainEvent event, CombatSnapshot combat) {
        return resolve(event, combat, null);
    }

    public ResolutionContext resolve(DomainEvent event, CombatSnapshot combat, CheckContext check) {
        Objects.requireNonNull(event, "event is required");
        ResolutionContext context = new ResolutionContext(event, combat, check);

        List<AbilityRule> matched = ruleProvider.activeRules().stream()
                .filter(rule -> isRuleOwnerActiveForEvent(rule, event, check))
                .filter(rule -> rule.getTriggers().stream().anyMatch(t -> matches(t, event)))
                .sorted(Comparator
                        .comparingInt(AbilityRule::getPriority)
                        .thenComparing(AbilityRule::getAbilityId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();

        if (log.isDebugEnabled()) {
            log.debug("Event {} matched {} rule(s): {}",
                    event.getEventType(),
                    matched.size(),
                    matched.stream().map(AbilityRule::getAbilityId).toList());
        }

        for (AbilityRule rule : matched) {
            applyRule(rule, context);
        }
        return context;
    }

    private void applyRule(AbilityRule rule, ResolutionContext context) {
        context.attributes().put("__currentAbilityId", rule.getAbilityId());
        try {
            List<String> appliedOps = new ArrayList<>();
            for (EffectSpec effect : rule.getEffects()) {
                String op = effect.getOperation();
                effectRegistry.find(op).ifPresentOrElse(
                        executor -> {
                            try {
                                executor.apply(effect, context);
                                appliedOps.add(op);
                            } catch (RuntimeException e) {
                                log.warn("Effect {} from rule {} failed: {}", op, rule.getAbilityId(), e.toString());
                            }
                        },
                        () -> log.warn("Unknown effect operation '{}' in rule {}", op, rule.getAbilityId()));
            }
            if (!appliedOps.isEmpty()) {
                context.markAbilityApplied(rule.getAbilityId());
                if (log.isDebugEnabled()) {
                    log.debug("Applied rule {} -> {}", rule.getAbilityId(), appliedOps);
                }
            }
        } finally {
            context.attributes().remove("__currentAbilityId");
        }
    }

    private static boolean isRuleOwnerActiveForEvent(AbilityRule rule, DomainEvent event, CheckContext check) {
        if (rule == null) {
            return false;
        }
        String owner = rule.getOwnerInvestigatorId();
        if (owner == null || owner.isBlank()) {
            return true;
        }
        if ("condition".equalsIgnoreCase(owner)) {
            Object eventCond = event.getAttributes().get("conditionId");
            if (eventCond != null && !eventCond.toString().isBlank()) {
                return ruleMentionsCondition(rule, eventCond.toString());
            }
            if (check != null && check.getActiveConditions() != null && !check.getActiveConditions().isEmpty()) {
                for (String active : check.getActiveConditions()) {
                    if (ruleMentionsCondition(rule, active)) {
                        return true;
                    }
                }
                return false;
            }
            return false;
        }
        return true;
    }

    private static boolean ruleMentionsCondition(AbilityRule rule, String conditionId) {
        for (TriggerSpec t : rule.getTriggers()) {
            Object cid = t.getConditions().get("conditionId");
            if (cid != null && conditionMatches(cid.toString(), conditionId)) {
                return true;
            }
        }
        return false;
    }

    private static boolean conditionMatches(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.equalsIgnoreCase(b)) {
            return true;
        }
        return ("cond25".equalsIgnoreCase(a) && "condition25".equalsIgnoreCase(b))
                || ("condition25".equalsIgnoreCase(a) && "cond25".equalsIgnoreCase(b));
    }

    private static boolean matches(TriggerSpec trigger, DomainEvent event) {
        if (trigger == null || trigger.getEventType() == null) {
            return false;
        }
        if (!trigger.getEventType().equals(event.getEventType())) {
            return false;
        }
        for (Map.Entry<String, Object> cond : trigger.getConditions().entrySet()) {
            Object actual = event.getAttributes().get(cond.getKey());
            if (!Objects.equals(asComparable(actual), asComparable(cond.getValue()))) {
                return false;
            }
        }
        return true;
    }

    private static Object asComparable(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            return n.intValue();
        }
        return v.toString();
    }
}
