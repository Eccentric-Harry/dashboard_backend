package com.personal_dashboard.backend.service.connection;

import com.personal_dashboard.backend.model.StravaActivity;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Turning Strava's activities into ours, and spotting the ones the user already has. Pure. */
final class StravaActivities {

    private static final Set<String> PACED = Set.of("Run", "Walk", "Trail Run", "Virtual Run", "Hike");

    private StravaActivities() {
    }

    /** Null when Strava left out the date. */
    static StravaActivity toRow(StravaClient.Activity a, String userId, Instant expiresAt) {
        if (a.startDateLocal() == null || a.startDate() == null) return null;
        double km = round2(a.distance() / 1000);
        double minutes = round2(a.movingTime() / 60.0);
        String sport = sport(a.sportType());
        return StravaActivity.builder()
                .id("strava-" + userId + "-" + a.id())
                .userId(userId)
                .stravaId(a.id())
                .date(LocalDate.parse(a.startDateLocal().substring(0, 10)))
                .startTime(Instant.parse(a.startDate()))
                .activityName(a.name() == null || a.name().isBlank() ? sport : a.name())
                .sportType(sport)
                .distanceKm(km)
                .movingTime(clock(a.movingTime()))
                .movingTimeMinutes(minutes)
                .elevationGainMeters(a.elevationGain() == null ? 0 : (int) Math.round(a.elevationGain()))
                .paceMinPerKm(PACED.contains(sport) && km > 0 ? round2(minutes / km) : null)
                .activityUrl("https://www.strava.com/activities/" + a.id())
                .source("strava-sync")
                .expiresAt(expiresAt)
                .build();
    }

    /** "TrailRun" → "Trail Run", as the rest of the app already writes them. */
    static String sport(String type) {
        if (type == null || type.isBlank()) return "Workout";
        if (type.startsWith("EBike") || type.startsWith("EMountain")) return "E-Bike Ride";
        return type.replaceAll("(?<=[a-z])(?=[A-Z])", " ");
    }

    /**
     * True when the user already has this one, typed or imported. The match is used up, so two real
     * runs on one day aren't both hidden by a single typed one.
     */
    static boolean takeMatch(List<StravaActivity> own, StravaActivity row) {
        String id = String.valueOf(row.getStravaId());
        StravaActivity match = own.stream()
                .filter(o -> id.equals(o.getStravaEmbedId()) || (o.getActivityUrl() != null && o.getActivityUrl().endsWith("/" + id)))
                .findFirst()
                .orElseGet(() -> own.stream().filter(o -> alike(o, row)).findFirst().orElse(null));
        return match != null && own.remove(match);
    }

    private static boolean alike(StravaActivity o, StravaActivity row) {
        if (!row.getDate().equals(o.getDate()) || o.getDistanceKm() == null || o.getSportType() == null) return false;
        if (!plain(o.getSportType()).equals(plain(row.getSportType()))) return false;
        return Math.abs(o.getDistanceKm() - row.getDistanceKm()) <= Math.max(0.1, row.getDistanceKm() * 0.03);
    }

    static boolean same(StravaActivity a, StravaActivity b) {
        return Objects.equals(a.getDate(), b.getDate())
                && Objects.equals(a.getActivityName(), b.getActivityName())
                && Objects.equals(a.getSportType(), b.getSportType())
                && Objects.equals(a.getDistanceKm(), b.getDistanceKm())
                && Objects.equals(a.getMovingTime(), b.getMovingTime())
                && Objects.equals(a.getElevationGainMeters(), b.getElevationGainMeters());
    }

    private static String plain(String sport) {
        return sport.toLowerCase().replaceAll("[^a-z]", "");
    }

    private static double round2(double n) {
        return Math.round(n * 100) / 100.0;
    }

    private static String clock(int seconds) {
        int h = seconds / 3600;
        return h > 0 ? "%d:%02d:%02d".formatted(h, seconds % 3600 / 60, seconds % 60) : "%02d:%02d".formatted(seconds / 60, seconds % 60);
    }
}
