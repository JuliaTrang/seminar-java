package com.nhom5.canteen.service;

import com.nhom5.canteen.dao.UserDao;
import com.nhom5.canteen.util.AuthSessions;
import jakarta.servlet.http.HttpServletResponse;
import org.mindrot.jbcrypt.BCrypt;

import javax.sql.DataSource;
import java.sql.SQLException;

/** Accounts and remember-me tokens. The servlet keeps the session and cookies. */
public class AuthService {
    private static final String DUMMY_HASH = BCrypt.hashpw("unmatched-password", BCrypt.gensalt());

    private final UserDao users;

    // A null data source means db.properties was missing; every call then fails as a server error.
    public AuthService(DataSource dataSource) {
        this.users = dataSource == null ? null : new UserDao(dataSource);
    }

    // previousTokenHash is the remember-me token of the browser, revoked in the same statement.
    public UserDao.User register(String name, String email, String password, String previousTokenHash)
            throws ServiceException, SQLException {
        UserDao.User user = users().create(name, email, BCrypt.hashpw(password, BCrypt.gensalt()), previousTokenHash);
        if (user == null) {
            throw new ServiceException(HttpServletResponse.SC_CONFLICT, "EMAIL_ALREADY_EXISTS", "Email đã được sử dụng.");
        }
        return user;
    }

    public UserDao.User login(String email, String password) throws ServiceException, SQLException {
        UserDao.Credentials credentials = users().findCredentials(email);
        // An unknown email still runs BCrypt, so the response time does not reveal which emails exist.
        String passwordHash = credentials == null ? DUMMY_HASH : credentials.passwordHash();
        if (!BCrypt.checkpw(password, passwordHash) || credentials == null) {
            throw new ServiceException(HttpServletResponse.SC_UNAUTHORIZED, "INVALID_CREDENTIALS",
                    "Email hoặc mật khẩu không đúng.");
        }
        return credentials.user();
    }

    /** Stores a new remember-me token for the user, replacing the browser's previous one, and returns it. */
    public String remember(long userId, String previousTokenHash) throws SQLException {
        String token = AuthSessions.newRememberToken();
        users().replaceRememberToken(userId, AuthSessions.hashToken(token), AuthSessions.REMEMBER_MAX_AGE,
                previousTokenHash);
        return token;
    }

    public void forget(String tokenHash) throws SQLException {
        if (tokenHash != null) {
            users().revokeRememberToken(tokenHash);
        }
    }

    public UserDao.User findUser(Long userId) throws SQLException {
        return userId == null ? null : users().findById(userId);
    }

    private UserDao users() throws SQLException {
        if (users == null) {
            throw new SQLException("Database data source is unavailable");
        }
        return users;
    }
}
