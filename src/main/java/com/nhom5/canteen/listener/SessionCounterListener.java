package com.nhom5.canteen.listener;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;

import java.util.concurrent.atomic.AtomicInteger;

public class SessionCounterListener implements HttpSessionListener, ServletContextListener {
    private final AtomicInteger activeSessions = new AtomicInteger();

    @Override
    public void contextInitialized(ServletContextEvent event) {
        event.getServletContext().getSessionCookieConfig().setAttribute("SameSite", "Lax");
    }

    @Override
    public void sessionCreated(HttpSessionEvent event) {
        event.getSession().getServletContext().log("Active HTTP sessions = " + activeSessions.incrementAndGet());
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent event) {
        event.getSession().getServletContext().log("Active HTTP sessions = " + activeSessions.decrementAndGet());
    }
}
