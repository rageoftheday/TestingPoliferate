// Proliferate: "Play with friends" guest side (docs/MULTIPLAYER.md). The lobby protocol to a host's room, over the home
// network (ws://<host>:7780/r/<CODE>) or the relay (wss://<relay>/g/<CODE>). Used by views/online.js and join.html
// (a plain browser on the home network). No app server calls here, so a plain browser can use it too. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.

import { isPhone } from './phonenote.js';
import { createPulse } from './pulse.js';
import { canUnpack, harmless, readPacked } from './packed.js';

export const QUICK_CHAT = ['Good game', 'One sec', 'Your turn', 'Good luck, have fun', 'Nice play!', 'Be right back'];
export const CODE_RE = /^[A-HJ-NP-Z2-9]{6}$/;
export const DEFAULT_PORT = 7780;
/**
 * R15 live-friends (M3): the lobby/guest protocol version (OnlineHost.PROTOCOL). Sent in the hello as "v" with the app
 * version as "app"; a host with another protocol is refused here, and the host refuses a friend with another one, each
 * with an "update to play together" message. Raise both together when a lobby or guest message changes.
 */
export const PROTOCOL = 1;

/** R15 live-friends: the message for a host whose protocol differs from ours ('' = they match). */
export function versionProblem(hostProtocol, hostApp) {
  const p = hostProtocol == null || hostProtocol === '' || !Number.isFinite(Number(hostProtocol)) ? 1 : Number(hostProtocol);   // older hosts send none: 1
  if (p === PROTOCOL) return '';
  const v = hostApp ? ` (${hostApp})` : '';
  return p > PROTOCOL
    ? `Your host's Proliferate${v} is newer than yours, so you can't play together. Update Proliferate, then join again.`
    : `Your host's Proliferate${v} is older than yours, so you can't play together. Ask your host to update, then join again.`;
}

/**
 * What a friend typed -> where to connect. A 6-letter code = online (needs a relay address); anything with a host =
 * home network: "192.168.1.20:7780/K7QP4M", "http://192.168.1.20:7780/r/K7QP4M", "192.168.1.20 K7QP4M".
 * Returns {url, code, via:'home'|'online'}; throws an Error with a friendly message.
 */
export function guestTarget(input, relay) {
  const raw = String(input || '').trim();
  if (!raw) throw new Error('Type the room code (or the address) your host gave you.');
  const plain = raw.replace(/[\s-]/g, '').toUpperCase();
  if (CODE_RE.test(plain)) {
    const base = cleanRelay(relay);
    if (!base) throw new Error('Online codes need a relay server, and none is set up. Ask your host for the home-network address (like 192.168.1.20:7780/' + plain + '), or set a relay address below.');
    return { url: `${base}/g/${plain}`, code: plain, via: 'online' };
  }
  // 0.3.6: the link for the web browser ("https://relay.example.org/K7QP4M"), alone or inside the whole message a friend sent
  const web = raw.match(/\b(?:https|wss):\/\/([A-Za-z0-9.\-]+(?::\d{1,5})?)\/(?:g\/)?([A-Za-z0-9]{6})(?![A-Za-z0-9/])/i)
    || (h => h && raw.match(new RegExp(`(?:^|\\s|//)(${h.replace(/[.\-\[\]]/g, '\\$&')})/(?:g/)?([A-Za-z0-9]{6})(?![A-Za-z0-9/])`, 'i')))(cleanRelay(relay).replace(/^wss?:\/\//i, '').replace(/\/.*$/, ''));
  if (web && CODE_RE.test(web[2].toUpperCase())) {
    const base = cleanRelay(relay), at = web[1].toLowerCase(), mine = base.replace(/^wss?:\/\//i, '').toLowerCase() === at;
    return { url: `${mine ? base : 'wss://' + at}/g/${web[2].toUpperCase()}`, code: web[2].toUpperCase(), via: 'online' };
  }
  let s = raw.replace(/^(https?|wss?):\/\//i, '');
  let code = '';
  const sp = s.split(/\s+/);
  if (sp.length > 1) { code = sp[sp.length - 1]; s = sp[0]; }
  const slash = s.indexOf('/');
  let hostPart = slash < 0 ? s : s.slice(0, slash);
  const path = slash < 0 ? '' : s.slice(slash);
  if (!code) { const m = path.match(/^\/(?:r\/)?([A-Za-z0-9]{6})\/?$/); if (m) code = m[1]; }
  code = code.toUpperCase();
  if (!CODE_RE.test(code)) throw new Error('This is not a link or a room code. Paste the whole link your friend sent you, or type the 6 letters and numbers of the code, like K7QP4M.');
  if (!/^[A-Za-z0-9.\-]+(:\d{1,5})?$|^\[[0-9a-fA-F:]+\](:\d{1,5})?$/.test(hostPart)) throw new Error("That doesn't look like an address. It looks like 192.168.1.20:7780/K7QP4M.");
  if (!/:\d+$/.test(hostPart)) hostPart += ':' + DEFAULT_PORT;
  return { url: `ws://${hostPart}/r/${code}`, code, via: 'home' };
}

/** "wss://relay.example.org" (no trailing slash) or '' when it isn't a ws:// or wss:// address. */
export function cleanRelay(url) {
  const u = String(url || '').trim().replace(/\/+$/, '');
  return /^wss?:\/\/[A-Za-z0-9.\-\[\]:]+(\/[A-Za-z0-9._~\-\/]*)?$/i.test(u) ? u : '';
}

/**
 * Open the lobby: {send(obj), deck(obj), ready(bool), chat(text), leave(), close(), get state()}.
 * handlers: onLobby(m), onStart(m), onDeckOk(m), onDeckError(text), onChat(m), onNotice(text), onStatus('connecting'|
 * 'open'|'reconnecting'|'closed', text), onGone(text) (refused / kicked / room closed: no more reconnects).
 * Reconnects by itself (1, 2, 4 ... 10 s) with the lobby key, so a dropped Wi-Fi or a relay blip keeps the seat.
 * back = the host's return code (0.3.6): your seat from another device. onGone's second word 'back': the host would take one.
 * prove(room, ask) -> who we are, signed for this one join (the app only: /api/online/friends/proof); pass = the host let us in from the open list.
 * onWaiting(text): anybody may ask to join this table, and the host is being asked about us.
 */
export function connectLobby(url, { room, name, key = '', app = '', back = '', pass = '', prove = null, ...on }) {
  const began = Date.now(), ask = joinNumber(url);
  let left = false;   // the person went away meanwhile
  let deckWish = null;   // 0.3.6: a deck picked while the line wasn't there: sent as soon as the room answers (it was lost, and the page said "Picking a deck for you…" for ever)
  let ws = null, closed = false, retry = 0, timer = 0, lobbyKey = key, backCode = back, opened = false, lastOk = 0, warned = false;
  const call = (f, ...a) => { try { if (typeof on[f] === 'function') on[f](...a); } catch (e) { console.warn(e); } };
  const packs = canUnpack();
  const pulse = createPulse({ answer: text => { if (ws && ws.readyState === 1) ws.send(text); }, limit: 90000 });   // (the host asks here every 20 s)
  let since = 0, heard = false;   // this try: when it began, and whether anything came
  const watch = setInterval(() => { if (closed) { clearInterval(watch); stopLooking(); } else { pulse.check(); hangs(); } }, 2000);
  /** A line that never opens (a dead Wi-Fi swallows it for minutes), or opens and nobody answers a friend who has a seat there: given up, and tried anew. (The table: openwatch.js) */
  const hangs = () => {
    const my = ws, ms = Date.now() - since;
    if (!my || !my.onclose || !(my.readyState === 0 && ms > 15000 || my.readyState === 1 && !heard && lobbyKey && ms > 25000)) return;
    const over = my.onclose; my.onopen = my.onmessage = my.onclose = null;
    try { my.close(); } catch { /* gone */ }
    over({ code: 1006 });
  };
  // (made before the line is there, so the hello is not late; without an answer in 4 seconds we go in as anybody)
  const proof = prove && !key ? Promise.race([Promise.resolve().then(() => prove(room, ask)).catch(() => ''), new Promise(r => setTimeout(r, 4000, ''))]) : null;
  const holds = seatHolder(url, () => !closed && opened && lobbyKey);
  // the network is back, or they look at this page again: try now, not at the end of a wait that grew to 10 s (the table does the same)
  const tryNow = ev => {
    if (closed) { stopLooking(); return; }
    if (ws && ws.readyState === 1) { if (ev?.type === 'online' && opened) { send({ type: 'ping' }); pulse.hurry(); } return; }   // (it looks open, but the network was gone meanwhile: does the host still hear us?)
    const stuck = ws && ws.readyState === 0 && Date.now() - since > 3000;   // (begun while there was no network)
    if (document.hidden || !stuck && (!timer || ws && ws.readyState < 2)) return;
    if (stuck) { ws.onclose = ws.onopen = null; try { ws.close(); } catch { /* gone */ } }
    clearTimeout(timer); retry = 0; open(true);
  };
  const PAGE = typeof document !== 'undefined' && typeof addEventListener === 'function';   // (the checks run without one)
  const stopLooking = () => { if (PAGE) { removeEventListener('online', tryNow); document.removeEventListener('visibilitychange', tryNow); } holds(); };
  if (PAGE) { addEventListener('online', tryNow); document.addEventListener('visibilitychange', tryNow); }
  function open(quiet) {
    timer = 0;
    if (closed) return;
    if (quiet !== true) call('onStatus', opened ? 'reconnecting' : 'connecting');
    let okAt = 0;
    try { ws = new WebSocket(asksWhy(url)); } catch (e) { schedule(); return; }
    const my = ws; since = Date.now(); heard = false;
    pulse.start(() => { my.close(); my.onclose?.({ code: 1006 }); my.onclose = null; });
    my.onopen = async () => {
      const friend = proof && !lobbyKey ? await proof : '';
      if (my === ws) send({ type: 'hello', room, name, key: lobbyKey, v: PROTOCOL, hb: 1, ...(isPhone() ? { phone: true } : {}), ...(packs ? { pack: 1 } : {}), app: app || '', ...(lobbyKey ? {} : { ask, ...(friend ? { friend } : {}), ...(pass ? { pass } : {}), ...(backCode ? { back: backCode } : {}) }) });
    };
    const take = text => {
      if (my !== ws) return;
      if (!String(text).startsWith('{"type":"alive"')) heard = true;
      if (pulse.heard(text)) return;
      let m; try { m = harmless(JSON.parse(text)); } catch { return; }
      switch (m.type) {
        case 'lobby': {
          // R15 live-friends (M3): a host with another protocol can't play with us: say so plainly, no reconnects
          const problem = versionProblem(m.protocol, m.app);
          goesOn = !!(m.copies && m.started);
          if (problem) { closed = true; clearTimeout(timer); try { my.close(); } catch { /* gone */ } call('onGone', problem, 'version'); break; }
          if (app && m.app && m.app !== app && !warned) { warned = true; call('onNotice', `Your host has Proliferate ${m.app}, you have ${app}. You can play together; if anything looks odd, both update.`); }
          opened = true; lastOk = Date.now(); okAt ||= lastOk; retry = 0; if (m.key) { lobbyKey = m.key; joined(url); } talk.link = m.talk; talk.free = !m.quick || m.typing === true; call('onStatus', 'open'); call('onLobby', m); if (deckWish && send({ type: 'deck', ...deckWish })) deckWish = null; break;
        }
        case 'waiting': retry = 0; okAt ||= Date.now(); call('onStatus', 'waiting', m.text || ''); call('onWaiting', m.text || ''); break;
        case 'start': call('onStart', m); break;
        case 'deckOk': call('onDeckOk', m); break;
        case 'deckOffered': call('onOffered', m.text || 'that deck'); break;   // 0.3.6
        case 'precons': call('onPrecons', (Array.isArray(m.names) ? m.names : []).filter(n => typeof n === 'string')); break;   // the ready-made decks the host has
        case 'deckError': call('onDeckError', m.text || m.error || 'The host refused that deck.', (Array.isArray(m.commanders) ? m.commanders : []).filter(n => typeof n === 'string'), !!m.keeps); break;   // keeps: the deck they had is still theirs
        case 'chat': call('onChat', m); break;
        case 'notice': call('onNotice', m.text || ''); break;
        case 'refused': case 'kicked': case 'closed': closed = true; call('onGone', (m.text || m.error || 'The room closed.') + (/\bask\b/i.test(m.text) ? '' : NEXT[m.type] || ''), m.back ? 'back' : m.type); break;
        case 'error': call('onNotice', m.error || m.text || 'Error'); break;
      }
    };
    my.onmessage = e => take(e.data);
    my.onclose = ev => {
      if (my !== ws) return;
      if (ev && ev.code === 4000) { closed = true; call('onGone', 'You opened this room in another window. Go on there, or press Join to play here.', 'replaced'); return; }
      if (ev && ev.code === 4001) { closed = true; call('onGone', 'The host closed the room.' + NEXT.closed, 'closed'); return; }
      if (closed) { call('onStatus', 'closed'); return; }
      // fb-0587: the relay says that the room is gone. Who sat there waits half an hour for a host who may come back, nobody else and no longer
      const dead = deadRoom(ev);
      if (dead === 'over' || dead && (dead === 'none' || !opened && !lobbyKey)) {
        closed = true; clearTimeout(timer);
        if (dead === 'over') call('onGone', 'Your host has closed this game room.' + NEXT.closed, 'closed'); else call('onGone', noRoomLine(room), 'unreachable');
        return;
      }
      if (okAt && Date.now() - okAt > 5000 && hostIsBack(ev)) { clearTimeout(timer); timer = setTimeout(open, 50 + Math.random() * 200, true); return; }
      // 0.3.6: with a key you have a seat there: the relay or the host's internet may be back in a minute (ten minutes at most)
      if (!opened && retry >= 2 && !(lobbyKey && Date.now() - began < 600000)) {
        closed = true;
        call('onStatus', 'connecting', 'Looking for the reason…');
        whyNoRoom(url, room).then(t => { if (!left) call('onGone', t, 'unreachable'); });
        return;
      }
      // 0.3.8: the first host waits for a friend's app to go on. After its three minutes and some more nobody will
      if (!opened && !offline() && Date.now() - began > 270000 && ranHere()) { closed = true; call('onGone', 'Your last game with friends is over. Nobody could go on with it.', 'closed'); return; }
      schedule();
    };
    if (packs) readPacked(my, { onText: take, onClose: my.onclose, onBad: () => { my.close(); my.onclose?.({ code: 1006 }); my.onclose = null; } });
  }
  let goesOn = false;   // 0.3.8: a running game that a friend's app may go on with
  const ranHere = () => { try { return !!savedSeats(url).find(s => s.key === lobbyKey)?.ran; } catch { return false; } };
  function schedule() {
    if (closed) return;
    clearTimeout(timer);
    const delay = Math.min(10000, 1000 * 2 ** retry);
    retry = Math.min(retry + 1, 5);
    const quiet = !((opened || lobbyKey) && retry > 2) ? ''
      : !opened && ranHere() ? "A friend's Proliferate needs about 3 minutes to go on with your game. You are back in your seat as soon as it does. "   // (0.3.8: the first host, back early)
      : goesOn ? "Your host's PC doesn't answer. Your seat is kept. If a friend here can run the game, it goes on there within about 3 minutes. "
      : "Your host's PC doesn't answer. If it only sleeps, your seat is kept. If Proliferate was closed there, ask your host for a new link. ";
    call('onStatus', 'reconnecting', `${offline() ? `You are offline. Check your Wi-Fi. ${opened ? 'Your seat is kept. ' : ''}` : quiet}Reconnecting in ${Math.round(delay / 1000)} s…`);
    timer = setTimeout(open, delay);
    if (opened && retry > 1) roomOver(url).then(t => { if (!t || closed || ws && ws.readyState === 1) return; closed = true; clearTimeout(timer); call('onGone', t + NEXT.closed, 'closed'); });
  }
  function send(obj) { if (ws && ws.readyState === 1) { ws.send(JSON.stringify(obj)); return true; } return false; }
  open();
  return {
    send,
    deck: obj => { const ok = opened && send({ type: 'deck', ...obj }); deckWish = ok ? null : obj; return ok; },
    /** 0.3.6: a deck an AI may play, if the host picks it. */
    offer: obj => opened && send({ type: 'deck', forAi: true, ...obj }),
    ready: on2 => send({ type: 'ready', ready: !!on2 }),
    chat: text => send({ type: 'chat', text: String(text || '').slice(0, 200) }),
    leave() { send({ type: 'leave' }); closed = left = true; clearTimeout(timer); setTimeout(() => { try { ws && ws.close(); } catch { /* gone */ } }, 150); },
    close() { closed = left = true; clearTimeout(timer); try { ws && ws.close(); } catch { /* gone */ } },
    get key() { return lobbyKey; },
    get open() { return !!ws && ws.readyState === 1 && Date.now() - lastOk >= 0; },
  };
}

/**
 * 0.3.8: the host's program is there and has no room with this code (it was closed or fell over, and was started again): what to say, else ''.
 * Home network only: there the host itself answers. Online it is the relay, and a host can still come back to it.
 */
const HOME_ROOM = /\/r\/[A-Za-z0-9]+\/?$/;
export async function roomOver(url, ask = typeof fetch === 'function' ? fetch : null) {
  if (!ask || !HOME_ROOM.test(String(url))) return '';
  const stop = new AbortController(), t = setTimeout(() => stop.abort(), 5000);
  try {
    const r = await ask(String(url).replace(/^ws/, 'http'), { cache: 'no-store', signal: stop.signal });
    return r.status === 404 && /No room here/.test(await r.text()) ? "Your host's Proliferate is running, but this game is no longer there." : '';
  } catch { return ''; } finally { clearTimeout(t); }
}

/** 0.3.8 host switching: "Ben's", "Ben's or Cara's", "your". */
export function whoseApp(names, me = '') {
  const l = names.map(String).sort((a, b) => (b === me) - (a === me)).map(n => n === me ? 'your' : `${n}'s`);
  return l.length < 2 ? l.join('') : `${l.slice(0, -1).join(', ')} or ${l.at(-1)}`;
}
/** These apps still catch up with the game. No word about how long: that depends on their PC. */
export function readyLine(names, me = '') { const who = whoseApp(names, me); return `${who[0].toUpperCase()}${who.slice(1)} Proliferate is getting ready to go on with the game.`; }
/**
 * 0.3.8 host switching: what happens to the game when the PC that runs it goes off. names = the people whose Proliferate could go on with it right now
 * (they sit here in the app and keep up; it changes during a game), null = not said (an older host, a home game): '' then.
 * host = whose PC runs it ('' = this one), me = who reads it.
 */
export function safeLine(names, { host = '', me = '', coming = [] } = {}) {
  if (!Array.isArray(names)) return '';
  const who = whoseApp(names, me);
  if (!who && coming.length) return host ? `The game runs on ${host}'s PC. ${readyLine(coming, me)}` : `The game runs on your computer. ${readyLine(coming, me)} Keep Proliferate open until then.`;
  if (!host) return who ? `If you close Proliferate or your computer goes off, the game goes on in ${who} Proliferate within about 3 minutes.` : "The game runs on your computer. Nobody else here can run it right now, so keep Proliferate open until the game ends.";
  return who ? `If ${host}'s PC goes off, the game goes on in ${who} Proliferate within about 3 minutes${names.includes(me) ? `, so keep ${names.length > 1 ? 'yours' : 'it'} open` : ''}.` : `The game runs on ${host}'s PC. Nobody else here can run it right now, so it ends if Proliferate is closed there.`;
}
/** A game that ran here goes on elsewhere: Play with friends goes back to the seat there by itself, as after a reload. why = 'away' (this PC was silent) or 'closed' (Proliferate was). */
export function returnTo(room, why) {
  saveRoom(room.url, { ...room, ran: true });
  try { sessionStorage.setItem('online.guest', JSON.stringify(room)); if (!sessionStorage.getItem('online.returns')) sessionStorage.setItem('online.returns', why); } catch { /* the page there offers the seat */ }
}
/** What to say when the seat is there again (once); '' = an ordinary return. */
export function returned() {
  let why = ''; try { why = sessionStorage.getItem('online.returns') || ''; sessionStorage.removeItem('online.returns'); } catch { /* private mode */ }
  return why === 'away' ? "This computer was offline or asleep, so the game went on in a friend's Proliferate. You are back in your seat." : why ? "The game went on in a friend's Proliferate. You are back in your seat." : '';
}
/** A table hosted here that may have gone on elsewhere while this app was closed (GET /api/online/info "back"). */
export function takeBack(info) {   // (the app keeps it until the seat is given up or the table is closed: also the next start goes back)
  const b = info?.back;
  if (!b || !b.url || !b.key) return false;
  let here = null; try { here = JSON.parse(sessionStorage.getItem('online.guest') || 'null'); } catch { /* nothing kept */ }
  if (here?.url) return here.url === b.url;   // this window sits there already, or at another table
  const known = savedSeats(String(b.url)).some(s => s.ran);
  returnTo({ url: String(b.url), code: String(b.code), name: String(b.name), key: String(b.key) }, 'closed');
  if (known) returned();   // (said the first time)
  return true;
}

/** 0.3.6: the relay kept our line while the host's was broken, and says that the host is there again: connect at once. */
export const hostIsBack = ev => ev?.code === 1012 && ev.reason === 'host is back';

/**
 * fb-0587: the room is gone, and the relay says so (4004) to a page that asks: 'over' = its host closed it, 'gone' = its host was away too long, but may
 * come back with it, 'none' = no such room, or closed long ago. '' = something else. An older relay and the home network don't know "?why" and refuse as ever.
 */
export const asksWhy = url => /\/g\/[A-Za-z0-9]+$/.test(String(url)) ? url + '?why' : url;
export const deadRoom = ev => ev?.code === 4004 && ['over', 'gone', 'none'].includes(ev.reason) ? ev.reason : '';
/** The room is over, or there is none with this code: that in one line, or '' (something else is wrong: the long text says what to do). */
export const nextGame = (text, why, code) => why === 'closed' ? 'This game is over: the host closed the room.' : text === noRoomLine(code) ? `There is no open game with the code ${code}. It may be over, or the code has a typo.` : '';
export const noRoomLine = code => `There is no open room with the code ${code}. Check the code with your host. If it is right, their room is closed or their PC is asleep: ask for a new link.`;

/** What to do next, after the host's own words. */
const NEXT = { closed: ' If you want to play on, ask them to open a new room and send you its link.', kicked: ' If that was a mistake, ask them.' };
const offline = () => typeof navigator !== 'undefined' && navigator.onLine === false;

/**
 * 0.3.6: this tab's number for joining this room, until the host's answer is here. An answer that got lost gave the friend a second seat
 * ("Ben (2)") at the next try, or "The room is full". Long and random: with it the host gives out the seat again.
 */
const askKey = url => 'online.ask.' + url;
function joinNumber(url) {
  let a = ''; try { a = sessionStorage.getItem(askKey(url)) || ''; } catch { /* private mode */ }
  if (a.length < 16) {
    a = [...crypto.getRandomValues(new Uint8Array(18))].map(b => b.toString(16).padStart(2, '0')).join('');
    try { sessionStorage.setItem(askKey(url), a); } catch { /* only for this try */ }
  }
  return a;
}
function joined(url) { try { sessionStorage.removeItem(askKey(url)); } catch { /* private mode */ } }

/** 0.3.6: no way into the room: the wrong code, the host's PC, or your own internet? A browser doesn't say, so this looks, and says what to do. */
export async function whyNoRoom(url, code, ask = typeof fetch === 'function' ? fetch : null) {
  if (offline()) return 'You are offline. Check your Wi-Fi, then press Join again.';
  const home = /\/r\/[^/]*$/.test(url), at = url.replace(/^ws/, 'http');
  let there = false, busy = false;
  const stop = new AbortController(), t = setTimeout(() => stop.abort(), 5000), look = async (path, mode) => { try { return await ask(at.replace(/\/[rg]\/[^/]*$/, path), { mode, cache: 'no-store', signal: stop.signal }); } catch { return null; } };
  if (home) there = !!await look('/app/version.json', 'no-cors');
  else {
    const r = await look('/health?rooms', 'cors');
    // (no answer we may read: an older relay, or Cloudflare's own page when the day's requests are used up. A plain "somebody is there" can be both)
    if (r) busy = !(there = r.ok !== false); else there = busy = !!await look('/health', 'no-cors');
  }
  clearTimeout(t);
  if (busy) return there ? `There is no open room with the code ${code}, or the online rooms are too busy right now. Check the code with your host. If it is right, wait a minute, then press Join again.`
    : 'The online rooms are too busy right now. Your code may be fine. Wait a few minutes, then press Join again.';
  if (there) return noRoomLine(code);
  return home ? "Your host's PC doesn't answer. Ask them to keep Proliferate open and the PC awake, and check that you are on the same Wi-Fi. Then press Join again."
    : "The online rooms can't be reached from here. Check your internet, wait a minute, then press Join again.";
}

/**
 * 0.3.6 "Talk on Discord": the voice room of this table. The room page learns the link from the host, the table shows the button too
 * (it runs in the same tab). Only for online games: without our relay there is no link and no button.
 */
const TALK = 'online.talk';
export const talk = {
  get link() { try { const l = sessionStorage.getItem(TALK) || ''; return /^https?:\/\/[^\s"'<>]+\/talk\/[A-Z0-9]{6}$/.test(l) ? l : ''; } catch { return ''; } },
  set link(l) { try { if (l) sessionStorage.setItem(TALK, l); else sessionStorage.removeItem(TALK); } catch { /* private mode: no button */ } },
  /** May people type here, or are there only the ready phrases? What the room said last: the table asks it only when the host's app is too old to say it itself. */
  get free() { try { return sessionStorage.getItem(TALK + '.free') === '1'; } catch { return false; } },
  set free(on) { try { sessionStorage.setItem(TALK + '.free', on ? '1' : '0'); } catch { /* private mode: only the ready phrases */ } },
  tip: 'Opens the voice room of your table on the Proliferate Discord. Everybody at this table gets the same room.',
  open() { if (this.link) window.open(this.link, '_blank', 'noopener'); },
};

/** The Mute button at a person's name in the room (join.html, views/online.js). */
export function muteButton(name) {
  const on = muted.has(name), n = String(name).replace(/[&<>"']/g, c => `&#${c.charCodeAt(0)};`);
  return `<button type="button" class="btn sm ghost" data-mute="${n}" aria-pressed="${on}" title="${on ? 'Show what they say again' : "Hide what they say. They don't notice."}">${on ? 'Muted' : 'Mute'}</button>`;
}

/** "Hide chat": at tables with strangers you read only the ready phrases, and write only them. Your own choice, kept for the next tables. */
const HIDE = 'online.hideTyped';
export const typed = {
  get hidden() { try { return localStorage.getItem(HIDE) === '1'; } catch { return false; } },
  set hidden(on) { try { if (on) localStorage.setItem(HIDE, '1'); else localStorage.removeItem(HIDE); } catch { /* private mode: this page only shows it */ } },
};
/** Is this line for your eyes? open = strangers sit at the table (among friends only Mute counts). */
export const readable = (line, open) => !muted.has(line.from) && !(open && typed.hidden && !QUICK_CHAT.includes(line.text));
/** The quiet line over the text field at a table with strangers. o = {quick, typing, phrases} of the room; an older host says no "typing". */
export const chatNote = o => o.typing === undefined ? 'Anybody can join this table, so there are only the ready phrases.' : o.phrases ? 'At this table there are only the ready phrases.'
  : typed.hidden ? 'Chat is hidden. You see the ready phrases.' : o.typing ? 'Keep it friendly. You can mute anyone.' : 'You have the ready phrases at this table.';

/** 0.3.6: people whose phrases and reminders you don't want to see, in this tab. Only you know. */
const MUTED = 'online.muted';
export const muted = {
  list() { try { return JSON.parse(sessionStorage.getItem(MUTED) || '[]') || []; } catch { return []; } },
  has(name) { return this.list().includes(name); },
  set(name, on) { const l = this.list().filter(n => n !== name); if (on) l.push(name); try { sessionStorage.setItem(MUTED, JSON.stringify(l.slice(-20))); } catch { /* private mode */ } },
};

/**
 * 0.3.6: the rooms this browser has a seat in, so a closed tab gets its seat back: {"url#name": {url, code, name, key, at}}, a room lives 12 hours.
 * By name too: two friends may use one browser, each has a seat.
 * Only the key brings the seat back; nobody else has it.
 */
const ROOMS = 'online.rooms', ROOM_MS = 12 * 3600_000;
function rooms() {
  let all; try { all = JSON.parse(localStorage.getItem(ROOMS) || '{}') || {}; } catch { all = {}; }
  return Object.fromEntries(Object.entries(all).filter(([, r]) => r && r.key && Date.now() - r.at < ROOM_MS).sort((a, b) => b[1].at - a[1].at).slice(0, 8));
}
const keepRooms = all => { try { localStorage.setItem(ROOMS, JSON.stringify(all)); } catch { /* private mode: only while the tab is open */ } };
export function saveRoom(url, { code, name, key, ran }) { keepRooms({ ...rooms(), [url + '#' + name]: { url, code, name, key, at: Date.now(), ...(ran ? { ran: true } : {}) } }); }   // ran: this PC ran that game (0.3.8)
/** The seats in this room, or in the newest one (no url): [{url, code, name, key}]. */
export function savedSeats(url) { const all = Object.values(rooms()); return all.filter(r => r.url === (url || all[0].url)); }
/**
 * 0.3.8: the host has no new seat for us (the game is running, the link is an old one), but this browser has a seat there under this very name:
 * the key to go back with, else ''. Who opens the link again and presses Join, not "Go back as Gus", means that seat.
 */
export function seatInstead(url, name, why) {
  const n = String(name || '').trim().toLowerCase();
  return ['back', 'refused'].includes(why) && n && n !== 'friend' && savedSeats(url).find(s => s.name.toLowerCase() === n)?.key || '';
}
/**
 * 0.3.8: does another open tab of this browser sit on this seat right now? Then nobody goes back to it without a click (two people at one PC).
 * A tab that was closed, or a phone put to sleep, doesn't answer: the seat is free to go back to. Without BroadcastChannel we can't tell: true.
 */
const SEATS = 'online.seats';
export function seatHeld(url, key, ms = 400) {
  if (typeof BroadcastChannel !== 'function') return Promise.resolve(true);
  return new Promise(done => {
    const c = new BroadcastChannel(SEATS), end = held => { clearTimeout(t); c.close(); done(held); }, t = setTimeout(end, ms, false);
    c.onmessage = e => { if (e.data && e.data.held === url + '#' + key) end(true); };
    c.postMessage({ who: url + '#' + key });
  });
}
/** The other side: this tab answers for the seat it has. Returns what ends it. */
function seatHolder(url, key) {
  if (typeof BroadcastChannel !== 'function' || typeof document === 'undefined') return () => {};
  const c = new BroadcastChannel(SEATS);
  c.onmessage = e => { const k = key(); if (k && e.data && e.data.who === url + '#' + k) c.postMessage({ held: e.data.who }); };
  return () => c.close();
}
/** The one seat this browser has in this room, if no open tab has it: whoever opens the link again is back without a click. Else null. */
export async function seatToGoBack(url) {
  const l = savedSeats(url);
  return l.length === 1 && !await seatHeld(url, l[0].key) ? l[0] : null;
}

/** 0.3.8: a refusal that ends by itself: 'full' (the host can add a seat), 'running' (the game ends one day), else ''. The words of every host since 0.3.6. */
export const refusedForNow = (why, text) => why === 'refused' && /^Every seat (for a friend )?is taken\b/.test(text) ? 'full' : why === 'back' && /^The game is already running\b/.test(text) ? 'running' : '';
/** What to read meanwhile: nobody has to press Join again and again. */
export const WAITS = {
  full: 'Every seat is taken. Your host sees your name and can add a seat for you. Keep this page open: you go in by yourself.',
  running: 'The game is already running. If you were in it, ask your host for a return code and type it here. If not, keep this page open: you go in by yourself when the game is over and a seat is free.',
};
/**
 * Asks for a seat again and again, without a word on the screen, until there is one: onSeat(key). onWait(kind) when the reason changes, onEnd(text, why) when it is
 * no use any more. Returns {stop()}. A phone in the pocket doesn't ask: it would take a seat nobody sits on.
 */
export function waitForSeat(url, o, { onSeat, onWait, onEnd }, first = 'full') {
  let kind = first, timer = 0, line = null, over = false;
  const until = Date.now() + 3 * 3600_000, next = () => { clearTimeout(timer); timer = setTimeout(ask, (kind === 'full' ? 8000 : 30000) * (0.9 + Math.random() * 0.2)); };
  const stop = () => { over = true; clearTimeout(timer); line?.close(); line = null; };
  const ask = () => {
    if (over) return;
    if (document.hidden && isPhone()) { next(); return; }
    if (Date.now() > until) { stop(); onEnd('', ''); return; }
    line = connectLobby(url, { ...o, onWaiting: () => { stop(); onSeat(''); }, onLobby: m => { stop(); onSeat(m.key); }, onGone: (t, why) => {
      line = null; if (over) return;
      const now = refusedForNow(why, t);
      // (a room that is gone isn't asked for again: the relay takes that for somebody who tries codes)
      if (!now && (why !== 'unreachable' || /^There is no open room/.test(t))) { stop(); onEnd(t, why); return; }
      if (now && now !== kind) { kind = now; onWait(kind); }
      next();
    } });
  };
  next();
  return { stop };
}

/** One seat (its key), or all of a room. */
export function forgetRoom(url, key) { keepRooms(Object.fromEntries(Object.entries(rooms()).filter(([, r]) => r.url !== url || key && r.key !== key))); }
/**
 * 0.3.9: you are out of this game and left the table while the others play on. Play with friends took you back to it every time, so there was no
 * way into another game. Now nothing goes back by itself; the page still offers it (to watch, or for the next game in that room).
 */
export function leaveSeat(url) {
  try { const s = JSON.parse(sessionStorage.getItem('online.guest') || 'null'); if (s?.url === url) sessionStorage.removeItem('online.guest'); } catch { /* private mode */ }
  const all = rooms(); for (const [k, r] of Object.entries(all)) if (r.url === url) all[k] = { ...r, out: true };
  keepRooms(all);
}
/** Is the seat gone for good (not only open in another window, or the room out of reach)? Then the browser forgets it. */
export const seatGone = why => ['kicked', 'closed', 'back'].includes(why);

/** The table joins with the seat token the host gave out (common/game.js mountGame / table.js read it from here). */
export function rememberSeat(url, token) {
  // 0.3.6: this tab's own first (table.js myToken): two friends in one browser took each other's seat at a reconnect
  try { sessionStorage.setItem('play.token.' + url, token); localStorage.setItem('play.token.' + url, token); } catch { /* private mode: the table asks the lobby again */ }
}

/** One seat row's text: "Gus · Elves (Lathril)". */
/** How an AI plays, in a word a newcomer knows (the server's names: AiStyles). */
export const styleWord = id => ({ Default: 'Balanced', Cautious: 'Careful', Reckless: 'Aggressive' }[id] || id);
export function seatLine(s, anyone) {   // (anyone = a table that anybody can join: no friends)
  const who = s.kind === 'open' ? 'Open seat' : s.name || '';
  const deck = s.deck ? `${s.deck}${s.commander ? ` (${s.commander})` : ''}` : '';
  if (s.kind === 'open') return { who, deck: s.left ? `${s.left} left. The seat is free` : `Waiting for a ${anyone ? 'player' : 'friend'}` };
  if (s.kind === 'ai' && s.style) return { who, deck: `${deck} · plays: ${styleWord(s.style).toLowerCase()}` };
  return { who, deck: s.offers ? `${deck}${deck ? ' · ' : ''}offers ${s.offers} for an AI` : deck };
}
