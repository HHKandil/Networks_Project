package database;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Database layer of the chat server (SQLite).
 *
 * What it does:
 *  - saves every message so nothing is lost if the receiver is offline
 *  - gives back a user's chat history when they (re)connect
 *  - blocks duplicate messages (same message ID is never stored twice)
 *  - stores users, groups and group members (group chat feature)
 *
 * All methods are "synchronized" because every client runs in its own thread,
 * and we only want one thread using the database connection at a time.
 */
public class Database {

    private Connection conn;

    /** Opens (or creates) the database file and makes the tables if they don't exist. */
    public Database(String fileName) throws SQLException {
        conn = DriverManager.getConnection("jdbc:sqlite:" + fileName);
        createTables();
    }

    private void createTables() throws SQLException {
        Statement st = conn.createStatement();

        // Every username that has ever logged in
        st.execute("CREATE TABLE IF NOT EXISTS users ("
                + "username TEXT PRIMARY KEY)");

        // id is the PRIMARY KEY -> the same message can never be saved twice
        st.execute("CREATE TABLE IF NOT EXISTS messages ("
                + "id TEXT PRIMARY KEY, "
                + "sender TEXT, "
                + "receiver TEXT, "       // username or group name
                + "is_group INTEGER, "    // 0 = private, 1 = group
                + "content TEXT, "
                + "timestamp INTEGER)");

        st.execute("CREATE TABLE IF NOT EXISTS groups ("
                + "name TEXT PRIMARY KEY, "
                + "creator TEXT)");

        // (group_name, username) is the key -> a user can't be added to a group twice
        st.execute("CREATE TABLE IF NOT EXISTS group_members ("
                + "group_name TEXT, "
                + "username TEXT, "
                + "PRIMARY KEY (group_name, username))");

        st.close();
    }

    // ---------------------------------------------------------------- users

    /** Registers a user. Does nothing if the user already exists. */
    public synchronized void addUser(String username) throws SQLException {
        PreparedStatement ps = conn.prepareStatement(
                "INSERT OR IGNORE INTO users (username) VALUES (?)");
        ps.setString(1, username);
        ps.executeUpdate();
        ps.close();
    }

    // ------------------------------------------------------------- messages

    /**
     * Saves a message.
     * Returns true if it was new, false if this message ID was already saved (duplicate).
     * The server can use the return value to avoid forwarding a duplicate.
     */
    public synchronized boolean saveMessage(String id, String sender, String receiver,
                                            boolean isGroup, String content, long timestamp)
            throws SQLException {
        // INSERT OR IGNORE: if the id already exists, SQLite skips the insert
        PreparedStatement ps = conn.prepareStatement(
                "INSERT OR IGNORE INTO messages (id, sender, receiver, is_group, content, timestamp) "
                        + "VALUES (?, ?, ?, ?, ?, ?)");
        ps.setString(1, id);
        ps.setString(2, sender);
        ps.setString(3, receiver);
        ps.setInt(4, isGroup ? 1 : 0);
        ps.setString(5, content);
        ps.setLong(6, timestamp);
        int rowsAdded = ps.executeUpdate();   // 1 = saved, 0 = duplicate
        ps.close();
        return rowsAdded == 1;
    }

    /**
     * Returns every message this user should see, oldest first:
     *  - messages they sent
     *  - private messages sent to them
     *  - messages in groups they are a member of
     * Call this when a user connects / reconnects to sync their chats.
     */
    public synchronized List<StoredMessage> getHistory(String username) throws SQLException {
        PreparedStatement ps = conn.prepareStatement(
                "SELECT * FROM messages WHERE "
                        + "sender = ? "
                        + "OR (is_group = 0 AND receiver = ?) "
                        + "OR (is_group = 1 AND receiver IN "
                        + "    (SELECT group_name FROM group_members WHERE username = ?)) "
                        + "ORDER BY timestamp");
        ps.setString(1, username);
        ps.setString(2, username);
        ps.setString(3, username);

        List<StoredMessage> list = new ArrayList<>();
        ResultSet rs = ps.executeQuery();
        while (rs.next()) {
            list.add(new StoredMessage(
                    rs.getString("id"),
                    rs.getString("sender"),
                    rs.getString("receiver"),
                    rs.getInt("is_group") == 1,
                    rs.getString("content"),
                    rs.getLong("timestamp")));
        }
        rs.close();
        ps.close();
        return list;
    }

    // --------------------------------------------------------------- groups

    /**
     * Creates a group and adds the creator as its first member.
     * Returns false if a group with this name already exists.
     */
    public synchronized boolean createGroup(String groupName, String creator) throws SQLException {
        PreparedStatement ps = conn.prepareStatement(
                "INSERT OR IGNORE INTO groups (name, creator) VALUES (?, ?)");
        ps.setString(1, groupName);
        ps.setString(2, creator);
        int rowsAdded = ps.executeUpdate();
        ps.close();

        if (rowsAdded == 0) {
            return false; // name already taken
        }
        addMember(groupName, creator);
        return true;
    }

    /** Adds a user to a group. Does nothing if they are already a member. */
    public synchronized void addMember(String groupName, String username) throws SQLException {
        PreparedStatement ps = conn.prepareStatement(
                "INSERT OR IGNORE INTO group_members (group_name, username) VALUES (?, ?)");
        ps.setString(1, groupName);
        ps.setString(2, username);
        ps.executeUpdate();
        ps.close();
    }

    /** Usernames in a group. The server uses this to know who receives a group message. */
    public synchronized List<String> getGroupMembers(String groupName) throws SQLException {
        PreparedStatement ps = conn.prepareStatement(
                "SELECT username FROM group_members WHERE group_name = ?");
        ps.setString(1, groupName);
        return readColumn(ps);
    }

    /** Group names a user belongs to. Used to show the user's groups in the UI. */
    public synchronized List<String> getGroupsOf(String username) throws SQLException {
        PreparedStatement ps = conn.prepareStatement(
                "SELECT group_name FROM group_members WHERE username = ?");
        ps.setString(1, username);
        return readColumn(ps);
    }

    // -------------------------------------------------------------- helpers

    /** Runs a query that returns one text column and puts the values in a list. */
    private List<String> readColumn(PreparedStatement ps) throws SQLException {
        List<String> list = new ArrayList<>();
        ResultSet rs = ps.executeQuery();
        while (rs.next()) {
            list.add(rs.getString(1));
        }
        rs.close();
        ps.close();
        return list;
    }

    public synchronized void close() throws SQLException {
        conn.close();
    }
}
