package protocol;

import java.nio.file.Files;
import java.nio.file.Path;

/** Run with exec:java -Dexec.mainClass=protocol.ProtocolInteropTool -Dexec.args=write|read */
public class ProtocolInteropTool {
    public static void main(String[] args) throws Exception {
        CustomProtocol codec = new CustomProtocol();
        Path target = Path.of("target");
        Files.createDirectories(target);
        String mode = args.length == 0 ? "" : args[0];

        if ("write".equals(mode)) {
            ChatMessage fixed = new ChatMessage(ChatMessage.SEND,
                    "11111111-1111-4111-8111-111111111111",
                    "alice", "sara", false, "Java to JavaScript 😊", 1700000000123L);
            Files.write(target.resolve("java-custom.bin"), codec.encodeBinary(fixed));
            System.out.println("PASS: Java wrote target/java-custom.bin");
        } else if ("read".equals(mode)) {
            Path input = target.resolve("js-custom.bin");
            if (!Files.exists(input)) throw new IllegalStateException("Run Node test first; js-custom.bin missing");
            ChatMessage decoded = codec.decodeBinary(Files.readAllBytes(input));
            if (!"JavaScript to Java 😊".equals(decoded.content)
                    || !"bob".equals(decoded.sender)
                    || !"alice".equals(decoded.receiver)
                    || decoded.isGroup
                    || decoded.timestamp != 1700000000456L) {
                throw new AssertionError("Java decoded unexpected JavaScript frame: " + decoded);
            }
            System.out.println("PASS: Java decoded JavaScript custom frame");
        } else {
            throw new IllegalArgumentException("Expected argument: write or read");
        }
    }
}
