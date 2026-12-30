package com.personal_dashboard.backend.config;

import com.personal_dashboard.backend.model.Subscription;
import com.personal_dashboard.backend.repository.SubscriptionRepository;
import com.personal_dashboard.backend.security.UserContext;
import com.personal_dashboard.backend.service.FinanceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SpreadPaymentsBackfillTest {

    @Mock
    private SubscriptionRepository subscriptionRepository;

    @Mock
    private FinanceService financeService;

    @InjectMocks
    private SpreadPaymentsBackfill backfill;

    private static Subscription bill(String id, String userId, String unit) {
        return Subscription.builder().id(id).userId(userId).intervalUnit(unit).intervalCount(1).build();
    }

    @Test
    void runsEachMultiMonthBillAsItsOwner() {
        when(subscriptionRepository.findAll()).thenReturn(List.of(
                bill("a", "u1", "YEAR"), bill("b", "u2", "YEAR"), bill("c", "u1", "MONTH"), bill("d", null, "YEAR")));
        List<String> ran = new ArrayList<>();
        when(financeService.spreadPastPayments(any())).thenAnswer(inv -> {
            ran.add(inv.<Subscription>getArgument(0).getId() + ":" + UserContext.getRequiredUserId());
            return 1;
        });

        backfill.spreadPastPayments();

        assertEquals(List.of("a:u1", "b:u2"), ran);
        assertTrue(UserContext.getUserId().isEmpty(), "no user may stay bound to the startup thread");
    }

    @Test
    void aFailureNeverStopsStartup() {
        when(subscriptionRepository.findAll()).thenReturn(List.of(bill("a", "u1", "YEAR")));
        when(financeService.spreadPastPayments(any())).thenThrow(new IllegalStateException("db down"));

        assertDoesNotThrow(backfill::spreadPastPayments);
        assertTrue(UserContext.getUserId().isEmpty());
    }
}
