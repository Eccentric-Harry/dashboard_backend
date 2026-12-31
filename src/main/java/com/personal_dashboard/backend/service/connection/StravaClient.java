package com.personal_dashboard.backend.service.connection;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Strava's OAuth and activity list, called with the user's own API application: a new Strava
 * application may only read its owner's account, so one shared key could never serve everybody.
 */
@Component
public class StravaClient {

    static final int PAGE_SIZE = 200;
    private static final String OAUTH = "https://www.strava.com/oauth";
    private static final String SCOPE = "read,activity:read_all";
    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    private final ObjectMapper mapper = new ObjectMapper();
    private final String baseUrl;
    private HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public StravaClient(@Value("${strava.api.base-url}") String baseUrl) {
        this.baseUrl = baseUrl;
    }

    void setHttpClient(HttpClient http) {
        this.http = http;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Athlete(String firstname, String lastname) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Tokens(
            @JsonProperty("access_token") String accessToken,
            @JsonProperty("refresh_token") String refreshToken,
            @JsonProperty("expires_at") long expiresAt,
            Athlete athlete) {
    }

    /** Distances in metres, times in seconds, {@code startDateLocal} in the athlete's own clock. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Activity(
            long id,
            String name,
            @JsonProperty("sport_type") String sportType,
            @JsonProperty("start_date") String startDate,
            @JsonProperty("start_date_local") String startDateLocal,
            double distance,
            @JsonProperty("moving_time") int movingTime,
            @JsonProperty("total_elevation_gain") Double elevationGain) {
    }

    public String authorizeUrl(String clientId, String redirectUri, String state) {
        return OAUTH + "/authorize?" + form(Map.of(
                "client_id", clientId, "redirect_uri", redirectUri, "response_type", "code",
                "approval_prompt", "auto", "scope", SCOPE, "state", state));
    }

    public Tokens exchange(String clientId, String clientSecret, String code) {
        return token(Map.of("client_id", clientId, "client_secret", clientSecret, "grant_type", "authorization_code", "code", code));
    }

    /** The answer may carry a new refresh token, and then the old one is dead: save it before anything else. */
    public Tokens refresh(String clientId, String clientSecret, String refreshToken) {
        return token(Map.of("client_id", clientId, "client_secret", clientSecret, "grant_type", "refresh_token", "refresh_token", refreshToken));
    }

    private Tokens token(Map<String, String> fields) {
        HttpResponse<String> response = send(HttpRequest.newBuilder(URI.create(OAUTH + "/token"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(fields))));
        if (response.statusCode() == 400 || response.statusCode() == 401) {
            throw new ConnectionException("Strava didn’t accept the keys or the approval. Connect again.", true);
        }
        return read(response, new TypeReference<>() {
        });
    }

    /** One page, 1-based. {@code after} null reads from the beginning. An empty page means the end. */
    public List<Activity> activities(String accessToken, Instant after, int page) {
        String query = "?per_page=" + PAGE_SIZE + "&page=" + page + (after == null ? "" : "&after=" + after.getEpochSecond());
        HttpResponse<String> response = send(HttpRequest.newBuilder(URI.create(baseUrl + "/athlete/activities" + query))
                .header("Authorization", "Bearer " + accessToken).GET());
        if (response.statusCode() == 401) throw new ConnectionException("Strava access was withdrawn. Connect again.", true);
        if (response.statusCode() == 402 || response.statusCode() == 403) {
            throw new ConnectionException("Strava refused. Its API needs an active Strava subscription, so check that first.", false);
        }
        return read(response, new TypeReference<>() {
        });
    }

    /** Best effort: the user is leaving either way. */
    public void revoke(String clientId, String clientSecret, String refreshToken) {
        String basic = Base64.getEncoder().encodeToString((clientId + ":" + clientSecret).getBytes(StandardCharsets.UTF_8));
        send(HttpRequest.newBuilder(URI.create(OAUTH + "/revoke"))
                .header("Authorization", "Basic " + basic)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(Map.of("token", refreshToken)))));
    }

    private <T> T read(HttpResponse<String> response, TypeReference<T> type) {
        if (response.statusCode() == 429) throw new ConnectionException("Strava asked for a pause. It’ll try again within the hour.", false);
        if (response.statusCode() != 200) throw new ConnectionException("Strava isn’t answering properly right now.", false);
        try {
            return mapper.readValue(response.body(), type);
        } catch (IOException e) {
            throw new ConnectionException("Strava sent something unexpected.", false);
        }
    }

    private HttpResponse<String> send(HttpRequest.Builder request) {
        try {
            return http.send(request.timeout(TIMEOUT).build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new ConnectionException("Couldn’t reach Strava.", false);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConnectionException("Couldn’t reach Strava.", false);
        }
    }

    private static String form(Map<String, String> fields) {
        return fields.entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }
}
