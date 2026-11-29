package com.example.Reporti.ai;

import com.example.Reporti.ai.DuplicatePolicy.Decision;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DuplicatePolicyTest {

    private final DuplicatePolicy policy = new DuplicatePolicy(0.85, 0.60);

    @Test
    void highConfidenceActsAutomatically() {
        assertEquals(Decision.ACT_AUTOMATICALLY, policy.decide(true, 0.9));
        assertEquals(Decision.ACT_AUTOMATICALLY, policy.decide(true, 0.85));
    }

    @Test
    void mediumConfidenceIsOnlyFlaggedForReview() {
        assertEquals(Decision.FLAG_FOR_REVIEW, policy.decide(true, 0.7));
    }

    @Test
    void lowConfidenceOrDifferentIncidentIsIgnored() {
        assertEquals(Decision.IGNORE, policy.decide(true, 0.5));
        assertEquals(Decision.IGNORE, policy.decide(false, 0.99));
    }

    @Test
    void swappedThresholdsAreNormalised() {
        assertEquals(Decision.FLAG_FOR_REVIEW, new DuplicatePolicy(0.5, 0.9).decide(true, 0.7));
    }

    @Test
    void autoActionFallsBackToMerge() {
        assertEquals(AutoAction.MERGE, AutoAction.parse(null));
        assertEquals(AutoAction.MERGE, AutoAction.parse("garbage"));
        assertEquals(AutoAction.REMOVE, AutoAction.parse("remove"));
        assertEquals(AutoAction.FLAG_ONLY, AutoAction.parse("flag-only"));
    }
}
