package com.personal_dashboard.backend.service;

import com.personal_dashboard.backend.dto.YearStateResponse;
import com.personal_dashboard.backend.dto.request.CalendarItemRequest;
import com.personal_dashboard.backend.dto.request.PromiseRequest;
import com.personal_dashboard.backend.dto.request.RaceRequest;
import com.personal_dashboard.backend.dto.request.YearMomentRequest;
import com.personal_dashboard.backend.dto.request.YearPlanRequest;
import com.personal_dashboard.backend.dto.request.YearPlanRequest.SeasonRequest;
import com.personal_dashboard.backend.model.*;
import com.personal_dashboard.backend.repository.*;
import com.personal_dashboard.backend.security.UserContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class YearServiceTest {

    private static final String ME = "user-1";
    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    private final YearPlanRepository plans = mock(YearPlanRepository.class);
    private final RaceRepository races = mock(RaceRepository.class);
    private final YearMomentRepository moments = mock(YearMomentRepository.class);
    private final YearKitRepository kits = mock(YearKitRepository.class);
    private final YearPromiseRepository promises = mock(YearPromiseRepository.class);
    private final CalendarItemService calendar = mock(CalendarItemService.class);
    private final ProgramRepository programs = mock(ProgramRepository.class);
    private final StravaActivityRepository strava = mock(StravaActivityRepository.class);
    private final ConnectionRepository connections = mock(ConnectionRepository.class);
    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final YearService service = new YearService(plans, races, moments, kits, promises, programs, strava, calendar, connections, mongo);

    @BeforeEach
    void bindUser() {
        UserContext.setUserId(ME);
        when(plans.save(any())).thenAnswer(i -> i.getArgument(0));
        when(races.save(any())).thenAnswer(i -> i.getArgument(0));
        when(moments.save(any())).thenAnswer(i -> i.getArgument(0));
        when(promises.save(any())).thenAnswer(i -> i.getArgument(0));
        when(plans.findFirstByUserIdAndYear(eq(ME), anyInt())).thenReturn(Optional.empty());
    }

    @AfterEach
    void unbind() {
        UserContext.clear();
    }

    @Test
    void readsEvidenceFromWhatIsAlreadyLogged() {
        when(strava.findByUserIdAndDateBetween(eq(ME), any(), any())).thenReturn(List.of(
                StravaActivity.builder().date(today.minusDays(2)).sportType("Run").distanceKm(4.2).build(),
                StravaActivity.builder().date(today.minusDays(3)).sportType("Walk").distanceKm(2.0).build(),
                StravaActivity.builder().date(today.minusDays(50)).sportType("Trail Run").distanceKm(9.0).build()));
        when(mongo.find(any(Query.class), eq(ProgramLog.class))).thenReturn(List.of(
                ProgramLog.builder().track("lift").level("MIN").date(today).build(),
                ProgramLog.builder().track("run").level("REST").date(today.minusDays(1)).build()));

        when(connections.findByUserIdAndProvider(ME, Connection.DUOLINGO)).thenReturn(Optional.of(Connection.builder()
                .xpByDay(Map.of(today.minusDays(1).toString(), 30, today.minusDays(60).toString(), 10)).build()));

        YearStateResponse state = service.getState(today);

        assertEquals(List.of(today.minusDays(1).toString()), state.getSignals().get("story"));
        assertNull(state.getPlan());
        assertEquals(List.of(today.minusDays(3).toString(), today.minusDays(2).toString(), today.toString()),
                state.getSignals().get("health"), "a rest day is not evidence, and 50 days ago is outside the window");
        assertEquals(List.of(4.2, 9.0), state.getRuns().stream().map(YearStateResponse.Run::getKm).toList(),
                "a walk is not a run");
    }

    @Test
    void planDropsBlanksAndNeverKeepsTheLeadWarmToo() {
        YearPlan plan = service.savePlan(YearPlanRequest.builder()
                .statements(Map.of("health", "  I run  ", "calm", " "))
                .seasons(List.of(new SeasonRequest(2, "hello", List.of("run")), new SeasonRequest(1, "run", List.of("run", "spanish"))))
                .build(), today);
        assertEquals(Map.of("health", "I run"), plan.getStatements());
        assertEquals(1, plan.getSeasons().getFirst().getQuarter());
        assertEquals(List.of("spanish"), plan.getSeasons().getFirst().getKeep());
        assertEquals(ME, plan.getUserId());
    }

    @Test
    void planRefusesUnknownKeysAndRepeatedSeasons() {
        assertThrows(IllegalArgumentException.class, () -> service.savePlan(
                new YearPlanRequest(Map.of("money", "x"), List.of()), today));
        assertThrows(IllegalArgumentException.class, () -> service.savePlan(
                new YearPlanRequest(Map.of(), List.of(new SeasonRequest(1, "run", null), new SeasonRequest(1, "calm", null))), today));
    }

    @Test
    void aFutureRaceCannotBeFinishedAndAPlannedOneHasNoTime() {
        RaceRequest race = RaceRequest.builder().name("City 10K").date(today.plusDays(30)).distanceKm(10.0)
                .status("FINISHED").finishSeconds(3600).build();
        assertThrows(IllegalArgumentException.class, () -> service.createRace(race));
        race.setStatus(null);
        Race saved = service.createRace(race);
        assertEquals(Race.PLANNED, saved.getStatus());
        assertNull(saved.getFinishSeconds());
    }

    @Test
    void someoneElsesRaceIsNotFound() {
        when(races.findByIdAndUserId("r1", ME)).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> service.deleteRace("r1"));
        verify(races, never()).delete(any());
    }

    @Test
    void aHelloNeedsHowItWentAndEvidenceNeedsWords() {
        YearMomentRequest hello = YearMomentRequest.builder().kind("HELLO").pillar("food").date(today).expected(2).build();
        assertThrows(IllegalArgumentException.class, () -> service.addMoment(hello));
        hello.setActual(4);
        assertEquals("people", service.addMoment(hello).getPillar());
        assertThrows(IllegalArgumentException.class, () -> service.addMoment(
                YearMomentRequest.builder().kind("EVIDENCE").pillar("calm").date(today).text(" ").build()));
    }

    @Test
    void keysThatCouldReachOtherFieldsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> service.saveStory("a.b", "x"));
        assertThrows(IllegalArgumentException.class, () -> service.reviewPhrase("$set", "GOT", today));
        verifyNoInteractions(mongo);
    }

    private final LocalDate monday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));

    private PromiseRequest promise(String remindAt) {
        return PromiseRequest.builder().focus("run").cue(" I finish work ").action("run 20 easy minutes").small("walk ten minutes")
                .days(List.of(7, today.getDayOfWeek().getValue(), 7)).remindAt(remindAt).build();
    }

    @Test
    void aPromiseWithoutAReminderNeverTouchesTheCalendar() {
        YearPromise saved = service.savePromise(promise(""), today);

        assertEquals(monday.toString(), saved.getWeekStart());
        assertEquals("I finish work", saved.getCue());
        assertEquals(today.toString(), saved.getMadeOn());
        assertEquals(saved.getDays().stream().distinct().sorted().toList(), saved.getDays());
        assertNull(saved.getRemindAt());
        verifyNoInteractions(calendar);
    }

    @Test
    void remindersReplaceTheDaysLeftAndLeaveThePastAlone() {
        String past = monday.minusDays(1).toString();
        when(promises.findByUserIdAndWeekStart(ME, monday.toString())).thenReturn(Optional.of(YearPromise.builder()
                .id("p").userId(ME).weekStart(monday.toString()).kept(Map.of(today.toString(), "SMALL"))
                .reminders(Map.of(past, "old", today.toString(), "stale")).build()));
        doThrow(new IllegalArgumentException("gone")).when(calendar).deleteItem("stale");
        when(calendar.createItem(any())).thenAnswer(i -> DailyTask.builder().id("new-" + ((CalendarItemRequest) i.getArgument(0)).getDate()).build());

        YearPromise saved = service.savePromise(promise("23:50"), today);

        verify(calendar, never()).deleteItem("old");
        assertEquals("old", saved.getReminders().get(past));
        assertEquals("new-" + today, saved.getReminders().get(today.toString()));
        assertEquals("SMALL", saved.getKept().get(today.toString()), "changing the plan keeps what was done");
        verify(calendar, atLeastOnce()).createItem(argThat(r -> "EVENT".equals(r.getItemType()) && "23:59".equals(r.getEndTime())));
    }

    @Test
    void keepingNeedsAPromise() {
        assertThrows(IllegalArgumentException.class, () -> service.keepPromise("FULL", today));
    }

    @Test
    void anUnknownFocusIsRefusedBeforeAnythingIsSaved() {
        PromiseRequest r = promise("");
        r.setFocus("gym");
        assertThrows(IllegalArgumentException.class, () -> service.savePromise(r, today));
        verify(promises, never()).save(any());
    }
}
