package fintrack.dao;

import fintrack.model.AuthSession;
import java.util.List;
import java.util.Optional;

/**
 * Data Access Object interface for AuthSession entities.
 * Aligned with MySQL fintrack_new.auth_sessions schema.
 */
public interface SessionDao {
    void save(AuthSession session);
    Optional<AuthSession> findById(String sessionId);
    Optional<AuthSession> findByTokenHash(String tokenHash);
    List<AuthSession> findByUserId(String userId);
    void update(AuthSession session);
    void revoke(String sessionId);
}

