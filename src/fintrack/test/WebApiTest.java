package fintrack.test;

import com.sun.net.httpserver.HttpServer;
import fintrack.model.Account;
import fintrack.model.User;
import fintrack.web.SessionManager;
import fintrack.web.WebServer;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * HTTP integration tests for the FinTrack web layer.
 *
 * <p>Starts the real {@link WebServer} on an ephemeral port and exercises
 * routing, CSRF enforcement, input validation, authentication guards,
 * static asset delivery and security headers. These checks deliberately do
 * not need a database: every case here is rejected before persistence.</p>
 */
public class WebApiTest {

    private static int passed = 0;
    private static int failed = 0;
    private static String base;
    private static HttpClient client;

    public static void main(String[] args) throws Exception {
        System.out.println("==================================================");
        System.out.println("  FINTRACK WEB API INTEGRATION TESTS             ");
        System.out.println("==================================================");

        HttpServer server = WebServer.startServer("127.0.0.1", 0);
        int port = server.getAddress().getPort();
        base = "http://127.0.0.1:" + port;
        client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();

        try {
            run("Health endpoint responds", WebApiTest::testHealth);
            run("Session probe reports unauthenticated", WebApiTest::testSession);
            run("Protected endpoint rejects anonymous access", WebApiTest::testAnonymousGuard);
            run("State-changing request without CSRF header is rejected", WebApiTest::testCsrfRequired);
            run("CORS preflight is answered without body", WebApiTest::testOptions);
            run("Malformed JSON is rejected safely", WebApiTest::testMalformedJson);
            run("Login validates required email", WebApiTest::testLoginValidation);
            run("Registration rejects an invalid email", WebApiTest::testRegisterInvalidEmail);
            run("Registration rejects a short password", WebApiTest::testRegisterShortPassword);
            run("Transfer rejects an anonymous caller", WebApiTest::testAnonymousTransfer);
            run("Unknown API route returns 404", WebApiTest::testUnknownRoute);
            run("Wrong method returns 405", WebApiTest::testMethodNotAllowed);
            run("Bogus session cookie is not trusted", WebApiTest::testBogusCookie);
            run("Static stylesheet is served", WebApiTest::testStylesheet);
            run("Client application is served", WebApiTest::testAppJs);
            run("SPA deep link falls back to index", WebApiTest::testSpaFallback);
            run("Security headers are present", WebApiTest::testSecurityHeaders);
            run("Logout requires CSRF and clears cookie", WebApiTest::testLogout);
            run("Budgets, contacts and chat require CSRF and session", WebApiTest::testBudgetContactChatCsrf);
            run("SessionManager create, lookup and invalidate lifecycle", WebApiTest::testSessionManagerLifecycle);
        } finally {
            server.stop(0);
        }

        System.out.println("==================================================");
        System.out.println("WEB TEST SUMMARY: " + passed + " Passed, " + failed + " Failed.");
        System.out.println("==================================================");
        if (failed > 0) {
            System.exit(1);
        }
        System.exit(0);
    }

    // ------------------------------------------------------------------
    // Tests
    // ------------------------------------------------------------------

    private static void testHealth() throws Exception {
        HttpResponse<String> r = get("/api/health");
        check(r.statusCode() == 200, "expected 200, got " + r.statusCode());
        check(r.body().contains("\"ok\":true"), "missing ok flag");
        check(r.body().contains("\"database\""), "missing database status");
    }

    private static void testSession() throws Exception {
        HttpResponse<String> r = get("/api/session");
        check(r.statusCode() == 200, "expected 200, got " + r.statusCode());
        check(r.body().contains("\"authenticated\":false"), "expected unauthenticated session");
    }

    private static void testAnonymousGuard() throws Exception {
        check(get("/api/me").statusCode() == 401, "GET /api/me should be 401");
        check(get("/api/transactions").statusCode() == 401, "GET /api/transactions should be 401");
        check(get("/api/account").statusCode() == 401, "GET /api/account should be 401");
        check(get("/api/limits").statusCode() == 401, "GET /api/limits should be 401");
        check(get("/api/analytics").statusCode() == 401, "GET /api/analytics should be 401");
        check(get("/api/insights").statusCode() == 401, "GET /api/insights should be 401");
        check(get("/api/overview").statusCode() == 401, "GET /api/overview should be 401");
        check(get("/api/payment-requests").statusCode() == 401, "GET /api/payment-requests should be 401");
        check(get("/api/budgets").statusCode() == 401, "GET /api/budgets should be 401");
        check(get("/api/contacts").statusCode() == 401, "GET /api/contacts should be 401");
        check(get("/api/chat").statusCode() == 401, "GET /api/chat should be 401");
        check(get("/api/chat/1").statusCode() == 401, "GET /api/chat/1 should be 401");
        check(get("/api/members").statusCode() == 401, "GET /api/members should be 401");
    }

    private static void testCsrfRequired() throws Exception {
        HttpResponse<String> r = post("/api/auth/login", "{\"email\":\"a@b.com\",\"password\":\"x\"}", false);
        check(r.statusCode() == 403, "expected 403, got " + r.statusCode());
        check(r.body().contains("verification header"), "missing CSRF explanation");
    }

    private static void testOptions() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(base + "/api/auth/login"))
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .timeout(Duration.ofSeconds(5))
                .build();
        HttpResponse<String> r = client.send(request, HttpResponse.BodyHandlers.ofString());
        check(r.statusCode() == 204, "expected 204, got " + r.statusCode());
    }

    private static void testMalformedJson() throws Exception {
        HttpResponse<String> r = post("/api/auth/login", "{not json", true);
        check(r.statusCode() == 400, "expected 400, got " + r.statusCode());
        check(r.body().contains("Malformed JSON"), "expected safe malformed-JSON message");
    }

    private static void testLoginValidation() throws Exception {
        HttpResponse<String> r = post("/api/auth/login", "{\"password\":\"secret\"}", true);
        check(r.statusCode() == 400, "expected 400, got " + r.statusCode());
        check(r.body().contains("Email is required"), "missing field error");
    }

    private static void testRegisterInvalidEmail() throws Exception {
        HttpResponse<String> r = post("/api/auth/register",
                "{\"fullName\":\"Test User\",\"email\":\"not-an-email\",\"password\":\"validpass123\"}", true);
        check(r.statusCode() == 400, "expected 400, got " + r.statusCode());
        check(r.body().contains("valid email"), "expected email validation message");
    }

    private static void testRegisterShortPassword() throws Exception {
        HttpResponse<String> r = post("/api/auth/register",
                "{\"fullName\":\"Test User\",\"email\":\"test@example.com\",\"password\":\"short\"}", true);
        check(r.statusCode() == 400, "expected 400, got " + r.statusCode());
        check(r.body().contains("at least 8"), "expected password length message");
    }

    private static void testAnonymousTransfer() throws Exception {
        HttpResponse<String> r = post("/api/transfers",
                "{\"recipient\":\"123\",\"amount\":10,\"password\":\"x\"}", true);
        check(r.statusCode() == 401, "expected 401, got " + r.statusCode());
    }

    private static void testUnknownRoute() throws Exception {
        HttpResponse<String> r = get("/api/does-not-exist");
        check(r.statusCode() == 404, "expected 404, got " + r.statusCode());
    }

    private static void testMethodNotAllowed() throws Exception {
        HttpResponse<String> r = post("/api/health", "{}", true);
        check(r.statusCode() == 405, "expected 405, got " + r.statusCode());
    }

    private static void testBogusCookie() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(base + "/api/me"))
                .header("Cookie", "FT_SESSION=forged-token-value")
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        HttpResponse<String> r = client.send(request, HttpResponse.BodyHandlers.ofString());
        check(r.statusCode() == 401, "expected 401, got " + r.statusCode());
    }

    private static void testStylesheet() throws Exception {
        HttpResponse<String> r = get("/styles.css");
        check(r.statusCode() == 200, "expected 200, got " + r.statusCode());
        check(contentType(r).contains("text/css"), "expected CSS content type");
        check(r.body().contains("--emerald"), "stylesheet looks empty");
    }

    private static void testAppJs() throws Exception {
        HttpResponse<String> r = get("/app.js");
        check(r.statusCode() == 200, "expected 200, got " + r.statusCode());
        check(contentType(r).contains("javascript"), "expected JavaScript content type");
        check(r.body().contains("FinTrack"), "app bundle looks wrong");
    }

    private static void testSpaFallback() throws Exception {
        HttpResponse<String> r = get("/app/dashboard");
        check(r.statusCode() == 200, "expected 200, got " + r.statusCode());
        check(contentType(r).contains("text/html"), "expected HTML content type");
        check(r.body().contains("<div id=\"app\""), "expected SPA shell");
        check(get("/app/members").statusCode() == 200, "expected 200 on /app/members SPA fallback");
    }

    private static void testSecurityHeaders() throws Exception {
        HttpResponse<String> r = get("/api/health");
        check("DENY".equals(header(r, "X-Frame-Options")), "missing X-Frame-Options");
        check("nosniff".equals(header(r, "X-Content-Type-Options")), "missing nosniff");
        check(header(r, "Referrer-Policy") != null, "missing referrer policy");
        check(header(r, "Content-Security-Policy") != null, "missing Content-Security-Policy");
    }

    private static void testLogout() throws Exception {
        check(post("/api/auth/logout", "", false).statusCode() == 403, "logout without CSRF should fail");
        HttpResponse<String> r = post("/api/auth/logout", "", true);
        check(r.statusCode() == 200, "expected 200, got " + r.statusCode());
        check(header(r, "Set-Cookie") != null && header(r, "Set-Cookie").contains("Max-Age=0"),
                "logout should expire the session cookie");
    }

    private static void testBudgetContactChatCsrf() throws Exception {
        check(post("/api/budgets", "{\"category\":\"FOOD\",\"amount\":500}", false).statusCode() == 403, "POST /api/budgets without CSRF should be 403");
        check(post("/api/budgets", "{\"category\":\"FOOD\",\"amount\":500}", true).statusCode() == 401, "POST /api/budgets without session should be 401");
        check(post("/api/contacts", "{\"identifier\":\"FT-10001\"}", false).statusCode() == 403, "POST /api/contacts without CSRF should be 403");
        check(post("/api/contacts", "{\"identifier\":\"FT-10001\"}", true).statusCode() == 401, "POST /api/contacts without session should be 401");
        check(post("/api/chat/2", "{\"text\":\"hi\"}", true).statusCode() == 401, "POST /api/chat/2 without session should be 401");
    }

    private static void testSessionManagerLifecycle() {
        SessionManager mgr = new SessionManager();
        User u = new User("101", "Test User", "9876543210", "test@fintrack", "hash", "salt");
        Account a = new Account("201", "101", "FT-10201", new BigDecimal("100.00"), "INR");
        SessionManager.Session s = mgr.create(u, a);
        check(s.token() != null && s.token().length() >= 40, "session token too short");
        check(mgr.get(s.token()).isPresent(), "created session should resolve");
        check(mgr.idleSecondsRemaining(s.token()) > 0, "session should have remaining TTL");
        mgr.invalidate(s.token());
        check(mgr.get(s.token()).isEmpty(), "invalidated session must not resolve");
    }

    // ------------------------------------------------------------------
    // Harness
    // ------------------------------------------------------------------

    private static void run(String name, CheckedRunnable test) {
        try {
            test.run();
            System.out.println("[PASS] " + name);
            passed++;
        } catch (Throwable t) {
            System.out.println("[FAIL] " + name + ": " + t.getMessage());
            failed++;
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(base + path))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> post(String path, String body, boolean csrf) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (csrf) {
            builder.header("X-FinTrack-CSRF", "1");
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String header(HttpResponse<String> response, String name) {
        return response.headers().firstValue(name).orElse(null);
    }

    private static String contentType(HttpResponse<String> response) {
        return response.headers().firstValue("Content-Type").orElse("");
    }

    @FunctionalInterface
    private interface CheckedRunnable {
        void run() throws Exception;
    }
}
