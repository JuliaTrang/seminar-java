package com.nhom5.canteen.controller;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

@WebServlet(name = "helloServlet", urlPatterns = {"/hello", "/hello/*"}, loadOnStartup = 1)
public class HelloServlet extends HttpServlet {
    @Override
    public void init() {
        getServletContext().log("HelloServlet initialized");
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        String path = request.getPathInfo();
        if (path != null && !"/".equals(path)) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            response.setCharacterEncoding("UTF-8");
            request.getRequestDispatcher("/WEB-INF/errors/not-found.html").forward(request, response);
            return;
        }
        response.setContentType("text/plain;charset=UTF-8");
        response.getWriter().write("Hello Servlet!");
    }

    @Override
    public void destroy() {
        getServletContext().log("HelloServlet destroyed");
    }
}
