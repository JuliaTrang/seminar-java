package com.nhom5.canteen.listener;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.InputStream;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

public class DatabaseContextListener implements ServletContextListener {
    public static final String DATA_SOURCE_ATTRIBUTE = DataSource.class.getName();

    // Null when the pool did not start because db.properties is missing.
    public static DataSource dataSource(ServletContext context) {
        return context.getAttribute(DATA_SOURCE_ATTRIBUTE) instanceof DataSource dataSource ? dataSource : null;
    }

    @Override
    public void contextInitialized(ServletContextEvent event) {
        ServletContext context = event.getServletContext();
        String configPath = context.getInitParameter("dbConfigPath");
        Properties properties = new Properties();

        try (InputStream config = context.getResourceAsStream(configPath)) {
            if (config == null) {
                context.log("Database configuration missing at " + configPath + ". Skipping HikariCP startup.");
                return;
            }
            properties.load(config);
        } catch (IOException e) {
            throw new IllegalStateException("Could not read database configuration at " + configPath, e);
        }

        HikariDataSource dataSource = new HikariDataSource(new HikariConfig(properties));
        context.setAttribute(DATA_SOURCE_ATTRIBUTE, dataSource);
        context.log("HikariCP connection pool started");
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        ServletContext context = event.getServletContext();
        if (context.getAttribute(DATA_SOURCE_ATTRIBUTE) instanceof HikariDataSource dataSource) {
            context.removeAttribute(DATA_SOURCE_ATTRIBUTE);
            try {
                dataSource.close();
                context.log("HikariCP connection pool closed");
            } finally {
                deregisterApplicationDrivers(context);
            }
        }
    }

    private void deregisterApplicationDrivers(ServletContext context) {
        // DriverManager outlives this web application's class loader.
        ClassLoader applicationClassLoader = getClass().getClassLoader();
        var applicationDrivers = DriverManager.drivers()
                .filter(driver -> driver.getClass().getClassLoader() == applicationClassLoader)
                .toList();
        for (var driver : applicationDrivers) {
            try {
                DriverManager.deregisterDriver(driver);
            } catch (SQLException e) {
                context.log("Could not deregister JDBC driver " + driver.getClass().getName(), e);
            }
        }
    }
}
