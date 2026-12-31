package com.personal_dashboard.backend.controller;

import com.personal_dashboard.backend.dto.ApiMeta;
import com.personal_dashboard.backend.dto.ApiResponse;
import com.personal_dashboard.backend.dto.YearStateResponse;
import com.personal_dashboard.backend.dto.request.KeepPromiseRequest;
import com.personal_dashboard.backend.dto.request.PhraseRequest;
import com.personal_dashboard.backend.dto.request.PhraseReviewRequest;
import com.personal_dashboard.backend.dto.request.PromiseRequest;
import com.personal_dashboard.backend.dto.request.RaceRequest;
import com.personal_dashboard.backend.dto.request.StoryRequest;
import com.personal_dashboard.backend.dto.request.YearMomentRequest;
import com.personal_dashboard.backend.dto.request.YearPlanRequest;
import com.personal_dashboard.backend.model.Race;
import com.personal_dashboard.backend.model.YearKit;
import com.personal_dashboard.backend.model.YearMoment;
import com.personal_dashboard.backend.model.YearPlan;
import com.personal_dashboard.backend.model.YearPromise;
import com.personal_dashboard.backend.service.YearService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** The /year route. Mapping only — see {@link YearService}. {@code today} is the client's local day. */
@RestController
@RequestMapping("/api/v1/year")
@RequiredArgsConstructor
public class YearController {

    private final YearService yearService;

    @GetMapping
    @Operation(summary = "Everything /year draws", description = "Plan, races, moments, kit, and the days other features recorded something")
    public ResponseEntity<ApiResponse<YearStateResponse>> getState(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate today) {
        return ResponseEntity.ok(wrap(yearService.getState(today)));
    }

    @PutMapping("/plan")
    @Operation(summary = "Save who you're becoming and what leads each season")
    public ResponseEntity<ApiResponse<YearPlan>> savePlan(
            @Valid @RequestBody YearPlanRequest request,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate today) {
        return ResponseEntity.ok(wrap(yearService.savePlan(request, today)));
    }

    @PutMapping("/promise")
    @Operation(summary = "Make or change this week's promise", description = "One if-then plan a week; remindAt puts the days left on the calendar")
    public ResponseEntity<ApiResponse<YearPromise>> savePromise(
            @Valid @RequestBody PromiseRequest request,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate today) {
        return ResponseEntity.ok(wrap(yearService.savePromise(request, today)));
    }

    @PostMapping("/promise/keep")
    @Operation(summary = "Kept it today, in full or the small version (null takes it back)")
    public ResponseEntity<ApiResponse<YearPromise>> keepPromise(
            @Valid @RequestBody KeepPromiseRequest request,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate today) {
        return ResponseEntity.ok(wrap(yearService.keepPromise(request.getSize(), today)));
    }

    @PostMapping("/races")
    public ResponseEntity<ApiResponse<Race>> createRace(@Valid @RequestBody RaceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(wrap(yearService.createRace(request)));
    }

    @PutMapping("/races/{id}")
    public ResponseEntity<ApiResponse<Race>> updateRace(@PathVariable String id, @Valid @RequestBody RaceRequest request) {
        return ResponseEntity.ok(wrap(yearService.updateRace(id, request)));
    }

    @DeleteMapping("/races/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteRace(@PathVariable String id) {
        yearService.deleteRace(id);
        return ResponseEntity.ok(wrap(null));
    }

    @PostMapping("/moments")
    @Operation(summary = "Log a conversation started, or one line of evidence")
    public ResponseEntity<ApiResponse<YearMoment>> addMoment(@Valid @RequestBody YearMomentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(wrap(yearService.addMoment(request)));
    }

    @PostMapping("/moments/{id}/followed-up")
    public ResponseEntity<ApiResponse<YearMoment>> markFollowedUp(@PathVariable String id) {
        return ResponseEntity.ok(wrap(yearService.markFollowedUp(id)));
    }

    @DeleteMapping("/moments/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteMoment(@PathVariable String id) {
        yearService.deleteMoment(id);
        return ResponseEntity.ok(wrap(null));
    }

    @PutMapping("/stories/{key}")
    @Operation(summary = "Save an answer to a question people always ask (empty clears it)")
    public ResponseEntity<ApiResponse<YearKit>> saveStory(@PathVariable String key, @Valid @RequestBody StoryRequest request) {
        return ResponseEntity.ok(wrap(yearService.saveStory(key, request.getText())));
    }

    @PostMapping("/phrases")
    public ResponseEntity<ApiResponse<YearKit>> addPhrase(@Valid @RequestBody PhraseRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(wrap(yearService.addPhrase(request)));
    }

    @PostMapping("/phrases/{key}/review")
    @Operation(summary = "Said it out loud — schedules when the phrase comes back")
    public ResponseEntity<ApiResponse<YearKit>> reviewPhrase(
            @PathVariable String key, @Valid @RequestBody PhraseReviewRequest request,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate today) {
        return ResponseEntity.ok(wrap(yearService.reviewPhrase(key, request.getResult(), today)));
    }

    @DeleteMapping("/phrases/{key}")
    public ResponseEntity<ApiResponse<YearKit>> deletePhrase(@PathVariable String key) {
        return ResponseEntity.ok(wrap(yearService.deletePhrase(key)));
    }

    private static <T> ApiResponse<T> wrap(T data) {
        ApiMeta meta = ApiMeta.builder()
                .requestId(UUID.randomUUID().toString())
                .timestamp(Instant.now().toString())
                .source("api")
                .build();
        return ApiResponse.<T>builder().data(data).meta(meta).build();
    }
}
