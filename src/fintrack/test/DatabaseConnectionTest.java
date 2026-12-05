package fintrack.test;

import fintrack.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Validates JDBC connectivity to MySQL database 'fintrack_new'.
 * Checks database name and version using try-with-resources.
 */
public class DatabaseConnectionTest {

    public static void main(String[] args) {
        System.out.println("Connecting to FinTrack MySQL...");

        String query = "SELECT DATABASE(), VERSION()";

        try (Connection conn = DatabaseConnection.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(query)) {

            if (rs.next()) {
                String dbName = rs.getString(1);
                String version = rs.getString(2);

                System.out.println("SUCCESS: MySQL connected!");
                System.out.println("Database: " + dbName);
                System.out.println("MySQL Version: " + version);

                if ("fintrack_new".equalsIgnoreCase(dbName)) {
                    System.out.println("Verification: Active database matches 'fintrack_new'.");
                } else {
                    System.err.println("WARNING: Connected to database '" + dbName + "', expected 'fintrack_new'.");
                }
            } else {
                System.err.println("FAILURE: Query executed but no result returned.");
            }

        } catch (SQLException e) {
            System.err.println("FAILURE: Unable to connect to MySQL database 'fintrack_new'.");
            System.err.println("SQL State : " + e.getSQLState());
            System.err.println("Error Code: " + e.getErrorCode());
            System.err.println("Message   : " + e.getMessage());
        } catch (Exception e) {
            System.err.println("UNEXPECTED ERROR: " + e.getMessage());
        }
    }
}

