package com.personal_dashboard.backend.util;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MoneyFlowTest {

    @Test
    void legacyNullTypeIsSpendingNotIncome() {
        assertTrue(MoneyFlow.isSpending(null));
        assertTrue(MoneyFlow.isSpending("Expense"));
        assertFalse(MoneyFlow.isSpending("Income"));
        assertFalse(MoneyFlow.isSpending("Transfer"));
    }

    @Test
    void transfersMoveTheBalanceByDirection() {
        BigDecimal amount = new BigDecimal("5000");
        assertEquals(new BigDecimal("-5000"), MoneyFlow.balanceEffect("Transfer", "OUT", amount));
        assertEquals(new BigDecimal("-5000"), MoneyFlow.balanceEffect("Transfer", null, amount));
        assertEquals(amount, MoneyFlow.balanceEffect("Transfer", "IN", amount));
        assertEquals(amount, MoneyFlow.balanceEffect("Income", null, amount));
        assertEquals(new BigDecimal("-5000"), MoneyFlow.balanceEffect("Expense", "IN", amount));
    }

    @Test
    void directionOnlyExistsOnTransfers() {
        assertNull(MoneyFlow.normalizeDirection("Expense", "IN"));
        assertEquals("OUT", MoneyFlow.normalizeDirection("Transfer", null));
        assertEquals("IN", MoneyFlow.normalizeDirection("Transfer", "in"));
    }

    @Test
    void flexBudgetExcludesFixedCategoriesAndBillPayments() {
        Set<String> fixed = MoneyFlow.fixedCategorySet(null);
        assertFalse(MoneyFlow.countsTowardBudget("FLEX", "Rent", null, null, null, fixed));
        assertFalse(MoneyFlow.countsTowardBudget("FLEX", " bills ", null, null, null, fixed));
        assertFalse(MoneyFlow.countsTowardBudget("FLEX", "Entertainment", "sub-1", null, null, fixed));
        assertTrue(MoneyFlow.countsTowardBudget("FLEX", "Food", null, null, null, fixed));
        // ALL (and anything unknown) counts every spending row.
        assertTrue(MoneyFlow.countsTowardBudget("ALL", "Rent", null, null, null, fixed));
        assertTrue(MoneyFlow.countsTowardBudget(null, "Rent", "sub-1", null, null, fixed));
    }

    @Test
    void customFixedListReplacesDefaults() {
        Set<String> fixed = MoneyFlow.fixedCategorySet(List.of("Rent"));
        assertTrue(MoneyFlow.countsTowardBudget("FLEX", "Bills", null, null, null, fixed));
        assertFalse(MoneyFlow.countsTowardBudget("FLEX", "rent", null, null, null, fixed));
    }

    @Test
    void purchasesFromSavingsNeverCountAgainstTheBudget() {
        Set<String> fixed = MoneyFlow.fixedCategorySet(null);
        assertFalse(MoneyFlow.countsTowardBudget("ALL", "Shopping", null, "goal-1", null, fixed));
        assertFalse(MoneyFlow.countsTowardBudget("FLEX", "Shopping", null, "goal-1", null, fixed));
        assertTrue(MoneyFlow.countsTowardBudget("ALL", "Shopping", null, " ", null, fixed));
        assertTrue(MoneyFlow.isFromSavings("goal-1"));
        assertFalse(MoneyFlow.isFromSavings(null));
    }

    // ─── Payments that cover several months ───────────────────────────────

    private static final YearMonth DEC = YearMonth.of(2026, 12);

    @Test
    void aYearlyPaymentCountsATwelfthInEachOfItsTwelveMonths() {
        BigDecimal price = new BigDecimal("1200");
        for (int i = 0; i < 12; i++) {
            assertEquals(0, new BigDecimal("100").compareTo(MoneyFlow.shareIn(price, 12, DEC, DEC.plusMonths(i))));
        }
        assertEquals(BigDecimal.ZERO, MoneyFlow.shareIn(price, 12, DEC, DEC.minusMonths(1)));
        assertEquals(BigDecimal.ZERO, MoneyFlow.shareIn(price, 12, DEC, DEC.plusMonths(12)));
    }

    @Test
    void sharesAlwaysAddBackUpToWhatWasPaid() {
        for (String price : List.of("1499", "999.99", "0.05", "100")) {
            for (int months : new int[] {2, 3, 7, 12, 24}) {
                BigDecimal total = BigDecimal.ZERO;
                for (int i = 0; i < months; i++) {
                    total = total.add(MoneyFlow.shareIn(new BigDecimal(price), months, DEC, DEC.plusMonths(i)));
                }
                assertEquals(0, new BigDecimal(price).compareTo(total), price + " over " + months);
            }
        }
        // 1499 / 12 = 124.9166…: the payment month carries the odd paise (same as the client).
        assertEquals(new BigDecimal("124.99"), MoneyFlow.shareIn(new BigDecimal("1499"), 12, DEC, DEC));
        assertEquals(new BigDecimal("124.91"), MoneyFlow.shareIn(new BigDecimal("1499"), 12, DEC, DEC.plusMonths(1)));
    }

    @Test
    void anOrdinaryPaymentCountsOnlyInItsOwnMonth() {
        BigDecimal price = new BigDecimal("450");
        for (Integer covers : new Integer[] {null, 1}) {
            assertEquals(price, MoneyFlow.shareIn(price, covers, DEC, DEC));
            assertEquals(BigDecimal.ZERO, MoneyFlow.shareIn(price, covers, DEC, DEC.plusMonths(1)));
        }
        assertEquals(BigDecimal.ZERO, MoneyFlow.shareIn(null, 12, DEC, DEC));
    }

    @Test
    void onlySpendingThatIsNotAGoalPurchaseCanBeSpread() {
        assertEquals(12, MoneyFlow.normalizeCoverage("Expense", null, 12));
        assertEquals(12, MoneyFlow.normalizeCoverage(null, " ", 12), "legacy untyped rows are spending");
        assertEquals(1, MoneyFlow.normalizeCoverage("Expense", null, 1), "an explicit one month is kept");
        assertEquals(24, MoneyFlow.normalizeCoverage("Expense", null, 600));
        assertNull(MoneyFlow.normalizeCoverage("Expense", null, null));
        assertNull(MoneyFlow.normalizeCoverage("Income", null, 12));
        assertNull(MoneyFlow.normalizeCoverage("Transfer", null, 12));
        assertNull(MoneyFlow.normalizeCoverage("Expense", "goal-1", 12));
    }

    @Test
    void aBillsCycleSaysHowManyMonthsItPaysFor() {
        assertEquals(12, MoneyFlow.cycleMonths("YEAR", 1));
        assertEquals(24, MoneyFlow.cycleMonths("YEAR", 5));
        assertEquals(3, MoneyFlow.cycleMonths("MONTH", 3));
        assertEquals(1, MoneyFlow.cycleMonths(null, null));
        assertEquals(1, MoneyFlow.cycleMonths("DAY", 28));
        assertEquals(3, MoneyFlow.cycleMonths("DAY", 84));
        assertEquals(1, MoneyFlow.cycleMonths("WEEK", 1));
    }

    @Test
    void aSpreadPaymentIsAFixedCostWhateverItsCategory() {
        Set<String> fixed = MoneyFlow.fixedCategorySet(null);
        assertFalse(MoneyFlow.countsTowardBudget("FLEX", "Health", null, null, 12, fixed));
        assertTrue(MoneyFlow.countsTowardBudget("ALL", "Health", null, null, 12, fixed));
        assertTrue(MoneyFlow.countsTowardBudget("FLEX", "Health", null, null, 1, fixed));
    }
}
