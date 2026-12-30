package com.personal_dashboard.backend.util;

import com.personal_dashboard.backend.model.YearKit.Card;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class YearRulesTest {

    private static final LocalDate DAY = LocalDate.of(2027, 1, 4);

    @Test
    void plansNextYearFromMidDecember() {
        assertEquals(2026, YearRules.planningYear(LocalDate.of(2026, 12, 14)));
        assertEquals(2027, YearRules.planningYear(LocalDate.of(2026, 12, 15)));
        assertEquals(2027, YearRules.planningYear(LocalDate.of(2027, 1, 1)));
    }

    @Test
    void aRememberedPhraseComesBackLaterEachTime() {
        Card card = YearRules.review(null, "GOT", DAY);
        assertEquals(new Card(0, "2027-01-05", "2027-01-04"), card);
        card = YearRules.review(card, "GOT", DAY.plusDays(1));
        assertEquals(new Card(1, "2027-01-08", "2027-01-05"), card);
        card = new Card(5, "2027-01-04", "2026-10-26");
        assertEquals(new Card(5, "2027-03-15", "2027-01-04"), YearRules.review(card, "GOT", DAY));
    }

    @Test
    void gettingItRightTwiceInADayClimbsOnce() {
        Card again = YearRules.review(new Card(3, "2027-01-04", "2026-12-19"), "AGAIN", DAY);
        assertEquals(new Card(0, "2027-01-05", "2027-01-04"), again);
        assertEquals(again, YearRules.review(again, "GOT", DAY));
    }

    @Test
    void nearlyKeepsItsPlaceAndComesBackTomorrow() {
        assertEquals(new Card(3, "2027-01-05", "2027-01-04"),
                YearRules.review(new Card(3, "2027-01-04", "2026-12-19"), "NEARLY", DAY));
    }
}
