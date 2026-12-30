package com.personal_dashboard.backend.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/** Create or fully replace a race. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RaceRequest {

    @NotBlank(message = "Name is required")
    @Size(max = 80, message = "Name is too long")
    private String name;

    @NotNull(message = "Date is required")
    private LocalDate date;

    @NotNull(message = "Distance is required")
    @DecimalMin(value = "0.5", message = "Distance is too short")
    @DecimalMax(value = "250", message = "Distance is too long")
    private Double distanceKm;

    @Size(max = 60, message = "City is too long")
    private String city;

    @Size(max = 500, message = "Link is too long")
    @Pattern(regexp = "^$|^https?://.+", message = "The link should start with https://")
    private String url;

    @Size(max = 12, message = "Bib is too long")
    private String bib;

    @Pattern(regexp = "PLANNED|FINISHED|SKIPPED", message = "status must be PLANNED, FINISHED or SKIPPED")
    private String status;

    @Min(value = 60, message = "Finish time is too short")
    @Max(value = 172800, message = "Finish time is too long")
    private Integer finishSeconds;

    @Size(max = 200, message = "Keep the memory to 200 characters")
    private String memory;
}
