package com.personal_dashboard.backend.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * One outside app a user reads their own data from, one per user and provider.
 * Credentials are encrypted at rest and never leave the server.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "connections")
public class Connection implements UserOwnedDocument {

    public static final String STRAVA = "STRAVA";
    public static final String DUOLINGO = "DUOLINGO";

    /** Keys saved, approval not given yet. */
    public static final String PENDING = "PENDING";
    public static final String CONNECTED = "CONNECTED";
    public static final String NEEDS_RECONNECT = "NEEDS_RECONNECT";

    @Id
    private String id;

    private String userId;

    private String provider;

    private String status;

    /** Who it reads: the athlete's name, or the Duolingo username. */
    private String name;

    /** Why the last sync didn't work, in words for the user; null when it did. */
    private String error;

    private Instant lastSyncedAt;

    /** When every activity was last read again, not only the recent ones. */
    private Instant lastFullSyncAt;

    /** Held while a sync runs, so two never spend the same refresh token. */
    private Instant syncingUntil;

    // ── Strava: the user's own API application, encrypted ───────────────

    private String clientId;
    @ToString.Exclude
    private String clientSecret;
    @ToString.Exclude
    private String accessToken;
    @ToString.Exclude
    private String refreshToken;
    private Instant accessExpiresAt;

    // ── Duolingo: what the public profile said last ─────────────────────

    private Integer streak;
    /** yyyy-MM-dd the running streak began; null without one. */
    private String streakSince;
    private Long totalXp;
    /** Null when the profile has no Spanish course. */
    private Long spanishXp;
    /** yyyy-MM-dd → Spanish XP gained, only for days a gain was seen. */
    private Map<String, Integer> xpByDay;

    /** Days with Spanish practice, oldest first. */
    public List<String> practisedDays() {
        return xpByDay == null ? List.of() : xpByDay.keySet().stream().sorted().toList();
    }
}
