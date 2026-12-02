package protocol;

import java.util.Set;
import java.util.UUID;

/** Validation rules shared by both application-layer protocols. */
public final class MessageValidator {
    public static final int MAX_CONTENT = 4000;
    private static final int MAX_SENDER = 32;
    private static final int MAX_RECEIVER = 64;
    private static final Set<String> TYPES = Set.of(
            ChatMessage.LOGIN, ChatMessage.SEND, ChatMessage.ACK,
            ChatMessage.HISTORY_REQUEST, ChatMessage.HISTORY_ITEM,
            ChatMessage.HISTORY_END, ChatMessage.USER_LIST,
            ChatMessage.GROUP_LIST, ChatMessage.CREATE_GROUP,
            ChatMessage.ERROR
    );

    private MessageValidator() {}

    public static void validate(ChatMessage m) {
        if (m == null) throw new IllegalArgumentException("Message is null");
        if (m.type == null || !TYPES.contains(m.type))
            throw new IllegalArgumentException("Unknown or missing message type");
        if (m.id == null || m.id.isBlank() || m.id.length() > 80)
            throw new IllegalArgumentException("Missing or invalid message ID");
        if (m.sender == null || m.sender.isBlank() || m.sender.length() > MAX_SENDER)
            throw new IllegalArgumentException("Missing or invalid sender");
        if (m.receiver == null) m.receiver = "";
        if (m.receiver.length() > MAX_RECEIVER)
            throw new IllegalArgumentException("Receiver is too long");
        if (m.content == null) m.content = "";
        if (m.content.length() > MAX_CONTENT)
            throw new IllegalArgumentException("Message content exceeds 4000 characters");
        if (m.timestamp <= 0)
            throw new IllegalArgumentException("Timestamp must be positive");

        switch (m.type) {
            case ChatMessage.LOGIN -> {
                if (!m.sender.matches("[A-Za-z0-9_]{2,20}"))
                    throw new IllegalArgumentException(
                            "Username must be 2-20 letters, numbers or underscores");
            }
            case ChatMessage.SEND -> {
                if (m.receiver.isBlank())
                    throw new IllegalArgumentException("Recipient is required");
                if (m.content.isBlank())
                    throw new IllegalArgumentException("Message cannot be empty");
            }
            case ChatMessage.ACK -> {
                try { UUID.fromString(m.id); }
                catch (IllegalArgumentException ex) {
                    throw new IllegalArgumentException("ACK must reference a UUID message ID");
                }
            }
            case ChatMessage.CREATE_GROUP -> {
                if (m.content.isBlank())
                    throw new IllegalArgumentException("Group details are required");
            }
            default -> { }
        }
    }

    public static String newMessageId() {
        return UUID.randomUUID().toString();
    }
}
