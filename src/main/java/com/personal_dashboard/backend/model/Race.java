package com.personal_dashboard.backend.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.LocalDate;

/**
 * A running event: a bib on the race wall (/year?view=races) while it is ahead, a medal once
 * finished. A race not run is SKIPPED — off the wall, never counted against anyone.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "races")
public class Race implements UserOwnedDocument {

    public static final String PLANNED = "PLANNED";
    public static final String FINISHED = "FINISHED";
    public static final String SKIPPED = "SKIPPED";

    @Id
    private String id;

    private String userId;

    private String name;

    private LocalDate date;

    private Double distanceKm;

    private String city;

    /** The organiser's page. Shown as a link, never fetched. */
    private String url;

    private String bib;

    private String status;

    private Integer finishSeconds;

    /** One line to remember it by. */
    private String memory;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;
}
