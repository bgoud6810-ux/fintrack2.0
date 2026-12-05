package fintrack.dao;

import fintrack.model.User;
import java.util.List;
import java.util.Optional;

/**
 * Data Access Object interface for User entities.
 * Aligned with MySQL fintrack_new.users schema.
 */
public interface UserDao {
    Optional<User> findById(String userId);
    Optional<User> findByEmail(String email);
    Optional<User> findByPaymentId(String paymentId);
    Optional<User> findByMobileNumber(String mobileNumber);
    List<User> findAll();
    void save(User user);
    void update(User user);
}
