// Real connection to the team's Java server (WebSocket, port 5001).
// Same three functions as fake-server.js: connect, send, createGroup.
//
// Server text protocol (see ClientHandler.java):
//   we send:     LOGIN <name>   MSG <clientId> <to> <text>   ACK <serverId>   LIST   PING
//   we receive:  OK LOGIN ...   SENT <clientId> <serverId> <ts>   MSG <serverId> <from> <ts> <text>
//                USERS a:online,b:offline   PRESENCE <name> online|offline   PONG   ERR ...
const server = (() => {
  const supportsGroups = false;   // the live server has no group commands yet

  let ws = null;
  let me = '';
  let myWire = '';
  let emit = () => {};
  let loggedIn = false;
  let stopped = false;            // true after a fatal error: do not reconnect
  let lastHeard = 0;
  let retryTimer = null;
  let heartbeat = null;
  const outbox = new Map();       // clientId -> { to, text }: kept until the server says SENT
  const users = new Map();        // display name -> { gender, online, wire }

  // The server only knows a username, so the gender travels inside it: "ali" + "__m" -> "ali__m".
  // TEMPORARY: ask Students 1 and 2 to add a real gender field, then delete these two helpers.
  function parseWire(wire) {
    const m = /^(.*)__([mf])$/.exec(wire);
    return m ? { name: m[1], gender: m[2] } : { name: wire, gender: 'm' };
  }
  function wireOf(name) {
    const u = users.get(name);
    return u ? u.wire : name;
  }

  const host = new URLSearchParams(location.search).get('host') || location.hostname;
  const url = `ws://${host}:5001`;

  function raw(line) {
    if (ws && ws.readyState === WebSocket.OPEN) ws.send(line);
  }

  function emitUsers() {
    emit({ type: 'users', users: [...users].map(([name, u]) => ({ name, gender: u.gender, online: u.online })) });
  }

  function flushOutbox() {
    // The server remembers client ids, so re-sending after a reconnect never duplicates
    for (const [id, m] of outbox) raw(`MSG ${id} ${m.to} ${m.text}`);
  }

  function handle(line) {
    lastHeard = Date.now();
    const [cmd, ...rest] = line.split(' ');

    if (cmd === 'OK' && rest[0] === 'LOGIN') {
      loggedIn = true;
      emit({ type: 'status', online: true });
      raw('LIST');
      flushOutbox();
    } else if (cmd === 'USERS') {
      users.clear();
      for (const item of (rest.join(' ')).split(',').filter(Boolean)) {
        const [wire, state] = item.split(':');
        if (wire === myWire) continue;
        const { name, gender } = parseWire(wire);
        users.set(name, { gender, online: state === 'online', wire });
      }
      emitUsers();
    } else if (cmd === 'PRESENCE') {
      if (rest[0] !== myWire) {
        const { name, gender } = parseWire(rest[0]);
        users.set(name, { gender, online: rest[1] === 'online', wire: rest[0] });
        emitUsers();
      }
    } else if (cmd === 'MSG') {
      // MSG <serverId> <from> <timestamp> <text...>
      const [, serverId, fromWire, time] = line.split(' ', 4);
      const from = parseWire(fromWire).name;
      const text = line.split(' ').slice(4).join(' ');
      raw(`ACK ${serverId}`);   // confirm receipt so the server stops keeping it
      emit({ type: 'message', id: 's' + serverId, chat: 'user:' + from, from, text, time: Number(time) });
    } else if (cmd === 'SENT') {
      outbox.delete(rest[0]);
      emit({ type: 'ack', id: rest[0] });
    } else if (cmd === 'ERR') {
      if (rest[0] === 'REPLACED') {
        stopped = true;
        emit({ type: 'fatal', text: 'You logged in from another place.' });
      } else if (!loggedIn) {
        stopped = true;
        emit({ type: 'loginError', text: rest.join(' ') });
      } else if (outbox.has(rest[0])) {           // ERR <clientId> UNKNOWN_USER <name>
        outbox.delete(rest[0]);
        emit({ type: 'failed', id: rest[0], text: rest.slice(1).join(' ') });
      }
    }
  }

  function open() {
    clearTimeout(retryTimer);
    loggedIn = false;
    ws = new WebSocket(url);
    ws.onopen = () => { lastHeard = Date.now(); raw('LOGIN ' + myWire); };
    ws.onmessage = (e) => handle(String(e.data).trim());
    ws.onclose = () => {
      loggedIn = false;
      clearInterval(heartbeat);
      if (stopped) return;
      emit({ type: 'status', online: false });
      retryTimer = setTimeout(open, 1500);      // try again by itself
    };
    ws.onerror = () => ws.close();
    clearInterval(heartbeat);
    heartbeat = setInterval(() => {
      if (Date.now() - lastHeard > 35000) ws.close();   // silent connection: treat as dead
      else raw('PING');
    }, 15000);
  }

  return {
    supportsGroups,

    connect(username, gender, onEvent) {
      me = username;
      myWire = username + '__' + gender;
      emit = onEvent;
      stopped = false;
      open();
    },

    // message = { id, chat, text }; chat is "user:Name"
    send(message) {
      // The server reads one line per message, so line breaks become spaces
      const text = message.text.replace(/\r?\n/g, ' ');
      const to = wireOf(message.chat.slice(5));
      outbox.set(message.id, { to, text });
      if (loggedIn) raw(`MSG ${message.id} ${to} ${text}`);
    },

    createGroup() {
      emit({ type: 'failed', text: 'The server does not support groups yet.' });
    },
  };
})();
