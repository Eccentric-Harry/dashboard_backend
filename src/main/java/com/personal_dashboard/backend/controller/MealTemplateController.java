package com.personal_dashboard.backend.controller;

import com.personal_dashboard.backend.dto.ApiMeta;
import com.personal_dashboard.backend.dto.ApiResponse;
import com.personal_dashboard.backend.dto.FoodEntryDTO;
import com.personal_dashboard.backend.dto.MealTemplateDTO;
import com.personal_dashboard.backend.service.MealTemplateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Controller for managing and logging saved meal templates/presets stored in the backend directory.
 * This avoids redundant vision AI model calls for repeated or staple meals.
 */
@RestController
@RequestMapping({"/api/v1/meals/templates", "/api/v1/health/meal-templates"})
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Meal Templates", description = "Endpoints for saved meal JSON templates/presets")
public class MealTemplateController {

    private final MealTemplateService templateService;

    /**
     * List all saved meal templates from the backend directory.
     */
    @GetMapping
    @Operation(summary = "List saved meal templates", description = "Returns all meal preset documents stored in the backend directory.")
    public ResponseEntity<ApiResponse<List<MealTemplateDTO>>> getTemplates() {
        List<MealTemplateDTO> templates = templateService.getTemplates();
        return ResponseEntity.ok(ApiResponse.<List<MealTemplateDTO>>builder()
                .data(templates)
                .meta(buildMeta("list"))
                .build());
    }

    /**
     * Get a single saved meal template by ID.
     */
    @GetMapping("/{id}")
    @Operation(summary = "Get meal template by ID", description = "Returns the specific meal template including its full analysis payload.")
    public ResponseEntity<ApiResponse<MealTemplateDTO>> getTemplate(@PathVariable String id) {
        return templateService.getTemplateById(id)
                .map(dto -> ResponseEntity.ok(ApiResponse.<MealTemplateDTO>builder()
                        .data(dto)
                        .meta(buildMeta("get"))
                        .build()))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(ApiResponse.<MealTemplateDTO>builder()
                                .meta(buildMeta("not-found"))
                                .build()));
    }

    /**
     * Add a new meal template document to the backend directory.
     */
    @PostMapping
    @Operation(summary = "Add meal template", description = "Saves a new meal JSON document to the backend directory.")
    public ResponseEntity<ApiResponse<MealTemplateDTO>> createTemplate(
            @RequestBody Map<String, Object> document,
            @RequestParam(value = "id", required = false) String customId) {
        log.info("POST /meals/templates — adding template with customId: {}", customId);

        try {
            MealTemplateDTO saved = templateService.saveTemplate(document, customId);
            return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.<MealTemplateDTO>builder()
                    .data(saved)
                    .meta(buildMeta("created"))
                    .build());
        } catch (IllegalArgumentException e) {
            log.warn("[MealTemplate] Validation error: {}", e.getMessage());
            return ResponseEntity.badRequest().body(ApiResponse.<MealTemplateDTO>builder()
                    .meta(buildMeta("validation-error"))
                    .build());
        } catch (IOException e) {
            log.error("[MealTemplate] Error saving template file: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiResponse.<MealTemplateDTO>builder()
                    .meta(buildMeta("save-error"))
                    .build());
        }
    }

    /**
     * Log a meal directly from a template for a given date and meal type.
     */
    @PostMapping("/{id}/log")
    @Operation(summary = "Log meal from template", description = "Logs a preset meal to the daily food log with correct current date, timestamp and context.")
    public ResponseEntity<ApiResponse<FoodEntryDTO>> logMealFromTemplate(
            @PathVariable String id,
            @RequestParam(value = "date", required = false) String date,
            @RequestParam(value = "mealType", required = false) String mealType) {
        log.info("POST /meals/templates/{}/log — date: {}, mealType: {}", id, date, mealType);

        try {
            FoodEntryDTO dto = templateService.logTemplateMeal(id, date, mealType);
            return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.<FoodEntryDTO>builder()
                    .data(dto)
                    .meta(buildMeta("logged"))
                    .build());
        } catch (IllegalArgumentException e) {
            log.warn("[MealTemplate] Log error: {}", e.getMessage());
            return ResponseEntity.badRequest().body(ApiResponse.<FoodEntryDTO>builder()
                    .meta(buildMeta("not-found"))
                    .build());
        } catch (Exception e) {
            log.error("[MealTemplate] Error logging template meal: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiResponse.<FoodEntryDTO>builder()
                    .meta(buildMeta("log-error"))
                    .build());
        }
    }

    private ApiMeta buildMeta(String action) {
        return ApiMeta.builder()
                .requestId(UUID.randomUUID().toString())
                .timestamp(Instant.now().toString())
                .source("meal-templates-" + action)
                .build();
    }
}
