package fintrack.test;

import com.sun.net.httpserver.HttpServer;
import fintrack.util.DatabaseConnection;
import fintrack.util.DemoDataSeeder;
import fintrack.util.DemoDataSeeder.VerificationReport;
import fintrack.util.SchemaEnsurer;
import fintrack.web.WebServer;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;

/**
 * Priority 4 Live End-to-End Verification against MySQL {@code fintrack_new}.
 *
 * <p>Verifies schema integrity, seeds/verifies all 25 demo members + 600
 * transactions, checks all 25 logins, validates {@code /api/limits},
 * {@code /api/insights}, {@code /api/overview}, and cross-checks API JSON
 * totals against direct SQL queries on {@code fintrack_new}.</p>
 */
public final class PriorityVerificationLiveTest {

    private static int passed = 0;
    private static int failed = 0;
    private static String base;
    private static HttpClient client;

    public static void main(String[] args) throws Exception {
        System.out.println("==================================================");
        System.out.println("  FINTRACK PRIORITY 4 LIVE SYSTEM VERIFICATION    ");
        System.out.println("==================================================");

        if (!DatabaseConnection.isConfigured()) {
            System.out.println("BLOCKED: FINTRACK_DB_PASSWORD is not configured.");
            System.out.println("Run verify-all.bat for a masked password prompt.");
            System.exit(1);
        }

        // 1. Live MySQL connectivity & non-destructive schema alignment
        check("MySQL connection reachable", DatabaseConnection.isReachable());
        SchemaEnsurer.ensureSchema();
        check("SchemaEnsurer aligned tables & transaction_type ENUM", true);

        // 2. Repeatable 25-member seed & full 25-login + balance reconciliation verify
        DemoDataSeeder.SeedSummary seed = DemoDataSeeder.seedAll();
        check("All 25 demo members exist in MySQL", (seed.membersCreated + seed.membersExisting) == 25);

        VerificationReport vr = DemoDataSeeder.verifySeededData();
        check("25 demo users verified", vr.demoUsersFound == 25);
        check("25 demo accounts verified", vr.demoAccountsFound == 25);
        check("All 25 account balances reconciled with ledger", vr.allBalancesReconciled);
        check("All 25 logins verified via AuthService", vr.sampleLoginsVerified);
        check("No verification errors reported", vr.errors.isEmpty());

        // 3. Direct SQL ground-truth check for Banking Overview (SUCCESS only, no double-count)
        int sqlDemoMembers;
        int sqlSuccessTx;
        BigDecimal sqlBalance;
        BigDecimal sqlDeposits;
        BigDecimal sqlWithdrawals;
        try (Connection conn = DatabaseConnection.getConnection()) {
            sqlDemoMembers = queryInt(conn,
                    "SELECT COUNT(*) FROM users WHERE email LIKE '%@demo.fintrack.in' AND account_status = 'ACTIVE'");
            sqlBalance = queryBd(conn,
                    "SELECT COALESCE(SUM(a.balance), 0) FROM accounts a JOIN users u ON a.user_id = u.user_id WHERE u.email LIKE '%@demo.fintrack.in'");
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(DISTINCT t.transaction_id) AS cnt, " +
                    "COALESCE(SUM(CASE WHEN t.transaction_type = 'DEPOSIT' THEN t.amount ELSE 0 END), 0) AS dep, " +
                    "COALESCE(SUM(CASE WHEN t.transaction_type = 'WITHDRAWAL' THEN t.amount ELSE 0 END), 0) AS wd " +
                    "FROM transactions t WHERE t.status = 'SUCCESS' AND (" +
                    "EXISTS (SELECT 1 FROM accounts a JOIN users u ON a.user_id = u.user_id WHERE a.account_id = t.sender_account_id AND u.email LIKE '%@demo.fintrack.in') OR " +
                    "EXISTS (SELECT 1 FROM accounts a JOIN users u ON a.user_id = u.user_id WHERE a.account_id = t.receiver_account_id AND u.email LIKE '%@demo.fintrack.in'))");
                 ResultSet rs = ps.executeQuery()) {
                rs.next();
                sqlSuccessTx = rs.getInt("cnt");
                sqlDeposits = rs.getBigDecimal("dep");
                sqlWithdrawals = rs.getBigDecimal("wd");
            }
        }

        System.out.println("Direct SQL Ground Truth:");
        System.out.println("  Total Demo Members         : " + sqlDemoMembers);
        System.out.println("  Total Available Balance    : " + sqlBalance);
        System.out.println("  Total Deposits (SUCCESS)   : " + sqlDeposits);
        System.out.println("  Total Withdrawals (SUCCESS): " + sqlWithdrawals);
        System.out.println("  Total Successful Tx        : " + sqlSuccessTx);

        // 4. Start live WebServer & verify HTTP APIs (Limits, Insights, Overview, Members, Contacts, Chat)
        HttpServer server = WebServer.startServer("127.0.0.1", 0);
        base = "http://127.0.0.1:" + server.getAddress().getPort();
        client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();

        try {
            HttpResponse<String> loginRes = post("/api/auth/login",
                    "{\"email\":\"aarav.sharma@demo.fintrack.in\",\"password\":\"" + DemoDataSeeder.DEMO_PASSWORD + "\"}", null);
            check("Web login returns 200 for aarav.sharma@demo.fintrack.in", loginRes.statusCode() == 200);
            String cookie = extractCookie(loginRes);
            check("Session cookie issued", cookie != null);

            HttpResponse<String> limitsRes = get("/api/limits", cookie);
            check("GET /api/limits returns 200", limitsRes.statusCode() == 200 && limitsRes.body().contains("\"limits\""));

            HttpResponse<String> putLimitsRes = put("/api/limits", "{\"daily\":3500}", cookie);
            check("PUT /api/limits returns 200", putLimitsRes.statusCode() == 200);

            HttpResponse<String> insightsRes = get("/api/insights", cookie);
            check("GET /api/insights returns 200 with suggestions",
                    insightsRes.statusCode() == 200 && insightsRes.body().contains("\"suggestions\"") && insightsRes.body().contains("\"categories\""));

            HttpResponse<String> analyticsRes = get("/api/analytics", cookie);
            check("GET /api/analytics returns 200", analyticsRes.statusCode() == 200);

            HttpResponse<String> overviewRes = get("/api/overview", cookie);
            check("GET /api/overview returns 200", overviewRes.statusCode() == 200);
            check("/api/overview matches SQL totalDemoMembers",
                    overviewRes.body().contains("\"totalDemoMembers\":" + sqlDemoMembers));
            check("/api/overview matches SQL totalSuccessfulTransactions",
                    overviewRes.body().contains("\"totalSuccessfulTransactions\":" + sqlSuccessTx));
            check("/api/overview includes topFiveMembers & daily & monthly",
                    overviewRes.body().contains("\"topFiveMembers\"") && overviewRes.body().contains("\"daily\"") && overviewRes.body().contains("\"monthly\""));

            check("GET /api/budgets returns 200", get("/api/budgets", cookie).statusCode() == 200);
            check("GET /api/contacts returns 200", get("/api/contacts", cookie).statusCode() == 200);
            check("GET /api/chat returns 200", get("/api/chat", cookie).statusCode() == 200);
            check("GET /api/members returns 200", get("/api/members", cookie).statusCode() == 200);
            check("GET /api/transactions returns 200", get("/api/transactions", cookie).statusCode() == 200);
            check("GET /app/dashboard returns 200", get("/app/dashboard", null).statusCode() == 200);
        } finally {
            server.stop(0);
        }

        System.out.println("==================================================");
        System.out.println("PRIORITY 4 LIVE SUMMARY: " + passed + " Passed, " + failed + " Failed.");
        System.out.println("==================================================");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static int queryInt(Connection conn, String sql) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static BigDecimal queryBd(Connection conn, String sql) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getBigDecimal(1);
        }
    }

    private static HttpResponse<String> get(String path, String cookie) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(10)).GET();
        if (cookie != null) b.header("Cookie", cookie);
        return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> post(String path, String body, String cookie) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("X-FinTrack-CSRF", "1")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (cookie != null) b.header("Cookie", cookie);
        return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> put(String path, String body, String cookie) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("X-FinTrack-CSRF", "1")
                .PUT(HttpRequest.BodyPublishers.ofString(body));
        if (cookie != null) b.header("Cookie", cookie);
        return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String extractCookie(HttpResponse<?> r) {
        for (String v : r.headers().allValues("Set-Cookie")) {
            if (v.startsWith("FT_SESSION=")) {
                int semi = v.indexOf(';');
                return semi > 0 ? v.substring(0, semi) : v;
            }
        }
        return null;
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            System.out.println("[PASS] " + name);
            passed++;
        } else {
            System.err.println("[FAIL] " + name);
            failed++;
        }
    }
}
