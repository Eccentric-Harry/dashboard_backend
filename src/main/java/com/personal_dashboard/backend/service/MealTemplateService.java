package com.personal_dashboard.backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.personal_dashboard.backend.dto.FoodEntryDTO;
import com.personal_dashboard.backend.dto.MealTemplateDTO;
import com.personal_dashboard.backend.model.MealEntry;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class MealTemplateService {

    private final ObjectMapper objectMapper;
    private final DailyFoodLogService dailyFoodLogService;

    @Value("${nutrition.templates.directory:data/meal_templates}")
    private String templatesDirectoryPath;

    @PostConstruct
    public void init() {
        try {
            Path dir = getTemplatesDirectory();
            if (!Files.exists(dir)) {
                Files.createDirectories(dir);
                log.info("[MealTemplateService] Created templates directory: {}", dir.toAbsolutePath());
            }

            // Seed initial templates from classpath if directory is empty
            File[] existingFiles = dir.toFile().listFiles((d, name) -> name.toLowerCase().endsWith(".json"));
            if (existingFiles == null || existingFiles.length == 0) {
                seedFromClasspath(dir);
            }
        } catch (Exception e) {
            log.warn("[MealTemplateService] Initialization error: {}", e.getMessage(), e);
        }
    }

    public Path getTemplatesDirectory() {
        Path path = Paths.get(templatesDirectoryPath);
        if (!path.isAbsolute()) {
            path = Paths.get(System.getProperty("user.dir", ".")).resolve(templatesDirectoryPath).normalize();
        }
        return path;
    }

    private void seedFromClasspath(Path targetDir) {
        try {
            PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
            Resource[] resources = resolver.getResources("classpath*:meal_templates/*.json");
            for (Resource r : resources) {
                String filename = r.getFilename();
                if (filename != null) {
                    Path dest = targetDir.resolve(filename);
                    if (!Files.exists(dest)) {
                        Files.copy(r.getInputStream(), dest);
                        log.info("[MealTemplateService] Seeded template {} to {}", filename, dest.toAbsolutePath());
                    }
                }
            }
        } catch (IOException e) {
            log.warn("[MealTemplateService] Could not seed templates from classpath: {}", e.getMessage());
        }
    }

    /**
     * Retrieve all meal templates from the templates directory.
     */
    public List<MealTemplateDTO> getTemplates() {
        Path dir = getTemplatesDirectory();
        if (!Files.exists(dir)) {
            return Collections.emptyList();
        }

        File[] files = dir.toFile().listFiles((d, name) -> name.toLowerCase().endsWith(".json"));
        if (files == null || files.length == 0) {
            return Collections.emptyList();
        }

        List<MealTemplateDTO> templates = new ArrayList<>();
        for (File file : files) {
            try {
                MealTemplateDTO dto = parseTemplateFile(file);
                if (dto != null) {
                    templates.add(dto);
                }
            } catch (Exception e) {
                log.error("[MealTemplateService] Failed to read template file {}: {}", file.getName(), e.getMessage());
            }
        }

        templates.sort(Comparator.comparing(MealTemplateDTO::getDescription, String.CASE_INSENSITIVE_ORDER));
        return templates;
    }

    /**
     * Get a specific template by ID.
     */
    public Optional<MealTemplateDTO> getTemplateById(String id) {
        String safeId = sanitizeId(id);
        Path filePath = getTemplatesDirectory().resolve(safeId + ".json");
        if (!Files.exists(filePath)) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(parseTemplateFile(filePath.toFile()));
        } catch (Exception e) {
            log.error("[MealTemplateService] Failed to parse template {}: {}", id, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Save a new or updated template document as a JSON file in the backend directory.
     */
    public MealTemplateDTO saveTemplate(Map<String, Object> document, String customId) throws IOException {
        if (document == null || document.isEmpty()) {
            throw new IllegalArgumentException("Template document cannot be empty");
        }

        String description = extractString(document, "description");
        if (description == null || description.isBlank()) {
            description = extractString(document, "mealLabel");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("Template document must have a description or mealLabel");
        }

        String id = customId != null && !customId.isBlank()
                ? sanitizeId(customId)
                : slugify(description);

        Path dir = getTemplatesDirectory();
        if (!Files.exists(dir)) {
            Files.createDirectories(dir);
        }

        Path targetFile = dir.resolve(id + ".json");
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(targetFile.toFile(), document);
        log.info("[MealTemplateService] Saved template {} to {}", id, targetFile.toAbsolutePath());

        return parseTemplateFile(targetFile.toFile());
    }

    /**
     * Direct logging of a meal from a saved template.
     * Ensures date, timestamp and other contextual info are properly updated.
     */
    public FoodEntryDTO logTemplateMeal(String templateId, String targetDate, String targetMealType) {
        MealTemplateDTO template = getTemplateById(templateId)
                .orElseThrow(() -> new IllegalArgumentException("Meal template not found: " + templateId));

        Map<String, Object> data = template.getData();

        String finalDate = targetDate != null && !targetDate.isBlank()
                ? targetDate.trim()
                : LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);

        String templateMealType = template.getMealType();
        String finalMealType = targetMealType != null && !targetMealType.isBlank()
                ? targetMealType.trim()
                : (templateMealType != null && !templateMealType.isBlank() ? templateMealType : "Breakfast");

        // Build MealEntry from template data
        Map<String, Object> healthAnalysis = extractMap(data, "healthAnalysis");
        Map<String, Object> glycaemic = extractMap(data, "glycaemicAssessment");
        if (glycaemic == null) {
            glycaemic = extractMap(data, "glycaemic_assessment");
        }
        if (glycaemic != null) {
            healthAnalysis = healthAnalysis != null ? new LinkedHashMap<>(healthAnalysis) : new LinkedHashMap<>();
            if (!healthAnalysis.containsKey("glycaemic_assessment")) {
                healthAnalysis.put("glycaemic_assessment", glycaemic);
            }
        }

        MealEntry entry = MealEntry.builder()
                .id(UUID.randomUUID().toString())
                .description(template.getDescription())
                .calories(template.getCalories())
                .proteinGrams(template.getProteinGrams())
                .mealQuality(template.getMealQuality())
                .timestamp(Instant.now())
                .notes(extractString(data, "notes"))
                .recipeCategory(extractString(data, "recipeCategory"))
                .serving(extractString(data, "serving"))
                .servingNotes(extractString(data, "servingNotes"))
                .sourceNotes(extractString(data, "sourceNotes"))
                .importKey(extractString(data, "importKey"))
                .analysisMetadata(extractMap(data, "analysisMetadata"))
                .mealItems(extractListMap(data, "mealItems"))
                .totalSummary(extractMap(data, "totalSummary"))
                .gapsAndWarnings(extractList(data, "gapsAndWarnings"))
                .technicalDiagnostic(extractMap(data, "technicalDiagnostic"))
                .acneImpactAssessment(extractMap(data, "acneImpactAssessment"))
                .healthAnalysis(healthAnalysis)
                .recompositionAssessment(extractMap(data, "recompositionAssessment"))
                .satietyAndEnergyProfile(extractMap(data, "satietyAndEnergyProfile"))
                .nutritionalBalanceDiagnostic(extractMap(data, "nutritionalBalanceDiagnostic"))
                .dailyContext(extractMap(data, "dailyContext"))
                .glycaemicAssessment(glycaemic)
                .build();

        dailyFoodLogService.addMeal(finalDate, finalMealType, entry);

        return FoodEntryDTO.builder()
                .id(entry.getId())
                .description(entry.getDescription())
                .calories(entry.getCalories())
                .proteinGrams(entry.getProteinGrams())
                .mealType(finalMealType)
                .date(finalDate)
                .mealQuality(entry.getMealQuality())
                .notes(entry.getNotes())
                .recipeCategory(entry.getRecipeCategory())
                .serving(entry.getServing())
                .servingNotes(entry.getServingNotes())
                .sourceNotes(entry.getSourceNotes())
                .analysisMetadata(entry.getAnalysisMetadata())
                .mealItems(entry.getMealItems())
                .totalSummary(entry.getTotalSummary())
                .gapsAndWarnings(entry.getGapsAndWarnings())
                .technicalDiagnostic(entry.getTechnicalDiagnostic())
                .acneImpactAssessment(entry.getAcneImpactAssessment())
                .healthAnalysis(healthAnalysis)
                .recompositionAssessment(entry.getRecompositionAssessment())
                .satietyAndEnergyProfile(entry.getSatietyAndEnergyProfile())
                .nutritionalBalanceDiagnostic(entry.getNutritionalBalanceDiagnostic())
                .dailyContext(entry.getDailyContext())
                .glycaemicAssessment(glycaemic)
                .build();
    }

    // ─── Internal Parsing Helpers ──────────────────────────────────────────

    private MealTemplateDTO parseTemplateFile(File file) throws IOException {
        Map<String, Object> data = objectMapper.readValue(file, new TypeReference<>() {});
        String filename = file.getName();
        String id = filename.endsWith(".json")
                ? filename.substring(0, filename.length() - 5)
                : filename;

        String description = extractString(data, "description");
        if (description == null || description.isBlank()) {
            description = extractString(data, "mealLabel");
            if (description == null || description.isBlank()) {
                description = id;
            }
        }

        Integer calories = extractInt(data, "calories");
        if (calories == null) {
            Map<String, Object> totals = extractMap(data, "totalSummary");
            if (totals != null) {
                calories = extractInt(totals, "calories_kcal");
            }
        }

        Integer protein = extractInt(data, "proteinGrams");
        if (protein == null) {
            Map<String, Object> totals = extractMap(data, "totalSummary");
            if (totals != null) {
                protein = extractInt(totals, "protein_g");
            }
        }

        String mealType = extractString(data, "mealType");
        String mealQuality = extractString(data, "mealQuality");
        if (mealQuality == null) {
            Map<String, Object> recomp = extractMap(data, "recompositionAssessment");
            if (recomp != null) {
                mealQuality = extractString(recomp, "letter_grade");
            }
        }

        List<Map<String, Object>> items = extractListMap(data, "mealItems");
        int itemCount = items != null ? items.size() : 0;

        return MealTemplateDTO.builder()
                .id(id)
                .description(description)
                .calories(calories != null ? calories : 0)
                .proteinGrams(protein != null ? protein : 0)
                .mealType(mealType)
                .mealQuality(mealQuality)
                .itemCount(itemCount)
                .data(data)
                .build();
    }

    private String sanitizeId(String id) {
        return id.trim().toLowerCase().replaceAll("[^a-z0-9_-]", "-").replaceAll("-+", "-");
    }

    private String slugify(String text) {
        String slug = text.trim().toLowerCase()
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        return slug.isBlank() ? "template-" + UUID.randomUUID().toString().substring(0, 8) : slug;
    }

    private String extractString(Map<String, Object> map, String key) {
        if (map == null) return null;
        Object val = map.get(key);
        return val != null ? String.valueOf(val).trim() : null;
    }

    private Integer extractInt(Map<String, Object> map, String key) {
        if (map == null) return null;
        Object val = map.get(key);
        if (val instanceof Number) {
            return (int) Math.round(((Number) val).doubleValue());
        }
        if (val instanceof String) {
            try {
                return (int) Math.round(Double.parseDouble((String) val));
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractMap(Map<String, Object> map, String key) {
        if (map == null) return null;
        Object val = map.get(key);
        return val instanceof Map ? (Map<String, Object>) val : null;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> extractListMap(Map<String, Object> map, String key) {
        if (map == null) return null;
        Object val = map.get(key);
        return val instanceof List ? (List<Map<String, Object>>) val : null;
    }

    @SuppressWarnings("unchecked")
    private List<Object> extractList(Map<String, Object> map, String key) {
        if (map == null) return null;
        Object val = map.get(key);
        return val instanceof List ? (List<Object>) val : null;
    }
}
