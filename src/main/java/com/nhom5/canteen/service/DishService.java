package com.nhom5.canteen.service;

import com.nhom5.canteen.dao.DishDao;
import com.nhom5.canteen.model.Dish;
import com.nhom5.canteen.model.DishSummary;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.List;

public class DishService {
    private final DishDao dishes;

    // A null data source means db.properties was missing; every call then fails as a server error.
    public DishService(DataSource dataSource) {
        this.dishes = dataSource == null ? null : new DishDao(dataSource);
    }

    // A null category or query means no filter.
    public List<DishSummary> list(String category, String query) throws SQLException {
        return dishes().findAll(category, query);
    }

    public Dish detail(long id) throws ServiceException, SQLException {
        Dish dish = dishes().findById(id);
        if (dish == null) {
            throw new ServiceException(HttpServletResponse.SC_NOT_FOUND, "DISH_NOT_FOUND", "Không tìm thấy món.");
        }
        return dish;
    }

    private DishDao dishes() throws SQLException {
        if (dishes == null) {
            throw new SQLException("Database data source is unavailable");
        }
        return dishes;
    }
}
