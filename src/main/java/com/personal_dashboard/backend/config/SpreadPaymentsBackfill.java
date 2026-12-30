package com.personal_dashboard.backend.config;

import com.personal_dashboard.backend.model.Subscription;
import com.personal_dashboard.backend.repository.SubscriptionRepository;
import com.personal_dashboard.backend.security.UserContext;
import com.personal_dashboard.backend.service.FinanceService;
import com.personal_dashboard.backend.util.MoneyFlow;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Spreads yearly / quarterly bill payments logged before {@code coversMonths} existed, so a
 * plan already paid for counts across the months it covers without being logged again. The
 * matching rules live in {@link FinanceService#spreadPastPayments}.
 *
 * <p>Only sets a field that was absent — amounts, totals and the balance are untouched — and a
 * payment the user has set by hand always has a value, so it is never overridden. Idempotent.
 * Runs as each bill's owner, so every read and write stays user-scoped. Fail-soft, like
 * {@link FinanceTransactionIdMigration}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SpreadPaymentsBackfill {

    private final SubscriptionRepository subscriptionRepository;
    private final FinanceService financeService;

    @EventListener(ApplicationReadyEvent.class)
    public void spreadPastPayments() {
        try {
            int updated = 0;
            for (Subscription bill : subscriptionRepository.findAll()) {
                if (bill.getUserId() == null || bill.getUserId().isBlank()
                        || MoneyFlow.cycleMonths(bill.getIntervalUnit(), bill.getIntervalCount()) < 2) {
                    continue;
                }
                UserContext.setUserId(bill.getUserId());
                try {
                    updated += financeService.spreadPastPayments(bill);
                } finally {
                    UserContext.clear();
                }
            }
            log.info("Spread-payments backfill: {} payment(s) updated.", updated);
        } catch (RuntimeException e) {
            log.warn("Spread-payments backfill failed — continuing startup without it: {}", e.getMessage());
        }
    }
}
