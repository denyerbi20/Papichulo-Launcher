// SPDX-License-Identifier: GPL-3.0-or-later

package dev.chulo.core.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

import java.io.IOException;
import java.time.Instant;

/** Configuración única de Gson para los ficheros del launcher. */
public final class Json {
    public static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .serializeNulls()
            .registerTypeAdapter(Instant.class, new InstantAdapter())
            .create();

    private Json() {
    }

    public static JsonObject parseObject(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    /** Serializa {@link Instant} como ISO-8601 (evita reflexión sobre java.time). */
    private static final class InstantAdapter extends TypeAdapter<Instant> {
        @Override
        public void write(JsonWriter out, Instant value) throws IOException {
            if (value == null) {
                out.nullValue();
            } else {
                out.value(value.toString());
            }
        }

        @Override
        public Instant read(JsonReader in) throws IOException {
            if (in.peek() == JsonToken.NULL) {
                in.nextNull();
                return Instant.EPOCH;
            }
            return Instant.parse(in.nextString());
        }
    }
}
