// User interface logic. It talks to the network only through `server`.
const $ = (id) => document.getElementById(id);

let me = '';
let myGender = 'm';
let users = [];             // [{ name, gender, online }]
const groups = new Map();   // group name -> member names
const logs = new Map();     // chat key -> messages (a separate log per chat)
const unread = new Map();   // chat key -> count
const byId = new Map();     // message id -> message (blocks duplicates)
const receiptByServerId = new Map(); // receipts can arrive just before the sender's SENT response
let openChat = null;        // "user:Name", "group:Name" or null
let signedIn = false;       // true after the first successful login (reconnects must not change the screen)

// Show one screen and hide the others
function show(screen) {
  for (const s of document.querySelectorAll('.screen')) s.hidden = s.id !== screen;
}

// Create an element. textContent shows text exactly and never runs it as HTML.
function el(tag, text, className = '') {
  const node = document.createElement(tag);
  node.textContent = text;
  node.className = className;
  return node;
}

function renderList() {
  const list = $('chats');
  list.replaceChildren();
  const addRow = (key, label, icon, status, online) => {
    const row = document.createElement('li');
    const count = unread.get(key) ? ` (${unread.get(key)} new)` : '';
    const who = document.createElement('span');
    who.className = 'who';
    who.append(icon, el('span', label + count));
    row.append(who, el('span', status, online ? 'status online' : 'status'));
    row.onclick = () => open(key);
    list.append(row);
  };
  for (const name of groups.keys()) addRow('group:' + name, name, avatar('g', 42), 'group', false);
  for (const u of users) addRow('user:' + u.name, u.name, avatar(u.gender, 42), u.online ? 'online' : 'offline', u.online);
}

function renderMessages() {
  const box = $('messages');
  box.replaceChildren();
  for (const m of logs.get(openChat) || []) {
    const mine = m.from === me;
    const bubble = el('div', m.text, mine ? 'bubble mine' : 'bubble');
    if (mine) { const mark = m.status === 'read' ? '✓✓' : m.status === 'delivered' ? '✓✓' : m.sent ? '✓' : '◷'; const label = m.status === 'read' ? 'Read' : m.status === 'delivered' ? 'Delivered' : m.sent ? 'Sent' : 'Sending…'; bubble.append(el('small', `${label} ${mark}`, `receipt ${m.status || 'sent'}`)); }
    else if (openChat.startsWith('group:')) bubble.prepend(el('small', m.from));
    box.append(bubble);
  }
  box.scrollTop = box.scrollHeight;
}

function open(key) {
  openChat = key;
  unread.delete(key);
  $('chat-title').textContent = key.slice(key.indexOf(':') + 1);
  show('chat');
  renderMessages();
  // Opening a conversation marks incoming messages as read.
  for (const m of logs.get(key) || []) if (m.from !== me && m.serverId) server.markRead(m.serverId);
}

// Chat order = the order the SERVER accepted the messages (its ids only ever increase).
// Without this, messages replayed after a reconnect (offline ones first, then the history) showed up scrambled.
// Messages that are still "Sending..." have no server id yet and stay at the end.
function sortLog(list) {
  const key = (m) => (m.serverId ? Number(m.serverId) : Infinity);
  list.sort((a, b) => key(a) - key(b));   // Array.sort is stable, so unsent messages keep their typing order
}

// Store a message once, in the log of its own chat
function addMessage(message) {
  if (byId.has(message.id)) return;   // already shown
  // My own message may already be shown under the phone's local id; the server's copy
  // (from HISTORY after a reconnect) has the same serverId, so don't show it twice.
  if (message.serverId && [...byId.values()].some((m) => m.serverId === message.serverId)) return;
  byId.set(message.id, message);
  if (!logs.has(message.chat)) logs.set(message.chat, []);
  logs.get(message.chat).push(message);
  sortLog(logs.get(message.chat));

  if (message.chat === openChat) { renderMessages(); if (message.from !== me && message.serverId) server.markRead(message.serverId); }
  else if (message.from !== me) {
    unread.set(message.chat, (unread.get(message.chat) || 0) + 1);
    renderList();
  }
}

// Everything the server tells us arrives here
function onEvent(event) {
  if (event.type === 'users') { users = event.users; renderList(); }
  if (event.type === 'group') { groups.set(event.name, event.members); renderList(); }
  if (event.type === 'message') addMessage(event);
  if (event.type === 'receipt') { receiptByServerId.set(event.id, event.status); for (const list of logs.values()) for (const m of list) if (m.serverId === event.id || m.id === event.id) m.status = event.status; if (openChat) renderMessages(); }
  if (event.type === 'authOk') {
    $('me').textContent = me; $('me-avatar').replaceChildren(avatar(myGender, 34)); $('new-group').style.visibility = 'visible';
    // After a reconnect the user stays in the screen they were in (e.g. an open chat).
    if (!signedIn) show('home');
    signedIn = true;
  }
  if (event.type === 'status') {
    $('conn').textContent = event.online ? '' : 'Reconnecting...';
    $('conn2').textContent = event.online ? '' : 'Reconnecting...';
  }
  if (event.type === 'loginError' || event.type === 'fatal') {
    signedIn = false; openChat = null;
    show('login');
    $('login-error').textContent = event.text;
  }
  if (event.type === 'failed') alert(event.text);
  if (event.type === 'ack' && byId.has(event.id)) {
    // If the server's copy of this message arrived (via HISTORY) before SENT, remove that copy
    // so only the original bubble stays.
    const copy = byId.get('s' + event.serverId);
    if (copy) {
      byId.delete(copy.id);
      const list = logs.get(copy.chat);
      if (list && list.includes(copy)) list.splice(list.indexOf(copy), 1);
    }
    byId.get(event.id).sent = true; byId.get(event.id).serverId = event.serverId; sortLog(logs.get(byId.get(event.id).chat)); byId.get(event.id).status = receiptByServerId.get(event.serverId) || 'sent';
    if (byId.get(event.id).chat === openChat) renderMessages();
  }
}

$('login-form').onsubmit = (e) => {
  e.preventDefault();
  me = $('username').value.trim();
  const password = $('password').value;
  myGender = document.querySelector('input[name=gender]:checked').value;
  if (!me || password.length < 8) return;
  if (/\s/.test(password)) { $('login-error').textContent = 'The password must not contain spaces.'; return; }
  if (!/^[A-Za-z0-9_]{3,20}$/.test(me)) { $('login-error').textContent = 'Username: 3-20 letters, digits or _ only.'; return; }
  $('login-error').textContent = 'Connecting...';
  server.connect(me, password, myGender, $('auth-mode').value, onEvent);
};

$('send-form').onsubmit = (e) => {
  e.preventDefault();
  const text = $('text').value;
  if (!text.trim()) return;
  // randomUUID() is unavailable on plain http, so build the id ourselves
  const id = `${me}-${Date.now()}-${Math.random().toString(36).slice(2)}`;
  const message = { id, chat: openChat, from: me, text, sent: false, status: 'sending' };
  addMessage(message);
  server.send({ id, chat: message.chat, text });
  $('text').value = '';
};

$('back').onclick = () => { openChat = null; renderList(); show('home'); };
$('cancel').onclick = () => show('home');

$('new-group').onclick = () => {
  $('group-form').reset();
  $('group-error').textContent = '';
  $('members').replaceChildren(...users.map((u) => {
    const label = el('label', ' ' + u.name);
    const box = document.createElement('input');
    box.type = 'checkbox';
    box.value = u.name;
    label.prepend(box);
    return label;
  }));
  show('group');
};

$('group-form').onsubmit = (e) => {
  e.preventDefault();
  const name = $('group-name').value.trim();
  const members = [...$('members').querySelectorAll('input:checked')].map((b) => b.value);
  // A group needs at least 3 people including me
  if (!name || groups.has(name) || members.length < 2) {
    $('group-error').textContent = 'Use a new name and pick at least 2 people.';
    return;
  }
  server.createGroup(name, members);
  show('home');
};


// Compact emoji picker works on laptops and phones; keyboard shortcut opens it on desktop.
const emojiSet = ['😀','😂','🥹','😍','🥳','😎','🤔','🙃','😭','🤍','❤️','💜','✨','🔥','🎉','👏','👍','🙏','💯','☕','🌸','🫶','😴','🤝'];
const picker = $('emoji-picker');
for (const emoji of emojiSet) { const b = el('button', emoji, 'emoji-choice'); b.type='button'; b.onclick=()=>{ const t=$('text'); const a=t.selectionStart, z=t.selectionEnd; t.value=t.value.slice(0,a)+emoji+t.value.slice(z); t.focus(); t.selectionStart=t.selectionEnd=a+emoji.length; picker.hidden=true; }; picker.append(b); }
$('emoji-toggle').onclick=()=>{picker.hidden=!picker.hidden;};
document.addEventListener('keydown', e=>{ if ((e.ctrlKey || e.metaKey) && e.key==='e' && !$('chat').hidden) { e.preventDefault(); picker.hidden=!picker.hidden; } if (e.key==='Escape') picker.hidden=true; });
