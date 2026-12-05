package fintrack.dao;

import fintrack.model.Contact;
import java.util.List;
import java.util.Optional;

public interface ContactDao {
    List<Contact> findByOwnerUserId(String ownerUserId);
    Optional<Contact> findById(String contactId);
    void save(Contact contact);
    void delete(String contactId);
}

