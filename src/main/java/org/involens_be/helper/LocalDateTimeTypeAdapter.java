package org.involens_be.helper;

import lombok.extern.slf4j.Slf4j;

import com.google.gson.*;

import java.lang.reflect.Type;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Slf4j
public class LocalDateTimeTypeAdapter implements JsonSerializer<LocalDateTime>, JsonDeserializer<LocalDateTime>{
    private static final DateTimeFormatter formatter = DateTimeFormatter.ofPattern("d::MMM::uuuu HH::mm::ss");

    /** Serializes a local timestamp. */
    @Override
    public JsonElement serialize(LocalDateTime localDateTime, Type srcType, JsonSerializationContext context) {
        log.info("Start serializing a local timestamp.");
        return new JsonPrimitive(formatter.format(localDateTime));
    }

    /** Deserializes a local timestamp. */
    @Override
    public LocalDateTime deserialize(JsonElement json, Type typeOfT, JsonDeserializationContext context) {
        log.info("Start deserializing a local timestamp.");
        return LocalDateTime.parse(json.getAsString(), formatter);
    }
}
