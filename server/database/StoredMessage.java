package database;

/**
 * One message row as it is stored in the database.
 * This is a plain data holder used to return chat history to the server.
 */
public class StoredMessage {
    public String id;         // unique message ID (made by the sender, used to block duplicates)
    public String sender;     // username of who sent it
    public String receiver;   // a username (private chat) OR a group name (group chat)
    public boolean isGroup;   // true = receiver is a group name
    public String content;    // the message text
    public long timestamp;    // time sent, in milliseconds

    public StoredMessage(String id, String sender, String receiver,
                         boolean isGroup, String content, long timestamp) {
        this.id = id;
        this.sender = sender;
        this.receiver = receiver;
        this.isGroup = isGroup;
        this.content = content;
        this.timestamp = timestamp;
    }

    @Override
    public String toString() {
        return "[" + timestamp + "] " + sender + " -> " + receiver
                + (isGroup ? " (group)" : "") + ": " + content;
    }
}
