package protocol;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

/** JSON application-layer protocol: one JSON object per WebSocket text frame. */
public class JsonProtocol implements Protocol {
    private final Gson gson = new Gson();

    @Override
    public String encodeText(ChatMessage message) {
        MessageValidator.validate(message);
        return gson.toJson(message);
    }

    @Override
    public ChatMessage decodeText(String frame) {
        if (frame == null || frame.isBlank())
            throw new IllegalArgumentException("JSON frame is empty");
        try {
            ChatMessage message = gson.fromJson(frame, ChatMessage.class);
            MessageValidator.validate(message);
            return message;
        } catch (JsonParseException ex) {
            throw new IllegalArgumentException("Malformed JSON message", ex);
        }
    }

    @Override
    public byte[] encodeBinary(ChatMessage message) {
        throw new UnsupportedOperationException("JSON uses WebSocket text frames");
    }

    @Override
    public ChatMessage decodeBinary(byte[] frame) {
        throw new UnsupportedOperationException("JSON uses WebSocket text frames");
    }
}
