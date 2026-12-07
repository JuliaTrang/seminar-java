package com.nhom5.canteen.filter;

import com.nhom5.canteen.util.JsonUtil;
import com.nhom5.canteen.util.AuthSessions;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.sql.SQLException;

public class AuthFilter extends HttpFilter {
    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        // The auth servlet sets the Allow header for unsupported methods.
        if (usesUnsupportedAuthMethod(request)) {
            chain.doFilter(request, response);
            return;
        }
        response.setHeader("Cache-Control", "no-store");
        if (!AuthSessions.allowsOrigin(request)) {
            JsonUtil.originNotAllowed(response);
            return;
        }
        // A browser logout form should reach the redirect even after the session expires.
        if ("/api/auth/logout".equals(request.getServletPath()) && isFormSubmission(request)) {
            chain.doFilter(request, response);
            return;
        }

        Long userId;
        try {
            userId = AuthSessions.resolveUserId(request);
        } catch (SQLException e) {
            request.getServletContext().log("Remembered sign-in could not be restored", e);
            JsonUtil.internalError(response);
            return;
        }
        if (userId == null) {
            JsonUtil.authRequired(response);
            return;
        }
        chain.doFilter(request, response);
    }

    private boolean isFormSubmission(HttpServletRequest request) {
        String contentType = request.getContentType();
        return "navigate".equals(request.getHeader("Sec-Fetch-Mode"))
                || (contentType != null
                    && "application/x-www-form-urlencoded".equalsIgnoreCase(contentType.split(";", 2)[0].strip()));
    }

    private boolean usesUnsupportedAuthMethod(HttpServletRequest request) {
        return switch (request.getServletPath()) {
            case "/api/auth/me" -> !"GET".equals(request.getMethod());
            case "/api/auth/logout" -> !"POST".equals(request.getMethod());
            default -> false;
        };
    }
}
