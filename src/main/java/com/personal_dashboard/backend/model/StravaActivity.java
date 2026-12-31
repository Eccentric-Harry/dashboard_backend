package com.personal_dashboard.backend.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDate;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "strava_activities")
public class StravaActivity implements UserOwnedDocument {

    @Id
    private String id;

    private String userId;

    private String stravaEmbedId;

    private String stravaToken;

    private LocalDate date;

    private String activityName;
    private String sportType;
    private Double distanceKm;
    private String movingTime;
    private Double movingTimeMinutes;
    private Integer elevationGainMeters;
    private Double paceMinPerKm;
    private String source;
    private java.time.Instant startTime;
    private String activityUrl;

    /** Strava's own id, set only on rows the Strava connection copied in. */
    private Long stravaId;

    /**
     * Set only on copied rows. Strava's API terms allow keeping a copy for seven days, so each
     * sync pushes this out and a TTL index drops whatever Strava stopped confirming.
     */
    private Instant expiresAt;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;
}
