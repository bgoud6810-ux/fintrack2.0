package fintrack.dao;

import fintrack.model.ChatMessage;
import java.util.List;
import java.util.Optional;

public interface ChatDao {
    void save(ChatMessage message);
    List<ChatMessage> findConversation(String userA, String userB);
    Optional<ChatMessage> findById(String messageId);
    void update(ChatMessage message);
}

