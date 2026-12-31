package com.personal_dashboard.backend.service.connection;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** The two providers' real response shapes, and what each kind of "no" means. */
class ConnectionClientsTest {

    private final HttpClient http = mock(HttpClient.class);

    @SuppressWarnings("unchecked")
    private void answers(int status, String body) throws Exception {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);
    }

    private StravaClient strava() {
        StravaClient client = new StravaClient("https://strava.test/api/v3");
        client.setHttpClient(http);
        return client;
    }

    private DuolingoClient duolingo() {
        DuolingoClient client = new DuolingoClient();
        client.setHttpClient(http);
        return client;
    }

    @Test
    @SuppressWarnings("unchecked")
    void readsStravaActivitiesWithTheTokenInTheHeader() throws Exception {
        answers(200, "[{\"id\":154504250376823,\"name\":\"Lunch\",\"sport_type\":\"TrailRun\",\"type\":\"Run\",\"distance\":5012.3,\"moving_time\":1802,"
                + "\"total_elevation_gain\":20.5,\"start_date\":\"2026-12-30T20:00:00Z\",\"start_date_local\":\"2026-12-31T01:30:00Z\",\"map\":{}}]");
        var a = strava().activities("tok", null, 1).getFirst();
        var row = StravaActivities.toRow(a, "me", null);
        assertEquals(LocalDate.of(2026, 12, 31), row.getDate(), "the day is the runner's, not UTC's");
        assertEquals("Trail Run", row.getSportType());

        ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), any(HttpResponse.BodyHandler.class));
        assertEquals("Bearer tok", request.getValue().headers().firstValue("Authorization").orElseThrow());
        assertFalse(request.getValue().uri().toString().contains("tok"));
    }

    @Test
    void knowsWhichRefusalsNeedTheUser() throws Exception {
        answers(401, "{}");
        assertTrue(assertThrows(ConnectionException.class, () -> strava().activities("t", null, 1)).isReconnect());
        assertTrue(assertThrows(ConnectionException.class, () -> strava().refresh("1", "s", "r")).isReconnect());
        answers(403, "{}");
        var refused = assertThrows(ConnectionException.class, () -> strava().activities("t", null, 1));
        assertFalse(refused.isReconnect());
        assertTrue(refused.getMessage().contains("subscription"));
        answers(429, "{}");
        assertFalse(assertThrows(ConnectionException.class, () -> strava().refresh("1", "s", "r")).isReconnect());
    }

    @Test
    void readsADuolingoProfile() throws Exception {
        answers(200, "{\"users\":[{\"courses\":[{\"learningLanguage\":\"fr\",\"xp\":2463},{\"learningLanguage\":\"es\",\"xp\":916}],\"streak\":3,"
                + "\"streakData\":{\"currentStreak\":{\"startDate\":\"2026-12-28\",\"length\":3,\"endDate\":\"2026-12-30\"}},\"username\":\"duo\",\"totalXp\":5889}]}");
        assertEquals(new DuolingoClient.Profile("duo", 3, 5889, 916L, LocalDate.of(2026, 12, 28), LocalDate.of(2026, 12, 30)), duolingo().profile("duo").orElseThrow());
        answers(200, "{\"users\":[{\"courses\":[],\"streak\":0,\"streakData\":{\"currentStreak\":null},\"username\":\"duo\",\"totalXp\":0}]}");
        var none = duolingo().profile("duo").orElseThrow();
        assertNull(none.spanishXp());
        assertNull(none.lastDay());
    }

    @Test
    void anUnknownNameIsNotAnOutage() throws Exception {
        answers(200, "{\"users\":[]}");
        assertTrue(duolingo().profile("nobody").isEmpty());
        answers(403, "blocked");
        assertThrows(ConnectionException.class, () -> duolingo().profile("duo"));
        answers(200, "{}");
        assertThrows(ConnectionException.class, () -> duolingo().profile("duo"));
    }
}
