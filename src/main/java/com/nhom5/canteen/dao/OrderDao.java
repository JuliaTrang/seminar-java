package com.nhom5.canteen.dao;

import com.nhom5.canteen.model.Order;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class OrderDao {
    private static final String ORDER_COLUMNS = """
            SELECT o.id, o.status, o.created_at, i.dish_id, i.dish_name, i.unit_price, i.quantity
            FROM orders o LEFT JOIN order_items i ON i.order_id = o.id
            """;

    private final DataSource dataSource;

    public OrderDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    // Who owns an order and its status, used to explain why a cancel did not happen.
    public record State(long userId, String status) {}

    // Newest first, then by id when two orders share the same createdAt.
    public List<Order> findByUser(long userId) throws SQLException {
        String sql = ORDER_COLUMNS + "WHERE o.user_id = ? ORDER BY o.created_at DESC, o.id DESC, i.dish_id";
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userId);
            try (var rows = statement.executeQuery()) {
                return readOrders(rows);
            }
        }
    }

    // One transaction: take each dish off the stock at its current price, then write the order and its lines.
    // Returns null when a dish is missing or has too few portions; everything is rolled back then.
    public Order place(long userId, Map<Long, Integer> cart) throws SQLException {
        String takeStock = "UPDATE dishes SET stock = stock - ? WHERE id = ? AND stock >= ? RETURNING name, price";
        String insertOrder = "INSERT INTO orders (user_id) VALUES (?) RETURNING id";
        String insertItem = """
                INSERT INTO order_items (order_id, dish_id, dish_name, quantity, unit_price)
                VALUES (?, ?, ?, ?, ?)
                """;
        try (var connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                // Rows are locked in id order, so two orders sharing dishes never wait on each other in a cycle.
                Map<Long, Integer> byId = new TreeMap<>(cart);
                List<Order.Item> lines = new ArrayList<>(byId.size());
                try (var statement = connection.prepareStatement(takeStock)) {
                    for (var entry : byId.entrySet()) {
                        statement.setInt(1, entry.getValue());
                        statement.setLong(2, entry.getKey());
                        statement.setInt(3, entry.getValue());
                        try (var rows = statement.executeQuery()) {
                            if (!rows.next()) {
                                connection.rollback();
                                return null;
                            }
                            int price = rows.getInt("price");
                            lines.add(new Order.Item(entry.getKey(), rows.getString("name"), price, entry.getValue(),
                                    price * entry.getValue()));
                        }
                    }
                }

                long orderId;
                try (var statement = connection.prepareStatement(insertOrder)) {
                    statement.setLong(1, userId);
                    try (var rows = statement.executeQuery()) {
                        rows.next();
                        orderId = rows.getLong("id");
                    }
                }
                try (var statement = connection.prepareStatement(insertItem)) {
                    for (Order.Item line : lines) {
                        statement.setLong(1, orderId);
                        statement.setLong(2, line.dishId());
                        statement.setString(3, line.name());
                        statement.setInt(4, line.quantity());
                        statement.setInt(5, line.price());
                        statement.addBatch();
                    }
                    statement.executeBatch();
                }

                Order order = findById(connection, orderId);
                connection.commit();
                return order;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    // Owner and status are checked in the UPDATE itself, so only one of two concurrent cancels succeeds.
    // The portions go back on stock in the same transaction. Returns null when nothing was cancelled;
    // findState then tells the caller why.
    public Order cancel(long orderId, long userId) throws SQLException {
        String sql = """
                UPDATE orders SET status = 'CANCELLED', cancelled_at = now()
                WHERE id = ? AND user_id = ? AND status = 'PENDING'
                """;
        // Dish rows are locked in id order first, the same order place() uses, so the two cannot deadlock.
        String lockDishes = """
                SELECT d.id FROM dishes d JOIN order_items i ON i.dish_id = d.id
                WHERE i.order_id = ? ORDER BY d.id FOR UPDATE OF d
                """;
        String restock = """
                UPDATE dishes d SET stock = d.stock + i.quantity
                FROM order_items i WHERE i.order_id = ? AND d.id = i.dish_id
                """;
        try (var connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (var statement = connection.prepareStatement(sql)) {
                    statement.setLong(1, orderId);
                    statement.setLong(2, userId);
                    if (statement.executeUpdate() == 0) {
                        connection.rollback();
                        return null;
                    }
                }
                for (String step : List.of(lockDishes, restock)) {
                    try (var statement = connection.prepareStatement(step)) {
                        statement.setLong(1, orderId);
                        statement.execute();
                    }
                }
                Order order = findById(connection, orderId);
                connection.commit();
                return order;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public State findState(long orderId) throws SQLException {
        String sql = "SELECT user_id, status FROM orders WHERE id = ?";
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, orderId);
            try (var rows = statement.executeQuery()) {
                return rows.next() ? new State(rows.getLong("user_id"), rows.getString("status")) : null;
            }
        }
    }

    private static Order findById(Connection connection, long orderId) throws SQLException {
        String sql = ORDER_COLUMNS + "WHERE o.id = ? ORDER BY i.dish_id";
        try (var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, orderId);
            try (var rows = statement.executeQuery()) {
                List<Order> orders = readOrders(rows);
                return orders.isEmpty() ? null : orders.get(0);
            }
        }
    }

    // Rows arrive one per order line, already sorted; this folds them back into orders.
    private static List<Order> readOrders(ResultSet rows) throws SQLException {
        Map<Long, Order> orders = new LinkedHashMap<>();
        while (rows.next()) {
            long id = rows.getLong("id");
            Order order = orders.get(id);
            if (order == null) {
                String createdAt = rows.getObject("created_at", OffsetDateTime.class).toInstant()
                        .truncatedTo(ChronoUnit.SECONDS).toString();
                order = new Order(id, rows.getString("status"), createdAt, 0, new ArrayList<>());
                orders.put(id, order);
            }
            long dishId = rows.getLong("dish_id");
            if (!rows.wasNull()) {
                int price = rows.getInt("unit_price");
                int quantity = rows.getInt("quantity");
                order.items().add(new Order.Item(dishId, rows.getString("dish_name"), price, quantity, price * quantity));
            }
        }

        List<Order> result = new ArrayList<>(orders.size());
        for (Order order : orders.values()) {
            int total = order.items().stream().mapToInt(Order.Item::subtotal).sum();
            result.add(new Order(order.id(), order.status(), order.createdAt(), total, List.copyOf(order.items())));
        }
        return result;
    }
}
