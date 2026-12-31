package com.personal_dashboard.backend.dto;

import java.time.Instant;

/** What the app may know about a connection. Keys and tokens are never in here. */
public record ConnectionView(
        String provider,
        /** NOT_CONNECTED, CONNECTED or NEEDS_RECONNECT */
        String status,
        /** Strava keys are stored, so approving again needs no typing. */
        boolean hasKeys,
        String name,
        String error,
        Instant lastSyncedAt,
        DuolingoStats duolingo) {

    /** {@code spanishXp} is null when the profile has no Spanish course. */
    public record DuolingoStats(int streak, long totalXp, Long spanishXp, int spanishXpThisWeek) {
    }
}
