package com.eldritch.game;

import java.util.ArrayList;
import java.util.List;

/**
 * Mythos card definition loaded from {@code mythos_*.properties}.
 * <p>
 * {@link #steps} — ordered icon row (left-to-right, top-to-bottom on the card).
 * {@link #intro} — flavor text (вступление), as printed on the card.
 * {@link #effect} — rules text under the subtype (оригинал с карты).
 * {@link #text} — engine DSL for the textual effect (Event or Process).
 * {@link #processReckoning} — reckoning text on an in-play Process card.
 */
public class Mythos {
    private final String id;
    private final String color;
    private final String name;
    private final String description;
    private final String intro;
    private final String effect;
    private final MythosTextSubtype textSubtype;
    private final List<MythosStep> steps;
    private final String text;
    private final String processReckoning;

    /** @deprecated legacy DSL fields kept for migration reads only */
    @Deprecated
    private final String onPlay;
    @Deprecated
    private final String reckoning;
    @Deprecated
    private final String test;
    @Deprecated
    private final String onSuccess;
    @Deprecated
    private final String onTokenEnds;
    @Deprecated
    private final String rumor;
    @Deprecated
    private final String contact;
    @Deprecated
    private final String discard;
    @Deprecated
    private final String onDefeatMonster;

    public Mythos(
            String id,
            String color,
            String name,
            String description,
            String intro,
            String effect,
            MythosTextSubtype textSubtype,
            List<MythosStep> steps,
            String text,
            String processReckoning,
            String onPlay,
            String reckoning,
            String test,
            String onSuccess,
            String onTokenEnds,
            String rumor,
            String contact,
            String discard,
            String onDefeatMonster) {
        this.id = id;
        this.color = color;
        this.name = name;
        this.description = description;
        this.intro = intro;
        this.effect = effect;
        this.textSubtype = textSubtype != null ? textSubtype : MythosTextSubtype.NONE;
        this.steps = steps != null ? List.copyOf(steps) : List.of();
        this.text = text;
        this.processReckoning = processReckoning;
        this.onPlay = onPlay;
        this.reckoning = reckoning;
        this.test = test;
        this.onSuccess = onSuccess;
        this.onTokenEnds = onTokenEnds;
        this.rumor = rumor;
        this.contact = contact;
        this.discard = discard;
        this.onDefeatMonster = onDefeatMonster;
    }

    public String getId() {
        return id;
    }

    public String getColor() {
        return color;
    }

    public String getName() {
        return name;
    }

    /** Full card text / editor notes ({@code mythNN.description}). */
    public String getDescription() {
        return description;
    }

    /** Flavor introduction (вступление). */
    public String getIntro() {
        return intro;
    }

    /** Original rules text from the card (human-readable). */
    public String getEffect() {
        return effect;
    }

    public MythosTextSubtype getTextSubtype() {
        return textSubtype;
    }

    public List<MythosStep> getSteps() {
        return steps;
    }

    /** Textual effect DSL (Event or Process). */
    public String getText() {
        return text;
    }

    public boolean hasTextEffect() {
        return text != null && !text.isBlank();
    }

    /** Reckoning effect on an in-play Process mythos card. */
    public String getProcessReckoning() {
        return processReckoning;
    }

    /** @deprecated use {@link #getText()} */
    @Deprecated
    public List<String> getActions() {
        List<String> legacy = new ArrayList<>();
        for (MythosStep step : steps) {
            legacy.add(switch (step.kind()) {
                case OMEN -> "advance_omen";
                case RECKONING -> "play_reckoning";
                case GATES -> "open_gates";
                case SURGE -> "spawn_monsters";
                case CLUES -> "spawn_clues";
                case RUMOR -> "rumor:" + ((MythosStep.RumorStep) step).locationId();
                case ELDER_SIGNS -> "elder_signs:" + step.explicitCount();
            });
        }
        return legacy;
    }

    @Deprecated
    public String getOnPlay() {
        return onPlay;
    }

    @Deprecated
    public String getReckoning() {
        return reckoning;
    }

    @Deprecated
    public String getTest() {
        return test;
    }

    @Deprecated
    public String getOnSuccess() {
        return onSuccess;
    }

    @Deprecated
    public String getOnTokenEnds() {
        return onTokenEnds;
    }

    @Deprecated
    public String getRumor() {
        return rumor;
    }

    @Deprecated
    public String getContact() {
        return contact;
    }

    @Deprecated
    public String getDiscard() {
        return discard;
    }

    @Deprecated
    public String getOnDefeatMonster() {
        return onDefeatMonster;
    }

    @Override
    public String toString() {
        return "Mythos{id='" + id + "', color='" + color + "', steps=" + steps.size() + '}';
    }
}
