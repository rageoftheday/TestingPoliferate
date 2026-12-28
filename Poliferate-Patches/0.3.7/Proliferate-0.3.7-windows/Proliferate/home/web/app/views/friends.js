// Proliferate: Play with friends > Friends and Find a game (docs/MULTIPLAYER.md "Friends list and open tables"). The list, requests and invites come from
// this PC's own server (/api/online/friends, Friends.java); views/online.js owns the room and draws these two tabs. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { get, post } from '../common/api.js';
import { esc, icon, glyph, toast, confirmDialog } from '../common/ui.js';

/** What the open list says about how strong a table is (the number goes to the relay). */
export const POWER = ['Any strength', 'Casual decks', 'Strong decks', 'No limits'];
const POWER_SHORT = ['Any strength', 'Casual', 'Strong', 'No limits'];
const POWER_TIP = ['', 'Ready-made decks and home brews', 'Tuned decks with good cards', 'The strongest decks there are'];
export const powerSeg = (now, attr = 'data-power') => `<div class="seg fr-seg" role="group" aria-label="How strong">${POWER.map((_, i) => `<button type="button" ${attr}="${i}" aria-pressed="${i === now}" ${POWER_TIP[i] ? `title="${POWER_TIP[i]}"` : ''}>${POWER_SHORT[i]}</button>`).join('')}</div>`;
/** "K7QP-4MXA-W2TB" */
export const showCode = c => String(c || '').replace(/(.{4})(?=.)/g, '$1-');
const seats = n => `${n} seat${n === 1 ? '' : 's'} free`;
const size = n => n === 2 ? '1 against 1' : `${n} people`;
const fmt = f => f === 'constructed' ? 'Constructed' : 'Commander';

/**
 * o: {body, opts, save(), relay(), deckOptions(selected), deckNote(), hosting(), seated(), openTable({open, power, people, format, deck}) -> room view,
 *     join(code, pass, host), leaveFirst(what) -> bool, show(tab), changed(view)}
 */
export function createFriends(o) {
  let F = null, timer = 0, alive = true, tab = '', html = '', looking = false, busy = false, asked = 0;
  const more = new Set(), inviting = new Set();
  const { body, opts } = o;

  // ------------------------------------------------------------------ the server
  /** One request; an error the server words itself comes back as a toast. Returns whether it worked. */
  async function call(what, b = {}) {
    asked++;
    try {
      const r = await post('/api/online/friends/' + what, b);
      take(r);
      if (r && r.ok === false) { toast(r.error || 'That did not work. Try again.', 'bad', 7000); return false; }
      return true;
    } catch (e) { toast(e.message, 'bad'); return false; }
  }
  function take(v) {
    if (!alive || !v || !Array.isArray(v.friends)) return;
    F = v;
    o.changed(F);
    paint();
  }
  async function poll() {
    if (busy || document.hidden || !alive) return;
    busy = true;
    const n = asked;
    try { const v = await get('/api/online/friends'); if (n === asked) take(v); } catch { /* the next one */ } finally { busy = false; }
  }
  const open = here => call('open', { name: myName(), relay: o.relay(), here: !!here });
  const start = () => { if (!o.relay() || timer) return; open(true); timer = setInterval(poll, 1500); };
  const myName = () => String(opts.name || '').trim();
  /** The others have to know who asks: without a name nothing goes out. */
  function named() {
    const i = body.querySelector('#frName');
    if (i) keepName(i);
    if (myName()) return true;
    toast('Type your name first, so the others know who you are.', 'bad');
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

  function friendRow(p, plain) {
    const on = p.state !== 'offline', what = { online: 'Online', game: 'In a game', offline: 'Not online' }[p.state];
    const said = { sent: 'Invited, waiting for an answer', no: 'Said no this time', slow: 'Too many invites at once: wait a minute', room: 'The invite did not work: try again' }[p.invited] || '';
    const go = !on ? '' : inviting.has(p.id) ? '<span class="dim small"><span class="spinner"></span> Inviting…</span>'
      : p.invited === 'sent' ? '<span class="chip ol-good">Invited</span>' : btn('invite', `${icon('swords', 'sm')} Invite`, id(p), p.state === 'online' && plain !== true ? 'sm primary' : 'sm');
    return row('', p.state, esc(p.name), said || what, (o.seated() ? '' : go) + (plain === true ? '' : btn('more', glyph('more', 'sm'), `${id(p)} aria-expanded="${more.has(p.id)}" aria-label="More for ${esc(p.name)}" title="Remove or block"`, 'sm ghost fr-more')),
      plain !== true && more.has(p.id) ? `<div class="fr-under">${btn('remove', 'Remove from my list', id(p))}${btn('block', 'Block', id(p))}<span class="dim small">Friend code ${showCode(p.code)}</span></div>` : '');
  }
  const askRow = p => row('fr-hot', 'new', esc(p.name), 'wants to be your friend', btn('accept', `${icon('check', 'sm')} Accept`, id(p), 'sm primary') + btn('refuse', 'No thanks', id(p)) + btn('block', 'Block', id(p), 'sm ghost'));
  const inviteRow = p => row('fr-hot', 'new', `${esc(p.name)} invites you`, `${fmt(p.format)} · ${seats(p.free)}`, btn('join', `${icon('play', 'sm')} Join`, id(p), 'sm primary') + btn('no', 'Not now', id(p)));
  const wantRow = p => row('fr-wait', '', p.name ? esc(p.name) : showCode(p.code), `${p.name ? showCode(p.code) + ' · ' : ''}Request sent. They see it when they are online.`, btn('forget', 'Take it back', id(p)));

  const who = () => `<label class="field">Your name<input type="text" id="frName" maxlength="24" value="${esc(opts.name || '')}" placeholder="The name others see" autocomplete="nickname" spellcheck="false"></label>
      <label class="field">Your deck<select id="frDeck">${o.deckOptions(opts.deck || '')}</select></label>${o.deckNote()}`;
  const people = () => Math.min(4, Math.max(2, +opts.people || 2));
  const sizes = () => `<div class="seg fr-seg" role="group" aria-label="How many people">${[2, 3, 4].map(n => `<button type="button" data-people="${n}" aria-pressed="${n === people()}">${size(n)}</button>`).join('')}</div>`;
  const mineIs = () => o.hosting() ? `<div class="notice">${icon('users')}<div>Your table is open.</div>${btn('room', 'Go to my table', '', 'sm primary')}</div>` : o.seated() ? `<div class="notice">${icon('users')}<div>You sit at a friend's table.</div>${btn('room', 'Go to the table', '', 'sm primary')}</div>` : '';
  /** A line that explains something stays only until the person has done it once. */
  const hint = (what, text) => (opts.did || {})[what] ? '' : `<p class="small dim">${text}</p>`;
  const did = what => { opts.did = { ...opts.did, [what]: 1 }; o.save(); };

  /** Find a game, right-hand panel: name, deck, a table of my own for anybody. */
  function mine() {
    const f = opts.format === 'constructed' ? 'constructed' : 'commander';
    return who() + (mineIs() || `
      <div class="divider"></div>
      <h3 class="fr-h">Or open your own table</h3>
      <div class="fr-pick">${sizes()}
        <div class="seg fr-seg" role="group" aria-label="Format">${['commander', 'constructed'].map(x => `<button type="button" data-format="${x}" aria-pressed="${x === f}">${fmt(x)}</button>`).join('')}</div>
        ${powerSeg(+opts.power || 0)}</div>
      ${hint('find', `Your table shows up here for everybody who is looking. You say yes or no to each one.${people() > 2 ? ' An AI plays every seat nobody takes.' : ''}`)}
      <div class="row">${btn('open', `${icon('users', 'sm')} Open a table for anyone`, '', F && (F.tables || []).length ? '' : 'primary')}${btn('custom', 'More choices', '', 'ghost')}</div>`) + '<div id="frErr"></div>';
  }
  /** Play with a friend: how many, and the link. */
  function start1() {
    const on = F && (F.friends.some(p => p.state !== 'offline') || F.invites.length || F.asks.length);
    return mineIs() || `<div class="fr-pick">${sizes()}${opts.format === 'constructed' ? '<span class="chip">Constructed</span>' : ''}</div>
      <div class="row">${btn('openMine', `${icon('external', 'sm')} Make a link for a friend`, '', on ? '' : 'primary')}${btn('custom', 'Set up the table', '', 'ghost')}</div>
      ${hint('link', `Send it to your friend${people() > 2 ? 's' : ''}. It opens in any web browser, nothing to install.`)}`;
  }

  // ------------------------------------------------------------------ Friends
  function friendsHtml() {
    if (!F) return '<div class="panel-title"><h2 id="h-fr">Play with a friend</h2></div>';
    const on = F.friends.filter(p => p.state !== 'offline').length, some = F.friends.length || F.wants.length, last = o.lastPlayed(), hot = F.invites.map(inviteRow).join('') + F.asks.map(askRow).join('');
    return `<div class="panel-title"><h2 id="h-fr">Play with a friend</h2>${F.friends.length ? `<span class="dim small">${on ? `${on} online` : 'Nobody online right now'}</span>` : ''}</div>${some || F.status === 'elsewhere' ? lineNote() : ''}${note()}
      ${hot ? `<div class="ol-list fr-news">${hot}</div>` : ''}
      ${F.friends.length ? `<div class="ol-list fr-list">${F.friends.map(p => friendRow(p)).join('')}</div>` : ''}
      ${F.wants.length ? `<h3 class="fr-h">Waiting for an answer</h3><div class="ol-list fr-list">${F.wants.map(wantRow).join('')}</div>` : ''}
      ${F.friends.length && !on ? `<p class="small dim">Make a link and send it to them.</p>` : ''}
      ${last ? addLine([last]) : ''}
      ${F.blocked.length ? `<details class="fr-blocked" ${more.has('blocked') ? 'open' : ''}><summary class="small">Blocked people (${F.blocked.length})</summary><div class="ol-list fr-list">${F.blocked.map(p => row('', '', esc(p.name), showCode(p.code), btn('unblock', 'Unblock', id(p)))).join('')}</div></details>` : ''}`;
  }
  function friendsTab() {
    look(false);
    tab = 'friends'; html = '';
    body.innerHTML = o.relay() ? `<section class="panel fr-you" aria-label="You">${who()}</section>
      <div class="fr-ways">
        <section class="panel" aria-labelledby="h-fr"><div id="frMain"></div><div class="fr-start"></div><div id="frErr"></div>
          <details class="fr-fold" id="frAddBox"><summary>Add a friend</summary><div id="frLine"></div>
            <div class="fr-codes"><form id="frAdd"><label class="field">Your friend's code<span class="row"><input type="text" id="frAddCode" placeholder="K7QP-4MXA-W2TB" maxlength="40" spellcheck="false" autocomplete="off" autocapitalize="characters"><button type="submit" class="btn">${icon('plus', 'sm')} Add</button></span></label></form>
            <div><div class="ol-code-label">Your friend code</div><div class="row fr-mycode"><code id="frCode">${F && F.code ? showCode(F.code) : '····-····-····'}</code>${btn('copy', 'Copy', 'aria-label="Copy your friend code"')}</div></div></div>
            <p class="small dim">Friends in this list are invited with one click. Send your code, or type theirs.</p></details></section>
        <section class="panel" aria-labelledby="h-frf"><div class="panel-title"><h2 id="h-frf">Find players</h2></div>
          <div class="row">${btn('goFind', `${icon('search', 'sm')} Find players`, '', '')}</div>
          ${hint('find', 'For when nobody you know has time. Sit down at an open table, or open one yourself.')}</section>
        <section class="panel" aria-labelledby="h-frl"><div class="panel-title"><h2 id="h-frl">I have a link or a code</h2></div>
          <form id="frUse"><label class="field"><span class="sr-only">Link or code</span><span class="row"><input type="text" id="frLink" placeholder="Paste it here" spellcheck="false" autocomplete="off" autocapitalize="characters" autocorrect="off"><button type="submit" class="btn" data-act="useLink">Join</button></span></label></form>
          <div class="row">${btn('goJoin', 'Games on your Wi-Fi', '', 'sm ghost')}</div></section>
      </div>
      <details class="fr-fold fr-how"><summary>How it works</summary><ol><li>Make a link and send it to a friend. They open it in a web browser or in Proliferate.</li><li>Everybody picks a deck and presses "I'm ready". Then you start.</li><li>The game runs on your ${o.device}. Keep Proliferate open until everybody is done.</li></ol></details>` : offline();
    wire(); paint();
  }

  // ------------------------------------------------------------------ Find a game
  const knockWords = { no: 'The host said no this time. Try another table.', full: 'Somebody else was faster: that table is full.', gone: 'That table has closed.', slow: 'You asked a lot of tables in a short time. Wait a minute, then ask again.',
    over: 'That table is not looking for players any more. Here are the tables that are open now.', away: 'That host is away for a moment. Try again in half a minute.',
    busy: 'Too many people are asking at that table. Try again in a minute.', own: 'You have a table of your own. Close it first, then ask at another one.', late: "The host didn't answer. Try another table." };
  function knockHtml() {
    const k = F && F.knock;
    if (!k || o.seated()) return '';
    const name = esc(k.name || 'the host');
    if (k.state === 'waiting') return `<div class="notice fr-knock"><span class="spinner"></span><div><b>Asking ${name}…</b><br><span class="small">You go in by yourself as soon as they say yes.</span></div>${btn('unknock', 'Stop asking')}</div>`;
    if (k.state === 'in') return '';   // (views/online.js goes in)
    return `<div class="notice fr-knock">${icon('info')}<div>${esc(knockWords[k.state] || knockWords.gone)}</div>${btn('unknock', 'OK')}</div>`;
  }
  /** The table of a link from Discord ("Open in Proliferate", or the link pasted under Join). */
  function linkHtml() {
    const l = F.link;
    if (!l || o.seated() || F.knock) return '';
    const box = (what, acts, i = 'info') => `<div class="notice fr-knock fr-link">${i ? icon(i) : '<span class="spinner"></span>'}<div>${what}</div>${acts}</div>`;
    if (!l.known) return F.status === 'ready' ? box('Looking at the table from your link…', '', '') : '';
    if (!l.open) return box(knockWords.over, btn('unpeek', 'OK'));
    if (l.away || !l.name) return box(knockWords.away, btn('peek', 'Look again', `data-id="${esc(l.table)}"`));
    const what = [fmt(l.format), size(l.people), POWER[l.power] || POWER[0], l.free ? `${l.free} of ${l.people} seats open` : 'every seat is taken right now', ...(l.talk ? ['they talk on Discord'] : [])].join(' · ');
    return box(`<b>${esc(l.name)} is looking for players</b><br><span class="small">${what}</span>`, (o.hosting() ? '' : btn('knock', 'Ask to join', `data-id="${esc(l.table)}" ${l.free ? '' : 'disabled'}`, 'sm primary')) + btn('unpeek', 'Not now'), 'users');
  }
  function tableRow(t) {
    const waits = F.knock && F.knock.state === 'waiting', mine = waits && F.knock.table === t.id, friend = t.friend;
    return `<div class="ol-row fr-row fr-table"><div class="ol-main"><div class="ol-who">${esc(t.name)}${friend ? ' <span class="chip ol-good">Friend</span>' : ''}</div><div class="dim small">${seats(t.free)}</div></div>
      <div class="ol-badges"><span class="chip">${fmt(t.format)}</span><span class="chip">${size(t.people)}</span><span class="chip" ${POWER_TIP[t.power] ? `title="${POWER_TIP[t.power]}"` : ''}>${POWER[t.power] || POWER[0]}</span></div>
      <div class="ol-acts">${mine ? '<span class="chip ol-wait">Asked</span>' : btn('knock', 'Ask to join', `data-id="${esc(t.id)}" ${waits || o.hosting() || o.seated() || F.status !== 'ready' ? 'disabled' : ''}`, 'sm primary')}</div></div>`;
  }
  function findHtml() {
    if (!F) return lineNote();
    const l = F.tables || [];
    return `<div class="panel-title"><h2 id="h-ff">Open tables</h2><span class="dim small">${l.length ? `${l.length} looking for players` : ''}</span></div>${lineNote()}${linkHtml()}${knockHtml()}
      ${l.length ? `<div class="ol-list fr-list fr-tables">${l.map(tableRow).join('')}</div><p class="small dim">The host is asked first. At these tables you only talk with ready phrases, and you can block anybody at any time.</p>`
        : F.status === 'ready' ? `<div class="empty fr-empty">${icon('search')}<div><b>No open tables right now</b></div><p>Open your own: everybody who is looking for a game sees it here, and you can go on with an AI if nobody comes. New tables show up by themselves.</p></div>` : ''}`;
  }
  function findTab() {
    tab = 'find'; html = '';
    body.innerHTML = o.relay() ? `<div class="ol-grid fr-grid"><section class="panel" aria-labelledby="h-ff"><div id="frMain"></div></section>
      <div class="fr-side"><section class="panel" aria-labelledby="h-frm"><div class="panel-title"><h2 id="h-frm">You</h2></div><div class="fr-mine">${mine()}</div></section></div></div>` : offline();
    wire(); look(true); paint();
  }
  const offline = () => `<div class="notice">${icon('info')}<div>This needs the online rooms, and they are switched off below. Friends on the same Wi-Fi can still play: <b>Host a game</b> and <b>Join a game</b>.</div></div>`;
  function look(on) { if (on === looking || !o.relay()) return; looking = on; call('look', { on }); }

  // ------------------------------------------------------------------ painting and clicks
  function paint() {
    const el = tab && body.querySelector('#frMain');
    if (!el) return;
    const now = tab === 'friends' ? friendsHtml() : findHtml();
    if (now !== html) {
      const a = document.activeElement, keep = a && el.contains(a) && a.dataset.act ? `[data-act="${a.dataset.act}"][data-id="${CSS.escape(a.dataset.id || '')}"]` : '';
      html = now; el.innerHTML = now;
      if (keep) el.querySelector(keep)?.focus();   // (the list is drawn again under somebody who uses the keyboard)
      const d = el.querySelector('.fr-blocked');
      if (d) d.ontoggle = () => { if (d.open) more.add('blocked'); else more.delete('blocked'); };
    }
    const st = body.querySelector('.fr-start');
    if (st) {
      const go = start1(), l = !F || !F.friends.length && !F.wants.length && F.status !== 'elsewhere' ? lineNote() : '', lb = body.querySelector('#frLine');
      if (st.dataset.html !== go) { const had = st.contains(document.activeElement) && document.activeElement.dataset; st.dataset.html = go; st.innerHTML = go; wire(); if (had) st.querySelector(had.people ? `[data-people="${had.people}"]` : `[data-act="${had.act}"]`)?.focus(); }
      if (lb.dataset.html !== l) { lb.dataset.html = l; lb.innerHTML = l; }
    }
    const c = body.querySelector('#frCode');
    if (c && F && F.code) c.textContent = showCode(F.code);
  }
  const err = t => { const e = body.querySelector('#frErr'); if (e) e.innerHTML = t ? `<div class="notice bad">${icon('warn')}<div>${esc(t)}</div></div>` : ''; else if (t) toast(t, 'bad'); };

  function wire() {
    const name = body.querySelector('#frName'), deck = body.querySelector('#frDeck'), add = body.querySelector('#frAdd');
    if (name) name.onchange = () => keepName(name);
    if (deck) deck.onchange = () => { opts.deck = deck.value; o.save(); err(''); };
    const seg = (sel, key, num) => body.querySelectorAll(`[data-${sel}]`).forEach(b => b.onclick = () => {
      opts[key] = num ? +b.dataset[sel] : b.dataset[sel]; o.save();
      if (name) keepName(name);
      if (tab === 'friends') { paint(); return; }
      const box = body.querySelector('.fr-mine');
      box.innerHTML = mine(); wire(); box.querySelector(`[data-${sel}="${b.dataset[sel]}"]`)?.focus();
    });
    seg('people', 'people', true); seg('format', 'format'); seg('power', 'power', true);
    const use = body.querySelector('#frUse'), link = body.querySelector('#frLink');
    if (use) {
      use.onsubmit = e => { e.preventDefault(); if (!link.value.trim()) { link.focus(); return; } if (!named()) return; did('join'); o.joinWith(link.value.trim()); };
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

  /** Opens a table from the few choices here, or says what is missing. Returns the room, or null. */
  async function table(anyone, quiet) {
    err('');
    if (!named()) return null;
    const d = body.querySelector('#frDeck'), deck = d ? d.value : opts.deck || '';
    if (!deck) { err('Pick your deck first.'); d?.focus(); return null; }
    did(anyone ? 'find' : 'link');
    try { return await o.openTable({ quiet, open: anyone, power: anyone ? +opts.power || 0 : 0, people: Math.min(4, Math.max(2, +opts.people || 2)), format: opts.format === 'constructed' ? 'constructed' : 'commander', deck }); }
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
    if (!o.hosting()) { if (!(await table(false, true))) return; inviting.add(who); o.show('host'); } else inviting.add(who);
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

  /** Every button of these tabs, the host's door and the people in a room (views/online.js puts data-act there too). */
  async function act(b) {
    const { act: what, id: who, code, name } = b.dataset;
    switch (what) {
      case 'more': if (more.has(who)) more.delete(who); else more.add(who); paint(); break;
      case 'here': open(true); break;
      case 'copy': if (F && F.code) navigator.clipboard.writeText(showCode(F.code)).then(() => toast('Copied. Send it to your friend.', 'good'), () => toast('Select it and press Ctrl+C', 'bad')); break;
      case 'invite': await invite(who, name); break;
      case 'remove': if (await confirmDialog(`Remove ${name}?`, 'You are out of each other\'s list. You can add each other again at any time.', 'Remove', 'danger')) call('remove', { id: who }); break;
      case 'block': if (await confirmDialog(`Block ${name}?`, 'They can\'t send you requests or invites, don\'t see your open table and can\'t join your games. They are not told. Undo it under Friends.', 'Block', 'danger')) { if (await call('block', { ...(b.dataset.guest ? { guest: b.dataset.guest } : { id: who, code, name }) })) { toast(`${name} is blocked`); o.blocked?.(code); } } break;
      case 'addFriend': if (await call('add', { code, name })) toast(`${name} is asked`, 'good'); break;
      case 'join': { const i = F.invites.find(x => x.id === who); if (i) await accept(i); break; }
      case 'no': call('answer', { id: who, ok: false }); break;
      case 'knock': if (!named()) return; if (!(body.querySelector('#frDeck')?.value || opts.deck)) { err('Pick your deck first.'); body.querySelector('#frDeck')?.focus(); return; } call('knock', { table: who }); break;
      case 'peek': call('peek', { table: who }); break;
      case 'unpeek': call('peek', { table: '' }); break;
      case 'seek': b.disabled = true; await call('seek', { on: true, minutes: seekMinutes(), talk: !!opts.seekTalk && !!F.seek?.talk }); o.changed(F); break;
      case 'seekStop': b.disabled = true; await call('seek', { on: false }); o.changed(F); break;
      case 'seekMin': opts.seekMin = +b.dataset.min; o.save(); b.parentNode.querySelectorAll('button').forEach(x => x.setAttribute('aria-pressed', String(x === b))); break;
      case 'letIn': b.disabled = true; await call('let', { id: who, ok: true }); break;
      case 'letNo': b.disabled = true; await call('let', { id: who, ok: false }); break;
      case 'open': case 'openMine': b.disabled = true; if (await table(what === 'open')) o.show('host'); else b.disabled = false; break;
      case 'goFind': o.show('find'); break;
      case 'goJoin': o.show('join'); break;
      case 'custom': opts.wantOpen = tab === 'find'; o.show('host'); break;
      case 'room': o.show(o.hosting() ? 'host' : 'join'); break;
      case 'accept': case 'refuse': case 'forget': case 'unblock': case 'unknock': case 'seen': call(what, { id: who, code }); break;
    }
  }
  /** Join at an invite. */
  async function accept(i) {
    if (!(await o.leaveFirst(`join ${i.name}`))) return;
    call('answer', { id: i.id, ok: true });
    o.join(i.code, '', i.name);
  }
  // ------------------------------------------------------------------ "Look for players on Discord" (only where the relay offers it: F.seek)
  const seekMinutes = () => [5, 10, 20].includes(+opts.seekMin) ? +opts.seekMin : 10;
  const seekWhat = s => `A message with your name, the free seats and a link to ask goes into <b>#${esc(s.where || 'looking-for-players')}</b> on the Proliferate Discord. You say yes or no to each player, and the message goes away by itself.`;
  const seekHow = s => `<div class="seg fr-seg" role="group" aria-label="For how long">${[5, 10, 20].map(n => `<button type="button" data-act="seekMin" data-min="${n}" aria-pressed="${n === seekMinutes()}">${n} minutes</button>`).join('')}</div>${s.talk
    ? `<label class="ol-check"><input type="checkbox" data-seektalk ${opts.seekTalk ? 'checked' : ''}><span>We talk on Discord, in a voice room</span></label>` : ''}`;
  const seekWhy = { time: 'Time is up and the message is gone. You can look again, or start: an AI plays every free seat.', full: 'Your table was full, so the message is gone.', stopped: 'The message is gone.', gone: 'Your connection was away for a while, so the message is gone.',
    removed: 'The message was taken away on Discord.', discord: "Discord doesn't answer right now. Try again in a few minutes.", wait: 'You can look again in a minute.', many: 'There were a lot of messages from your internet address. Try again later.',
    busy: 'Too many tables are looking right now. Try again in a few minutes.', table: 'Your table is not on the open list right now. Try again in a moment.', off: 'Looking on Discord is switched off right now.' };
  const onChange = e => { if (e.target.matches?.('[data-seektalk]')) { opts.seekTalk = e.target.checked; o.save(); } };
  body.addEventListener('change', onChange);
  const click = e => { const b = e.target.closest?.('[data-act]'); if (b && body.contains(b)) act(b); };
  body.addEventListener('click', click);

  return {
    start, friendsTab, findTab, addLine, did, poll, call, invite, accept, open,
    get view() { return F; },
    inviting,
    peek: table => call('peek', { table }),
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
        return `<div class="notice">${s.up ? icon('search') : '<span class="spinner"></span>'}<div><b>${s.up ? 'Looking for players on Discord' : 'Putting your message on Discord…'}</b>${s.up ? `<br><span class="small">${min > 1 ? `${min} minutes left` : 'About a minute left'}. The message also goes away when your table is full or you start.</span>` : ''}</div>${btn('seekStop', 'Stop looking')}</div>`;
      }
      const why = seekWhy[s.why] || '';
      return `<p class="small ${why ? '' : 'dim'}">${why || seekWhat(s)}</p><div class="row">${seekHow(s)}${btn('seek', `${icon('search', 'sm')} ${why && s.why !== 'table' ? 'Look again' : 'Look for players on Discord'}`, s.wait > 0 ? 'disabled title="In a moment"' : '')}</div>`;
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
    door(v) {
      const l = [...((F && F.knocks) || []), ...(v.door || []).filter(p => !p.seat)];   // (who wants an old seat back: in that seat's row)
      return l.map(p => row('fr-hot', 'new', esc(p.name), v.free < 1 ? 'asks to join, but every seat is taken' : `asks to join your table${p.web ? ', from a web browser' : ''}`, btn('letIn', `${icon('check', 'sm')} Let in`, `${id(p)} ${v.free < 1 ? 'disabled title="Every seat is taken"' : ''}`, 'sm primary') + btn('letNo', 'No', id(p)) + (p.code ? btn('block', 'Block', id(p), 'sm ghost') : ''))).join('');
    },
    /** The host's room: friends to invite with one click. */
    invites(v) {
      if (!F || !F.friends.length || v.started) return '';
      const here = new Set(v.seats.map(s => s.friend).filter(Boolean)), on = F.friends.filter(p => p.state !== 'offline' && !here.has(p.code));
      if (!v.free && !on.some(p => p.invited === 'sent')) return '';
      return `<h3 class="fr-h">Invite a friend</h3>${on.length ? `<div class="ol-list fr-list">${on.slice(0, 6).map(p => friendRow(p, true)).join('')}</div>${on.length > 6 ? `<p class="small dim">${on.length - 6} more under <b>Friends</b>.</p>` : ''}` : '<p class="small dim">None of your friends is online right now.</p>'}`;
    },
    end() { alive = false; clearInterval(timer); body.removeEventListener('click', click); body.removeEventListener('change', onChange); if (looking) post('/api/online/friends/look', { on: false }).catch(() => {}); },
  };
}
