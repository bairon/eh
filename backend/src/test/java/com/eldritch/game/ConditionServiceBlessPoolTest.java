package com.eldritch.game;



import org.junit.jupiter.api.Test;



import java.util.List;



import static org.junit.jupiter.api.Assertions.assertEquals;

import static org.junit.jupiter.api.Assertions.assertTrue;



class ConditionServiceBlessPoolTest {



    @Test

    void boonClassificationIncludesThreeBlessingCards() {

        ConditionService svc = new ConditionService();

        List<String> ids = svc.getConditionIdsByClassification("boon");

        assertEquals(3, ids.size());

        assertTrue(ids.contains("condition22"));

        assertTrue(ids.contains("condition23"));

        assertTrue(ids.contains("condition24"));

    }



    @Test

    void madnessClassificationIncludesParanoiaHallucinationsAmnesia() {

        ConditionService svc = new ConditionService();

        List<String> ids = svc.getConditionIdsByClassification("madness");

        assertEquals(9, ids.size());

        assertTrue(ids.contains("condition06"));

        assertTrue(ids.contains("condition07"));

        assertTrue(ids.contains("condition18"));

    }



    @Test

    void ordinaryAgreementClassificationIncludesDebtCards() {

        ConditionService svc = new ConditionService();

        List<String> ids = svc.getConditionIdsByClassification("ordinary_agreement");

        assertEquals(6, ids.size());

        assertTrue(ids.contains("condition01"));

        assertTrue(ids.contains("condition10"));

    }



    @Test

    void injuryClassificationIncludesAllTraumaCards() {

        ConditionService svc = new ConditionService();

        List<String> ids = svc.getConditionIdsByClassification("injury");

        assertEquals(9, ids.size());

        assertTrue(ids.contains("condition11"));

        assertTrue(ids.contains("condition31"));

        assertTrue(ids.contains("condition33"));

    }



    @Test

    void obstacleClassificationIncludesDetainedCards() {

        ConditionService svc = new ConditionService();

        List<String> ids = svc.getConditionIdsByClassification("obstacle");

        assertEquals(3, ids.size());

        assertTrue(ids.contains("condition26"));

    }



    @Test

    void classificationOrNameResolvesLegacyDetainedAlias() {

        ConditionService svc = new ConditionService();

        List<String> ids = svc.getConditionIdsByClassificationOrName("detained");

        assertEquals(3, ids.size());

    }



    @Test

    void paranoiaNameStillResolvableWhenSpecific() {

        ConditionService svc = new ConditionService();

        List<String> ids = svc.getConditionIdsByClassificationOrName("paranoia");

        assertEquals(3, ids.size());

        assertTrue(ids.contains("condition06"));

    }

}


