package com.personal_dashboard.backend.util;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.personal_dashboard.backend.dto.request.FoodEntryRequest;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class FlexibleInstantDeserializerTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void deserializesMongoDateObject() throws Exception {
        String json = "{\"description\":\"Test\",\"calories\":100,\"proteinGrams\":10,\"mealType\":\"Snack\",\"date\":\"2026-10-01\",\"timestamp\":{\"$date\":\"2026-10-01T03:30:00Z\"}}";
        FoodEntryRequest req = mapper.readValue(json, FoodEntryRequest.class);
        assertNotNull(req.getTimestamp());
        assertEquals(Instant.parse("2026-10-01T03:30:00Z"), req.getTimestamp());
    }

    @Test
    void deserializesIsoString() throws Exception {
        String json = "{\"description\":\"Test\",\"calories\":100,\"proteinGrams\":10,\"mealType\":\"Snack\",\"date\":\"2026-10-01\",\"timestamp\":\"2026-10-01T03:30:00Z\"}";
        FoodEntryRequest req = mapper.readValue(json, FoodEntryRequest.class);
        assertNotNull(req.getTimestamp());
        assertEquals(Instant.parse("2026-10-01T03:30:00Z"), req.getTimestamp());
    }

    @Test
    void deserializesDateOnlyString() throws Exception {
        String json = "{\"description\":\"Test\",\"calories\":100,\"proteinGrams\":10,\"mealType\":\"Snack\",\"date\":\"2026-10-01\",\"timestamp\":\"2026-10-01\"}";
        FoodEntryRequest req = mapper.readValue(json, FoodEntryRequest.class);
        assertNotNull(req.getTimestamp());
    }
}
