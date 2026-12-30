package com.personal_dashboard.backend.util;

import com.personal_dashboard.backend.model.YearKit;

import java.time.LocalDate;
import java.time.Month;
import java.util.Set;

/**
 * The few rules /year owns. Pure; the guest API ports them line for line
 * (mocks/guest-year.ts) — change both together.
 */
public final class YearRules {

    /** The parts of the life being built. Keys are stored, so they are permanent. */
    public static final Set<String> PILLARS = Set.of("health", "calm", "food", "people", "story");

    /** What can lead a season. Keys are stored, so they are permanent. */
    public static final Set<String> FOCUSES = Set.of("run", "strength", "food", "calm", "hello", "english", "spanish");

    /** Days until a phrase comes back, by box. */
    static final int[] INTERVALS = {1, 3, 7, 16, 35, 70};

    private YearRules() {
    }

    /** From mid-December the year worth planning is the next one. */
    public static int planningYear(LocalDate today) {
        return today.getMonth() == Month.DECEMBER && today.getDayOfMonth() >= 15 ? today.getYear() + 1 : today.getYear();
    }

    /**
     * Where a phrase goes after being said out loud. GOT climbs one box, but only once a day —
     * getting it right a minute after getting it wrong is not remembering. NEARLY holds its box
     * and comes back tomorrow; AGAIN starts over tomorrow.
     */
    public static YearKit.Card review(YearKit.Card card, String result, LocalDate today) {
        boolean seenToday = card != null && today.toString().equals(card.getLast());
        int box = card == null ? 0 : card.getBox();
        int days = 1;
        switch (result) {
            case "GOT" -> {
                if (seenToday) return card;
                if (card != null) box = Math.min(box + 1, INTERVALS.length - 1);
                days = INTERVALS[box];
            }
            case "AGAIN" -> box = 0;
            default -> { }
        }
        return YearKit.Card.builder().box(box).due(today.plusDays(days).toString()).last(today.toString()).build();
    }
}
