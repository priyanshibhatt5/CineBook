package com.cinebook.show;

/**
 * Phase 3C inventory statuses only.
 * {@code HELD} and {@code BOOKED} are intentionally deferred to Phases 4 and 5.
 */
public enum ShowSeatStatus {
    AVAILABLE,
    BLOCKED,
    MAINTENANCE
}
