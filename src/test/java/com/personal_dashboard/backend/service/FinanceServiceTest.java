package com.personal_dashboard.backend.service;

import com.personal_dashboard.backend.dto.FinanceAccountDTO;
import com.personal_dashboard.backend.dto.ReclassifyResultDTO;
import com.personal_dashboard.backend.dto.request.BudgetUpdateRequest;
import com.personal_dashboard.backend.dto.request.CategoryReclassifyRequest;
import com.personal_dashboard.backend.dto.request.TransactionRequest;
import com.personal_dashboard.backend.model.DailyFinancialLog;
import com.personal_dashboard.backend.model.FinanceAccount;
import com.personal_dashboard.backend.model.FinancialTotals;
import com.personal_dashboard.backend.model.FinancialTransaction;
import com.personal_dashboard.backend.model.Subscription;
import com.personal_dashboard.backend.repository.DailyFinancialLogRepository;
import com.personal_dashboard.backend.repository.FinanceAccountRepository;
import com.personal_dashboard.backend.security.UserContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FinanceServiceTest {

    @Mock
    private DailyFinancialLogRepository logRepository;

    @Mock
    private FinanceAccountRepository accountRepository;

    @InjectMocks
    private FinanceService financeService;

    private FinanceAccount account;

    @BeforeEach
    void setUp() {
        UserContext.setUserId("u1");
        account = FinanceAccount.builder().userId("u1").balance(new BigDecimal("10000")).build();
        lenient().when(accountRepository.findByUserId("u1")).thenReturn(Optional.of(account));
        lenient().when(accountRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(logRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private static TransactionRequest request(String type, String direction, String category, String amount) {
        return TransactionRequest.builder()
                .description("x").amount(new BigDecimal(amount)).category(category)
                .type(type).direction(direction).date("2026-09-28").build();
    }

    @Test
    void transferOutLowersBalanceButIsNotSpending() {
        DailyFinancialLog day = DailyFinancialLog.builder().userId("u1").dateString("2026-09-28").build();
        when(logRepository.findByUserIdAndDateString("u1", "2026-09-28")).thenReturn(Optional.of(day));

        financeService.createTransaction(request("Transfer", null, "Family", "5000"));

        assertEquals(new BigDecimal("5000"), account.getBalance());
        FinancialTotals totals = day.getDailyTotals();
        assertEquals(0, totals.getTotalExpense().signum(), "a transfer must never count as spending");
        assertEquals(new BigDecimal("5000"), totals.getTotalTransferOut());
        FinancialTransaction saved = day.getTransactions().get("Family").get(0);
        assertEquals("OUT", saved.getDirection());
    }

    @Test
    void transferInRaisesBalanceButIsNotIncome() {
        DailyFinancialLog day = DailyFinancialLog.builder().userId("u1").dateString("2026-09-28").build();
        when(logRepository.findByUserIdAndDateString("u1", "2026-09-28")).thenReturn(Optional.of(day));

        financeService.createTransaction(request("Transfer", "IN", "Loan Recovery", "2000"));

        assertEquals(new BigDecimal("12000"), account.getBalance());
        assertEquals(0, day.getDailyTotals().getTotalIncome().signum());
        assertEquals(new BigDecimal("2000"), day.getDailyTotals().getTotalTransferIn());
    }

    @Test
    void editKeepsTheBillLinkWhenTheFormOmitsIt() {
        FinancialTransaction paid = FinancialTransaction.builder()
                .id("tx1").description("Netflix").amount(new BigDecimal("199")).type("Expense")
                .subscriptionId("sub-9").timestamp(Instant.parse("2026-09-28T06:00:00Z")).build();
        DailyFinancialLog day = dayWith("Subscriptions", paid);
        when(logRepository.findByUserId("u1")).thenReturn(List.of(day));
        when(logRepository.findByUserIdAndDateString(anyString(), anyString())).thenReturn(Optional.of(day));

        financeService.updateTransaction("tx1", request("Expense", null, "Subscriptions", "249"));

        FinancialTransaction edited = day.getTransactions().get("Subscriptions").get(0);
        assertEquals("sub-9", edited.getSubscriptionId());
        assertEquals(new BigDecimal("249"), edited.getAmount());
        // 10000 + 199 (reversed) − 249 (re-applied)
        assertEquals(new BigDecimal("9950"), account.getBalance());
    }

    @Test
    void editKeepsTheGoalLinkWhenTheFormOmitsIt() {
        FinancialTransaction setAside = FinancialTransaction.builder()
                .id("tx2").description("Set aside").amount(new BigDecimal("5000")).type("Transfer").direction("OUT")
                .goalId("goal-1").timestamp(Instant.parse("2026-09-28T06:00:00Z")).build();
        DailyFinancialLog day = dayWith("Savings", setAside);
        when(logRepository.findByUserId("u1")).thenReturn(List.of(day));
        when(logRepository.findByUserIdAndDateString(anyString(), anyString())).thenReturn(Optional.of(day));

        financeService.updateTransaction("tx2", request("Transfer", "OUT", "Savings", "6000"));

        assertEquals("goal-1", day.getTransactions().get("Savings").get(0).getGoalId());
    }

    @Test
    void goalMoneyIsDerivedFromLinkedRows() {
        DailyFinancialLog sep = dayWith("Savings", FinancialTransaction.builder()
                .id("a").amount(new BigDecimal("20000")).type("Transfer").direction("OUT").goalId("phone").build());
        sep.setDateString("2026-09-01");
        sep.getTransactions().get("Savings").add(FinancialTransaction.builder()
                .id("b").amount(new BigDecimal("3000")).type("Transfer").direction("IN").goalId("phone").build());
        // Unlinked savings and ordinary spending never touch a goal.
        sep.getTransactions().get("Savings").add(FinancialTransaction.builder()
                .id("c").amount(new BigDecimal("999")).type("Transfer").direction("OUT").build());
        DailyFinancialLog oct = dayWith("Savings", FinancialTransaction.builder()
                .id("d").amount(new BigDecimal("15000")).type("Transfer").direction("OUT").goalId("phone").build());
        oct.setDateString("2026-10-01");
        oct.getTransactions().put("Shopping", new ArrayList<>(List.of(FinancialTransaction.builder()
                .id("e").amount(new BigDecimal("1200")).type("Expense").goalId("phone").build())));
        when(logRepository.findByUserId("u1")).thenReturn(List.of(oct, sep));

        FinanceService.GoalTally phone = financeService.tallyGoals().get("phone");

        assertEquals(new BigDecimal("35000"), phone.setAside());
        assertEquals(new BigDecimal("3000"), phone.takenOut());
        assertEquals(new BigDecimal("32000"), phone.saved());
        assertEquals(new BigDecimal("1200"), phone.spent());
        assertEquals(2, phone.contributions());
        assertEquals("2026-09-01", phone.firstDate());
        assertEquals("2026-10-01", phone.lastDate());
        assertEquals(1, financeService.tallyGoals().size());
    }

    @Test
    void incomePlanIsStoredAndReturned() {
        FinanceAccountDTO dto = financeService.updateIncomePlan(
                com.personal_dashboard.backend.dto.request.IncomePlanRequest.builder()
                        .takeHomeMonthly(new BigDecimal("85000")).payday(1).build());

        assertEquals(85000.0, dto.getTakeHomeMonthly());
        assertEquals(1, dto.getPayday());
        assertEquals(new BigDecimal("85000"), account.getTakeHomeMonthly());
    }

    @Test
    void reclassifyTurnsLegacyHomeSpendingIntoFamilyTransfersWithoutMovingBalance() {
        FinancialTransaction gold = FinancialTransaction.builder()
                .id("g").description("Gold").amount(new BigDecimal("30000")).type("Expense").build();
        FinancialTransaction food = FinancialTransaction.builder()
                .id("f").description("Lunch").amount(new BigDecimal("200")).type("Expense").build();
        DailyFinancialLog day = dayWith("To Home", gold);
        day.getTransactions().put("Food", new ArrayList<>(List.of(food)));
        day.setDailyTotals(FinancialTotals.builder().totalExpense(new BigDecimal("30200")).build());
        when(logRepository.findByUserId("u1")).thenReturn(List.of(day));

        ReclassifyResultDTO result = financeService.reclassifyCategory(CategoryReclassifyRequest.builder()
                .category("To Home").targetCategory("Family").type("Transfer").direction("OUT").build());

        assertEquals(1, result.getUpdated());
        assertEquals(0.0, result.getBalanceDelta());
        assertEquals(new BigDecimal("10000"), account.getBalance());
        assertFalse(day.getTransactions().containsKey("To Home"));
        assertEquals("Transfer", day.getTransactions().get("Family").get(0).getType());
        assertEquals(0, new BigDecimal("200").compareTo(day.getDailyTotals().getTotalExpense()));
        assertEquals(0, new BigDecimal("30000").compareTo(day.getDailyTotals().getTotalTransferOut()));
    }

    @Test
    void reclassifyWithoutTypeIsAPureMergeThatKeepsEachRowsType() {
        FinancialTransaction jio = FinancialTransaction.builder()
                .id("j").description("Jio").amount(new BigDecimal("399")).type("Expense").build();
        DailyFinancialLog day = dayWith("Bills & Utilities", jio);
        day.getTransactions().put("Bills", new ArrayList<>());
        when(logRepository.findByUserId("u1")).thenReturn(List.of(day));

        financeService.reclassifyCategory(CategoryReclassifyRequest.builder()
                .category("Bills & Utilities").targetCategory("Bills").build());

        assertEquals(List.of(jio), day.getTransactions().get("Bills"));
        assertEquals("Expense", jio.getType());
        assertNull(jio.getDirection());
    }

    @Test
    void budgetScopeIsOptionalAndDefaultsToAll() {
        FinanceAccountDTO initial = financeService.getAccount();
        assertEquals("ALL", initial.getBudgetScope());
        assertTrue(initial.getFixedCategories().contains("Rent"));

        FinanceAccountDTO flex = financeService.updateBudget(BudgetUpdateRequest.builder()
                .monthlyBudget(new BigDecimal("12000")).budgetScope("FLEX")
                .fixedCategories(List.of(" Rent ", "Bills", "Rent")).build());
        assertEquals("FLEX", flex.getBudgetScope());
        assertEquals(List.of("Rent", "Bills"), flex.getFixedCategories());

        // A budget-only update must not reset the scope.
        FinanceAccountDTO amountOnly = financeService.setMonthlyBudget(new BigDecimal("15000"));
        assertEquals("FLEX", amountOnly.getBudgetScope());
        assertEquals(15000.0, amountOnly.getMonthlyBudget());
    }

    private static DailyFinancialLog dayWith(String category, FinancialTransaction tx) {
        Map<String, List<FinancialTransaction>> byCategory = new LinkedHashMap<>();
        byCategory.put(category, new ArrayList<>(List.of(tx)));
        return DailyFinancialLog.builder()
                .userId("u1").dateString("2026-09-28")
                .dailyTotals(FinancialTotals.builder().totalExpense(tx.getAmount()).build())
                .transactions(byCategory)
                .build();
    }

    // ─── Everyday CRUD ────────────────────────────────────────────────────

    @Test
    void incomeRaisesTheBalanceAndTheDaysIncome() {
        DailyFinancialLog day = DailyFinancialLog.builder().userId("u1").dateString("2026-09-28").build();
        when(logRepository.findByUserIdAndDateString("u1", "2026-09-28")).thenReturn(Optional.of(day));

        financeService.createTransaction(request("Income", null, "Salary", "85000"));

        assertEquals(new BigDecimal("95000"), account.getBalance());
        assertEquals(new BigDecimal("85000"), day.getDailyTotals().getTotalIncome());
        assertEquals(0, day.getDailyTotals().getTotalExpense().signum());
    }

    @Test
    void deletingAnExpenseGivesTheMoneyBackAndTidiesTheDay() {
        FinancialTransaction lunch = FinancialTransaction.builder()
                .id("tx1").description("Lunch").amount(new BigDecimal("450")).type("Expense").build();
        DailyFinancialLog day = dayWith("Food", lunch);
        when(logRepository.findByUserId("u1")).thenReturn(List.of(day));

        financeService.deleteTransaction("tx1");

        assertEquals(new BigDecimal("10450"), account.getBalance());
        assertEquals(0, day.getDailyTotals().getTotalExpense().signum());
        assertTrue(day.getTransactions().isEmpty(), "an emptied category must not linger as a phantom bucket");
    }

    @Test
    void movingATransactionToAnotherDayMovesItsTotalsToo() {
        FinancialTransaction lunch = FinancialTransaction.builder()
                .id("tx1").description("Lunch").amount(new BigDecimal("450")).type("Expense")
                .timestamp(Instant.parse("2026-09-27T06:30:00Z")).build();
        DailyFinancialLog from = dayWith("Food", lunch);
        from.setDateString("2026-09-27");
        DailyFinancialLog to = DailyFinancialLog.builder().userId("u1").dateString("2026-09-28").build();
        when(logRepository.findByUserId("u1")).thenReturn(List.of(from));
        when(logRepository.findByUserIdAndDateString("u1", "2026-09-28")).thenReturn(Optional.of(to));

        financeService.updateTransaction("tx1", request("Expense", null, "Food", "450"));

        assertEquals(0, from.getDailyTotals().getTotalExpense().signum());
        assertEquals(new BigDecimal("450"), to.getDailyTotals().getTotalExpense());
        assertEquals("tx1", to.getTransactions().get("Food").get(0).getId());
        assertEquals(new BigDecimal("10000"), account.getBalance());
    }

    @Test
    void anUnknownTransactionIsRefusedWithoutTouchingAnything() {
        when(logRepository.findByUserId("u1")).thenReturn(List.of());

        assertThrows(IllegalArgumentException.class, () -> financeService.deleteTransaction("nope"));
        assertThrows(IllegalArgumentException.class,
                () -> financeService.updateTransaction("nope", request("Expense", null, "Food", "1")));
        verify(logRepository, never()).save(any());
        assertEquals(new BigDecimal("10000"), account.getBalance());
    }

    // ─── Payments that cover several months ───────────────────────────────

    @Test
    void aYearlyPaymentLeavesTheBalanceInFullOnTheDay() {
        DailyFinancialLog day = DailyFinancialLog.builder().userId("u1").dateString("2026-09-28").build();
        when(logRepository.findByUserIdAndDateString("u1", "2026-09-28")).thenReturn(Optional.of(day));
        TransactionRequest yearly = request("Expense", null, "Subscriptions", "1200");
        yearly.setCoversMonths(12);

        assertEquals(12, financeService.createTransaction(yearly).getCoversMonths());

        assertEquals(new BigDecimal("8800"), account.getBalance());
        assertEquals(new BigDecimal("1200"), day.getDailyTotals().getTotalExpense());
        assertEquals(12, day.getTransactions().get("Subscriptions").get(0).getCoversMonths());
    }

    @Test
    void editKeepsTheCoverageUnlessTheFormChangesItOrTheTypeCannotHaveOne() {
        DailyFinancialLog day = dayWith("Subscriptions", yearly("tx1", "1200", 12));
        when(logRepository.findByUserId("u1")).thenReturn(List.of(day));
        when(logRepository.findByUserIdAndDateString(anyString(), anyString())).thenReturn(Optional.of(day));

        assertEquals(12, financeService.updateTransaction("tx1",
                request("Expense", null, "Subscriptions", "1300")).getCoversMonths());

        TransactionRequest justThisMonth = request("Expense", null, "Subscriptions", "1300");
        justThisMonth.setCoversMonths(1);
        assertEquals(1, financeService.updateTransaction("tx1", justThisMonth).getCoversMonths());

        TransactionRequest income = request("Income", null, "Refund", "1300");
        income.setCoversMonths(12);
        assertNull(financeService.updateTransaction("tx1", income).getCoversMonths());
    }

    @Test
    void aMonthCountsItsOwnRowsPlusItsShareOfEarlierPayments() {
        DailyFinancialLog december = dayWith("Subscriptions", yearly("yearly", "1200", 12));
        december.setDateString("2026-12-14");
        DailyFinancialLog lapsed = dayWith("Subscriptions", yearly("lapsed", "600", 3));
        lapsed.setDateString("2026-11-01");
        DailyFinancialLog february = dayWith("Food", FinancialTransaction.builder()
                .id("lunch").amount(new BigDecimal("300")).type("Expense").build());
        february.setDateString("2027-02-09");
        when(logRepository.findByUserIdAndDateStringBetween("u1", "2025-03-01", "2027-02-28"))
                .thenReturn(List.of(lapsed, december, february));

        List<FinanceService.MonthEntry> entries = financeService.getMonthEntries(YearMonth.of(2027, 2));

        assertEquals(2, entries.size(), "the three-month plan ended in January");
        FinanceService.MonthEntry share = entries.get(0);
        assertTrue(share.carried());
        assertEquals(0, new BigDecimal("100").compareTo(share.counted()));
        assertEquals(1200.0, share.transaction().getAmount(), "the row still says what was paid");
        assertFalse(entries.get(1).carried());
        assertEquals(new BigDecimal("300"), entries.get(1).counted());
    }

    @Test
    void theMonthItWasPaidInCountsOnlyItsShare() {
        DailyFinancialLog december = dayWith("Subscriptions", yearly("yearly", "1499", 12));
        december.setDateString("2026-12-14");
        when(logRepository.findByUserIdAndDateStringBetween(anyString(), anyString(), anyString()))
                .thenReturn(List.of(december));

        FinanceService.MonthEntry paid = financeService.getMonthEntries(YearMonth.of(2026, 12)).get(0);

        assertFalse(paid.carried());
        assertEquals(new BigDecimal("124.99"), paid.counted());
    }

    @Test
    void pastPaymentsOfAYearlyBillAreSpreadOnce() {
        FinancialTransaction linked = yearly("linked", "1499", null);
        linked.setSubscriptionId("prime");
        FinancialTransaction named = yearly("named", "1499", null);
        named.setDescription("Amazon Prime renewal");
        FinancialTransaction monthlyBefore = yearly("monthly", "299", null);
        monthlyBefore.setSubscriptionId("prime");
        FinancialTransaction byHand = yearly("byHand", "1499", 1);
        byHand.setSubscriptionId("prime");
        FinancialTransaction otherBill = yearly("other", "1499", null);
        otherBill.setDescription("Amazon Prime");
        otherBill.setSubscriptionId("something-else");
        DailyFinancialLog day = dayWith("Subscriptions", linked);
        day.getTransactions().get("Subscriptions").addAll(List.of(named, monthlyBefore, byHand, otherBill));
        when(logRepository.findByUserId("u1")).thenReturn(List.of(day));
        Subscription prime = Subscription.builder().id("prime").userId("u1").name("Amazon Prime")
                .cost(new BigDecimal("1499")).intervalUnit("YEAR").intervalCount(1).build();

        assertEquals(2, financeService.spreadPastPayments(prime));
        assertEquals(0, financeService.spreadPastPayments(prime), "a second run finds nothing");

        assertEquals(12, linked.getCoversMonths());
        assertEquals(12, named.getCoversMonths());
        assertNull(monthlyBefore.getCoversMonths(), "₹299 a month before going yearly stays monthly");
        assertEquals(1, byHand.getCoversMonths(), "a choice made by hand is never overridden");
        assertNull(otherBill.getCoversMonths());
        assertEquals(new BigDecimal("10000"), account.getBalance());
    }

    @Test
    void aMonthlyBillNeverSpreadsAnything() {
        Subscription monthly = Subscription.builder().id("s").userId("u1").name("Netflix")
                .cost(new BigDecimal("199")).build();
        assertEquals(0, financeService.spreadPastPayments(monthly));
        verify(logRepository, never()).findByUserId(anyString());
    }

    private static FinancialTransaction yearly(String id, String amount, Integer coversMonths) {
        return FinancialTransaction.builder().id(id).description("Plan").amount(new BigDecimal(amount))
                .type("Expense").coversMonths(coversMonths).timestamp(Instant.parse("2026-09-28T06:00:00Z")).build();
    }
}
