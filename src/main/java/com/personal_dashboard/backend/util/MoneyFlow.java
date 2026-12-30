package com.personal_dashboard.backend.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The single definition of what a finance transaction <em>means</em> — every total, budget
 * and balance in the app classifies money through here, so /finance, /home and the
 * dashboard aggregates can never disagree about what counts as spending.
 *
 * <p>Three kinds of money movement:
 * <ul>
 *   <li><b>Expense</b> — your own spending. Counts toward spending, the budget and the
 *       category breakdown.</li>
 *   <li><b>Income</b> — money you earned or received to spend.</li>
 *   <li><b>Transfer</b> — money that moves but is not consumption: sent home to family,
 *       lent to a friend, a loan paid back to you, moved into savings. It changes the
 *       running balance (OUT lowers it, IN raises it) but is excluded from spending,
 *       income, the budget and every "where did my money go" breakdown.</li>
 * </ul>
 *
 * <p>A {@code null} type is <b>spending</b>, not income: legacy rows written before the type
 * was persisted were all expenses (see DashboardService history — 140 of 301 production rows
 * once had no type). Keep this rule identical to {@code lib/finance-ledger.ts#txKind}.
 */
public final class MoneyFlow {

    public static final String EXPENSE = "Expense";
    public static final String INCOME = "Income";
    public static final String TRANSFER = "Transfer";

    public static final String OUT = "OUT";
    public static final String IN = "IN";

    public static final String SCOPE_ALL = "ALL";
    public static final String SCOPE_FLEX = "FLEX";

    /**
     * Categories treated as fixed costs when the budget covers flexible spending only
     * (Monarch-style flex budgeting). The user can override the list per account; a
     * transaction linked to a recurring bill is always fixed regardless of category.
     */
    public static final List<String> DEFAULT_FIXED_CATEGORIES = List.of(
            "Rent", "Bills", "Bills & Utilities", "Utilities", "Subscriptions", "Insurance", "EMI");

    /** The longest stretch one payment can be spread over (a two-year plan). */
    public static final int MAX_COVER_MONTHS = 24;

    private MoneyFlow() {
    }

    public static boolean isIncome(String type) {
        return INCOME.equalsIgnoreCase(type);
    }

    public static boolean isTransfer(String type) {
        return TRANSFER.equalsIgnoreCase(type);
    }

    /** Spending = anything that is neither income nor a transfer (so legacy null types count). */
    public static boolean isSpending(String type) {
        return !isIncome(type) && !isTransfer(type);
    }

    /** A transfer's direction, defaulting to OUT; {@code null} for non-transfers. */
    public static String normalizeDirection(String type, String direction) {
        if (!isTransfer(type)) {
            return null;
        }
        return IN.equalsIgnoreCase(direction) ? IN : OUT;
    }

    /** How a transaction moves the running Total Balance: + for money in, − for money out. */
    public static BigDecimal balanceEffect(String type, String direction, BigDecimal amount) {
        if (amount == null) {
            return BigDecimal.ZERO;
        }
        boolean moneyIn = isIncome(type) || (isTransfer(type) && IN.equalsIgnoreCase(direction));
        return moneyIn ? amount : amount.negate();
    }

    public static String normalizeScope(String scope) {
        return SCOPE_FLEX.equalsIgnoreCase(scope) ? SCOPE_FLEX : SCOPE_ALL;
    }

    /** Lower-cased lookup set for {@link #isFixed}; falls back to the defaults when unset. */
    public static Set<String> fixedCategorySet(Collection<String> configured) {
        Collection<String> source = configured == null ? DEFAULT_FIXED_CATEGORIES : configured;
        return source.stream()
                .filter(c -> c != null && !c.isBlank())
                .map(c -> c.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    // ─── Payments that cover several months ───────────────────────────────

    /**
     * How many months a payment covers, as stored: only spending that isn't a savings-goal
     * purchase can be spread. {@code null} = never said (one month); an explicit 1 is kept, so
     * a row the user set to "just this month" is never spread again by the backfill.
     */
    public static Integer normalizeCoverage(String type, String goalId, Integer coversMonths) {
        if (coversMonths == null || !isSpending(type) || isFromSavings(goalId)) {
            return null;
        }
        return Math.clamp(coversMonths, 1, MAX_COVER_MONTHS);
    }

    /** Whether a payment's cost is shared across more than one month. */
    public static boolean isSpread(Integer coversMonths) {
        return coversMonths != null && coversMonths > 1;
    }

    /** Whole months one cycle of a bill pays for: yearly → 12, quarterly → 3, 28 days → 1. */
    public static int cycleMonths(String unit, Integer count) {
        long n = count == null || count < 1 ? 1 : count;
        long months = switch (unit == null ? "MONTH" : unit) {
            case "DAY" -> Math.round(n / 30.4375);
            case "WEEK" -> Math.round(7 * n / 30.4375);
            case "YEAR" -> 12 * n;
            default -> n;
        };
        return (int) Math.clamp(months, 1L, MAX_COVER_MONTHS);
    }

    /**
     * What a spending row costs {@code month}. A yearly plan paid in December counts a twelfth
     * in December and in each of the eleven months after it, so the month it was paid isn't
     * blamed for the whole year. Shares are equal to the paisa; the payment month carries the
     * rounding remainder, so they always add back up to the amount paid. The balance is never
     * spread — the money left on the day. Keep identical to
     * {@code lib/finance-ledger.ts#monthShares}.
     */
    public static BigDecimal shareIn(BigDecimal amount, Integer coversMonths, YearMonth paidIn, YearMonth month) {
        if (amount == null) {
            return BigDecimal.ZERO;
        }
        int months = isSpread(coversMonths) ? coversMonths : 1;
        long index = ChronoUnit.MONTHS.between(paidIn, month);
        if (index < 0 || index >= months) {
            return BigDecimal.ZERO;
        }
        if (months == 1) {
            return amount;
        }
        BigDecimal share = amount.divide(BigDecimal.valueOf(months), 2, RoundingMode.DOWN);
        return index > 0 ? share : amount.subtract(share.multiply(BigDecimal.valueOf(months - 1L)));
    }

    /**
     * A fixed cost: in a fixed category, paid against a recurring bill, or paid up front for
     * several months (a commitment, however it's filed).
     */
    public static boolean isFixed(String category, String subscriptionId, Integer coversMonths,
            Set<String> fixedLower) {
        if (isSpread(coversMonths) || (subscriptionId != null && !subscriptionId.isBlank())) {
            return true;
        }
        return category != null && fixedLower.contains(category.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * A purchase paid for from a savings goal. It is still spending — the money is gone —
     * but it was planned and saved for over earlier months, so it never counts against
     * this month's budget (otherwise buying the phone you saved for reads as "₹1.5L over").
     */
    public static boolean isFromSavings(String goalId) {
        return goalId != null && !goalId.isBlank();
    }

    /**
     * Whether a spending row counts against the monthly budget under {@code scope}. Keep
     * identical to {@code lib/finance-ledger.ts#countsTowardBudget}.
     */
    public static boolean countsTowardBudget(String scope, String category, String subscriptionId, String goalId,
            Integer coversMonths, Set<String> fixedLower) {
        if (isFromSavings(goalId)) {
            return false;
        }
        return !SCOPE_FLEX.equals(normalizeScope(scope)) || !isFixed(category, subscriptionId, coversMonths, fixedLower);
    }
}
