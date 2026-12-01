package com.nhom5.canteen.filter;

import com.nhom5.canteen.util.AuthJson;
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
            AuthJson.originNotAllowed(response);
            return;
        }

        Long userId;
        try {
            userId = AuthSessions.resolveUserId(request);
        } catch (SQLException e) {
            request.getServletContext().log("Remembered sign-in could not be restored", e);
            AuthJson.internalError(response);
            return;
        }
        if (userId == null) {
            AuthJson.authRequired(response);
            return;
        }
        chain.doFilter(request, response);
    }

    private boolean usesUnsupportedAuthMethod(HttpServletRequest request) {
        return switch (request.getServletPath()) {
            case "/api/auth/me" -> !"GET".equals(request.getMethod());
            case "/api/auth/logout" -> !"POST".equals(request.getMethod());
            default -> false;
        };
    }
}
