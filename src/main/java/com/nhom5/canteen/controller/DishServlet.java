package com.nhom5.canteen.controller;

import com.nhom5.canteen.dao.DishDao;
import com.nhom5.canteen.listener.DatabaseContextListener;
import com.nhom5.canteen.model.Dish;
import com.nhom5.canteen.util.JsonUtil;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

// The menu is public, so these routes stay out of the AuthFilter mapping.
@WebServlet({"/api/dishes", "/api/dishes/*"})
public class DishServlet extends HttpServlet {
    private static final Set<String> CATEGORIES = Set.of("mon-chinh", "mon-nhe", "do-uong");
    private static final int MAX_QUERY_LENGTH = 100;
    // IDs stay within JavaScript's safe integer range, as the API contract requires.
    private static final long MAX_ID = (1L << 53) - 1;
    private static final Pattern ID = Pattern.compile("[1-9][0-9]{0,15}");

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            JsonUtil.error(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED",
                    "Phương thức HTTP không được hỗ trợ.");
            return;
        }

        String pathInfo = request.getPathInfo();
        try {
            if (pathInfo == null || "/".equals(pathInfo)) {
                list(request, response);
            } else if (pathInfo.indexOf('/', 1) < 0) {
                detail(pathInfo.substring(1), response);
            } else {
                JsonUtil.error(response, HttpServletResponse.SC_NOT_FOUND, "NOT_FOUND", "Không tìm thấy API.");
            }
        } catch (SQLException | RuntimeException e) {
            getServletContext().log("Dish request failed for " + request.getRequestURI(), e);
            if (!response.isCommitted()) {
                response.resetBuffer();
                JsonUtil.internalError(response);
            }
        }
    }

    private void list(HttpServletRequest request, HttpServletResponse response) throws IOException, SQLException {
        Map<String, String> errors = new LinkedHashMap<>();

        String category = blankToNull(request.getParameter("category"));
        if (category != null && !CATEGORIES.contains(category)) {
            errors.put("category", "Danh mục không hợp lệ.");
        }

        String query = blankToNull(request.getParameter("q"));
        if (query != null) {
            query = Normalizer.normalize(query, Normalizer.Form.NFC);
            if (query.codePointCount(0, query.length()) > MAX_QUERY_LENGTH || query.indexOf('\0') >= 0) {
                errors.put("q", "Từ khóa tối đa 100 ký tự.");
            }
        }

        if (!errors.isEmpty()) {
            validationError(response, errors);
            return;
        }
        JsonUtil.data(response, HttpServletResponse.SC_OK, requireDishes().findAll(category, query));
    }

    private void detail(String rawId, HttpServletResponse response) throws IOException, SQLException {
        if (!ID.matcher(rawId).matches() || Long.parseLong(rawId) > MAX_ID) {
            validationError(response, Map.of("id", "ID món phải là số nguyên dương."));
            return;
        }
        Dish dish = requireDishes().findById(Long.parseLong(rawId));
        if (dish == null) {
            JsonUtil.error(response, HttpServletResponse.SC_NOT_FOUND, "DISH_NOT_FOUND", "Không tìm thấy món.");
            return;
        }
        JsonUtil.data(response, HttpServletResponse.SC_OK, dish);
    }

    private DishDao requireDishes() throws SQLException {
        if (getServletContext().getAttribute(DatabaseContextListener.DATA_SOURCE_ATTRIBUTE) instanceof DataSource dataSource) {
            return new DishDao(dataSource);
        }
        throw new SQLException("Database data source is unavailable");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static void validationError(HttpServletResponse response, Map<String, String> fields) throws IOException {
        JsonUtil.error(response, HttpServletResponse.SC_BAD_REQUEST, "VALIDATION_ERROR", "Dữ liệu chưa hợp lệ.", fields);
    }
}
