package com.eldritch.ability.rule;

import com.eldritch.ability.event.EventTypes;
import com.eldritch.ability.runtime.AbilityRuleProvider;
import com.eldritch.ability.runtime.EffectRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads {@link AbilityRule} declarations from JSON resources on the classpath and exposes
 * them as an {@link AbilityRuleProvider} for the runtime.
 *
 * <p>Default location:
 * {@code classpath*:ability-rules/&#42;&#42;/&#42;.json}. Each file may contain a single
 * rule (object) or a list (array). Files that fail to parse or fail validation are logged
 * and skipped so a typo in one investigator's config cannot prevent the whole game from
 * starting.</p>
 *
 * <p>Validation rules:</p>
 * <ul>
 *   <li>{@code abilityId} required, unique across the loaded set,</li>
 *   <li>at least one trigger, each with a {@link EventTypes#isSupported supported} event type,</li>
 *   <li>at least one effect, each with an operation registered in {@link EffectRegistry}.</li>
 * </ul>
 */
@Service
public class AbilityRuleService implements AbilityRuleProvider {

    private static final Logger log = LoggerFactory.getLogger(AbilityRuleService.class);

    private final ObjectMapper mapper;
    private final ResourcePatternResolver resolver;
    private final EffectRegistry effectRegistry;
    private final String pattern;

    private final Map<String, AbilityRule> rulesById = new LinkedHashMap<>();

    @Autowired
    public AbilityRuleService(EffectRegistry effectRegistry,
                              @Value("${eldritch.ability.rules.pattern:classpath*:ability-rules/**/*.json}")
                              String pattern) {
        this(new ObjectMapper(), new PathMatchingResourcePatternResolver(), effectRegistry, pattern);
    }

    public AbilityRuleService(ObjectMapper mapper,
                              ResourcePatternResolver resolver,
                              EffectRegistry effectRegistry,
                              String pattern) {
        this.mapper = mapper;
        this.resolver = resolver;
        this.effectRegistry = effectRegistry;
        this.pattern = pattern;
    }

    @PostConstruct
    public void load() {
        rulesById.clear();
        try {
            Resource[] resources = resolver.getResources(pattern);
            log.info("Loading ability rules from pattern '{}' ({} file(s))", pattern, resources.length);
            for (Resource resource : resources) {
                tryLoadResource(resource);
            }
        } catch (IOException e) {
            log.error("Failed to scan ability rules with pattern '{}': {}", pattern, e.toString());
        }
        log.info("Loaded {} ability rule(s)", rulesById.size());
    }

    private void tryLoadResource(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            List<AbilityRule> rules = parse(in, resource.getFilename());
            for (AbilityRule rule : rules) {
                try {
                    validate(rule);
                    AbilityRule prev = rulesById.put(rule.getAbilityId(), rule);
                    if (prev != null) {
                        log.warn("Duplicate ability rule id '{}' — replacing previous definition", rule.getAbilityId());
                    }
                } catch (AbilityRuleValidationException ve) {
                    log.warn("Skipping invalid rule from {}: {}", resource.getFilename(), ve.getMessage());
                }
            }
        } catch (IOException e) {
            log.warn("Failed to read ability rule resource {}: {}", resource.getFilename(), e.toString());
        }
    }

    private List<AbilityRule> parse(InputStream in, String filename) throws IOException {
        Object root = mapper.readValue(in, Object.class);
        if (root instanceof List<?>) {
            return mapper.convertValue(root, mapper.getTypeFactory()
                    .constructCollectionType(List.class, AbilityRule.class));
        }
        if (root instanceof Map<?, ?>) {
            AbilityRule single = mapper.convertValue(root, AbilityRule.class);
            return Collections.singletonList(single);
        }
        log.warn("Ability rule file {} has unsupported root: {}", filename, root == null ? null : root.getClass());
        return Collections.emptyList();
    }

    void validate(AbilityRule rule) {
        if (rule.getAbilityId() == null || rule.getAbilityId().isBlank()) {
            throw new AbilityRuleValidationException("abilityId is required");
        }
        if (rule.getTriggers().isEmpty()) {
            throw new AbilityRuleValidationException("at least one trigger required (rule " + rule.getAbilityId() + ")");
        }
        for (TriggerSpec t : rule.getTriggers()) {
            if (!EventTypes.isSupported(t.getEventType())) {
                throw new AbilityRuleValidationException(
                        "unsupported eventType '" + t.getEventType() + "' (rule " + rule.getAbilityId() + ")");
            }
        }
        if (rule.getEffects().isEmpty()) {
            throw new AbilityRuleValidationException("at least one effect required (rule " + rule.getAbilityId() + ")");
        }
        if (rule.isManualActivation()) {
            if (rule.getActionKey() == null || rule.getActionKey().isBlank()) {
                throw new AbilityRuleValidationException("manual_action requires actionKey (rule " + rule.getAbilityId() + ")");
            }
        }
        for (EffectSpec e : rule.getEffects()) {
            if (e.getOperation() == null || e.getOperation().isBlank()) {
                throw new AbilityRuleValidationException("effect operation is required (rule " + rule.getAbilityId() + ")");
            }
            if (effectRegistry.find(e.getOperation()).isEmpty()) {
                throw new AbilityRuleValidationException(
                        "unknown effect operation '" + e.getOperation() + "' (rule " + rule.getAbilityId() + ")");
            }
        }
    }

    @Override
    public List<AbilityRule> activeRules() {
        return new ArrayList<>(rulesById.values());
    }

    @Override
    public List<AbilityRule> activeRulesFor(String investigatorId, java.util.Collection<String> activeConditions) {
        List<AbilityRule> out = new ArrayList<>();
        for (AbilityRule rule : rulesById.values()) {
            String owner = rule.getOwnerInvestigatorId();
            if (owner == null || owner.isBlank()) {
                out.add(rule);
            } else if ("condition".equalsIgnoreCase(owner)) {
                if (activeConditions != null && !activeConditions.isEmpty() && ruleMentionsAnyCondition(rule, activeConditions)) {
                    out.add(rule);
                }
            } else if (investigatorId != null && investigatorId.equalsIgnoreCase(owner)) {
                out.add(rule);
            }
        }
        return out;
    }

    private static boolean ruleMentionsAnyCondition(AbilityRule rule, java.util.Collection<String> activeConditions) {
        for (TriggerSpec t : rule.getTriggers()) {
            Object cid = t.getConditions().get("conditionId");
            if (cid != null) {
                for (String active : activeConditions) {
                    if (active != null && conditionIdsMatch(cid.toString(), active)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean conditionIdsMatch(String a, String b) {
        if (a.equalsIgnoreCase(b)) {
            return true;
        }
        return ("cond25".equalsIgnoreCase(a) && "condition25".equalsIgnoreCase(b))
                || ("condition25".equalsIgnoreCase(a) && "cond25".equalsIgnoreCase(b));
    }

    public AbilityRule findById(String abilityId) {
        return rulesById.get(abilityId);
    }

    public List<AbilityRule> findManualActionRulesForInvestigator(String investigatorId) {
        if (investigatorId == null || investigatorId.isBlank()) {
            return Collections.emptyList();
        }
        return rulesById.values().stream()
                .filter(AbilityRule::isManualActivation)
                .filter(r -> investigatorId.equalsIgnoreCase(r.getOwnerInvestigatorId()))
                .toList();
    }
}
