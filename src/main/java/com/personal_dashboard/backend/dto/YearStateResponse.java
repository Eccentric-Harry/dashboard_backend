package com.personal_dashboard.backend.dto;

import com.personal_dashboard.backend.model.Race;
import com.personal_dashboard.backend.model.YearKit;
import com.personal_dashboard.backend.model.YearMoment;
import com.personal_dashboard.backend.model.YearPlan;
import com.personal_dashboard.backend.model.YearPromise;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/** Everything /year draws, in one read. Raw facts only: the client counts, nobody scores. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class YearStateResponse {

    /** The year being planned: next year from mid-December, else this one. */
    private int year;

    /** Null until the user writes one. */
    private YearPlan plan;

    /** Every race, oldest first. */
    private List<Race> races;

    /** The last year's hellos and evidence. */
    private List<YearMoment> moments;

    private YearKit kit;

    /** The last eight weeks' promises, oldest first. */
    private List<YearPromise> promises;

    /** Pillar → days (yyyy-MM-dd) another part of Life OS recorded something for it, last five weeks. */
    private Map<String, List<String>> signals;

    /** Runs with a distance over the last 60 days — what the long-run guide reads. */
    private List<Run> runs;

    /** The active /goals program, if there is one, so the year can pick up where it ends. */
    private ProgramGlance program;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Run {
        private String date;
        private double km;
        /** Moving time; null when it wasn't recorded. */
        private Integer seconds;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProgramGlance {
        private String title;
        private String endDate;
    }
}
