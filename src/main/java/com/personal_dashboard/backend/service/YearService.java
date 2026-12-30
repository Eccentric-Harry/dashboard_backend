package com.personal_dashboard.backend.service;

import com.personal_dashboard.backend.dto.YearStateResponse;
import com.personal_dashboard.backend.dto.YearStateResponse.ProgramGlance;
import com.personal_dashboard.backend.dto.YearStateResponse.Run;
import com.personal_dashboard.backend.dto.request.PhraseRequest;
import com.personal_dashboard.backend.dto.request.RaceRequest;
import com.personal_dashboard.backend.dto.request.YearMomentRequest;
import com.personal_dashboard.backend.dto.request.YearPlanRequest;
import com.personal_dashboard.backend.model.DailyFoodLog;
import com.personal_dashboard.backend.model.GoalCheckIn;
import com.personal_dashboard.backend.model.ProgramLog;
import com.personal_dashboard.backend.model.Race;
import com.personal_dashboard.backend.model.StravaActivity;
import com.personal_dashboard.backend.model.YearKit;
import com.personal_dashboard.backend.model.YearMoment;
import com.personal_dashboard.backend.model.YearPlan;
import com.personal_dashboard.backend.repository.ProgramRepository;
import com.personal_dashboard.backend.repository.RaceRepository;
import com.personal_dashboard.backend.repository.StravaActivityRepository;
import com.personal_dashboard.backend.repository.YearKitRepository;
import com.personal_dashboard.backend.repository.YearMomentRepository;
import com.personal_dashboard.backend.repository.YearPlanRepository;
import com.personal_dashboard.backend.security.UserContext;
import com.personal_dashboard.backend.util.ParallelReads;
import com.personal_dashboard.backend.util.YearRules;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * /year: who the user is becoming, and the evidence for it. Most of the evidence is read from
 * what they already log (Strava, Nutrition, the Quiet Path, the Lighthouse); this service only
 * stores what nothing else can see — the plan, races, conversations and spoken Spanish.
 *
 * <p>It returns facts, never a verdict. A day with nothing on it is unknown, not missed.
 */
@Service
@RequiredArgsConstructor
public class YearService {

    static final int MAX_RACES = 300;
    static final int MAX_CUSTOM_PHRASES = 300;
    static final int SIGNAL_DAYS = 35;
    static final int RUN_DAYS = 60;
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern KEY = Pattern.compile("^[a-z0-9-]{1,40}$");
    private static final Set<String> RUN_SPORTS = Set.of("run", "trailrun", "virtualrun");

    private final YearPlanRepository planRepository;
    private final RaceRepository raceRepository;
    private final YearMomentRepository momentRepository;
    private final YearKitRepository kitRepository;
    private final ProgramRepository programRepository;
    private final StravaActivityRepository stravaActivityRepository;
    private final MongoTemplate mongoTemplate;

    // ── Read ────────────────────────────────────────────────────────────

    public YearStateResponse getState(LocalDate requested) {
        String userId = UserContext.getRequiredUserId();
        LocalDate today = clientDay(requested);
        int year = YearRules.planningYear(today);
        LocalDate signalsFrom = today.minusDays(SIGNAL_DAYS - 1L);
        LocalDate runsFrom = today.minusDays(RUN_DAYS - 1L);

        var planRead = ParallelReads.fork(() -> planRepository.findFirstByUserIdAndYear(userId, year).orElse(null));
        var racesRead = ParallelReads.fork(() -> raceRepository.findByUserIdOrderByDateAsc(userId));
        var momentsRead = ParallelReads.fork(() -> momentRepository.findByUserIdSince(userId, today.minusYears(1)));
        var kitRead = ParallelReads.fork(() -> kitRepository.findByUserId(userId).orElseGet(YearKit::new));
        var programRead = ParallelReads.fork(() -> programRepository.findFirstByUserIdAndStatusOrderByStartDateDesc(userId, "ACTIVE").orElse(null));
        // Spring Data's Between is exclusive; widened by a day and filtered below.
        var activitiesRead = ParallelReads.fork(() -> stravaActivityRepository.findByUserIdAndDateBetween(userId, runsFrom.minusDays(1), today.plusDays(1)));
        var trainingRead = ParallelReads.fork(() -> trainingLogs(userId, runsFrom, today));
        var foodRead = ParallelReads.fork(() -> foodDays(userId, signalsFrom, today));
        var calmRead = ParallelReads.fork(() -> calmDays(userId, signalsFrom, today));

        Set<String> health = new TreeSet<>();
        List<Run> runs = new ArrayList<>();
        for (StravaActivity a : ParallelReads.join(activitiesRead)) {
            if (a.getDate() == null || a.getDate().isBefore(runsFrom) || a.getDate().isAfter(today)) continue;
            if (!a.getDate().isBefore(signalsFrom)) health.add(a.getDate().toString());
            String sport = a.getSportType() == null ? "" : a.getSportType().toLowerCase().replace(" ", "");
            if (RUN_SPORTS.contains(sport)) addRun(runs, a.getDate(), a.getDistanceKm());
        }
        for (ProgramLog log : ParallelReads.join(trainingRead)) {
            if (log.getDate() == null || "REST".equals(log.getLevel())) continue;
            if (!log.getDate().isBefore(signalsFrom)) health.add(log.getDate().toString());
            if ("run".equals(log.getTrack())) addRun(runs, log.getDate(), log.getDistanceKm());
        }

        Map<String, List<String>> signals = new LinkedHashMap<>();
        signals.put("health", List.copyOf(health));
        signals.put("calm", ParallelReads.join(calmRead));
        signals.put("food", ParallelReads.join(foodRead));

        var program = ParallelReads.join(programRead);
        return YearStateResponse.builder()
                .year(year)
                .plan(ParallelReads.join(planRead))
                .races(ParallelReads.join(racesRead))
                .moments(ParallelReads.join(momentsRead))
                .kit(ParallelReads.join(kitRead))
                .signals(signals)
                .runs(runs)
                .program(program == null || program.getEndDate() == null ? null
                        : ProgramGlance.builder().title(program.getTitle()).endDate(program.getEndDate().toString()).build())
                .build();
    }

    private static void addRun(List<Run> runs, LocalDate date, Double km) {
        if (km != null && km > 0) runs.add(Run.builder().date(date.toString()).km(km).build());
    }

    private List<ProgramLog> trainingLogs(String userId, LocalDate from, LocalDate to) {
        return mongoTemplate.find(new Query(Criteria.where("userId").is(userId)
                .and("track").in("run", "lift").and("date").gte(from).lte(to)), ProgramLog.class);
    }

    /** Days with food logged. A day without is unknown — nothing here says how anyone ate. */
    private List<String> foodDays(String userId, LocalDate from, LocalDate to) {
        Query q = new Query(Criteria.where("userId").is(userId).and("dateString").gte(from.toString()).lte(to.toString()));
        q.fields().include("dateString").include("dailyTotals");
        Set<String> days = new TreeSet<>();
        for (DailyFoodLog log : mongoTemplate.find(q, DailyFoodLog.class)) {
            var totals = log.getDailyTotals();
            if (log.getDateString() != null && totals != null && totals.getTotalCalories() != null && totals.getTotalCalories() > 0) {
                days.add(log.getDateString());
            }
        }
        return List.copyOf(days);
    }

    /** Days with a mindful practice checked in on /goals. Mood and /mind are private to /mind and never read. */
    private List<String> calmDays(String userId, LocalDate from, LocalDate to) {
        Set<String> days = new TreeSet<>();
        for (GoalCheckIn c : mongoTemplate.find(new Query(Criteria.where("userId").is(userId)
                .and("date").gte(from).lte(to).and("practice").nin(null, "other")), GoalCheckIn.class)) {
            days.add(c.getDate().toString());
        }
        return List.copyOf(days);
    }

    // ── Plan ────────────────────────────────────────────────────────────

    public YearPlan savePlan(YearPlanRequest request, LocalDate requested) {
        String userId = UserContext.getRequiredUserId();
        int year = YearRules.planningYear(clientDay(requested));

        Map<String, String> statements = new HashMap<>();
        request.getStatements().forEach((pillar, text) -> {
            requirePillar(pillar);
            String clean = clean(text);
            if (clean != null) statements.put(pillar, clean);
        });

        Set<Integer> quarters = new HashSet<>();
        List<YearPlan.Season> seasons = new ArrayList<>();
        for (YearPlanRequest.SeasonRequest s : request.getSeasons()) {
            if (!quarters.add(s.getQuarter())) throw new IllegalArgumentException("Each season can only be planned once");
            requireFocus(s.getLead());
            List<String> keep = s.getKeep() == null ? List.of() : s.getKeep().stream().distinct().filter(k -> !k.equals(s.getLead())).toList();
            keep.forEach(YearService::requireFocus);
            seasons.add(YearPlan.Season.builder().quarter(s.getQuarter()).lead(s.getLead()).keep(keep).build());
        }
        seasons.sort((a, b) -> Integer.compare(a.getQuarter(), b.getQuarter()));

        YearPlan plan = planRepository.findFirstByUserIdAndYear(userId, year)
                .orElseGet(() -> YearPlan.builder().userId(userId).year(year).build());
        plan.setStatements(statements);
        plan.setSeasons(seasons);
        return planRepository.save(plan);
    }

    // ── Races ───────────────────────────────────────────────────────────

    public Race createRace(RaceRequest request) {
        String userId = UserContext.getRequiredUserId();
        if (raceRepository.countByUserId(userId) >= MAX_RACES) {
            throw new IllegalArgumentException("The wall is full at " + MAX_RACES + " races");
        }
        return raceRepository.save(apply(Race.builder().userId(userId).build(), request));
    }

    public Race updateRace(String id, RaceRequest request) {
        return raceRepository.save(apply(ownedRace(id), request));
    }

    public void deleteRace(String id) {
        raceRepository.delete(ownedRace(id));
    }

    private static Race apply(Race race, RaceRequest r) {
        String status = r.getStatus() == null ? Race.PLANNED : r.getStatus();
        boolean finished = Race.FINISHED.equals(status);
        if (finished && r.getDate().isAfter(LocalDate.now(ZONE).plusDays(1))) {
            throw new IllegalArgumentException("That race hasn't happened yet");
        }
        race.setName(r.getName().trim());
        race.setDate(r.getDate());
        race.setDistanceKm(r.getDistanceKm());
        race.setCity(clean(r.getCity()));
        race.setUrl(clean(r.getUrl()));
        race.setBib(clean(r.getBib()));
        race.setStatus(status);
        race.setFinishSeconds(finished ? r.getFinishSeconds() : null);
        race.setMemory(clean(r.getMemory()));
        return race;
    }

    private Race ownedRace(String id) {
        return raceRepository.findByIdAndUserId(id, UserContext.getRequiredUserId())
                .orElseThrow(() -> new IllegalArgumentException("Race not found with id: " + id));
    }

    // ── Moments ─────────────────────────────────────────────────────────

    public YearMoment addMoment(YearMomentRequest r) {
        if (r.getDate().isAfter(LocalDate.now(ZONE).plusDays(1))) {
            throw new IllegalArgumentException("That day hasn't happened yet");
        }
        YearMoment.YearMomentBuilder moment = YearMoment.builder()
                .userId(UserContext.getRequiredUserId())
                .kind(r.getKind()).date(r.getDate()).text(clean(r.getText()));
        if (YearMoment.HELLO.equals(r.getKind())) {
            if (r.getActual() == null) throw new IllegalArgumentException("Say how it went");
            moment.pillar("people").step(r.getStep()).person(clean(r.getPerson()))
                    .expected(r.getExpected()).actual(r.getActual()).followUp(clean(r.getFollowUp()));
        } else {
            requirePillar(r.getPillar());
            if (clean(r.getText()) == null) throw new IllegalArgumentException("Write what you did");
            moment.pillar(r.getPillar());
        }
        return momentRepository.save(moment.build());
    }

    /** The question was asked — it leaves the "ask next time" list. */
    public YearMoment markFollowedUp(String id) {
        YearMoment moment = ownedMoment(id);
        moment.setFollowedUp(true);
        return momentRepository.save(moment);
    }

    public void deleteMoment(String id) {
        momentRepository.delete(ownedMoment(id));
    }

    private YearMoment ownedMoment(String id) {
        return momentRepository.findByIdAndUserId(id, UserContext.getRequiredUserId())
                .orElseThrow(() -> new IllegalArgumentException("Moment not found with id: " + id));
    }

    // ── Kit: stories and Spanish ────────────────────────────────────────

    public YearKit saveStory(String key, String text) {
        requireKey(key);
        String clean = clean(text);
        return updateKit(clean == null ? new Update().unset("stories." + key) : new Update().set("stories." + key, clean));
    }

    public YearKit reviewPhrase(String key, String result, LocalDate requested) {
        requireKey(key);
        LocalDate today = clientDay(requested);
        YearKit kit = kitRepository.findByUserId(UserContext.getRequiredUserId()).orElseGet(YearKit::new);
        YearKit.Card card = kit.getCards() == null ? null : kit.getCards().get(key);
        return updateKit(new Update()
                .set("cards." + key, YearRules.review(card, result, today))
                .addToSet("practised", today.toString()));
    }

    public YearKit addPhrase(PhraseRequest request) {
        YearKit kit = kitRepository.findByUserId(UserContext.getRequiredUserId()).orElseGet(YearKit::new);
        if (kit.getCustom() != null && kit.getCustom().size() >= MAX_CUSTOM_PHRASES) {
            throw new IllegalArgumentException("That's " + MAX_CUSTOM_PHRASES + " phrases of your own — remove some first");
        }
        return updateKit(new Update().push("custom", YearKit.Phrase.builder()
                .key("own-" + UUID.randomUUID().toString().substring(0, 12))
                .es(request.getEs().trim()).en(request.getEn().trim()).build()));
    }

    public YearKit deletePhrase(String key) {
        requireKey(key);
        return updateKit(new Update()
                .pull("custom", new Query(Criteria.where("key").is(key)))
                .unset("cards." + key));
    }

    /** One atomic change to the user's kit, created on first use. */
    private YearKit updateKit(Update update) {
        Query mine = new Query(Criteria.where("userId").is(UserContext.getRequiredUserId()));
        FindAndModifyOptions options = FindAndModifyOptions.options().upsert(true).returnNew(true);
        try {
            return mongoTemplate.findAndModify(mine, update, options, YearKit.class);
        } catch (DuplicateKeyException e) {
            // Two first writes at once: the other one created the kit, so this now updates it.
            return mongoTemplate.findAndModify(mine, update, options, YearKit.class);
        }
    }

    // ── Helpers ─────────────────────────────────────────────────────────

    /** The client's day when it is within one of the server's, else the server's. */
    private static LocalDate clientDay(LocalDate requested) {
        LocalDate now = LocalDate.now(ZONE);
        return requested == null || requested.isBefore(now.minusDays(1)) || requested.isAfter(now.plusDays(1)) ? now : requested;
    }

    private static void requirePillar(String pillar) {
        if (pillar == null || !YearRules.PILLARS.contains(pillar)) throw new IllegalArgumentException("Unknown pillar: " + pillar);
    }

    private static void requireFocus(String focus) {
        if (focus == null || !YearRules.FOCUSES.contains(focus)) throw new IllegalArgumentException("Unknown focus: " + focus);
    }

    private static void requireKey(String key) {
        if (!KEY.matcher(key).matches()) throw new IllegalArgumentException("Unknown key: " + key);
    }

    private static String clean(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
