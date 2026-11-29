package com.example.Reporti.ai;

/**
 * Turns the AI's confidence into a decision. Kept free of Spring so the thresholds can be tested alone.
 * <ul>
 *   <li>confidence at or above {@code autoConfidence}: the system acts on its own (see {@link AutoAction});</li>
 *   <li>between {@code reviewConfidence} and {@code autoConfidence}: flagged for a manager;</li>
 *   <li>below {@code reviewConfidence}, or the AI says it is a different incident: nothing happens.</li>
 * </ul>
 */
public final class DuplicatePolicy {

    public enum Decision { IGNORE, FLAG_FOR_REVIEW, ACT_AUTOMATICALLY }

    private final double autoConfidence;
    private final double reviewConfidence;

    public DuplicatePolicy(double autoConfidence, double reviewConfidence) {
        // Never let a misconfiguration make "review" stricter than "automatic".
        this.autoConfidence = Math.max(autoConfidence, reviewConfidence);
        this.reviewConfidence = Math.min(autoConfidence, reviewConfidence);
    }

    public Decision decide(boolean sameIncident, double confidence) {
        if (!sameIncident) {
            return Decision.IGNORE;
        }
        if (confidence >= autoConfidence) {
            return Decision.ACT_AUTOMATICALLY;
        }
        if (confidence >= reviewConfidence) {
            return Decision.FLAG_FOR_REVIEW;
        }
        return Decision.IGNORE;
    }
}
