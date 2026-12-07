// User interface logic. It talks to the network only through `server`.
const $ = (id) => document.getElementById(id);

let me = '';
let myGender = 'm';
let users = [];             // [{ name, gender, online }]
const groups = new Map();   // group name -> member names
const logs = new Map();     // chat key -> messages (a separate log per chat)
const unread = new Map();   // chat key -> count
const byId = new Map();     // message id -> message (blocks duplicates)
let openChat = null;        // "user:Name", "group:Name" or null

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
    if (mine) bubble.append(el('small', m.sent ? 'Sent' : 'Sending...'));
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
}

// Store a message once, in the log of its own chat
function addMessage(message) {
  if (byId.has(message.id)) return;   // already shown
  byId.set(message.id, message);
  if (!logs.has(message.chat)) logs.set(message.chat, []);
  logs.get(message.chat).push(message);

  if (message.chat === openChat) renderMessages();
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
  if (event.type === 'status') {
    $('conn').textContent = event.online ? '' : 'Reconnecting...';
    $('conn2').textContent = event.online ? '' : 'Reconnecting...';
  }
  if (event.type === 'loginError' || event.type === 'fatal') {
    show('login');
    $('login-error').textContent = event.text;
  }
  if (event.type === 'failed') alert(event.text);
  if (event.type === 'ack' && byId.has(event.id)) {
    byId.get(event.id).sent = true;
    if (byId.get(event.id).chat === openChat) renderMessages();
  }
}

$('login-form').onsubmit = (e) => {
  e.preventDefault();
  me = $('username').value.trim();
  myGender = document.querySelector('input[name=gender]:checked').value;
  if (!me) return;
  $('me').textContent = me;
  $('me-avatar').replaceChildren(avatar(myGender, 34));
  $('login-error').textContent = '';
  show('home');
  $('new-group').style.visibility = server.supportsGroups ? 'visible' : 'hidden';   // hidden until the server has groups
  server.connect(me, myGender, onEvent);
};

$('send-form').onsubmit = (e) => {
  e.preventDefault();
  const text = $('text').value;
  if (!text.trim()) return;
  // randomUUID() is unavailable on plain http, so build the id ourselves
  const id = `${me}-${Date.now()}-${Math.random().toString(36).slice(2)}`;
  const message = { id, chat: openChat, from: me, text, sent: false };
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
