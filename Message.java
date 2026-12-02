/** One chat message. Immutable, so it is safe to share between threads. */
final class Message {
    final long id;          // unique, assigned by the server (used for ACK + de-duplication)
    final String from;
    final String to;
    final String text;
    final long timestamp;   // server time in ms since epoch

    Message(long id, String from, String to, String text, long timestamp) {
        this.id = id;
        this.from = from;
        this.to = to;
        this.text = text;
        this.timestamp = timestamp;
    }

    /** Wire format sent to the recipient:  MSG <id> <from> <timestamp> <text> */
    String toWire() {
        return "MSG " + id + " " + from + " " + timestamp + " " + text;
    }
}
