package com.personal_dashboard.backend.util;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;

/**
 * Flexible deserializer for java.time.Instant that handles standard ISO-8601 strings,
 * epoch milliseconds, and MongoDB extended JSON {"$date": "..."} or {"$date": 123456789}.
 */
public class FlexibleInstantDeserializer extends JsonDeserializer<Instant> {

    @Override
    public Instant deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
        if (p.currentToken() == JsonToken.VALUE_STRING) {
            return parseInstant(p.getText());
        } else if (p.currentToken() == JsonToken.VALUE_NUMBER_INT) {
            return Instant.ofEpochMilli(p.getLongValue());
        } else if (p.currentToken() == JsonToken.START_OBJECT) {
            JsonNode node = p.getCodec().readTree(p);
            if (node.has("$date")) {
                JsonNode dateNode = node.get("$date");
                if (dateNode.isTextual()) {
                    return parseInstant(dateNode.asText());
                } else if (dateNode.isNumber()) {
                    return Instant.ofEpochMilli(dateNode.asLong());
                }
            }
        }
        return null;
    }

    private Instant parseInstant(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException e) {
            // Check if it's a date-only string like YYYY-MM-DD
            try {
                return LocalDate.parse(text).atStartOfDay(ZoneOffset.UTC).toInstant();
            } catch (Exception ex) {
                return null;
            }
        }
    }
}
