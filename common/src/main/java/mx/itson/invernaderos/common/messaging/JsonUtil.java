package mx.itson.invernaderos.common.messaging;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

/**
 * Utilidad compartida de serialización JSON.
 */
public final class JsonUtil {
    private static final Gson GSON = new Gson();
    private static final Gson PRETTY_GSON = new GsonBuilder().setPrettyPrinting().create();

    private JsonUtil() {
    }

    public static String toJson(Object obj) {
        return GSON.toJson(obj);
    }

    public static String toPrettyJson(Object obj) {
        return PRETTY_GSON.toJson(obj);
    }

    public static <T> T fromJson(String json, Class<T> clazz) {
        return GSON.fromJson(json, clazz);
    }
}
