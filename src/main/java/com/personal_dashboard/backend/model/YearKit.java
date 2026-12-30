package com.personal_dashboard.backend.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.List;
import java.util.Map;

/**
 * What the user carries from year to year, one document each: their answers to the questions
 * people always ask, and their Spanish phrases. Written with single-field atomic updates in
 * {@code YearService}, so two tabs never overwrite each other.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "year_kits")
public class YearKit implements UserOwnedDocument {

    @Id
    private String id;

    /** Unique — MongoIndexInitializer's year_kits.userId index keeps it one per user. */
    private String userId;

    /** Question key → a two- or three-line answer. */
    private Map<String, String> stories;

    /** Phrase key → where it stands. A phrase never reviewed is absent. */
    private Map<String, Card> cards;

    /** Phrases the user added; the starter deck is client-side content. */
    private List<Phrase> custom;

    /** Days with at least one phrase reviewed, yyyy-MM-dd. */
    private List<String> practised;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Card {
        /** 0–5, YearRules.INTERVALS. */
        private int box;
        /** yyyy-MM-dd */
        private String due;
        private String last;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Phrase {
        private String key;
        private String es;
        private String en;
    }
}
