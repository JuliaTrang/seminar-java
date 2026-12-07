package com.nhom5.canteen.controller;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Objects;

public class CanteenInfoServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setContentType("text/plain;charset=UTF-8");
        String canteenName = getServletContext().getInitParameter("canteenName");
        response.getWriter().write(Objects.requireNonNullElse(canteenName, "Canteen Order"));
    }
}
