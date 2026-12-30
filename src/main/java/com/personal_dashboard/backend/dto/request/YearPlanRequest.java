package com.personal_dashboard.backend.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/** Replaces the year's statements and seasons. Keys are checked by YearService. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class YearPlanRequest {

    @NotNull(message = "Statements are required")
    private Map<String, @Size(max = 160, message = "Keep it to one sentence (160 characters)") String> statements;

    @NotNull(message = "Seasons are required")
    @Size(max = 4, message = "A year has four seasons")
    private List<@Valid @NotNull SeasonRequest> seasons;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SeasonRequest {

        @Min(value = 1, message = "quarter must be 1–4")
        @Max(value = 4, message = "quarter must be 1–4")
        private int quarter;

        @NotNull(message = "Pick what leads the season")
        private String lead;

        @Size(max = 2, message = "Keep at most two others warm")
        private List<String> keep;
    }
}
