package com.personal_dashboard.backend.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Something the user did that nothing else in Life OS can see: a conversation they started
 * (HELLO), or one line of evidence for a pillar (EVIDENCE).
 *
 * <p>A hello keeps the guess made before it ({@code expected}) beside how it went
 * ({@code actual}) — the gap between the two is the point of the exercise.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "year_moments")
public class YearMoment implements UserOwnedDocument {

    public static final String HELLO = "HELLO";
    public static final String EVIDENCE = "EVIDENCE";

    @Id
    private String id;

    private String userId;

    private String kind;

    /** YearRules.PILLARS; always "people" for a hello. */
    private String pillar;

    private LocalDate date;

    /** Evidence: what was done. Hello: something learned about them. */
    private String text;

    /** Hello only: which small dare (client-side content; keys are permanent). */
    private String step;

    /** Hello only: a first name, if there was one. */
    private String person;

    /** Hello only, 1–5: how well they thought it would go. */
    private Integer expected;

    /** Hello only, 1–5: how it went. */
    private Integer actual;

    /** Hello only: what to ask next time. */
    private String followUp;

    /** The follow-up was asked. */
    private boolean followedUp;

    @CreatedDate
    private Instant createdAt;
}
