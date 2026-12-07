package com.nhom5.canteen.controller;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.nhom5.canteen.dao.UserDao;
import com.nhom5.canteen.util.JsonUtil;
import com.nhom5.canteen.util.AuthSessions;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.mindrot.jbcrypt.BCrypt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@WebServlet({"/api/auth/register", "/api/auth/login", "/api/auth/logout", "/api/auth/me"})
public class AuthServlet extends HttpServlet {
    private static final String REGISTER_PATH = "/api/auth/register";
    private static final String LOGIN_PATH = "/api/auth/login";
    private static final String LOGOUT_PATH = "/api/auth/logout";
    private static final String ME_PATH = "/api/auth/me";

    private static final Set<String> REGISTER_FIELDS = Set.of("name", "email", "password");
    private static final Set<String> LOGIN_FIELDS = Set.of("email", "password", "rememberMe");
    private static final Pattern EMAIL = Pattern.compile(
            "[a-z0-9.!#$%&'*+/=?^_`{|}~-]+@(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+"
                    + "[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?");
    private static final String DUMMY_HASH = BCrypt.hashpw("unmatched-password", BCrypt.gensalt());

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        String path = request.getServletPath();
        String expectedMethod = ME_PATH.equals(path) ? "GET" : "POST";
        if (!expectedMethod.equals(request.getMethod())) {
            response.setHeader("Allow", expectedMethod);
            JsonUtil.error(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED",
                    "Phương thức HTTP không được hỗ trợ.");
            return;
        }
        if (!AuthSessions.allowsOrigin(request)) {
            JsonUtil.originNotAllowed(response);
            return;
        }

        try {
            switch (path) {
                case REGISTER_PATH -> register(request, response);
                case LOGIN_PATH -> login(request, response);
                case LOGOUT_PATH -> logout(request, response);
                case ME_PATH -> me(request, response);
                default -> JsonUtil.error(response, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND",
                        "Không tìm thấy API.");
            }
        } catch (InputError invalid) {
            JsonUtil.error(response, invalid.status, invalid.code, invalid.getMessage(), invalid.fields);
        } catch (SQLException | RuntimeException e) {
            getServletContext().log("Authentication request failed for " + path, e);
            if (!response.isCommitted()) {
                response.resetBuffer();
                JsonUtil.internalError(response);
            }
        }
    }

    private void register(HttpServletRequest request, HttpServletResponse response) throws IOException, SQLException, InputError {
        AuthInput input = readInput(request, true);
        UserDao users = requireUsers();
        String previousHash = AuthSessions.rememberTokenHash(request);
        UserDao.User user = users.create(input.name(), input.email(),
                BCrypt.hashpw(input.password(), BCrypt.gensalt()), previousHash);
        if (user == null) {
            JsonUtil.error(response, HttpServletResponse.SC_CONFLICT, "EMAIL_ALREADY_EXISTS", "Email đã được sử dụng.");
            return;
        }
        AuthSessions.signIn(request, user.id());
        if (previousHash != null) {
            AuthSessions.clearRememberCookie(request, response);
        }
        JsonUtil.data(response, HttpServletResponse.SC_CREATED, user);
    }

    private void login(HttpServletRequest request, HttpServletResponse response) throws IOException, SQLException, InputError {
        AuthInput input = readInput(request, false);
        UserDao users = requireUsers();
        UserDao.Credentials credentials = users.findCredentials(input.email());
        String passwordHash = credentials == null ? DUMMY_HASH : credentials.passwordHash();
        if (!BCrypt.checkpw(input.password(), passwordHash) || credentials == null) {
            JsonUtil.error(response, HttpServletResponse.SC_UNAUTHORIZED, "INVALID_CREDENTIALS",
                    "Email hoặc mật khẩu không đúng.");
            return;
        }

        UserDao.User user = credentials.user();
        String previousHash = AuthSessions.rememberTokenHash(request);
        if (input.rememberMe()) {
            String token = AuthSessions.newRememberToken();
            users.replaceRememberToken(user.id(), AuthSessions.hashToken(token), AuthSessions.REMEMBER_MAX_AGE, previousHash);
            AuthSessions.setRememberCookie(request, response, token);
        } else {
            users.revokeRememberToken(previousHash);
            AuthSessions.clearRememberCookie(request, response);
        }
        AuthSessions.signIn(request, user.id());
        JsonUtil.data(response, HttpServletResponse.SC_OK, user);
    }

    private void logout(HttpServletRequest request, HttpServletResponse response) throws IOException, SQLException {
        String tokenHash = AuthSessions.rememberTokenHash(request);
        if (tokenHash != null) {
            requireUsers().revokeRememberToken(tokenHash);
        }
        AuthSessions.invalidate(request);
        AuthSessions.clearSessionCookie(request, response);
        AuthSessions.clearRememberCookie(request, response);
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", request.getContextPath() + "/");
    }

    private void me(HttpServletRequest request, HttpServletResponse response) throws IOException, SQLException {
        Long userId = AuthSessions.currentUserId(request);
        UserDao.User user = userId == null ? null : requireUsers().findById(userId);
        if (user == null) {
            AuthSessions.invalidate(request);
            JsonUtil.authRequired(response);
            return;
        }
        JsonUtil.data(response, HttpServletResponse.SC_OK, user);
    }

    private UserDao requireUsers() throws SQLException {
        UserDao users = AuthSessions.userDao(getServletContext());
        if (users == null) {
            throw new SQLException("Database data source is unavailable");
        }
        return users;
    }

    private AuthInput readInput(HttpServletRequest request, boolean registration) throws IOException, InputError {
        String contentType = request.getContentType();
        if (contentType == null || !"application/json".equalsIgnoreCase(contentType.split(";", 2)[0].strip())) {
            throw new InputError(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE",
                    "Yêu cầu phải dùng application/json.", Map.of());
        }

        JsonElement json;
        try {
            json = JsonUtil.read(request);
        } catch (JsonSyntaxException e) {
            throw invalidJson();
        }
        if (json == null) {
            throw invalidJson();
        }
        if (!json.isJsonObject()) {
            throw validationError(Map.of());
        }

        JsonObject body = json.getAsJsonObject();
        Set<String> allowedFields = registration ? REGISTER_FIELDS : LOGIN_FIELDS;
        Map<String, String> errors = new LinkedHashMap<>();
        for (String field : body.keySet()) {
            if (!allowedFields.contains(field)) {
                errors.put(field, "Trường không được hỗ trợ.");
            }
        }

        String name = stringField(body, "name").strip();
        if (registration && !validName(name)) {
            errors.put("name", "Tên phải dài từ 2 đến 100 ký tự.");
        }
        String email = stringField(body, "email").strip().toLowerCase(Locale.ROOT);
        if (!validEmail(email)) {
            errors.put("email", "Email không hợp lệ.");
        }
        String password = stringField(body, "password");
        if (!validPassword(password, registration ? 8 : 1)) {
            errors.put("password", registration ? "Mật khẩu phải có ít nhất 8 ký tự và tối đa 72 byte UTF-8."
                    : "Mật khẩu phải khác rỗng và tối đa 72 byte UTF-8.");
        }

        boolean rememberMe = false;
        if (!registration && body.has("rememberMe")) {
            JsonElement remember = body.get("rememberMe");
            if (remember.isJsonPrimitive() && remember.getAsJsonPrimitive().isBoolean()) {
                rememberMe = remember.getAsBoolean();
            } else {
                errors.put("rememberMe", "Giá trị phải là true hoặc false.");
            }
        }
        if (!errors.isEmpty()) {
            throw validationError(errors);
        }
        return new AuthInput(name, email, password, rememberMe);
    }

    private static String stringField(JsonObject body, String field) {
        JsonElement value = body.get(field);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : "";
    }

    private static boolean validName(String name) {
        int length = name.codePointCount(0, name.length());
        return length >= 2 && length <= 100 && name.indexOf('\0') < 0 && StandardCharsets.UTF_8.newEncoder().canEncode(name);
    }

    private static boolean validEmail(String email) {
        if (email.length() > 254 || !EMAIL.matcher(email).matches()) {
            return false;
        }
        String local = email.substring(0, email.indexOf('@'));
        return local.length() <= 64 && !local.startsWith(".") && !local.endsWith(".") && !local.contains("..");
    }

    private static boolean validPassword(String password, int minimumLength) {
        return password.codePointCount(0, password.length()) >= minimumLength
                && StandardCharsets.UTF_8.newEncoder().canEncode(password)
                && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private static InputError invalidJson() {
        return new InputError(HttpServletResponse.SC_BAD_REQUEST, "INVALID_JSON", "JSON không hợp lệ.", Map.of());
    }

    private static InputError validationError(Map<String, String> fields) {
        return new InputError(HttpServletResponse.SC_BAD_REQUEST, "VALIDATION_ERROR", "Dữ liệu chưa hợp lệ.", fields);
    }

    private record AuthInput(String name, String email, String password, boolean rememberMe) {}

    private static class InputError extends Exception {
        private final int status;
        private final String code;
        private final Map<String, String> fields;

        private InputError(int status, String code, String message, Map<String, String> fields) {
            super(message);
            this.status = status;
            this.code = code;
            this.fields = fields;
        }
    }
}
