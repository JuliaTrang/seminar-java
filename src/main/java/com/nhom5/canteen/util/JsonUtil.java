package com.nhom5.canteen.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.Strictness;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

public final class JsonUtil {
    private static final Gson GSON = new GsonBuilder()
            .setStrictness(Strictness.STRICT)
            .serializeNulls()
            .create();

    private JsonUtil() {}

    public static JsonElement read(HttpServletRequest request) throws IOException {
        return GSON.fromJson(request.getReader(), JsonElement.class);
    }

    public static void data(HttpServletResponse response, int status, Object data) throws IOException {
        write(response, status, Map.of("data", data));
    }

    public static void error(HttpServletResponse response, int status, String code, String message)
            throws IOException {
        error(response, status, code, message, Map.of());
    }

    public static void error(HttpServletResponse response, int status, String code, String message,
                             Map<String, String> fields) throws IOException {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", code);
        error.put("message", message);
        if (!fields.isEmpty()) {
            error.put("fields", fields);
        }
        write(response, status, Map.of("error", error));
    }

    public static void authRequired(HttpServletResponse response) throws IOException {
        error(response, HttpServletResponse.SC_UNAUTHORIZED, "AUTH_REQUIRED", "Bạn cần đăng nhập.");
    }

    public static void originNotAllowed(HttpServletResponse response) throws IOException {
        error(response, HttpServletResponse.SC_FORBIDDEN, "ORIGIN_NOT_ALLOWED", "Nguồn yêu cầu không hợp lệ.");
    }

    public static void internalError(HttpServletResponse response) throws IOException {
        error(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Đã xảy ra lỗi máy chủ.");
    }

    private static void write(HttpServletResponse response, int status, Object body) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json; charset=UTF-8");
        GSON.toJson(body, response.getWriter());
    }
}
