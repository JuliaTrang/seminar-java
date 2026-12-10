package com.nhom5.canteen.service;

import com.nhom5.canteen.dao.CartDishDao;
import com.nhom5.canteen.util.SessionCart;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The cart lives in the HTTP session; each call holds the session lock from reading it to saving it. */
public class CartService {
    public record Item(long dishId, String name, int price, int quantity, long subtotal, boolean available) {}
    public record Cart(List<Item> items, long total) {}

    private enum Change { VIEW, ADD, SET, REMOVE }

    private static final int MAX_QUANTITY = 99;

    private final CartDishDao dishes;

    // A null data source means db.properties was missing; a non-empty cart then fails as a server error.
    public CartService(DataSource dataSource) {
        this.dishes = dataSource == null ? null : new CartDishDao(dataSource);
    }

    public Cart view(HttpSession session) throws ServiceException, SQLException {
        return apply(session, Change.VIEW, 0, 0);
    }

    public Cart add(HttpSession session, long dishId, int quantity) throws ServiceException, SQLException {
        return apply(session, Change.ADD, dishId, quantity);
    }

    public Cart setQuantity(HttpSession session, long dishId, int quantity) throws ServiceException, SQLException {
        return apply(session, Change.SET, dishId, quantity);
    }

    public Cart remove(HttpSession session, long dishId) throws ServiceException, SQLException {
        return apply(session, Change.REMOVE, dishId, 0);
    }

    private Cart apply(HttpSession session, Change change, long id, int quantity)
            throws ServiceException, SQLException {
        synchronized (session) {
            Map<Long, Integer> quantities = SessionCart.snapshot(session);
            int previous = quantities.getOrDefault(id, 0);
            switch (change) {
                case ADD -> {
                    int combined = previous + quantity;
                    if (combined > MAX_QUANTITY) {
                        throw new ServiceException(HttpServletResponse.SC_BAD_REQUEST, "CART_QUANTITY_LIMIT",
                                "Mỗi món tối đa 99 phần.");
                    }
                    quantities.put(id, combined);
                }
                case SET -> {
                    if (previous == 0) {
                        throw new ServiceException(HttpServletResponse.SC_NOT_FOUND, "CART_ITEM_NOT_FOUND",
                                "Món chưa có trong giỏ.");
                    }
                    quantities.put(id, quantity);
                }
                case REMOVE -> quantities.remove(id);
                case VIEW -> { /* Read current prices without changing the session. */ }
            }

            Map<Long, CartDishDao.Dish> found = readDishes(quantities.keySet());
            if (change == Change.ADD || change == Change.SET) {
                CartDishDao.Dish dish = found.get(id);
                if (dish == null) {
                    throw new ServiceException(HttpServletResponse.SC_NOT_FOUND, "DISH_NOT_FOUND", "Không tìm thấy món.");
                }
                if (!dish.available() && quantities.get(id) > previous) {
                    throw new ServiceException(HttpServletResponse.SC_CONFLICT, "DISH_UNAVAILABLE", "Món đã hết.");
                }
            }

            boolean removedMissing = quantities.keySet().retainAll(found.keySet());
            List<Item> items = new ArrayList<>(quantities.size());
            long total = 0;
            for (var entry : quantities.entrySet()) {
                CartDishDao.Dish dish = found.get(entry.getKey());
                int count = entry.getValue();
                long subtotal = (long) dish.price() * count;
                items.add(new Item(entry.getKey(), dish.name(), dish.price(), count, subtotal, dish.available()));
                total += subtotal;
            }
            if (removedMissing || change != Change.VIEW) SessionCart.replace(session, quantities);
            return new Cart(items, total);
        }
    }

    private Map<Long, CartDishDao.Dish> readDishes(Set<Long> ids) throws SQLException {
        if (ids.isEmpty()) return Map.of();
        if (dishes == null) throw new SQLException("Database data source is unavailable");
        return dishes.findByIds(ids);
    }
}
