package com.eldritch.game;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * GAP-ARTIFACT-ASSET: taking an artifact must <b>remove</b> that card from the deck, so the same
 * physical card can never be held by two investigators.
 */
class ArtifactDeckDrawTest {

    private static Depo depoWith(List<Artifact> artifacts) {
        return new Depo(
                new ArrayList<>(artifacts),
                new ArrayList<>(),
                new ArrayList<>(),
                new ArrayList<>(),
                new ArrayList<>(),
                new ArrayList<>(),
                new ArrayList<>(),
                new ArrayList<>(),
                new ArrayList<>(),
                new ArrayList<>(),
                new ArrayList<>(),
                new ArrayList<>(),
                new ArrayList<>());
    }

    private static Artifact artifact(String id) {
        return new Artifact(id, id, "item", null, null, null, null);
    }

    @Test
    void acquiringByIdRemovesTheCardFromTheDeck() {
        Depo depo = depoWith(List.of(artifact("artifact05"), artifact("artifact13")));

        Artifact taken = depo.acquireArtifactMatching(a -> "artifact05".equals(a.getId()));
        assertNotNull(taken, "first draw must succeed");
        assertEquals("artifact05", taken.getId());

        // The very same card must no longer be drawable — this is the duplicate-card guarantee.
        assertNull(
                depo.acquireArtifactMatching(a -> "artifact05".equals(a.getId())),
                "artifact05 was already taken and must not be handed out twice");
    }

    @Test
    void otherArtifactsRemainDrawableAfterOneIsTaken() {
        Depo depo = depoWith(List.of(artifact("artifact05"), artifact("artifact13")));
        assertNotNull(depo.acquireArtifactMatching(a -> "artifact05".equals(a.getId())));
        Artifact other = depo.acquireArtifactMatching(a -> "artifact13".equals(a.getId()));
        assertNotNull(other, "taking one artifact must not consume the others");
        assertEquals("artifact13", other.getId());
    }

    @Test
    void unknownIdYieldsNothingAndLeavesDeckIntact() {
        Depo depo = depoWith(List.of(artifact("artifact05")));
        assertNull(depo.acquireArtifactMatching(a -> "artifact99".equals(a.getId())));
        assertNotNull(
                depo.acquireArtifactMatching(a -> "artifact05".equals(a.getId())),
                "a failed lookup must not disturb the deck");
    }

    /** A null matcher is tolerated rather than exploding mid-game. */
    @Test
    void nullMatcherIsSafe() {
        Depo depo = depoWith(List.of(artifact("artifact05")));
        assertNull(depo.acquireArtifactMatching(null));
        assertNotNull(depo.acquireArtifactMatching(a -> "artifact05".equals(a.getId())));
    }

    /** The real artifact deck (14 cards) must contain the ids the contact cards hand out. */
    @Test
    void realArtifactDataContainsContactGrantedIds() {
        List<String> ids = new ArtifactService().getArtifacts().stream()
                .map(Artifact::getId)
                .toList();
        assertTrue(ids.contains("artifact05"), "ids=" + ids);
        assertTrue(ids.contains("artifact13"), "ids=" + ids);
        assertEquals(ids.size(), ids.stream().distinct().count(), "artifact ids must be unique: " + ids);
    }
}