package com.nhom5.canteen.dao;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

public final class CartDishDao {
    public record Dish(String name, int price, boolean available) {}

    private final DataSource dataSource;

    public CartDishDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public Map<Long, Dish> findByIds(Collection<Long> ids) throws SQLException {
        String sql = "SELECT id, name, price, stock FROM dishes WHERE id = ANY (?)";
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(sql)) {
            statement.setObject(1, ids.toArray(Long[]::new));
            try (var rows = statement.executeQuery()) {
                Map<Long, Dish> dishes = new HashMap<>();
                while (rows.next()) {
                    dishes.put(rows.getLong("id"), new Dish(rows.getString("name"),
                            rows.getInt("price"), rows.getInt("stock") > 0));
                }
                return dishes;
            }
        }
    }
}
