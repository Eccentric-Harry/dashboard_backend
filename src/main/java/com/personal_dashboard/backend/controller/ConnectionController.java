package com.personal_dashboard.backend.controller;

import com.personal_dashboard.backend.dto.ApiMeta;
import com.personal_dashboard.backend.dto.ApiResponse;
import com.personal_dashboard.backend.dto.ConnectionView;
import com.personal_dashboard.backend.dto.request.DuolingoConnectRequest;
import com.personal_dashboard.backend.dto.request.StravaConnectRequest;
import com.personal_dashboard.backend.model.Connection;
import com.personal_dashboard.backend.service.connection.ConnectionService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Connected apps (Strava, Duolingo). Mapping only — see {@link ConnectionService}. */
@RestController
@RequestMapping("/api/v1/connections")
@RequiredArgsConstructor
public class ConnectionController {

    static final String CALLBACK = "/api/v1/connections/strava/callback";

    private final ConnectionService service;

    public record ConnectUrl(String url) {
    }

    public record SyncResult(boolean changed, List<ConnectionView> connections) {
    }

    @GetMapping
    @Operation(summary = "Strava and Duolingo, connected or not")
    public ResponseEntity<ApiResponse<List<ConnectionView>>> list() {
        return ResponseEntity.ok(wrap(service.list()));
    }

    @PostMapping("/sync")
    @Operation(summary = "Read what has gone stale", description = "force=true reads now; changed says whether anything new arrived")
    public ResponseEntity<ApiResponse<SyncResult>> sync(@RequestParam(defaultValue = "false") boolean force) {
        boolean changed = service.sync(force);
        return ResponseEntity.ok(wrap(new SyncResult(changed, service.list())));
    }

    @PostMapping("/strava")
    @Operation(summary = "Save Strava API keys and get the approval page")
    public ResponseEntity<ApiResponse<ConnectUrl>> connectStrava(@Valid @RequestBody StravaConnectRequest request, HttpServletRequest http) {
        return ResponseEntity.ok(wrap(new ConnectUrl(service.beginStrava(request, callbackUri(http)))));
    }

    @GetMapping("/strava/callback")
    @Operation(summary = "Strava sends the browser back here")
    public ResponseEntity<Void> stravaCallback(
            @RequestParam String state,
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) String error) {
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(service.finishStrava(state, code, scope, error))).build();
    }

    @PostMapping("/duolingo")
    @Operation(summary = "Follow the user's own public Duolingo profile")
    public ResponseEntity<ApiResponse<List<ConnectionView>>> connectDuolingo(@Valid @RequestBody DuolingoConnectRequest request) {
        return ResponseEntity.ok(wrap(service.connectDuolingo(request.getUsername())));
    }

    @DeleteMapping("/{provider}")
    @Operation(summary = "Disconnect", description = "Deletes the keys and, for Strava, every activity copied from it")
    public ResponseEntity<ApiResponse<List<ConnectionView>>> disconnect(@PathVariable String provider) {
        String key = provider.toUpperCase();
        if (!Connection.STRAVA.equals(key) && !Connection.DUOLINGO.equals(key)) throw new IllegalArgumentException("Unknown app");
        return ResponseEntity.ok(wrap(service.disconnect(key)));
    }

    /** This server as the browser sees it: behind a proxy the request itself arrives as plain http. */
    static String callbackUri(HttpServletRequest http) {
        String proto = http.getHeader("X-Forwarded-Proto");
        String scheme = proto == null || proto.isBlank() ? http.getScheme() : proto.split(",")[0].trim();
        return scheme + "://" + http.getHeader("Host") + CALLBACK;
    }

    private static <T> ApiResponse<T> wrap(T data) {
        return ApiResponse.<T>builder().data(data).meta(ApiMeta.builder()
                .requestId(UUID.randomUUID().toString()).timestamp(Instant.now().toString()).source("connections").build()).build();
    }
}
