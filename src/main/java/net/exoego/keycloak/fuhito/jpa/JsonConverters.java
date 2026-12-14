package net.exoego.keycloak.fuhito.jpa;

import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import net.exoego.keycloak.fuhito.domain.Unchecked;

/**
 * Stores maps as JSON text, so that the columns work on every database.
 */
public final class JsonConverters {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private JsonConverters() {
    }

    private static String writeJson(Map<String, ?> map) {
        return Unchecked.runIo(() -> MAPPER.writeValueAsString(map == null ? Map.of() : map));
    }

    /**
     * Writes one value as the converter writes it in a map.
     *
     * @param value the value
     * @return the JSON text
     */
    static String jsonText(Object value) {
        return Unchecked.runIo(() -> MAPPER.writeValueAsString(value));
    }

    private static <T> Map<String, T> readJson(String json, TypeReference<Map<String, T>> type) {
        if (json == null) {
            return new LinkedHashMap<>();
        }
        return Unchecked.runIo(() -> MAPPER.readValue(json, type));
    }

    /**
     * Converts a map of free values.
     */
    @Converter
    public static class ValueMap implements AttributeConverter<Map<String, Object>, String> {

        /**
         * Creates the converter.
         */
        public ValueMap() {
        }

        @Override
        public String convertToDatabaseColumn(Map<String, Object> attribute) {
            return writeJson(attribute);
        }

        @Override
        public Map<String, Object> convertToEntityAttribute(String dbData) {
            return readJson(dbData, new TypeReference<>() { });
        }
    }
}
