package fintrack.web;

import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Small HTTP/JSON helpers shared by the FinTrack web server.
 */
public final class WebUtil {

    public static final String CSRF_HEADER = "X-FinTrack-CSRF";
    public static final String CSRF_VALUE = "1";
    private static final int MAX_BODY_BYTES = 1_048_576;

    private WebUtil() {
    }

    public static String readBody(HttpExchange exchange) throws IOException {
        try (InputStream in = exchange.getRequestBody()) {
            byte[] data = in.readNBytes(MAX_BODY_BYTES + 1);
            if (data.length > MAX_BODY_BYTES) {
                throw new ApiException(413, "Request body is too large.");
            }
            return new String(data, StandardCharsets.UTF_8);
        }
    }

    public static Map<String, Object> readJsonObject(HttpExchange exchange) throws IOException {
        String body = readBody(exchange).trim();
        if (body.isEmpty()) {
            return new HashMap<>();
        }
        try {
            return Json.parseObject(body);
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, "Malformed JSON request body.");
        }
    }

    public static void sendJson(HttpExchange exchange, int status, Object payload) throws IOException {
        byte[] bytes = Json.write(payload).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("Referrer-Policy", "no-referrer");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    public static void sendError(HttpExchange exchange, int status, String message) throws IOException {
        Map<String, Object> body = new HashMap<>();
        body.put("ok", false);
        body.put("error", message);
        sendJson(exchange, status, body);
    }

    public static void sendNoContent(HttpExchange exchange) throws IOException {
        exchange.sendResponseHeaders(204, -1);
        exchange.close();
    }

    public static boolean hasCsrfHeader(HttpExchange exchange) {
        String value = exchange.getRequestHeaders().getFirst(CSRF_HEADER);
        return CSRF_VALUE.equals(value);
    }

    public static String cookie(HttpExchange exchange, String name) {
        String header = exchange.getRequestHeaders().getFirst("Cookie");
        if (header == null || header.isBlank()) {
            return null;
        }
        for (String part : header.split(";")) {
            String trimmed = part.trim();
            int eq = trimmed.indexOf('=');
            if (eq > 0 && trimmed.substring(0, eq).equals(name)) {
                return trimmed.substring(eq + 1);
            }
        }
        return null;
    }

    public static String sessionCookie(String token, int maxAgeSeconds) {
        return SessionManager.COOKIE_NAME + "=" + token
                + "; Path=/; HttpOnly; SameSite=Strict; Max-Age=" + maxAgeSeconds;
    }

    public static String clearSessionCookie() {
        return SessionManager.COOKIE_NAME + "=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0";
    }

    public static Map<String, String> queryParams(HttpExchange exchange) {
        Map<String, String> params = new HashMap<>();
        String raw = exchange.getRequestURI().getRawQuery();
        if (raw == null || raw.isEmpty()) {
            return params;
        }
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            String key = eq >= 0 ? pair.substring(0, eq) : pair;
            String value = eq >= 0 ? pair.substring(eq + 1) : "";
            params.put(decode(key), decode(value));
        }
        return params;
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return value;
        }
    }

    public static String string(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof String s) {
            String trimmed = s.trim();
            return trimmed.isEmpty() ? null : trimmed;
        }
        return String.valueOf(value).trim();
    }

    public static String requiredString(Map<String, Object> body, String key, String label) {
        String value = string(body, key);
        if (value == null) {
            throw new ApiException(400, label + " is required.");
        }
        return value;
    }

    public static BigDecimal amount(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (value == null) {
            throw new ApiException(400, "Amount is required.");
        }
        BigDecimal amount;
        try {
            if (value instanceof Number n) {
                amount = new BigDecimal(n.toString());
            } else {
                String raw = String.valueOf(value).trim().replace(",", "").replace("₹", "");
                amount = new BigDecimal(raw);
            }
        } catch (NumberFormatException e) {
            throw new ApiException(400, "Amount must be a valid number.");
        }
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(400, "Amount must be greater than zero.");
        }
        if (amount.scale() > 2) {
            throw new ApiException(400, "Amount cannot have more than two decimal places.");
        }
        if (amount.compareTo(new BigDecimal("10000000")) > 0) {
            throw new ApiException(400, "Amount exceeds the per-transaction limit.");
        }
        return amount.setScale(2, java.math.RoundingMode.UNNECESSARY);
    }

    public static BigDecimal amountOrNull(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (value == null || String.valueOf(value).isBlank()) {
            return null;
        }
        return amount(body, key);
    }

    public static String clientIp(HttpExchange exchange) {
        String forwarded = exchange.getRequestHeaders().getFirst("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            return (comma >= 0 ? forwarded.substring(0, comma) : forwarded).trim();
        }
        return exchange.getRemoteAddress().getAddress().getHostAddress();
    }

    public static long positiveId(String raw, String label) {
        if (raw == null || raw.isBlank()) {
            throw new ApiException(400, label + " is required.");
        }
        try {
            long val = Long.parseLong(raw.trim());
            if (val <= 0) {
                throw new ApiException(400, label + " must be a positive identifier.");
            }
            return val;
        } catch (NumberFormatException e) {
            throw new ApiException(400, "Invalid " + label + ".");
        }
    }

    public static void addSecurityHeaders(HttpExchange exchange) {
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("X-Frame-Options", "DENY");
        exchange.getResponseHeaders().set("Referrer-Policy", "no-referrer");
        exchange.getResponseHeaders().set("Permissions-Policy", "geolocation=(), microphone=(), camera=()");
        exchange.getResponseHeaders().set("Content-Security-Policy",
                "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; " +
                "img-src 'self' data:; frame-ancestors 'none'; base-uri 'self'; form-action 'self'");
    }
}
