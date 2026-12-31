package com.personal_dashboard.backend.controller;

import com.personal_dashboard.backend.dto.ConnectionView;
import com.personal_dashboard.backend.exception.GlobalExceptionHandler;
import com.personal_dashboard.backend.service.connection.ConnectionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** The HTTP contract types/connections.ts relies on. */
class ConnectionControllerTest {

    private final ConnectionService service = mock(ConnectionService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new ConnectionController(service)).setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void theCallbackAddressIsHttpsBehindAProxy() throws Exception {
        when(service.beginStrava(any(), eq("https://api.example.com/api/v1/connections/strava/callback"))).thenReturn("https://strava");
        mvc.perform(post("/api/v1/connections/strava").header("Host", "api.example.com").header("X-Forwarded-Proto", "https")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"clientId\":\"12\",\"clientSecret\":\"0123456789abcdef0123\",\"origin\":\"http://localhost:5173\",\"returnTo\":\"/year?view=races\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.url").value("https://strava"));
    }

    @Test
    void refusesBadKeysPagesAndNames() throws Exception {
        for (String body : List.of(
                "{\"clientId\":\"abc\",\"clientSecret\":\"0123456789abcdef0123\",\"origin\":\"x\",\"returnTo\":\"/workouts\"}",
                "{\"clientId\":\"12\",\"clientSecret\":\"nope\",\"origin\":\"x\",\"returnTo\":\"/workouts\"}",
                "{\"origin\":\"x\",\"returnTo\":\"//evil.example\"}")) {
            mvc.perform(post("/api/v1/connections/strava").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/v1/connections/duolingo").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"a b&c\"}")).andExpect(status().isBadRequest());
        mvc.perform(delete("/api/v1/connections/garmin")).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void theBrowserIsSentBackToTheApp() throws Exception {
        when(service.finishStrava("s", "c", "activity:read", null)).thenReturn("http://localhost:5173/workouts?connected=strava");
        mvc.perform(get("/api/v1/connections/strava/callback?state=s&code=c&scope=activity:read"))
                .andExpect(status().isFound()).andExpect(header().string("Location", "http://localhost:5173/workouts?connected=strava"));
    }

    @Test
    void syncAnswersWithTheNewState() throws Exception {
        when(service.sync(true)).thenReturn(true);
        when(service.list()).thenReturn(List.of(new ConnectionView("DUOLINGO", "CONNECTED", false, "duo", null, Instant.parse("2026-12-31T06:00:00Z"),
                new ConnectionView.DuolingoStats(3, "2026-12-28", 5889, 916L, 40, java.util.Map.of()))));
        mvc.perform(post("/api/v1/connections/sync?force=true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.changed").value(true))
                .andExpect(jsonPath("$.data.connections[0].duolingo.spanishXpThisWeek").value(40));
    }
}
