package com.nhom5.canteen.dao;

import com.nhom5.canteen.model.Dish;
import com.nhom5.canteen.model.DishSummary;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class DishDao {
    private final DataSource dataSource;

    public DishDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    // A null category or nameQuery means no filter.
    public List<DishSummary> findAll(String category, String nameQuery) throws SQLException {
        StringBuilder sql = new StringBuilder("SELECT id, name, category, price, image_url, stock FROM dishes");
        List<String> params = new ArrayList<>();
        if (category != null) {
            sql.append(params.isEmpty() ? " WHERE" : " AND").append(" category = ?");
            params.add(category);
        }
        if (nameQuery != null) {
            // ILIKE ignores case but keeps Vietnamese diacritics, as the contract asks.
            sql.append(params.isEmpty() ? " WHERE" : " AND").append(" name ILIKE ? ESCAPE '\\'");
            params.add("%" + escapeLike(nameQuery) + "%");
        }
        sql.append(" ORDER BY id");

        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                statement.setString(i + 1, params.get(i));
            }
            try (var rows = statement.executeQuery()) {
                List<DishSummary> dishes = new ArrayList<>();
                while (rows.next()) {
                    dishes.add(new DishSummary(rows.getLong("id"), rows.getString("name"), rows.getString("category"),
                            rows.getInt("price"), rows.getString("image_url"), rows.getInt("stock") > 0));
                }
                return dishes;
            }
        }
    }

    public Dish findById(long id) throws SQLException {
        String sql = "SELECT id, name, category, description, price, image_url, stock FROM dishes WHERE id = ?";
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) {
                    return null;
                }
                return new Dish(rows.getLong("id"), rows.getString("name"), rows.getString("category"),
                        rows.getString("description"), rows.getInt("price"), rows.getString("image_url"),
                        rows.getInt("stock") > 0);
            }
        }
    }

    // A search for "50%" must match the literal character, not a wildcard.
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
