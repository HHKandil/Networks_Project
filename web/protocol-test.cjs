const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const codec = require("./protocol.js");

const sample = {
  type: "SEND",
  id: "11111111-1111-4111-8111-111111111111",
  sender: "alice",
  receiver: "sara",
  isGroup: false,
  content: "Hello Sara! مرحباً 😊",
  timestamp: 1700000000123
};

// JavaScript JSON round-trip
const jsonText = codec.encodeJson(sample);
const jsonDecoded = codec.decodeJson(jsonText);
assert.deepEqual(jsonDecoded, sample);
console.log("PASS: JavaScript JSON round-trip");

// JavaScript custom binary round-trip, including UTF-8 text
const binary = codec.encodeCustom(sample);
const binaryDecoded = codec.decodeCustom(binary);
assert.deepEqual(binaryDecoded, sample);
console.log("PASS: JavaScript custom binary round-trip");

// Corrupted and truncated frames must be rejected
const badMagic = binary.slice(0);
new DataView(badMagic).setUint32(0, 0);
assert.throws(() => codec.decodeCustom(badMagic), /magic/i);
assert.throws(() => codec.decodeCustom(binary.slice(0, binary.byteLength - 1)));
console.log("PASS: JavaScript rejects invalid binary frames");

// Java -> JavaScript interop: Java test/export must have created this file
const target = path.join(__dirname, "..", "target");
const javaFile = path.join(target, "java-custom.bin");
if (fs.existsSync(javaFile)) {
  const javaBuffer = fs.readFileSync(javaFile);
  const decodedJava = codec.decodeCustom(javaBuffer.buffer.slice(
    javaBuffer.byteOffset, javaBuffer.byteOffset + javaBuffer.byteLength));
  assert.equal(decodedJava.content, "Java to JavaScript 😊");
  assert.equal(decodedJava.sender, "alice");
  console.log("PASS: JavaScript decoded Java's custom binary frame");
} else {
  console.log("SKIP: Java -> JavaScript interop (run ProtocolInteropTool write first)");
}

// JavaScript -> Java interop fixture
const jsToJava = {
  type: "SEND",
  id: "22222222-2222-4222-8222-222222222222",
  sender: "bob",
  receiver: "alice",
  isGroup: false,
  content: "JavaScript to Java 😊",
  timestamp: 1700000000456
};
fs.mkdirSync(target, { recursive: true });
fs.writeFileSync(path.join(target, "js-custom.bin"),
  Buffer.from(codec.encodeCustom(jsToJava)));
console.log("PASS: Wrote target/js-custom.bin for Java decoder test");

// UUID generation
const generated = codec.newMessage("SEND", "alice", "sara", false, "id test");
assert.ok(generated.id && generated.id.length === 36);
assert.ok(generated.timestamp > 0);
console.log("PASS: JavaScript message ID and timestamp generation");
