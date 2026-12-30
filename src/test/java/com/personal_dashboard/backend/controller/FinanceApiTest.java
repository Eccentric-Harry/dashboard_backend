package com.personal_dashboard.backend.controller;

import com.personal_dashboard.backend.dto.SubscriptionDTO;
import com.personal_dashboard.backend.dto.TransactionDTO;
import com.personal_dashboard.backend.dto.request.TransactionRequest;
import com.personal_dashboard.backend.exception.GlobalExceptionHandler;
import com.personal_dashboard.backend.repository.SliceRepaymentRepository;
import com.personal_dashboard.backend.service.FinanceService;
import com.personal_dashboard.backend.service.SubscriptionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** The HTTP contract /finance relies on: status codes, the envelope, and what validation refuses. */
@ExtendWith(MockitoExtension.class)
class FinanceApiTest {

    @Mock
    private FinanceService financeService;

    @Mock
    private SliceRepaymentRepository sliceRepaymentRepository;

    @Mock
    private SubscriptionService subscriptionService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders
                .standaloneSetup(new FinanceController(financeService, sliceRepaymentRepository),
                        new SubscriptionController(subscriptionService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private static String tx(String extra) {
        return """
                {"description":"Prime","amount":1499,"category":"Subscriptions","type":"Expense","date":"2026-12-14"%s}
                """.formatted(extra);
    }

    @Test
    void createsATransactionInTheEnvelope() throws Exception {
        when(financeService.createTransaction(any())).thenReturn(
                TransactionDTO.builder().id("t1").amount(1499.0).coversMonths(12).build());

        mvc.perform(post("/api/v1/finance/transactions").contentType(MediaType.APPLICATION_JSON)
                        .content(tx(",\"coversMonths\":12")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value("t1"))
                .andExpect(jsonPath("$.data.coversMonths").value(12))
                .andExpect(jsonPath("$.meta.requestId").exists());

        ArgumentCaptor<TransactionRequest> sent = ArgumentCaptor.forClass(TransactionRequest.class);
        verify(financeService).createTransaction(sent.capture());
        assertEquals(12, sent.getValue().getCoversMonths());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"description\":\"x\",\"amount\":0,\"category\":\"Food\",\"type\":\"Expense\",\"date\":\"2026-12-14\"}",
            "{\"description\":\"x\",\"amount\":-5,\"category\":\"Food\",\"type\":\"Expense\",\"date\":\"2026-12-14\"}",
            "{\"description\":\" \",\"amount\":5,\"category\":\"Food\",\"type\":\"Expense\",\"date\":\"2026-12-14\"}",
            "{\"description\":\"x\",\"amount\":5,\"category\":\"Food\",\"type\":\"Gift\",\"date\":\"2026-12-14\"}",
            "{\"description\":\"x\",\"amount\":5,\"category\":\"Food\",\"type\":\"Expense\",\"date\":\"14/12/2026\"}",
            "{\"description\":\"x\",\"amount\":5,\"category\":\"Food\",\"type\":\"Expense\",\"date\":\"2026-12-14\",\"coversMonths\":0}",
            "{\"description\":\"x\",\"amount\":5,\"category\":\"Food\",\"type\":\"Expense\",\"date\":\"2026-12-14\",\"coversMonths\":25}",
    })
    void refusesABadTransactionBeforeItReachesTheLedger(String body) throws Exception {
        mvc.perform(post("/api/v1/finance/transactions").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(financeService);
    }

    @Test
    void anUnknownTransactionIsAClientErrorNotACrash() throws Exception {
        when(financeService.updateTransaction(eq("nope"), any()))
                .thenThrow(new IllegalArgumentException("Transaction not found: nope"));

        mvc.perform(put("/api/v1/finance/transactions/nope").contentType(MediaType.APPLICATION_JSON).content(tx("")))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void dailyLogsPassTheWindowThrough() throws Exception {
        mvc.perform(get("/api/v1/finance/daily-logs").param("days", "730")).andExpect(status().isOk());
        verify(financeService).getDailyLogs(730);
    }

    @Test
    void billsAreValidatedAndPayable() throws Exception {
        mvc.perform(post("/api/v1/subscriptions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Prime\",\"cost\":1499,\"intervalUnit\":\"DECADE\"}"))
                .andExpect(status().isBadRequest());
        verify(subscriptionService, never()).create(any());

        when(subscriptionService.create(any())).thenReturn(SubscriptionDTO.builder().id("s1").build());
        mvc.perform(post("/api/v1/subscriptions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Prime\",\"cost\":1499,\"intervalUnit\":\"YEAR\"}"))
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$.data.id").value("s1"));

        when(subscriptionService.pay(eq("s1"), any())).thenReturn(TransactionDTO.builder().coversMonths(12).build());
        mvc.perform(post("/api/v1/subscriptions/s1/payments").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$.data.coversMonths").value(12));
    }
}
