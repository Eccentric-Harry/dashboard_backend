package com.personal_dashboard.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.personal_dashboard.backend.dto.MealTemplateDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MealTemplateServiceTest {

    private MealTemplateService templateService;
    private ObjectMapper objectMapper;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        templateService = new MealTemplateService(objectMapper, null);
        ReflectionTestUtils.setField(templateService, "templatesDirectoryPath", tempDir.toString());
        templateService.init();
    }

    @Test
    void seedsInitialTemplatesAndSavesNewOne() throws IOException {
        // Two initial templates seeded automatically from classpath
        List<MealTemplateDTO> initial = templateService.getTemplates();
        assertEquals(2, initial.size());
        assertTrue(initial.stream().anyMatch(t -> t.getId().equals("protein-oats-with-milk")));
        assertTrue(initial.stream().anyMatch(t -> t.getId().equals("protein-bread-peanut-butter")));

        Map<String, Object> doc = new HashMap<>();
        doc.put("description", "Greek Yogurt with Berries");
        doc.put("calories", 250);
        doc.put("proteinGrams", 20);
        doc.put("mealType", "Snack");
        doc.put("mealQuality", "A");

        MealTemplateDTO saved = templateService.saveTemplate(doc, null);
        assertNotNull(saved);
        assertEquals("greek-yogurt-with-berries", saved.getId());
        assertEquals("Greek Yogurt with Berries", saved.getDescription());
        assertEquals(250, saved.getCalories());
        assertEquals(20, saved.getProteinGrams());

        List<MealTemplateDTO> all = templateService.getTemplates();
        assertEquals(3, all.size());

        var fetched = templateService.getTemplateById("greek-yogurt-with-berries");
        assertTrue(fetched.isPresent());
        assertEquals("Snack", fetched.get().getMealType());
    }

    @Test
    void rejectsEmptyDocument() {
        assertThrows(IllegalArgumentException.class, () -> templateService.saveTemplate(Map.of(), null));
    }
}
