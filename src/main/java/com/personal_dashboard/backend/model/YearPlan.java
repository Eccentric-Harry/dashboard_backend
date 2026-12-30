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
 * One year on /year: who the user wants to be, in their own words, and one lead focus per
 * season. Only intentions live here — what actually happened is read from the rest of Life OS
 * ({@code YearService.readSignals}), never copied in.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "year_plans")
public class YearPlan implements UserOwnedDocument {

    @Id
    private String id;

    private String userId;

    private int year;

    /** Pillar key (YearRules.PILLARS) → "I'm someone who…". */
    private Map<String, String> statements;

    private List<Season> seasons;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    /** A quarter: one thing leads, at most two others are kept warm. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Season {
        private int quarter;
        private String lead;
        private List<String> keep;
    }
}
