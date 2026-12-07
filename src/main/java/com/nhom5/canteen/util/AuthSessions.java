package com.nhom5.canteen.util;

import com.nhom5.canteen.dao.UserDao;
import com.nhom5.canteen.listener.DatabaseContextListener;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import javax.sql.DataSource;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;
import java.util.regex.Pattern;

public final class AuthSessions {
    public static final String USER_ID_ATTRIBUTE = "userId";
    public static final int REMEMBER_MAX_AGE = 7 * 24 * 60 * 60;

    private static final String REMEMBER_COOKIE = "CANTEEN_REMEMBER";
    private static final Pattern TOKEN_FORMAT = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private AuthSessions() {}

    public static UserDao userDao(ServletContext context) {
        if (context.getAttribute(DatabaseContextListener.DATA_SOURCE_ATTRIBUTE) instanceof DataSource dataSource) {
            return new UserDao(dataSource);
        }
        return null;
    }

    public static Long currentUserId(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session == null ? null : readUserId(session);
    }

    public static Long resolveUserId(HttpServletRequest request) throws SQLException {
        Long userId = currentUserId(request);
        if (userId != null) {
            return userId;
        }

        String tokenHash = rememberTokenHash(request);
        if (tokenHash == null) {
            return null;
        }
        UserDao users = userDao(request.getServletContext());
        if (users == null) {
            return null;
        }
        userId = users.findRememberedUserId(tokenHash);
        if (userId != null) {
            signIn(request, userId);
        }
        return userId;
    }

    public static void signIn(HttpServletRequest request, long userId) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            try {
                Long previousUser = readUserId(session);
                if (previousUser != null && previousUser != userId) {
                    session.invalidate();
                } else {
                    request.changeSessionId();
                }
            } catch (IllegalStateException invalidatedSession) {
                // A concurrent logout already ended this session.
            }
        }
        request.getSession().setAttribute(USER_ID_ATTRIBUTE, userId);
    }

    public static void invalidate(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            try {
                session.invalidate();
            } catch (IllegalStateException invalidatedSession) {
                // The session has already ended.
            }
        }
    }

    public static boolean allowsOrigin(HttpServletRequest request) {
        switch (request.getMethod()) {
            case "GET", "HEAD", "OPTIONS", "TRACE" -> { return true; }
        }
        String origin = request.getHeader("Origin");
        if (origin == null) {
            return true;
        }
        try {
            URI uri = URI.create(origin);
            int port = uri.getPort() == -1 ? (request.isSecure() ? 443 : 80) : uri.getPort();
            return request.getScheme().equalsIgnoreCase(uri.getScheme())
                    && request.getServerName().equalsIgnoreCase(uri.getHost())
                    && request.getServerPort() == port && uri.getRawUserInfo() == null
                    && "".equals(uri.getRawPath()) && uri.getRawQuery() == null && uri.getRawFragment() == null;
        } catch (IllegalArgumentException malformedOrigin) {
            return false;
        }
    }

    public static String newRememberToken() {
        byte[] randomBytes = new byte[32];
        RANDOM.nextBytes(randomBytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }

    public static String rememberTokenHash(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (REMEMBER_COOKIE.equals(cookie.getName()) && TOKEN_FORMAT.matcher(cookie.getValue()).matches()) {
                    return hashToken(cookie.getValue());
                }
            }
        }
        return null;
    }

    public static String hashToken(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    public static void setRememberCookie(HttpServletRequest request, HttpServletResponse response, String token) {
        response.addCookie(authCookie(request, REMEMBER_COOKIE, token, REMEMBER_MAX_AGE));
    }

    public static void clearRememberCookie(HttpServletRequest request, HttpServletResponse response) {
        response.addCookie(authCookie(request, REMEMBER_COOKIE, "", 0));
    }

    public static void clearSessionCookie(HttpServletRequest request, HttpServletResponse response) {
        String cookieName = Objects.requireNonNullElse(request.getServletContext().getSessionCookieConfig().getName(),
                "JSESSIONID");
        Cookie cookie = authCookie(request, cookieName, "", 0);
        String sessionPath = request.getServletContext().getSessionCookieConfig().getPath();
        if (sessionPath != null) {
            cookie.setPath(sessionPath);
        }
        response.addCookie(cookie);
    }

    private static Cookie authCookie(HttpServletRequest request, String name, String value, int age) {
        Cookie cookie = new Cookie(name, value);
        cookie.setHttpOnly(true);
        cookie.setSecure(request.isSecure());
        cookie.setPath(request.getContextPath().isEmpty() ? "/" : request.getContextPath());
        cookie.setAttribute("SameSite", "Lax");
        cookie.setMaxAge(age);
        return cookie;
    }

    private static Long readUserId(HttpSession session) {
        try {
            Object value = session.getAttribute(USER_ID_ATTRIBUTE);
            return value instanceof Long userId && userId > 0 ? userId : null;
        } catch (IllegalStateException invalidatedSession) {
            return null;
        }
    }
}
