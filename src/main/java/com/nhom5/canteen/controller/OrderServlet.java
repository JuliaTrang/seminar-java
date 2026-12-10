package com.nhom5.canteen.controller;

import com.nhom5.canteen.listener.DatabaseContextListener;
import com.nhom5.canteen.service.OrderService;
import com.nhom5.canteen.service.ServiceException;
import com.nhom5.canteen.util.JsonUtil;
import com.nhom5.canteen.util.AuthSessions;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// AuthFilter guards /api/orders/*: it checks Origin and restores the user before these routes run.
@WebServlet("/api/orders/*")
public class OrderServlet extends HttpServlet {
    // IDs stay within JavaScript's safe integer range, as the API contract requires.
    private static final long MAX_ID = (1L << 53) - 1;
    private static final Pattern ID = Pattern.compile("[1-9][0-9]{0,15}");
    private static final Pattern CANCEL_PATH = Pattern.compile("/([^/]+)/cancel");

    private OrderService orders;

    @Override
    public void init() {
        orders = new OrderService(DatabaseContextListener.dataSource(getServletContext()));
    }

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        Long userId = AuthSessions.currentUserId(request);
        if (userId == null) {
            JsonUtil.authRequired(response);
            return;
        }

        String pathInfo = request.getPathInfo();
        Matcher cancel = pathInfo == null ? null : CANCEL_PATH.matcher(pathInfo);
        try {
            if (pathInfo == null || "/".equals(pathInfo)) {
                if (allows(request, response, "POST")) {
                    place(request, userId, response);
                }
            } else if ("/my".equals(pathInfo)) {
                if (allows(request, response, "GET")) {
                    JsonUtil.data(response, HttpServletResponse.SC_OK, orders.findByUser(userId));
                }
            } else if (cancel != null && cancel.matches()) {
                if (allows(request, response, "PUT")) {
                    cancel(cancel.group(1), userId, response);
                }
            } else {
                JsonUtil.error(response, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", "Không tìm thấy API.");
            }
        } catch (ServiceException refused) {
            JsonUtil.error(response, refused.status(), refused.code(), refused.getMessage(), refused.fields());
        } catch (SQLException | RuntimeException e) {
            getServletContext().log("Order request failed for " + request.getRequestURI(), e);
            if (!response.isCommitted()) {
                response.resetBuffer();
                JsonUtil.internalError(response);
            }
        }
    }

    private void place(HttpServletRequest request, long userId, HttpServletResponse response)
            throws IOException, SQLException, ServiceException {
        HttpSession session = request.getSession(false);
        if (session == null) {
            JsonUtil.authRequired(response);
            return;
        }
        JsonUtil.data(response, HttpServletResponse.SC_CREATED, orders.place(userId, session));
    }

    private void cancel(String rawId, long userId, HttpServletResponse response)
            throws IOException, SQLException, ServiceException {
        if (!ID.matcher(rawId).matches() || Long.parseLong(rawId) > MAX_ID) {
            JsonUtil.error(response, HttpServletResponse.SC_BAD_REQUEST, "VALIDATION_ERROR", "Dữ liệu chưa hợp lệ.",
                    Map.of("id", "ID đơn phải là số nguyên dương."));
            return;
        }
        JsonUtil.data(response, HttpServletResponse.SC_OK, orders.cancel(Long.parseLong(rawId), userId));
    }

    private static boolean allows(HttpServletRequest request, HttpServletResponse response, String method)
            throws IOException {
        if (method.equals(request.getMethod())) {
            return true;
        }
        response.setHeader("Allow", method);
        JsonUtil.error(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED",
                "Phương thức HTTP không được hỗ trợ.");
        return false;
    }
}
