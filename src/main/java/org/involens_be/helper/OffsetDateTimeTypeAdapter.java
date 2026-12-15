package org.involens_be.helper;

import com.google.gson.*;
import lombok.extern.slf4j.Slf4j;

import java.lang.reflect.Type;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

@Slf4j(topic = "OFFSET-DATE-TIME-ADAPTER")
public class OffsetDateTimeTypeAdapter
        implements JsonSerializer<OffsetDateTime>, JsonDeserializer<OffsetDateTime> {

    /** Serializes a provider effective time using the ISO-8601 offset date-time format. */
    @Override
    public JsonElement serialize(
            OffsetDateTime value,
            Type sourceType,
            JsonSerializationContext context) {
        log.info("Start serializing an offset timestamp.");
        JsonElement result = new JsonPrimitive(DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(value));
        return result;
    }

    /** Deserializes an ISO-8601 provider effective time while preserving its UTC offset. */
    @Override
    public OffsetDateTime deserialize(
            JsonElement json,
            Type targetType,
            JsonDeserializationContext context) throws JsonParseException {
        log.info("Start deserializing an offset timestamp.");
        String value = json.getAsString();
        try {
            OffsetDateTime result = OffsetDateTime.parse(value, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
            return result;
        } catch (RuntimeException exception) {
            throw new JsonParseException("Invalid ISO-8601 offset date-time: " + value, exception);
        }
    }
}
