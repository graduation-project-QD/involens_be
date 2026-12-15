package org.involens_be.helper;

import lombok.extern.slf4j.Slf4j;

import com.google.gson.*;

import java.lang.reflect.Type;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

@Slf4j
public class LocalDateTypeAdapter implements JsonSerializer<LocalDate>, JsonDeserializer<LocalDate>{
private final DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /** Serializes a date. */
    @Override
    public JsonElement serialize(final LocalDate date, final Type typeOfSrc, final JsonSerializationContext context) {
        log.info("Start serializing a date.");
        return new JsonPrimitive(date.format(formatter));
    }

    /** Deserializes a date. */
    @Override
    public LocalDate deserialize(final JsonElement json, final Type typeOfT, final JsonDeserializationContext context)
            throws JsonParseException {
        log.info("Start deserializing a date.");
        return LocalDate.parse(json.getAsString(), formatter);
    }
}
