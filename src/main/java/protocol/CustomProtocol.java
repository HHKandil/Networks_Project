package protocol;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Custom binary application-layer protocol, version 1.
 *
 * Big-endian frame:
 * 4-byte magic "MSG1"
 * 1-byte version
 * 1-byte isGroup flag (0 or 1)
 * 8-byte timestamp
 * five strings (type, id, sender, receiver, content), each:
 *   2-byte unsigned UTF-8 byte length + UTF-8 bytes
 */
public class CustomProtocol implements Protocol {
    public static final int MAGIC = 0x4D534731;
    public static final int VERSION = 1;
    public static final int MAX_FRAME_SIZE = 1_000_000;
    private static final int MIN_FRAME_SIZE = 24;

    @Override
    public byte[] encodeBinary(ChatMessage m) {
        MessageValidator.validate(m);
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeInt(MAGIC);
            out.writeByte(VERSION);
            out.writeByte(m.isGroup ? 1 : 0);
            out.writeLong(m.timestamp);
            writeString(out, m.type);
            writeString(out, m.id);
            writeString(out, m.sender);
            writeString(out, m.receiver);
            writeString(out, m.content);
            out.flush();
            byte[] result = bytes.toByteArray();
            if (result.length > MAX_FRAME_SIZE)
                throw new IllegalArgumentException("Custom frame is too large");
            return result;
        } catch (IOException ex) {
            throw new IllegalStateException("Could not encode custom message", ex);
        }
    }

    @Override
    public ChatMessage decodeBinary(byte[] frame) {
        if (frame == null || frame.length < MIN_FRAME_SIZE
                || frame.length > MAX_FRAME_SIZE) {
            throw new IllegalArgumentException("Invalid custom frame size");
        }
        try {
            ByteBuffer in = ByteBuffer.wrap(frame).order(ByteOrder.BIG_ENDIAN);
            if (in.getInt() != MAGIC)
                throw new IllegalArgumentException("Invalid custom protocol magic");
            int version = Byte.toUnsignedInt(in.get());
            if (version != VERSION)
                throw new IllegalArgumentException("Unsupported protocol version: " + version);
            int groupFlag = Byte.toUnsignedInt(in.get());
            if (groupFlag != 0 && groupFlag != 1)
                throw new IllegalArgumentException("Invalid group flag");

            long timestamp = in.getLong();
            String type = readString(in);
            String id = readString(in);
            String sender = readString(in);
            String receiver = readString(in);
            String content = readString(in);
            if (in.hasRemaining())
                throw new IllegalArgumentException("Unexpected trailing bytes");

            ChatMessage message = new ChatMessage(type, id, sender, receiver,
                    groupFlag == 1, content, timestamp);
            MessageValidator.validate(message);
            return message;
        } catch (java.nio.BufferUnderflowException ex) {
            throw new IllegalArgumentException("Truncated custom frame", ex);
        }
    }

    @Override
    public String encodeText(ChatMessage message) {
        throw new UnsupportedOperationException("Custom protocol uses binary frames");
    }

    @Override
    public ChatMessage decodeText(String frame) {
        throw new UnsupportedOperationException("Custom protocol uses binary frames");
    }

    private static void writeString(DataOutputStream out, String value) throws IOException {
        byte[] data = (value == null ? "" : value).getBytes(StandardCharsets.UTF_8);
        if (data.length > 65535)
            throw new IllegalArgumentException("A protocol field exceeds 65535 UTF-8 bytes");
        out.writeShort(data.length);
        out.write(data);
    }

    private static String readString(ByteBuffer in) {
        int length = Short.toUnsignedInt(in.getShort());
        if (length > in.remaining())
            throw new IllegalArgumentException("Invalid string length in custom frame");
        byte[] data = new byte[length];
        in.get(data);
        return new String(data, StandardCharsets.UTF_8);
    }
}
