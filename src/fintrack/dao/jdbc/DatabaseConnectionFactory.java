package fintrack.dao.jdbc;

import fintrack.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Enterprise JDBC Connection Factory for MySQL 8.0+ Database Connectivity.
 * Delegates to centralized DatabaseConnection utility.
 */
public class DatabaseConnectionFactory {

    private DatabaseConnectionFactory() {
    }

    /**
     * Obtains a live JDBC Connection to the configured MySQL database.
     */
    public static Connection getConnection() throws SQLException {
        return DatabaseConnection.getConnection();
    }

    /**
     * Checks if the MySQL database is available without throwing unhandled exceptions.
     */
    public static boolean isDatabaseReachable() {
        return DatabaseConnection.isReachable();
    }
}
