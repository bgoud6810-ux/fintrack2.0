package fintrack.test;

import com.sun.net.httpserver.HttpServer;
import fintrack.util.DatabaseConnection;
import fintrack.util.DbErrorInfo;
import fintrack.web.WebServer;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.util.Locale;

/**
 * Live end-to-end verification of the WEB registration flow against the real
 * {@code fintrack_new} database.
 *
 * <p>Starts the real {@link WebServer} on an ephemeral port and drives it over
 * real HTTP exactly like the browser does:</p>
 * <ol>
 *   <li>{@code POST /api/auth/register} succeeds and persists user + account</li>
 *   <li>duplicate email is rejected with 409</li>
 *   <li>{@code POST /api/auth/login} works for the new account</li>
 *   <li>the session cookie grants access to {@code GET /api/me}</li>
 *   <li>a wrong password is rejected</li>
 *   <li>rows persist across a reconnect</li>
 * </ol>
 *
 * <p>Every synthetic row is removed at the end, foreign keys first. Credentials
 * come from the environment only and are never printed.</p>
 */
public final class WebRegistrationLiveTest {

    private static int passed = 0;
    private static int failed = 0;

    private static String base;
    private static HttpClient client;

    private static String email;
    private static String password;
    private static String userId;
    private static String accountNumber;
    /** Raw "FT_SESSION=..." pair captured from Set-Cookie. */
    private static String sessionCookie;

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("  WEB REGISTRATION LIVE TEST (real MySQL)         ");
        System.out.println("==================================================");
        System.out.println();

        if (!DatabaseConnection.isConfigured()) {
            System.out.println("ERROR: " + safeMissingPasswordMessage());
            System.out.println("Run verify-web.bat for a masked password prompt.");
            System.exit(1);
        }

        HttpServer server = null;
        int exit = 1;
        try {
            server = WebServer.startServer("127.0.0.1", 0);
            base = "http://127.0.0.1:" + server.getAddress().getPort();
            client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();

            System.out.println("Server:   " + base);
            System.out.println("Database: " + DatabaseConnection.getUrl().replaceAll("\\?.*$", ""));
            System.out.println("User:     " + DatabaseConnection.getUsername());
            System.out.println("Password: <configured, not displayed>");
            System.out.println();

            testHealth();
            testRegister();
            testPersistedRows();
            testDuplicateRejected();
            testLogin();
            testSession();
            testWrongPassword();
            testPersistenceAfterReconnect();
            testRedaction();

            exit = failed == 0 ? 0 : 1;
        } catch (Throwable t) {
            System.out.println("  [FATAL] " + DbErrorInfo.describe(t));
            failed++;
            exit = 1;
        } finally {
            if (server != null) {
                cleanup();
                server.stop(0);
            }
        }

        System.out.println();
        System.out.println("==================================================");
        System.out.println("  WEB REGISTRATION LIVE RESULTS");
        System.out.println("--------------------------------------------------");
        System.out.println("Passed          : " + passed);
        System.out.println("Failed          : " + failed);
        System.out.println("Synthetic email : " + (email == null ? "(none)" : email));
        System.out.println("Cleanup         : " + cleanupStatus);
        System.out.println("Final exit code : " + exit);
        System.out.println("==================================================");
        System.out.flush();
        System.exit(exit);
    }

    // ------------------------------------------------------------------
    // Tests
    // ------------------------------------------------------------------

    private static void testHealth() throws Exception {
        HttpResponse<String> r = get("/api/health");
        check("Health endpoint responds 200", r.statusCode() == 200, "got " + r.statusCode());
        check("Web process can reach MySQL", body(r).contains("\"database\":\"connected\""),
                "health said: " + body(r));
    }

    private static void testRegister() throws Exception {
        email = "qa.web." + System.currentTimeMillis() + "@fintrack.test";
        password = "Qa!" + Long.toHexString(System.nanoTime()) + "9x";

        HttpResponse<String> r = post("/api/auth/register", "{\"fullName\":\"Web QA User\","
                + "\"email\":\"" + email + "\",\"phone\":null,\"password\":\"" + password + "\"}");
        check("POST /api/auth/register returns 201", r.statusCode() == 201,
                "got " + r.statusCode() + " body=" + body(r));
        check("Registration response carries a userId", body(r).contains("\"userId\""), body(r));
        check("Registration response carries an accountNumber",
                body(r).contains("\"accountNumber\""), body(r));

        userId = extract(body(r), "userId");
        accountNumber = extract(body(r), "accountNumber");
        check("userId parsed from response", userId != null && !userId.isBlank(), "userId=" + userId);
        check("accountNumber parsed from response",
                accountNumber != null && !accountNumber.isBlank(), "accountNumber=" + accountNumber);
    }

    private static void testPersistedRows() throws Exception {
        if (userId == null) {
            check("Persisted user row check skipped", false, "registration did not return a userId");
            return;
        }
        try (Connection conn = DatabaseConnection.getConnection()) {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT email, password_hash, password_salt, password_algorithm, "
                            + "password_iterations, account_status FROM users WHERE user_id = ?")) {
                ps.setLong(1, Long.parseLong(userId));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        check("User row exists in MySQL", true, "");
                        check("Email persisted", email.equals(rs.getString("email")),
                                "got " + rs.getString("email"));
                        check("Algorithm is PBKDF2WithHmacSHA256",
                                "PBKDF2WithHmacSHA256".equals(rs.getString("password_algorithm")),
                                "got " + rs.getString("password_algorithm"));
                        check("Iterations are 600000",
                                rs.getInt("password_iterations") == 600_000,
                                "got " + rs.getInt("password_iterations"));
                        check("Salt is 32 bytes",
                                rs.getBytes("password_salt") != null
                                        && rs.getBytes("password_salt").length == 32,
                                "bad salt length");
                        check("Hash is not the plaintext password",
                                !password.equals(rs.getString("password_hash")), "plaintext found");
                        check("Status is ACTIVE", "ACTIVE".equals(rs.getString("account_status")),
                                "got " + rs.getString("account_status"));
                    } else {
                        check("User row exists in MySQL", false, "no row for userId " + userId);
                    }
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT account_number, balance, currency FROM accounts WHERE user_id = ?")) {
                ps.setLong(1, Long.parseLong(userId));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        check("Account row exists in MySQL", true, "");
                        check("Account number persisted",
                                accountNumber.equals(rs.getString("account_number")),
                                "got " + rs.getString("account_number"));
                        check("Opening balance is 0.00",
                                rs.getBigDecimal("balance").compareTo(BigDecimal.ZERO) == 0,
                                "got " + rs.getBigDecimal("balance"));
                        check("Currency is INR", "INR".equals(rs.getString("currency")),
                                "got " + rs.getString("currency"));
                    } else {
                        check("Account row exists in MySQL", false, "no account for userId " + userId);
                    }
                }
            }
        }
    }

    private static void testDuplicateRejected() throws Exception {
        if (email == null) {
            check("Duplicate email check skipped", false, "no email");
            return;
        }
        HttpResponse<String> r = post("/api/auth/register", "{\"fullName\":\"Duplicate User\","
                + "\"email\":\"" + email + "\",\"phone\":null,\"password\":\"" + password + "\"}");
        check("Duplicate email returns 409", r.statusCode() == 409, "got " + r.statusCode());
        check("Duplicate message mentions an existing account",
                body(r).toLowerCase(Locale.ROOT).contains("already exists"), body(r));
        check("Duplicate response exposes no SQL",
                !body(r).toLowerCase(Locale.ROOT).contains("sqlexception")
                        && !body(r).toLowerCase(Locale.ROOT).contains("select "), body(r));
    }

    private static void testLogin() throws Exception {
        HttpResponse<String> r = post("/api/auth/login",
                "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
        check("Login with the new account returns 200", r.statusCode() == 200,
                "got " + r.statusCode() + " body=" + body(r));
        String cookie = r.headers().firstValue("Set-Cookie").orElse("");
        check("Login sets an HttpOnly session cookie",
                cookie.contains("FT_SESSION=") && cookie.toLowerCase(Locale.ROOT).contains("httponly"),
                "Set-Cookie=" + cookie);
        check("Session cookie is SameSite=Strict", cookie.contains("SameSite=Strict"),
                "Set-Cookie=" + cookie);

        // java.net.HttpCookie rejects the (browser-valid) SameSite attribute, so
        // the value is carried explicitly instead of via a CookieManager.
        int semi = cookie.indexOf(';');
        sessionCookie = semi > 0 ? cookie.substring(0, semi) : cookie;
        check("Session token captured for the next request",
                sessionCookie.startsWith("FT_SESSION="), sessionCookie);
    }

    private static void testSession() throws Exception {
        HttpResponse<String> r = get("/api/me");
        check("Session cookie authorises GET /api/me", r.statusCode() == 200,
                "got " + r.statusCode());
        check("/api/me returns the registered email", body(r).contains(email), body(r));
        check("/api/me returns the account number", body(r).contains(accountNumber), body(r));
    }

    private static void testWrongPassword() throws Exception {
        HttpResponse<String> r = post("/api/auth/login",
                "{\"email\":\"" + email + "\",\"password\":\"WrongPassword!2026\"}");
        check("Wrong password is rejected", r.statusCode() == 401, "got " + r.statusCode());
        check("Wrong-password response is generic",
                body(r).toLowerCase(Locale.ROOT).contains("invalid email or password"), body(r));
    }

    private static void testPersistenceAfterReconnect() throws Exception {
        // A fresh connection: proves the data is on disk in MySQL, not in a cache.
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT u.email, a.account_number FROM users u "
                             + "JOIN accounts a ON a.user_id = u.user_id WHERE u.email = ?")) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    check("User + account persist across a new connection", true, "");
                    check("Joined account number matches",
                            accountNumber.equals(rs.getString("account_number")),
                            "got " + rs.getString("account_number"));
                } else {
                    check("User + account persist across a new connection", false,
                            "join returned no rows");
                }
            }
        }
    }

    private static void testRedaction() {
        String raw = "Access denied for user 'root'@'localhost' "
                + "(using password: YES) password=SuperSecret123 "
                + "jdbc:mysql://root:SuperSecret123@localhost:3306/fintrack_new";
        String clean = DbErrorInfo.redact(raw);
        check("Redaction removes password= assignments",
                !clean.contains("SuperSecret123"), clean);
        check("Redaction removes 'user'@'host' principals",
                !clean.contains("'root'@'localhost'"), clean);
        check("Classification identifies access-denied",
                "access_denied".equals(DbErrorInfo.classify(
                        new java.sql.SQLException("Access denied for user 'root'@'localhost'",
                                "28000", 1045))), "wrong category");
    }

    // ------------------------------------------------------------------
    // Cleanup
    // ------------------------------------------------------------------

    private static String cleanupStatus = "not attempted";

    private static void cleanup() {
        if (userId == null) {
            cleanupStatus = "not required (no synthetic user was created)";
            System.out.println("--- Cleanup ---");
            System.out.println("  [PASS] No synthetic records to remove");
            passed++;
            return;
        }
        System.out.println("--- Cleanup ---");
        Connection conn = null;
        try {
            conn = DatabaseConnection.getConnection();
            conn.setAutoCommit(false);
            long uid = Long.parseLong(userId);
            long aid = accountIdOf(conn, uid);

            if (aid > 0) {
                deleteWhere(conn, "transactions", "sender_account_id", aid);
                deleteWhere(conn, "transactions", "receiver_account_id", aid);
                deleteWhere(conn, "payment_requests", "requester_account_id", aid);
                deleteWhere(conn, "payment_requests", "payer_account_id", aid);
                deleteWhere(conn, "verification_grants", "recipient_account_id", aid);
                deleteWhere(conn, "spending_limits", "account_id", aid);
            }
            deleteWhere(conn, "verification_grants", "user_id", uid);
            deleteWhere(conn, "security_events", "user_id", uid);
            deleteWhere(conn, "auth_sessions", "user_id", uid);
            deleteWhere(conn, "security_state", "user_id", uid);
            deleteWhere(conn, "spending_alerts", "user_id", uid);
            deleteWhere(conn, "budgets", "user_id", uid);
            deleteWhere(conn, "contacts", "owner_user_id", uid);
            deleteWhere(conn, "contacts", "contact_user_id", uid);
            deleteWhere(conn, "chat_messages", "sender_user_id", uid);
            deleteWhere(conn, "chat_messages", "receiver_user_id", uid);

            int accounts = deleteWhere(conn, "accounts", "user_id", uid);
            int users = deleteWhere(conn, "users", "user_id", uid);
            conn.commit();

            check("Synthetic account deleted", accounts >= 1, "deleted " + accounts);
            check("Synthetic user deleted", users >= 1, "deleted " + users);

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM users WHERE email = ?")) {
                ps.setString(1, email);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    check("No synthetic user rows remain", rs.getInt(1) == 0,
                            "found " + rs.getInt(1));
                }
            }
            cleanupStatus = "verified: synthetic user and account removed";
        } catch (Exception e) {
            if (conn != null) {
                try {
                    conn.rollback();
                } catch (Exception ignored) {
                }
            }
            cleanupStatus = "FAILED: " + DbErrorInfo.describe(e);
            check("Cleanup completed without error", false, DbErrorInfo.describe(e));
        } finally {
            if (conn != null) {
                try {
                    conn.setAutoCommit(true);
                    conn.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /**
     * Deletes rows from an optional table/column. Tables or columns that do not
     * exist are skipped so cleanup never fails on a lean schema.
     */
    private static int deleteWhere(Connection conn, String table, String column, long id)
            throws Exception {
        if (!columnExists(conn, table, column)) {
            return 0;
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM " + table + " WHERE " + column + " = ?")) {
            ps.setLong(1, id);
            return ps.executeUpdate();
        }
    }

    private static boolean columnExists(Connection conn, String table, String column)
            throws Exception {
        try (ResultSet rs = conn.getMetaData().getColumns(conn.getCatalog(), null, table, column)) {
            return rs.next();
        }
    }

    private static long accountIdOf(Connection conn, long userId) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT account_id FROM accounts WHERE user_id = ?")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    }

    // ------------------------------------------------------------------
    // Harness
    // ------------------------------------------------------------------

    private static void check(String name, boolean condition, String detail) {
        if (condition) {
            passed++;
            System.out.println("  [PASS] " + name);
        } else {
            failed++;
            System.out.println("  [FAIL] " + name + " -- " + detail);
        }
    }

    private static HttpResponse<String> get(String path) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path))
                .timeout(Duration.ofSeconds(20))
                .GET();
        if (sessionCookie != null) {
            builder.header("Cookie", sessionCookie);
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> post(String path, String json) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(base + path))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("X-FinTrack-CSRF", "1")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static String body(HttpResponse<String> response) {
        return response.body() == null ? "" : response.body();
    }

    /** Minimal JSON string extraction for flat test responses. */
    private static String extract(String json, String key) {
        String needle = "\"" + key + "\"";
        int at = json.indexOf(needle);
        if (at < 0) {
            return null;
        }
        int colon = json.indexOf(':', at + needle.length());
        if (colon < 0) {
            return null;
        }
        int firstQuote = json.indexOf('"', colon + 1);
        if (firstQuote < 0) {
            return null;
        }
        int secondQuote = json.indexOf('"', firstQuote + 1);
        if (secondQuote < 0) {
            return null;
        }
        return json.substring(firstQuote + 1, secondQuote);
    }

    private static String safeMissingPasswordMessage() {
        try {
            DatabaseConnection.getPassword();
            return "Database password is not configured.";
        } catch (IllegalStateException e) {
            return e.getMessage();
        }
    }
}
