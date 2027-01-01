// Proliferate: Play with friends > the first page (Make a link, Host a game, Join a game, a pasted link), Friends list and All open tables (docs/MULTIPLAYER.md "Friends list and open tables").
// The list, requests and invites come from this PC's own server (/api/online/friends, Friends.java); views/online.js owns the room and draws these pages. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { get, post } from '../common/api.js';
import { esc, icon, glyph, toast, confirmDialog } from '../common/ui.js';
import { friendsNews, KNOCK_WORDS } from '../common/joinnotes.js';
import { tellChoice } from '../common/awaynote.js';
import { switchTell, TAG_URL, tellSays, wanted } from '../common/opentable.js';
import { DISCORD_URL } from '../common/bugreport.js';
import { gameMounted, gameState, lastWs, mountGame, startGame } from '../common/game.js';
import { rivalNames } from '../common/store.js';
import { bracketFull, bracketPlain } from '../common/bracket.js';
import { above, aboveWords, answers, fitting, limit, other, says, sayings, sortTables, tableWord } from '../common/findgame.js';

/** Any, 1 ... 5: what a table is for. attr = the buttons' data attribute. */
export const bracketSeg = (now, attr) => `<div class="seg fr-seg fr-br" role="group" aria-label="What bracket do you want to play?">${[0, 1, 2, 3, 4, 5].map(n => `<button type="button" ${attr}="${n}" aria-pressed="${n === now}" title="${n ? bracketFull(n) : 'Any deck is fine'}">${n || 'Any'}</button>`).join('')}</div>`;
/** The plain word under it. */
export const bracketSays = n => n ? bracketPlain(n).replace(/^./, c => c.toUpperCase()) : 'Any deck is fine';
/** "K7QP-4MXA-W2TB" */
export const showCode = c => String(c || '').replace(/(.{4})(?=.)/g, '$1-');
const seats = n => `${n} seat${n === 1 ? '' : 's'} free`;
const size = n => n === 2 ? '1 against 1' : `${n} people`;
const fmt = f => f === 'constructed' ? 'Constructed' : 'Commander';

/**
 * o: {body, opts, save(), relay(), deckOptions(selected), deckNote(), hosting(), seated(), openTable({open, bracket, people, format, deck, seek}) -> room view,
 *     join(code, pass, host), leaveFirst(what) -> bool, show(tab), changed(view), room() -> the open room, closeTable(), protocol(),
 *     decks() -> {mine, pre} with their brackets, settled(deck, format, bracket) -> a deck with a name, specOf(deck)}
 */
export function createFriends(o) {
  let F = null, timer = 0, alive = true, tab = '', html = '', looking = false, busy = false, asked = 0;
  const more = new Set(), inviting = new Set();
  const { body, opts } = o;

  // ------------------------------------------------------------------ the server
  /** One request; an error the server words itself comes back as a toast (quiet: not even that). Returns whether it worked. */
  async function call(what, b = {}, quiet = false) {
    asked++;
    try {
      const r = await post('/api/online/friends/' + what, b);
      take(r);
      if (r && r.ok === false) { if (!quiet) toast(r.error || 'That did not work. Try again.', 'bad', 7000); return false; }
      return true;
    } catch (e) { if (!quiet) toast(e.message, 'bad'); return false; }
  }
  function take(v) {
    if (!alive || !v || !Array.isArray(v.friends)) return;
    F = v;
    friendsNews(F);
    o.changed(F);
    paint();
    granted();
  }
  // "Join" on the card in the menus (common/opentable.js): asks at that table as soon as the list is here, like the button on this page
  let wish = '', wishEnds = 0;
  function granted() {
    if (!wish || !(F.status === 'ready' && F.looked) && Date.now() < wishEnds && !['old', 'elsewhere'].includes(F.status)) return;
    const t = wish; wish = '';
    if (o.hosting() || o.seated() || F.knock) return;
    if (F.status === 'ready' && tableOf(t)) ask(t); else toast('That table is full or closed now.');
  }
  async function poll(hidden) {   // (true: asked for by joinnotes.js, while another window is in front)
    if (busy || document.hidden && hidden !== true || !alive) return;
    busy = true;
    const n = asked;
    try { const v = await get('/api/online/friends'); if (n === asked) take(v); } catch { /* the next one */ } finally { busy = false; }
  }
  const open = here => call('open', { name: myName(), relay: o.relay(), here: !!here });
  const start = () => { if (!o.relay() || timer) return; open(true); timer = setInterval(() => { poll(); ownStep(); }, 1500); };
  const myName = () => String(opts.name || '').trim();
  /** The others have to know who asks: without a name nothing goes out. */
  function named() {
    const i = body.querySelector('#frName');
    if (i) keepName(i);
    if (myName()) return true;
    const no = 'Type your name first, so the others know who you are.';
    if (tab === 'friends') err(no); else toast(no, 'bad');
    i?.focus();
    return false;
  }
  function keepName(i) {
    const n = i.value.trim();
    if (n === myName()) return;
    opts.name = n; o.save();
    if (n) open();
  }

  // ------------------------------------------------------------------ pieces
  const btn = (act, label, more = '', cls = 'sm') => `<button type="button" class="btn ${cls}" data-act="${act}" ${more}>${label}</button>`;
  const id = p => `data-id="${esc(p.id || '')}" data-code="${esc(p.code || '')}" data-name="${esc(p.name || '')}"`;
  /** (plain = in the room: the gold button there is the next step's) */
  const row = (cls, dot, who, what, acts, under = '') => `<div class="ol-row fr-row ${cls}"><span class="fr-dot ${dot}" aria-hidden="true"></span><div class="ol-main"><div class="ol-who">${who}</div><div class="dim small">${what}</div></div><div class="ol-acts">${acts}</div>${under}</div>`;

  /** The state of the line to the relay, when it isn't simply there. */
  function lineNote() {
    const s = F ? F.status : 'connecting';
    const t = { old: 'The friends list is not switched on at the online rooms yet. Playing with a link or a room code works as always.',
      full: 'Too many people are connected right now. It is tried again by itself.', error: "The friends list can't be reached right now. It is tried again by itself." }[s];
    if (s === 'elsewhere') return `<div class="notice warn">${icon('warn')}<div>Your friends list is open in another Proliferate, on this PC or another one.</div>${btn('here', 'Use it here')}</div>`;
    if (t) return `<div class="notice warn">${icon('warn')}<div>${t}</div></div>`;
    return s === 'ready' ? '' : `<div class="row dim small fr-line"><span class="spinner"></span> Connecting…</div>`;
  }
  const note = () => F && F.note ? `<div class="notice">${icon('info')}<div>${esc(F.note)}</div>${btn('seen', 'OK')}</div>` : '';

  const invited = p => p.invited === 'sent' || p.invited === 'coming';
  function friendRow(p, plain, room) {
    const on = p.state !== 'offline', what = { online: 'Online', game: 'In a game', offline: 'Not online' }[p.state];
    const said = { sent: plain === true ? 'Waiting for an answer' : 'Invited, waiting for an answer', coming: 'Said yes and is coming', no: 'Said no this time', slow: 'Too many invites at once: wait a minute', room: 'The invite did not work: try again' }[p.invited] || '';
    const go = !on ? '' : inviting.has(p.id) ? '<span class="dim small"><span class="spinner"></span> Inviting…</span>'
      : invited(p) ? `<span class="chip ol-good">${p.invited === 'sent' ? 'Invited' : 'Coming'}</span>${plain === true && p.invited === 'sent' ? btn('uninvite', 'Take it back', id(p), 'sm ghost') : ''}`
      : btn('invite', `${icon('swords', 'sm')} Invite`, `${id(p)} ${plain === true && !room.free ? 'disabled title="Every seat is taken or kept"' : ''}`, p.state === 'online' && plain !== true ? 'sm primary' : 'sm');
    return row('', p.state, esc(p.name), said || what, (o.seated() ? '' : go) + (plain === true ? '' : btn('more', glyph('more', 'sm'), `${id(p)} aria-expanded="${more.has(p.id)}" aria-label="More for ${esc(p.name)}" title="Remove or block"`, 'sm ghost fr-more')),
      plain !== true && more.has(p.id) ? `<div class="fr-under">${btn('remove', 'Remove from my list', id(p))}${btn('block', 'Block', id(p))}<span class="dim small">Friend code ${showCode(p.code)}</span></div>` : '');
  }
  const askRow = p => row('fr-hot', 'new', esc(p.name), 'wants to be your friend', btn('accept', `${icon('check', 'sm')} Accept`, id(p), 'sm primary') + btn('refuse', 'No thanks', id(p)) + btn('block', 'Block', id(p), 'sm ghost'));
  const inviteRow = p => row('fr-hot', 'new', `${esc(p.name)} invites you`, `${p.bracket ? tableWord(p) : fmt(p.format)} · ${seats(p.free)}`, btn('join', `${icon('play', 'sm')} Join`, id(p), 'sm primary') + btn('no', 'No thanks', id(p)));
  const wantRow = p => row('fr-wait', '', p.name ? esc(p.name) : showCode(p.code), `${p.name ? showCode(p.code) + ' · ' : ''}Request sent. They see it when they are online.`, btn('forget', 'Take it back', id(p)));

  const who = () => `<label class="field">Your name<input type="text" id="frName" maxlength="24" value="${esc(opts.name || '')}" placeholder="The name others see" autocomplete="nickname" spellcheck="false"></label>
      <label class="field"><span class="fr-dl">Your deck <span id="frLooks" class="small dim"></span></span><select id="frDeck">${o.deckOptions(opts.deck || '')}</select></label>${o.deckNote()}`;
  const mineIs = () => o.hosting() ? `<div class="notice">${icon('users')}<div>Your table is open.${F && F.knocks.length ? ` <b>${F.knocks.length === 1 ? `${esc(F.knocks[0].name)} asks` : `${F.knocks.length} people ask`} to join.</b>` : ''}</div>${btn('room', 'Go to my table', '', 'sm primary')}</div>` : o.seated() ? `<div class="notice">${icon('users')}<div>You have a seat at a table.</div>${btn('room', 'Go to the table', '', 'sm primary')}</div>` : '';
  // ------------------------------------------------------------------ Friends
  function hotHtml() { return F ? F.invites.map(inviteRow).join('') + F.asks.map(askRow).join('') : ''; }
  function friendsHtml() {
    if (!F) return lineNote();
    const on = F.friends.filter(p => p.state !== 'offline').length, hot = hotHtml();
    return `<div class="panel-title"><h2 id="h-fr">Friends list</h2>${F.friends.length ? `<span class="dim small">${on ? `${on} online` : 'Nobody online right now'}</span>` : ''}</div>${lineNote()}${note()}
      ${hot ? `<div class="ol-list fr-news">${hot}</div>` : ''}
      ${F.friends.length ? `<div class="ol-list fr-list">${F.friends.map(p => friendRow(p)).join('')}</div>` : '<p class="small dim">Nobody yet. Friends in this list are invited with one click.</p>'}
      ${F.wants.length ? `<h3 class="fr-h">Waiting for an answer</h3><div class="ol-list fr-list">${F.wants.map(wantRow).join('')}</div>` : ''}
      ${F.blocked.length ? `<details class="fr-blocked" ${more.has('blocked') ? 'open' : ''}><summary class="small">Blocked people (${F.blocked.length})</summary><div class="ol-list fr-list">${F.blocked.map(p => row('', '', esc(p.name), showCode(p.code), btn('unblock', 'Unblock', id(p)))).join('')}</div></details>` : ''}`;
  }
  /** More options > Friends list. */
  function peopleTab() {
    tab = 'people'; html = '';
    body.innerHTML = o.relay() ? `<div class="ol-grid fr-grid"><section class="panel" aria-labelledby="h-fr"><div id="frMain"></div>${tellChoice('Tell me when a friend invites me')}</section>
      <section class="panel" id="frAddBox" aria-labelledby="h-fra"><div class="panel-title"><h2 id="h-fra">Add a friend</h2></div>
        <div class="fr-codes"><form id="frAdd"><label class="field">Your friend's code<span class="row"><input type="text" id="frAddCode" placeholder="K7QP-4MXA-W2TB" maxlength="40" spellcheck="false" autocomplete="off" autocapitalize="characters"><button type="submit" class="btn">${icon('plus', 'sm')} Add</button></span></label></form>
          <div><div class="ol-code-label">Your friend code</div><div class="row fr-mycode"><code id="frCode">${F && F.code ? showCode(F.code) : '····-····-····'}</code>${btn('copy', 'Copy', 'aria-label="Copy your friend code"')}</div></div></div>
        <p class="small dim">Send your code, or type theirs.</p></section></div>` : offline();
    look(false);
    wire(); paint();
  }

  // ------------------------------------------------------------------ the first page: make a link, host, join, and a box for a link
  const findPeople = () => [2, 3, 4].includes(+opts.findPeople) ? +opts.findPeople : opts.format === 'constructed' ? 2 : 4;
  const format = () => opts.format === 'constructed' ? 'constructed' : 'commander';
  const seg = (attr, list, now, label) => `<div class="seg fr-seg" role="group" aria-label="${label}">${list.map(([v, t]) => `<button type="button" ${attr}="${v}" aria-pressed="${v === now}">${t}</button>`).join('')}</div>`;
  let picking = false;                  // "Change" at Host a game is open
  let chosen = null;                    // the bracket picked by hand; null = the one of my deck (again with every other deck)
  let warn = '';                        // this table is below my deck: a word about it before the question goes out
  let writing = '', swapping = false;   // whose ready sentences are open; "Pick another deck" is open

  // ---- how strong my deck is: an estimate by rules (BracketAnalyzer), the same number as on the tiles; the reasons come one deck at a time
  const strengths = new Map();
  const deck = () => opts.deck || '';
  const known = v => { const d = o.decks(); return d.mine.find(x => x.v === v) || d.pre.find(x => x.v === v); };
  /** {bracket, reasons}; bracket 0 = not known (yet), or none. */
  function strength(v = deck()) {
    if (!strengths.has(v) && /^(file|precon):/.test(v)) {
      strengths.set(v, null);
      post('/api/bracket', v[0] === 'f' ? { file: v.slice(5) } : { precon: v.slice(7) }).then(b => {
        if (b?.bracket) { strengths.set(v, { bracket: b.applies === false ? 0 : +b.bracket, reasons: b.reasons || [] }); if (alive) paint(); }
        else if (b?.loading) setTimeout(() => strengths.delete(v), 4000);
      }, () => {});
    }
    return strengths.get(v) || { bracket: known(v)?.bracket || 0, reasons: [] };
  }
  const hostBracket = () => format() === 'constructed' ? 0 : chosen ?? strength().bracket;
  const me = () => ({ format: format(), bracket: strength().bracket, v: o.protocol() });

  function cardsHtml() {
    if (mineIs()) return `<section class="panel fr-here">${mineIs()}</section>`;
    const s = F && F.seek, f = format(), b = hostBracket(), mine = strength().bracket;
    return `<section class="panel fr-card" aria-labelledby="h-frp"><h2 id="h-frp">Play with friends</h2><p>Send one link, and they're in.</p>
        <div class="row">${btn('openMine', 'Make a link', '', 'primary fr-big')}</div>
        ${matesHtml()}</section>
      <section class="panel fr-card fr-host" aria-labelledby="h-frh"><h2 id="h-frh">Host a game</h2>
        ${f === 'commander' ? `<p>What bracket do you want to play?</p>${bracketSeg(b, 'data-fbr')}<p class="fr-says" role="status">${bracketSays(b)}${b && mine > b ? `<span class="fr-over">Your own deck looks like a ${mine}.</span>` : ''}</p>` : '<p>Constructed, 60-card decks.</p>'}
        <div class="fr-size"><span>Players</span>${seg('data-fpeople', [2, 3, 4].map(n => [n, n]), findPeople(), 'How many players')}</div>
        <div class="row">${btn('hostIt', 'Host a game', '', 'primary fr-big')}</div>
        ${s ? `<label class="ol-check fr-post"><input type="checkbox" data-findpost ${opts.findPost === false ? '' : 'checked'}><span>Also post it on Discord, with my name</span></label>` : ''}
        <label class="ol-check fr-post"><input type="checkbox" data-aifill ${opts.aiFill ? 'checked' : ''}><span>Start with the AI if nobody comes</span></label>
        <div class="fr-want small dim">${fmt(f)} <button type="button" class="ol-way-link" data-act="findPick" aria-expanded="${picking}">${picking ? 'Done' : 'Change'}</button></div>
        ${picking ? `<div class="fr-pick">${seg('data-ffmt', [['commander', 'Commander'], ['constructed', 'Constructed']], f, 'Format')}${btn('custom', 'More choices')}</div>` : ''}</section>
      <section class="panel fr-card fr-join" aria-labelledby="h-frj">${joinHtml()}${warn && tableOf(warn) ? '' : tellHtml()}</section>`;
  }
  /** The friends on the first card: who is there first (the server sorts them), one click to invite. */
  function matesHtml() {
    if (!F || F.status === 'old' || F.status === 'off') return '';
    const word = { online: 'Online', game: 'In a game', offline: 'Not online' };
    return `<div class="fr-mates">${F.friends.slice(0, 4).map(p => `<div class="fr-mate"><span class="fr-dot ${p.state}" aria-hidden="true"></span><span class="fr-mn" title="${esc(p.name)}">${esc(p.name)}</span><span class="small dim">${word[p.state]}</span>${p.state !== 'online' ? ''
      : inviting.has(p.id) ? '<span class="spinner"></span>' : invited(p) ? '<span class="small ol-good">Invited</span>' : btn('invite', 'Invite', `${id(p)} aria-label="Invite ${esc(p.name)}"`)}</div>`).join('') || `<p class="small dim">Add a friend, and you see here when they're online.</p>`}
      <div class="fr-mlinks"><button type="button" class="ol-way-link" data-act="addGo">Add a friend</button>${F.friends.length ? `<button type="button" class="ol-way-link" data-tab="people">All friends${F.friends.length > 4 ? ` (${F.friends.length})` : ''}</button>` : ''}</div></div>`;
  }
  /** Join a game: who hosts right now; or the word before I ask at a table that is below my deck. */
  function joinHtml() {
    const l = sortTables(F?.tables, me()), head = '<h2 id="h-frj">Join a game</h2>', w = warn && tableOf(warn);
    if (w) return head + warnHtml(w);
    if (F && !['ready', 'connecting', 'off'].includes(F.status)) return head + "<p>The open tables can't be shown right now.</p>";
    if (!F?.looked && !l.length) return head + '<p><span class="spinner"></span> Looking who is hosting…</p>';
    const now = F.games > 0 ? `<p class="small dim fr-now">${F.games === 1 ? 'One game is' : F.games + ' games are'} being played right now.</p>` : '';
    if (!l.length) return `${head}<p>Nobody's hosting right now. Host one, and people see it here${F.seek && opts.findPost !== false ? ' and on Discord' : ''}.</p>${now}`;
    return `${head}<div class="fr-open">${l.slice(0, 4).map(openRow).join('')}</div>${l.length > 4 ? `<p class="fr-all"><button type="button" class="ol-way-link" data-tab="find">All open tables (${l.length})</button></p>` : ''}${now}`;
  }
  let onDiscord = false;                // the link to Discord was pressed: whoever isn't there yet needs the way in
  /** "Tell me when a game opens": off until somebody wants it (common/opentable.js); the same on Discord is a tag there. */
  function tellHtml() {
    if (document.documentElement.classList.contains('lite')) return '';
    const on = wanted();
    return `<div class="fr-tell"><label class="switch"><b>Tell me when a game opens</b><input type="checkbox" role="switch" data-tellopen ${on ? 'checked' : ''}><span class="track"></span></label>
      <p class="small dim"><span role="status">${tellSays()}</span>${on ? ` <a href="${TAG_URL}" target="_blank" rel="noopener" data-discord data-tag>Also when Proliferate is closed</a>${onDiscord ? `. New on our Discord? <a href="${DISCORD_URL}" target="_blank" rel="noopener" data-discord>Join it first</a>` : ''}` : ''}</p></div>`;
  }
  const INV = 'i:', invOf = id => String(id).startsWith(INV) && F?.invites.find(i => INV + i.id === id);   // (an invite to a table below my deck: the same word before I go there)
  const tableOf = id => invOf(id) || (F?.tables || []).find(t => t.id === id) || (F?.link?.table === id && F.link.open ? { ...F.link, id } : null);
  /** Who is played there so far; an app before this one doesn't say it. */
  const playing = t => { const l = Array.isArray(t.commander) ? t.commander : [], s = l.slice(0, 2).join(' · ') + (l.length > 2 ? ` and ${l.length - 2} more` : ''); return l.length ? `<div class="small dim fr-cmd" title="${esc(l.join(' · '))}">Playing: ${esc(s)}</div>` : ''; };
  function openRow(t) {
    const no = other(t, me()), fits = !no && t.format === format() && !above(strength().bracket, t);
    return `<div class="fr-t"><div class="ol-main"><div class="ol-who">${esc(t.name)}${t.friend ? ' <span class="chip ol-good">Friend</span>' : ''}</div><div class="fr-tw">${tableWord(t)}</div><div class="small dim">${no ? 'Has another version of Proliferate' : `${t.people} players, ${seats(t.free)}`}</div>${playing(t)}</div>
      ${btn('knock', 'Ask to join', `data-id="${esc(t.id)}" aria-label="Ask to join ${esc(t.name)}" ${no || o.hosting() || o.seated() || F.status !== 'ready' ? 'disabled' : ''}`, fits ? 'sm primary' : 'sm')}</div>`;
  }
  /** Decks of mine that fit there, as buttons; without one a ready-made deck. */
  function fitHtml(t, act) {
    const d = o.decks(), own = fitting(d.mine.filter(x => x.v !== deck()), limit(t)), l = own.length ? own : fitting(d.pre, limit(t), 1);
    return l.map(x => btn(act, `<b>${esc(x.title)}</b><span>${own.length ? '' : 'Ready-made, '}Bracket ${x.bracket}</span>`, `data-deck="${esc(x.v)}"`, 'fr-fit')).join('');
  }
  function warnHtml(t) {
    const l = fitHtml(t, 'askWith'), S = strength();
    return `<p class="fr-warn">${icon('warn', 'sm')}<span role="status">${aboveWords(S.bracket, t)}</span></p>${S.reasons.length ? `<p class="small dim">${esc(S.reasons.slice(0, 2).join(' · '))}</p>` : ''}
      ${l ? `<p class="fr-take">Take one that fits:</p><div class="fr-fits">${l}</div>` : ''}<div class="row">${btn('askAnyway', invOf(t.id && INV + t.id) ? 'Join anyway' : 'Ask anyway', '', '')}${btn('askNot', 'Back', '', 'ghost')}</div>`;
  }

  // ---- my question at a table, while the host decides
  function askingHtml() {
    const k = F.knock, name = esc(k.name || 'the host'), S = k.said, text = S && says(S.n, S.t, S.d), about = S?.n === 1, open = about && !k.answer && !k.changed, mine = known(deck()), b = k.deck?.bracket;
    const said = !text ? '' : `<div class="ol-row fr-hot fr-said" role="status"><div class="ol-main"><div class="small dim">${name} says</div><div class="ol-who">${esc(text)}</div>${k.answer ? `<div class="small dim">You: ${esc(answers(k.answer))}</div>` : about && k.changed ? `<div class="small dim">${name} sees your new deck now.</div>` : ''}</div>
      ${open ? `<div class="ol-acts">${btn('other', 'Pick another deck', `aria-expanded="${swapping}"`, swapping ? 'sm' : 'sm primary')}${btn('keep', 'Keep this one')}${btn('unknock', 'Leave')}</div>` : ''}</div>`;
    const swap = open && swapping ? `<div class="fr-swap"><div class="fr-fits">${fitHtml(k, 'swap')}</div><label class="field small">All decks<select id="frSwap">${o.deckOptions(deck())}</select></label></div>` : '';
    return `<section class="panel fr-search"><h2><span class="spinner"></span> <span>Asking ${name}</span></h2>
      <p>${[k.format && tableWord(k), k.people && `${k.people} players`, k.free && seats(k.free)].filter(Boolean).join(' · ')}</p>${said}${swap}
      <p class="fr-with">You're in as soon as they say yes.${mine ? `<br>Your deck: <b>${esc(mine.title)}</b>${b ? `, looks like Bracket ${b}` : ''}` : ''}</p>
      ${open ? '' : `<div class="row">${btn('unknock', 'Stop asking', '', '')}</div>`}${tellChoice('Tell me when they answer')}</section>`;
  }

  // ---- my own table, while nobody sits there yet
  let own = null;   // {room: null while it opens, post: it may be written on Discord}
  const WAITS = 'online.waiting', FILLED = 'online.aiStarted', FILL = 3 * 60_000;   // ("Start with the AI if nobody comes": so long after the table opened, once for each table)
  const filled = on => { try { if (on == null) return !!sessionStorage.getItem(FILLED); if (on) sessionStorage.setItem(FILLED, '1'); else sessionStorage.removeItem(FILLED); } catch { /* private mode */ } return false; };
  /** Nobody asks, is on the way, or is being invited. */
  const nobody = r => !(F?.knocks.length || r.door?.length || r.kept?.length || F?.friends.some(p => p.invited === 'sent' || p.invited === 'coming'));
  const keepOwn = () => { try { if (own) sessionStorage.setItem(WAITS, own.post ? 'post' : '1'); else sessionStorage.removeItem(WAITS); } catch { /* private mode */ } };
  async function hostIt() {
    err('');
    if (!named() || !decked()) return;
    const told = !!body.querySelector('[data-findpost]')?.checked;   // (only where the line about it stands, and is ticked)
    if (F?.link) call('peek', { table: '' });
    if (F?.knock) await call('unknock', {}, true);
    picking = false; warn = '';
    const mine = own = { room: null, post: told }; filled(false); keepOwn(); paint();
    let room = null;
    try { room = await o.openTable({ quiet: true, open: true, bracket: hostBracket(), people: findPeople(), format: format(), deck: deck(), ...(told ? { seek: { on: true, minutes: 10, talk: false } } : {}) }); }
    catch (e) { if (own === mine) { own = null; keepOwn(); paint(); err(e.message); } return; }
    if (own !== mine) { await o.closeTable(); return; }   // (Cancel, while it opened)
    own.room = room; paint();
  }
  let stepping = false;
  /** Who came, who left, is it still there? */
  async function ownStep() {
    const s = own;
    if (!s || !s.room && !s.back || stepping || document.hidden) return;
    stepping = true;
    try {
      const r = await o.room();
      if (own !== s || !r || !alive) return;
      const there = r.hosting && (r.started || r.seats.some(x => x.kind === 'friend'));
      if (!r.hosting || there) { own = null; keepOwn(); if (there && tab === 'friends') o.show('host'); else paint(); return; }
      s.room = r; s.on = !gameMounted() && (await gameState()).kind === 'running';
      s.due ??= opts.aiFill && !filled() ? Date.now() + FILL : 0;
      if (s.due && s.on) { s.due = 0; filled(true); }   // (they play already)
      if (own === s) paint();
      if (own === s && s.due && Date.now() >= s.due && nobody(r) && !document.querySelector('dialog[open]')) { s.due = 0; filled(true); await ownPlay().catch(e => { err(e.message); paint(); }); }
    } finally { stepping = false; }
  }
  /** A game against the AI with this table's deck, players and bracket, while the table stays open (common/waitgame.js says in it who asks). */
  async function ownPlay() {
    if ((await gameState()).kind === 'running') { await mountGame(lastWs()); return; }
    const v = own?.room, bracket = v?.bracket || strength().bracket || 0;
    if (!v) return;
    await startGame({ format: v.format, you: { name: 'You', deck: o.specOf(deck()) }, opponents: rivalNames().slice(0, v.seats.length - 1).map(name => ({ name, deck: { random: true, ...(v.format === 'commander' && bracket ? { bracket } : {}) } })),
      strongAi: !!opts.strongAi, ...(v.houseRules ? { houseRules: true } : {}) });
  }
  function ownHtml() {
    const v = own.room;
    if (!v) return `<section class="panel fr-search"><h2><span class="spinner"></span> <span role="status">Opening your table</span></h2><div class="row">${btn('ownStop', 'Cancel', '', '')}</div></section>`;
    const people = v.seats.length, kept = v.kept || [], taken = people - v.free - kept.length, door = doorHtml(v), k = F && F.seek, line = (F && F.tableSays) || '';
    const left = k && k.on ? Math.max(1, Math.round((k.left || 0) / 60000)) : 0;
    // who hears of it, in one line: whoever switched it on in the app, and has the tag on Discord
    const seen = v.free > 0 && (!line || line === 'listed'), both = !!(k && own.post && k.on);
    const told = !seen && !both ? '' : `${both ? `People who want to know are told here and on Discord${k.up ? ` (${left > 1 ? `${left} minutes` : 'a minute'} more)` : ''}. <button type="button" class="ol-way-link" data-act="seekStop">Keep it off Discord</button>` : 'People who want to know are told here in Proliferate.'}`;
    const posted = !k || !own.post || k.on ? '' : k.why && k.why !== 'stopped' ? ` ${seekWhy[k.why] || ''}${k.wait > 0 || k.why === 'off' ? '' : ' <button type="button" class="ol-way-link" data-act="findPost">Post it again</button>'}` : '';
    return `<section class="panel fr-search"><h2><span role="status">Your table is open</span></h2>
      <p>${line && line !== 'listed' ? esc(line) : `${tableWord(v)}. ${v.free || !kept.length ? 'Everybody who looks for a game sees it and can ask you.' : 'Every free seat is kept for who you invited: nobody else can ask.'}`}</p>
      ${door ? `<div class="ol-list fr-news">${door}</div>` : ''}
      <div class="fr-seats" role="img" aria-label="${taken} of ${people} seats taken${kept.length ? `, ${kept.length} kept` : ''}">${Array.from({ length: people }, (_, i) => `<span class="fr-seat ${i < taken ? 'on' : i < taken + kept.length ? 'kept' : ''}">${icon('users', 'sm')}</span>`).join('')}<b>${taken} of ${people} seats taken${kept.length ? `, ${kept.length === 1 ? 'one' : kept.length} kept for ${kept.map(esc).join(' and ')}` : ''}</b></div>
      ${F ? `<div class="fr-own-inv">${invitesHtml(v)}</div>` : ''}
      <div class="row">${btn('ownPlay', own.on ? 'Back to your game' : 'Play the AI while you wait', '', door ? '' : 'primary')}${btn('ownStop', 'Close the table', '', '')}</div>
      <p class="small dim fr-posted">${own.due ? `If nobody comes, the AI starts ${own.due - Date.now() > 90_000 ? `in ${Math.round((own.due - Date.now()) / 60_000)} minutes` : 'in about a minute'}; you still see who asks. <button type="button" class="ol-way-link" data-act="aiNot">Just wait</button>` : 'It stays open while you play the AI: you see who asks, and decide.'}</p>${told || posted ? `<p class="small dim fr-posted">${told}${posted}</p>` : ''}
      <p class="small fr-posted"><button type="button" class="ol-way-link" data-act="ownRoom">Change seats, decks or rules</button></p>${tellChoice('Tell me when somebody asks')}</section>`;
  }
  const MORE = () => [['people', 'Friends list', 'Add a friend, invite with one click, blocked people'], ['find', 'All open tables', 'Everybody who hosts right now'],
    ['host', 'Set up a table', 'Seats, AI decks, house rules, strict decks, Wi-Fi'], ['join', 'Codes and Wi-Fi', 'Type a room code or address, or join on your Wi-Fi']];
  function friendsTab() {
    look(true);
    tab = 'friends'; html = '';
    body.innerHTML = `${o.relay() ? `<div id="frMain"></div><div class="fr-you" role="group" aria-label="You">${who()}</div><div id="frErr" role="status"></div><div class="fr-stage" id="frStage"></div>
      <section class="panel fr-paste" aria-label="A link somebody sent you"><form id="frUse"><label for="frLink">Got a link?</label><input type="text" id="frLink" placeholder="Paste it here" spellcheck="false" autocomplete="off" autocapitalize="characters" autocorrect="off"><button type="submit" class="btn" data-act="useLink">Join</button></form><div id="frLinkErr" role="status"></div></section>` : offline()}
      <details class="fr-fold" id="frMore" ${more.has('page') ? 'open' : ''}><summary>More options</summary><div class="fr-more-l">${MORE().filter(x => o.relay() || x[0] === 'host' || x[0] === 'join').map(([to, name, what]) => `<button type="button" class="btn" data-tab="${to}"><b>${name}</b><span>${what}</span></button>`).join('')}</div>
        <ul class="fr-how small dim"><li>Your friends open the link in a web browser or in Proliferate. Everybody picks a deck and presses "I'm ready", then you start.</li><li>The game runs on your ${o.device}. ${o.goesOn?.() ? "When a friend plays in the Proliferate app too, the game can go on there without you. If everybody else plays in a browser, keep Proliferate open until everybody is done." : 'Keep Proliferate open until everybody is done.'}</li></ul></details>`;
    const d = body.querySelector('#frMore'); d.ontoggle = () => { if (d.open) more.add('page'); else more.delete('page'); };
    wire(); paint();
  }
  /** Who asks at my table: name, commander, bracket; let in, write a ready sentence, say no. */
  function doorHtml(v) {
    const l = [...((F && F.knocks) || []), ...(v.door || []).filter(p => !p.seat)], max = v.format === 'constructed' ? 0 : v.bracket || 0;   // (who wants an old seat back: in that seat's row)
    return l.map(p => {
      const d = p.deck || {}, b = d.bracket || 0, over = max && b > max, S = p.said, text = S && says(S.n, S.t, S.d), may = p.words && (p.sent || 0) < 3;
      const what = v.free < 1 ? `asks to join, but ${v.kept?.length ? `the free seat is kept for ${esc(v.kept[0])}` : 'every seat is taken'}` : p.changed ? 'has another deck now:' : `asks to join${p.web ? ' from a web browser' : ''}${d.commander?.length ? ' with' : ''}`;
      const chip = v.format === 'constructed' ? '' : b ? `<span class="chip ${over ? 'ol-warn' : ''}" title="An estimate by the cards in the deck">${over ? icon('warn', 'sm') + ' ' : ''}Looks like Bracket ${b}${over ? ', above your table' : ''}</span>` : max ? '<span class="chip" title="It shows at the table, as soon as they have picked a deck">Bracket unknown</span>' : '';
      const talk = text ? `<div class="fr-talk">You: ${esc(text)}${p.answer ? `<br><b>${esc(p.name)}: ${esc(answers(p.answer))}</b>` : ''}</div>` : '';
      return row('fr-hot fr-ask', 'new', esc(p.name), `${what}${d.commander?.length ? ` <b>${d.commander.map(esc).join(' and ')}</b>` : ''}${talk}`,
        (chip ? `<span class="fr-bl">${chip}</span>` : '') + btn('letIn', `${icon('check', 'sm')} Let in`, `${id(p)} ${v.free < 1 ? 'disabled title="Every seat is taken"' : ''}`, over ? 'sm' : 'sm primary') + (may ? btn('write', 'Message', `${id(p)} aria-expanded="${writing === p.id}"`) : '') + btn('letNo', 'No', id(p)) + (p.code ? btn('block', 'Block', id(p), 'sm ghost') : ''),
        may && writing === p.id ? `<div class="fr-under fr-write">${sayings(max, b).map(n => btn('say', esc(says(n, max, b)), `data-id="${esc(p.id)}" data-n="${n}"`)).join('')}</div>` : '');
    }).join('');
  }
  /** My table: friends to invite with one click. Whoever is invited comes in without asking, and at an open table their seat is kept (OnlineHost.kept). */
  function invitesHtml(v) {
    if (!F || F.status === 'old' || F.status === 'off' || v.started) return '';
    const here = new Set(v.seats.map(s => s.friend).filter(Boolean)), on = F.friends.filter(p => p.state !== 'offline' && !here.has(p.code));
    if (!v.free && !on.some(invited)) return '';
    const show = [...on.filter(invited), ...on.filter(p => !invited(p))].slice(0, 3), said = { online: 'Online', game: 'In a game' }, news = { no: 'Said no this time', slow: 'Wait a minute', room: 'Try again' };
    if (!F.friends.length) return `<div class="fr-inv-h"><h3 class="fr-h">Invite a friend</h3><button type="button" class="ol-way-link" data-act="addGo">Add a friend</button></div><p class="small dim">Friends on your list are invited here with one click.</p>`;
    return `<div class="fr-inv-h"><h3 class="fr-h">Invite a friend</h3><button type="button" class="ol-way-link" data-tab="people">All friends${F.friends.length > 3 ? ` (${F.friends.length})` : ''}</button></div>`
      + (on.filter(p => show.includes(p)).map(p => `<div class="fr-mate"><span class="fr-dot ${p.state}" aria-hidden="true"></span><span class="fr-mn" title="${esc(p.name)}">${esc(p.name)}</span>${inviting.has(p.id) ? '<span class="spinner"></span>'
        : invited(p) ? `<span class="small ol-good">${p.invited === 'sent' ? 'Invited' : 'Is coming'}</span>${p.invited === 'sent' ? btn('uninvite', 'Take it back', id(p), 'sm ghost') : ''}`
        : `<span class="small dim">${news[p.invited] || said[p.state]}</span>${btn('invite', 'Invite', `${id(p)} aria-label="Invite ${esc(p.name)}" ${v.free ? '' : 'disabled title="Every seat is taken or kept"'}`)}`}</div>`).join('') || `<p class="small dim">${F.friends.some(p => here.has(p.code)) ? 'Nobody else from your list is online right now.' : 'None of your friends is online right now.'}</p>`);
  }
  /** What stands above the two cards: only when there is something. */
  function topHtml() {
    const hot = hotHtml(), last = F && !own && !asking() && !o.hosting() && !o.seated() && o.lastPlayed(), bad = F && ['full', 'error', 'elsewhere', 'old'].includes(F.status) ? lineNote() : '';
    return seatHtml() + (F ? `${bad}${note()}${hot ? `<div class="ol-list fr-news">${hot}</div>` : ''}${linkHtml()}${knockHtml()}${last ? addLine([last]) : ''}` : '');
  }
  /** 0.3.8: the app was closed in the middle of a friend's game: the seat is still there, and the way back was only under More options. */
  function seatHtml() {
    const s = o.hosting() || o.seated() || own || asking() ? [] : o.seats();
    return !s.length ? '' : `<div class="notice fr-knock fr-goback">${icon('info')}<div>${s[0].ran ? `A game ran here in room <b>${esc(s[0].code)}</b>. If it went on in a friend's Proliferate, your seat is kept there.` : s[0].out ? `You're out of the game in room <b>${esc(s[0].code)}</b>. Play somewhere else, or go back and watch.` : `You have a seat in room <b>${esc(s[0].code)}</b>.`}</div>${s.slice(0, 2).map((x, i) => btn('goBack', `Go back as ${esc(x.name)}`, `data-id="${i}"`, 'sm primary')).join('')}${btn('forgetSeat', 'Forget it', '', 'sm ghost')}</div>`;
  }

  // ------------------------------------------------------------------ what became of my question; a link from Discord; the list of all tables
  const asking = () => !!F?.knock && ['waiting', 'in'].includes(F.knock.state) && !o.seated();
  function knockHtml() {
    const k = F && F.knock;
    return !k || o.seated() || asking() ? '' : `<div class="notice fr-knock">${icon('info')}<div>${esc(KNOCK_WORDS[k.state] || KNOCK_WORDS.gone)}</div>${btn('unknock', 'OK')}</div>`;
  }
  /** The table of a link from Discord ("Open in Proliferate", or the link pasted under Join). */
  function linkHtml() {
    const l = F.link;
    if (!l || o.seated() || F.knock || own || warn) return '';
    const box = (what, acts, i = 'info') => `<div class="notice fr-knock fr-link">${i ? icon(i) : '<span class="spinner"></span>'}<div>${what}</div>${acts}</div>`;
    if (!l.known) return F.status === 'ready' ? box('Looking at the table from your link…', '', '') : '';
    if (!l.open) return box(KNOCK_WORDS.over, btn('unpeek', 'OK'));
    if (l.away || !l.name) return box(KNOCK_WORDS.away, btn('peek', 'Look again', `data-id="${esc(l.table)}"`));
    const what = [tableWord(l), size(l.people), l.free ? `${l.free} of ${l.people} seats open` : 'every seat is taken right now', ...(l.talk ? ['they talk on Discord'] : [])].join(' · ');
    return box(`<b>${esc(l.name)} is hosting a game</b><br><span class="small">${what}</span>`, (o.hosting() ? '' : btn('knock', 'Ask to join', `data-id="${esc(l.table)}" ${l.free ? '' : 'disabled'}`, 'sm primary')) + btn('unpeek', 'Not now'), 'users');
  }
  function findHtml() {
    if (!F) return lineNote();
    const l = sortTables(F.tables, me());
    return `<div class="panel-title"><h2 id="h-ff">All open tables</h2><span class="dim small">${l.length ? `${l.length} looking for players` : ''}</span></div>${lineNote()}
      ${l.length ? `<div class="fr-open">${l.map(openRow).join('')}</div><p class="small dim fr-all">The host is asked first. ${o.typing?.() ? 'The chat has a filter, or only ready phrases' : 'At these tables you only talk with ready phrases'}, and you can block anybody at any time.</p>`
        : F.status === 'ready' ? `<p>${F.looked ? "Nobody's hosting right now. New tables show up here by themselves." : '<span class="spinner"></span> Looking who is hosting…'}</p>` : ''}`;
  }
  function findTab() {
    tab = 'find'; html = '';
    body.innerHTML = o.relay() ? `<div class="fr-you" role="group" aria-label="You">${who()}</div><div id="frErr" role="status"></div><section class="panel" aria-labelledby="h-ff"><div id="frMain"></div></section>` : offline();
    wire(); look(true); paint();
  }
  const offline = () => `<div class="notice">${icon('info')}<div>This needs the online rooms, and they are switched off. Friends on the same Wi-Fi can still play: <b>Set up a table</b> and <b>Codes and Wi-Fi</b>.</div></div>`;
  async function look(on) { if (!o.relay()) return true; if (on === looking) return true; looking = on; return call('look', { on }, true); }

  // ------------------------------------------------------------------ painting and clicks
  /** Draws what changed; somebody who uses the keyboard keeps the button. */
  function put(el, now) {
    if (!el || el._html === now) return false;
    const a = document.activeElement, d = a && el.contains(a) && a.dataset, k = d && ['tellopen', 'act', 'ffmt', 'fpeople', 'fbr'].find(x => d[x] !== undefined);
    el._html = now; el.innerHTML = now;
    if (k) el.querySelector(`[data-${k}="${CSS.escape(d[k])}"]${d.id ? `[data-id="${CSS.escape(d.id)}"]` : ''}`)?.focus();
    return true;
  }
  function paint() {
    const el = tab && body.querySelector('#frMain'), looks = body.querySelector('#frLooks');
    if (!el) return;
    if (looks) { const s = format() === 'constructed' ? { bracket: 0 } : strength(); looks.textContent = s.bracket ? `looks like Bracket ${s.bracket}, ${bracketPlain(s.bracket)}` : ''; looks.title = s.bracket ? s.reasons.join(' · ') : ''; }
    if (tab === 'friends') {
      const on = !!own || asking();
      if (!asking()) swapping = false;
      if (warn && !(tableOf(warn) && above(strength().bracket, tableOf(warn)))) warn = '';
      put(el, topHtml());
      if (!body.querySelector('#frSwap:focus') && put(body.querySelector('#frStage'), own ? ownHtml() : asking() ? askingHtml() : cardsHtml())) wantClicks();   // (an open menu stays)
      body.querySelector('.fr-you').hidden = body.querySelector('.fr-paste').hidden = body.querySelector('#frMore').hidden = on;
      if (!on && mineIs()) body.querySelector('.fr-you').hidden = true;
      return;
    }
    if (put(el, tab === 'people' ? friendsHtml() : findHtml())) {
      const d = el.querySelector('.fr-blocked');
      if (d) d.ontoggle = () => { if (d.open) more.add('blocked'); else more.delete('blocked'); };
    }
    const c = body.querySelector('#frCode');
    if (c && F && F.code) c.textContent = showCode(F.code);
  }
  /** The small choices of Host a game; the menu of "Pick another deck". */
  function wantClicks() {
    for (const a of ['ffmt', 'fpeople', 'fbr']) body.querySelectorAll(`[data-${a}]`).forEach(b => b.onclick = () => {
      const v = b.dataset[a];
      if (a === 'fbr') chosen = +v; else if (a === 'fpeople') opts.findPeople = +v; else { opts.format = v; delete opts.findPeople; }
      o.save(); paint();
    });
    const tell = body.querySelector('[data-tellopen]'), tag = body.querySelector('[data-tag]');
    if (tell) tell.onchange = () => { const said = switchTell(tell.checked); paint(); said.then(() => { if (alive) paint(); }); };
    if (tag) tag.onclick = () => setTimeout(() => { onDiscord = true; if (alive) paint(); }, 300);   // (the link first)
    const all = body.querySelector('#frSwap');
    if (all) all.onchange = () => { all.blur(); swap(all.value); };
  }
  const err = (t, at = '#frErr') => { const e = body.querySelector(at); if (e) e.innerHTML = t ? `<div class="notice bad">${icon('warn')}<div>${esc(t)}</div></div>` : ''; else if (t) toast(t, 'bad'); };

  function wire() {
    const name = body.querySelector('#frName'), deck = body.querySelector('#frDeck'), add = body.querySelector('#frAdd');
    if (name) name.onchange = () => keepName(name);
    if (deck) deck.onchange = () => { opts.deck = deck.value; chosen = null; o.save(); err(''); paint(); };
    const use = body.querySelector('#frUse'), link = body.querySelector('#frLink');
    if (use) {
      use.onsubmit = async e => { e.preventDefault(); if (!link.value.trim()) { link.focus(); return; } if (!named()) return; err(''); err('', '#frLinkErr'); const no = await o.joinWith(link.value.trim()); if (no) { err(no, '#frLinkErr'); link.focus(); } };
      // a whole link or address pasted: there is nothing left to decide, so it goes on by itself (a name has to be there)
      link.onpaste = () => setTimeout(() => { if (/[/:][^\s]*\/[A-HJ-NP-Z2-9]{6}(?:[A-HJ-NP-Z2-9]{10})?(?![A-Z0-9])/i.test(link.value) && (name && keepName(name), myName())) use.requestSubmit(); }, 0);
      link.oninput = () => use.querySelector('.btn').classList.toggle('primary', !!link.value.trim());
    }
    if (add) add.onsubmit = async e => {
      e.preventDefault();
      const i = body.querySelector('#frAddCode'), v = i.value.trim();
      if (!v) { i.focus(); return; }
      if (!named()) return;
      if (await call('add', { code: v })) { i.value = ''; if (!F.friends.some(p => p.code === v.toUpperCase().replace(/[^A-Z0-9]/g, ''))) toast('Request sent. They see it the next time they are online.', 'good'); }
    };
  }

  /** Somebody who plays needs a deck. */
  function decked() {
    const d = body.querySelector('#frDeck');
    if (d && d.value !== deck()) { opts.deck = d.value; o.save(); }
    if (deck()) return true;
    err('Pick your deck first.'); d?.focus(); return false;
  }
  /** Opens a table for friends, or says what is missing. Returns the room, or null. */
  async function table(quiet) {
    err('');
    if (!named() || !decked()) return null;
    try { return await o.openTable({ quiet, open: false, people: Math.min(4, Math.max(2, +opts.people || 2)), format: format(), deck: deck() }); }
    catch (e) { err(e.message); return null; }
  }
  /** After a game with somebody new: one quiet line, so nobody has to swap codes. */
  function addLine(people) {
    if (!F || F.status !== 'ready') return '';
    return people.filter(p => p.code && p.code !== F.code && !F.friends.some(x => x.code === p.code) && !F.blocked.some(x => x.code === p.code)).slice(0, 3).map(p => `<div class="row fr-add">${F.wants.some(x => x.code === p.code)
      ? `<span class="small dim">${esc(p.name)} is asked to be your friend.</span>` : btn('addFriend', `${icon('plus', 'sm')} Add ${esc(p.name)} as a friend`, `data-code="${esc(p.code)}" data-name="${esc(p.name)}"`)}</div>`).join('');
  }
  /** One click: the table is opened if there is none, and the invite goes out as soon as the room is online. */
  async function invite(who, name) {
    if (inviting.has(who)) return;
    if (!o.hosting()) { if (!(await table(true))) return; inviting.add(who); o.show('host'); } else inviting.add(who);
    paint(); o.changed(F);
    try {
      for (let i = 0; i < 30 && alive; i++) {
        const v = await get('/api/online/lobby');
        if (!v.hosting) return;
        if (v.online && v.online.status === 'ready') break;
        if (!v.online || !v.online.enabled) { toast(`Your table is not online, so ${name} can't be invited. Close it and open it again with Online on.`, 'bad', 8000); return; }
        if (v.online.status === 'error' && i > 8) break;
        await new Promise(r => setTimeout(r, 500));
      }
      if (alive && await call('invite', { id: who })) toast(`${name} is invited`, 'good');
    } catch (e) { toast(e.message, 'bad'); }
    finally { inviting.delete(who); if (alive) { paint(); o.changed(F); } }
  }

  /** Ask to join. At a table below my deck there is a word before it. */
  async function ask(id, sure) {
    err('');
    if (!named() || !decked()) return;
    const t = tableOf(id);
    if (!sure && t && above(strength().bracket, t)) { warn = id; if (tab !== 'friends') o.show('friends'); else paint(); body.querySelector('.fr-join .btn')?.focus({ preventScroll: true }); return; }
    warn = '';
    const plain = !t || t.format === 'constructed';
    if (!plain) with_(o.settled(deck(), 'commander', limit(t)));   // (the host is told which deck comes: a ready-made one has to have a name now)
    if (await call('knock', { table: id, ...(plain ? {} : { deck: o.specOf(deck()) }) }) && tab === 'find') o.show('friends');
  }
  function with_(v) { if (v === deck()) return; opts.deck = v; chosen = null; o.save(); const d = body.querySelector('#frDeck'); if (d) d.value = v; }
  /** Another deck while the host still decides: they see it at once. */
  function swap(v) { with_(o.settled(v, 'commander', limit(F?.knock))); swapping = false; call('deck', { deck: o.specOf(deck()) }); }
  /** Every button of these tabs, the host's door and the people in a room (views/online.js puts data-act there too). */
  async function act(b) {
    const { act: what, id: who, code, name } = b.dataset;
    switch (what) {
      case 'more': if (more.has(who)) more.delete(who); else more.add(who); paint(); break;
      case 'here': open(true); break;
      case 'goBack': o.goBack(o.seats()[+who]); break;
      case 'forgetSeat': o.forgetSeats(); paint(); break;
      case 'copy': if (F && F.code) navigator.clipboard.writeText(showCode(F.code)).then(() => toast('Copied. Send it to your friend.', 'good'), () => toast('Select it and press Ctrl+C', 'bad')); break;
      case 'invite': await invite(who, name); break;
      case 'uninvite': b.disabled = true; await call('uninvite', { id: who }); break;
      case 'addGo': o.show('people'); body.querySelector('#frAddCode')?.focus(); break;
      case 'remove': if (await confirmDialog(`Remove ${name}?`, 'You are out of each other\'s list. You can add each other again at any time.', 'Remove', 'danger')) call('remove', { id: who }); break;
      case 'block': if (await confirmDialog(`Block ${name}?`, 'They can\'t send you requests or invites, don\'t see your open table and can\'t join your games. They are not told. Undo it under More options, Friends list.', 'Block', 'danger')) { if (await call('block', { ...(b.dataset.guest ? { guest: b.dataset.guest } : { id: who, code, name }) })) { toast(`${name} is blocked`); o.blocked?.(code); } } break;
      case 'addFriend': if (await call('add', { code, name })) toast(`${name} is asked`, 'good'); break;
      case 'join': { const i = F.invites.find(x => x.id === who); if (i) await accept(i); break; }
      case 'no': call('answer', { id: who, ok: false }); break;
      case 'knock': b.disabled = true; await ask(who); b.disabled = false; break;
      case 'askWith': { const t = warn, i = invOf(t); with_(b.dataset.deck); if (i) await accept(i, true); else await ask(t, true); break; }
      case 'askAnyway': { const i = invOf(warn); if (i) await accept(i, true); else await ask(warn, true); break; }
      case 'askNot': warn = ''; paint(); break;
      case 'other': swapping = !swapping; paint(); break;
      case 'swap': swap(b.dataset.deck); break;
      case 'keep': b.disabled = true; await call('say', { n: 1 }); break;
      case 'write': writing = writing === who ? '' : who; paint(); o.changed(F); break;
      case 'say': writing = ''; b.disabled = true; await call('say', { id: who, n: +b.dataset.n }); break;
      case 'peek': call('peek', { table: who }); break;
      case 'unpeek': call('peek', { table: '' }); break;
      case 'seek': b.disabled = true; await call('seek', { on: true, minutes: seekMinutes(), talk: !!opts.seekTalk && !!F.seek?.talk }); o.changed(F); break;
      case 'seekStop': b.disabled = true; await call('seek', { on: false }); o.changed(F); break;
      case 'seekMin': opts.seekMin = +b.dataset.min; o.save(); b.parentNode.querySelectorAll('button').forEach(x => x.setAttribute('aria-pressed', String(x === b))); break;
      case 'letIn': b.disabled = true; await call('let', { id: who, ok: true }); break;
      case 'letNo': b.disabled = true; await call('let', { id: who, ok: false }); break;
      case 'openMine': b.disabled = true; if (await table()) o.show('host'); else b.disabled = false; break;
      case 'hostIt': await hostIt(); break;
      case 'ownStop': { const was = own; own = null; keepOwn(); paint(); if (was?.room) await o.closeTable(); break; }
      case 'ownPlay': b.disabled = true; err(''); try { await ownPlay(); } catch (e) { err(e.message); } b.disabled = false; break;
      case 'ownRoom': own = null; keepOwn(); o.show('host'); break;
      case 'findPick': picking = !picking; paint(); break;
      case 'findPost': b.disabled = true; await call('seek', { on: true, minutes: 10, talk: false }, true); break;
      case 'custom': opts.wantOpen = true; o.show('host'); break;
      case 'aiNot': if (own) own.due = 0; filled(true); paint(); break;
      case 'room': o.show(o.hosting() ? 'host' : 'join'); break;
      case 'accept': case 'refuse': case 'forget': case 'unblock': case 'unknock': case 'seen': call(what, { id: who, code }); break;
    }
  }
  /** Join at an invite. Where my deck is above the table there is a word before it, as before a question. */
  async function accept(i, sure) {
    if (!sure && !(await o.leaveFirst(`join ${i.name}`))) return;
    if (own) { own = null; keepOwn(); }
    if (!sure && above(strength().bracket, i)) { warn = INV + i.id; o.show('friends'); const w = body.querySelector('.fr-join'); w?.scrollIntoView({ block: 'nearest' }); w?.querySelector('.btn')?.focus({ preventScroll: true }); return; }
    warn = '';
    if (limit(i)) with_(o.settled(deck(), 'commander', limit(i)));
    call('answer', { id: i.id, ok: true });
    o.join(i.code, '', i.name);
  }
  // ------------------------------------------------------------------ "Look for players on Discord" (only where the relay offers it: F.seek)
  const seekMinutes = () => [5, 10, 20].includes(+opts.seekMin) ? +opts.seekMin : 10;
  const seekWhat = s => `A message with your name, the free seats and a link to ask goes into <b>#${esc(s.where || 'find-a-game')}</b> on the Proliferate Discord. You say yes or no to each player, and the message goes away by itself.`;
  const seekHow = s => `<div class="seg fr-seg" role="group" aria-label="For how long">${[5, 10, 20].map(n => `<button type="button" data-act="seekMin" data-min="${n}" aria-pressed="${n === seekMinutes()}">${n} minutes</button>`).join('')}</div>${s.talk
    ? `<label class="ol-check"><input type="checkbox" data-seektalk ${opts.seekTalk ? 'checked' : ''}><span>We talk on Discord, in a voice room</span></label>` : ''}`;
  const seekWhy = { time: 'Time is up and the message is gone. You can look again, or start: an AI plays every free seat.', full: 'Your table was full, so the message is gone.', stopped: 'The message is gone.', gone: 'Your connection was away for a while, so the message is gone.',
    removed: 'The message was taken away on Discord.', discord: "Discord doesn't answer right now. Try again in a few minutes.", wait: 'You can look again in a minute.', many: 'There were a lot of messages from your internet address. Try again later.',
    busy: 'Too many tables are looking right now. Try again in a few minutes.', table: 'Your table is not on the open list right now. Try again in a moment.', off: 'Looking on Discord is switched off right now.' };
  const onChange = e => { if (e.target.matches?.('[data-aifill]')) { opts.aiFill = e.target.checked; o.save(); } if (e.target.matches?.('[data-findpost]')) { opts.findPost = e.target.checked; o.save(); } if (e.target.matches?.('[data-seektalk]')) { opts.seekTalk = e.target.checked; o.save(); } };
  body.addEventListener('change', onChange);
  const click = e => { const b = e.target.closest?.('[data-act]'); if (b && body.contains(b)) act(b); };
  body.addEventListener('click', click);

  return {
    start, friendsTab, findTab, peopleTab, addLine, poll,
    /** The page was loaded again while my table of Host a game waits: back to it? */
    waits(hosting) { let was = ''; try { was = sessionStorage.getItem(WAITS) || ''; } catch { /* private mode */ } own = was && hosting ? { room: null, back: true, post: was === 'post' } : null; keepOwn(); if (own) ownStep(); return !!own; },
    call, invite, accept, open,
    get view() { return F; },
    inviting,
    peek: table => call('peek', { table }),
    askAt(table) { wish = table; wishEnds = Date.now() + 20000; if (F) granted(); },
    /** Setting up a table for anyone: whether it looks for players right away. '' = this relay has no such channel. */
    seekSetup(on) {
      const s = F && F.seek;
      return !s ? '' : `<label class="ol-check"><input type="checkbox" data-seekon ${on ? 'checked' : ''}><span><b>Look for players on Discord</b> · ${seekWhat(s)}</span></label>${on ? `<div class="row" style="margin-top:10px">${seekHow(s)}</div>` : ''}`;
    },
    seekAsk: () => F && F.seek ? { seek: { on: true, minutes: seekMinutes(), talk: !!opts.seekTalk && !!F.seek.talk } } : {},
    /** The open room: looking, for how long still, or look (again). */
    seekRoom(v) {
      const s = F && F.seek;
      if (!s || !v.open || v.started || !v.free && !s.on) return '';
      if (s.on) {
        const min = Math.round((s.left || 0) / 60000);
        return `<div class="notice">${s.up ? icon('search') : '<span class="spinner"></span>'}<div><b>${s.up ? 'Looking for players on Discord' : 'Putting your message on Discord…'}</b>${s.up ? `<br><span class="small">${min > 1 ? `${min} minutes left` : 'About a minute left'}.<span class="fr-gone"> The message also goes away when your table is full or you start.</span></span>` : ''}</div>${btn('seekStop', 'Stop looking')}</div>`;
      }
      const why = seekWhy[s.why] || '', again = why && s.why !== 'table' ? 'Look again' : 'Look for players on Discord', says = `<p class="small ${why ? '' : 'dim'}">${why || seekWhat(s)}</p>`;
      const how = `<div class="row">${seekHow(s)}${btn('seek', `${icon('search', 'sm')} ${again}`, s.wait > 0 ? 'disabled title="In a moment"' : '')}</div>`;
      // (somebody sits here already: one line that opens, so the friends and the chat below stay in sight)
      return v.seats.some(x => x.kind === 'friend') ? `${why ? says : ''}<details class="fr-fold"><summary>${why ? again : 'Look for more players on Discord'}</summary>${why ? '' : says}${how}</details>` : says + how;
    },
    /** Another tab is shown. */
    away() { tab = ''; look(false); },
    /** Buttons beside a person in a room: add, block. */
    personButtons(s, hostSide) {
      if (!F || !s.friend || s.you || s.friend === F.code) return '';
      const known = F.friends.some(p => p.code === s.friend), sent = F.wants.some(p => p.code === s.friend), at = `data-code="${esc(s.friend)}" data-name="${esc(s.name)}"`;
      return (known ? '' : sent ? '<span class="dim small">Friend request sent</span>' : btn('addFriend', `${icon('plus', 'sm')} Add friend`, at)) + btn('block', 'Block', at + (hostSide && s.id ? ` data-guest="${esc(s.id)}"` : ''), 'sm ghost');
    },
    /** The host's view: who asks to join. door = with the link (from the room), F.knocks = from the open list. */
    door: doorHtml,
    /** The host's room: friends to invite with one click. */
    invites: invitesHtml,
    end() { alive = false; clearInterval(timer); body.removeEventListener('click', click); body.removeEventListener('change', onChange); if (looking) post('/api/online/friends/look', { on: false }).catch(() => {}); },
  };
}
