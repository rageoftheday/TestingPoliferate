// Proliferate: a game against the AI while my own table is open (Dec 28, 2026): one line of its own under the table's top bar says that the table is open and who
// asks to join, with two buttons. docs/MULTIPLAYER.md "A game while the table is open". The rules, then the line. No sound, no focus, nothing over the board.
// A low window or a phone has no room for a line: there a small button in the top bar (in the place of the click counter), and the line when it is pressed. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { get, post } from './api.js';
import { esc, icon } from './ui.js';
import { friendsNews, roomNews, inGame, whileAway } from './joinnotes.js';

const LOOK = 2000, IDLE = 6000;   // how often it looks: while a table is open, and while none is
/** COUNT: seconds before the game starts by itself. UNSEEN: so long nobody saw the count: no start by itself any more. SLOW: let in, and still not ready. PROMISED: a seat is kept so long for who was let in (OnlineHost.PASS_MS). */
export const COUNT = 5, UNSEEN = 60_000, SLOW = 120_000, PROMISED = 62_000;

// ---------------------------------------------------------------- rules, no page in them
const gone = s => s.away >= 4;   // (as in views/online.js)
const list = l => l.length > 1 ? `${l.slice(0, -1).join(', ')} and ${l.at(-1)}` : l[0] || '';
/** Who wants in now: from the open list (F.knocks) and with the link (v.door). Nobody while every seat is taken; who wants an old seat back (an AI has it) all the same. */
export const askers = (v, F) => [...((v.free > 0 && F?.knocks) || []), ...(v.door || []).filter(d => v.free > 0 || d.seat)];
/** Is there anything to say in this game? v = my room (/api/online/lobby): open, its own game not on, and somebody could come or is there. */
export const waits = v => !!v?.hosting && !v.started && (v.seats || []).some(s => s.kind !== 'host' && s.kind !== 'ai');
/** " with Krenko, Mob Boss, Bracket 2" */
export function withWhat(p, v) {
  if (v.format === 'constructed') return '';
  const d = p.deck || {}, b = d.bracket || 0, c = (d.commander || []).join(' and ');
  return `${c ? ` with ${c}` : ''}${b ? `${c ? ',' : ' with'} Bracket ${b}${v.bracket && b > v.bracket ? ', above your table' : ''}` : ''}`;
}
const short = n => n.length > 16 ? n.slice(0, 15).trim() + '…' : n;
/** What one game remembers: go = the host said "Start with ...", held = "Wait" (or nobody was there to see the count), coming = let in and on the way {name: when}. */
export const memory = () => ({ go: false, held: false, coming: new Map(), seen: null, from: 0, hid: 0, since: 0 });
/**
 * One look, about once a second. Returns what the line says: {key, b: the words that count, text, left: seconds, n: for the small button, acts: [[what, label, id, gold]], start: now};
 * null = no line. hidden = nobody sees this window, over = the AI game is finished already.
 * It starts by itself only after "Start with ..." or with every seat taken, everybody ready, nobody at the door, and the window in sight for the whole count.
 */
export function step(v, F, mem, { now = Date.now(), hidden = false, over = false } = {}) {
  if (!waits(v)) { Object.assign(mem, memory()); return null; }
  const asks = askers(v, F), here = v.seats.filter(s => s.kind === 'friend'), ends = over ? '' : ' Starting ends this AI game.';
  for (const s of mem.seen ? here.filter(s => !mem.seen.has(s.id)) : []) mem.coming.delete(mem.coming.has(s.name) ? s.name : [...mem.coming.keys()][0]);   // (a name may have been made another one at the table)
  mem.seen = new Set(here.map(s => s.id));
  for (const [n, at] of mem.coming) if (now - at > PROMISED) mem.coming.delete(n);
  const all = [...here.map(s => s.name), ...mem.coming.keys()], names = list(all), many = all.length > 1, is = many ? 'are' : 'is', ready = here.length > 0 && !mem.coming.size && here.every(s => s.deck && s.ready && !gone(s));
  if (!all.length) mem.go = mem.held = false;
  if (!ready || asks.length) mem.from = mem.hid = 0;
  if (ready || !all.length) mem.since = 0;
  if (asks.length) {
    const p = asks[0], more = asks.length - 1, first = !all.length;
    return { key: 'ask' + p.id, b: `${p.name} wants to join`, text: `${withWhat(p, v)}.${more ? ` ${more} more ${more > 1 ? 'ask' : 'asks'}.` : ''}${ready ? ` ${names} ${is} ready.` : ''}${first ? ends : ''}`, n: asks.length,
      acts: [['let', `${first ? 'Start with' : 'Add'} ${short(p.name)}`, p.id, true], ['no', 'Not now', p.id]] };
  }
  if (ready) {
    if (!mem.held && (mem.go || !v.free && !(v.kept || []).length)) {
      if (hidden) { mem.from = 0; mem.hid ||= now; if (now - mem.hid >= UNSEEN) mem.held = true; }
      else {
        mem.hid = 0; mem.from ||= now;
        const left = COUNT - Math.floor((now - mem.from) / 1000);
        return { key: 'count', b: `${names} ${is} ready.`, text: ' Your game starts in ', left: Math.max(1, left), n: Math.max(1, left), acts: [['wait', 'Wait', '']], start: left <= 0 };
      }
    }
    return { key: 'ready', b: `${names} ${is} ready.`, text: ends, n: here.length, acts: [['start', 'Start now', '', true]] };
  }
  if (all.length) {
    mem.since ||= now;
    if (mem.go && now - mem.since > SLOW) return { key: 'slow', b: `${names} ${is} not ready yet.`, text: ' You can play on.', n: 0, acts: [['table', 'Go to the table', '']] };
    return mem.go ? { key: 'coming', b: `${names} ${many ? 'have seats' : 'has a seat'}.`, text: ` Play on: your game with ${many ? 'them' : names} starts when they are ready.`, n: 0, acts: [] }
      : { key: 'here', b: `${names} ${is} at your table`, text: ', not ready yet.', n: 0, acts: [] };
  }
  return { key: 'open', b: '', text: `Your table is open. Nobody ${v.open ? 'has asked' : 'is here'} yet.`, n: 0, acts: [] };
}

// ---------------------------------------------------------------- the line
/** For the game table that is on the screen (common/game.js). root = its .tw-table, toTable() = leaves the game for the table's page, begin() = starts the table's own game here. end() when it closes. */
export function waitLine({ root, toTable, begin }) {
  const el = document.createElement('div'), small = document.createElement('button'), room = document.createElement('div'), top = root.querySelector('.tw-top');
  el.className = 'tw-wait'; el.setAttribute('role', 'status');
  room.className = 'tw-wait-row';   // (its row on the board; the line itself lies over it, above a question that dims the board)
  small.type = 'button'; small.className = 'tw-ibtn tw-wchip'; small.setAttribute('aria-expanded', 'false');
  let ended = false, busy = false, said = '', v = null, F = null, open = false, testing = false, looked = 0, err = '', starting = false;
  const mem = memory();
  const low = matchMedia('(max-height: 699px)'), compact = () => low.matches || root.classList.contains('tw-m');
  const taken = () => !!root.querySelector('.tw-replaced:not([hidden])');   // (another window plays this game now: that one says it)

  /** In its place: under the top bar; on the result screen under the numbers. */
  function paint() {
    if (ended || starting) return;
    const over = root.querySelector('.tw-over:not([hidden])'), stats = over?.querySelector('.tw-over-stats');
    const now = testing || taken() ? null : step(v, F, mem, { hidden: document.hidden, over: !!over });
    const c = compact(), inBar = !!now && !stats && !c;
    if (root.classList.contains('tw-waits') !== inBar) { root.classList.toggle('tw-waits', inBar); dispatchEvent(new Event('resize')); }
    inGame(!!now);
    root.classList.toggle('tw-waits-news', !!now?.n && c && !stats);
    if (!inBar) room.remove();
    if (!now) { el.remove(); small.remove(); said = ''; open = false; return; }
    const html = `<span class="tw-wait-t ${now.b ? '' : 'tw-wait-dim'}">${now.b ? `<b>${esc(now.b)}</b>` : ''}${esc(err ? ' ' + err : now.text)}${now.left && !err ? '<span class="tw-wait-n" aria-hidden="true"></span>' : ''}</span>${now.acts.map(([a, label, id, gold]) => `<button type="button" class="tw-btn ${gold ? 'tw-wait-go' : ''}" data-wait="${a}" data-id="${esc(id || '')}">${esc(label)}</button>`).join('')}`;
    if (html !== said) { said = html; el.innerHTML = html; }
    if (now.left) { const n = el.querySelector('.tw-wait-n'); if (n && n.textContent !== String(now.left)) n.textContent = now.left; }
    if (stats) { if (stats.nextElementSibling !== el) stats.after(el); small.remove(); }
    else if (c) {
      const shown = open || !!now.left;   // (the seconds before the start are always shown: they have "Wait")
      const face = `${icon('users', 'sm')}<span class="tw-wchip-t">${esc(now.b || 'Your table is open')}</span>${now.n ? `<b>${now.n}</b>` : ''}`;
      if (small._face !== face) { small._face = face; small.innerHTML = face; }
      small.classList.toggle('tw-wchip-on', !!now.n);
      small.title = `${now.b}${now.text}`; small.setAttribute('aria-label', small.title); small.setAttribute('aria-expanded', String(shown));
      const home = root.classList.contains('tw-m') ? root.querySelector('.tw-moremenu') : top.querySelector('.tw-topbtns');   // (a phone: first in the menu behind the dots, which have a dot of their own when somebody asks)
      if (small.parentNode !== home) home.prepend(small);
      if (!shown) el.remove(); else if (el.parentNode !== root) root.append(el);
    } else { small.remove(); open = false; if (top.nextElementSibling !== room) top.after(room); if (el.parentNode !== root) root.append(el); }
    el.classList.toggle('tw-wait-pop', c && !stats);
    if (now.start) go();
  }
  /** Everybody is ready: the table's game. If it doesn't start, this one is still there. */
  async function go() {
    if (ended || starting) return;
    starting = true; el.querySelectorAll('button').forEach(x => { x.disabled = true; });
    try { await begin(); } catch (e) { mem.held = true; oops(e.message); } finally { starting = false; said = ''; paint(); }
  }
  let errs = 0;
  function oops(text) { err = text || 'That did not work. Try again.'; clearTimeout(errs); errs = setTimeout(() => { err = ''; paint(); }, 6000); }
  async function look() {
    if (ended || busy || document.hidden && Date.now() - looked < LOOK - 200) return;
    busy = true; looked = Date.now();
    try {
      const r = await get('/api/online/lobby');
      if (ended) return;
      v = r;
      if (waits(v)) {
        const [f, s] = await Promise.all([get('/api/online/friends').catch(() => null), get('/api/status').catch(() => null)]);
        if (ended) return;
        if (f && Array.isArray(f.friends)) F = f;
        testing = s?.status === 'running';   // (a deck test of the Deck Lab)
        paint();   // (inGame first: then who asks is told also while another window is in front)
        if (F) friendsNews(F);
        roomNews(v);
      } else paint();
    } catch { /* the next look */ } finally { busy = false; }
  }
  async function press(what, id) {
    err = '';
    if (what === 'table') { toTable(); return; }
    if (what === 'wait') { mem.held = true; paint(); return; }
    if (what === 'start') { go(); return; }
    const p = askers(v, F).find(p => p.id === id);
    try {
      const r = await post('/api/online/friends/let', { id, ok: what === 'let' });
      if (r?.ok === false) oops(r.error);
      else if (what === 'let' && p) { mem.go = true; mem.held = false; mem.coming.set(p.name, Date.now()); open = false; }
      if (r && Array.isArray(r.friends)) F = r;
      if (v?.door) v.door = v.door.filter(d => d.id !== id);
    } catch (e) { oops(e.message); }
    paint(); look();
  }
  el.addEventListener('pointerdown', e => { if (e.target.closest('button')) e.preventDefault(); });   // (the keyboard stays with the game: Space goes on passing)
  el.addEventListener('mousedown', e => e.preventDefault());
  el.addEventListener('click', e => { const b = e.target.closest('[data-wait]'); if (!b || b.disabled) return; e.stopPropagation(); el.querySelectorAll('button').forEach(x => { x.disabled = true; }); said = ''; press(b.dataset.wait, b.dataset.id); });
  small.addEventListener('mousedown', e => e.preventDefault());
  small.addEventListener('click', () => { open = !open; paint(); });
  const shut = e => { if (open && !el.contains(e.target) && !small.contains(e.target)) { open = false; paint(); } };
  root.addEventListener('pointerdown', shut, true);
  low.addEventListener('change', paint);
  const timer = setInterval(() => { paint(); if (Date.now() - looked >= (waits(v) ? LOOK : IDLE) - 200) look(); }, 1000), away = whileAway(look);
  look();
  return { end() { ended = true; clearInterval(timer); clearTimeout(errs); away(); low.removeEventListener('change', paint); inGame(false); el.remove(); small.remove(); room.remove(); }, get open() { return waits(v); } };
}
