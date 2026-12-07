package com.nhom5.canteen.controller;

import com.nhom5.canteen.controller.CartRequest.Problem;
import com.nhom5.canteen.dao.CartDishDao;
import com.nhom5.canteen.listener.DatabaseContextListener;
import com.nhom5.canteen.util.AuthSessions;
import com.nhom5.canteen.util.JsonUtil;
import com.nhom5.canteen.util.SessionCart;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@WebServlet("/api/cart/*")
public class CartServlet extends HttpServlet {
    private record Item(long dishId, String name, int price, int quantity, long subtotal, boolean available) {}
    private record Cart(List<Item> items, long total) {}

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            CartRequest command = CartRequest.parse(request);
            HttpSession session = request.getSession(false);
            if (session == null) {
                JsonUtil.authRequired(response);
                return;
            }
            Cart cart;
            synchronized (session) {
                cart = apply(command, session);
            }
            JsonUtil.data(response, HttpServletResponse.SC_OK, cart);
        } catch (Problem invalid) {
            if (invalid.allow != null) response.setHeader("Allow", invalid.allow);
            JsonUtil.error(response, invalid.status, invalid.code, invalid.getMessage(), invalid.fields);
        } catch (IllegalStateException expired) {
            if (AuthSessions.currentUserId(request) == null) {
                JsonUtil.authRequired(response);
            } else {
                reportFailure(response, expired);
            }
        } catch (SQLException failure) {
            reportFailure(response, failure);
        }
    }

    private Cart apply(CartRequest command, HttpSession session) throws Problem, SQLException {
        Map<Long, Integer> quantities = SessionCart.snapshot(session);
        long id = command.dishId();
        int previous = quantities.getOrDefault(id, 0);
        switch (command.action()) {
            case ADD -> {
                int combined = previous + command.quantity();
                if (combined > 99) throw new Problem(400, "CART_QUANTITY_LIMIT", "Mỗi món tối đa 99 phần.");
                quantities.put(id, combined);
            }
            case SET -> {
                if (previous == 0) throw new Problem(404, "CART_ITEM_NOT_FOUND", "Món chưa có trong giỏ.");
                quantities.put(id, command.quantity());
            }
            case REMOVE -> quantities.remove(id);
            case VIEW -> { /* Read current prices without changing the session. */ }
        }

        Map<Long, CartDishDao.Dish> dishes = readDishes(quantities.keySet());
        if (command.action() == CartRequest.Action.ADD || command.action() == CartRequest.Action.SET) {
            CartDishDao.Dish dish = dishes.get(id);
            if (dish == null) throw new Problem(404, "DISH_NOT_FOUND", "Không tìm thấy món.");
            if (!dish.available() && quantities.get(id) > previous) {
                throw new Problem(409, "DISH_UNAVAILABLE", "Món đã hết.");
            }
        }

        boolean removedMissing = quantities.keySet().retainAll(dishes.keySet());
        List<Item> items = new ArrayList<>(quantities.size());
        long total = 0;
        for (var entry : quantities.entrySet()) {
            CartDishDao.Dish dish = dishes.get(entry.getKey());
            int quantity = entry.getValue();
            long subtotal = (long) dish.price() * quantity;
            items.add(new Item(entry.getKey(), dish.name(), dish.price(), quantity, subtotal, dish.available()));
            total += subtotal;
        }
        if (removedMissing || command.action() != CartRequest.Action.VIEW) SessionCart.replace(session, quantities);
        return new Cart(items, total);
    }

    private Map<Long, CartDishDao.Dish> readDishes(Set<Long> ids) throws SQLException {
        if (ids.isEmpty()) return Map.of();
        Object pool = getServletContext().getAttribute(DatabaseContextListener.DATA_SOURCE_ATTRIBUTE);
        if (!(pool instanceof DataSource source)) throw new SQLException("Database data source is unavailable");
        return new CartDishDao(source).findByIds(ids);
    }

    private void reportFailure(HttpServletResponse response, Exception failure) throws IOException {
        getServletContext().log("Could not load the session cart", failure);
        JsonUtil.internalError(response);
    }
}
