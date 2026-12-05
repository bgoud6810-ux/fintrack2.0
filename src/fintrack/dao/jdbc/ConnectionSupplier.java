package fintrack.dao.jdbc;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Functional interface for supplying JDBC connections.
 * Enables dependency injection for testing and connection pooling.
 */
@FunctionalInterface
public interface ConnectionSupplier {
    Connection getConnection() throws SQLException;
}

