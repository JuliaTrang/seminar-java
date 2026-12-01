package com.nhom5.canteen.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

public class LoggingFilter extends HttpFilter {
    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String path = request.getContextPath() + request.getServletPath()
                + Objects.toString(request.getPathInfo(), "");
        path = path.replace('\r', '_').replace('\n', '_');
        long start = System.nanoTime();
        boolean completed = false;
        try {
            chain.doFilter(request, response);
            completed = true;
        } finally {
            int status = completed || response.isCommitted()
                    ? response.getStatus() : HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
            long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            request.getServletContext().log("%s %s -> %d (%d ms)"
                    .formatted(request.getMethod(), path, status, elapsedMillis));
        }
    }
}
