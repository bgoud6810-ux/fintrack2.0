package fintrack.util;

import fintrack.dao.jdbc.ConnectionSupplier;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Manages JDBC connections to the MySQL database 'fintrack_new'.
 * Reads database credentials securely from environment variables:
 * - FINTRACK_DB_USER (default: "root")
 * - FINTRACK_DB_PASSWORD
 * - FINTRACK_DB_URL (optional override)
 */
public class DatabaseConnection {

    private static final String DRIVER_CLASS = "com.mysql.cj.jdbc.Driver";
    private static final String DEFAULT_DB_URL = "jdbc:mysql://localhost:3306/fintrack_new?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";

    private static ConnectionSupplier customConnectionSupplier = null;

    /** Last connection failure, for safe diagnostics. Never contains the password. */
    private static volatile Throwable lastConnectionError = null;

    static {
        try {
            Class.forName(DRIVER_CLASS);
        } catch (ClassNotFoundException e) {
            System.err.println("ERROR: MySQL JDBC Driver (" + DRIVER_CLASS + ") not found in classpath.");
        }
    }

    // Private constructor to prevent instantiation
    private DatabaseConnection() {
    }

    /**
     * Allows setting a custom connection supplier (e.g. for testing or connection pooling).
     */
    public static synchronized void setCustomConnectionSupplier(ConnectionSupplier supplier) {
        customConnectionSupplier = supplier;
    }

    /**
     * Resets the connection supplier to standard DriverManager resolution.
     */
    public static synchronized void resetConnectionSupplier() {
        customConnectionSupplier = null;
    }

    /**
     * Resolves the database URL.
     */
    public static String getUrl() {
        String envUrl = System.getenv("FINTRACK_DB_URL");
        if (envUrl != null && !envUrl.trim().isEmpty()) {
            return envUrl.trim();
        }
        String propUrl = System.getProperty("fintrack.db.url");
        if (propUrl != null && !propUrl.trim().isEmpty()) {
            return propUrl.trim();
        }
        return DEFAULT_DB_URL;
    }

    /**
     * Resolves the database username from the environment or defaults to 'root'.
     */
    public static String getUsername() {
        String envUser = System.getenv("FINTRACK_DB_USER");
        if (envUser != null && !envUser.trim().isEmpty()) {
            return envUser.trim();
        }
        String propUser = System.getProperty("fintrack.db.user");
        if (propUser != null && !propUser.trim().isEmpty()) {
            return propUser.trim();
        }
        return "root";
    }

    /**
     * Resolves the database password securely from the environment.
     * Never printed or exposed in logs.
     *
     * @return the database password from {@code FINTRACK_DB_PASSWORD} or
     *         {@code fintrack.db.password} system property
     * @throws IllegalStateException if no password is configured
     */
    public static String getPassword() {
        String envPass = System.getenv("FINTRACK_DB_PASSWORD");
        if (envPass != null && !envPass.trim().isEmpty()) {
            return envPass;
        }
        String propPass = System.getProperty("fintrack.db.password");
        if (propPass != null && !propPass.trim().isEmpty()) {
            return propPass;
        }
        throw new IllegalStateException(
            "Database password not configured. Set FINTRACK_DB_PASSWORD environment variable " +
            "or -Dfintrack.db.password system property. Never use an empty password.");
    }

    /**
     * Reports whether database credentials are available, without connecting.
     * Used to choose between persistent JDBC mode and the in-memory demo store.
     */
    public static boolean isConfigured() {
        if (customConnectionSupplier != null) {
            return true;
        }
        String envPass = System.getenv("FINTRACK_DB_PASSWORD");
        if (envPass != null && !envPass.trim().isEmpty()) {
            return true;
        }
        String propPass = System.getProperty("fintrack.db.password");
        return propPass != null && !propPass.trim().isEmpty();
    }

    /**
     * Obtains a new JDBC Connection to 'fintrack_new'.
     *
     * @return active java.sql.Connection
     * @throws SQLException if a connection failure occurs
     */
    public static Connection getConnection() throws SQLException {
        if (customConnectionSupplier != null) {
            return customConnectionSupplier.getConnection();
        }

        String user;
        String password;
        String url;
        try {
            user = getUsername();
            password = getPassword();
            url = getUrl();
        } catch (RuntimeException e) {
            lastConnectionError = e;
            throw e;
        }

        try {
            Connection conn = DriverManager.getConnection(url, user, password);
            lastConnectionError = null;
            return conn;
        } catch (SQLException e) {
            lastConnectionError = e;
            // Log clean error message without exposing credentials
            System.err.println("JDBC Connection Failed to '" + url + "' for user: " + user);
            throw e;
        }
    }

    /**
     * Returns the most recent connection failure, or {@code null} when the last
     * attempt succeeded. Used for safe diagnostics only.
     */
    public static Throwable getLastConnectionError() {
        return lastConnectionError;
    }

    /**
     * Non-throwing connection validation check.
     */
    public static boolean isReachable() {
        try (Connection conn = getConnection()) {
            boolean ok = conn != null && !conn.isClosed() && conn.isValid(2);
            if (!ok) {
                lastConnectionError = new SQLException("Connection opened but failed isValid() check.");
            }
            return ok;
        } catch (Throwable t) {
            lastConnectionError = t;
            return false;
        }
    }
}
