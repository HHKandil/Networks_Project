import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.spec.KeySpec;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class ClientHandler implements Runnable {
    private static final int MAX_TEXT=10000;
    private final Connection conn; private final MessageRouter router; private final ServerStats stats;
    volatile String username;
    ClientHandler(Connection c,MessageRouter r,ServerStats s){conn=c;router=r;stats=s;}
    public void run(){
        stats.connectionOpened(conn.protocolName());
        try{send("WELCOME CSEN503");String line;while((line=conn.readMessage())!=null){stats.bytesIn.addAndGet(line.getBytes(StandardCharsets.UTF_8).length);if(!handle(line.trim()))break;}}
        catch(IOException e){System.out.println("Client disconnected: "+e.getMessage());}
        catch(RuntimeException e){System.err.println("Client error: "+e.getMessage());}
        finally{router.logout(this);conn.close();stats.connectionClosed();}
    }
    private boolean handle(String line){
        if(line.isEmpty())return true;
        String[] p=line.split(" ",5);String cmd=p[0].toUpperCase();
        try{
            switch(cmd){
                case "REGISTER":{
                    if(username!=null)return error("ALREADY_LOGGED_IN");
                    if(p.length<4||!validName(p[1])||p[2].length()<8||p[2].length()>128||p[2].matches(".*\\s+.*"))return error("REGISTER_FORMAT username password(8+ chars) gender");
                    String gender=p[3].equals("f")?"f":"m";
                    String hash=hashPassword(p[2]);
                    if(!database().registerUser(p[1],hash,gender))return error("USERNAME_TAKEN");
                    router.login(this,p[1]);return true;
                }
                case "LOGIN":{
                    if(username!=null)return error("ALREADY_LOGGED_IN");
                    if(p.length<3||!validName(p[1]))return error("LOGIN_FORMAT username password");
                    if(!database().verifyUser(p[1],p[2]))return error("INVALID_USERNAME_OR_PASSWORD");
                    router.login(this,p[1]);return true;
                }
                case "MSG":{
                    if(username==null)return error("NOT_LOGGED_IN");
                    if(p.length<4)return error("MSG_FORMAT");
                    String clientId=p[1],target=p[2];boolean group=target.startsWith("G:");
                    if(group)target=target.substring(2);
                    byte[] decoded=Base64.getUrlDecoder().decode(p[3]);
                    String text=new String(decoded,StandardCharsets.UTF_8);
                    if(text.isBlank()||text.length()>MAX_TEXT)return error("MESSAGE_LENGTH");
                    router.route(this,clientId,target,group,text);return true;
                }
                case "ACK":if(username==null)return error("NOT_LOGGED_IN");if(p.length<2)return error("ACK_FORMAT");router.ack(this,p[1]);return true;
                case "READ":if(username==null)return error("NOT_LOGGED_IN");if(p.length<2)return error("READ_FORMAT");router.read(this,p[1]);return true;
                case "LIST":if(username==null)return error("NOT_LOGGED_IN");router.sendUsers(this);return true;
                case "HISTORY":if(username==null)return error("NOT_LOGGED_IN");router.sendHistory(this);return true;
                case "GROUP":{
                    if(username==null)return error("NOT_LOGGED_IN");
                    if(p.length<3)return error("GROUP_FORMAT");
                    String name=new String(Base64.getUrlDecoder().decode(p[1]),StandardCharsets.UTF_8);
                    String csv=new String(Base64.getUrlDecoder().decode(p[2]),StandardCharsets.UTF_8);
                    java.util.List<String> members=csv.isBlank()?java.util.List.of():java.util.Arrays.asList(csv.split(","));
                    router.createGroup(this,name,members);return true;
                }
                case "PING":send("PONG "+System.currentTimeMillis());return true;
                case "LOGOUT":send("OK BYE");return false;
                default:return error("UNKNOWN_COMMAND");
            }
        }catch(Exception e){return error("REQUEST_FAILED");}
    }
    private database.Database database(){ return router.db; }
    private static boolean validName(String s){return s!=null&&s.matches("[A-Za-z0-9_]{3,20}");}
    private static String hashPassword(String password)throws Exception{
        byte[] salt=new byte[16];new java.security.SecureRandom().nextBytes(salt);
        KeySpec spec=new PBEKeySpec(password.toCharArray(),salt,120000,256);
        byte[] hash=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        return Base64.getEncoder().encodeToString(salt)+":"+Base64.getEncoder().encodeToString(hash);
    }
    private boolean error(String s){stats.recordError(username,conn.remoteAddress(),s);send("ERR "+s);return true;}
    boolean send(String s){try{conn.send(s);stats.bytesOut.addAndGet(s.getBytes(StandardCharsets.UTF_8).length);return true;}catch(IOException e){conn.close();return false;}}
    void kick(String why){send("ERR REPLACED "+why);conn.close();}
}
