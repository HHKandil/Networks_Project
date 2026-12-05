/*
 * Student 2 owns this protocol codec.
 * Student 3 imports ProtocolCodec and calls it from the UI.
 * Binary layout must match protocol/CustomProtocol.java exactly.
 */
const ProtocolCodec = (() => {
  const encoder = new TextEncoder();
  const decoder = new TextDecoder("utf-8", { fatal: true });
  const MAGIC = 0x4D534731;
  const VERSION = 1;
  const MAX_CONTENT = 4000;
  const MAX_FRAME = 1_000_000;

  const TYPES = [
    "LOGIN", "SEND", "ACK", "HISTORY_REQUEST", "HISTORY_ITEM",
    "HISTORY_END", "USER_LIST", "GROUP_LIST", "CREATE_GROUP", "ERROR"
  ];

  function newId() {
    if (globalThis.crypto?.randomUUID) return globalThis.crypto.randomUUID();
    const bytes = new Uint8Array(16);
    if (globalThis.crypto?.getRandomValues) {
      globalThis.crypto.getRandomValues(bytes);
    } else {
      for (let i = 0; i < bytes.length; i++) bytes[i] = Math.floor(Math.random() * 256);
    }
    bytes[6] = (bytes[6] & 0x0f) | 0x40;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    const h = [...bytes].map(b => b.toString(16).padStart(2, "0")).join("");
    return `${h.slice(0,8)}-${h.slice(8,12)}-${h.slice(12,16)}-${h.slice(16,20)}-${h.slice(20)}`;
  }

  function newMessage(type, sender, receiver = "", isGroup = false, content = "") {
    return { type, id: newId(), sender, receiver, isGroup,
      content, timestamp: Date.now() };
  }

  function validate(m) {
    if (!m || !TYPES.includes(m.type)) throw new Error("Invalid message type");
    if (typeof m.id !== "string" || !m.id.trim() || m.id.length > 80)
      throw new Error("Invalid message ID");
    if (typeof m.sender !== "string" || !m.sender.trim() || m.sender.length > 32)
      throw new Error("Invalid sender");
    if (typeof m.receiver !== "string" || m.receiver.length > 64)
      throw new Error("Invalid receiver");
    if (typeof m.content !== "string" || m.content.length > MAX_CONTENT)
      throw new Error("Invalid or oversized content");
    if (typeof m.isGroup !== "boolean") throw new Error("isGroup must be boolean");
    if (!Number.isSafeInteger(m.timestamp) || m.timestamp <= 0)
      throw new Error("Invalid timestamp");
    if (m.type === "LOGIN" && !/^[A-Za-z0-9_]{2,20}$/.test(m.sender))
      throw new Error("Username must be 2-20 letters, numbers or underscores");
    if (m.type === "SEND" && (!m.receiver.trim() || !m.content.trim()))
      throw new Error("SEND requires recipient and content");
    if (m.type === "CREATE_GROUP" && !m.content.trim())
      throw new Error("Group details are required");
    return m;
  }

  function encodeJson(message) {
    return JSON.stringify(validate(message));
  }

  function decodeJson(text) {
    return validate(JSON.parse(text));
  }

  function encodeCustom(message) {
    validate(message);
    const strings = [message.type, message.id, message.sender,
      message.receiver, message.content].map(s => encoder.encode(s));
    for (const bytes of strings) {
      if (bytes.length > 65535) throw new Error("Protocol field too long");
    }
    const total = 4 + 1 + 1 + 8 +
      strings.reduce((sum, bytes) => sum + 2 + bytes.length, 0);
    if (total > MAX_FRAME) throw new Error("Custom frame is too large");

    const buffer = new ArrayBuffer(total);
    const view = new DataView(buffer);
    let offset = 0;
    view.setUint32(offset, MAGIC); offset += 4;
    view.setUint8(offset++, VERSION);
    view.setUint8(offset++, message.isGroup ? 1 : 0);
    view.setBigInt64(offset, BigInt(message.timestamp)); offset += 8;

    for (const bytes of strings) {
      view.setUint16(offset, bytes.length); offset += 2;
      new Uint8Array(buffer, offset, bytes.length).set(bytes);
      offset += bytes.length;
    }
    return buffer;
  }

  function decodeCustom(buffer) {
    if (!(buffer instanceof ArrayBuffer) || buffer.byteLength < 24 ||
        buffer.byteLength > MAX_FRAME) throw new Error("Invalid custom frame size");
    const view = new DataView(buffer);
    let offset = 0;
    if (view.getUint32(offset) !== MAGIC) throw new Error("Invalid custom protocol magic");
    offset += 4;
    if (view.getUint8(offset++) !== VERSION) throw new Error("Unsupported protocol version");
    const groupFlag = view.getUint8(offset++);
    if (groupFlag !== 0 && groupFlag !== 1) throw new Error("Invalid group flag");
    const timestamp = Number(view.getBigInt64(offset)); offset += 8;

    const readString = () => {
      if (offset + 2 > view.byteLength) throw new Error("Truncated string length");
      const length = view.getUint16(offset); offset += 2;
      if (offset + length > view.byteLength) throw new Error("Truncated custom frame");
      const value = decoder.decode(new Uint8Array(buffer, offset, length));
      offset += length;
      return value;
    };

    const [type, id, sender, receiver, content] =
      [readString(), readString(), readString(), readString(), readString()];
    if (offset !== view.byteLength) throw new Error("Unexpected trailing bytes");
    return validate({ type, id, sender, receiver, content,
      isGroup: groupFlag === 1, timestamp });
  }

  return { newMessage, encodeJson, decodeJson, encodeCustom, decodeCustom, validate };
})();

if (typeof module !== "undefined" && module.exports) module.exports = ProtocolCodec;
if (typeof globalThis !== "undefined") globalThis.ProtocolCodec = ProtocolCodec;
