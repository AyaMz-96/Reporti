package com.example.Reporti.ai;

import com.example.Reporti.ai.AgentScorer.AgentProfile;
import com.example.Reporti.ai.AgentScorer.Recommendation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentScorerTest {

    private final List<AgentProfile> agents = List.of(
            new AgentProfile("a", "Amine", "a@x", List.of(3), 2, 4),      // right fit, busy
            new AgentProfile("b", "Bochra", "b@x", List.of(3, 5), 2, 0),  // right fit, free
            new AgentProfile("c", "Chedly", "c@x", List.of(3), 9, 0),     // wrong sector
            new AgentProfile("d", "Dora", "d@x", List.of(), null, 0));    // no profile

    @Test
    void freeAgentWithTheRightProfileIsRecommendedFirst() {
        List<Recommendation> ranked = AgentScorer.rank(3L, 2L, agents);

        assertEquals("b", ranked.get(0).agentId());
        assertTrue(ranked.get(0).best());
        assertEquals(100, ranked.get(0).score());
        assertEquals("a", ranked.get(1).agentId());
        assertEquals(80, ranked.get(1).score());   // 40 + 30 + (30 - 4 * 5)
        assertFalse(ranked.get(1).best());
    }

    @Test
    void agentsOutsideTheSectorAreNotEligible() {
        List<Recommendation> ranked = AgentScorer.rank(3L, 2L, agents);

        assertEquals("c", ranked.get(2).agentId());
        assertFalse(ranked.get(2).eligible());
        assertEquals("d", ranked.get(3).agentId());
    }

    @Test
    void noEligibleAgentMeansNoBestAgent() {
        List<Recommendation> ranked = AgentScorer.rank(3L, 2L, List.of(agents.get(2), agents.get(3)));
        assertFalse(ranked.stream().anyMatch(Recommendation::best));
    }

    @Test
    void workloadPointsNeverGoBelowZero() {
        List<Recommendation> ranked = AgentScorer.rank(3L, 2L,
                List.of(new AgentProfile("z", "Z", "z@x", List.of(3), 2, 20)));
        assertEquals(70, ranked.get(0).score());
    }
}
