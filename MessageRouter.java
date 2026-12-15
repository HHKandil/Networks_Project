import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import database.Database;
import database.StoredMessage;

final class MessageRouter {
    private static final class UserState {
        final String name; ClientHandler session;
        final Map<String,Long> sentIds=Collections.synchronizedMap(new LinkedHashMap<String,Long>() {
            protected boolean removeEldestEntry(Map.Entry<String,Long> e){return size()>10000;}
        });
        UserState(String n){name=n;}
    }
    private final Map<String,UserState> users=new ConcurrentHashMap<>();
    private final AtomicLong ids=new AtomicLong(System.currentTimeMillis());
    private final ServerStats stats; final Database db;
    MessageRouter(ServerStats stats,Database db){this.stats=stats;this.db=db;try{for(String u:db.allUsers())users.put(u,new UserState(u));}catch(Exception e){throw new RuntimeException(e);}}
    void login(ClientHandler h,String name) {
        UserState u=users.computeIfAbsent(name,UserState::new); ClientHandler old;
        synchronized(u){old=u.session;u.session=h;h.username=name;h.send("OK LOGIN "+name);
            try {
                for(String g:db.getGroupsOf(name)) h.send("GROUP "+b64(g)+" "+b64(String.join(",",db.getGroupMembers(g))));
                for(StoredMessage m:db.getPending(name)) {
                    h.send(wire(m.id,m.sender,m.receiver,m.isGroup,m.timestamp,m.content));
                    stats.messagesDelivered.incrementAndGet();   // offline message handed over at login
                }
            }catch(Exception e){h.send("ERR DATABASE_HISTORY_FAILED");}
        }
        // Sent AFTER releasing this user's lock: userList() locks every user, and doing that while
        // holding our own lock deadlocked the server when two users logged in at the same moment.
        sendUsers(h);
        if(old!=null&&old!=h)old.kick("replaced by another login");
        broadcast("PRESENCE "+b64(name)+" online",name);
    }
    void logout(ClientHandler h){if(h.username==null)return;UserState u=users.get(h.username);boolean current=false;synchronized(u){if(u.session==h){u.session=null;current=true;}}if(current)broadcast("PRESENCE "+b64(h.username)+" offline",h.username);}
    void route(ClientHandler sender,String clientId,String target,boolean group,String text){
        UserState from=users.get(sender.username);Long old=from.sentIds.get(clientId);if(old!=null){sender.send("SENT "+clientId+" "+old);return;}
        try { String persisted=db.findClientMessage(sender.username,clientId); if(persisted!=null){from.sentIds.put(clientId,Long.parseLong(persisted));sender.send("SENT "+clientId+" "+persisted);return;} } catch(Exception e){sender.send("ERR "+clientId+" DATABASE_ERROR");return;}
        try {
            List<String> recipients;
            if(group){if(!db.isMember(target,sender.username)){sender.send("ERR "+clientId+" NOT_GROUP_MEMBER");return;}recipients=db.getGroupMembers(target);}
            else {if(!db.userExists(target)){sender.send("ERR "+clientId+" UNKNOWN_USER");return;}recipients=List.of(target);}
            long id=ids.incrementAndGet(),ts=System.currentTimeMillis();String sid=Long.toString(id);
            if(!db.saveMessage(sid,sender.username,target,group,text,ts)){sender.send("SENT "+clientId+" "+sid);return;}
            db.rememberClientMessage(sender.username,clientId,sid);
            for(String recipient:recipients){if(!recipient.equals(sender.username)){db.addPending(sid,recipient);db.addReceipt(sid,recipient);}}
            from.sentIds.put(clientId,id);stats.messagesReceived.incrementAndGet();
            for(String recipient:recipients){if(recipient.equals(sender.username))continue;UserState u=users.computeIfAbsent(recipient,UserState::new);ClientHandler s;synchronized(u){s=u.session;if(s!=null){s.send(wire(sid,sender.username,target,group,ts,text));stats.messagesDelivered.incrementAndGet();}}}
            sender.send("SENT "+clientId+" "+sid);
        }catch(Exception e){sender.send("ERR "+clientId+" DATABASE_ERROR");}
    }
    void ack(ClientHandler h,String id){try{
        if(!db.isRecipient(id,h.username))return;
        db.acknowledge(id,h.username);String owner=db.markDelivered(id,h.username);
        if(owner!=null){UserState u=users.get(owner);if(u!=null)synchronized(u){if(u.session!=null)u.session.send("DELIVERED "+id);}}
    }catch(Exception e){h.send("ERR ACK_FAILED");}}
    void read(ClientHandler h,String id){try{
        if(!db.isRecipient(id,h.username))return;
        String owner=db.markRead(id,h.username);
        if(owner!=null){UserState u=users.get(owner);if(u!=null)synchronized(u){if(u.session!=null)u.session.send("READ "+id);}}
    }catch(Exception e){h.send("ERR READ_FAILED");}}
    void createGroup(ClientHandler h,String name,List<String> members){
        try{if(!name.matches("[A-Za-z0-9_-]{1,30}")){h.send("ERR INVALID_GROUP_NAME");return;}
            if(!db.createGroup(name,h.username,members)){h.send("ERR GROUP_EXISTS");return;}
            List<String> all=db.getGroupMembers(name);String msg="GROUP "+b64(name)+" "+b64(String.join(",",all));
            for(String u:all){UserState st=users.computeIfAbsent(u,UserState::new);synchronized(st){if(st.session!=null)st.session.send(msg);}}
        }catch(Exception e){h.send("ERR GROUP_CREATE_FAILED");}
    }
    void sendUsers(ClientHandler h){h.send("USERS "+userList());}
    void sendHistory(ClientHandler h){
        try {
            for(StoredMessage m:db.getHistory(h.username)){
                h.send("HISTORY "+m.id+" "+b64(m.sender)+" "+m.timestamp+" "+(m.isGroup?"G":"P")+" "+b64(m.receiver)+" "+b64(m.content));
            }
            h.send("HISTORY_END");
        } catch(Exception e){h.send("ERR HISTORY_FAILED");}
    }
    String userList(){StringJoiner j=new StringJoiner(",");try{for(String n:db.allUsers()){UserState u=users.computeIfAbsent(n,UserState::new);boolean on;synchronized(u){on=u.session!=null;}j.add(b64(n)+":"+(on?"online":"offline")+":"+db.genderOf(n));}}catch(Exception ignored){}return j.toString();}
    private void broadcast(String msg,String except){for(UserState u:users.values()){ClientHandler s;synchronized(u){s=u.session;}if(s!=null&&!u.name.equals(except))s.send(msg);}}
    private static String wire(String id,String from,String to,boolean group,long ts,String text){return "MSG "+id+" "+b64(from)+" "+ts+" "+(group?"G":"P")+" "+b64(to)+" "+b64(text);}
    static String b64(String s){return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));}
    java.util.List<String> onlineNames(){java.util.List<String>a=new java.util.ArrayList<>();for(UserState u:users.values())synchronized(u){if(u.session!=null)a.add(u.name);}java.util.Collections.sort(a);return a;}
    int onlineCount(){return onlineNames().size();}
    int registeredCount(){return users.size();}
    int pendingTotal(){try{return db.countPending();}catch(Exception e){return -1;}}
}
