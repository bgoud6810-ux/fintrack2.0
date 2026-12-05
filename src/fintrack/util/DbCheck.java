package fintrack.util;

import java.sql.Connection;

/**
 * Tiny credential/connectivity check used by the web launcher before the
 * server starts.
 *
 * <p>Exits {@code 0} when MySQL accepts the configured credentials, {@code 1}
 * otherwise. It prints only a safe category and a redacted technical detail:
 * never the password, never a JDBC userinfo string.</p>
 */
public final class DbCheck {

    private DbCheck() {
    }

    public static void main(String[] args) {
        try (Connection conn = DatabaseConnection.getConnection()) {
            System.out.println("DB_OK");
            System.out.println("  version : " + conn.getMetaData().getDatabaseProductVersion());
            System.out.println("  catalog : " + conn.getCatalog());
            System.out.println("  user    : " + DatabaseConnection.getUsername());
            System.exit(0);
        } catch (Throwable t) {
            String category = DbErrorInfo.classify(t);
            System.out.println("DB_FAIL category=" + category);
            System.out.println("  detail : " + DbErrorInfo.describe(t));
            System.out.println("  hint   : " + hint(category));
            System.exit(1);
        }
    }

    private static String hint(String category) {
        switch (category) {
            case "access_denied":
                return "MySQL rejected the password for this user. Re-enter it carefully.";
            case "credentials_not_configured":
                return "No database password was provided.";
            case "unknown_database":
                return "Database 'fintrack_new' does not exist. Apply database/schema.sql.";
            case "connection_unreachable":
                return "MySQL is not accepting connections on localhost:3306. Is the MySQL80 service running?";
            case "missing_table":
                return "A required table is missing. Apply database/schema.sql.";
            default:
                return "See logs/db-errors.log for the safe technical detail.";
        }
    }
}
