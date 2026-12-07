package com.nhom5.canteen.util;

import jakarta.servlet.http.HttpSession;

import java.util.LinkedHashMap;
import java.util.Map;

/** Cart and checkout callers hold the session monitor for the whole operation. */
public final class SessionCart {
    private static final String ATTRIBUTE = "cart";

    private SessionCart() {}

    @SuppressWarnings("unchecked")
    public static Map<Long, Integer> snapshot(HttpSession session) {
        Map<Long, Integer> stored = (Map<Long, Integer>) session.getAttribute(ATTRIBUTE);
        return stored == null ? new LinkedHashMap<>() : new LinkedHashMap<>(stored);
    }

    public static void replace(HttpSession session, Map<Long, Integer> quantities) {
        if (quantities.isEmpty()) {
            clear(session);
        } else {
            session.setAttribute(ATTRIBUTE, new LinkedHashMap<>(quantities));
        }
    }

    public static void clear(HttpSession session) {
        session.removeAttribute(ATTRIBUTE);
    }
}
