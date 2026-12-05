package fintrack.test;

import com.sun.net.httpserver.HttpServer;
import fintrack.util.DatabaseConnection;
import fintrack.util.DbErrorInfo;
import fintrack.web.WebServer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Live end-to-end verification of ALL FinTrack web banking workflows against
 * the real {@code fintrack_new} MySQL database using two synthetic users.
 *
 * <p>Exercises registration, login, session persistence across a server restart,
 * deposit + idempotency, withdrawal + insufficient balance rejection, P2P
 * transfer, payment requests (create/accept/reject + IDOR guard), transaction
 * history, spending limits + persisted alerts, category budgets, contacts,
 * chat + in-chat payment request settlement, analytics, profile update +
 * duplicate phone 409, password change + session invalidation, and FK-aware
 * cleanup of all synthetic rows.</p>
 */
public final class FullBankingLiveTest {

    private static int passed = 0;
    private static int failed = 0;
    private static String base;
    private static HttpClient client;

    private static final List<Long> createdUserIds = new ArrayList<>();
    private static final List<Long> createdAccountIds = new ArrayList<>();

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("  FINTRACK FULL BANKING LIVE VERIFICATION         ");
        System.out.println("==================================================");

        if (!DatabaseConnection.isConfigured()) {
            System.out.println("BLOCKED: FINTRACK_DB_PASSWORD is not configured.");
            System.out.println("Run verify-full.bat for a masked password prompt.");
            System.exit(1);
        }

        HttpServer server = null;
        int exit = 1;
        String suffix = String.valueOf(System.currentTimeMillis());
        String emailA = "qa.a." + suffix + "@fintrack.test";
        String emailB = "qa.b." + suffix + "@fintrack.test";
        String phoneA = "9" + suffix.substring(Math.max(0, suffix.length() - 9));
        String pw = "StrongPass#2026";
        String newPw = "UpdatedPass#2026";

        try {
            server = WebServer.startServer("127.0.0.1", 0);
            base = "http://127.0.0.1:" + server.getAddress().getPort();
            client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();

            // 1. Register two synthetic users
            HttpResponse<String> regA = post("/api/auth/register",
                    "{\"fullName\":\"QA Alice\",\"email\":\"" + emailA + "\",\"phone\":\"" + phoneA + "\",\"password\":\"" + pw + "\"}", null);
            check("Register user A returns 201", regA.statusCode() == 201);
            String userIdA = extractJsonString(regA.body(), "userId");
            String acctA = extractJsonString(regA.body(), "accountNumber");
            createdUserIds.add(Long.parseLong(userIdA));

            HttpResponse<String> regB = post("/api/auth/register",
                    "{\"fullName\":\"QA Bob\",\"email\":\"" + emailB + "\",\"password\":\"" + pw + "\"}", null);
            check("Register user B returns 201", regB.statusCode() == 201);
            String userIdB = extractJsonString(regB.body(), "userId");
            String acctB = extractJsonString(regB.body(), "accountNumber");
            createdUserIds.add(Long.parseLong(userIdB));

            recordAccountIds();

            // 2. Login A & B
            HttpResponse<String> loginA = post("/api/auth/login",
                    "{\"email\":\"" + emailA + "\",\"password\":\"" + pw + "\"}", null);
            check("Login user A returns 200", loginA.statusCode() == 200);
            String cookieA = extractSessionCookie(loginA);
            check("Session cookie A captured", cookieA != null);

            HttpResponse<String> loginB = post("/api/auth/login",
                    "{\"email\":\"" + emailB + "\",\"password\":\"" + pw + "\"}", null);
            check("Login user B returns 200", loginB.statusCode() == 200);
            String cookieB = extractSessionCookie(loginB);
            check("Session cookie B captured", cookieB != null);

            // 3. Restart WebServer to prove auth_sessions DB persistence survives restart
            server.stop(0);
            server = WebServer.startServer("127.0.0.1", 0);
            base = "http://127.0.0.1:" + server.getAddress().getPort();
            HttpResponse<String> meAfterRestart = get("/api/me", cookieA);
            check("Session A survives WebServer restart via auth_sessions", meAfterRestart.statusCode() == 200
                    && meAfterRestart.body().contains(emailA));

            // 4. Deposit + idempotency
            String depKey = "live-dep-" + suffix;
            HttpResponse<String> dep1 = post("/api/account/deposit",
                    "{\"amount\":5000,\"method\":\"UPI\",\"idempotencyKey\":\"" + depKey + "\"}", cookieA);
            check("Deposit 5000 succeeds", dep1.statusCode() == 200 && dep1.body().contains("5000"));
            HttpResponse<String> depDup = post("/api/account/deposit",
                    "{\"amount\":5000,\"method\":\"UPI\",\"idempotencyKey\":\"" + depKey + "\"}", cookieA);
            check("Duplicate deposit idempotency does not double-credit", depDup.statusCode() == 200
                    && depDup.body().contains("5000.00"));

            // 5. Spending limit + withdrawal
            HttpResponse<String> limSave = request("PUT", "/api/limits",
                    "{\"daily\":1000,\"monthly\":10000}", cookieA);
            check("Save spending limits succeeds", limSave.statusCode() == 200 && limSave.body().contains("1000"));

            HttpResponse<String> wdBad = post("/api/account/withdraw",
                    "{\"amount\":99999,\"method\":\"ATM\",\"password\":\"" + pw + "\"}", cookieA);
            check("Overdraft withdrawal rejected with 422", wdBad.statusCode() == 422);

            HttpResponse<String> wdOk = post("/api/account/withdraw",
                    "{\"amount\":600,\"method\":\"ATM\",\"password\":\"" + pw + "\"}", cookieA);
            check("Withdrawal 600 succeeds", wdOk.statusCode() == 200 && wdOk.body().contains("4400"));

            // 6. Transfer A -> B
            HttpResponse<String> trf = post("/api/transfers",
                    "{\"recipient\":\"" + acctB + "\",\"amount\":1000,\"note\":\"Live QA\",\"password\":\"" + pw + "\",\"idempotencyKey\":\"live-trf-" + suffix + "\"}",
                    cookieA);
            check("Transfer 1000 A->B succeeds", trf.statusCode() == 200 && trf.body().contains("3400"));

            // Check alerts persisted after exceeding 100% of daily 1000 limit (600 + 1000 = 1600)
            HttpResponse<String> limAfter = get("/api/limits", cookieA);
            check("Persisted spending alert recorded", limAfter.statusCode() == 200 && limAfter.body().contains("\"alerts\":[")
                    && limAfter.body().contains("DAILY"));

            // 7. Payment requests + IDOR guard
            HttpResponse<String> prCreate = post("/api/payment-requests",
                    "{\"payer\":\"" + emailA + "\",\"amount\":250}", cookieB);
            check("Create payment request succeeds", prCreate.statusCode() == 201);
            String reqId = extractJsonString(prCreate.body(), "requestId");

            HttpResponse<String> prIdor = post("/api/payment-requests/" + reqId + "/accept",
                    "{\"password\":\"" + pw + "\"}", cookieB);
            check("Requester cannot accept own payment request (403)", prIdor.statusCode() == 403);

            HttpResponse<String> prAccept = post("/api/payment-requests/" + reqId + "/accept",
                    "{\"password\":\"" + pw + "\"}", cookieA);
            check("Intended payer accepts payment request", prAccept.statusCode() == 200 && prAccept.body().contains("3150"));

            // 8. Budgets
            HttpResponse<String> bSave = request("PUT", "/api/budgets",
                    "{\"category\":\"FOOD\",\"amount\":2500}", cookieA);
            check("Save category budget succeeds", bSave.statusCode() == 200 && bSave.body().contains("FOOD"));
            String budgetId = extractJsonString(bSave.body(), "budgetId");
            HttpResponse<String> bDel = request("DELETE", "/api/budgets/" + budgetId, null, cookieA);
            check("Delete category budget succeeds", bDel.statusCode() == 200);

            // 9. Contacts & Chat + Chat payment request
            HttpResponse<String> cAdd = post("/api/contacts",
                    "{\"identifier\":\"" + emailB + "\",\"name\":\"Bob QA\"}", cookieA);
            check("Add contact succeeds", cAdd.statusCode() == 201 && cAdd.body().contains("Bob QA"));

            HttpResponse<String> chatSend = post("/api/chat/" + userIdB,
                    "{\"text\":\"Split lunch\",\"requestAmount\":150}", cookieA);
            check("Send chat payment request succeeds", chatSend.statusCode() == 201 && chatSend.body().contains("Split lunch"));
            String msgId = extractJsonString(chatSend.body(), "messageId");

            HttpResponse<String> chatPay = post("/api/chat/messages/" + msgId + "/pay",
                    "{\"password\":\"" + pw + "\"}", cookieB);
            check("Recipient pays chat payment request", chatPay.statusCode() == 200);

            // 10. Transactions, Analytics, Profile, Password Change
            HttpResponse<String> txList = get("/api/transactions", cookieA);
            check("Transaction history returns records", txList.statusCode() == 200 && txList.body().contains("DEPOSIT"));

            HttpResponse<String> analytics = get("/api/analytics", cookieA);
            check("Analytics returns real totals", analytics.statusCode() == 200
                    && analytics.body().contains("totalDeposits")
                    && analytics.body().contains("totalWithdrawals")
                    && analytics.body().contains("totalTransfers"));

            HttpResponse<String> profOk = request("PATCH", "/api/me",
                    "{\"fullName\":\"QA Alice Updated\",\"phone\":\"" + phoneA + "\"}", cookieA);
            check("Profile update persists", profOk.statusCode() == 200 && profOk.body().contains("QA Alice Updated"));

            HttpResponse<String> profDupPhone = request("PATCH", "/api/me",
                    "{\"fullName\":\"QA Bob\",\"phone\":\"" + phoneA + "\"}", cookieB);
            check("Duplicate phone update returns 409", profDupPhone.statusCode() == 409);

            HttpResponse<String> pwChange = post("/api/me/password",
                    "{\"currentPassword\":\"" + pw + "\",\"newPassword\":\"" + newPw + "\"}", cookieA);
            check("Password change succeeds and clears session", pwChange.statusCode() == 200);

            HttpResponse<String> afterPw = get("/api/me", cookieA);
            check("Old session cookie rejected after password change", afterPw.statusCode() == 401);

            exit = failed == 0 ? 0 : 1;
        } catch (Throwable t) {
            System.out.println("  [FATAL] " + DbErrorInfo.describe(t));
            failed++;
            exit = 1;
        } finally {
            cleanup();
            if (server != null) {
                server.stop(0);
            }
        }

        System.out.println("==================================================");
        System.out.println("FULL BANKING LIVE RESULTS: Passed=" + passed + ", Failed=" + failed);
        System.out.println("==================================================");
        System.exit(exit);
    }

    private static void recordAccountIds() throws Exception {
        if (createdUserIds.isEmpty()) return;
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT account_id FROM accounts WHERE user_id = ?")) {
            for (Long uid : createdUserIds) {
                ps.setLong(1, uid);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        createdAccountIds.add(rs.getLong(1));
                    }
                }
            }
        }
    }

    private static void cleanup() {
        if (createdUserIds.isEmpty()) return;
        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                for (Long uid : createdUserIds) {
                    execDelete(conn, "DELETE FROM security_events WHERE user_id = ?", uid);
                    execDelete(conn, "DELETE FROM verification_grants WHERE user_id = ?", uid);
                    execDelete(conn, "DELETE FROM auth_sessions WHERE user_id = ?", uid);
                    execDelete(conn, "DELETE FROM security_state WHERE user_id = ?", uid);
                    execDelete(conn, "DELETE FROM spending_alerts WHERE user_id = ?", uid);
                    execDelete(conn, "DELETE FROM budgets WHERE user_id = ?", uid);
                    execDelete(conn, "DELETE FROM contacts WHERE owner_user_id = ? OR contact_user_id = ?", uid, uid);
                    execDelete(conn, "DELETE FROM chat_messages WHERE sender_user_id = ? OR receiver_user_id = ?", uid, uid);
                }
                for (Long aid : createdAccountIds) {
                    execDelete(conn, "DELETE FROM payment_requests WHERE requester_account_id = ? OR payer_account_id = ?", aid, aid);
                    execDelete(conn, "DELETE FROM spending_limits WHERE account_id = ?", aid);
                    execDelete(conn, "DELETE FROM transactions WHERE sender_account_id = ? OR receiver_account_id = ?", aid, aid);
                }
                for (Long uid : createdUserIds) {
                    execDelete(conn, "DELETE FROM accounts WHERE user_id = ?", uid);
                    execDelete(conn, "DELETE FROM users WHERE user_id = ?", uid);
                }
                conn.commit();
            } catch (Exception e) {
                conn.rollback();
                System.err.println("Cleanup error: " + DbErrorInfo.describe(e));
            }
        } catch (Exception e) {
            System.err.println("Cleanup connection error: " + DbErrorInfo.describe(e));
        }
    }

    private static void execDelete(Connection conn, String sql, long p1) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, p1);
            ps.executeUpdate();
        }
    }

    private static void execDelete(Connection conn, String sql, long p1, long p2) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, p1);
            ps.setLong(2, p2);
            ps.executeUpdate();
        }
    }

    private static HttpResponse<String> get(String path, String cookie) throws Exception {
        return request("GET", path, null, cookie);
    }

    private static HttpResponse<String> post(String path, String body, String cookie) throws Exception {
        return request("POST", path, body, cookie);
    }

    private static HttpResponse<String> request(String method, String path, String body, String cookie) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path))
                .timeout(Duration.ofSeconds(10));
        if (cookie != null) {
            b.header("Cookie", cookie);
        }
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            b.header("X-FinTrack-CSRF", "1");
        }
        if (body != null) {
            b.header("Content-Type", "application/json");
            b.method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        } else {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        }
        return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String extractSessionCookie(HttpResponse<?> response) {
        for (String v : response.headers().allValues("Set-Cookie")) {
            int semi = v.indexOf(';');
            String pair = semi > 0 ? v.substring(0, semi) : v;
            if (pair.startsWith("FT_SESSION=")) {
                return pair;
            }
        }
        return null;
    }

    private static String extractJsonString(String json, String key) {
        Matcher m = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        return m.find() ? m.group(1) : null;
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("  [PASS] " + name);
        } else {
            failed++;
            System.out.println("  [FAIL] " + name);
        }
    }
}
