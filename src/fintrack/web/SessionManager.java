package fintrack.web;

import fintrack.dao.jdbc.JdbcAccountDao;
import fintrack.dao.jdbc.JdbcSessionDao;
import fintrack.dao.jdbc.JdbcUserDao;
import fintrack.model.Account;
import fintrack.model.AuthSession;
import fintrack.model.User;
import fintrack.util.DatabaseConnection;
import fintrack.util.DbErrorInfo;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Server-side session store.
 *
 * <p>Tokens are random 256-bit values delivered in an HttpOnly, SameSite=Strict
 * cookie. Only the SHA-256 hex digest is persisted to {@code auth_sessions}
 * when MySQL is configured, allowing valid sessions to survive server restarts
 * while keeping raw session tokens out of the database.</p>
 */
public final class SessionManager {

    public static final String COOKIE_NAME = "FT_SESSION";
    public static final int IDLE_TIMEOUT_SECONDS = 1800; // 30 minutes

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final AtomicLong SEQUENCE = new AtomicLong();

    public record Session(
            String token,
            String sessionId,
            String userId,
            String email,
            String fullName,
            String accountId,
            String accountNumber,
            Instant createdAt,
            Instant lastSeen,
            Instant expiresAt
    ) {
        public Session touch(Instant now) {
            return new Session(token, sessionId, userId, email, fullName, accountId, accountNumber,
                    createdAt, now, now.plusSeconds(IDLE_TIMEOUT_SECONDS));
        }

        public boolean isExpired(Instant now) {
            return now.isAfter(expiresAt);
        }
    }

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    public Session create(User user, Account account) {
        String token = newToken();
        Instant now = Instant.now();
        Instant expires = now.plusSeconds(IDLE_TIMEOUT_SECONDS);
        String dbSessionId = null;

        if (DatabaseConnection.isConfigured()) {
            try {
                JdbcSessionDao dao = new JdbcSessionDao();
                String tokenHash = sha256Hex(token);
                AuthSession authSession = new AuthSession(
                        user.getUserId(),
                        tokenHash,
                        "FinTrack Web",
                        LocalDateTime.ofInstant(expires, ZoneOffset.UTC)
                );
                dao.save(authSession);
                dbSessionId = dao.findByTokenHash(tokenHash)
                        .map(AuthSession::getSessionId)
                        .orElse(null);
            } catch (Exception e) {
                // Keep web login resilient if auth_sessions write fails unexpectedly,
                // while recording credential-free diagnostics on the server.
                DbErrorInfo.log("session create", e);
            }
        }

        Session session = new Session(
                token,
                dbSessionId,
                user.getUserId(),
                user.getEmail(),
                user.getFullName(),
                account != null ? account.getAccountId() : null,
                account != null ? account.getAccountNumber() : null,
                now,
                now,
                expires
        );
        sessions.put(token, session);
        return session;
    }

    public Optional<Session> get(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        Instant now = Instant.now();
        Session existing = sessions.get(token);

        if (existing == null && DatabaseConnection.isConfigured()) {
            existing = loadFromDatabase(token, now).orElse(null);
        }
        if (existing == null) {
            return Optional.empty();
        }
        if (existing.isExpired(now)) {
            sessions.remove(token);
            revokeInDatabase(token, existing.sessionId());
            return Optional.empty();
        }

        boolean shouldTouchDb = Duration.between(existing.lastSeen(), now).getSeconds() >= 30;
        Session touched = existing.touch(now);
        sessions.put(token, touched);
        if (shouldTouchDb && DatabaseConnection.isConfigured()) {
            touchInDatabase(token, touched);
        }
        return Optional.of(touched);
    }

    public void invalidate(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        Session removed = sessions.remove(token);
        if (DatabaseConnection.isConfigured()) {
            revokeInDatabase(token, removed != null ? removed.sessionId() : null);
        }
    }

    public void cleanup() {
        Instant now = Instant.now();
        sessions.entrySet().removeIf(entry -> entry.getValue().isExpired(now));
    }

    public int size() {
        cleanup();
        return sessions.size();
    }

    public long idleSecondsRemaining(String token) {
        Session session = sessions.get(token);
        if (session == null) {
            return 0;
        }
        return Math.max(0, Duration.between(Instant.now(), session.expiresAt()).getSeconds());
    }

    private Optional<Session> loadFromDatabase(String token, Instant now) {
        try {
            JdbcSessionDao sessionDao = new JdbcSessionDao();
            String tokenHash = sha256Hex(token);
            Optional<AuthSession> authOpt = sessionDao.findByTokenHash(tokenHash);
            if (authOpt.isEmpty()) {
                return Optional.empty();
            }
            AuthSession auth = authOpt.get();
            LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
            if (auth.getRevokedAt() != null || auth.getExpiresAt() == null || !nowUtc.isBefore(auth.getExpiresAt())) {
                if (auth.getRevokedAt() == null && auth.getSessionId() != null) {
                    sessionDao.revoke(auth.getSessionId());
                }
                return Optional.empty();
            }

            Optional<User> userOpt = new JdbcUserDao().findById(auth.getUserId());
            if (userOpt.isEmpty()) {
                return Optional.empty();
            }
            User user = userOpt.get();
            if (user.getAccountStatus() != null && !"ACTIVE".equalsIgnoreCase(user.getAccountStatus().trim())) {
                sessionDao.revoke(auth.getSessionId());
                return Optional.empty();
            }
            Account account = new JdbcAccountDao().findByUserId(user.getUserId()).orElse(null);

            Instant created = auth.getCreatedAt() != null
                    ? auth.getCreatedAt().toInstant(ZoneOffset.UTC) : now;
            Instant lastSeen = auth.getLastActivity() != null
                    ? auth.getLastActivity().toInstant(ZoneOffset.UTC) : now;
            Instant expires = auth.getExpiresAt().toInstant(ZoneOffset.UTC);

            Session restored = new Session(
                    token,
                    auth.getSessionId(),
                    user.getUserId(),
                    user.getEmail(),
                    user.getFullName(),
                    account != null ? account.getAccountId() : null,
                    account != null ? account.getAccountNumber() : null,
                    created,
                    lastSeen,
                    expires
            );
            sessions.put(token, restored);
            return Optional.of(restored);
        } catch (Exception e) {
            DbErrorInfo.log("session restore", e);
            return Optional.empty();
        }
    }

    private void touchInDatabase(String token, Session touched) {
        try {
            JdbcSessionDao dao = new JdbcSessionDao();
            Optional<AuthSession> existing = dao.findByTokenHash(sha256Hex(token));
            if (existing.isPresent() && existing.get().getRevokedAt() == null) {
                AuthSession auth = existing.get();
                auth.setLastActivity(LocalDateTime.ofInstant(touched.lastSeen(), ZoneOffset.UTC));
                auth.setExpiresAt(LocalDateTime.ofInstant(touched.expiresAt(), ZoneOffset.UTC));
                dao.update(auth);
            }
        } catch (Exception e) {
            DbErrorInfo.log("session touch", e);
        }
    }

    private void revokeInDatabase(String token, String sessionId) {
        try {
            JdbcSessionDao dao = new JdbcSessionDao();
            if (sessionId != null && !sessionId.isBlank()) {
                dao.revoke(sessionId);
                return;
            }
            dao.findByTokenHash(sha256Hex(token))
                    .ifPresent(auth -> dao.revoke(auth.getSessionId()));
        } catch (Exception e) {
            DbErrorInfo.log("session revoke", e);
        }
    }

    static String sha256Hex(String token) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        // Include a monotonic component only to avoid any theoretical collision;
        // the security comes from the 256-bit SecureRandom value.
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes) + "." + SEQUENCE.incrementAndGet();
    }
}
