package com.personal_dashboard.backend.controller;

import com.personal_dashboard.backend.exception.GlobalExceptionHandler;
import com.personal_dashboard.backend.model.Race;
import com.personal_dashboard.backend.model.YearKit;
import com.personal_dashboard.backend.model.YearPromise;
import com.personal_dashboard.backend.service.YearService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The HTTP contract types/year.ts relies on: routes, status codes, validation and JSON shapes. */
class YearControllerTest {

    private static final LocalDate DAY = LocalDate.of(2027, 1, 6);

    private final YearService service = mock(YearService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new YearController(service)).setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void savesAPromiseForTheClientsDay() throws Exception {
        when(service.savePromise(any(), eq(DAY))).thenReturn(YearPromise.builder().id("p").weekStart("2027-01-04")
                .days(List.of(2, 4)).kept(Map.of("2027-01-05", "SMALL")).build());

        mvc.perform(put("/api/v1/year/promise?today=2027-01-06").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"focus\":\"run\",\"cue\":\"I finish work\",\"action\":\"run\",\"small\":\"walk\",\"days\":[2,4],\"remindAt\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.days[1]").value(4))
                .andExpect(jsonPath("$.data.kept['2027-01-05']").value("SMALL"));
    }

    @Test
    void refusesABrokenPromise() throws Exception {
        for (String body : List.of(
                "{\"focus\":\"run\",\"cue\":\"x\",\"action\":\"x\",\"small\":\"x\",\"days\":[]}",
                "{\"focus\":\"run\",\"cue\":\"x\",\"action\":\"x\",\"small\":\"x\",\"days\":[8]}",
                "{\"focus\":\"run\",\"cue\":\" \",\"action\":\"x\",\"small\":\"x\",\"days\":[1]}",
                "{\"focus\":\"run\",\"cue\":\"x\",\"action\":\"x\",\"small\":\"x\",\"days\":[1],\"remindAt\":\"25:00\"}")) {
            mvc.perform(put("/api/v1/year/promise").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test
    void keepingTakesFullSmallOrNothing() throws Exception {
        when(service.keepPromise(isNull(), eq(DAY))).thenReturn(YearPromise.builder().id("p").build());
        mvc.perform(post("/api/v1/year/promise/keep?today=2027-01-06").contentType(MediaType.APPLICATION_JSON).content("{\"size\":null}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/year/promise/keep").contentType(MediaType.APPLICATION_JSON).content("{\"size\":\"HUGE\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void racesAreCreatedWithPlainDatesAndCheckedLinks() throws Exception {
        when(service.createRace(any())).thenReturn(Race.builder().id("r").name("City 10K").date(DAY).distanceKm(10.0).status(Race.PLANNED).build());
        mvc.perform(post("/api/v1/year/races").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"City 10K\",\"date\":\"2027-01-06\",\"distanceKm\":10,\"url\":\"\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value("r"));
        mvc.perform(post("/api/v1/year/races").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"City 10K\",\"date\":\"2027-01-06\",\"distanceKm\":10,\"url\":\"javascript:alert(1)\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reviewsAPhraseAndReportsAMissingRace() throws Exception {
        when(service.reviewPhrase("mucho-gusto", "GOT", DAY)).thenReturn(new YearKit());
        mvc.perform(post("/api/v1/year/phrases/mucho-gusto/review?today=2027-01-06").contentType(MediaType.APPLICATION_JSON).content("{\"result\":\"GOT\"}"))
                .andExpect(status().isOk());
        doThrow(new IllegalArgumentException("Race not found with id: x")).when(service).deleteRace("x");
        mvc.perform(delete("/api/v1/year/races/x")).andExpect(status().is4xxClientError());
    }
}
