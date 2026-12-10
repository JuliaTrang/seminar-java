package com.nhom5.canteen.service;

import com.nhom5.canteen.dao.OrderDao;
import com.nhom5.canteen.model.Order;
import com.nhom5.canteen.util.SessionCart;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

public class OrderService {
    private final OrderDao orders;

    // A null data source means db.properties was missing; every call then fails as a server error.
    public OrderService(DataSource dataSource) {
        this.orders = dataSource == null ? null : new OrderDao(dataSource);
    }

    public List<Order> findByUser(long userId) throws SQLException {
        return orders().findByUser(userId);
    }

    // The cart lock is held from reading the cart until the transaction ends, as agreed with the Cart API (#9).
    // Two clicks on "Đặt đơn" then make one order; the second finds the cart empty.
    public Order place(long userId, HttpSession session) throws ServiceException, SQLException {
        synchronized (session) {
            Map<Long, Integer> cart = SessionCart.snapshot(session);
            if (cart.isEmpty()) {
                throw new ServiceException(HttpServletResponse.SC_BAD_REQUEST, "CART_EMPTY", "Giỏ hàng đang trống.");
            }
            Order placed = orders().place(userId, cart);
            if (placed == null) {
                // Rolled back: the cart stays as it was so the user can drop the dish and order again.
                throw new ServiceException(HttpServletResponse.SC_CONFLICT, "DISH_UNAVAILABLE",
                        "Có món trong giỏ đã hết hoặc không đủ phần.");
            }
            try {
                SessionCart.clear(session);
            } catch (IllegalStateException loggedOut) {
                // The session ended after the commit, and its cart with it. The order still stands.
            }
            return placed;
        }
    }

    public Order cancel(long orderId, long userId) throws ServiceException, SQLException {
        OrderDao orders = orders();
        Order cancelled = orders.cancel(orderId, userId);
        if (cancelled != null) {
            return cancelled;
        }

        // Same order of checks as the contract: exists, belongs to the user, still PENDING.
        OrderDao.State state = orders.findState(orderId);
        if (state == null) {
            throw new ServiceException(HttpServletResponse.SC_NOT_FOUND, "ORDER_NOT_FOUND", "Không tìm thấy đơn.");
        } else if (state.userId() != userId) {
            throw new ServiceException(HttpServletResponse.SC_FORBIDDEN, "ORDER_FORBIDDEN",
                    "Bạn không có quyền với đơn này.");
        } else {
            throw new ServiceException(HttpServletResponse.SC_CONFLICT, "ORDER_NOT_PENDING",
                    "Chỉ hủy được đơn đang chờ.");
        }
    }

    private OrderDao orders() throws SQLException {
        if (orders == null) {
            throw new SQLException("Database data source is unavailable");
        }
        return orders;
    }
}
