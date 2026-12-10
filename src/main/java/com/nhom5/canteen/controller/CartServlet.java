package com.nhom5.canteen.controller;

import com.nhom5.canteen.controller.CartRequest.Problem;
import com.nhom5.canteen.listener.DatabaseContextListener;
import com.nhom5.canteen.service.CartService;
import com.nhom5.canteen.service.ServiceException;
import com.nhom5.canteen.util.AuthSessions;
import com.nhom5.canteen.util.JsonUtil;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;
import java.sql.SQLException;

@WebServlet("/api/cart/*")
public class CartServlet extends HttpServlet {
    private CartService carts;

    @Override
    public void init() {
        carts = new CartService(DatabaseContextListener.dataSource(getServletContext()));
    }

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            CartRequest command = CartRequest.parse(request);
            HttpSession session = request.getSession(false);
            if (session == null) {
                JsonUtil.authRequired(response);
                return;
            }
            CartService.Cart cart = switch (command.action()) {
                case VIEW -> carts.view(session);
                case ADD -> carts.add(session, command.dishId(), command.quantity());
                case SET -> carts.setQuantity(session, command.dishId(), command.quantity());
                case REMOVE -> carts.remove(session, command.dishId());
            };
            JsonUtil.data(response, HttpServletResponse.SC_OK, cart);
        } catch (Problem invalid) {
            if (invalid.allow != null) response.setHeader("Allow", invalid.allow);
            JsonUtil.error(response, invalid.status, invalid.code, invalid.getMessage(), invalid.fields);
        } catch (ServiceException refused) {
            JsonUtil.error(response, refused.status(), refused.code(), refused.getMessage(), refused.fields());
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

    private void reportFailure(HttpServletResponse response, Exception failure) throws IOException {
        getServletContext().log("Could not load the session cart", failure);
        JsonUtil.internalError(response);
    }
}
