package com.personal_dashboard.backend.service.connection;

import com.personal_dashboard.backend.config.TokenAuthFilter;
import com.personal_dashboard.backend.dto.ConnectionView;
import com.personal_dashboard.backend.dto.request.StravaConnectRequest;
import com.personal_dashboard.backend.model.Connection;
import com.personal_dashboard.backend.model.StravaActivity;
import com.personal_dashboard.backend.repository.ConnectionRepository;
import com.personal_dashboard.backend.repository.StravaActivityRepository;
import com.personal_dashboard.backend.security.UserContext;
import com.personal_dashboard.backend.util.EncryptionUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Connected apps: what other apps already know about the user, read so nothing is typed twice.
 *
 * <p>Strava is a mirror, not an archive. Its terms cap a stored copy at seven days, so recent
 * activities are read again each hour and everything once a day; each read renews
 * {@link StravaActivity#getExpiresAt()}, and rows Strava no longer returns are removed. Activities
 * the user typed or imported are theirs: never changed, never removed, and never doubled.
 * Strava's terms also keep this data away from AI, so nothing here may feed a model.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ConnectionService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Duration STATE_LIFE = Duration.ofMinutes(15);
    private static final Duration LOCK = Duration.ofMinutes(3);
    private static final Duration KEEP = Duration.ofDays(7);
    private static final Duration FULL_EVERY = Duration.ofHours(24);
    private static final Duration RECENT = Duration.ofDays(45);
    private static final int MAX_PAGES = 40;
    private static final Map<String, Duration> STALE_AFTER = Map.of(
            Connection.STRAVA, Duration.ofMinutes(15), Connection.DUOLINGO, Duration.ofMinutes(55));

    private final ConnectionRepository connections;
    private final StravaActivityRepository activities;
    private final StravaClient strava;
    private final DuolingoClient duolingo;
    private final EncryptionUtils encryption;
    private final MongoTemplate mongo;

    // ── Read ────────────────────────────────────────────────────────────

    public List<ConnectionView> list() {
        Map<String, Connection> mine = connections.findByUserId(UserContext.getRequiredUserId()).stream()
                .collect(Collectors.toMap(Connection::getProvider, c -> c, (a, b) -> a));
        return Stream.of(Connection.STRAVA, Connection.DUOLINGO).map(p -> view(p, mine.get(p))).toList();
    }

    private static ConnectionView view(String provider, Connection c) {
        if (c == null) return new ConnectionView(provider, "NOT_CONNECTED", false, null, null, null, null);
        boolean waiting = Connection.PENDING.equals(c.getStatus());
        return new ConnectionView(provider, waiting ? "NOT_CONNECTED" : c.getStatus(), c.getClientSecret() != null,
                c.getName(), c.getError(), c.getLastSyncedAt(), Connection.DUOLINGO.equals(provider) ? stats(c) : null);
    }

    private static ConnectionView.DuolingoStats stats(Connection c) {
        LocalDate today = LocalDate.now(ZONE);
        String monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString();
        String from = today.minusDays(13).toString();
        Map<String, Integer> recent = new TreeMap<>(c.getXpByDay() == null ? Map.of() : c.getXpByDay());
        recent.keySet().removeIf(day -> day.compareTo(from) < 0);
        int week = recent.entrySet().stream().filter(e -> e.getKey().compareTo(monday) >= 0).mapToInt(Map.Entry::getValue).sum();
        return new ConnectionView.DuolingoStats(c.getStreak() == null ? 0 : c.getStreak(), c.getStreakSince(),
                c.getTotalXp() == null ? 0 : c.getTotalXp(), c.getSpanishXp(), week, recent);
    }

    // ── Connect ─────────────────────────────────────────────────────────

    /** Saves the keys and returns the Strava page where the user says yes. */
    public String beginStrava(StravaConnectRequest request, String redirectUri) {
        String userId = UserContext.getRequiredUserId();
        if (!TokenAuthFilter.isAllowedOrigin(request.getOrigin())) throw new IllegalArgumentException("Open this from the app itself");
        if ((request.getClientId() == null) != (request.getClientSecret() == null)) {
            throw new IllegalArgumentException("Strava needs both the Client ID and the Client Secret");
        }
        Connection c = mine(userId, Connection.STRAVA);
        if (request.getClientId() != null) {
            c.setClientId(request.getClientId());
            c.setClientSecret(encryption.encrypt(request.getClientSecret()));
            c.setAccessToken(null);
            c.setRefreshToken(null);
            c.setStatus(Connection.PENDING);
            c.setError(null);
            c = connections.save(c);
        } else if (c.getClientSecret() == null) {
            throw new IllegalArgumentException("Add your Strava Client ID and Client Secret first");
        }
        return strava.authorizeUrl(c.getClientId(), redirectUri, seal(userId, request.getOrigin(), request.getReturnTo()));
    }

    /**
     * Strava sent the browser back. There is no session here: the sealed state is the only proof of
     * who asked, so it's checked before anything else. Returns where to send the browser next.
     */
    public String finishStrava(String state, String code, String scope, String error) {
        String[] sealed = open(state);
        String userId = sealed[0];
        String back = sealed[1] + sealed[2] + (sealed[2].contains("?") ? "&" : "?");
        if (error != null || code == null) return back + "connect_error=denied";
        // The user can untick this on Strava's page, and without it there is nothing to read.
        if (scope == null || !scope.contains("activity:read")) return back + "connect_error=scope";

        UserContext.setUserId(userId);
        try {
            Connection c = mine(userId, Connection.STRAVA);
            if (c.getClientSecret() == null) return back + "connect_error=failed";
            StravaClient.Tokens tokens = strava.exchange(c.getClientId(), encryption.decrypt(c.getClientSecret()), code);
            c.setAccessToken(encryption.encrypt(tokens.accessToken()));
            c.setRefreshToken(encryption.encrypt(tokens.refreshToken()));
            c.setAccessExpiresAt(Instant.ofEpochSecond(tokens.expiresAt()));
            if (tokens.athlete() != null) {
                c.setName(Stream.of(tokens.athlete().firstname(), tokens.athlete().lastname())
                        .filter(n -> n != null && !n.isBlank()).collect(Collectors.joining(" ")));
            }
            c.setStatus(Connection.CONNECTED);
            c.setError(null);
            c.setLastSyncedAt(null);
            c.setLastFullSyncAt(null);
            connections.save(c);
            return back + "connected=strava";
        } catch (RuntimeException e) {
            log.warn("Strava connection failed for user {}: {}", userId, e.getMessage());
            return back + "connect_error=failed";
        } finally {
            UserContext.clear();
        }
    }

    /** Today's numbers become the starting line; days count from the next lesson on. */
    public List<ConnectionView> connectDuolingo(String username) {
        String userId = UserContext.getRequiredUserId();
        DuolingoClient.Profile profile;
        try {
            profile = duolingo.profile(username).orElseThrow(() -> new IllegalArgumentException("No Duolingo profile has that username"));
        } catch (ConnectionException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
        Connection c = mine(userId, Connection.DUOLINGO);
        if (!profile.username().equalsIgnoreCase(c.getName())) c.setXpByDay(new HashMap<>());
        c.setName(profile.username());
        c.setStatus(Connection.CONNECTED);
        c.setError(null);
        c.setStreak(profile.streak());
        c.setStreakSince(text(profile.since()));
        c.setTotalXp(profile.totalXp());
        c.setSpanishXp(profile.spanishXp());
        c.setLastSyncedAt(Instant.now());
        connections.save(c);
        return list();
    }

    /** Forgets the keys and, for Strava, every activity copied from it. What the user typed stays. */
    public List<ConnectionView> disconnect(String provider) {
        String userId = UserContext.getRequiredUserId();
        connections.findByUserIdAndProvider(userId, provider).ifPresent(c -> {
            if (Connection.STRAVA.equals(provider) && c.getRefreshToken() != null) {
                try {
                    strava.revoke(c.getClientId(), encryption.decrypt(c.getClientSecret()), encryption.decrypt(c.getRefreshToken()));
                } catch (RuntimeException e) {
                    log.warn("Strava revoke failed for user {}: {}", userId, e.getMessage());
                }
            }
            connections.delete(c);
            if (Connection.STRAVA.equals(provider)) activities.deleteByUserIdAndStravaIdNotNull(userId);
        });
        return list();
    }

    private Connection mine(String userId, String provider) {
        return connections.findByUserIdAndProvider(userId, provider)
                .orElseGet(() -> Connection.builder().userId(userId).provider(provider).status(Connection.PENDING).build());
    }

    // ── Sync ────────────────────────────────────────────────────────────

    /** Reads whatever has gone stale (or everything, when forced). True when something changed. */
    public boolean sync(boolean force) {
        boolean changed = false;
        for (Connection c : connections.findByUserId(UserContext.getRequiredUserId())) {
            if (!Connection.CONNECTED.equals(c.getStatus())) continue;
            Instant due = c.getLastSyncedAt() == null ? Instant.MIN : c.getLastSyncedAt().plus(STALE_AFTER.get(c.getProvider()));
            if (force || due.isBefore(Instant.now())) changed |= syncOne(c.getId());
        }
        return changed;
    }

    private boolean syncOne(String id) {
        Instant now = Instant.now();
        Connection c = mongo.findAndModify(
                Query.query(Criteria.where("_id").is(id).and("status").is(Connection.CONNECTED)
                        .orOperator(Criteria.where("syncingUntil").is(null), Criteria.where("syncingUntil").lt(now))),
                new Update().set("syncingUntil", now.plus(LOCK)), FindAndModifyOptions.options().returnNew(true), Connection.class);
        if (c == null) return false;

        Update result = new Update().unset("syncingUntil");
        boolean changed = false;
        try {
            changed = Connection.STRAVA.equals(c.getProvider()) ? syncStrava(c, now, result) : syncDuolingo(c, now, result);
            result.set("lastSyncedAt", now).unset("error");
        } catch (ConnectionException e) {
            log.warn("{} sync failed for user {}: {}", c.getProvider(), c.getUserId(), e.getMessage());
            result.set("error", e.getMessage());
            if (e.isReconnect()) result.set("status", Connection.NEEDS_RECONNECT);
        } catch (RuntimeException e) {
            log.error("{} sync failed for user {}", c.getProvider(), c.getUserId(), e);
            result.set("error", "The last sync didn’t finish. It’ll try again within the hour.");
        }
        boolean gone = mongo.updateFirst(byId(id), result, Connection.class).getMatchedCount() == 0;
        // Disconnected while this was reading: leave nothing behind.
        if (gone && Connection.STRAVA.equals(c.getProvider())) activities.deleteByUserIdAndStravaIdNotNull(c.getUserId());
        return changed;
    }

    private static String text(LocalDate day) {
        return day == null ? null : day.toString();
    }

    private boolean syncDuolingo(Connection c, Instant now, Update result) {
        DuolingoClient.Profile p = duolingo.profile(c.getName())
                .orElseThrow(() -> new ConnectionException("That Duolingo username is gone. Connect the new one.", true));
        result.set("streak", p.streak()).set("streakSince", text(p.since())).set("totalXp", p.totalXp()).set("spanishXp", p.spanishXp());
        long gained = c.getSpanishXp() == null || p.spanishXp() == null ? 0 : p.spanishXp() - c.getSpanishXp();
        if (gained > 0) {
            // Seen today, but earned on the profile's latest day when that's after the last look.
            LocalDate today = now.atZone(ZONE).toLocalDate();
            LocalDate lastLook = c.getLastSyncedAt() == null ? today : c.getLastSyncedAt().atZone(ZONE).toLocalDate();
            LocalDate day = p.lastDay() != null && !p.lastDay().isBefore(lastLook) && !p.lastDay().isAfter(today) ? p.lastDay() : today;
            result.inc("xpByDay." + day, (int) gained);
        }
        return gained > 0 || p.totalXp() != (c.getTotalXp() == null ? -1 : c.getTotalXp()) || !Integer.valueOf(p.streak()).equals(c.getStreak())
                || !Objects.equals(text(p.since()), c.getStreakSince());
    }

    private boolean syncStrava(Connection c, Instant now, Update result) {
        String token = accessToken(c, now);
        boolean full = c.getLastFullSyncAt() == null || c.getLastFullSyncAt().plus(FULL_EVERY).isBefore(now);
        Instant after = full ? null : now.minus(RECENT);

        // Everything is read before anything is written, so a failed page never looks like a deletion.
        List<StravaClient.Activity> fetched = new ArrayList<>();
        for (int page = 1; ; page++) {
            List<StravaClient.Activity> batch = strava.activities(token, after, page);
            if (batch.isEmpty()) break;
            if (page > MAX_PAGES) throw new ConnectionException("There are more activities than this can read.", false);
            fetched.addAll(batch);
        }

        String userId = c.getUserId();
        List<StravaActivity> stored = activities.findByUserIdOrderByDateDesc(userId);
        Map<Long, StravaActivity> copied = new HashMap<>();
        List<StravaActivity> own = new ArrayList<>();
        for (StravaActivity a : stored) {
            if (a.getStravaId() != null) copied.put(a.getStravaId(), a);
            else own.add(a);
        }

        Instant expiresAt = now.plus(KEEP);
        List<StravaActivity> write = new ArrayList<>();
        Set<Long> keep = new HashSet<>();
        for (StravaClient.Activity a : fetched) {
            StravaActivity row = StravaActivities.toRow(a, userId, expiresAt);
            if (row == null || StravaActivities.takeMatch(own, row)) continue;
            keep.add(a.id());
            StravaActivity before = copied.get(a.id());
            if (before == null || !StravaActivities.same(before, row)) {
                if (before != null) row.setCreatedAt(before.getCreatedAt());
                write.add(row);
            }
        }
        List<StravaActivity> drop = copied.values().stream()
                .filter(a -> !keep.contains(a.getStravaId()))
                .filter(a -> after == null || (a.getStartTime() != null && a.getStartTime().isAfter(after)))
                .toList();

        if (!write.isEmpty()) activities.saveAll(write);
        if (!drop.isEmpty()) activities.deleteAll(drop);
        if (!keep.isEmpty()) {
            mongo.updateMulti(Query.query(Criteria.where("userId").is(userId).and("stravaId").in(keep)),
                    new Update().set("expiresAt", expiresAt), StravaActivity.class);
        }
        if (full) result.set("lastFullSyncAt", now);
        return !write.isEmpty() || !drop.isEmpty();
    }

    private String accessToken(Connection c, Instant now) {
        if (c.getRefreshToken() == null) throw new ConnectionException("Connect Strava again.", true);
        String secret;
        String refresh;
        try {
            if (c.getAccessExpiresAt() != null && c.getAccessExpiresAt().isAfter(now.plus(Duration.ofMinutes(5)))) {
                return encryption.decrypt(c.getAccessToken());
            }
            secret = encryption.decrypt(c.getClientSecret());
            refresh = encryption.decrypt(c.getRefreshToken());
        } catch (RuntimeException e) {
            throw new ConnectionException("The saved Strava keys can’t be read any more. Connect again.", true);
        }
        StravaClient.Tokens tokens = strava.refresh(c.getClientId(), secret, refresh);
        mongo.updateFirst(byId(c.getId()), new Update()
                .set("accessToken", encryption.encrypt(tokens.accessToken()))
                .set("refreshToken", encryption.encrypt(tokens.refreshToken()))
                .set("accessExpiresAt", Instant.ofEpochSecond(tokens.expiresAt())), Connection.class);
        return tokens.accessToken();
    }

    private static Query byId(String id) {
        return Query.query(Criteria.where("_id").is(id));
    }

    // ── The OAuth state, sealed with AES-GCM so it can't be forged or read ──

    private String seal(String userId, String origin, String returnTo) {
        String plain = String.join("\n", userId, origin, returnTo, String.valueOf(Instant.now().plus(STATE_LIFE).getEpochSecond()));
        return encryption.encrypt(plain).replace('+', '-').replace('/', '_');
    }

    private String[] open(String state) {
        try {
            String[] parts = encryption.decrypt(state.replace('-', '+').replace('_', '/')).split("\n");
            if (parts.length == 4 && Instant.now().getEpochSecond() <= Long.parseLong(parts[3])) return parts;
        } catch (RuntimeException e) {
            log.warn("Rejected a Strava callback with an unreadable state");
        }
        throw new IllegalArgumentException("This link has expired. Go back to the app and connect again.");
    }
}
