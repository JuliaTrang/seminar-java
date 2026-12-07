package com.nhom5.canteen.controller;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.nhom5.canteen.util.JsonUtil;
import jakarta.servlet.http.HttpServletRequest;

import java.io.IOException;
import java.util.Map;
import java.util.Set;

record CartRequest(Action action, long dishId, int quantity) {
    enum Action { VIEW, ADD, SET, REMOVE }

    private static final long MAX_ID = 9_007_199_254_740_991L;

    static CartRequest parse(HttpServletRequest request) throws IOException, Problem {
        String path = request.getPathInfo();
        String method = request.getMethod();
        if (path == null || path.equals("/")) {
            if (!method.equals("GET")) throw Problem.method("GET");
            return new CartRequest(Action.VIEW, 0, 0);
        }
        if (path.equals("/items")) {
            if (!method.equals("POST")) throw Problem.method("POST");
            JsonObject body = readBody(request, Set.of("dishId", "quantity"));
            return new CartRequest(Action.ADD, number(body, "dishId", MAX_ID), (int) number(body, "quantity", 99));
        }
        if (!path.startsWith("/items/") || path.indexOf('/', "/items/".length()) >= 0) {
            throw new Problem(404, "NOT_FOUND", "Không tìm thấy API.");
        }
        if (!method.equals("PUT") && !method.equals("DELETE")) throw Problem.method("PUT, DELETE");
        long id = pathId(path.substring("/items/".length()));
        if (method.equals("DELETE")) return new CartRequest(Action.REMOVE, id, 0);
        return new CartRequest(Action.SET, id, (int) number(readBody(request, Set.of("quantity")), "quantity", 99));
    }

    private static JsonObject readBody(HttpServletRequest request, Set<String> allowed) throws IOException, Problem {
        String type = request.getContentType();
        if (type == null || !"application/json".equalsIgnoreCase(type.split(";", 2)[0].strip())) {
            throw new Problem(415, "UNSUPPORTED_MEDIA_TYPE", "Yêu cầu phải dùng application/json.");
        }
        JsonElement json;
        try {
            json = JsonUtil.read(request);
        } catch (JsonSyntaxException invalid) {
            throw new Problem(400, "INVALID_JSON", "JSON không hợp lệ.");
        }
        if (json == null) throw new Problem(400, "INVALID_JSON", "Thiếu nội dung JSON.");
        if (!json.isJsonObject()) throw new Problem(400, "VALIDATION_ERROR", "Body phải là một đối tượng JSON.");
        JsonObject body = json.getAsJsonObject();
        for (String key : body.keySet()) {
            if (!allowed.contains(key)) throw Problem.field(key, "Trường không được hỗ trợ.");
        }
        return body;
    }

    private static long number(JsonObject body, String key, long maximum) throws Problem {
        JsonElement value = body.get(key);
        if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
            try {
                long n = value.getAsBigDecimal().longValueExact();
                if (n > 0 && n <= maximum) return n;
            } catch (ArithmeticException | NumberFormatException invalid) {
                // Fractional or out-of-range number.
            }
        }
        throw Problem.field(key, "Giá trị phải là số nguyên từ 1 đến " + maximum + ".");
    }

    private static long pathId(String raw) throws Problem {
        try {
            long id = Long.parseLong(raw);
            if (id > 0 && id <= MAX_ID && raw.matches("[0-9]+")) return id;
        } catch (NumberFormatException invalid) {
            // Includes a missing or oversized ID.
        }
        throw Problem.field("dishId", "Mã món không hợp lệ.");
    }

    static final class Problem extends Exception {
        final int status;
        final String code;
        final Map<String, String> fields;
        final String allow;

        Problem(int status, String code, String message) {
            this(status, code, message, Map.of(), null);
        }

        private Problem(int status, String code, String message, Map<String, String> fields, String allow) {
            super(message);
            this.status = status;
            this.code = code;
            this.fields = fields;
            this.allow = allow;
        }

        static Problem field(String key, String message) {
            return new Problem(400, "VALIDATION_ERROR", "Dữ liệu chưa hợp lệ.", Map.of(key, message), null);
        }

        static Problem method(String allowed) {
            return new Problem(405, "METHOD_NOT_ALLOWED", "Phương thức HTTP không được hỗ trợ.", Map.of(), allowed);
        }
    }
}
