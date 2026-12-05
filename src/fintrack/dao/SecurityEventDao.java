package fintrack.dao;

import fintrack.model.SecurityEvent;
import java.util.List;
import java.util.Optional;

/**
 * Data Access Object interface for SecurityEvent entities.
 * Aligned with MySQL fintrack_new.security_events schema.
 */
public interface SecurityEventDao {
    void save(SecurityEvent event);
    Optional<SecurityEvent> findById(String eventId);
    List<SecurityEvent> findByUserId(String userId);
    List<SecurityEvent> findAll();
}

