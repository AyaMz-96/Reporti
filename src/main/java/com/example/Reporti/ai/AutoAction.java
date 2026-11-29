package com.example.Reporti.ai;

/** What the system does on its own when the AI is confident that a new report is a duplicate. */
public enum AutoAction {
    /** Merge the new report into the existing one (its photos move to the existing report). */
    MERGE,
    /** Remove the new report as a duplicate (archived, nothing moved). */
    REMOVE,
    /** Never act alone: only flag it for a manager to review. */
    FLAG_ONLY;

    public static AutoAction parse(String value) {
        if (value == null || value.isBlank()) {
            return MERGE;
        }
        try {
            return AutoAction.valueOf(value.trim().toUpperCase().replace('-', '_'));
        } catch (IllegalArgumentException e) {
            return MERGE;
        }
    }
}
