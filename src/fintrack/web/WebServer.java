package fintrack.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import fintrack.model.Account;
import fintrack.model.User;
import fintrack.util.DatabaseConnection;
import fintrack.util.SchemaEnsurer;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;

/**
 * FinTrack web application server.
 *
 * <p>Serves the responsive FinTrack frontend and a JSON API backed by the same
 * MySQL database and PBKDF2 authentication used by the Swing application.</p>
 */
public final class WebServer {

    private static final int DEFAULT_PORT = 8080;
    private static final String DEFAULT_HOST = "127.0.0.1";

    private final WebBankingService banking = new WebBankingService();
    private final SessionManager sessions = new SessionManager();
    private final Path staticRoot;

    private WebServer(Path staticRoot) {
        this.staticRoot = staticRoot;
    }

    public static void main(String[] args) throws IOException {
        String host = env("FINTRACK_WEB_HOST", DEFAULT_HOST);
        int port = intEnv("FINTRACK_WEB_PORT", DEFAULT_PORT);

        HttpServer server = startServer(host, port);

        System.out.println("==================================================");
        System.out.println("  FinTrack Web");
        System.out.println("  URL:      http://" + host + ":" + server.getAddress().getPort());
        System.out.println("  Static:   " + resolveStaticRoot().toAbsolutePath());
        System.out.println("  Database: fintrack_new");
        System.out.println("==================================================");
        System.out.println("Press Ctrl+C to stop.");

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop(0);
            System.out.println("FinTrack web server stopped.");
        }));
    }

    /**
     * Builds and starts an HTTP server. Exposed so integration tests can run on
     * an ephemeral port without launching a separate process.
     */
    public static HttpServer startServer(String host, int port) throws IOException {
        SchemaEnsurer.ensureIfConfigured();
        WebServer app = new WebServer(resolveStaticRoot());
        HttpServer server = HttpServer.create(new InetSocketAddress(host, port), 64);
        server.createContext("/", app::handle);
        server.setExecutor(Executors.newFixedThreadPool(
                Math.max(4, Runtime.getRuntime().availableProcessors() * 2),
                runnable -> {
                    Thread thread = new Thread(runnable, "fintrack-web");
                    thread.setDaemon(true);
                    return thread;
                }));
        server.start();
        return server;
    }

    private static Path resolveStaticRoot() {
        String configured = System.getProperty("fintrack.web.root");
        if (configured == null || configured.isBlank()) {
            configured = System.getenv("FINTRACK_WEB_ROOT");
        }
        if (configured != null && !configured.isBlank()) {
            return Paths.get(configured).toAbsolutePath().normalize();
        }
        Path cwd = Paths.get("").toAbsolutePath();
        Path candidate = cwd.resolve("web");
        if (Files.isDirectory(candidate)) {
            return candidate.normalize();
        }
        Path parent = cwd.getParent();
        if (parent != null && Files.isDirectory(parent.resolve("web"))) {
            return parent.resolve("web").normalize();
        }
        return candidate.normalize();
    }

    // ------------------------------------------------------------------
    // Request dispatch
    // ------------------------------------------------------------------

    private void handle(HttpExchange exchange) throws IOException {
        try {
            WebUtil.addSecurityHeaders(exchange);
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);

            if (path.startsWith("/api/")) {
                handleApi(exchange, method, path);
            } else {
                handleStatic(exchange, method, path);
            }
        } catch (ApiException e) {
            WebUtil.sendError(exchange, e.getStatus(), e.getMessage());
        } catch (Exception e) {
            // Never leak internals to the browser.
            System.err.println("FinTrack web request failed: " + e.getClass().getSimpleName());
            WebUtil.sendError(exchange, 500, "An unexpected error occurred. Please try again.");
        } finally {
            exchange.close();
        }
    }

    private void handleApi(HttpExchange exchange, String method, String path) throws IOException {
        if (!"GET".equals(method) && !"HEAD".equals(method) && !"OPTIONS".equals(method)) {
            if (!WebUtil.hasCsrfHeader(exchange)) {
                throw new ApiException(403, "Missing request verification header.");
            }
        }

        if ("OPTIONS".equals(method)) {
            exchange.sendResponseHeaders(204, -1);
            return;
        }

        switch (path) {
            case "/api/health" -> {
                requireMethod(method, "GET");
                WebUtil.sendJson(exchange, 200, banking.health());
                return;
            }
            case "/api/session" -> {
                requireMethod(method, "GET");
                String token = WebUtil.cookie(exchange, SessionManager.COOKIE_NAME);
                Optional<SessionManager.Session> session = sessions.get(token);
                if (session.isEmpty()) {
                    WebUtil.sendJson(exchange, 200, Map.of("ok", true, "authenticated", false));
                    return;
                }
                Map<String, Object> payload = banking.me(session.get().userId());
                payload.put("authenticated", true);
                WebUtil.sendJson(exchange, 200, payload);
                return;
            }
            case "/api/auth/register" -> {
                requireMethod(method, "POST");
                Map<String, Object> body = WebUtil.readJsonObject(exchange);
                Map<String, Object> result = banking.register(
                        WebUtil.requiredString(body, "fullName", "Full name"),
                        WebUtil.requiredString(body, "email", "Email"),
                        WebUtil.string(body, "phone"),
                        WebUtil.requiredString(body, "password", "Password")
                );
                WebUtil.sendJson(exchange, 201, result);
                return;
            }
            case "/api/auth/login" -> {
                requireMethod(method, "POST");
                Map<String, Object> body = WebUtil.readJsonObject(exchange);
                WebBankingService.LoginOutcome outcome = banking.login(
                        WebUtil.requiredString(body, "email", "Email"),
                        WebUtil.requiredString(body, "password", "Password")
                );
                SessionManager.Session session = sessions.create(outcome.user(), outcome.account());
                exchange.getResponseHeaders().add("Set-Cookie",
                        WebUtil.sessionCookie(session.token(), SessionManager.IDLE_TIMEOUT_SECONDS));
                Map<String, Object> response = new LinkedHashMap<>();
                response.put("ok", true);
                response.put("user", publicUser(outcome.user()));
                response.put("account", publicAccount(outcome.account()));
                WebUtil.sendJson(exchange, 200, response);
                return;
            }
            case "/api/auth/logout" -> {
                requireMethod(method, "POST");
                String token = WebUtil.cookie(exchange, SessionManager.COOKIE_NAME);
                sessions.invalidate(token);
                exchange.getResponseHeaders().add("Set-Cookie", WebUtil.clearSessionCookie());
                WebUtil.sendJson(exchange, 200, Map.of("ok", true));
                return;
            }
            case "/api/me" -> {
                SessionManager.Session session = requireSession(exchange);
                if ("GET".equals(method)) {
                    WebUtil.sendJson(exchange, 200, banking.me(session.userId()));
                    return;
                }
                if ("PATCH".equals(method) || "PUT".equals(method)) {
                    Map<String, Object> body = WebUtil.readJsonObject(exchange);
                    WebUtil.sendJson(exchange, 200, banking.updateProfile(
                            session.userId(),
                            WebUtil.string(body, "fullName"),
                            WebUtil.string(body, "phone"),
                            body.containsKey("phone")
                    ));
                    return;
                }
                throw methodNotAllowed();
            }
            case "/api/me/password" -> {
                requireMethod(method, "POST");
                SessionManager.Session session = requireSession(exchange);
                Map<String, Object> body = WebUtil.readJsonObject(exchange);
                banking.changePassword(
                        session.userId(),
                        WebUtil.requiredString(body, "currentPassword", "Current password"),
                        WebUtil.requiredString(body, "newPassword", "New password")
                );
                sessions.invalidate(session.token());
                exchange.getResponseHeaders().add("Set-Cookie", WebUtil.clearSessionCookie());
                WebUtil.sendJson(exchange, 200, Map.of(
                        "ok", true,
                        "message", "Password updated. Please sign in again."
                ));
                return;
            }
            case "/api/account" -> {
                requireMethod(method, "GET");
                WebUtil.sendJson(exchange, 200, banking.account(requireSession(exchange).userId()));
                return;
            }
            case "/api/account/deposit" -> {
                requireMethod(method, "POST");
                SessionManager.Session session = requireSession(exchange);
                Map<String, Object> body = WebUtil.readJsonObject(exchange);
                WebUtil.sendJson(exchange, 200, banking.deposit(
                        session.userId(),
                        WebUtil.amount(body, "amount"),
                        WebUtil.string(body, "method"),
                        WebUtil.string(body, "idempotencyKey")
                ));
                return;
            }
            case "/api/account/withdraw" -> {
                requireMethod(method, "POST");
                SessionManager.Session session = requireSession(exchange);
                Map<String, Object> body = WebUtil.readJsonObject(exchange);
                WebUtil.sendJson(exchange, 200, banking.withdraw(
                        session.userId(),
                        WebUtil.amount(body, "amount"),
                        WebUtil.string(body, "method"),
                        WebUtil.requiredString(body, "password", "Password")
                ));
                return;
            }
            case "/api/transfers" -> {
                requireMethod(method, "POST");
                SessionManager.Session session = requireSession(exchange);
                Map<String, Object> body = WebUtil.readJsonObject(exchange);
                WebUtil.sendJson(exchange, 200, banking.transfer(
                        session.userId(),
                        WebUtil.requiredString(body, "recipient", "Recipient"),
                        WebUtil.amount(body, "amount"),
                        WebUtil.string(body, "note"),
                        WebUtil.requiredString(body, "password", "Password"),
                        WebUtil.string(body, "idempotencyKey")
                ));
                return;
            }
            case "/api/transactions" -> {
                requireMethod(method, "GET");
                List<Map<String, Object>> transactions = banking.transactions(requireSession(exchange).userId());
                WebUtil.sendJson(exchange, 200, Map.of("ok", true, "transactions", transactions));
                return;
            }
            case "/api/payment-requests" -> {
                SessionManager.Session session = requireSession(exchange);
                if ("GET".equals(method)) {
                    WebUtil.sendJson(exchange, 200, Map.of(
                            "ok", true,
                            "requests", banking.paymentRequests(session.userId())
                    ));
                    return;
                }
                if ("POST".equals(method)) {
                    Map<String, Object> body = WebUtil.readJsonObject(exchange);
                    WebUtil.sendJson(exchange, 201, banking.createPaymentRequest(
                            session.userId(),
                            WebUtil.requiredString(body, "payer", "Payer"),
                            WebUtil.amount(body, "amount")
                    ));
                    return;
                }
                throw methodNotAllowed();
            }
            case "/api/limits" -> {
                SessionManager.Session session = requireSession(exchange);
                if ("GET".equals(method)) {
                    WebUtil.sendJson(exchange, 200, banking.limits(session.userId()));
                    return;
                }
                if ("PUT".equals(method) || "POST".equals(method)) {
                    Map<String, Object> body = WebUtil.readJsonObject(exchange);
                    WebUtil.sendJson(exchange, 200, banking.saveLimits(
                            session.userId(),
                            WebUtil.amountOrNull(body, "daily"),
                            WebUtil.amountOrNull(body, "weekly"),
                            WebUtil.amountOrNull(body, "monthly")
                    ));
                    return;
                }
                throw methodNotAllowed();
            }
            case "/api/analytics" -> {
                requireMethod(method, "GET");
                WebUtil.sendJson(exchange, 200, banking.analytics(requireSession(exchange).userId()));
                return;
            }
            case "/api/insights" -> {
                requireMethod(method, "GET");
                WebUtil.sendJson(exchange, 200, banking.insights(requireSession(exchange).userId()));
                return;
            }
            case "/api/overview" -> {
                requireMethod(method, "GET");
                WebUtil.sendJson(exchange, 200, banking.overview(requireSession(exchange).userId()));
                return;
            }
            case "/api/members" -> {
                requireMethod(method, "GET");
                SessionManager.Session session = requireSession(exchange);
                String q = WebUtil.queryParams(exchange).get("q");
                WebUtil.sendJson(exchange, 200, banking.members(session.userId(), q));
                return;
            }
            case "/api/budgets" -> {
                SessionManager.Session session = requireSession(exchange);
                if ("GET".equals(method)) {
                    String period = WebUtil.queryParams(exchange).get("period");
                    WebUtil.sendJson(exchange, 200, banking.budgets(session.userId(), period));
                    return;
                }
                if ("POST".equals(method) || "PUT".equals(method)) {
                    Map<String, Object> body = WebUtil.readJsonObject(exchange);
                    BigDecimal amt = WebUtil.amount(body, "amount");
                    WebUtil.sendJson(exchange, 200, banking.saveBudget(
                            session.userId(),
                            WebUtil.requiredString(body, "category", "Category"),
                            amt,
                            WebUtil.string(body, "period")
                    ));
                    return;
                }
                throw methodNotAllowed();
            }
            case "/api/contacts" -> {
                SessionManager.Session session = requireSession(exchange);
                if ("GET".equals(method)) {
                    WebUtil.sendJson(exchange, 200, Map.of("ok", true, "contacts", banking.contacts(session.userId())));
                    return;
                }
                if ("POST".equals(method)) {
                    Map<String, Object> body = WebUtil.readJsonObject(exchange);
                    WebUtil.sendJson(exchange, 201, banking.addContact(
                            session.userId(),
                            WebUtil.requiredString(body, "identifier", "Recipient"),
                            WebUtil.string(body, "name")
                    ));
                    return;
                }
                throw methodNotAllowed();
            }
            case "/api/chat" -> {
                requireMethod(method, "GET");
                SessionManager.Session session = requireSession(exchange);
                WebUtil.sendJson(exchange, 200, Map.of("ok", true, "peers", banking.chatPeers(session.userId())));
                return;
            }
        }

        if (path.startsWith("/api/limits/")) {
            requireMethod(method, "DELETE");
            String type = path.substring("/api/limits/".length());
            WebUtil.sendJson(exchange, 200, banking.deleteLimit(requireSession(exchange).userId(), type));
            return;
        }
        if (path.startsWith("/api/budgets/")) {
            requireMethod(method, "DELETE");
            String id = path.substring("/api/budgets/".length());
            String period = WebUtil.queryParams(exchange).get("period");
            WebUtil.sendJson(exchange, 200, banking.deleteBudget(requireSession(exchange).userId(), id, period));
            return;
        }
        if (path.startsWith("/api/contacts/")) {
            requireMethod(method, "DELETE");
            String id = path.substring("/api/contacts/".length());
            WebUtil.sendJson(exchange, 200, banking.deleteContact(requireSession(exchange).userId(), id));
            return;
        }
        if (path.startsWith("/api/chat/messages/")) {
            requireMethod(method, "POST");
            SessionManager.Session session = requireSession(exchange);
            String rest = path.substring("/api/chat/messages/".length());
            int slash = rest.lastIndexOf('/');
            if (slash <= 0) {
                throw new ApiException(404, "Endpoint not found.");
            }
            String messageId = rest.substring(0, slash);
            String action = rest.substring(slash + 1);
            if ("pay".equals(action)) {
                Map<String, Object> body = WebUtil.readJsonObject(exchange);
                WebUtil.sendJson(exchange, 200, banking.payChatRequest(
                        session.userId(),
                        messageId,
                        WebUtil.requiredString(body, "password", "Password"),
                        WebUtil.string(body, "idempotencyKey")
                ));
                return;
            }
            if ("cancel".equals(action)) {
                WebUtil.sendJson(exchange, 200, banking.cancelChatRequest(session.userId(), messageId));
                return;
            }
            throw new ApiException(404, "Endpoint not found.");
        }
        if (path.startsWith("/api/chat/")) {
            SessionManager.Session session = requireSession(exchange);
            String peerId = path.substring("/api/chat/".length());
            if ("GET".equals(method)) {
                WebUtil.sendJson(exchange, 200, banking.chatConversation(session.userId(), peerId));
                return;
            }
            if ("POST".equals(method)) {
                Map<String, Object> body = WebUtil.readJsonObject(exchange);
                WebUtil.sendJson(exchange, 201, banking.sendChatMessage(
                        session.userId(),
                        peerId,
                        WebUtil.requiredString(body, "text", "Message"),
                        WebUtil.amountOrNull(body, "requestAmount")
                ));
                return;
            }
            throw methodNotAllowed();
        }

        if (path.startsWith("/api/transactions/")) {
            requireMethod(method, "GET");
            String id = path.substring("/api/transactions/".length());
            WebUtil.sendJson(exchange, 200, banking.transaction(requireSession(exchange).userId(), id));
            return;
        }
        if (path.startsWith("/api/payment-requests/")) {
            requireMethod(method, "POST");
            SessionManager.Session session = requireSession(exchange);
            String rest = path.substring("/api/payment-requests/".length());
            int slash = rest.lastIndexOf('/');
            if (slash <= 0) {
                throw new ApiException(404, "Endpoint not found.");
            }
            String requestId = rest.substring(0, slash);
            String action = rest.substring(slash + 1);
            if ("accept".equals(action)) {
                Map<String, Object> body = WebUtil.readJsonObject(exchange);
                WebUtil.sendJson(exchange, 200, banking.acceptPaymentRequest(
                        session.userId(),
                        requestId,
                        WebUtil.requiredString(body, "password", "Password"),
                        WebUtil.string(body, "idempotencyKey")
                ));
                return;
            }
            if ("reject".equals(action) || "cancel".equals(action)) {
                WebUtil.sendJson(exchange, 200, banking.rejectPaymentRequest(session.userId(), requestId));
                return;
            }
            throw new ApiException(404, "Endpoint not found.");
        }

        throw new ApiException(404, "Endpoint not found.");
    }

    // ------------------------------------------------------------------
    // Static assets
    // ------------------------------------------------------------------

    private void handleStatic(HttpExchange exchange, String method, String path) throws IOException {
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            WebUtil.sendError(exchange, 405, "Method not allowed.");
            return;
        }
        String relative = path.equals("/") ? "index.html" : path.substring(1);
        if (relative.contains("..") || relative.contains("\\")) {
            WebUtil.sendError(exchange, 400, "Invalid path.");
            return;
        }
        Path file = staticRoot.resolve(relative).normalize();
        if (!file.startsWith(staticRoot)) {
            WebUtil.sendError(exchange, 400, "Invalid path.");
            return;
        }
        if (!Files.isRegularFile(file)) {
            // SPA fallback for client-side routes.
            if (!relative.contains(".")) {
                file = staticRoot.resolve("index.html").normalize();
            }
            if (!Files.isRegularFile(file)) {
                WebUtil.sendError(exchange, 404, "Not found.");
                return;
            }
        }

        String contentType = contentType(file.getFileName().toString());
        byte[] bytes = Files.readAllBytes(file);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        boolean dynamic = name.endsWith(".html") || name.endsWith(".js") || name.endsWith(".css");
        exchange.getResponseHeaders().set("Cache-Control",
                dynamic ? "no-cache, must-revalidate" : "public, max-age=3600");
        exchange.sendResponseHeaders(200, "HEAD".equals(method) ? -1 : bytes.length);
        if (!"HEAD".equals(method)) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
    }

    private static String contentType(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".html")) return "text/html; charset=utf-8";
        if (lower.endsWith(".css")) return "text/css; charset=utf-8";
        if (lower.endsWith(".js")) return "text/javascript; charset=utf-8";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".ico")) return "image/x-icon";
        if (lower.endsWith(".json")) return "application/json; charset=utf-8";
        if (lower.endsWith(".woff2")) return "font/woff2";
        return "application/octet-stream";
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private SessionManager.Session requireSession(HttpExchange exchange) {
        String token = WebUtil.cookie(exchange, SessionManager.COOKIE_NAME);
        Optional<SessionManager.Session> session = sessions.get(token);
        if (session.isEmpty()) {
            throw new ApiException(401, "Your session has expired. Please sign in again.");
        }
        return session.get();
    }

    private static void requireMethod(String method, String expected) {
        if (!expected.equals(method)) {
            throw methodNotAllowed();
        }
    }

    private static ApiException methodNotAllowed() {
        return new ApiException(405, "Method not allowed.");
    }

    private static Map<String, Object> publicUser(User user) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("userId", user.getUserId());
        map.put("fullName", user.getFullName());
        map.put("email", user.getEmail());
        map.put("phone", user.getPhone());
        map.put("accountStatus", user.getAccountStatus());
        return map;
    }

    private static Map<String, Object> publicAccount(Account account) {
        if (account == null) {
            return null;
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("accountId", account.getAccountId());
        map.put("accountNumber", account.getAccountNumber());
        map.put("balance", account.getBalance());
        map.put("currency", account.getCurrency());
        return map;
    }

    private static String env(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static int intEnv(String key, int fallback) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
