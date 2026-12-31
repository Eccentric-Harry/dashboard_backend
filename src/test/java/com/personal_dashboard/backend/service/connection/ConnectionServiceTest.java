package com.personal_dashboard.backend.service.connection;

import com.mongodb.client.result.UpdateResult;
import com.personal_dashboard.backend.dto.ConnectionView;
import com.personal_dashboard.backend.dto.request.StravaConnectRequest;
import com.personal_dashboard.backend.model.Connection;
import com.personal_dashboard.backend.model.StravaActivity;
import com.personal_dashboard.backend.repository.ConnectionRepository;
import com.personal_dashboard.backend.repository.StravaActivityRepository;
import com.personal_dashboard.backend.security.UserContext;
import com.personal_dashboard.backend.util.EncryptionUtils;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ConnectionServiceTest {

    private static final String ME = "me";
    private static final String ORIGIN = "http://localhost:5173";
    private static final String SECRET = "0123456789abcdef0123456789abcdef01234567";
    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    private final ConnectionRepository connections = mock(ConnectionRepository.class);
    private final StravaActivityRepository activities = mock(StravaActivityRepository.class);
    private final StravaClient strava = mock(StravaClient.class);
    private final DuolingoClient duolingo = mock(DuolingoClient.class);
    private final EncryptionUtils encryption = new EncryptionUtils("test-key");
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final ConnectionService service = new ConnectionService(connections, activities, strava, duolingo, encryption, mongo);

    @BeforeEach
    void setUp() {
        UserContext.setUserId(ME);
        when(connections.save(any())).thenAnswer(i -> i.getArgument(0));
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Connection.class))).thenReturn(UpdateResult.acknowledged(1, 1L, null));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private Connection given(Connection c) {
        when(connections.findByUserId(ME)).thenReturn(List.of(c));
        when(connections.findByUserIdAndProvider(ME, c.getProvider())).thenReturn(Optional.of(c));
        when(mongo.findAndModify(any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Connection.class))).thenReturn(c);
        return c;
    }

    private Connection.ConnectionBuilder stravaConnected() {
        return Connection.builder().id("c").userId(ME).provider(Connection.STRAVA).status(Connection.CONNECTED).clientId("12")
                .clientSecret(encryption.encrypt(SECRET)).accessToken(encryption.encrypt("live")).refreshToken(encryption.encrypt("refresh-1"))
                .accessExpiresAt(Instant.now().plus(Duration.ofHours(3)));
    }

    private static StravaClient.Activity run(long id, LocalDate day, double metres) {
        return new StravaClient.Activity(id, "Morning run", "Run", day + "T01:00:00Z", day + "T06:30:00Z", metres, 1800, 12.4);
    }

    private Document lastResult() {
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo, atLeastOnce()).updateFirst(any(Query.class), update.capture(), eq(Connection.class));
        return update.getValue().getUpdateObject();
    }

    @SuppressWarnings("unchecked")
    private List<StravaActivity> written() {
        ArgumentCaptor<Iterable<StravaActivity>> rows = ArgumentCaptor.forClass(Iterable.class);
        verify(activities).saveAll(rows.capture());
        return StreamSupport.stream(rows.getValue().spliterator(), false).toList();
    }

    @Test
    void approvalRoundTripStoresOnlyEncryptedTokens() {
        Connection c = given(Connection.builder().id("c").userId(ME).provider(Connection.STRAVA).status(Connection.PENDING).build());
        when(strava.authorizeUrl(any(), any(), any())).thenAnswer(i -> i.getArgument(2));
        String state = service.beginStrava(new StravaConnectRequest("12", SECRET, ORIGIN, "/year?view=races"), "https://api/callback");
        assertNotEquals(SECRET, c.getClientSecret());
        assertFalse(state.contains("+") || state.contains("/"), "it has to survive a query string");

        UserContext.clear();
        when(strava.exchange("12", SECRET, "code")).thenReturn(new StravaClient.Tokens("a", "r", Instant.now().getEpochSecond() + 21600, new StravaClient.Athlete("Asha", null)));
        assertEquals(ORIGIN + "/year?view=races&connected=strava", service.finishStrava(state, "code", "read,activity:read_all", null));
        assertEquals(Connection.CONNECTED, c.getStatus());
        assertEquals("Asha", c.getName());
        assertEquals("r", encryption.decrypt(c.getRefreshToken()));
        assertTrue(UserContext.getUserId().isEmpty(), "the callback must not leave a user bound to the thread");
    }

    @Test
    void theCallbackTrustsNothingButItsOwnState() {
        given(stravaConnected().build());
        assertThrows(IllegalArgumentException.class, () -> service.finishStrava("me", "code", "activity:read", null));
        when(strava.authorizeUrl(any(), any(), any())).thenAnswer(i -> i.getArgument(2));
        String state = service.beginStrava(new StravaConnectRequest(null, null, ORIGIN, "/workouts"), "x");
        assertTrue(service.finishStrava(state, "code", "read", null).endsWith("/workouts?connect_error=scope"));
        assertTrue(service.finishStrava(state, null, null, "access_denied").endsWith("connect_error=denied"));
        assertThrows(IllegalArgumentException.class, () -> service.beginStrava(new StravaConnectRequest(null, null, "https://evil.example", "/workouts"), "x"));
        verify(strava, never()).exchange(any(), any(), any());
    }

    @Test
    void copiesNewActivitiesButNeverDoublesWhatTheUserTyped() {
        given(stravaConnected().build());
        when(activities.findByUserIdOrderByDateDesc(ME)).thenReturn(List.of(
                StravaActivity.builder().id("typed").date(today).sportType("Run").distanceKm(5.0).build()));
        when(strava.activities("live", null, 1)).thenReturn(List.of(run(1, today, 5040), run(2, today, 5010), run(3, today.minusDays(400), 8000)));
        when(strava.activities("live", null, 2)).thenReturn(List.of());

        assertTrue(service.sync(false));

        List<StravaActivity> rows = written();
        assertEquals(List.of(2L, 3L), rows.stream().map(StravaActivity::getStravaId).toList(), "one typed run hides one copy, not both");
        StravaActivity row = rows.getFirst();
        assertEquals(5.01, row.getDistanceKm());
        assertEquals("30:00", row.getMovingTime());
        assertEquals(today, row.getDate());
        assertTrue(row.getExpiresAt().isBefore(Instant.now().plus(Duration.ofDays(7)).plusSeconds(5)));
        verify(activities, never()).deleteAll(anyIterable());
    }

    @Test
    void whatIsDeletedOnStravaGoesHereToo() {
        given(stravaConnected().lastFullSyncAt(Instant.now().minus(Duration.ofHours(2))).build());
        StravaActivity recent = StravaActivities.toRow(run(1, today.minusDays(2), 5000), ME, Instant.now());
        StravaActivity old = StravaActivities.toRow(run(2, today.minusDays(300), 5000), ME, Instant.now());
        when(activities.findByUserIdOrderByDateDesc(ME)).thenReturn(List.of(recent, old));
        when(strava.activities(eq("live"), notNull(), eq(1))).thenReturn(List.of());

        assertTrue(service.sync(true));
        verify(activities).deleteAll(List.of(recent));
    }

    @Test
    void aFailedPageDeletesNothing() {
        given(stravaConnected().build());
        when(strava.activities("live", null, 1)).thenReturn(List.of(run(1, today, 5000)));
        when(strava.activities("live", null, 2)).thenThrow(new ConnectionException("Strava asked for a pause.", false));

        assertFalse(service.sync(true));
        verifyNoInteractions(activities);
        Document result = lastResult();
        assertEquals("Strava asked for a pause.", ((Document) result.get("$set")).get("error"));
        assertNull(((Document) result.get("$set")).get("status"), "a pause is not a disconnection");
    }

    @Test
    void aRotatedRefreshTokenIsSavedBeforeItIsUsed() {
        given(stravaConnected().accessExpiresAt(Instant.now().minusSeconds(5)).build());
        when(strava.refresh("12", SECRET, "refresh-1")).thenReturn(new StravaClient.Tokens("new", "refresh-2", Instant.now().getEpochSecond() + 21600, null));
        when(strava.activities(eq("new"), any(), anyInt())).thenReturn(List.of());
        service.sync(true);

        var order = inOrder(mongo, strava);
        ArgumentCaptor<Update> saved = ArgumentCaptor.forClass(Update.class);
        order.verify(mongo).updateFirst(any(Query.class), saved.capture(), eq(Connection.class));
        order.verify(strava).activities("new", null, 1);
        assertEquals("refresh-2", encryption.decrypt((String) ((Document) saved.getValue().getUpdateObject().get("$set")).get("refreshToken")));
    }

    @Test
    void withdrawnAccessAsksToReconnect() {
        given(stravaConnected().build());
        when(strava.activities(any(), any(), anyInt())).thenThrow(new ConnectionException("Connect again.", true));
        service.sync(true);
        assertEquals(Connection.NEEDS_RECONNECT, ((Document) lastResult().get("$set")).get("status"));
    }

    @Test
    void freshConnectionsAreLeftAlone() {
        given(stravaConnected().lastSyncedAt(Instant.now().minus(Duration.ofMinutes(3))).build());
        assertFalse(service.sync(false));
        verifyNoInteractions(strava);
    }

    @Test
    void disconnectingDeletesTheCopiesAndTheKeys() {
        Connection c = given(stravaConnected().build());
        service.disconnect(Connection.STRAVA);
        verify(strava).revoke("12", SECRET, "refresh-1");
        verify(connections).delete(c);
        verify(activities).deleteByUserIdAndStravaIdNotNull(ME);
    }

    @Test
    void duolingoCountsADayOnlyWhenSpanishXpWentUp() {
        given(Connection.builder().id("d").userId(ME).provider(Connection.DUOLINGO).status(Connection.CONNECTED).name("asha")
                .totalXp(500L).spanishXp(300L).streak(4).lastSyncedAt(Instant.now().minus(Duration.ofDays(1))).build());
        when(duolingo.profile("asha")).thenReturn(Optional.of(new DuolingoClient.Profile("asha", 5, 560, 340L, today.minusDays(4), today)));
        assertTrue(service.sync(false));
        assertEquals(40, ((Document) lastResult().get("$inc")).get("xpByDay." + today));

        when(duolingo.profile("asha")).thenReturn(Optional.of(new DuolingoClient.Profile("asha", 5, 580, 300L, today.minusDays(4), today)));
        service.sync(true);
        assertNull(lastResult().get("$inc"), "XP in another course isn't Spanish");
    }

    @Test
    void theViewShowsTheStreakAndTwoWeeksOfSpanish() {
        given(Connection.builder().id("d").userId(ME).provider(Connection.DUOLINGO).status(Connection.CONNECTED).name("asha")
                .streak(5).streakSince("2026-12-01").totalXp(560L).spanishXp(340L)
                .xpByDay(Map.of(today.toString(), 40, today.minusDays(20).toString(), 90)).build());
        var stats = service.list().getLast().duolingo();
        assertEquals("2026-12-01", stats.streakSince());
        assertEquals(Map.of(today.toString(), 40), stats.recentDays());
        assertEquals(40, stats.spanishXpThisWeek());
    }

    @Test
    void theViewNeverCarriesKeys() {
        given(stravaConnected().name("Asha").build());
        List<ConnectionView> views = service.list();
        assertEquals(List.of("CONNECTED", "NOT_CONNECTED"), views.stream().map(ConnectionView::status).toList());
        assertTrue(views.getFirst().hasKeys());
        assertFalse(views.toString().contains("12"));
    }

    @Test
    void sportsReadTheWayTheAppWritesThem() {
        assertEquals("Trail Run", StravaActivities.sport("TrailRun"));
        assertEquals("E-Bike Ride", StravaActivities.sport("EBikeRide"));
        assertEquals("Run", StravaActivities.sport("Run"));
    }
}
