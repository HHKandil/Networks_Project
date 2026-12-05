package protocol;

import java.util.UUID;

/**
 * Application-layer message envelope.
 * Persistence fields align with Student 4's Database.saveMessage(...):
 * id, sender, receiver, isGroup, content, timestamp.
 */
public class ChatMessage {
    public static final String LOGIN = "LOGIN";
    public static final String SEND = "SEND";
    public static final String ACK = "ACK";
    public static final String HISTORY_REQUEST = "HISTORY_REQUEST";
    public static final String HISTORY_ITEM = "HISTORY_ITEM";
    public static final String HISTORY_END = "HISTORY_END";
    public static final String USER_LIST = "USER_LIST";
    public static final String GROUP_LIST = "GROUP_LIST";
    public static final String CREATE_GROUP = "CREATE_GROUP";
    public static final String ERROR = "ERROR";

    public String type;
    public String id;
    public String sender;
    public String receiver;
    public boolean isGroup;
    public String content;
    public long timestamp;

    public ChatMessage() {}

    public ChatMessage(String type, String sender, String receiver,
                       boolean isGroup, String content) {
        this(type, UUID.randomUUID().toString(), sender, receiver,
             isGroup, content, System.currentTimeMillis());
    }

    public ChatMessage(String type, String id, String sender, String receiver,
                       boolean isGroup, String content, long timestamp) {
        this.type = type;
        this.id = id;
        this.sender = sender;
        this.receiver = receiver;
        this.isGroup = isGroup;
        this.content = content;
        this.timestamp = timestamp;
    }

    /** ACK carries the original message ID; do not generate a new ID for an ACK. */
    public static ChatMessage acknowledgement(ChatMessage original,
                                                String serverName,
                                                String status) {
        if (original == null || original.id == null || original.id.isBlank()) {
            throw new IllegalArgumentException("Original message and ID are required");
        }
        return new ChatMessage(ACK, original.id, serverName, original.sender,
                original.isGroup, status, System.currentTimeMillis());
    }

    @Override
    public String toString() {
        return "ChatMessage{type='" + type + "', id='" + id
                + "', sender='" + sender + "', receiver='" + receiver
                + "', isGroup=" + isGroup + ", timestamp=" + timestamp + "}";
    }
}
