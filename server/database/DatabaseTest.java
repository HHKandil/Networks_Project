package database;

import java.io.File;

/**
 * Small manual test for the Database class (no server needed).
 * Run it and check the printed output.
 */
public class DatabaseTest {
    public static void main(String[] args) throws Exception {
        new File("test.db").delete(); // start from an empty database
        Database db = new Database("test.db");

        db.addUser("ali");
        db.addUser("sara");
        db.addUser("omar");

        // 1) Private message (sara is "offline", it's just stored)
        System.out.println("saved new msg:   " + db.saveMessage("m1", "ali", "sara", false, "hi sara", 1000));
        // 2) Same ID again -> duplicate, must return false
        System.out.println("saved duplicate: " + db.saveMessage("m1", "ali", "sara", false, "hi sara", 1000));

        // 3) Group chat
        db.createGroup("team", "ali");
        db.addMember("team", "sara");
        db.saveMessage("m2", "ali", "team", true, "hello team", 2000);
        System.out.println("team members: " + db.getGroupMembers("team"));
        System.out.println("sara's groups: " + db.getGroupsOf("sara"));

        // 4) Sara reconnects -> gets the private msg + the group msg (no duplicates)
        System.out.println("sara's history:");
        for (StoredMessage m : db.getHistory("sara")) {
            System.out.println("  " + m);
        }

        // 5) Omar is not in the group and got no private msgs -> empty
        System.out.println("omar's history size: " + db.getHistory("omar").size());

        db.close();
        new File("test.db").delete();
    }
}
