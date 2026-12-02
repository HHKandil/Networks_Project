package protocol;

/**
 * Common API for the two application-layer formats.
 * JSON travels in WebSocket text frames; Custom travels in binary frames.
 */
public interface Protocol {
    String encodeText(ChatMessage message);
    ChatMessage decodeText(String frame);
    byte[] encodeBinary(ChatMessage message);
    ChatMessage decodeBinary(byte[] frame);
}
