package com.personal_dashboard.backend.service.connection;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Optional;

/**
 * Reads one public Duolingo profile. Duolingo has no official API: this address is undocumented,
 * may stop working any day, and automated reading isn't something Duolingo's terms allow. So it is
 * opt-in, only for the user's own username, at most hourly, and asks for no login or token.
 */
@Component
public class DuolingoClient {

    private static final String URL = "https://www.duolingo.com/2017-06-30/users?username=%s&fields=%s";
    private static final String FIELDS = "users{username,streak,streakData,totalXp,courses{learningLanguage,xp}}";
    private static final String DOWN = "Duolingo isn’t sharing profiles right now.";

    private final ObjectMapper mapper = new ObjectMapper();
    private HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    void setHttpClient(HttpClient http) {
        this.http = http;
    }

    /** {@code spanishXp} is null without a Spanish course; {@code since} and {@code lastDay} are the streak's first and latest days, when there is one. */
    public record Profile(String username, int streak, long totalXp, Long spanishXp, LocalDate since, LocalDate lastDay) {
    }

    /** Empty when nobody has that username. */
    public Optional<Profile> profile(String username) {
        HttpResponse<String> response;
        try {
            response = http.send(HttpRequest.newBuilder(URI.create(URL.formatted(encode(username), encode(FIELDS))))
                    .timeout(Duration.ofSeconds(15)).header("Accept", "application/json").GET().build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new ConnectionException("Couldn’t reach Duolingo.", false);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConnectionException("Couldn’t reach Duolingo.", false);
        }
        if (response.statusCode() != 200) throw new ConnectionException(DOWN, false);
        JsonNode users;
        try {
            users = mapper.readTree(response.body()).path("users");
        } catch (IOException e) {
            throw new ConnectionException(DOWN, false);
        }
        if (!users.isArray()) throw new ConnectionException(DOWN, false);
        if (users.isEmpty()) return Optional.empty();

        JsonNode user = users.get(0);
        // A missing total would read as zero XP and look like progress next time.
        if (!user.path("totalXp").isNumber()) throw new ConnectionException(DOWN, false);
        Long spanish = null;
        for (JsonNode course : user.path("courses")) {
            if ("es".equals(course.path("learningLanguage").asText())) spanish = (spanish == null ? 0 : spanish) + course.path("xp").asLong();
        }
        JsonNode current = user.path("streakData").path("currentStreak");
        return Optional.of(new Profile(user.path("username").asText(username), user.path("streak").asInt(),
                user.path("totalXp").asLong(), spanish, day(current.path("startDate").asText("")), day(current.path("endDate").asText(""))));
    }

    private static LocalDate day(String text) {
        try {
            return text.isBlank() || "null".equals(text) ? null : LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }
}
