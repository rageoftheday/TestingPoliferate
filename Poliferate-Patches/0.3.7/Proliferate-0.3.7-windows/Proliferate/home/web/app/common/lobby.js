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
  const watch = setInterval(() => { if (closed) clearInterval(watch); else pulse.check(); }, 2000);
  // (made before the line is there, so the hello is not late; without an answer in 4 seconds we go in as anybody)
  const proof = prove && !key ? Promise.race([Promise.resolve().then(() => prove(room, ask)).catch(() => ''), new Promise(r => setTimeout(r, 4000, ''))]) : null;
  function open(quiet) {
    if (closed) return;
    if (quiet !== true) call('onStatus', opened ? 'reconnecting' : 'connecting');
    let okAt = 0;
    try { ws = new WebSocket(url); } catch (e) { schedule(); return; }
    const my = ws;
    pulse.start(() => { my.close(); my.onclose?.({ code: 1006 }); my.onclose = null; });
    my.onopen = async () => {
      const friend = proof && !lobbyKey ? await proof : '';
      if (my === ws) send({ type: 'hello', room, name, key: lobbyKey, v: PROTOCOL, hb: 1, ...(isPhone() ? { phone: true } : {}), ...(packs ? { pack: 1 } : {}), app: app || '', ...(lobbyKey ? {} : { ask, ...(friend ? { friend } : {}), ...(pass ? { pass } : {}), ...(backCode ? { back: backCode } : {}) }) });
    };
    const take = text => {
      if (my !== ws || pulse.heard(text)) return;
      let m; try { m = harmless(JSON.parse(text)); } catch { return; }
      switch (m.type) {
        case 'lobby': {
          // R15 live-friends (M3): a host with another protocol can't play with us: say so plainly, no reconnects
          const problem = versionProblem(m.protocol, m.app);
          if (problem) { closed = true; clearTimeout(timer); try { my.close(); } catch { /* gone */ } call('onGone', problem, 'version'); break; }
          if (app && m.app && m.app !== app && !warned) { warned = true; call('onNotice', `Your host has Proliferate ${m.app}, you have ${app}. You can play together; if anything looks odd, both update.`); }
          opened = true; lastOk = Date.now(); okAt ||= lastOk; retry = 0; if (m.key) { lobbyKey = m.key; joined(url); } talk.link = m.talk; call('onStatus', 'open'); call('onLobby', m); if (deckWish && send({ type: 'deck', ...deckWish })) deckWish = null; break;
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
      if (okAt && Date.now() - okAt > 5000 && hostIsBack(ev)) { clearTimeout(timer); timer = setTimeout(open, 50 + Math.random() * 200, true); return; }
      // 0.3.6: with a key you have a seat there: the relay or the host's internet may be back in a minute (ten minutes at most)
      if (!opened && retry >= 2 && !(lobbyKey && Date.now() - began < 600000)) {
        closed = true;
        call('onStatus', 'connecting', 'Looking for the reason…');
        whyNoRoom(url, room).then(t => { if (!left) call('onGone', t, 'unreachable'); });
        return;
      }
      schedule();
    };
    if (packs) readPacked(my, { onText: take, onClose: my.onclose, onBad: () => { my.close(); my.onclose?.({ code: 1006 }); my.onclose = null; } });
  }
  function schedule() {
    if (closed) return;
    clearTimeout(timer);
    const delay = Math.min(10000, 1000 * 2 ** retry);
    retry = Math.min(retry + 1, 5);
    call('onStatus', 'reconnecting', `${offline() ? `You are offline. Check your Wi-Fi. ${opened ? 'Your seat is kept. ' : ''}` : opened && retry > 2 ? "Your host's PC doesn't answer. Ask them whether it is asleep or Proliferate is closed. Your seat is kept. " : ''}Reconnecting in ${Math.round(delay / 1000)} s…`);
    timer = setTimeout(open, delay);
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

/** 0.3.6: the relay kept our line while the host's was broken, and says that the host is there again: connect at once. */
export const hostIsBack = ev => ev?.code === 1012 && ev.reason === 'host is back';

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
  if (there) return `There is no open room with the code ${code}. Check the code with your host. If it is right, their room is closed or their PC is asleep: ask for a new link.`;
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
  tip: 'Opens the voice room of your table on the Proliferate Discord. Everybody at this table gets the same room.',
  open() { if (this.link) window.open(this.link, '_blank', 'noopener'); },
};

/** The Mute button at a person's name in the room (join.html, views/online.js). */
export function muteButton(name) {
  const on = muted.has(name), n = String(name).replace(/[&<>"']/g, c => `&#${c.charCodeAt(0)};`);
  return `<button type="button" class="btn sm ghost" data-mute="${n}" aria-pressed="${on}" title="${on ? 'Show what they say again' : "Hide what they say. They don't notice."}">${on ? 'Muted' : 'Mute'}</button>`;
}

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
export function saveRoom(url, { code, name, key }) { keepRooms({ ...rooms(), [url + '#' + name]: { url, code, name, key, at: Date.now() } }); }
/** The seats in this room, or in the newest one (no url): [{url, code, name, key}]. */
export function savedSeats(url) { const all = Object.values(rooms()); return all.filter(r => r.url === (url || all[0].url)); }
/** One seat (its key), or all of a room. */
export function forgetRoom(url, key) { keepRooms(Object.fromEntries(Object.entries(rooms()).filter(([, r]) => r.url !== url || key && r.key !== key))); }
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
export function seatLine(s) {
  const who = s.kind === 'open' ? 'Open seat' : s.name || '';
  const deck = s.deck ? `${s.deck}${s.commander ? ` (${s.commander})` : ''}` : '';
  if (s.kind === 'open') return { who, deck: s.left ? `${s.left} left. The seat is free` : 'Waiting for a friend' };
  if (s.kind === 'ai' && s.style) return { who, deck: `${deck} · plays: ${styleWord(s.style).toLowerCase()}` };
  return { who, deck: s.offers ? `${deck}${deck ? ' · ' : ''}offers ${s.offers} for an AI` : deck };
}
