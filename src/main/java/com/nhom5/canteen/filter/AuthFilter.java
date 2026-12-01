package com.nhom5.canteen.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;

public class AuthFilter extends HttpFilter {
    public static final String USER_ID_ATTRIBUTE = "userId";

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        response.setHeader("Cache-Control", "no-store");
        if (hasAuthenticatedUser(request.getSession(false))) {
            chain.doFilter(request, response);
            return;
        }

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json; charset=UTF-8");
        response.getWriter().write("""
                {"error":{"code":"AUTH_REQUIRED","message":"Bạn cần đăng nhập."}}
                """);
    }

    private boolean hasAuthenticatedUser(HttpSession session) {
        if (session == null) {
            return false;
        }
        try {
            return session.getAttribute(USER_ID_ATTRIBUTE) instanceof Long userId && userId > 0;
        } catch (IllegalStateException invalidatedSession) {
            // A concurrent logout can invalidate the session before the attribute is read.
            return false;
        }
    }
}
