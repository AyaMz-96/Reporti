package com.example.Reporti.model;

/** Where a report stands in the duplicate-detection workflow (null on the report = never flagged). */
public enum DuplicateStatus {
    /** The AI thinks it is a duplicate but was not sure enough: waiting for a manager's decision. */
    SUSPECTED,
    /** Merged into another report (archived, its media moved to the report that stays). */
    MERGED,
    /** Removed as a duplicate of another report (archived). */
    REMOVED,
    /** A manager checked it and decided it is NOT a duplicate. */
    DISMISSED
}
