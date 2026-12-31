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
import java.util.List;
import java.util.Map;

/**
 * One small if-then plan for one week: "When {cue}, I'll {action}". One per user and week.
 * Only days it was kept are stored; a day without one is unknown, never recorded as a miss.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "year_promises")
public class YearPromise implements UserOwnedDocument {

    public static final String FULL = "FULL";
    public static final String SMALL = "SMALL";

    @Id
    private String id;

    private String userId;

    /** The week's Monday, yyyy-MM-dd. */
    private String weekStart;

    /** The client's day it was made, yyyy-MM-dd. Days before it were never promised. */
    private String madeOn;

    /** YearRules.FOCUSES */
    private String focus;

    private String cue;
    private String action;

    /** The version for a hard day. It counts the same. */
    private String small;

    /** 1 = Monday … 7 = Sunday. */
    private List<Integer> days;

    /** HH:mm, or null for no reminder. */
    private String remindAt;

    /** Calendar items made for the reminder: yyyy-MM-dd → item id. */
    private Map<String, String> reminders;

    /** yyyy-MM-dd → FULL | SMALL */
    private Map<String, String> kept;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;
}
