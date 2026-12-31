package com.eldritch.logic;

import com.eldritch.ability.combat.CombatResolver;
import com.eldritch.ability.combat.CombatSnapshot;
import com.eldritch.ability.runtime.AbilityRuntime;
import com.eldritch.game.Monster;
import com.eldritch.game.MonsterService;
import com.eldritch.investigator.InvestigatorService;
import com.eldritch.investigator.InvestigatorTemplate;
import com.eldritch.logic.player.GamePlayer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

@Service
public class CombatEncounterService {

    private final MonsterService monsterService;
    private final InvestigatorService investigatorService;
    private final CombatResolver combatResolver;
    private final AbilityRuntime abilityRuntime;
    private final SkillCheckService skillCheckService;
    private final Random random;

    @Autowired
    public CombatEncounterService(MonsterService monsterService,
                                  InvestigatorService investigatorService,
                                  CombatResolver combatResolver,
                                  AbilityRuntime abilityRuntime,
                                  SkillCheckService skillCheckService) {
        this(monsterService, investigatorService, combatResolver, abilityRuntime, skillCheckService, new SecureRandom());
    }

    CombatEncounterService(MonsterService monsterService,
                           InvestigatorService investigatorService,
                           CombatResolver combatResolver,
                           AbilityRuntime abilityRuntime,
                           SkillCheckService skillCheckService,
                           Random random) {
        this.monsterService = monsterService;
        this.investigatorService = investigatorService;
        this.combatResolver = combatResolver;
        this.abilityRuntime = abilityRuntime;
        this.skillCheckService = skillCheckService;
        this.random = random;
    }

    public CombatEncounterResult fightRandomMonster(String investigatorId) {
        return fightRandomMonster(investigatorId, null);
    }

    public CombatEncounterResult fightRandomMonster(String investigatorId, GamePlayer skillBonuses) {
        List<String> log = new ArrayList<>();
        InvestigatorTemplate investigator = requireInvestigator(investigatorId);
        List<Monster> monsters = monsterService.getNormalMonsters();
        if (monsters.isEmpty()) {
            throw new IllegalStateException("No normal monsters loaded");
        }
        Monster monster = monsters.get(random.nextInt(monsters.size()));
        return fightMonsterDefinition(
                investigator,
                investigatorId,
                monster,
                effectiveToughness(monster, 1),
                skillBonuses,
                List.of(),
                null,
                log);
    }

    /**
     * Effective toughness of a monster at the given investigator count.
     *
     * <p>A card whose statistics are derived (Cultist) has no {@code toughnessbase} of its own, so its
     * toughness comes from the resolved profile rather than from {@link Monster#calculateToughness},
     * which would otherwise report 0 and make the monster die on the first hit.
     */
    private int effectiveToughness(Monster monster, int investigatorCount) {
        Monster.DerivedProfile derived = monster.resolveDerived(null);
        if (derived != null) {
            return derived.toughness();
        }
        return monster.calculateToughness(investigatorCount);
    }

    /**
     * Single combat round against a specific monster definition; {@code currentToughness} is remaining hp on the board.
     */
    public CombatEncounterResult fightMonsterDefinition(
            String investigatorId,
            String monsterDefinitionId,
            int currentToughness,
            GamePlayer skillBonuses,
            List<String> activeConditions) {
        return fightMonsterDefinition(
                investigatorId,
                monsterDefinitionId,
                currentToughness,
                skillBonuses,
                activeConditions,
                null);
    }

    public CombatEncounterResult fightMonsterDefinition(
            String investigatorId,
            String monsterDefinitionId,
            int currentToughness,
            GamePlayer skillBonuses,
            List<String> activeConditions,
            Monster.DerivedProfile anOnCultistsProfile) {
        List<String> log = new ArrayList<>();
        InvestigatorTemplate investigator = requireInvestigator(investigatorId);
        Monster monster = requireMonsterDefinition(monsterDefinitionId);
        return fightMonsterDefinition(
                investigator,
                investigatorId,
                monster,
                Math.max(1, currentToughness),
                skillBonuses,
                activeConditions != null ? activeConditions : List.of(),
                anOnCultistsProfile,
                log);
    }

    private CombatEncounterResult fightMonsterDefinition(
            InvestigatorTemplate investigator,
            String investigatorId,
            Monster monster,
            int currentToughness,
            GamePlayer skillBonuses,
            List<String> activeConditions,
            Monster.DerivedProfile anOnCultistsProfile,
            List<String> log) {
        Monster.DerivedProfile derived = monster.resolveDerived(anOnCultistsProfile);
        int cardWillMod = derived != null ? derived.will() : nn(monster.getTestWillModifier());
        int cardStrengthMod = derived != null ? derived.strength() : nn(monster.getTestStrengthModifier());
        int cardHorror = derived != null ? derived.horror() : nn(monster.getHorror());
        int cardDamage = derived != null ? derived.damage() : nn(monster.getDamage());

        log.add("Stage 0: Investigator " + investigatorId + " fights '" + monster.getName() + "' (" + monster.getId()
                + ") at toughness=" + currentToughness + ".");
        log.add("Monster base stats: horror=" + cardHorror
                + ", damage=" + cardDamage
                + ", toughness=" + currentToughness);

        CombatSnapshot snapshot = combatResolver.resolve(
                investigatorId,
                monster.getId(),
                cardHorror,
                cardDamage,
                currentToughness);

        log.add("Stage 1: Ability modifiers resolved.");
        log.add("Effective monster stats after abilities: horror=" + snapshot.getCurrentHorror()
                + ", damage=" + snapshot.getCurrentDamage()
                + ", toughness=" + snapshot.getCurrentToughness()
                + ", appliedEffects=" + snapshot.getAppliedEffects());

        int willPool = Math.max(1, resolveCombatWill(investigator, investigatorId, skillBonuses)
                + cardWillMod);
        SkillCheckService.SkillCheckResult willCheck = skillCheckService.rollWithRuntime(
                investigatorId, "will", willPool, activeConditions, abilityRuntime, random);
        int sanityLoss = Math.max(0, snapshot.getCurrentHorror() - willCheck.successes());
        log.add("Stage 2: Will check.");
        log.add("Will dice pool=" + willPool + ", rolls=" + willCheck.rolls() + ", successes=" + willCheck.successes());
        log.add("Sanity loss = max(0, horror - willSuccesses) = " + sanityLoss);

        int strengthPool = Math.max(1, resolveCombatStrength(investigator, investigatorId, skillBonuses)
                + cardStrengthMod);
        SkillCheckService.SkillCheckResult strengthCheck = skillCheckService.rollWithRuntime(
                investigatorId, "strength", strengthPool, activeConditions, abilityRuntime, random);
        int healthLoss = Math.max(0, snapshot.getCurrentDamage() - strengthCheck.successes());
        int monsterDamage = strengthCheck.successes();
        boolean monsterDefeated = monsterDamage >= currentToughness;
        log.add("Stage 3: Strength check.");
        log.add("Strength dice pool=" + strengthPool + ", rolls=" + strengthCheck.rolls() + ", successes=" + strengthCheck.successes());
        log.add("Health loss = max(0, damage - strengthSuccesses) = " + healthLoss);
        log.add("Monster takes damage=" + monsterDamage + " / toughness=" + currentToughness);

        log.add("Stage 4: Combat result.");
        log.add(monsterDefeated ? "Monster defeated." : "Monster survives this combat.");

        return new CombatEncounterResult(
                investigatorId,
                monster.getId(),
                monster.getName(),
                sanityLoss,
                healthLoss,
                monsterDamage,
                monsterDefeated,
                log);
    }

    private InvestigatorTemplate requireInvestigator(String investigatorId) {
        return investigatorService.getInvestigators().stream()
                .filter(i -> investigatorId.equals(i.getId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown investigator: " + investigatorId));
    }

    private Monster requireMonsterDefinition(String monsterDefinitionId) {
        if (monsterDefinitionId == null || monsterDefinitionId.isBlank()) {
            throw new IllegalArgumentException("Missing monster definition id");
        }
        String id = monsterDefinitionId.trim();
        return monsterService.getNormalMonsters().stream()
                .filter(m -> id.equals(m.getId()))
                .findFirst()
                .orElseGet(() -> monsterService.getEpicMonsters().stream()
                        .filter(m -> id.equals(m.getId()))
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("Unknown monster: " + id)));
    }

    /**
     * Repeats combat rounds against one randomly drawn monster until either side dies
     * (monster defeated or investigator dies from health/sanity loss) or a safety round
     * cap is reached.
     */
    public CombatDuelResult fightRandomMonsterUntilDeath(String investigatorId, int maxRounds) {
        return fightRandomMonsterUntilDeath(investigatorId, maxRounds, List.of());
    }

    public CombatDuelResult fightRandomMonsterUntilDeath(String investigatorId, int maxRounds, List<String> activeConditions) {
        return fightRandomMonsterUntilDeath(investigatorId, maxRounds, activeConditions, null);
    }

    public CombatDuelResult fightRandomMonsterUntilDeath(
            String investigatorId, int maxRounds, List<String> activeConditions, GamePlayer skillBonuses) {
        int roundsLimit = Math.max(1, maxRounds);
        List<String> conditions = activeConditions == null ? List.of() : List.copyOf(activeConditions);
        List<String> log = new ArrayList<>();
        InvestigatorTemplate investigator = investigatorService.getInvestigators().stream()
                .filter(i -> investigatorId.equals(i.getId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown investigator: " + investigatorId));
        List<Monster> monsters = monsterService.getNormalMonsters();
        if (monsters.isEmpty()) {
            throw new IllegalStateException("No normal monsters loaded");
        }
        Monster monster = monsters.get(random.nextInt(monsters.size()));

        int investigatorHealth = investigator.getMaxHealth();
        int investigatorSanity = investigator.getMaxSanity();
        Monster.DerivedProfile derived = monster.resolveDerived(null);
        int cardHorror = derived != null ? derived.horror() : nn(monster.getHorror());
        int cardDamage = derived != null ? derived.damage() : nn(monster.getDamage());
        int monsterHp = effectiveToughness(monster, 1);

        log.add("=== Duel start ===");
        log.add("Investigator=" + investigatorId + " hp=" + investigatorHealth + " sanity=" + investigatorSanity
                + " conditions=" + conditions);
        log.add("Monster=" + monster.getName() + " (" + monster.getId() + ") hp=" + monsterHp
                + " horror=" + cardHorror + " damage=" + cardDamage
                + (derived != null ? " [derived profile]" : ""));

        int round = 0;
        while (round < roundsLimit && investigatorHealth > 0 && investigatorSanity > 0 && monsterHp > 0) {
            round++;
            log.add("--- Round " + round + " ---");
            CombatSnapshot snapshot = combatResolver.resolve(
                    investigatorId,
                    monster.getId(),
                    cardHorror,
                    cardDamage,
                    effectiveToughness(monster, 1));
            log.add("Effective monster stats: horror=" + snapshot.getCurrentHorror()
                    + ", damage=" + snapshot.getCurrentDamage()
                    + ", toughness=" + snapshot.getCurrentToughness()
                    + ", appliedEffects=" + snapshot.getAppliedEffects());

            int willPool = Math.max(1, resolveCombatWill(investigator, investigatorId, skillBonuses)
                    + nn(monster.getTestWillModifier()));
            SkillCheckService.SkillCheckResult willCheck = skillCheckService.rollWithRuntime(
                    investigatorId, "will", willPool, conditions, abilityRuntime, random);
            int sanityLoss = Math.max(0, snapshot.getCurrentHorror() - willCheck.successes());
            investigatorSanity = Math.max(0, investigatorSanity - sanityLoss);
            log.add("Will check: pool=" + willPool + ", rolls=" + willCheck.rolls() + ", successes=" + willCheck.successes()
                    + ", successFaces=" + willCheck.successFaces()
                    + ", discardedConditions=" + willCheck.discardedConditions()
                    + ", sanityLoss=" + sanityLoss + ", remainingSanity=" + investigatorSanity);

            int strengthPool = Math.max(1, resolveCombatStrength(investigator, investigatorId, skillBonuses)
                    + nn(monster.getTestStrengthModifier()));
            SkillCheckService.SkillCheckResult strengthCheck = skillCheckService.rollWithRuntime(
                    investigatorId, "strength", strengthPool, conditions, abilityRuntime, random);
            int healthLoss = Math.max(0, snapshot.getCurrentDamage() - strengthCheck.successes());
            int monsterDamage = strengthCheck.successes();
            investigatorHealth = Math.max(0, investigatorHealth - healthLoss);
            monsterHp = Math.max(0, monsterHp - monsterDamage);
            log.add("Strength check: pool=" + strengthPool + ", rolls=" + strengthCheck.rolls() + ", successes=" + strengthCheck.successes()
                    + ", successFaces=" + strengthCheck.successFaces()
                    + ", discardedConditions=" + strengthCheck.discardedConditions()
                    + ", healthLoss=" + healthLoss + ", remainingHealth=" + investigatorHealth
                    + ", monsterDamage=" + monsterDamage + ", monsterHp=" + monsterHp);
        }

        boolean duelFinishedByDeath = investigatorHealth <= 0 || investigatorSanity <= 0 || monsterHp <= 0;
        boolean investigatorDefeated = investigatorHealth <= 0 || investigatorSanity <= 0;
        boolean monsterDefeated = monsterHp <= 0;
        if (!duelFinishedByDeath) {
            log.add("Result: duel stopped by round limit " + roundsLimit + ".");
        }
        log.add("Final status: investigator=" + (investigatorDefeated ? "defeated" : "survived")
                + ", monster=" + (monsterDefeated ? "defeated" : "survived"));
        log.add("=== Duel end ===");

        return new CombatDuelResult(
                investigatorId,
                monster.getId(),
                monster.getName(),
                round,
                investigatorHealth,
                investigatorSanity,
                monsterHp,
                investigatorDefeated,
                monsterDefeated,
                duelFinishedByDeath,
                log
        );
    }

    /**
     * Repeats combat rounds against one monster until either side dies or the round cap is reached.
     */
    public CombatDuelResult fightMonsterDefinitionUntilDeath(
            String investigatorId,
            String monsterDefinitionId,
            int startingHealth,
            int startingSanity,
            int startingMonsterToughness,
            int maxRounds,
            List<String> activeConditions,
            GamePlayer skillBonuses) {
        int roundsLimit = Math.max(1, maxRounds);
        List<String> conditions = activeConditions == null ? List.of() : List.copyOf(activeConditions);
        List<String> log = new ArrayList<>();
        InvestigatorTemplate investigator = requireInvestigator(investigatorId);
        Monster monster = requireMonsterDefinition(monsterDefinitionId);

        int investigatorHealth = Math.max(0, startingHealth);
        int investigatorSanity = Math.max(0, startingSanity);
        int monsterHp = Math.max(1, startingMonsterToughness);

        log.add("=== Duel start ===");
        log.add("Investigator=" + investigatorId + " hp=" + investigatorHealth + " sanity=" + investigatorSanity
                + " conditions=" + conditions);
        log.add("Monster=" + monster.getName() + " (" + monster.getId() + ") hp=" + monsterHp
                + " horror=" + nn(monster.getHorror()) + " damage=" + nn(monster.getDamage()));

        int round = 0;
        while (round < roundsLimit && investigatorHealth > 0 && investigatorSanity > 0 && monsterHp > 0) {
            round++;
            log.add("--- Round " + round + " ---");
            CombatSnapshot snapshot = combatResolver.resolve(
                    investigatorId,
                    monster.getId(),
                    nn(monster.getHorror()),
                    nn(monster.getDamage()),
                    monsterHp);
            log.add("Effective monster stats: horror=" + snapshot.getCurrentHorror()
                    + ", damage=" + snapshot.getCurrentDamage()
                    + ", toughness=" + snapshot.getCurrentToughness()
                    + ", appliedEffects=" + snapshot.getAppliedEffects());

            int willPool = Math.max(1, resolveCombatWill(investigator, investigatorId, skillBonuses)
                    + nn(monster.getTestWillModifier()));
            SkillCheckService.SkillCheckResult willCheck = skillCheckService.rollWithRuntime(
                    investigatorId, "will", willPool, conditions, abilityRuntime, random);
            int sanityLoss = Math.max(0, snapshot.getCurrentHorror() - willCheck.successes());
            investigatorSanity = Math.max(0, investigatorSanity - sanityLoss);
            log.add("Will check: pool=" + willPool + ", rolls=" + willCheck.rolls() + ", successes=" + willCheck.successes()
                    + ", successFaces=" + willCheck.successFaces()
                    + ", discardedConditions=" + willCheck.discardedConditions()
                    + ", sanityLoss=" + sanityLoss + ", remainingSanity=" + investigatorSanity);

            int strengthPool = Math.max(1, resolveCombatStrength(investigator, investigatorId, skillBonuses)
                    + nn(monster.getTestStrengthModifier()));
            SkillCheckService.SkillCheckResult strengthCheck = skillCheckService.rollWithRuntime(
                    investigatorId, "strength", strengthPool, conditions, abilityRuntime, random);
            int healthLoss = Math.max(0, snapshot.getCurrentDamage() - strengthCheck.successes());
            int monsterDamage = strengthCheck.successes();
            investigatorHealth = Math.max(0, investigatorHealth - healthLoss);
            monsterHp = Math.max(0, monsterHp - monsterDamage);
            log.add("Strength check: pool=" + strengthPool + ", rolls=" + strengthCheck.rolls() + ", successes=" + strengthCheck.successes()
                    + ", successFaces=" + strengthCheck.successFaces()
                    + ", discardedConditions=" + strengthCheck.discardedConditions()
                    + ", healthLoss=" + healthLoss + ", remainingHealth=" + investigatorHealth
                    + ", monsterDamage=" + monsterDamage + ", monsterHp=" + monsterHp);
        }

        boolean duelFinishedByDeath = investigatorHealth <= 0 || investigatorSanity <= 0 || monsterHp <= 0;
        boolean investigatorDefeated = investigatorHealth <= 0 || investigatorSanity <= 0;
        boolean monsterDefeated = monsterHp <= 0;
        if (!duelFinishedByDeath) {
            log.add("Result: duel stopped by round limit " + roundsLimit + ".");
        }
        log.add("Final status: investigator=" + (investigatorDefeated ? "defeated" : "survived")
                + ", monster=" + (monsterDefeated ? "defeated" : "survived"));
        log.add("=== Duel end ===");

        return new CombatDuelResult(
                investigatorId,
                monster.getId(),
                monster.getName(),
                round,
                investigatorHealth,
                investigatorSanity,
                monsterHp,
                investigatorDefeated,
                monsterDefeated,
                duelFinishedByDeath,
                log
        );
    }

    private static int nn(Integer value) {
        return value == null ? 0 : value;
    }

    private void ensureCombatSkillRuntime(String investigatorId, GamePlayer agent) {
        if (agent == null || investigatorService == null) {
            return;
        }
        if (agent.isSkillBaseSheetSynced()) {
            return;
        }
        investigatorService.getInvestigators().stream()
                .filter(t -> investigatorId.equals(t.getId()))
                .findFirst()
                .ifPresent(agent::syncSkillBasesFromTemplate);
    }

    private int resolveCombatWill(InvestigatorTemplate sheet, String investigatorId, GamePlayer agent) {
        ensureCombatSkillRuntime(investigatorId, agent);
        if (agent == null) {
            return sheet.getWill();
        }
        if (agent.isSkillBaseSheetSynced()) {
            return agent.getEffectiveWill();
        }
        return sheet.getWill() + agent.getBonusWill();
    }

    private int resolveCombatStrength(InvestigatorTemplate sheet, String investigatorId, GamePlayer agent) {
        ensureCombatSkillRuntime(investigatorId, agent);
        if (agent == null) {
            return sheet.getStrength();
        }
        if (agent.isSkillBaseSheetSynced()) {
            return agent.getEffectiveStrength();
        }
        return sheet.getStrength() + agent.getBonusStrength();
    }

    public record CombatEncounterResult(
            String investigatorId,
            String monsterId,
            String monsterName,
            int sanityLoss,
            int healthLoss,
            int monsterDamage,
            boolean monsterDefeated,
            List<String> detailedLog
    ) {}

    public record CombatDuelResult(
            String investigatorId,
            String monsterId,
            String monsterName,
            int roundsPlayed,
            int investigatorHealthLeft,
            int investigatorSanityLeft,
            int monsterHealthLeft,
            boolean investigatorDefeated,
            boolean monsterDefeated,
            boolean finishedByDeath,
            List<String> detailedLog
    ) {}
}

