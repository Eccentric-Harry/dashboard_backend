package com.personal_dashboard.backend.service;

import com.personal_dashboard.backend.dto.TransactionDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

/** The month summary Home and the budget read — it must agree with /finance's own maths. */
@ExtendWith(MockitoExtension.class)
class DashboardSpendingSummaryTest {

    private static final YearMonth FEB = YearMonth.of(2027, 2);

    @Mock
    private FinanceService financeService;

    @InjectMocks
    private DashboardService dashboardService;

    private static FinanceService.MonthEntry entry(String type, String category, double paid, String counted,
            Integer covers, boolean carried) {
        return new FinanceService.MonthEntry(TransactionDTO.builder().type(type).category(category).amount(paid)
                .coversMonths(covers).date("2027-02-09T06:00:00Z").build(), new BigDecimal(counted), carried);
    }

    private Map<String, Object> summaryUnder(String scope) {
        when(financeService.getBudgetSettings()).thenReturn(
                new FinanceService.BudgetSettings(new BigDecimal("10000"), scope, List.of("Rent")));
        when(financeService.getMonthEntries(FEB)).thenReturn(List.of(
                entry("Expense", "Health", 6000, "500", 12, true),
                entry(null, "Food", 300, "300", null, false),
                entry("Expense", "Rent", 8000, "8000", null, false),
                entry("Transfer", "Family", 5000, "5000", null, false),
                entry("Income", "Salary", 85000, "85000", null, false)));
        return dashboardService.getSpendingSummary(FEB);
    }

    @Test
    void anAllBudgetCountsTheShareOfAYearlyPaymentNotItsPrice() {
        Map<String, Object> summary = summaryUnder("ALL");
        assertEquals(8800.0, summary.get("totalSpent"));
        assertEquals(8800.0, summary.get("budgetedSpent"));
        assertEquals(1200.0, summary.get("budgetRemaining"));
        assertEquals(500.0, ((Map<?, ?>) summary.get("categoryBreakdown")).get("Health"));
        assertEquals(5000.0, summary.get("transferredOut"));
        assertEquals(4L, summary.get("transactionCount"), "a carried share isn't a transaction this month");
    }

    @Test
    void aFlexBudgetTreatsItAsAFixedCost() {
        Map<String, Object> summary = summaryUnder("FLEX");
        assertEquals(300.0, summary.get("budgetedSpent"));
        assertEquals(8500.0, summary.get("fixedSpent"));
    }
}
