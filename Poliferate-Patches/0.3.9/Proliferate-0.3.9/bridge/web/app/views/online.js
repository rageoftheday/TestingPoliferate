// Proliferate: "Play with friends" (docs/MULTIPLAYER.md). Host a room (Forge runs the game on your PC; friends join with
// a code and bring their own deck; empty seats get an AI) or join a friend's room. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { api, get, post } from '../common/api.js';
import { h, esc, icon, glyph, toast, confirmDialog, deckTitle, isDeckFile } from '../common/ui.js';
import { ensureExtras, tileBracket, tileShort } from '../common/decktile.js';
import { preconOptions, preconTitle } from '../common/precons.js';
import { chooseDeck, pasteDeck } from '../common/deckchoose.js';
import { audioWithFriends } from '../common/audio.js';
import { mountGame, unmountGame, gameMounted, gameState, lastWs } from '../common/game.js';
import { QUICK_CHAT, guestTarget, cleanRelay, connectLobby, nextGame, rememberSeat, seatLine, styleWord, saveRoom, savedSeats, seatInstead, seatToGoBack, refusedForNow, waitForSeat, WAITS, forgetRoom, seatGone, muted, muteButton, talk, typed, readable, chatNote, takeBack, returned, whoseApp } from '../common/lobby.js';
import { returnCode } from '../common/backcode.js';
import { qrSvg } from '../common/qr.js';            // R21 connect: the invite as a QR code (made here, no outside service)
import { androidApp } from '../common/platform.js';   // R21 connect: "this phone" wording when the phone app hosts
import { roomNews, whileAway } from '../common/joinnotes.js';
import { taker } from '../common/friendnews.js';
import { awayNote, plainName, tellChoice } from '../common/awaynote.js';
import { createFriends, bracketSeg, bracketSays } from './friends.js';   // 0.3.6: Friends, Host a game, Join a game
import { tableWord } from '../common/findgame.js';
import { onlineEnabled, comingSoonHtml } from '../common/features.js';   // a build without online play shows "Coming soon"
const DEV = androidApp ? 'phone' : document.documentElement.classList.contains('mac') ? 'Mac' : 'PC';   // 2026-12-20 Mac app: "Mac"   // R23 shell: the app on a phone says "phone" where the PC build says "PC"
// R29 screens (m05): the phone app is also known from the server (/api/status platform, html.android), not only the UA
const onAndroid = () => androidApp || document.documentElement.classList.contains('android');
const onPhone = () => document.documentElement.classList.contains('phone');

const KEY = 'app.online';      // {name, relay, tab, join, format, deck, seats, lan, online, internet, strict, strongAi}  (R16 upnp: internet)
const SESSION = 'online.guest'; // {url, code, key, name}: a reload goes back to the same room and seat

function loadOpts() { try { return JSON.parse(localStorage.getItem(KEY) || '{}') || {}; } catch { return {}; } }
function saveOpts(o) { try { localStorage.setItem(KEY, JSON.stringify(o)); } catch { /* private mode */ } }

export async function render(view, params = {}) {
  // a build with release.properties online=off has no online play: no Host / Join, no requests to
  // /api/online (the server answers them with 404 "disabled" anyway); an invite deep link (#/online?join=...) lands here too
  if (!(await onlineEnabled())) {
    if (!view.isConnected) return () => {};
    view.innerHTML = comingSoonHtml();
    try { sessionStorage.removeItem(SESSION); } catch { /* private mode */ }
    return () => {};
  }
  const opts = loadOpts();
  let alive = true, poll = 0, lobby = null, restoreFetch = null;
  let info = { relayDefault: '', relayConfigured: false, lanPort: 7780, addresses: [], ready: false, hosting: false, graceSeconds: 180,
    appVersion: '', idleWarnSeconds: 120, tailscale: [] };   // R15 live-friends: version (M3), idle limit (M4), Tailscale (S8)
  let deckList = { mine: [], precons: [] };
  const relay = () => cleanRelay(opts.relay != null && opts.relay !== '' ? opts.relay : info.relayDefault);
  // 0.3.6: who may join the table I host: friends only (or whoever has the link), or anyone from the open list. Friends only again for every new table.
  let hostOpen = false, hostBracket = 0;
  // 2026-12-17 house rules: the host's "Allow banned cards": off for every new room, never saved with the options
  let hostHouse = false;

  view.classList.add('wide');
  view.innerHTML = `
    <div class="page-head">
      <div><div class="eyebrow">Multiplayer</div><h1>Play with friends</h1>
        <p>Everybody brings their own deck.</p></div>
    </div><button type="button" id="olUp" data-tab="friends" hidden></button>
    <div id="olBody"></div>
    <details class="panel ol-settings" id="olSettings">
      <summary><b>Online rooms</b> <span class="dim small" id="olRelayState"></span></summary>
      <div class="ol-set-body">
        <label class="field">Relay server address
          <input type="url" id="olRelay" placeholder="wss://relay.example.org" spellcheck="false" autocomplete="off"></label>
        <p class="small dim" id="olRelayNote"></p>
        <div class="row"><button type="button" class="btn sm" id="olRelaySave">Save</button><button type="button" class="btn sm ghost" id="olRelayReset">Use the default</button></div>
      </div>
    </details>`;
  const body = view.querySelector('#olBody');
  const $ = s => view.querySelector(s);

  try { info = { ...info, ...(await get('/api/online/info')) }; } catch (e) {
    // R15 screens-settings: "needs a newer server" only for a server without the route (404); a server that did not
    // answer (busy, restarting) says so and offers Try again (it read "needs a newer server: Can't reach the server")
    if (!view.isConnected) return () => {};
    const old = e && e.kind === 'missing';
    body.innerHTML = `<div class="notice bad">${icon('warn')}<div>${old ? 'Play with friends needs a newer version of Proliferate.' : esc(e.message)}
      ${old ? '' : '<div style="margin-top:8px"><button type="button" class="btn sm" id="olRetry">Try again</button></div>'}</div></div>`;
    $('#olSettings').hidden = true;   // its buttons are wired only once the server has answered
    const retry = body.querySelector('#olRetry');
    if (retry) retry.onclick = () => window.dispatchEvent(new HashChangeEvent('hashchange'));   // the router draws this screen again
    return () => {};
  }
  takeBack(info);   // 0.3.8: a table of mine that may have gone on elsewhere
  // R15 live-friends: a failed deck list (busy server) left an empty picker with no word why; now it says so + Try again
  let deckLoadFailed = false;
  try { deckList = await api.decks(); } catch { deckLoadFailed = true; }
  await Promise.race([ensureExtras(), new Promise(r => setTimeout(r, 800))]);   // 0.3.6 my-cards: the brackets beside the names
  // the last deck again; for the first time the newest one of mine, else a ready-made one: nobody has to choose before they can play
  const READY = 'random:';
  function deckNow(v = '') {
    const mine = (deckList.mine || []).filter(isDeckFile), t = deckList.mtimes || {};
    if (deckLoadFailed || v === READY || v.startsWith('precon:') || v.startsWith('file:') && mine.includes(v.slice(5))) return v;
    return mine.length ? 'file:' + mine.reduce((a, b) => (t[b] || 0) > (t[a] || 0) ? b : a) : READY;
  }
  const freshDecks = () => { opts.deck = deckNow(opts.deck); if (opts.guestDeck) opts.guestDeck = deckNow(opts.guestDeck); };   // (a deck that is deleted by now: the newest one of mine, for a guest too)
  freshDecks();
  /** "A ready-made deck" becomes one with a name, so a changed setting of the room doesn't deal another one. */
  const settled = (v, format, bracket = 0) => {
    const all = deckList.precons || [];
    if (v !== READY || !all.length || format === 'constructed') return v;
    const fit = bracket ? bracketDecks().pre.filter(d => d.bracket && d.bracket <= bracket) : [], top = Math.max(...fit.map(d => d.bracket)), l = fit.length ? fit.filter(d => d.bracket === top).map(d => d.v.slice(7)) : all.map(p => p.name || p);   // (for a table with a bracket: one that fits)
    return 'precon:' + l[Math.floor(Math.random() * l.length)];
  };
  /** Every deck somebody can bring, with its bracket (0 = none, or not known yet). */
  function bracketDecks() {
    const b = key => /^B\d$/.test(tileShort(key)) ? tileBracket(key).bracket : 0, t = deckList.mtimes || {};
    return { mine: (deckList.mine || []).filter(isDeckFile).map(f => ({ v: 'file:' + f, title: deckTitle(f), bracket: b('file:' + f), at: t[f] || 0 })),
      pre: (deckList.precons || []).map(p => p.name || p).map(n => ({ v: 'precon:' + n, title: preconTitle(n), bracket: b('precon:' + n) })) };
  }
  const deckRetryNote = () => deckLoadFailed
    ? `<p class="small ol-bad" style="margin-top:6px">Your decks could not be loaded. <button type="button" class="btn sm" data-deck-retry>Try again</button></p>` : '';
  body.addEventListener('click', async e => {
    const b = e.target.closest('[data-deck-retry]');
    if (!b) return;
    b.disabled = true;
    try { deckList = await api.decks(); deckLoadFailed = false; } catch { deckLoadFailed = true; }
    if (!alive) return;
    const sel = body.querySelector('#olDeck, #olMyDeck, #olGDeck, #frDeck');
    if (!deckLoadFailed) freshDecks();
    if (sel) sel.innerHTML = deckOptions(sel.id === 'olGDeck' ? opts.guestDeck || opts.deck : opts.deck);
    b.closest('p').outerHTML = deckRetryNote() || '<span></span>';
  });

  // ------------------------------------------------------------------ relay setting
  function renderRelay() {
    const r = relay();
    $('#olRelay').value = opts.relay != null ? opts.relay : '';
    $('#olRelay').placeholder = info.relayDefault || 'wss://relay.example.org';
    $('#olRelayState').textContent = r ? '· online codes on' : '· online codes off';
    $('#olRelayNote').innerHTML = r
      ? `Online rooms go through <code>${esc(r)}</code>. The relay only passes messages between you and your friends; it never sees your deck files.`
      : 'No relay is set up, so online codes are off. Friends on the same home network (Wi-Fi) can still join with your address. Online codes will work once a relay address is filled in above or comes with an update.';
  }
  $('#olRelaySave').onclick = () => {
    const v = $('#olRelay').value.trim();
    if (v && !cleanRelay(v)) { toast('A relay address starts with wss:// (or ws:// for testing).', 'bad'); return; }
    opts.relay = v; saveOpts(opts); renderRelay(); F?.open(true); renderTab(); toast(v ? 'Relay address saved' : 'Relay address cleared');
  };
  $('#olRelayReset').onclick = () => { delete opts.relay; saveOpts(opts); renderRelay(); F?.open(true); renderTab(); };
  renderRelay();

  // ------------------------------------------------------------------ tabs
  // the first page (two choices and a box for a link, friends.js friendsTab); behind its "More options": people, find, host, join, each with a way back
  // R18 lab (screens reopen at the start): the same page first on every visit (without online rooms: Host); a room you are in still opens its own
  const lite = document.documentElement.classList.contains('lite');   // the light version for phones only joins
  let tab = lite ? 'join' : relay() ? 'friends' : 'host', F = null;
  if (!lite && ['friends', 'people', 'find', 'host', 'join'].includes(params?.tab)) tab = params.tab;
  if (opts.tab) { delete opts.tab; saveOpts(opts); }
  const saved = (() => { try { return JSON.parse(sessionStorage.getItem(SESSION) || 'null'); } catch { return null; } })();
  if (saved && saved.url) tab = 'join';
  if (info.hosting) tab = 'host';
  // R22 p2p: an invite link opened in the phone app (#/online?join=ip:port/CODE, MainActivity) fills in Join
  // 0.3.6: or proliferate://join/CODE on a computer (JoinLink.java)
  let linkWaits = false;   // the link is for another room than the one we are in: asked below, once the page is there
  if (params && params.join) {
    opts.join = String(params.join).slice(0, 200); saveOpts(opts);
    if (info.hosting || (saved && saved.url)) linkWaits = !(saved && saved.url && saved.url.endsWith('/' + opts.join.toUpperCase())); else tab = 'join';
  }
  // 0.3.6: the link of a table that looks for players on Discord (#/online?table=..., JoinLink.java): shown on the first page; the person asks
  const seekLink = /^[A-HJ-NP-Z2-9]{16}$/.test(params?.table || '') ? params.table : '';
  if (seekLink && !info.hosting && !(saved && saved.url)) tab = 'friends';
  const askAt = /^[\w-]{6,40}$/.test(params?.ask || '') && !info.hosting && !(saved && saved.url) ? params.ask : '';   // "Join" on the card in the menus
  if (askAt) tab = 'friends';
  // (the first page stays open beside a room; its button "Go to my table" brings you back)
  view.addEventListener('click', e => {
    const to = e.target.closest?.('[data-tab]')?.dataset.tab;
    if (!to) return;
    if (info.hosting && (to === 'join' || to === 'find')) { toast('Close your table first.'); return; }
    if (lobby && (to === 'host' || to === 'find')) { toast('Leave the table first.'); return; }
    show(to);
  });
  function show(to) { tab = to; renderTab(); const m = document.getElementById('main'); if (m) m.scrollTop = 0; }
  /** A room of our own or of a friend is in the way of another one. Asks, and leaves it. */
  async function leaveFirst(what) {
    if (info.hosting) {
      if (!(await confirmDialog('Close your table?', `You have to close your own table to ${what}. Whoever sits there is told.`, 'Close it and go', 'danger'))) return false;
      try { await post('/api/online/stop', {}); } catch (e) { toast(e.message, 'bad'); return false; }
      info.hosting = false;
    }
    if (lobby && gState?.status === 'reconnecting' && !gState.lobby?.started) { leaveRoom(); return true; }   // (that host is gone: nothing to ask about)
    if (lobby) {
      if (!(await confirmDialog('Leave this table?', `You have to leave this table to ${what}.`, 'Leave and go', 'danger'))) return false;
      leaveRoom();
    }
    return true;
  }
  function leaveRoom() {
    if (lobby) lobby.leave();
    if (gState && !(gState.lobby && gState.lobby.started)) { forgetRoom(gState.url, gState.lobby?.key || 'none'); if (info.copies) post('/api/online/heir', { stop: true, back: true }).catch(() => {}); }   // (in a running game the seat waits)
    lobby = null; gState = null;
    try { sessionStorage.removeItem(SESSION); } catch { /* ignore */ }
    if (F?.view?.knock) F.call('unknock');
  }
  /** The way back is on every page but the first; the relay setting only where a table is set up or a code typed. */
  function bars() {
    const room = info.hosting && tab === 'host' || lobby && tab === 'join';
    const sub = tab !== 'friends' && !lite, up = $('#olUp'), head = $('.page-head'), was = head.querySelector('.back-btn');
    up.toggleAttribute('data-back-here', sub);   // (shell.js goBack: also Esc, the mouse's back button and Android's)
    if (sub && !was) { const w = document.createElement('div'); w.className = 'head-back ol-head-back'; w.innerHTML = '<button type="button" class="btn sm ghost back-btn" title="Back to Play with friends"><span aria-hidden="true">←</span> Back</button>'; w.firstChild.onclick = () => up.click(); const t = head.firstElementChild; head.prepend(w); w.append(t); }
    else if (!sub && was?.closest('.ol-head-back')) was.parentNode.replaceWith(was.nextElementSibling);
    const nav = document.querySelector('.nav-item[data-route="online"]');
    if (nav) nav.onclick = sub ? () => { if (alive && /^#\/?online$/.test(location.hash)) up.click(); } : null;   // (Friends list, then "Play with friends" in the menu: the address stays the same, so nothing happened)
    news();
    $('#olSettings').hidden = !!relay() && (room || !['host', 'join'].includes(tab));
  }
  /** The number of news, on the way back to the page where they stand. */
  function news() {
    const b = $('.page-head .back-btn'), v = F?.view;
    if (b) badge(b, v && tab !== 'friends' ? v.invites.length + v.asks.length + (info.hosting && tab !== 'host' ? v.knocks.length : 0) : 0);
  }
  function renderTab() {
    stopWait();   // (another page of this screen: they don't wait any more)
    bars();
    clearInterval(poll); poll = 0;
    if (F && ['friends', 'people', 'find'].includes(tab)) { audioWithFriends(!!(lobby || info.hosting)); F[tab + 'Tab'](); return; }
    F?.away();
    if (tab === 'host') info.hosting ? hostLobby() : hostSetup();
    else if (lobby) guestLobbyView(); else joinSetup();
  }

  // ------------------------------------------------------------------ deck picker (your own decks / precons)
  function deckOptions(selected) {
    const mine = (deckList.mine || []).filter(isDeckFile);
    const pre = (deckList.precons || []).map(p => p.name ? p : { name: p }), br = key => tileShort(key) ? ` (${tileShort(key)})` : '';
    return `${deckLoadFailed ? '<option value="">Choose a deck…</option>' : `<option value="${READY}" ${selected === READY ? 'selected' : ''}>A ready-made deck</option>`}
      ${mine.length ? `<optgroup label="My decks">${mine.map(f => `<option value="file:${esc(f)}" ${selected === 'file:' + f ? 'selected' : ''}>${esc(deckTitle(f))}${br('file:' + f)}</option>`).join('')}</optgroup>` : ''}
      ${preconOptions(pre, esc, i => br(i.value), selected)}`;
  }
  /** 0.3.6: which deck an AI seat plays: a random precon, one of mine, a precon, or one a friend in the room offers. */
  const aiDeckOptions = (selected, offers = []) => `<option value="">Random precon</option>`
    + (offers.length ? `<optgroup label="Offered at your table">${offers.map(o => `<option value="offer:${esc(o.id)}" ${selected === 'offer:' + o.id ? 'selected' : ''}>${esc(o.offers)} (${esc(o.name)})</option>`).join('')}</optgroup>` : '')
    + deckOptions(selected).replace(/<option.*?<\/option>/, '');
  const specOf = v => v === READY ? { random: true } : v.startsWith('file:') ? { file: v.slice(5) } : v.startsWith('precon:') ? { precon: v.slice(7) } : null;

  // ------------------------------------------------------------------ friends, open tables (views/friends.js)
  /** The number in the link of a message on Discord, or ''. */
  const seekOf = text => (/\/t\/([A-HJ-NP-Z2-9]{16})(?![A-Z0-9])/i.exec(text) || ['', ''])[1].toUpperCase();
  const IN = 'online.letin';   // the pass we went in with (a page drawn again doesn't go in twice)
  F = createFriends({
    typing: () => !!info.typing,
    body, opts, save: () => saveOpts(opts), relay, deckOptions, deckNote: deckRetryNote, show, leaveFirst,
    goesOn: () => !!info.copies, hosting: () => !!info.hosting, seated: () => !!lobby, device: onAndroid() ? 'phone' : DEV,
    /** The link or code of the first page: the Join page does the rest, and says what is wrong there. */
    async joinWith(text) {
      const seek = seekOf(text);
      if (!seek) try { guestTarget(text, relay()); } catch (e) { return e.message; }   // (said right there, beside the box)
      if (!(await leaveFirst('join the other one'))) return '';
      if (seek) { show('friends'); F.peek(seek); return ''; }
      opts.join = text.slice(0, 200); saveOpts(opts); if (specOf(opts.deck)) opts.guestDeck = opts.deck; show('join'); body.querySelector('#olJCode').value = text; body.querySelector('#olJoin').onclick();
      return '';
    },
    protocol: () => info.protocol || 0, decks: bracketDecks, settled, specOf: v => specOf(v),
    /** Host a game, while my table waits: the room as it is now (null: the server didn't answer), closed without a question, or started. */
    async room() { try { const v = await get('/api/online/lobby'); if (alive) roomNews(v); if (!v.hosting) info.hosting = false; return v; } catch { return null; } },
    async closeTable() { try { await post('/api/online/stop', {}); info.hosting = false; } catch (e) { toast(e.message, 'bad'); } if (alive) { bars(); F.poll(); } },
    lastPlayed: () => [...played.values()].at(-1),
    /** The seats this app has in a friend's room (the newest one), from before it was closed. */
    seats: savedSeats, goBack(s) { if (s) { tab = 'join'; startGuest(s.url, s.code, s.name, s.key); renderTab(); } }, forgetSeats() { const s = savedSeats(); if (s.length) forgetRoom(s[0].url); },
    /** The few choices of the first page -> a room. Seats nobody takes get an AI at the start. */
    async openTable({ open, bracket = 0, people, format, deck, quiet, seek }) {
      deck = settled(deck, format, bracket);
      const r = await post('/api/online/host', { name: opts.name || 'Host', format, deck: specOf(deck), seats: Array.from({ length: people - 1 }, () => ({ kind: 'friend' })),
        lan: opts.lan !== false, online: true, internet: false, relay: relay(), strict: !!opts.strict, strongAi: !!opts.strongAi, houseRules: false, open, bracket, ...(seek ? { seek } : {}) });
      if (!r || r.ok === false) throw new Error((r && r.error) || 'The table could not be opened.');
      Object.assign(opts, { format, deck, seats: Array(people - 1).fill('friend'), aiDecks: [], online: true, onlineOff: false, internet: false }); saveOpts(opts);
      info.hosting = true; hostHouse = false; hostOpen = open; hostBracket = bracket; copyDue = !open && !quiet;
      return r;
    },
    /** Into somebody's room: from an invite, or let in from the open list (pass). With the deck of the drop-down, so there is nothing left but "I'm ready". */
    join(code, pass) {
      if (specOf(opts.deck || '')) opts.guestDeck = opts.deck;
      saveOpts(opts); tab = 'join';
      startGuest(`${relay()}/g/${code}`, code, opts.name || F.view?.name || 'Friend', '', '', pass);
      renderTab();
    },
    blocked: code => { if (lobby && gState?.lobby?.seats.some(s => s.kind === 'host' && s.friend === code)) { leaveRoom(); tab = 'friends'; renderTab(); } },
    changed(v) {
      news();
      if (paintDoor) paintDoor();
      if (paintSeek) paintSeek();
      const k = v.knock;
      if (k && k.state === 'in' && k.pass && !lobby && !info.hosting) {
        let was = ''; try { was = sessionStorage.getItem(IN) || ''; } catch { /* private mode */ }
        if (was === k.pass) return;
        try { sessionStorage.setItem(IN, k.pass); } catch { /* private mode */ }
        toast(`${k.name || 'The host'} lets you in`, 'good');
        this.join(k.code, k.pass);
      }
      if (gState && tab === 'join') paintGuest();
    },
  });
  let copyDue = false, copied = '';   // a new table for friends copies its link by itself; copied = the room code whose link was copied
  // who sat at the table in a game: afterwards one line offers them as a friend
  const PLAYED = 'online.played', played = new Map((() => { try { return JSON.parse(sessionStorage.getItem(PLAYED) || '[]').map(p => [p.code, p]); } catch { return []; } })());
  function notePlayed(seats) {
    for (const s of seats) if (s.friend && !s.you && s.name && s.kind !== 'ai' && !played.has(s.friend)) played.set(s.friend, { code: s.friend, name: s.name });
    try { sessionStorage.setItem(PLAYED, JSON.stringify([...played.values()].slice(-8))); } catch { /* private mode */ }
  }
  const newPeople = seats => F.addLine(seats.filter(s => !s.you && played.has(s.friend)).map(s => ({ code: s.friend, name: s.name })));
  const names = l => l.length < 2 ? l[0] || '' : l.slice(0, -1).join(', ') + ' and ' + l.at(-1);
  const openRows = new Set();   // whose "more" is open
  body.addEventListener('toggle', e => { const n = e.target.dataset?.more; if (n) { if (e.target.open) openRows.add(n); else openRows.delete(n); } }, true);
  let refreshRoom = null; // the host's room asks again
  let paintSeek = null;   // "Look for players on Discord", in the setup or in the room that is on the screen
  let paintDoor = null;   // the host's room is on the screen: who asks, whom to invite
  function badge(el, n) { let b = el.querySelector('.fr-badge'); if (!n) { b?.remove(); return; } if (!b) { b = document.createElement('span'); b.className = 'fr-badge'; el.append(b); } b.textContent = n; b.setAttribute('aria-label', `${n} new`); }

  // ------------------------------------------------------------------ host: the table (0.3.6: the same rows before and after "Make a link")
  const COLORS = ['#e3c07a', '#8cc8f2', '#f39a7c', '#8ccf9a', '#c9a6f0', '#f0b0c8'], AIS = ['Aria', 'Bram', 'Cyra', 'Dorn', 'Esme'];
  let styles = [{ id: 'Default', about: "Balanced: Forge's usual AI." }];   // the Play page's list (/api/ai/styles)
  const stylesHere = get('/api/ai/styles').then(r => { if (r && Array.isArray(r.styles) && r.styles.length) styles = r.styles; }).catch(() => {});
  const count = (n, one, many) => `${n} ${n === 1 ? one : many}`;
  const isAway = s => s.kind === 'friend' && s.away >= 4;   // (their page has been closed for some seconds)
  /** At a table that anybody can join they are players, at one with only a link friends. */
  const guests = open => open ? ['Player', 'player', 'players'] : ['Friend', 'friend', 'friends'];
  /** "4 players: 2 friends, 1 AI", or "4 seats: you, 2 players, 1 AI" (free = seats nobody has yet; before there is a link they are simply friends). */
  function countText(seats, draft, anyone) {
    const n = k => seats.filter(s => s.kind === k).length, off = seats.filter(isAway).length, open = n('open') + off, fr = n('friend') - off + (draft ? open : 0), ai = n('ai');
    return `${seats.length} ${anyone ? 'seats: you, ' : 'players: '}` + [fr && count(fr, ...guests(anyone).slice(1)), ai && count(ai, 'AI', 'AIs'), !draft && open && `${open} free`].filter(Boolean).join(', ');
  }
  /** What an AI seat plays, as the menu's value. */
  const pickOf = d => !d || d.random ? '' : d.precon ? 'precon:' + d.precon : d.file ? 'file:' + d.file : d.offered ? 'offer:' + d.offered : '';
  const pickSpec = v => v.startsWith('offer:') ? { offered: v.slice(6) } : specOf(v) || { random: true };
  /** The decks for an AI seat. The one it has stays in the menu, also when the friend who offered it has gone. */
  function aiMenu(s, offers) {
    const now = pickOf(s.spec), html = aiDeckOptions(now, offers);
    return !now || html.includes(`value="${esc(now)}"`) ? html : `<option value="${esc(now)}" selected>${esc(preconTitle(s.deck) || 'The deck it has')}</option>` + html;
  }
  /** One seat of my table. draft = there is no room yet. The buttons say what they do in data-do, see seatClicks. */
  function tableRow(s, v, draft) {
    const live = !v.started, me = s.kind === 'host', open = s.kind === 'open', ai = s.kind === 'ai', name = s.name || '', more = v.seats.length > 2;
    const lost = s.kind === 'friend' && s.away >= 4 && live, left = !ai && live && (s.left || lost ? s.left || name : ''), back = live && ai && (v.door || []).find(d => d.seat === s.sid);
    const face = open && !left ? `<span class="avatar ol-free">${icon('users', 'sm')}</span>` : `<span class="avatar" style="background:${COLORS[(s.seat - 1) % 6]}">${esc([...(left || name || '?')][0].toUpperCase())}</span>`;
    const says = left ? (lost ? 'Closed the page or lost the connection. The seat waits.' : 'The seat is free.') : open ? (draft ? 'You get a link for them' : s.keptFor ? `Kept for ${s.keptFor}, who is invited` : v.open ? 'Open: people can still ask to join' : 'Send them the link')
      : ai ? '' : s.deck ? `${s.commander ? `${s.commander}${s.deck === 'Own deck' ? '' : ` · ${preconTitle(s.deck)}`}` : preconTitle(s.deck)}${s.offers ? ` · offers ${s.offers} for an AI` : ''}` : s.kind === 'friend' ? 'Choosing a deck…' : '';
    const title = left ? (lost ? `${left} is gone` : s.how === 'removed' ? `You removed ${left}` : `${left} left`) : open ? 'Open seat' : name;
    const who = `<div class="ol-main"><div class="ol-who">${esc(title)}${me ? ' <span class="dim small">· you</span>' : ai ? ' <span class="dim small">· AI</span>' : ''}</div>${says && !(me && live) ? `<div class="dim small ol-says${s.kind === 'friend' ? ' ol-two' : ''}"${s.kind === 'friend' ? ` title="${esc(says)}"` : ''}>${esc(says)}</div>` : ''}</div>`;
    const sw = !live || me || left ? '' : `<div class="seg ol-kind" role="group" aria-label="Seat ${s.seat}"><button type="button" data-do="friend" aria-pressed="${!ai}">${guests(v.open)[0]}</button><button type="button" data-do="ai" aria-pressed="${ai}">AI</button></div>`;
    const x = !live || me || left || s.kind === 'friend' ? '' : `<button type="button" class="btn sm ghost ol-x" data-do="remove" aria-label="Remove seat ${s.seat}" title="Take this seat away" ${more ? '' : 'disabled'}>${icon('close', 'sm')}</button>`;
    const deck = me && live ? `<select class="ol-pick" id="${draft ? 'olDeck' : 'olMyDeck'}" aria-label="Your deck">${deckOptions(opts.deck || '')}</select>`
      : ai && live ? `<select class="ol-pick ol-aideck" data-do="deck" aria-label="${esc(name)}'s deck" title="${esc(preconTitle(s.deck))}">${aiMenu(s, v.seats.filter(o => o.offers && o.id))}</select>
        <select class="ol-style" data-do="style" aria-label="How ${esc(name)} plays" title="How ${esc(name)} plays. ${esc(styles.find(o => o.id === (s.style || 'Default'))?.about || '')}">${styles.map(o => `<option value="${esc(o.id)}" title="${esc(o.about || '')}" ${o.id === (s.style || 'Default') ? 'selected' : ''}>${esc(styleWord(o.id))}</option>`).join('')}</select>`
      : ai ? `<span class="dim small ol-pick">${esc(preconTitle(s.deck))}</span>` : '';
    const choice = left ? `<div class="ol-choice"><button type="button" class="btn sm" data-do="ai">Let an AI play</button><button type="button" class="btn sm" data-do="keep">Keep the seat open</button></div>` : '';
    const again = back ? `<div class="ol-again"><b>${esc(back.name)} is back and asks for this seat.</b><button type="button" class="btn sm primary" data-do="back" data-id="${esc(back.id)}">Give it back</button><button type="button" class="btn sm" data-do="noback" data-id="${esc(back.id)}">Let the AI play on</button></div>` : '';
    return `${face}${who}${left || draft ? '' : `<div class="ol-badges">${friendChips(s)}</div>`}${deck}${choice}${sw}${x}${left && !lost ? '' : moreOf(s, title)}${again}`;
  }
  /** Draws the rows that changed (an open menu or a click in another row is not lost). */
  function paintRows(list, v, draft) {
    const rows = [...list.children], open = v.seats.filter(s => s.kind === 'open' && !s.left);
    (v.kept || []).slice(0, open.length).forEach((n, i) => { open.at(-1 - i).keptFor = n; });
    v.seats.forEach((s, i) => {
      const html = tableRow(s, v, draft), key = s.sid || 'me';
      let el = rows[i];
      if (!el) { el = document.createElement('div'); list.append(el); }
      el.className = `ol-row ol-p${s.kind === 'open' && !s.left ? ' ol-open' : ''}${s.kind === 'host' ? ' ol-you' : ''}`;
      if (el._html === html && el.dataset.sid === key) return;
      const at = el.dataset.sid === key && el.contains(document.activeElement) ? document.activeElement.dataset.do : '';
      el.dataset.sid = key; el._html = html; el.innerHTML = html;
      if (at) el.querySelector(`[data-do="${at}"]`)?.focus();
    });
    rows.slice(v.seats.length).forEach(el => el.remove());
  }
  /** The buttons and menus of the rows; act(what, seat's id, more) does it: on this page before there is a room, else on the server. */
  function seatClicks(list, act) {
    list.addEventListener('click', e => { const b = e.target.closest('button[data-do]'); if (b && b.getAttribute('aria-pressed') !== 'true') act(b.dataset.do, b.closest('.ol-row').dataset.sid, b.dataset.id, b); });
    list.addEventListener('change', e => { const b = e.target.closest('select[data-do]'); if (b) act(b.dataset.do, b.closest('.ol-row').dataset.sid, b.value, b); });
  }

  // R15 acceptance: the four text inputs of this view (name, chat, join name, room code) carry type="text" so app.css styles them
  function hostSetup() {
    audioWithFriends(false);
    const fmt = opts.format === 'constructed' ? 'constructed' : 'commander';
    let sid = 0;
    const seat = (kind, spec = { random: true }, style = '') => ({ sid: 'd' + ++sid, kind: kind === 'ai' ? 'ai' : 'open', spec, style });
    const kinds = Array.isArray(opts.seats) && opts.seats.length ? opts.seats.slice(0, 5) : (fmt === 'commander' ? ['friend', 'friend', 'ai'] : ['friend']);
    const known = aiDeckOptions('');   // (a deck deleted since the last table: a random one)
    let seats = kinds.map((k, i) => { const d = String((opts.aiDecks || [])[i] || ''); return seat(k, pickSpec(!d.startsWith('offer:') && known.includes(`value="${esc(d)}"`) ? d : ''), (opts.aiStyles || [])[i] || ''); });   // (an offer was for that room)
    const relayOn = !!relay();
    body.innerHTML = `
      ${!info.ready ? `<div class="notice">${icon('hourglass')}<div>The card database is still loading…</div></div>` : ''}
      <div class="ol-grid ol-table">
        <section class="panel ol-players" aria-labelledby="h-olh1">
          <div class="panel-title"><h2 id="h-olh1">Players</h2><div class="opp-count"><span class="dim small" id="olSeatNote"></span>
            <div class="seg" role="group" aria-label="How many players">${[2, 3, 4].map(n => `<button type="button" data-size="${n}">${n}</button>`).join('')}</div></div></div>
          <div class="ol-list" id="olSeats"></div>
          <div class="row ol-more"><button type="button" class="btn sm" id="olAddSeat">${icon('plus', 'sm')} Add a seat</button></div>${deckRetryNote()}
        </section>
        <section class="panel" aria-labelledby="h-olh2">
          <div class="panel-title"><h2 id="h-olh2">Your table</h2>
            <div class="seg" role="group" aria-label="Format"><button type="button" data-fmt="commander">Commander</button><button type="button" data-fmt="constructed">Constructed</button></div></div>
          <label class="field">Your name<input type="text" id="olName" maxlength="24" value="${esc(opts.name || '')}" placeholder="Host"></label>
          <div class="row" style="margin-top:14px"><span class="small dim">Who can join</span><div class="seg" role="group" aria-label="Who can join"><button type="button" data-open="0">Friends only</button><button type="button" data-open="1" ${relayOn ? '' : 'disabled'}>Anyone</button></div></div>
          <div class="ol-anyone" id="olAnyone" hidden><p class="small">Your table is on the list of open tables. Whoever looks for a game finds it. You say yes or no to each player. ${info.typing ? 'Everybody can type there, and a filter keeps it clean. You can switch it to ready phrases only.' : 'There are only the ready phrases, no free chat.'}</p>
            <div class="row" id="olBracket"><span class="small dim">What bracket do you want to play?</span>${bracketSeg(0, 'data-hbr')}<span class="small dim" id="olBrSays"></span></div><div class="fr-seek" id="olSeekSet" hidden></div></div>
          <div class="row" style="margin-top:16px"><button type="button" class="btn primary" id="olOpen"></button><span class="small dim">You can change every seat later too.</span></div>
          <div id="olHostErr" style="margin-top:12px"></div>
          <details class="fr-fold" id="olSetMore"><summary>More options</summary>
          <label class="ol-check"><input type="checkbox" id="olLan" ${opts.lan !== false ? 'checked' : ''}><span><b>Home network</b> · <span data-guests="2"></span> on the same Wi-Fi or router. They type your address (shown after you open the room).</span></label>
          <label class="ol-check"><input type="checkbox" id="olOnline" ${relayOn && !opts.onlineOff ? 'checked' : ''} ${relayOn ? '' : 'disabled'}><span><b>Online</b> · <span data-guests="2"></span> anywhere, with just the room code. ${relayOn ? 'Goes through the relay; no port forwarding.' : '<span class="ol-off">Off: no relay server is set up (see Online rooms below).</span>'}</span></label>
          <label class="ol-check"><input type="checkbox" id="olNet" ${opts.internet ? 'checked' : ''}><span><b>Let <span data-guests="2"></span> join over the internet</b> · your router lets them in from anywhere with an invite (address and code). Nothing to set up in the router if it allows it.</span></label>
          <div class="divider"></div>
          <label class="ol-check"><input type="checkbox" id="olStrict" ${opts.strict ? 'checked' : ''}><span><b>Only format-legal decks</b> · otherwise a deck that breaks the format's rules is allowed and marked.</span></label>
          <label class="ol-check"><input type="checkbox" id="olHouse" ${hostHouse ? 'checked' : ''}><span><b>House rules: Allow banned cards</b> · everyone's own deck may use cards from the banned list (Rule 0). Everybody sees it in the lobby before they ready up. AI seats keep legal decks. Off again for every new room.</span></label><!-- 2026-12-17: only the host sets it; never saved -->
          <div class="row" style="margin-top:12px"><span class="small dim">AI difficulty</span>
            <div class="seg" role="group" aria-label="AI difficulty"><button type="button" data-ai="std">Standard</button><button type="button" data-ai="strong" title="Forge's look-ahead AI: finds better lines, takes longer to act">Strong</button></div></div><!-- R19 screens: same tooltip as Play setup -->
          <p class="small dim" style="margin-top:14px">Your ${onAndroid() ? 'phone' : DEV} runs the game${info.copies ? ". When a friend plays in the Proliferate app too, the game can go on there without you. If everybody else plays in a browser, keep Proliferate open until it ends. A " : ', so keep Proliferate open until it ends. A '}<span data-guests="1"></span> whose connection drops has ${Math.round((info.graceSeconds || 180) / 60)} minutes to come back before their seat concedes.</p></details>
        </section>
      </div>`;
    const fmtBtns = body.querySelectorAll('[data-fmt]');
    let format = fmt, strong = !!opts.strongAi;
    const paintFmt = () => fmtBtns.forEach(b => b.setAttribute('aria-pressed', String(b.dataset.fmt === format)));
    fmtBtns.forEach(b => b.onclick = () => { format = b.dataset.fmt; paintFmt(); paintOpen(); });
    paintFmt();
    const aiBtns = body.querySelectorAll('[data-ai]');
    const paintAi = () => aiBtns.forEach(b => b.setAttribute('aria-pressed', String((b.dataset.ai === 'strong') === strong)));
    aiBtns.forEach(b => b.onclick = () => { strong = b.dataset.ai === 'strong'; paintAi(); });
    paintAi();
    let anyone = relayOn && !!opts.wantOpen; delete opts.wantOpen;
    let bracket = null;   // (null = the one of my deck)
    const bracketNow = () => format === 'constructed' ? 0 : bracket ?? (bracketDecks().mine.concat(bracketDecks().pre).find(d => d.v === opts.deck)?.bracket || 0);
    let seekOn = false, seekHtml = '';   // (never by itself: a message in public is asked for each time)
    paintSeek = () => {
      const el = body.querySelector('#olSeekSet'), now = F.seekSetup(seekOn);
      if (!el || now === seekHtml) return;
      seekHtml = now; el.innerHTML = now; el.hidden = !now;
      const c = el.querySelector('[data-seekon]');
      if (c) c.onchange = () => { seekOn = c.checked; paintSeek(); el.querySelector('[data-seekon]')?.focus(); };
    };
    paintSeek();
    const paintOpen = () => {
      body.querySelectorAll('[data-open]').forEach(b => b.setAttribute('aria-pressed', String((b.dataset.open === '1') === anyone)));
      body.querySelector('#olAnyone').hidden = !anyone;
      body.querySelectorAll('[data-hbr]').forEach(b => b.setAttribute('aria-pressed', String(+b.dataset.hbr === bracketNow())));
      body.querySelector('#olBracket').hidden = format === 'constructed'; body.querySelector('#olBrSays').textContent = bracketSays(bracketNow());
      const on = body.querySelector('#olOnline'); if (anyone) on.checked = true; on.disabled = anyone || !relayOn;   // (the open list is online)
      body.querySelectorAll('[data-guests]').forEach(e => { e.textContent = guests(anyone)[+e.dataset.guests]; });
      body.querySelector('#olOpen').innerHTML = anyone || !relayOn ? `${icon('users', 'sm')} Open the table` : `${icon('external', 'sm')} Make a link`;
    };
    body.querySelectorAll('[data-open]').forEach(b => b.onclick = () => { anyone = b.dataset.open === '1'; paintOpen(); paintSeats(); });
    body.querySelectorAll('[data-hbr]').forEach(b => b.onclick = () => { bracket = +b.dataset.hbr; paintOpen(); });
    // (fewer: the last ones go; more: free seats. What is set in the others stays)
    body.querySelectorAll('[data-size]').forEach(b => b.onclick = () => { const n = +b.dataset.size - 1; seats = seats.slice(0, n); while (seats.length < n) seats.push(seat('friend')); paintSeats(); });
    paintOpen();
    const list = body.querySelector('#olSeats');
    function paintSeats() {
      const used = seats.map(s => s.kind === 'ai' && s.name).filter(Boolean);
      for (const s of seats) if (s.kind === 'ai' && !s.name) used.push(s.name = AIS.find(n => !used.includes(n)));
      const all = [{ kind: 'host', name: opts.name || 'Host' }, ...seats].map((s, i) => ({ ...s, seat: i + 1 }));
      paintRows(list, { seats: all, open: anyone }, true);
      body.querySelector('#olSeatNote').textContent = countText(all, true, anyone);
      body.querySelectorAll('[data-size]').forEach(b => b.setAttribute('aria-pressed', String(+b.dataset.size === all.length)));
      body.querySelector('#olAddSeat').disabled = seats.length >= 5;
    }
    body.querySelector('#olAddSeat').onclick = () => { if (seats.length < 5) seats.push(seat('friend')); paintSeats(); };
    body.querySelector('#olName').oninput = e => { opts.name = e.target.value.trim(); paintSeats(); };
    seatClicks(list, (what, id, value) => {
      const i = seats.findIndex(s => s.sid === id), s = seats[i];
      if (!s) return;
      if (what === 'remove') seats.splice(i, 1);
      else if (what === 'deck') s.spec = pickSpec(value);
      else if (what === 'style') s.style = value === 'Default' ? '' : value;
      else { s.kind = what === 'ai' ? 'ai' : 'open'; if (what !== 'ai') s.name = ''; }
      paintSeats();
    });
    list.addEventListener('change', e => { if (e.target.id === 'olDeck') { opts.deck = e.target.value; bracket = null; paintOpen(); } });
    paintSeats();
    stylesHere.then(() => { if (alive && list.isConnected) paintSeats(); });
    body.querySelector('#olOpen').onclick = async () => {
      const deck = settled(body.querySelector('#olDeck').value, format, anyone ? bracketNow() : 0);
      const err = body.querySelector('#olHostErr');
      err.innerHTML = '';
      if (!specOf(deck)) { err.innerHTML = `<div class="notice bad">${icon('warn')}<div>Pick your deck first.</div></div>`; return; }
      if (!seats.some(s => s.kind === 'open')) { err.innerHTML = `<div class="notice bad">${icon('warn')}<div>Set one seat to ${guests(anyone)[0]}. To play against AIs only, use Play.</div></div>`; return; }
      const lan = body.querySelector('#olLan').checked, online = body.querySelector('#olOnline').checked, internet = body.querySelector('#olNet').checked;   // R16 upnp
      if (!lan && !online && !internet) { err.innerHTML = `<div class="notice bad">${icon('warn')}<div>Choose at least one way for friends to join.</div></div>`; return; }
      Object.assign(opts, { name: body.querySelector('#olName').value.trim(), format, deck, lan, online, internet, strict: body.querySelector('#olStrict').checked, strongAi: strong });
      keepSeats(seats);
      if (relayOn) opts.onlineOff = !online;   // 0.3.6: "off" counts only when somebody could choose it (rooms opened before there was a relay had saved online: false)
      saveOpts(opts);
      hostHouse = format !== 'constructed' && body.querySelector('#olHouse').checked;   // 2026-12-17: not saved with opts
      const btn = body.querySelector('#olOpen'), was = btn.innerHTML;
      btn.disabled = true; btn.innerHTML = '<span class="spinner"></span> Opening…';
      try {
        const r = await post('/api/online/host', { name: opts.name || 'Host', format, deck: specOf(deck), seats: seats.map(s => s.kind === 'ai' ? { kind: 'ai', deck: s.spec, style: s.style } : { kind: 'friend' }),
          lan, online, internet, relay: relay(), strict: opts.strict, strongAi: strong, houseRules: hostHouse, open: anyone, bracket: anyone ? bracketNow() : 0, ...(anyone && seekOn ? F.seekAsk() : {}) });
        if (!r || r.ok === false) throw new Error((r && r.error) || 'The room could not be opened.');
        info.hosting = true; copyDue = !anyone;
        if (alive) hostLobby(r);
      } catch (e) {
        err.innerHTML = `<div class="notice bad">${icon('warn')}<div>${esc(e.message)}</div></div>`;
        btn.disabled = false; btn.innerHTML = was;
      }
    };
  }
  /** The seats as they are now, for the next table. */
  function keepSeats(seats) {
    opts.seats = seats.map(s => s.kind === 'ai' ? 'ai' : 'friend');
    opts.aiDecks = seats.map(s => s.kind === 'ai' ? pickOf(s.spec) : '');
    opts.aiStyles = seats.map(s => s.kind === 'ai' && s.style || '');
  }

  // ------------------------------------------------------------------ host: the lobby
  /** R21 connect: the home-network link as a QR code. A phone camera opens it (join.html, no app needed); the phone app's Join takes the same link pasted. */
  function lanQr(link) {
    if (!link) return '';
    try { return `<div class="ol-qr" title="Scan with a phone on the same Wi-Fi">${qrSvg(link, { ecl: 'M', size: 132, label: 'QR code: ' + link })}<span class="tiny dim">Scan with a phone</span></div>`; }
    catch { return ''; }
  }

  function hostLobby(first) {
    bars();
    audioWithFriends(true);   // 0.3.6: the quiet volume from the room on, so you hear each other before the game starts
    body.innerHTML = `
      <div class="ol-grid ol-table">
        <section class="panel ol-players" aria-labelledby="h-olseats">
          <div class="panel-title"><h2 id="h-olseats">Players</h2><span class="chip" id="olFmt"></span><span class="dim small" id="olCount" role="status"></span></div>
          <div class="ol-list fr-news" id="olDoor" aria-live="polite" hidden></div>
          <div class="ol-list" id="olList"></div>
          <div class="row ol-more" id="olMore" hidden><button type="button" class="btn sm" id="olMoreBtn"></button><span class="small" id="olAway2" role="status"></span></div>
          <div class="row ol-startrow">
            <button type="button" class="btn" id="olStart">${icon('play', 'sm')} <span>Start the game</span></button>
            <button type="button" class="btn primary" id="olBack" hidden>${icon('swords', 'sm')} Back to the game</button>
            <span class="small dim" id="olStartNote"></span>
            <span class="spacer"></span>
            <button type="button" class="btn danger" id="olClose">${icon('close', 'sm')} <span>Close<span class="ol-long"> the table</span></span></button></div>
          <p class="small dim" id="olSafe" style="margin-top:10px" hidden></p>
          <div id="olStartErr" style="margin-top:12px"></div>
          <div id="olTell">${tellChoice('Tell me when someone joins')}</div>
        </section>
        <section class="panel ol-room" aria-labelledby="h-olroom">
          <div class="panel-title"><h2 id="h-olroom">Invite</h2></div>
          <p class="ol-step" id="olStep" role="status"></p>
          <div id="olLink"></div>
          <div id="olAdd"></div>
          <div class="fr-seek" id="olSeek" aria-live="polite" hidden></div>
          <div id="olInvite"></div>
          <div class="row ol-find" id="olFindRow" hidden><button type="button" class="btn sm" id="olFind" title="Puts your table on the open list. You say yes or no to each.">${icon('search', 'sm')} Find players</button><span class="small dim">Puts your table on the open list. You say yes or no to each.</span></div>
          <div id="olChatBox" hidden><div class="divider"></div><div id="olChat"></div></div>
          <details class="fr-fold" id="olOther"><summary>Other ways to join</summary>
            <div class="ol-code-wrap"><div class="ol-code-label">Room code</div><div class="ol-code" id="olCode">······</div>
              <button type="button" class="btn sm ghost" id="olNewCode" title="The old code and link let nobody else in. Whoever is here stays.">New code</button></div>
            <div id="olWhere"></div></details>
          <details class="fr-fold" id="olTableOpts"><summary>Table options</summary>
            <div class="row ol-who-row" id="olWho" hidden><span class="small dim">Who can join</span><div class="seg" role="group" aria-label="Who can join"><button type="button" data-wopen="0">Friends only</button><button type="button" data-wopen="1">Anyone</button></div><span class="small dim" id="olWhoNote"></span></div>
            <div class="row" id="olAiHard"><span class="small dim">AI difficulty</span><div class="seg" role="group" aria-label="AI difficulty"><button type="button" data-ai="std">Standard</button><button type="button" data-ai="strong" title="Forge's look-ahead AI: finds better lines, takes longer to act">Strong</button></div></div>
            <label class="ol-check ol-house"><input type="checkbox" id="olHouseLive"><span><b>House rules: Allow banned cards</b> · everybody sees it in the lobby; changing it asks everyone to ready up again.</span></label></details><!-- 2026-12-17 -->
        </section>
      </div>`;
    // R29 screens (M11): on a phone Start / Close sit in a bar pinned to the bottom of the screen (mobile.css .ol-startrow)
    if (onPhone()) { body.append(body.querySelector('.ol-startrow'), body.querySelector('#olStartErr')); const m = document.getElementById('main'); if (m) m.scrollTop = 0; }   // the room code first
    /** 0.3.6: the page at the relay where a friend plays in a web browser. */
    const webLink = v => `${String(v.online.relay).replace(/^ws/, 'http').replace(/\/+$/, '')}/${v.code}`;
    let shareWhat = null;   // R29 screens: what "Share invite" sends (phone)
    async function share() {
      if (!shareWhat) return;
      const lines = [`Join my Proliferate game: room ${shareWhat.code}`];
      if (shareWhat.web) lines.push(`Open this in a web browser, nothing to install: ${shareWhat.web}`, `Have the app? Play with your own decks: Play with friends, code ${shareWhat.code}`);
      if (shareWhat.invite) lines.push(`Same Wi-Fi: ${shareWhat.invite}`);
      if (shareWhat.link) lines.push(`Same Wi-Fi, without the app: ${shareWhat.link}`);
      const text = lines.join('\n');
      const host = window.ProliferateHost;
      try {
        if (host && typeof host.share === 'function') { host.share('Proliferate invite', text); return; }
        if (navigator.share) { await navigator.share({ title: 'Proliferate invite', text }); return; }
        await navigator.clipboard.writeText(text); toast('Invite copied');
      } catch (e) { if (!e || e.name !== 'AbortError') toast('Could not share: copy the code instead.', 'bad'); }
    }
    body.querySelector('#olNewCode').onclick = async e => {
      const b = e.currentTarget;
      b.disabled = true;
      try {
        const r = await post('/api/online/code', {});
        if (!r || r.ok === false) throw new Error((r && r.error) || 'That did not work. Try again.');
        paint(r); toast('New code. The old link lets nobody else in; whoever is here stays.', 'good');
      } catch (x) { toast(x.message, 'bad'); }
      b.disabled = false;
    };
    const chat = chatBox(body.querySelector('#olChat'), text => post('/api/online/chat', { text }).then(paint).catch(e => toast(e.message, 'bad')),
      on => post('/api/online/phrases', { on }).then(paint).catch(e => { toast(e.message, 'bad'); if (last) paint(last); }));
    let last = null, doorHtml = '', inviteHtml = '';
    /** Who asks to join, and which friend to invite: also when only the friends list has news. */
    paintDoor = () => {
      const d = body.querySelector('#olDoor'), i = body.querySelector('#olInvite');
      if (!d || !last) return;
      const a = F.door(last) || stillOpen(last), b = last.online && last.online.enabled ? F.invites(last) : '';
      if (a !== doorHtml) { doorHtml = a; d.innerHTML = a; d.hidden = !a; }
      if (b !== inviteHtml) { inviteHtml = b; i.innerHTML = b; }
      paintStep(last);
      const p = JSON.stringify([F.view?.friends.map(x => x.code), F.view?.wants.map(x => x.code)]);   // ("Add friend" beside the people at the table)
      if (p !== knownBy) { const was = knownBy; knownBy = p; if (was) paint(last); }
    };
    /** An open table with a free seat says that it goes on, in the place (and the height) of whoever asks next: then nothing moves. */
    function stillOpen(v) {
      const kept = v.kept || [];
      if (!v.open || v.started || v.free < 1 && !kept.length) return '';
      const says = (F.view && F.view.tableSays) || '', listed = says === 'listed', seated = v.seats.some(s => s.kind === 'friend');
      if (v.free < 1) return `<div class="ol-still"><b>${kept.length > 1 ? 'The free seats are' : 'The last seat is'} kept for ${esc(names(kept))}.</b><span class="dim small">Take the invite back, and others can ask again.</span></div>`;
      return `<div class="ol-still"><b>${listed ? `Your table is ${seated ? 'still ' : ''}open. ${v.free} seat${v.free === 1 ? '' : 's'} left.` : esc(says || 'Your table goes on the open list…')}</b>${listed || !says ? `<span class="dim small">Whoever asks shows up here${v.format === 'constructed' ? '' : ' with their deck and bracket'}.</span>` : ''}</div>`;
    }
    /** The one line that says what comes next, and which button is the gold one: 'copy', 'start' or none. */
    function stepOf(v) {
      const asks = [...((F.view && F.view.knocks) || []), ...(v.door || []).filter(d => !d.seat)], back = (v.door || []).filter(d => d.seat), left = v.seats.filter(s => s.left && s.kind === 'open'), off = v.seats.filter(isAway), here = v.seats.filter(s => s.kind === 'friend'), free = v.seats.filter(s => s.kind === 'open').length;
      const is = (l, one, many) => `${names(l.map(s => s.name))} ${l.length > 1 ? many : one}`;
      if (v.started) return ['The game is on.'];
      if (asks.length && free) return [`${is(asks, 'asks', 'ask')} to join. Let them in?`];
      if (back.length) return [`${is(back, 'is', 'are')} back. An AI has the seat.`];
      if (left.length + off.length) {   // (the same words as in the row)
        const went = l => names(l.map(s => s.left)), some = [left.filter(s => s.how !== 'removed'), left.filter(s => s.how === 'removed')];
        return [`${some[0].length ? went(some[0]) + ' left' : some[1].length ? 'You removed ' + went(some[1]) : is(off, 'is gone', 'are gone')}. Choose what happens to the seat.`];
      }
      if (!here.length && !free && !asks.length) return ['Only AIs play. To invite somebody, set a seat to ' + guests(v.open)[0] + '.', 'start'];
      const picking = here.filter(s => !s.deck), late = here.filter(s => s.deck && !s.ready);
      if (v.turnedAway && !free) return [`Add a seat for ${v.turnedAway}, or start without them.`];
      if (picking.length) return [`${is(picking, 'is', 'are')} here and choosing a deck.`];
      if (late.length) return [`${is(late, 'has', 'have')} a deck. Waiting for "I'm ready".`];
      if (here.length) return [free ? `${is(here, 'is', 'are')} ready. Start, or wait for one more.` : 'Everybody is ready. Start the game.', 'start'];
      const says = (F.view && F.view.tableSays) || '';
      if (v.open) return [says && says !== 'listed' ? says : 'Waiting for the first player.'];
      const asked = ((F.view && F.view.friends) || []).filter(p => p.invited === 'sent'), st = v.online && v.online.enabled ? v.online.status : 'off';
      if (asked.length && st === 'ready') return [`${is(asked, 'is', 'are')} invited. They join by themselves.`];
      if (st === 'ready') return [`${copied === v.code ? 'Link copied. Send it' : 'Copy this link and send it'} to your friend${free > 1 ? 's' : ''}.`, 'copy'];
      if (st === 'connecting') return ['Making your link…'];
      const lan = v.lan && v.lan.enabled && v.lan.invite, net = v.internet && v.internet.enabled && v.internet.invite;
      return [(st === 'error' ? "The online rooms can't be reached right now. " : '') + (net ? 'A friend can join with the internet invite below.' : lan ? 'A friend on the same Wi-Fi can join with the address below.' : st === 'error' ? 'It is tried again by itself.' : 'Turn on a way to join below.')];
    }
    /** What the button does: free seats get an AI. */
    function startText(v) {
      const fr = v.seats.filter(s => s.kind === 'friend' && !isAway(s)).length, ai = v.seats.length - 1 - fr;
      return 'Start: ' + [fr && count(fr, ...guests(v.open).slice(1)), ai && count(ai, 'AI', 'AIs')].filter(Boolean).join(', ');
    }
    let otherBy = false;   // "Other ways to join" was opened by us, because the link doesn't work
    function paintStep(v) {
      const [text, gold] = stepOf(v), st = v.online && v.online.enabled ? v.online.status : 'off', el = body.querySelector('#olStep'), free = v.seats.filter(s => s.kind === 'open').length;
      if (el.textContent !== text) el.textContent = text;
      const b = body.querySelector('#olStart'), other = body.querySelector('#olOther'), broken = st !== 'ready' && st !== 'connecting';
      b.classList.toggle('primary', gold === 'start');
      b.lastElementChild.textContent = v.started ? '' : startText(v);
      const none = free + v.seats.filter(isAway).length, note = v.started || !none ? '' : none === 1 ? 'An AI takes the free seat.' : `AIs take the ${none} free seats.`, n = body.querySelector('#olStartNote');
      if (n.textContent !== note) { n.textContent = note; n.hidden = !note; }
      if (broken && !otherBy && !v.started) { otherBy = other.open = true; } else if (!broken && otherBy) { otherBy = other.open = false; }
      const link = st === 'ready' && !v.started ? webLink(v) : '', l = body.querySelector('#olLink'), html = !link || v.open || !free ? '' : `<div class="ol-copy"><code>${esc(link)}</code><button type="button" class="btn ${gold === 'copy' ? 'primary' : ''}" data-link>${copied === v.code ? 'Copy again' : 'Copy the link'}</button><button type="button" class="btn ph-only" data-share>${icon('external', 'sm')} Share</button></div>`;
      if (l.dataset.html !== html) {
        l.dataset.html = html; l.innerHTML = html;
        const c = l.querySelector('[data-link]'), sh = l.querySelector('[data-share]');
        if (c) c.onclick = () => copyLink(true);
        if (sh) sh.onclick = share;
      }
      if (copyDue && link && !v.open) { copyDue = false; copyLink(false); }
    }
    /** By itself for a new table (byHand = the button). Where the browser says no, the button is there, and after that the marked link. */
    function copyLink(byHand) {
      if (!last || !last.online) return;
      const code = last.code, no = () => {
        const c = body.querySelector('#olLink code');
        if (!byHand || !c) return;
        getSelection().selectAllChildren(c); toast(`The link is marked. Press ${document.documentElement.classList.contains('mac') ? 'Cmd' : 'Ctrl'}+C to copy it.`, '', 7000);
      };
      if (!navigator.clipboard) { no(); return; }
      navigator.clipboard.writeText(webLink(last)).then(() => { copied = code; if (alive && last && body.querySelector('#olStep')) paintStep(last); if (byHand) toast('Link copied', 'good'); }, no);
    }
    let knownBy = '', seekHtml = '';
    paintSeek = () => {
      const el = body.querySelector('#olSeek');
      if (!el || !last) return;
      const now = F.seekRoom(last);
      if (now === seekHtml) return;
      const had = el.contains(document.activeElement);
      const was = el.querySelector('details')?.open;
      seekHtml = now; el.innerHTML = now; el.hidden = !now;
      if (was && el.querySelector('details')) el.querySelector('details').open = true;
      if (had) el.querySelector('.btn')?.focus();
    };
    /** Friends only, or on the open list; can be changed while the room is open. */
    function paintWho(v) {
      const w = body.querySelector('#olWho');
      w.hidden = !(v.online && v.online.enabled);
      w.querySelectorAll('[data-wopen]').forEach(b => {
        b.setAttribute('aria-pressed', String((b.dataset.wopen === '1') === !!v.open)); b.disabled = !!v.started;
        b.onclick = async () => {
          const on = b.dataset.wopen === '1';
          if (on === hostOpen) return;
          w.querySelectorAll('button').forEach(x => { x.disabled = true; });
          try { paint(await sendRoom({ open: on })); } catch (e) { toast(e.message, 'bad'); refresh(); }
        };
      });
      const says = F.view?.tableSays || '';
      body.querySelector('#olWhoNote').textContent = !v.open ? '' : v.started ? 'Not on the open list while you play' : says && says !== 'listed' ? says : v.free < 1 ? 'Full: not on the open list'
        : says === 'listed' ? `On the open list · ${tableWord(v)}` : 'Going on the open list…';
    }
    /** The room with the settings of now (the same request as "Open the room"). */
    async function sendRoom(but = {}) {
      const r = await post('/api/online/host', { name: opts.name || 'Host', format: opts.format, deck: specOf(opts.deck),   // (the seats stay as they are)
        lan: opts.lan !== false, online: !!opts.online, internet: !!opts.internet, relay: relay(), strict: !!opts.strict, strongAi: !!opts.strongAi, houseRules: hostHouse, open: hostOpen, bracket: hostBracket, ...but });
      if (!r || r.ok === false) throw new Error((r && r.error) || 'That did not work. Try again.');
      return r;
    }
    /** One change to the seats, done by the server: for everybody at once, and nobody loses a seat by accident. */
    async function seatAct(q, but) {
      if (but) but.disabled = true;
      try {
        const r = await post('/api/online/seat', q);
        if (!r || r.ok === false) throw new Error((r && r.error) || 'That did not work. Try again.');
        keepSeats(r.seats.slice(1)); saveOpts(opts); paint(r);
        return true;
      } catch (e) { toast(e.message, 'bad'); body.querySelectorAll('#olList .ol-row').forEach(el => { el._html = ''; }); refresh(); return false; } finally { if (but) but.disabled = false; }
    }
    seatClicks(body.querySelector('#olList'), async (what, sid, value, but) => {
      const s = last?.seats.find(x => x.sid === sid);
      if (!s) return;
      if (what === 'back' || what === 'noback') { but.disabled = true; try { const r = await post('/api/online/friends/let', { id: value, ok: what === 'back' }); if (r && r.ok === false) toast(r.error, 'bad'); } catch (e) { toast(e.message, 'bad'); } refresh(); return; }
      if (what === 'deck') return seatAct({ sid, deck: pickSpec(value) });
      if (what === 'style') return seatAct({ sid, style: value });
      if (what === 'remove' || what === 'keep') return seatAct({ sid, [what]: true, gone: true }, but);
      if (what === 'friend') return seatAct({ sid, kind: 'friend' }, but);
      const gone = s.kind === 'friend' && s.away >= 4;
      if (s.kind === 'friend' && !gone && !(await confirmDialog(`Let an AI play instead of ${s.name}?`, `${s.name} leaves the table. If they come back, you are asked whether they get the seat again.`, 'Let an AI play', 'danger'))) return;
      if (await seatAct({ sid, kind: 'ai', ...(s.kind === 'friend' ? { instead: s.id, ...(gone ? { gone: true } : {}) } : {}) }, but)) body.querySelector(`#olList [data-sid="${CSS.escape(sid)}"] .ol-aideck`)?.focus();
    });
    body.querySelector('#olList').addEventListener('click', e => { const b = e.target.closest('button'); if (b && !b.dataset.do) rowClick(b); });
    body.querySelector('#olFind').onclick = async e => { const b = e.currentTarget; b.disabled = true; try { paint(await sendRoom({ open: true })); } catch (x) { toast(x.message, 'bad'); } b.disabled = false; };
    body.querySelectorAll('#olAiHard [data-ai]').forEach(b => b.onclick = async () => {
      const was = !!opts.strongAi; opts.strongAi = b.dataset.ai === 'strong'; paintHard();
      try { const r = await sendRoom(); saveOpts(opts); paint(r); } catch (e) { opts.strongAi = was; paintHard(); toast(e.message, 'bad'); }
    });
    const paintHard = () => body.querySelectorAll('#olAiHard [data-ai]').forEach(b => b.setAttribute('aria-pressed', String((b.dataset.ai === 'strong') === !!opts.strongAi)));
    paintHard();
    function paint(v) {
      if (!alive || !v) return;
      roomNews(v);
      if (!v.hosting) { info.hosting = false; renderTab(); return; }
      talk.link = v.talk;
      hostOpen = !!v.open; hostBracket = v.bracket || 0; last = v;
      if (v.started) notePlayed(v.seats);
      const add = v.started ? '' : newPeople(v.seats), ad = body.querySelector('#olAdd');
      if (ad.dataset.html !== add) { ad.dataset.html = add; ad.innerHTML = add; }
      paintWho(v); paintDoor(); paintSeek();
      body.querySelector('#olCode').textContent = v.code;
      body.querySelector('#olFmt').textContent = v.format === 'constructed' ? 'Constructed' : `Commander${v.open ? ` · ${v.bracket ? `Bracket ${v.bracket}` : 'any bracket'}` : ''}`;
      { // 2026-12-17 house rules: the host's switch, live (re-sends the room with the same settings)
        const hl = body.querySelector('#olHouseLive');
        hostHouse = !!v.houseRules;
        hl.checked = hostHouse;
        hl.closest('label').hidden = v.format === 'constructed';
        hl.disabled = !!v.started;
        hl.onchange = async () => {
          hl.disabled = true;
          try {
            paint(await sendRoom({ format: opts.format || v.format, houseRules: hl.checked }));
          } catch (e) { toast(e.message, 'bad'); hl.checked = hostHouse; }
          hl.disabled = false;
        };
      }
      const w = [];
      if (v.lan && v.lan.enabled) {
        if (v.lan.error) w.push(`<div class="notice bad">${icon('warn')}<div>${esc(v.lan.error)}</div></div>`);
        else if (v.lan.invite) w.push(`<div class="ol-where"><div class="ol-where-h">${icon('home', 'sm')} Home network</div>
            ${lanQr(v.lan.link)}<div class="ol-copy"><code>${esc(v.lan.invite)}</code><button type="button" class="btn sm" data-copy="${esc(v.lan.invite)}">Copy</button></div>
            <p class="small dim ol-lan-help">${v.lan.discovery === 'on' ? 'Friends on your Wi-Fi see this game under <b>Play with friends › More options › Codes and Wi-Fi</b> and join with one tap, or type this invite there' : 'Friends on your Wi-Fi type this in <b>Play with friends</b>'}, on a PC or in the Proliferate phone app. Without Proliferate they can open <code>${esc(v.lan.link)}</code> in a browser${v.lan.link ? ', or scan the QR code with a phone camera' : ''}.
            ${(v.lan.addresses || []).length > 1 ? `Other addresses of this ${onAndroid() ? 'phone' : 'PC'}: ${v.lan.addresses.slice(1).map(a => `<code>${esc(a)}</code>`).join(' ')}.` : ''}
            ${onAndroid() ? 'Your friends must be on the same Wi-Fi as this phone.' : (document.documentElement.classList.contains('mac') ? 'Your Mac may ask whether Proliferate may find devices on your local network: allow it.' : 'Windows may ask whether Proliferate may use the network: allow it on <b>private</b> networks.')}</p></div>`);
        else w.push(`<div class="notice">${icon('warn')}<div>This ${onAndroid() ? 'phone' : 'PC'} has no home-network address right now. Is it connected to Wi-Fi${onAndroid() ? '' : ' or a router'}?</div></div>`);
        // R15 live-friends (S8): Tailscale addresses (100.x) are not "home network" to Java, so they were never shown
        // (only while the friends' port listens on every network card: a failed port or a 127.0.0.1-only test bind can't be reached)
        const ts = v.lan.listening && !v.lan.error && (info.bind === '0.0.0.0' || info.bind === '::') ? (info.tailscale || [])[0] : '';
        if (ts) {
          const inv = `${ts}:${v.lan.port || info.lanPort}/${v.code}`;
          w.push(`<div class="ol-where ol-ts"><div class="ol-where-h">${icon('external', 'sm')} Tailscale</div>
            <div class="ol-copy"><code>${esc(inv)}</code><button type="button" class="btn sm" data-copy="${esc(inv)}">Copy</button></div>
            <p class="small dim">Friends in another house who share your Tailscale network join with this.${onAndroid() ? '' : (document.documentElement.classList.contains('mac') ? " If they can't connect, check that your Mac's firewall (System Settings > Network > Firewall) lets Proliferate's Java accept connections." : " If they can't connect, allow Proliferate's Java on <b>public</b> networks in Windows Firewall.")}</p></div>`);
        } else if (!(v.online && v.online.enabled) && !(v.internet && v.internet.enabled)) {
          w.push(`<p class="small dim ol-ts">Friends in another house? Until online codes are set up, both of you can install Tailscale (free, tailscale.com); its address (100.x.x.x) then shows here.</p>`);
        }
      }
      if (v.online && v.online.enabled) {
        const st = v.online.status;
        w.unshift(`<div class="ol-where">
          ${st === 'ready' ? `<div class="ol-copy"><code>${esc(webLink(v))}</code><button type="button" class="btn sm" data-copy="${esc(webLink(v))}">Copy the link</button></div>
              <p class="small dim">For friends anywhere, in a web browser. With the app they can also type the code <b>${esc(v.code)}</b> under <b>Play with friends</b>.</p>`
            : `<p class="small ${st === 'error' ? 'ol-bad' : 'dim'}">${st === 'connecting' ? '<span class="spinner"></span> ' : ''}${esc(v.online.error || (st === 'connecting' ? 'Connecting to the relay…' : 'Online is off.'))}</p>`}</div>`);
      }
      if (v.internet) w.push(internetBlock(v));   // R16 upnp
      const where = body.querySelector('#olWhere');
      const html = w.join('');
      if (where.dataset.html !== html) {
        where.dataset.html = html; where.innerHTML = html;
        where.querySelectorAll('[data-copy]').forEach(b => b.onclick = () => navigator.clipboard.writeText(b.dataset.copy).then(() => toast('Copied'), () => toast('Select it and press Ctrl+C', 'bad')));
        // R16 upnp: the internet switch (and Try again) while the room is open
        const setNet = async on => {
          where.querySelectorAll('[data-net], [data-net-retry]').forEach(x => { x.disabled = true; });
          opts.internet = on; saveOpts(opts);
          try { paint(await post('/api/online/internet', { on })); } catch (e) { toast(e.message, 'bad'); refresh(); }
        };
        const sw = where.querySelector('[data-net]');
        if (sw) sw.onchange = () => setNet(sw.checked);
        const again = where.querySelector('[data-net-retry]');
        if (again) again.onclick = () => setNet(true);
      }
      paintRows(body.querySelector('#olList'), v, false);
      body.querySelector('#olCount').textContent = countText(v.seats, false, v.open);
      { // a seat more; for somebody who found every seat taken an AI makes room first, else the table grows
        const taken = v.seats.filter(s => s.kind === 'friend' || s.kind === 'open').length, full = v.open && taken >= 3, ai = v.seats.filter(s => s.kind === 'ai').at(-1), want = !v.free && v.turnedAway, more = body.querySelector('#olMoreBtn'), can = !v.started && (v.seats.length < 6 || want && ai && !full);
        body.querySelector('#olMore').hidden = !can;
        body.querySelector('#olAway2').textContent = want ? `${want} wants to come in, but ${v.kept ? 'the free seat is kept' : 'every seat is taken'}.` : '';
        const label = `${icon('plus', 'sm')} ${want && !full ? `A seat for ${esc(want)}` : 'Add a seat'}`;
        if (more._html !== label) more.innerHTML = more._html = label;
        more.classList.toggle('primary', !!want && !full);
        more.onclick = async () => { if (await seatAct(want && ai && !full ? { sid: ai.sid, kind: 'friend' } : { add: true, kind: full ? 'ai' : 'friend' }, more) && want && !full) toast(`There is a seat now. ${want} comes in within seconds if the page is still open. If not, tell them to press Join again.`, 'good', 8000); };
      }
      body.querySelector('#olFindRow').hidden = !!v.open || !!v.started || !v.free || !(v.online && v.online.enabled && v.online.status === 'ready');
      { // 0.3.8: whose app could run the game on without this one (missing = this table can't be handed over)
        const s = body.querySelector('#olSafe'), l = Array.isArray(v.safe) ? v.safe : [];
        s.hidden = !l.length; s.textContent = l.length ? `If you have to go, the game can go on in ${whoseApp(l)} Proliferate.` : '';
      }
      body.querySelector('#olAiHard').hidden = !!v.started;
      body.querySelector('#olChatBox').hidden = !(v.chat || []).length && !v.seats.some(s => s.kind === 'friend') && !(v.open && v.talk);
      body.querySelector('#olStart').hidden = body.querySelector('#olTell').hidden = !!v.started;
      shareWhat = { code: v.code, invite: (v.lan && v.lan.invite) || (v.internet && v.internet.invite) || '', link: (v.lan && v.lan.link) || '', web: v.online && v.online.enabled && v.online.status === 'ready' ? webLink(v) : '' };
      body.querySelector('#olBack').hidden = !v.started;
      chat.set(v.chat || [], v);
    }
    /** The rest of a row: mute, other device, remove. (Add friend and Block: friends.js.) */
    async function rowClick(b) {
      if (b.dataset.mute) { muted.set(b.dataset.mute, !muted.has(b.dataset.mute)); if (last) paint(last); return; }
      if (b.dataset.back) { try { toast(await returnCode({ id: b.dataset.back }), '', 12000); refresh(); } catch (e) { toast(e.message, 'bad'); } return; }
      if (!b.dataset.kick) return;
      // R15 live-friends (M4): a player in the game can be removed too (their seat concedes): an idle friend no longer stalls everyone
      const inGame = b.dataset.ingame === '1';
      if (!(await confirmDialog(inGame ? 'Remove this player from the game?' : 'Remove this player?',
        hostOpen ? `${inGame ? 'Their seat concedes and the game goes on without them.' : 'They leave the room.'} You get a new code, and you are asked before they can come back. To never see them again, press Block.`
          : inGame ? 'Their seat concedes and the game goes on without them. With the code they can join your next game; to keep them out, press New code after this.' : 'They leave the room. With the code they can come back; to keep them out, press New code after this.',
        inGame ? 'Remove from the game' : 'Remove', 'danger'))) return;
      try { paint(await post('/api/online/kick', { id: b.dataset.kick })); } catch (e) { toast(e.message, 'bad'); }
    }
    async function refresh() { try { paint(await get('/api/online/lobby')); } catch { /* next poll */ } }
    refreshRoom = refresh;
    /**
     * R16 upnp: "Let friends join over the internet". The router forwards the friends' port (UPnP / NAT-PMP, Upnp.java);
     * the invite is address:port/CODE, joined like a home-network address. Plain words for each outcome.
     */
    function internetBlock(v) {
      const n = v.internet, on = !!n.enabled, st = on ? n.status : 'off', port = n.port || info.lanPort;
      const sw = `<label class="ol-check"><input type="checkbox" data-net ${on ? 'checked' : ''}><span><b>Let friends join over the internet</b>${on ? '' : ' · your router lets friends anywhere in with an invite.'}</span></label>`;
      const retry = '<div class="row" style="margin-top:8px"><button type="button" class="btn sm" data-net-retry>Try again</button></div>';
      let inner = '';
      if (st === 'opening') inner = `<p class="small ol-net-note"><span class="spinner"></span><span>Asking your router to let friends in…</span></p>`;   // R17 finish: aligned like the notes below
      else if (st === 'ready' && n.invite) inner = `<div class="ol-copy"><code>${esc(n.invite)}</code><button type="button" class="btn sm" data-copy="${esc(n.invite)}">Copy</button></div>
          <p class="small dim">Friends can join with this invite: they paste it in <b>Play with friends</b>. Without Proliferate they can open <code>${esc(n.link)}</code> in a browser.
          ${onAndroid() ? '' : (document.documentElement.classList.contains('mac') ? 'The first time, your Mac may ask whether Proliferate may use the network: allow it.' : 'The first time, Windows may ask whether Proliferate may use the network: allow it.')}</p>`;
      // R17 finish: these three are advice, not failures of the app: dim text with a warn icon instead of red
      else if (st === 'refused') inner = `<p class="small ol-net-note">${icon('warn', 'sm')}<span>Your router didn't allow it. Turn on UPnP in your router, forward port ${esc(String(port))}, or use Tailscale.</span></p>${retry}`;
      else if (st === 'noRouter') inner = `<p class="small ol-net-note">${icon('warn', 'sm')}<span>Your router didn't answer, so friends can't reach this ${onAndroid() ? 'phone' : DEV} directly. Turn on UPnP in your router, forward port ${esc(String(port))}, or use Tailscale.</span></p>${retry}`;
      else if (st === 'shared') inner = `<p class="small ol-net-note">${icon('warn', 'sm')}<span>Your internet provider shares your address, so friends can't reach this ${onAndroid() ? 'phone' : DEV} directly. Use Tailscale, or online room codes once they're available.</span></p>`;
      else if (st === 'error') inner = `<p class="small ol-bad">${esc(n.error || "The friends' port could not open.")}</p>${retry}`;
      return `<div class="ol-where"><div class="ol-where-h">${icon('external', 'sm')} Internet</div>${sw}${inner}</div>`;
    }
    // 0.3.6: another deck for the next game, without a new room (the same request as "Open the room")
    body.querySelector('#olList').addEventListener('change', async e => {
      if (e.target.id !== 'olMyDeck') return;
      const pick = settled(e.target.value, opts.format), deck = specOf(pick), before = opts.deck;
      if (!deck) { e.target.value = before; return; }
      try {
        const r = await sendRoom({ deck });
        opts.deck = e.target.value = pick; saveOpts(opts); paint(r);
      } catch (x) { e.target.value = before; toast(x.message, 'bad'); }
    });
    body.querySelector('#olStart').onclick = async () => {
      const err = body.querySelector('#olStartErr');
      err.innerHTML = '';
      const go = async force => {
        const g = await gameState();
        if (g.kind === 'running' && !(await confirmDialog('End the current game?', `A game is in progress on this ${onAndroid() ? 'phone' : DEV}. Starting the room's game ends it.`, 'End it and start', 'danger'))) return;
        const r = await post('/api/online/start', { force });
        if (r && r.notReady && !force) {
          if (await confirmDialog('Start anyway?', `${r.error} An AI plays for whoever isn't ready.`, 'Start anyway')) return go(true);
          return;
        }
        if (!r || r.ok === false || !r.ws) throw new Error((r && r.error) || 'The game did not start.');
        paint(r);
        await mountGame(r.ws);
        gameState().catch(() => {});   // R15 live-friends: remembers this game's socket for Back to the game / Rejoin (lastWs)
      };
      try { await go(false); } catch (e) { err.innerHTML = `<div class="notice bad">${icon('warn')}<div>${esc(e.message)}</div></div>`; }
    };
    // R15 live-friends: ask the server first: lastWs() fell back to the default port (ws://127.0.0.1:7779/) because the
    // room's game was never remembered, so on another port "Back to the game" hung at "Connecting…"
    body.querySelector('#olBack').onclick = async () => { await gameState().catch(() => null); mountGame(lastWs()); };
    body.querySelector('#olClose').onclick = async () => {
      const v = await get('/api/online/lobby').catch(() => null);
      const text = v && v.started ? 'The game ends for everybody at the table.' : 'Everybody at the table is told that it closed.';
      if (!(await confirmDialog('Close the table?', text, 'Close the table', 'danger'))) return;
      try { await post('/api/online/stop', {}); } catch (e) { toast(e.message, 'bad'); }
      info.hosting = false; renderTab();
    };
    if (first) paint(first);
    refresh();
    poll = setInterval(() => { if (!document.hidden && !gameMounted()) refresh(); }, 1500);
  }

  /** What there is to say about a seat: ready, idle, away, not legal. */
  function friendChips(s) {
    const badges = [];
    if (s.ai) badges.push('<span class="chip ol-warn" title="They can take the seat back at any time">The AI plays for them</span>');   // 0.3.6
    if (s.bracket) badges.push(`<span class="chip ${s.over ? 'ol-warn' : ''}" title="${esc(`${s.said && s.said < s.bracket ? `They said Bracket ${s.said}. ` : ''}An estimate by the cards in the deck. ${s.why || ''}`.trim())}">${s.over ? icon('warn', 'sm') + ' ' : ''}Bracket ${s.bracket}${s.over ? ', above your table' : ''}</span>`);   // (only my own open table gets it: OnlineHost.seatsJson)
    if (s.phone) badges.push('<span class="chip" title="On a phone it is still a bit rough: give them a little more time">On a phone</span>');
    if (s.kind === 'friend') {
      badges.push(s.inGame ? '<span class="chip ol-good">Playing</span>' : s.ready ? `<span class="chip ol-good">${icon('check', 'sm')} Ready</span>` : '<span class="chip ol-wait">Not ready</span>');
      // R15 live-friends (M4): how long the game has waited for this friend; idle past the limit = a warning
      if (s.inGame && typeof s.deciding === 'number' && s.deciding >= 10) {
        const idle = s.deciding >= (info.idleWarnSeconds || 120);
        badges.push(`<span class="chip ${idle ? 'ol-warn' : 'ol-wait'}" title="${idle ? 'Not answering for a while: at the table you can pass for them or let the AI play' : 'The game is waiting for their decision'}">${idle ? icon('warn', 'sm') + ' Idle' : 'Deciding'} ${Math.floor(s.deciding / 60)}:${String(s.deciding % 60).padStart(2, '0')}</span>`);
      }
      // R15 live-friends (M3): a friend on another app version (same protocol, so they can play)
      if (s.app && info.appVersion && s.app !== info.appVersion) badges.push(`<span class="chip ol-warn" title="You have Proliferate ${esc(info.appVersion)}">Proliferate ${esc(s.app)}</span>`);
      if (s.via && s.via !== 'online') badges.push(`<span class="chip">${s.via === 'internet' ? 'Internet' : 'Home network'}</span>`);   // R16 upnp: internet
      if (s.connected === false && !s.inGame) badges.push('<span class="chip ol-wait">Away</span>');
      if (s.legality) badges.push(`<span class="chip ol-warn" title="${esc(s.legality)}">${icon('warn', 'sm')} Not format-legal</span>`);
    }
    if (s.banned) badges.push(`<span class="chip ol-warn" title="${esc(s.banned)}">Banned cards (house rules)</span>`);   // 2026-12-17
    return badges.join('');
  }
  /** Behind the three dots of a person's row. */
  function moreOf(s, who) {
    const other = !s.you && (s.kind === 'friend' || s.kind === 'host' && tab === 'join');
    const acts = (other ? F.personButtons(s, tab === 'host') + muteButton(s.name) : '')
      + (s.id && !s.back ? `<button type="button" class="btn sm ghost" data-back="${esc(s.id)}" title="They changed to another device or browser: a code gives them this seat there">Other device</button>` : '')
      + (s.id ? `<button type="button" class="btn sm ghost" data-kick="${esc(s.id)}" data-ingame="${s.inGame ? 1 : 0}" aria-label="Remove ${esc(who)}${s.inGame ? ' from the game' : ''}">Remove</button>` : '');
    return (s.id && s.back ? `<span class="small">Return code <b>${esc(s.back)}</b></span>` : '')
      + (acts ? `<details class="ol-rowmore" data-more="${esc(who)}" ${openRows.has(who) ? 'open' : ''}><summary class="btn sm ghost" aria-label="More for ${esc(who)}" title="Mute, block, remove">${glyph('more', 'sm')}</summary><div class="ol-acts">${acts}</div></details>` : '');
  }
  /** A seat as a friend sees it. */
  function seatRow(s) {
    const { who, deck } = seatLine(s, gState?.lobby?.quick);
    return `<div class="ol-row ol-p ${s.kind === 'open' ? 'ol-open' : ''} ${s.you ? 'ol-you' : ''}">
      ${s.kind === 'open' ? `<span class="avatar ol-free">${icon('users', 'sm')}</span>` : `<span class="avatar" style="background:${COLORS[(s.seat - 1) % 6]}">${esc([...(who || '?')][0].toUpperCase())}</span>`}
      <div class="ol-main"><div class="ol-who">${esc(who)}${s.you ? ' <span class="dim small">· you</span>' : s.kind === 'host' ? ' <span class="dim small">· host</span>' : s.kind === 'ai' ? ' <span class="dim small">· AI</span>' : ''}</div>
        <div class="dim small ol-says">${esc(deck || (s.kind === 'friend' ? 'Choosing a deck…' : ''))}</div></div>
      <div class="ol-badges">${friendChips(s)}</div>${moreOf(s, who)}
    </div>`;
  }

  const muteButtons = (el, again) => el.querySelectorAll('[data-mute]').forEach(b => b.onclick = () => { muted.set(b.dataset.mute, !muted.has(b.dataset.mute)); again(); });

  /** onPhrases (the host): "Only ready phrases" was switched. */
  function chatBox(el, onSend, onPhrases) {
    el.innerHTML = `<div class="ol-chat-h small dim">Chat</div><button type="button" class="btn sm ol-talk" title="${esc(talk.tip)}" hidden>${icon('external', 'sm')} Talk on Discord</button><div class="ol-chat-log" aria-live="polite"></div>
      <div class="ol-quick">${QUICK_CHAT.map(q => `<button type="button" class="btn sm" data-q="${esc(q)}">${esc(q)}</button>`).join('')}</div>
      <p class="small dim ol-quick-note" hidden><span></span><button type="button" class="ol-hide" hidden></button></p>
      <form class="row ol-chat-form"><input type="text" maxlength="200" placeholder="Say something…" aria-label="Chat message"><button class="btn sm" type="submit">Send</button></form>
      ${onPhrases ? '<label class="small ol-only" title="Nobody can type at this table while this is on" hidden><input type="checkbox"> Only ready phrases</label>' : ''}`;
    const log = el.querySelector('.ol-chat-log'), voice = el.querySelector('.ol-talk');
    voice.onclick = () => talk.open();
    let shown = '', had = null;
    const hide = el.querySelector('.ol-hide'), only = el.querySelector('.ol-only');
    hide.onclick = () => { typed.hidden = !typed.hidden; if (had) had(); };
    if (only) only.firstChild.onchange = e => onPhrases(e.target.checked);
    el.querySelectorAll('[data-q]').forEach(b => b.onclick = () => onSend(b.dataset.q));
    el.querySelector('form').onsubmit = e => { e.preventDefault(); const i = el.querySelector('input'); if (i.value.trim()) onSend(i.value.trim()); i.value = ''; };
    return {
      set(all, room) {   // room = what the host said about this table (quick: strangers sit here, or may)
        const v = room || {}, quick = !!v.quick; had = () => this.set(all, room);
        voice.hidden = !talk.link;
        el.querySelector('form').hidden = quick && !(v.typing && !typed.hidden); el.querySelector('.ol-quick-note').hidden = !quick;
        el.querySelector('.ol-quick-note span').textContent = quick ? chatNote(v) : '';
        hide.hidden = !quick || v.typing === undefined || !!v.phrases; hide.textContent = typed.hidden ? 'Show chat' : 'Hide chat';
        if (only) { only.hidden = !quick || v.typing === undefined; only.firstChild.checked = !!v.phrases; }
        const list = all.filter(c => readable(c, quick));
        const key = JSON.stringify(list.map(c => c.at));
        if (key === shown) return;
        shown = key;
        log.innerHTML = list.length ? list.map(c => `<div><b>${esc(c.from)}</b> ${esc(c.text)}</div>`).join('') : '<div class="dim small">No messages yet.</div>';
        log.scrollTop = log.scrollHeight;
      },
    };
  }

  // ------------------------------------------------------------------ join
  function joinSetup(prefill) {
    audioWithFriends(false);
    const r = relay(), was = savedSeats();   // 0.3.6: the window was closed: the seat is still there
    body.innerHTML = `
      <div class="ol-grid">
        <section class="panel" aria-labelledby="h-olj">
          <div class="panel-title"><h2 id="h-olj">Join a friend's room</h2></div>
          ${was.length ? `<div class="notice" id="olWas"><div>You have a seat in room <b>${esc(was[0].code)}</b>.</div>${was.map((s, i) => `<button type="button" class="btn sm primary" data-goback="${i}">Go back as ${esc(s.name)}</button>`).join('')}<button type="button" class="btn sm ghost" id="olForget">Forget it</button></div>` : ''}
          <label class="field">Your name<input type="text" id="olJName" maxlength="24" value="${esc(opts.name || '')}" placeholder="Friend" spellcheck="false" autocomplete="nickname"></label>
          <label class="field" style="margin-top:12px">Room code or address
            <input type="text" id="olJCode" value="${esc(prefill || opts.join || '')}" placeholder="${onPhone() ? (r ? 'Code, or paste an invite' : 'Paste the invite') : r ? 'K7QP4M  or  192.168.1.20:7780/K7QP4M' : '192.168.1.20:7780/K7QP4M'}" spellcheck="false" autocomplete="off" autocapitalize="characters" autocorrect="off"></label>
          <p class="small dim ol-join-hint">${r ? 'A 6-letter code joins online. An address joins over your home network.' : 'Online codes are off (no relay set up): pick a game on your Wi-Fi below, or ask your host for their home-network address.'}</p>
          <div class="row" style="margin-top:12px"><button type="button" class="btn primary" id="olJoin">${icon('users', 'sm')} Join</button></div>
          <div id="olJoinErr" style="margin-top:12px"></div>
          <div class="row" id="olBackRow" hidden><label class="field" style="flex:1">Return code (your host sees it at your seat)<input type="text" id="olBackCode" maxlength="8" placeholder="K7QP4M" spellcheck="false" autocomplete="off" autocapitalize="characters"></label>
            <button type="button" class="btn primary" id="olBackGo" style="align-self:flex-end">Take my seat back</button></div>
          <div class="ol-lan" aria-labelledby="h-ollan"><h3 id="h-ollan">Games on your Wi-Fi</h3>
            <div id="olLanList" aria-live="polite"><p class="small dim">Looking for games on your Wi-Fi…</p></div></div>
        </section>
        <section class="panel ol-help" data-m-fold aria-labelledby="h-olhow"><div class="panel-title"><h2 id="h-olhow">How it works</h2></div>
          <ol class="small dim"><li>Your host opens a room and tells you the code.</li><li>You pick one of your decks; its list goes to the host's Proliferate, which checks it.</li>
          <li>When everyone is ready the host starts. You see only your own hand; Forge on the host's ${onAndroid() ? 'phone or PC' : 'PC'} runs every rule.</li></ol></section>
      </div>`;
    if (was.length) {
      body.querySelectorAll('[data-goback]').forEach(b => b.onclick = () => { const s = was[b.dataset.goback]; startGuest(s.url, s.code, s.name, s.key); });
      body.querySelector('#olForget').onclick = () => { forgetRoom(was[0].url); body.querySelector('#olWas').remove(); };
    }
    body.querySelector('#olBackCode').addEventListener('keydown', e => { if (e.key === 'Enter') body.querySelector('#olBackGo').click(); });
    body.querySelector('#olBackGo').onclick = () => { if (body.querySelector('#olBackCode').value.trim()) body.querySelector('#olJoin').onclick(body.querySelector('#olBackCode').value.trim()); };
    body.querySelector('#olJoin').onclick = back => {
      const err = body.querySelector('#olJoinErr');
      err.innerHTML = '';
      let t;
      const seek = seekOf(body.querySelector('#olJCode').value);
      if (seek && r) { opts.name = body.querySelector('#olJName').value.trim() || opts.name; saveOpts(opts); show('friends'); F.peek(seek); return; }
      try { t = guestTarget(body.querySelector('#olJCode').value, relay()); } catch (e) { err.innerHTML = `<div class="notice bad">${icon('warn')}<div>${esc(e.message)}</div></div>`; return; }
      opts.name = body.querySelector('#olJName').value.trim(); opts.join = body.querySelector('#olJCode').value.trim(); saveOpts(opts);
      startGuest(t.url, t.code, opts.name || 'Friend', '', typeof back === 'string' ? back : '');
    };
    body.querySelector('#olJCode').addEventListener('keydown', e => { if (e.key === 'Enter') body.querySelector('#olJoin').click(); });
    // 0.3.6: a friend's whole message pasted: a one-line box glues its lines together, so only the link (or the code) goes in
    body.querySelector('#olJCode').addEventListener('paste', e => {
      const text = (e.clipboardData && e.clipboardData.getData('text')) || '';
      if (!/\s/.test(text.trim())) return;
      try { const t = guestTarget(text, relay()); if (t.via === 'online') { e.preventDefault(); e.target.value = t.url.replace(/^ws/, 'http').replace('/g/', '/'); } } catch { /* pasted as it is */ }
    });
    // R30 screens (m15): on a phone, typing the code keeps the Join button in view above the keyboard
    if (onPhone()) {
      const keep = () => { const b = body.querySelector('#olJoin'); if (b && document.activeElement && document.activeElement.id === 'olJCode') b.scrollIntoView({ block: 'nearest' }); };
      const vv = window.visualViewport;
      body.querySelector('#olJCode').addEventListener('click', e => { if (e.target.value === (opts.join || '') && e.target.selectionStart === e.target.selectionEnd) e.target.select(); });   // the invite of last time: the new one takes its place
      body.querySelector('#olJCode').addEventListener('focus', () => { setTimeout(keep, 350); setTimeout(keep, 800); });
      if (vv) { vv.addEventListener('resize', keep); const off = () => vv.removeEventListener('resize', keep); window.addEventListener('hashchange', off, { once: true }); }
    }
    scanLan();
  }

  /**
   * R22 p2p: "Games on your Wi-Fi". Rooms open on this network answer LanDiscovery (GET /api/online/discover asks); one
   * tap fills in the invite and joins. Asks every 3 s while this Join form is on screen.
   */
  function scanLan() {
    clearInterval(poll);
    const paintLan = games => {
      const box = body.querySelector('#olLanList');
      if (!box) return false;
      if (!games.length) {
        box.innerHTML = `<p class="small dim">No open games found on this Wi-Fi yet. When a friend opens a room (Set up a table, with <b>Home network</b> on), it shows up here.</p>`;
        return true;
      }
      box.innerHTML = `<ul class="ol-lan-list">${games.map(g => {
        const what = [g.format === 'constructed' ? 'Constructed' : 'Commander',
          g.started ? 'playing now' : g.open ? `${g.open} seat${g.open === 1 ? '' : 's'} open` : 'no open seat'].join(' · ');
        const off = !g.compatible ? 'needs the same Proliferate version' : '';
        return `<li><span class="ol-lan-who"><b>${esc(g.name)}</b><span class="small dim">${esc(what)}${off ? ' · ' + esc(off) : ''} · <code>${esc(g.invite)}</code></span></span>
          <button type="button" class="btn sm primary" data-inv="${esc(g.invite)}" ${off ? 'disabled' : ''}>${icon('users', 'sm')} Join</button></li>`;
      }).join('')}</ul>`;
      box.querySelectorAll('[data-inv]').forEach(b => b.onclick = () => {
        const code = body.querySelector('#olJCode');
        if (!code) return;
        code.value = b.dataset.inv;
        body.querySelector('#olJoin').click();
      });
      return true;
    };
    let busy = false;
    const ask = async () => {
      if (busy || !alive || document.hidden || lobby || tab !== 'join' || !body.querySelector('#olLanList')) return;
      busy = true;
      try { const r = await get('/api/online/discover'); if (alive && !lobby && !paintLan(Array.isArray(r.games) ? r.games : [])) clearInterval(poll); }
      catch (e) { if (e && e.kind === 'missing') { clearInterval(poll); body.querySelector('.ol-lan')?.remove(); } /* else busy: the next try */ }
      finally { busy = false; }
    };
    ask();
    poll = setInterval(ask, 3000);
  }

  // ------------------------------------------------------------------ guest: the lobby
  let gState = null;
  let seatWait = null;   // 0.3.8: no seat for us yet: asked for again by itself, while this page is open
  const stopWait = () => { seatWait?.stop(); seatWait = null; };
  function startGuest(url, code, name, key, back = '', pass = '', fresh = !key) {   // fresh = a new seat: the chosen deck goes in by itself
    stopWait();
    clearInterval(poll); poll = 0;   // R22 p2p: the Wi-Fi scan of the Join form
    if (/[?&]join=/.test(location.hash)) history.replaceState(history.state, '', '#/online');   // 0.3.6: the link is used up (a reload in the room said "Leave this room first")
    audioWithFriends(true);
    gState = { url, code, name, lobby: null, deck: null, deckErr: '', status: 'connecting', statusText: '', chat: [] };
    try { sessionStorage.setItem(SESSION, JSON.stringify({ url, code, name, key })); } catch { /* ignore */ }
    // 0.3.6: the deck chosen before the invite, or the one played the last time, goes in by itself
    let autoDeck = tab === 'join' && fresh && !back && specOf(opts.guestDeck || (opts.guestDeck = opts.deck) || '')
      ? m => { if (!m.seats.find(s => s.you)?.deck && body.querySelector('#olGSend')) body.querySelector('#olGSend').click(); } : null;
    let door = false;   // the host is being asked about us
    let again;
    lobby = connectLobby(url, {
      room: code, name, key, back, pass, prove: (room, ask) => post('/api/online/friends/proof', { room, ask }).then(r => (r && r.proof) || ''), app: info.appVersion || '',   // R15 live-friends (M3)
      onStatus: (st, text) => { if (st === 'waiting') door = true; gState.status = st; gState.statusText = text || ''; if (alive && tab === 'join') paintGuest(); },
      onLobby: m => {
        if (door) { door = false; awayNote('', 'answer', 'The host lets you in', `${plainName(m.host, 'The host')} lets you in. Come back to the table.`); }
        // 0.3.6: the host went back to the room after the game: so does this window (it stayed at the result, also when the next game began)
        again ??= !!key && !!m.started;   // (came back to a running game with a kept seat)
        if (gState.playing && !m.started && gameMounted()) { unmountGame(); history.replaceState(history.state, '', '#/online'); toast('Back in the room. Keep your deck or take another one.'); }
        gState.playing = !!m.started;
        if (m.copies && m.key) post('/api/online/heir', { url, key: m.key }).catch(() => {});   // 0.3.8: this app plays the host's game along, and runs it on if the host is gone
        gState.lobby = m; gState.chat = m.chat || []; gState.code = m.room || code;
        try { sessionStorage.setItem(SESSION, JSON.stringify({ url, code, name, key: m.key })); } catch { /* ignore */ }
        saveRoom(url, { code, name: m.name, key: m.key });
        if (alive && tab === 'join') { if (body.querySelector('#olGList')) paintGuest(); else guestLobbyView(); }   // keep the deck choice and a half-typed message
        if (autoDeck) { const send = autoDeck; autoDeck = null; send(m); }
      },
      onDeckOk: m => { gState.deck = m; gState.deckErr = ''; gState.sending = false; paintGuest(); },
      onOffered: n => { gState.sending = false; gState.deckErr = ''; paintGuest(); toast(`Your host can now let an AI play ${n}`, 'good'); },
      onDeckError: (t, maybe = []) => { gState.deckErr = t; gState.maybe = gState.pasted ? maybe : []; gState.sending = false; paintGuest(); },
      onChat: m => { gState.chat.push(m); if (gState.chat.length > 40) gState.chat.shift(); paintGuest(); },
      onNotice: t => toast(t),
      onStart: m => {
        rememberSeat(url, m.token);
        guardStatus();
        if (!gameMounted()) awayNote('', 'start', 'The game is starting', `${plainName(gState?.lobby?.host, 'The host')} starts the game.`);
        if (gameMounted()) return;   // the lobby reconnected during the game: the table is already up
        const word = returned();
        if (word) toast(word, '', 9000);
        else if (!document.documentElement.classList.contains('phone')) toast(again ? 'You are back at the table.' : `The game is starting: you're seat ${m.seat}`, 'good');   // (on a phone it lay over Keep and Mulligan; the table says it too)
        mountGame(url);
      },
      onGone: (text, why) => {
        if (door) { door = false; awayNote('', 'answer', 'No seat at this table', "The host said no or didn't answer."); }
        lobby = null;
        const own = key || back ? '' : seatInstead(url, name, why);
        if (own && alive) { startGuest(url, code, name, own); return; }
        try { sessionStorage.removeItem(SESSION); } catch { /* ignore */ }
        if (seatGone(why) && info.copies) post('/api/online/heir', { stop: true, back: true }).catch(() => {});
        if (seatGone(why)) forgetRoom(url, gState?.lobby?.key || key || 'none');
        if (F.view?.knock) F.call('unknock');
        if (!alive) return;
        if (tab !== 'join' && tab !== 'friends') tab = 'join';
        if (tab === 'friends') { renderTab(); toast(text, 'bad', 9000); return; }
        renderTab();
        if (why === 'back' && body.querySelector('#olBackRow')) body.querySelector('#olBackRow').hidden = false;
        const err = body.querySelector('#olJoinErr');
        const say = (t, bad) => { const e = body.querySelector('#olJoinErr'); if (e) e.innerHTML = `<div class="notice ${bad ? 'bad' : ''}">${icon(bad ? 'warn' : 'info')}<div>${esc(t)}</div></div>`; }, soon = err && refusedForNow(why, text);
        if (err) say(WAITS[soon] || text, !soon && why !== 'closed');
        const over = err && !soon && nextGame(text, why, code);   // fb-0587 (a picture for a player first): what happened in one line, and three ways to a game
        if (over) {
          err.innerHTML = `<div class="notice ol-over"><div><b>${esc(over)}</b><div class="row" style="margin-top:10px"><button type="button" class="btn sm primary" data-next="find">See open tables</button><button type="button" class="btn sm" data-next="host">Host a game</button><a class="btn sm" href="#/play">Play the AI</a></div></div></div>`;
          err.querySelectorAll('[data-next]').forEach(b => b.onclick = () => show(b.dataset.next));
        }
        if (soon) seatWait = waitForSeat(url, { room: code, name, app: info.appVersion || '', prove: (room, ask) => post('/api/online/friends/proof', { room, ask }).then(r => (r && r.proof) || '') }, {
          onWait: k => say(WAITS[k]),
          onEnd: t => { seatWait = null; say(t || 'Nobody could let you in so far. Press Join to try again.', true); },
          onSeat: k => { seatWait = null; awayNote('', 'answer', 'There is a seat for you', 'You are at the table now.'); if (alive && !lobby) { tab = 'join'; startGuest(url, code, name, k, '', '', true); } },
        }, soon);
      },
    });
    guestLobbyView();
  }

  function guestLobbyView() {
    if (!gState) { joinSetup(); return; }
    bars();
    if (!gState.lobby && savedSeats(gState.url).find(s => s.ran)) {   // 0.3.8: a game that ran here goes on elsewhere: no deck to choose, only to wait
      body.innerHTML = `<section class="panel" aria-labelledby="h-olw"><div class="panel-title"><h2 id="h-olw">Back to your game</h2></div><p class="row dim"><span class="spinner"></span> <span id="olWaits" role="status">Connecting…</span></p>
        <div class="row" style="margin-top:14px"><button type="button" class="btn" id="olWLeave">Not now</button></div></section>`;
      body.querySelector('#olWLeave').onclick = () => { leaveRoom(); renderTab(); };
      paintGuest(); return;
    }
    body.innerHTML = `
      <div class="ol-grid">
        <section class="panel" aria-labelledby="h-olgd">
          <div class="panel-title"><h2 id="h-olgd">Your deck</h2><span class="chip" id="olGFmt"></span></div>
          <p class="ol-step" id="olGWhy" role="status">Connecting…</p>
          <label class="field"><span class="sr-only">Deck</span><select id="olGDeck">${deckOptions(opts.guestDeck || opts.deck || '')}</select></label>${deckRetryNote()}
          <div class="row" style="margin-top:10px"><button type="button" class="btn" id="olGPics">${icon('search', 'sm')} See the decks</button><button type="button" class="btn" id="olGPaste">Paste a list</button></div>
          <div class="row" style="margin-top:14px"><button type="button" class="btn primary" id="olGReady">I'm ready</button><button type="button" class="btn primary" id="olGBack" hidden>${icon('swords', 'sm')} Back to the game</button>
            <button type="button" class="btn" id="olGSend" hidden>${icon('check', 'sm')} Use this deck</button>
            <button type="button" class="btn ghost" id="olGOffer" hidden title="The host can let an AI play it. Your own deck stays the one you chose.">Let an AI play this one</button>
            <span class="spacer"></span><button type="button" class="btn danger" id="olGLeave">Leave</button></div>
          ${tellChoice('Tell me when the game starts')}
          <div id="olGDeckNote" style="margin-top:12px"></div>
          <div id="olGHouse" style="margin-top:12px"></div><!-- 2026-12-17: the host's house rules, seen before ready -->
          <div id="olGAdd"></div>
        </section>
        <section class="panel" aria-labelledby="h-olg">
          <div class="panel-title"><h2 id="h-olg">At the table</h2><span class="small dim"><span id="olGStatus"></span> <span class="ol-code sm">${esc(gState.code)}</span></span></div>
          <div class="ol-list" id="olGList"><div class="row dim"><span class="spinner"></span> Connecting…</div></div>
          <div class="divider"></div>
          <div id="olGChat"></div>
          <p class="small dim" style="margin-top:12px">The host's Proliferate gets the list of the deck you play; nothing else from your ${onAndroid() ? 'phone' : DEV} is shared.</p>
        </section>
      </div>`;
    gState.chatBox = chatBox(body.querySelector('#olGChat'), text => lobby && lobby.chat(text));
    const sendDeck = async forAi => {
      const pick = body.querySelector('#olGDeck'), v = pick.value = settled(pick.value, gState.lobby?.format);
      const spec = specOf(v);
      if (!spec) { gState.deckErr = 'Choose a deck first.'; paintGuest(); return; }
      if (!forAi) { opts.guestDeck = v; saveOpts(opts); gState.pasted = ''; gState.maybe = []; }
      const put = d => forAi ? lobby.offer(d) : lobby.deck(d);
      gState.sending = true; gState.deckErr = ''; paintGuest();
      try {
        if (spec.random) put(spec);
        else if (spec.precon) put({ precon: spec.precon });
        else {
          const f = await api.deckFile(spec.file);
          if (!f || f.error || !f.text) throw new Error((f && f.error) || 'Could not read that deck.');
          put({ name: deckTitle(spec.file), text: f.text, commanders: f.commanders || [] });
        }
      } catch (e) { gState.sending = false; gState.deckErr = e.message; paintGuest(); }
    };
    body.querySelector('#olGSend').onclick = () => sendDeck(false);
    // choosing is enough: with "Use this deck" as a step of its own people sat before a grey "I'm ready"
    let late = 0;
    body.querySelector('#olGDeck').onchange = () => { clearTimeout(late); if (body.querySelector('#olGDeck').value) late = setTimeout(() => { if (alive && gState && !gState.lobby?.seats.find(s => s.you)?.inGame) sendDeck(false); }, 400); };
    body.querySelector('#olGOffer').onclick = () => sendDeck(true);
    // the same choice with pictures, and a list that is no saved deck
    const inGame = () => !!gState?.lobby?.seats.find(s => s.you)?.inGame, sel = body.querySelector('#olGDeck');
    body.querySelector('#olGPics').onclick = async () => {
      const v = await chooseDeck({ files: (deckList.mine || []).filter(isDeckFile), precons: (deckList.precons || []).map(p => p.name ? p : { name: p }), selected: gState.pasted ? '' : sel.value });
      if (!v || !alive || !lobby || !sel.isConnected || inGame()) return;
      sel.value = v; gState.pasted = ''; sendDeck(false);
    };
    body.querySelector('#olGPaste').onclick = async () => {
      const text = await pasteDeck(gState.pasted || '');
      if (!text || !alive || !lobby || !sel.isConnected || inGame()) return;
      sendList(text);
    };
    const sendList = (text, commanders) => { sel.querySelector('option[value=""]')?.remove(); sel.prepend(new Option('The list you pasted', '')); sel.value = ''; gState.pasted = text; gState.sending = true; gState.deckErr = ''; gState.maybe = []; paintGuest(); lobby.deck({ name: 'My deck', text, ...(commanders ? { commanders } : {}) }); };
    body.querySelector('#olGDeckNote').addEventListener('click', e => { const b = e.target.closest('[data-cmd]'); if (b && lobby && gState.pasted) sendList(gState.pasted, [b.dataset.cmd]); });
    body.querySelector('#olGReady').onclick = () => {
      const me = gState.lobby && gState.lobby.seats.find(s => s.you);
      if (lobby) lobby.ready(!(me && me.ready));
    };
    body.querySelector('#olGBack').onclick = () => mountGame(gState.url);
    body.querySelector('#olGLeave').onclick = async () => {
      if (!(await confirmDialog('Leave the room?', 'Your seat goes to someone else (or an AI).', 'Leave', 'danger'))) return;
      leaveRoom();
      renderTab();
    };
    paintGuest();
  }

  function paintGuest() {
    const w = alive && gState && body.querySelector('#olWaits'); if (w) w.textContent = gState.status === 'reconnecting' && gState.statusText || 'Connecting…';
    if (!alive || !gState || tab !== 'join' || !body.querySelector('#olGList')) return;
    const L = gState.lobby;
    let step = gState.status === 'waiting' ? 'The host is asked whether you may join.' : 'Connecting…';
    if (!L && gState.status === 'waiting') body.querySelector('#olGList').innerHTML = `<div class="notice"><span class="spinner"></span><div><b>${esc(gState.statusText || 'The host is asked whether you may join.')}</b><br><span class="small">${/^An AI/.test(gState.statusText || '') ? 'If they say yes you' : 'This table is open to anyone, so the host says yes to each new player. You'} go in by yourself.</span></div></div>`;
    const st = body.querySelector('#olGStatus');
    st.textContent = gState.status === 'open' ? (L ? 'Room' : '') : gState.status === 'waiting' ? '' : gState.status === 'reconnecting' ? (gState.statusText || 'Reconnecting…') : 'Connecting…';
    if (L) {
      const list = body.querySelector('#olGList'), rows = L.seats.map(seatRow).join('');
      if (list.dataset.html !== rows) { list.dataset.html = rows; list.innerHTML = rows; muteButtons(list, paintGuest); }   // (only when something changed: nobody's click is lost)
      body.querySelector('.panel-title .ol-code').textContent = gState.code;
      body.querySelector('#olGFmt').textContent = L.format === 'constructed' ? 'Constructed' : 'Commander';
      const me = L.seats.find(s => s.you) || {};
      const ready = body.querySelector('#olGReady');
      ready.textContent = me.ready ? 'Not ready' : "I'm ready";
      ready.className = me.ready ? 'btn' : 'btn primary'; ready.hidden = !!me.inGame;
      ready.disabled = !me.deck || !!me.inGame;
      const others = L.seats.filter(s => s.kind === 'friend' && !s.you && !s.ready).length;
      step = me.inGame || L.started ? 'The game is on.' : gState.sending ? `${L.host} gets your deck…` : gState.deckErr ? gState.maybe?.length ? 'Which card is your commander?' : 'This deck does not work here. Pick another one.' : !me.deck ? 'Pick your deck.' : !me.ready ? "Press I'm ready when you like this deck." : others ? 'You are ready. Waiting for the others.' : `You are ready. ${L.host} starts the game.`;
      if (gState.status === 'reconnecting') step = `Connecting to ${L.host} again…`;
      if (L.started) notePlayed(L.seats);
      const add = L.started ? '' : newPeople(L.seats), ad = body.querySelector('#olGAdd');
      if (ad.dataset.html !== add) { ad.dataset.html = add; ad.innerHTML = add; }
      body.querySelector('#olGOffer').hidden = !L.offers || !L.seats.some(s => s.kind === 'ai') || !!me.inGame;
      body.querySelector('#olGBack').hidden = !(L.started || me.inGame);
      body.querySelector('#olGHouse').innerHTML = L.houseRules   // 2026-12-17
        ? `<div class="notice warn" role="note">${icon('warn')}<div><b>House rules: banned cards allowed.</b> The host allows cards from the banned list in everyone's own deck for this game. Ready up only if that is fine with you.</div></div>` : '';
    }
    const why = body.querySelector('#olGWhy');
    if (why.textContent !== step) why.textContent = step;
    const note = body.querySelector('#olGDeckNote');
    note.innerHTML = gState.sending ? ''
      : gState.deckErr ? `<div class="notice ${gState.maybe?.length ? '' : 'bad'}">${icon('warn')}<div>${esc(gState.deckErr)}${gState.maybe?.length ? `<div class="row" style="margin-top:10px">${gState.maybe.map(n => `<button type="button" class="btn sm" data-cmd="${esc(n)}">${esc(n)}</button>`).join('')}</div>` : ''}</div></div>`
      : gState.deck ? `<div class="notice good">${icon('check')}<div><b>${esc(preconTitle(gState.deck.name))}</b>${gState.deck.commander ? ` · ${esc(gState.deck.commander)}` : ''} · ${gState.deck.cards} cards${gState.deck.legality ? `<br><span class="small">Not format-legal: ${esc(gState.deck.legality)}. The host allows it.</span>` : ''}${gState.deck.banned ? `<br><span class="small">${esc(gState.deck.banned)}</span>` : ''}</div></div>` : '';
    if (gState.chatBox) gState.chatBox.set(gState.chat || [], L);
  }

  /**
   * The table asks this computer's own server whether "its" game still exists after a few failed reconnects, and shows
   * "This game has ended" when not. A friend's game runs on the host, so while the room is open that question is not
   * asked here (the host's socket says "ended" itself). See the note for table.js in docs/MULTIPLAYER.md.
   */
  function guardStatus() {
    if (restoreFetch) return;
    const orig = window.fetch;
    window.fetch = function (input, init) {
      const u = typeof input === 'string' ? input : input && input.url;
      if (gameMounted() && typeof u === 'string' && /(^|\/\/[^/]+)\/api\/game\/status/.test(u) && !/^https?:\/\/(?!127\.0\.0\.1|localhost)/.test(u)) {
        return Promise.resolve(new Response('{}', { status: 503, headers: { 'Content-Type': 'application/json' } }));
      }
      return orig.call(this, input, init);
    };
    restoreFetch = () => { window.fetch = orig; restoreFetch = null; };
  }

  // nobody sees the page: the room and the friends list are asked all the same (common/joinnotes.js), so an answer or a new player is said, and who is let in goes in
  const awayEnd = whileAway(hidden => {
    if (hidden) F.poll(true);
    if (!info.hosting) return;
    if (tab !== 'host') get('/api/online/lobby').then(roomNews, () => {}); else if (hidden) refreshRoom?.();
  });
  if (F.waits(!!info.hosting)) tab = 'friends';   // (the table of Host a game, and nobody sits there yet)
  F.start();
  renderTab();
  if (params?.ask) history.replaceState(history.state, '', '#/online');
  if (askAt) F.askAt(askAt);
  if (seekLink) {
    history.replaceState(history.state, '', '#/online');
    if (tab === 'friends') F.peek(seekLink);
  }
  // an invite taken on another page (common/friendnews.js)
  const take = who => F.call('seen').then(() => { const i = F.view?.invites.find(x => x.id === who); if (i && alive) F.accept(i); else if (alive) toast('That invite is over.'); });
  taker.take = take;
  if (params?.invite) F.call('seen').then(() => { const i = F.view?.invites.find(x => x.id === params.invite); history.replaceState(history.state, '', '#/online'); if (i && alive) F.accept(i); else if (alive) toast('That invite is over.'); });
  // a reload while in a friend's room: back into it (and to the table, if the game is on)
  if (!lobby && saved && saved.url && !info.hosting) startGuest(saved.url, saved.code, saved.name || opts.name || 'Friend', saved.key || '');
  // 0.3.8: the link of a room where this app has a seat (Proliferate was closed in the middle): back to it. A room that is new to us waits for "Join"
  if (params?.join && !lobby && !linkWaits && !info.hosting) {
    let at = null; try { at = guestTarget(opts.join, relay()); } catch { /* said when they press Join */ }
    if (at) seatToGoBack(at.url).then(s => { if (s && alive && !lobby && tab === 'join') startGuest(s.url, s.code, s.name, s.key); });
  }
  if (seekLink && tab !== 'friends') leaveFirst('ask at the other one').then(yes => { if (yes && alive) { show('friends'); F.peek(seekLink); } });
  if (linkWaits) {
    history.replaceState(history.state, '', '#/online');
    leaveFirst('join the other game').then(yes => { if (yes && alive) show('join'); });
  }

  return () => {
    alive = false;
    if (taker.take === take) taker.take = null;
    stopWait();
    awayEnd();
    clearInterval(poll);
    F.end();
    // leaving this screen keeps a room you host open (the lobby is on the server); a friend's lobby connection closes
    // unless their game is on (the table keeps its own connection), and the seat waits for a reload
    if (lobby && !gameMounted()) { lobby.close(); lobby = null; }
    if (restoreFetch && !gameMounted()) restoreFetch();
  };
}
