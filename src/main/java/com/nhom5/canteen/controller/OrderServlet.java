package com.nhom5.canteen.controller;

import com.nhom5.canteen.dao.OrderDao;
import com.nhom5.canteen.listener.DatabaseContextListener;
import com.nhom5.canteen.model.Order;
import com.nhom5.canteen.util.JsonUtil;
import com.nhom5.canteen.util.AuthSessions;
import com.nhom5.canteen.util.SessionCart;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import javax.sql.DataSource;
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
                    JsonUtil.data(response, HttpServletResponse.SC_OK, requireOrders().findByUser(userId));
                }
            } else if (cancel != null && cancel.matches()) {
                if (allows(request, response, "PUT")) {
                    cancel(cancel.group(1), userId, response);
                }
            } else {
                JsonUtil.error(response, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", "Không tìm thấy API.");
            }
        } catch (SQLException | RuntimeException e) {
            getServletContext().log("Order request failed for " + request.getRequestURI(), e);
            if (!response.isCommitted()) {
                response.resetBuffer();
                JsonUtil.internalError(response);
            }
        }
    }

    // The cart lock is held from reading the cart until the transaction ends, as agreed with the Cart API (#9).
    // Two clicks on "Đặt đơn" then make one order; the second finds the cart empty.
    private void place(HttpServletRequest request, long userId, HttpServletResponse response)
            throws IOException, SQLException {
        HttpSession session = request.getSession(false);
        if (session == null) {
            JsonUtil.authRequired(response);
            return;
        }
        Order placed;
        synchronized (session) {
            Map<Long, Integer> cart = SessionCart.snapshot(session);
            if (cart.isEmpty()) {
                JsonUtil.error(response, HttpServletResponse.SC_BAD_REQUEST, "CART_EMPTY", "Giỏ hàng đang trống.");
                return;
            }
            placed = requireOrders().place(userId, cart);
            if (placed == null) {
                // Rolled back: the cart stays as it was so the user can drop the dish and order again.
                JsonUtil.error(response, HttpServletResponse.SC_CONFLICT, "DISH_UNAVAILABLE",
                        "Có món trong giỏ đã hết hoặc không đủ phần.");
                return;
            }
            try {
                SessionCart.clear(session);
            } catch (IllegalStateException loggedOut) {
                // The session ended after the commit, and its cart with it. The order still stands.
            }
        }
        JsonUtil.data(response, HttpServletResponse.SC_CREATED, placed);
    }

    private void cancel(String rawId, long userId, HttpServletResponse response) throws IOException, SQLException {
        if (!ID.matcher(rawId).matches() || Long.parseLong(rawId) > MAX_ID) {
            JsonUtil.error(response, HttpServletResponse.SC_BAD_REQUEST, "VALIDATION_ERROR", "Dữ liệu chưa hợp lệ.",
                    Map.of("id", "ID đơn phải là số nguyên dương."));
            return;
        }
        long orderId = Long.parseLong(rawId);
        OrderDao orders = requireOrders();
        Order cancelled = orders.cancel(orderId, userId);
        if (cancelled != null) {
            JsonUtil.data(response, HttpServletResponse.SC_OK, cancelled);
            return;
        }

        // Same order of checks as the contract: exists, belongs to the user, still PENDING.
        OrderDao.State state = orders.findState(orderId);
        if (state == null) {
            JsonUtil.error(response, HttpServletResponse.SC_NOT_FOUND, "ORDER_NOT_FOUND", "Không tìm thấy đơn.");
        } else if (state.userId() != userId) {
            JsonUtil.error(response, HttpServletResponse.SC_FORBIDDEN, "ORDER_FORBIDDEN",
                    "Bạn không có quyền với đơn này.");
        } else {
            JsonUtil.error(response, HttpServletResponse.SC_CONFLICT, "ORDER_NOT_PENDING",
                    "Chỉ hủy được đơn đang chờ.");
        }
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

    private OrderDao requireOrders() throws SQLException {
        if (getServletContext().getAttribute(DatabaseContextListener.DATA_SOURCE_ATTRIBUTE) instanceof DataSource dataSource) {
            return new OrderDao(dataSource);
        }
        throw new SQLException("Database data source is unavailable");
    }
}
