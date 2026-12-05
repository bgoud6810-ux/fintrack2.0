package fintrack.dao.jdbc;

import fintrack.dao.ContactDao;
import fintrack.model.Contact;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * JDBC implementation of ContactDao aligned with MySQL fintrack_new.contacts schema:
 * - contact_id BIGINT AUTO_INCREMENT PRIMARY KEY
 * - owner_user_id BIGINT NOT NULL (FK to users.user_id)
 * - contact_user_id BIGINT NOT NULL (FK to users.user_id)
 * - name VARCHAR(120) NOT NULL
 * - mobile_number VARCHAR(15) NOT NULL
 * - payment_id VARCHAR(64) NOT NULL
 * - avatar_color VARCHAR(16) NOT NULL DEFAULT '#6C5CE7'
 */
public class JdbcContactDao implements ContactDao {

    private static final String SELECT_COLUMNS =
            "contact_id, owner_user_id, contact_user_id, name, mobile_number, payment_id, avatar_color";

    private final ConnectionSupplier connectionSupplier;

    public JdbcContactDao() {
        this(DatabaseConnectionFactory::getConnection);
    }

    public JdbcContactDao(ConnectionSupplier connectionSupplier) {
        if (connectionSupplier == null) {
            throw new IllegalArgumentException("ConnectionSupplier cannot be null");
        }
        this.connectionSupplier = connectionSupplier;
    }

    private static void validateContact(Contact contact) {
        if (contact == null) {
            throw new IllegalArgumentException("Contact cannot be null.");
        }
        long ownerId = IdConverter.toLong(contact.getOwnerUserId(), "owner_user_id");
        long contactUserId = IdConverter.toLong(contact.getContactUserId(), "contact_user_id");
        if (ownerId == contactUserId) {
            throw new IllegalArgumentException("Cannot add yourself as a contact.");
        }
        if (contact.getName() == null || contact.getName().trim().isEmpty()) {
            throw new IllegalArgumentException("Contact name cannot be null or empty.");
        }
        if (contact.getName().trim().length() > 120) {
            throw new IllegalArgumentException("Contact name exceeds maximum length of 120 characters.");
        }
        if (contact.getPaymentId() == null || contact.getPaymentId().trim().isEmpty()) {
            throw new IllegalArgumentException("Contact payment_id cannot be null or empty.");
        }
    }

    @Override
    public List<Contact> findByOwnerUserId(String ownerUserId) {
        Long ownerId = IdConverter.toNullableLong(ownerUserId, "owner_user_id");
        if (ownerId == null) {
            return Collections.emptyList();
        }

        String sql = "SELECT " + SELECT_COLUMNS + " FROM contacts WHERE owner_user_id = ? ORDER BY name ASC, contact_id ASC";
        List<Contact> list = new ArrayList<>();

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, ownerId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findByOwnerUserId for user ID " + ownerUserId + ": " + e.getMessage(), e);
        }
        return list;
    }

    @Override
    public Optional<Contact> findById(String contactId) {
        Long id = IdConverter.toNullableLong(contactId, "contact_id");
        if (id == null) {
            return Optional.empty();
        }

        String sql = "SELECT " + SELECT_COLUMNS + " FROM contacts WHERE contact_id = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error executing findById for contact ID " + contactId + ": " + e.getMessage(), e);
        }
        return Optional.empty();
    }

    @Override
    public void save(Contact contact) {
        validateContact(contact);
        long ownerId = IdConverter.toLong(contact.getOwnerUserId(), "owner_user_id");
        long contactUserId = IdConverter.toLong(contact.getContactUserId(), "contact_user_id");
        String mobile = contact.getMobileNumber() != null ? contact.getMobileNumber().trim() : "";
        String paymentId = contact.getPaymentId().trim();
        if (paymentId.length() > 64) {
            paymentId = paymentId.substring(0, 64);
        }
        if (mobile.length() > 15) {
            mobile = mobile.substring(0, 15);
        }
        String avatarColor = (contact.getAvatarColor() != null && !contact.getAvatarColor().trim().isEmpty())
                ? contact.getAvatarColor().trim() : "#6C5CE7";

        String sql = "INSERT INTO contacts (owner_user_id, contact_user_id, name, mobile_number, payment_id, avatar_color) " +
                     "VALUES (?, ?, ?, ?, ?, ?)";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setLong(1, ownerId);
            ps.setLong(2, contactUserId);
            ps.setString(3, contact.getName().trim());
            ps.setString(4, mobile);
            ps.setString(5, paymentId);
            ps.setString(6, avatarColor);

            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    keys.getLong(1);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Error saving contact: " + e.getMessage(), e);
        }
    }

    @Override
    public void delete(String contactId) {
        Long id = IdConverter.toNullableLong(contactId, "contact_id");
        if (id == null) {
            return;
        }

        String sql = "DELETE FROM contacts WHERE contact_id = ?";

        try (Connection conn = connectionSupplier.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setLong(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Error deleting contact ID " + contactId + ": " + e.getMessage(), e);
        }
    }

    private Contact mapRow(ResultSet rs) throws SQLException {
        long contactId = rs.getLong("contact_id");
        long ownerUserId = rs.getLong("owner_user_id");
        long contactUserId = rs.getLong("contact_user_id");
        String name = rs.getString("name");
        String mobileNumber = rs.getString("mobile_number");
        String paymentId = rs.getString("payment_id");
        String avatarColor = rs.getString("avatar_color");

        return new Contact(
                IdConverter.toString(contactId),
                IdConverter.toString(ownerUserId),
                IdConverter.toString(contactUserId),
                name,
                mobileNumber,
                paymentId,
                avatarColor
        );
    }
}
