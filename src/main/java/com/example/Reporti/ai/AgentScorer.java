package com.example.Reporti.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Ranks agents for a report. Plain, explainable scoring (no LLM): the sector manager can see exactly
 * why an agent is suggested.
 *
 * Score out of 100:
 *   40  the agent covers the report's category
 *   30  the agent works in the report's sector
 *   30  workload: 30 with no open task, minus 5 per open task (never below 0)
 *
 * An agent is "eligible" when both category and sector match, which is the same rule the existing
 * manual assignment list already uses.
 */
public final class AgentScorer {

        static final int CATEGORY_POINTS = 40;
        static final int SECTOR_POINTS = 30;
        static final int WORKLOAD_POINTS = 30;
        static final int POINTS_PER_OPEN_TASK = 5;

        private AgentScorer() {
        }

        public record AgentProfile(String id, String fullName, String email,
                List<Integer> categoryIds, Integer sectorId, int openTasks) {
        }

        public record Recommendation(String agentId, String fullName, String email, int score,
                boolean categoryMatch, boolean sectorMatch, int openTasks,
                boolean eligible, boolean best) {
        }

        public static List<Recommendation> rank(Long reportCategoryId, Long reportSectorId, List<AgentProfile> agents) {
                List<Recommendation> unsorted = agents.stream().map(a -> {
                        boolean categoryMatch = reportCategoryId != null && a.categoryIds() != null
                        && a.categoryIds().contains(reportCategoryId.intValue());
                        boolean sectorMatch = reportSectorId != null && a.sectorId() != null
                        && a.sectorId().longValue() == reportSectorId;
                        int workload = Math.max(0, WORKLOAD_POINTS - a.openTasks() * POINTS_PER_OPEN_TASK);
                        int score = (categoryMatch ? CATEGORY_POINTS : 0) + (sectorMatch ? SECTOR_POINTS : 0) + workload;
                        return new Recommendation(a.id(), a.fullName(), a.email(), score,
                        categoryMatch, sectorMatch, a.openTasks(), categoryMatch && sectorMatch, false);
        }).toList();

        List<Recommendation> sorted = unsorted.stream()
                .sorted(Comparator
                        .comparing(Recommendation::eligible).reversed()
                        .thenComparing(Comparator.comparingInt(Recommendation::score).reversed())
                        .thenComparingInt(Recommendation::openTasks)
                        .thenComparing(r -> r.fullName() == null ? "" : r.fullName().toLowerCase()))
                .toList();

        // Only an eligible agent can be "the best" one.
        List<Recommendation> result = new ArrayList<>(sorted);
        if (!result.isEmpty() && result.get(0).eligible()) {
            Recommendation first = result.get(0);
            result.set(0, new Recommendation(first.agentId(), first.fullName(), first.email(),
                    first.score(), first.categoryMatch(), first.sectorMatch(), first.openTasks(),
                    first.eligible(), true));
        }
        return result;
    }
}
