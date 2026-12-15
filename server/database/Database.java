package database;

import java.sql.*;
import java.util.*;

/** SQLite persistence for accounts, messages, delivery acknowledgements and groups. */
public class Database implements AutoCloseable {
    private final Connection conn;
    public Database(String fileName) throws SQLException {
        conn = DriverManager.getConnection("jdbc:sqlite:" + fileName);
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA foreign_keys=ON");
            st.execute("CREATE TABLE IF NOT EXISTS users (username TEXT PRIMARY KEY, password_hash TEXT NOT NULL DEFAULT '', gender TEXT NOT NULL DEFAULT 'm')");
            st.execute("CREATE TABLE IF NOT EXISTS messages (id TEXT PRIMARY KEY, sender TEXT NOT NULL, receiver TEXT NOT NULL, is_group INTEGER NOT NULL, content TEXT NOT NULL, timestamp INTEGER NOT NULL)");
            st.execute("CREATE TABLE IF NOT EXISTS pending_delivery (message_id TEXT NOT NULL, username TEXT NOT NULL, PRIMARY KEY(message_id,username))");
            st.execute("CREATE TABLE IF NOT EXISTS message_receipts (message_id TEXT NOT NULL, username TEXT NOT NULL, delivered INTEGER NOT NULL DEFAULT 0, read_at INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(message_id,username))");
            st.execute("CREATE TABLE IF NOT EXISTS client_dedup (sender TEXT NOT NULL, client_id TEXT NOT NULL, server_id TEXT NOT NULL, PRIMARY KEY(sender,client_id))");
            st.execute("CREATE TABLE IF NOT EXISTS groups (name TEXT PRIMARY KEY, creator TEXT NOT NULL)");
            st.execute("CREATE TABLE IF NOT EXISTS group_members (group_name TEXT NOT NULL, username TEXT NOT NULL, PRIMARY KEY(group_name,username))");
        }
        // Migrate databases created by the earlier team version.
        ensureColumn("users", "password_hash", "TEXT NOT NULL DEFAULT ''");
        ensureColumn("users", "gender", "TEXT NOT NULL DEFAULT 'm'");
    }
    private void ensureColumn(String table, String col, String def) throws SQLException {
        boolean found=false;
        try (Statement s=conn.createStatement(); ResultSet r=s.executeQuery("PRAGMA table_info("+table+")")) {
            while(r.next()) if(col.equalsIgnoreCase(r.getString("name"))) found=true;
        }
        if(!found) try(Statement s=conn.createStatement()){s.execute("ALTER TABLE "+table+" ADD COLUMN "+col+" "+def);}
    }

    /** Compatibility helper for the original Student 4 manual test. */
    public synchronized void addUser(String username) throws SQLException {
        try(PreparedStatement p=conn.prepareStatement("INSERT OR IGNORE INTO users(username,password_hash,gender) VALUES(?,'','m')")){p.setString(1,username);p.executeUpdate();}
    }
    public synchronized boolean createGroup(String name,String creator) throws SQLException {
        return createGroup(name,creator,Collections.emptyList());
    }
    public synchronized void addMember(String group,String username) throws SQLException {
        try(PreparedStatement p=conn.prepareStatement("INSERT OR IGNORE INTO group_members(group_name,username) VALUES(?,?)")){p.setString(1,group);p.setString(2,username);p.executeUpdate();}
    }

    public synchronized boolean registerUser(String username,String hash,String gender) throws SQLException {
        try(PreparedStatement p=conn.prepareStatement("INSERT OR IGNORE INTO users(username,password_hash,gender) VALUES(?,?,?)")){
            p.setString(1,username);p.setString(2,hash);p.setString(3,gender);return p.executeUpdate()==1;
        }
    }
    public synchronized boolean verifyUser(String username,String password) throws SQLException {
        try(PreparedStatement p=conn.prepareStatement("SELECT password_hash FROM users WHERE username=?")){
            p.setString(1,username);try(ResultSet r=p.executeQuery()){
                if(!r.next())return false;
                String stored=r.getString(1);String[] parts=stored.split(":",2);if(parts.length!=2)return false;
                try {
                    byte[] salt=Base64.getDecoder().decode(parts[0]);
                    javax.crypto.spec.PBEKeySpec spec=new javax.crypto.spec.PBEKeySpec(password.toCharArray(),salt,120000,256);
                    byte[] actual=javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
                    byte[] expected=Base64.getDecoder().decode(parts[1]);
                    return java.security.MessageDigest.isEqual(actual,expected);
                } catch(Exception ex){return false;}
            }
        }
    }
    public synchronized boolean userExists(String u) throws SQLException {
        try(PreparedStatement p=conn.prepareStatement("SELECT 1 FROM users WHERE username=?")){p.setString(1,u);try(ResultSet r=p.executeQuery()){return r.next();}}
    }
    public synchronized String genderOf(String u) throws SQLException {
        try(PreparedStatement p=conn.prepareStatement("SELECT gender FROM users WHERE username=?")){p.setString(1,u);try(ResultSet r=p.executeQuery()){return r.next()?r.getString(1):"m";}}
    }
    public synchronized List<String> allUsers() throws SQLException {
        List<String> a=new ArrayList<>();try(Statement s=conn.createStatement();ResultSet r=s.executeQuery("SELECT username FROM users ORDER BY username")){while(r.next())a.add(r.getString(1));}return a;
    }
    public synchronized boolean saveMessage(String id,String sender,String receiver,boolean group,String content,long ts) throws SQLException {
        try(PreparedStatement p=conn.prepareStatement("INSERT OR IGNORE INTO messages VALUES(?,?,?,?,?,?)")){
            p.setString(1,id);p.setString(2,sender);p.setString(3,receiver);p.setInt(4,group?1:0);p.setString(5,content);p.setLong(6,ts);return p.executeUpdate()==1;
        }
    }
    public synchronized String findClientMessage(String sender,String clientId) throws SQLException {
        try(PreparedStatement p=conn.prepareStatement("SELECT server_id FROM client_dedup WHERE sender=? AND client_id=?")){p.setString(1,sender);p.setString(2,clientId);try(ResultSet r=p.executeQuery()){return r.next()?r.getString(1):null;}}
    }
    public synchronized void rememberClientMessage(String sender,String clientId,String serverId) throws SQLException {
        try(PreparedStatement p=conn.prepareStatement("INSERT OR IGNORE INTO client_dedup(sender,client_id,server_id) VALUES(?,?,?)")){p.setString(1,sender);p.setString(2,clientId);p.setString(3,serverId);p.executeUpdate();}
    }
    public synchronized void addReceipt(String id,String user) throws SQLException {
        try(PreparedStatement p=conn.prepareStatement("INSERT OR IGNORE INTO message_receipts(message_id,username,delivered,read_at) VALUES(?,?,0,0)")){p.setString(1,id);p.setString(2,user);p.executeUpdate();}
    }
    public synchronized String markDelivered(String id,String user) throws SQLException {
        try(PreparedStatement p=conn.prepareStatement("UPDATE message_receipts SET delivered=1 WHERE message_id=? AND username=?")){p.setString(1,id);p.setString(2,user);p.executeUpdate();}
        try(PreparedStatement p=conn.prepareStatement("SELECT sender FROM messages WHERE id=?")){p.setString(1,id);try(ResultSet r=p.executeQuery()){return r.next()?r.getString(1):null;}}
    }
    public synchronized String markRead(String id,String user) throws SQLException {
        try(PreparedStatement p=conn.prepareStatement("UPDATE message_receipts SET delivered=1,read_at=? WHERE message_id=? AND username=?")){p.setLong(1,System.currentTimeMillis());p.setString(2,id);p.setString(3,user);p.executeUpdate();}
        try(PreparedStatement p=conn.prepareStatement("SELECT sender FROM messages WHERE id=?")){p.setString(1,id);try(ResultSet r=p.executeQuery()){return r.next()?r.getString(1):null;}}
    }
    public synchronized boolean isRecipient(String id,String user) throws SQLException {
        try(PreparedStatement p=conn.prepareStatement("SELECT 1 FROM message_receipts WHERE message_id=? AND username=?")){p.setString(1,id);p.setString(2,user);try(ResultSet r=p.executeQuery()){return r.next();}}
    }
    public synchronized void addPending(String id,String user) throws SQLException {
        try(PreparedStatement p=conn.prepareStatement("INSERT OR IGNORE INTO pending_delivery VALUES(?,?)")){p.setString(1,id);p.setString(2,user);p.executeUpdate();}
    }
    public synchronized List<StoredMessage> getPending(String user) throws SQLException {
        List<StoredMessage> a=new ArrayList<>();
        try(PreparedStatement p=conn.prepareStatement("SELECT m.* FROM messages m JOIN pending_delivery d ON d.message_id=m.id WHERE d.username=? ORDER BY m.timestamp,m.id")){
            p.setString(1,user);try(ResultSet r=p.executeQuery()){while(r.next())a.add(new StoredMessage(r.getString("id"),r.getString("sender"),r.getString("receiver"),r.getInt("is_group")==1,r.getString("content"),r.getLong("timestamp")));}
        }return a;
    }
    public synchronized void acknowledge(String id,String user) throws SQLException {
        try(PreparedStatement p=conn.prepareStatement("DELETE FROM pending_delivery WHERE message_id=? AND username=?")){p.setString(1,id);p.setString(2,user);p.executeUpdate();}
    }
    public synchronized boolean createGroup(String name,String creator,List<String> members) throws SQLException {
        conn.setAutoCommit(false);
        try {
            try(PreparedStatement p=conn.prepareStatement("INSERT OR IGNORE INTO groups(name,creator) VALUES(?,?)")){p.setString(1,name);p.setString(2,creator);if(p.executeUpdate()!=1){conn.rollback();return false;}}
            Set<String> all=new LinkedHashSet<>(members);all.add(creator);
            try(PreparedStatement p=conn.prepareStatement("INSERT OR IGNORE INTO group_members(group_name,username) VALUES(?,?)")){
                for(String u:all){if(!userExists(u))throw new SQLException("Unknown group member: "+u);p.setString(1,name);p.setString(2,u);p.addBatch();}p.executeBatch();
            }
            conn.commit();return true;
        } catch(Exception e){conn.rollback();if(e instanceof SQLException)throw (SQLException)e;throw new SQLException(e);}
        finally{conn.setAutoCommit(true);}
    }
    public synchronized List<String> getGroupMembers(String name) throws SQLException {
        List<String>a=new ArrayList<>();try(PreparedStatement p=conn.prepareStatement("SELECT username FROM group_members WHERE group_name=? ORDER BY username")){p.setString(1,name);try(ResultSet r=p.executeQuery()){while(r.next())a.add(r.getString(1));}}return a;
    }
    public synchronized List<String> getGroupsOf(String user) throws SQLException {
        List<String>a=new ArrayList<>();try(PreparedStatement p=conn.prepareStatement("SELECT group_name FROM group_members WHERE username=? ORDER BY group_name")){p.setString(1,user);try(ResultSet r=p.executeQuery()){while(r.next())a.add(r.getString(1));}}return a;
    }
    public synchronized int countPending() throws SQLException {
        try(Statement s=conn.createStatement();ResultSet r=s.executeQuery("SELECT COUNT(*) FROM pending_delivery")){return r.next()?r.getInt(1):0;}
    }
    public synchronized boolean isMember(String group,String user) throws SQLException {return getGroupMembers(group).contains(user);}
    public synchronized List<StoredMessage> getHistory(String username) throws SQLException {
        List<StoredMessage> a=new ArrayList<>();
        try(PreparedStatement p=conn.prepareStatement("SELECT * FROM messages WHERE sender=? OR (is_group=0 AND receiver=?) OR (is_group=1 AND receiver IN (SELECT group_name FROM group_members WHERE username=?)) ORDER BY timestamp,id")){
            p.setString(1,username);p.setString(2,username);p.setString(3,username);try(ResultSet r=p.executeQuery()){while(r.next())a.add(new StoredMessage(r.getString("id"),r.getString("sender"),r.getString("receiver"),r.getInt("is_group")==1,r.getString("content"),r.getLong("timestamp")));}
        }return a;
    }
    @Override public synchronized void close() throws SQLException {conn.close();}
}
