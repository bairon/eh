package com.eldritch.ability.event;

/**
 * Whitelist of event types supported by the MVP ability runtime.
 *
 * <p>Keeping these as constants (rather than a freeform string) provides:</p>
 * <ul>
 *   <li>compile-time checks for event-publishing call sites,</li>
 *   <li>a single place to validate against during rule loading,</li>
 *   <li>discoverability for new contributors writing rules or call sites.</li>
 * </ul>
 *
 * <p>New event types should be added here together with a brief comment about the
 * attributes the runtime expects to find on the event.</p>
 */
public final class EventTypes {

    private EventTypes() {
    }

    /** Combat with a monster has just started.
     *  Expected attributes: {@code investigatorId}, {@code monsterId}. */
    public static final String COMBAT_STARTED = "combat.started";

    /** About to compute the horror value the investigator must beat.
     *  Expected attributes: {@code investigatorId}, {@code monsterId}, {@code baseHorror}. */
    public static final String COMBAT_HORROR_CALCULATE = "combat.horror.calculate";

    /** About to compute the damage value the investigator must beat.
     *  Expected attributes: {@code investigatorId}, {@code monsterId}, {@code baseDamage}. */
    public static final String COMBAT_DAMAGE_CALCULATE = "combat.damage.calculate";

    /** Investigator has chosen and is about to perform an action.
     *  Expected attributes: {@code investigatorId}, {@code action}. */
    public static final String ACTION_STARTED = "action.started";

    /** Investigator action just finished resolving.
     *  Expected attributes: {@code investigatorId}, {@code action}. */
    public static final String ACTION_COMPLETED = "action.completed";
    /** Investigator explicitly triggers their once-per-round special action.
     *  Expected attributes: {@code investigatorId}, {@code actionKey}. */
    public static final String ACTION_SPECIAL_STARTED = "action.special.started";
    /** Investigator special action finished resolving.
     *  Expected attributes: {@code investigatorId}, {@code actionKey}. */
    public static final String ACTION_SPECIAL_COMPLETED = "action.special.completed";
    /** Skill check pipeline has started.
     *  Expected attributes: {@code investigatorId}, {@code checkType}. */
    public static final String CHECK_STARTED = "check.started";
    /** Rule hook for resolving success faces / condition behavior before counting successes.
     *  Expected attributes: {@code investigatorId}, {@code checkType}, optional {@code conditionId}. */
    public static final String CHECK_SUCCESS_FACES_RESOLVE = "check.success_faces.resolve";
    /** Skill check completed.
     *  Expected attributes: {@code investigatorId}, {@code checkType}, {@code successes}. */
    public static final String CHECK_COMPLETED = "check.completed";

    public static boolean isSupported(String eventType) {
        if (eventType == null) {
            return false;
        }
        return COMBAT_STARTED.equals(eventType)
                || COMBAT_HORROR_CALCULATE.equals(eventType)
                || COMBAT_DAMAGE_CALCULATE.equals(eventType)
                || ACTION_STARTED.equals(eventType)
                || ACTION_COMPLETED.equals(eventType)
                || ACTION_SPECIAL_STARTED.equals(eventType)
                || ACTION_SPECIAL_COMPLETED.equals(eventType)
                || CHECK_STARTED.equals(eventType)
                || CHECK_SUCCESS_FACES_RESOLVE.equals(eventType)
                || CHECK_COMPLETED.equals(eventType);
    }
}
