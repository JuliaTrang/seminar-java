package com.nhom5.canteen.dao;

import javax.sql.DataSource;
import java.sql.ResultSet;
import java.sql.SQLException;

public class UserDao {
    private final DataSource dataSource;

    public UserDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public record User(long id, String name, String email) {}

    public record Credentials(User user, String passwordHash) {}

    public User create(String name, String email, String passwordHash, String previousTokenHash) throws SQLException {
        // Revoke the browser's previous token only if the new account was created.
        String sql = """
                WITH created AS (
                    INSERT INTO users (full_name, email, password_hash) VALUES (?, ?, ?)
                    ON CONFLICT (email) DO NOTHING
                    RETURNING id, full_name, email
                ), revoked AS (
                    UPDATE users SET remember_token_hash = NULL, remember_expires_at = NULL
                    WHERE remember_token_hash = ? AND EXISTS (SELECT 1 FROM created)
                )
                SELECT id, full_name, email FROM created
                """;
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(sql)) {
            statement.setString(1, name);
            statement.setString(2, email);
            statement.setString(3, passwordHash);
            statement.setString(4, previousTokenHash);
            try (var rows = statement.executeQuery()) {
                return rows.next() ? readUser(rows) : null;
            }
        }
    }

    public Credentials findCredentials(String email) throws SQLException {
        String sql = "SELECT id, full_name, email, password_hash FROM users WHERE email = ?";
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(sql)) {
            statement.setString(1, email);
            try (var rows = statement.executeQuery()) {
                return rows.next() ? new Credentials(readUser(rows), rows.getString("password_hash")) : null;
            }
        }
    }

    public User findById(long id) throws SQLException {
        String sql = "SELECT id, full_name, email FROM users WHERE id = ?";
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (var rows = statement.executeQuery()) {
                return rows.next() ? readUser(rows) : null;
            }
        }
    }

    public Long findRememberedUserId(String tokenHash) throws SQLException {
        String sql = """
                SELECT id FROM users
                WHERE remember_token_hash = ? AND remember_expires_at > CURRENT_TIMESTAMP
                """;
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(sql)) {
            statement.setString(1, tokenHash);
            try (var rows = statement.executeQuery()) {
                return rows.next() ? rows.getLong("id") : null;
            }
        }
    }

    public void replaceRememberToken(long userId, String tokenHash, int maxAge, String previousHash)
            throws SQLException {
        // Replacing the browser's token can affect two accounts. Apply both changes in one statement.
        String sql = """
                UPDATE users
                SET remember_token_hash = CASE WHEN id = ? THEN ? ELSE NULL END,
                    remember_expires_at = CASE WHEN id = ? THEN CURRENT_TIMESTAMP + ? * INTERVAL '1 second' ELSE NULL END
                WHERE id = ? OR remember_token_hash = ?
                """;
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userId);
            statement.setString(2, tokenHash);
            statement.setLong(3, userId);
            statement.setInt(4, maxAge);
            statement.setLong(5, userId);
            statement.setString(6, previousHash);
            statement.executeUpdate();
        }
    }

    public void revokeRememberToken(String tokenHash) throws SQLException {
        if (tokenHash == null) {
            return;
        }
        String sql = """
                UPDATE users SET remember_token_hash = NULL, remember_expires_at = NULL
                WHERE remember_token_hash = ?
                """;
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(sql)) {
            statement.setString(1, tokenHash);
            statement.executeUpdate();
        }
    }

    private User readUser(ResultSet row) throws SQLException {
        return new User(row.getLong("id"), row.getString("full_name"), row.getString("email"));
    }
}
