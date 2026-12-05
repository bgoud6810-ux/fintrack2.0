package fintrack.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;

/**
 * Safe classification and logging for database failures.
 *
 * <p>Two hard rules:</p>
 * <ul>
 *   <li>Nothing written here may contain a password, a JDBC userinfo string or
 *       a raw connection string with credentials.</li>
 *   <li>The classification is safe to show to a browser (it is a category such
 *       as {@code access_denied}, never SQL text).</li>
 * </ul>
 *
 * <p>Details go to {@code logs/db-errors.log} and stderr only; the HTTP
 * response keeps its generic message.</p>
 */
public final class DbErrorInfo {

    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Path LOG_PATH = Paths.get("logs", "db-errors.log");
    private static final Object LOCK = new Object();

    /** Matches password=..., pwd=..., passwd=... in URLs or error text. */
    private static final Pattern PASSWORD_ASSIGNMENT =
            Pattern.compile("(?i)(password|pwd|passwd)\\s*=\\s*[^&;\\s\"']+");

    /** Matches the user:password@ portion of a JDBC URL. */
    private static final Pattern URL_USERINFO =
            Pattern.compile("(?i)(//[^/@\\s]+):([^/@\\s]+)@");

    /** Matches MySQL's 'user'@'host' fragment. */
    private static final Pattern MYSQL_PRINCIPAL =
            Pattern.compile("'[^']*'@'[^']*'");

    private DbErrorInfo() {
    }

    /**
     * Returns a stable, non-sensitive category for a database failure.
     * Suitable for an API response.
     */
    public static String classify(Throwable error) {
        Throwable sq = unwrapSql(error);
        if (sq == null) {
            if (error instanceof IllegalStateException) {
                return "credentials_not_configured";
            }
            return "unexpected_error";
        }

        SQLException se = (SQLException) sq;
        int code = se.getErrorCode();
        String state = se.getSQLState();
        String message = se.getMessage() == null ? "" : se.getMessage().toLowerCase();

        if (code == 1045 || "28000".equals(state) || message.contains("access denied for user")) {
            return "access_denied";
        }
        if (code == 1044) {
            return "access_denied_database";
        }
        if (code == 1049 || "3D000".equals(state) || message.contains("unknown database")) {
            return "unknown_database";
        }
        if (code == 1146 || message.contains("doesn't exist") || message.contains("does not exist")) {
            return "missing_table";
        }
        if (code == 1054 || message.contains("unknown column")) {
            return "missing_column";
        }
        if (code == 1064 || message.contains("syntax error")) {
            return "sql_syntax_error";
        }
        if (message.contains("communications link failure")
                || message.contains("connection refused")
                || "08S01".equals(state) || "08001".equals(state) || "08004".equals(state)) {
            return "connection_unreachable";
        }
        if (message.contains("timeout") || message.contains("timed out")) {
            return "timeout";
        }
        return "sql_error";
    }

    /**
     * Builds a one-line technical description for the server log. It includes
     * the SQLState and vendor code, which is what identifies the exact failure,
     * but never the password or connection credentials.
     */
    public static String describe(Throwable error) {
        Throwable sq = unwrapSql(error);
        if (sq instanceof SQLException se) {
            StringBuilder sb = new StringBuilder();
            sb.append(se.getClass().getSimpleName());
            sb.append(" [SQLState=").append(se.getSQLState() == null ? "n/a" : se.getSQLState());
            sb.append(", vendorCode=").append(se.getErrorCode()).append("] ");
            sb.append(redact(se.getMessage()));
            Throwable cause = se.getCause();
            if (cause != null && cause != se && cause.getMessage() != null) {
                sb.append(" <- ").append(cause.getClass().getSimpleName())
                        .append(": ").append(redact(cause.getMessage()));
            }
            return sb.toString();
        }
        if (error == null) {
            return "no error";
        }
        return error.getClass().getSimpleName() + ": " + redact(error.getMessage());
    }

    /**
     * Logs a database failure safely. Never throws: diagnostics must not break
     * the request that is already failing.
     *
     * @param context short description such as "registration duplicate pre-check"
     * @param error   the caught failure
     */
    public static void log(String context, Throwable error) {
        String line = "[" + LocalDateTime.now().format(TIMESTAMP) + "] "
                + "context=" + context
                + " category=" + classify(error)
                + " detail=" + describe(error);
        System.err.println("FinTrack DB error: " + line);
        synchronized (LOCK) {
            try {
                Path parent = LOG_PATH.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.writeString(LOG_PATH, line + System.lineSeparator(),
                        StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException ignored) {
                // File logging is best-effort; stderr already has the record.
            }
        }
    }

    /** Removes credentials and principals from arbitrary text. */
    public static String redact(String text) {
        if (text == null || text.isEmpty()) {
            return "n/a";
        }
        String cleaned = text;
        try {
            String secret = DatabaseConnection.isConfigured()
                    ? DatabaseConnection.getPassword() : null;
            if (secret != null && !secret.isEmpty()) {
                cleaned = cleaned.replace(secret, "***");
            }
        } catch (RuntimeException ignored) {
            // Password not resolvable in this context; pattern redaction still applies.
        }
        cleaned = URL_USERINFO.matcher(cleaned).replaceAll("//***:***@");
        cleaned = PASSWORD_ASSIGNMENT.matcher(cleaned).replaceAll("$1=***");
        cleaned = MYSQL_PRINCIPAL.matcher(cleaned).replaceAll("'***'@'***'");
        return cleaned;
    }

    private static Throwable unwrapSql(Throwable error) {
        Throwable current = error;
        int guard = 0;
        while (current != null && guard++ < 10) {
            if (current instanceof SQLException) {
                return current;
            }
            current = current.getCause();
        }
        return null;
    }
}
