package com.personal_dashboard.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * Representation of a saved meal template/preset stored in the backend directory.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MealTemplateDTO {
    private String id;
    private String description;
    private Integer calories;
    private Integer proteinGrams;
    private String mealType;
    private String mealQuality;
    private Integer itemCount;
    private Map<String, Object> data;
}
