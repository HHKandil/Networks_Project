package protocol;

import org.junit.jupiter.api.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class ProtocolSelfTest {
    private final JsonProtocol json = new JsonProtocol();
    private final CustomProtocol custom = new CustomProtocol();

    private ChatMessage sample() {
        return new ChatMessage(ChatMessage.SEND, "alice", "sara", false,
                "Hello Sara! مرحباً 😊");
    }

    @Test
    void jsonRoundTripPreservesAllFields() {
        ChatMessage original = sample();
        String frame = json.encodeText(original);
        ChatMessage decoded = json.decodeText(frame);
        assertEquals(original.type, decoded.type);
        assertEquals(original.id, decoded.id);
        assertEquals(original.sender, decoded.sender);
        assertEquals(original.receiver, decoded.receiver);
        assertEquals(original.content, decoded.content);
        assertEquals(original.timestamp, decoded.timestamp);
        assertFalse(decoded.isGroup);
    }

    @Test
    void customBinaryRoundTripPreservesAllFieldsAndUtf8() {
        ChatMessage original = sample();
        byte[] frame = custom.encodeBinary(original);
        ChatMessage decoded = custom.decodeBinary(frame);
        assertEquals(original.id, decoded.id);
        assertEquals(original.content, decoded.content);
        assertEquals(original.timestamp, decoded.timestamp);
        assertEquals(original.sender, decoded.sender);
        assertEquals(original.receiver, decoded.receiver);
        assertFalse(decoded.isGroup);
    }

    @Test
    void groupFlagSurvivesCustomProtocol() {
        ChatMessage original = new ChatMessage(ChatMessage.SEND,
                "alice", "project-team", true, "Group message");
        ChatMessage decoded = custom.decodeBinary(custom.encodeBinary(original));
        assertTrue(decoded.isGroup);
        assertEquals("project-team", decoded.receiver);
    }

    @Test
    void acknowledgementReferencesOriginalMessageId() {
        ChatMessage original = sample();
        ChatMessage ack = ChatMessage.acknowledgement(original, "server", "SAVED");
        assertEquals(ChatMessage.ACK, ack.type);
        assertEquals(original.id, ack.id);
        assertEquals(original.sender, ack.receiver);
        assertNotEquals(original.timestamp, 0);
    }

    @Test
    void rejectsInvalidMessageAndMalformedJson() {
        ChatMessage invalid = sample();
        invalid.content = "x".repeat(4001);
        assertThrows(IllegalArgumentException.class, () -> json.encodeText(invalid));
        assertThrows(IllegalArgumentException.class, () -> json.decodeText("{broken json"));
    }

    @Test
    void rejectsBadMagicTruncatedAndTrailingBytes() {
        byte[] valid = custom.encodeBinary(sample());

        byte[] badMagic = valid.clone();
        badMagic[0] = 0;
        assertThrows(IllegalArgumentException.class, () -> custom.decodeBinary(badMagic));

        byte[] truncated = java.util.Arrays.copyOf(valid, valid.length - 2);
        assertThrows(IllegalArgumentException.class, () -> custom.decodeBinary(truncated));

        byte[] trailing = java.util.Arrays.copyOf(valid, valid.length + 1);
        assertThrows(IllegalArgumentException.class, () -> custom.decodeBinary(trailing));
    }

    @Test
    void javaCustomFrameCanBeExportedForBrowserInteropTest() throws Exception {
        Path target = Path.of("target");
        Files.createDirectories(target);
        ChatMessage fixed = new ChatMessage(ChatMessage.SEND,
                "11111111-1111-4111-8111-111111111111",
                "alice", "sara", false, "Java to JavaScript 😊", 1700000000123L);
        Files.write(target.resolve("java-custom.bin"), custom.encodeBinary(fixed));
    }
}
