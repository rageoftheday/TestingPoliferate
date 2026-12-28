// Proliferate: "Change printing": all printings of a card as pictures; one click puts that one into the deck. The list comes from
// this PC (/api/deck/printings), so it is there without internet; Scryfall is asked only while the window is open, for the
// pictures (common/images.js: its pause between requests). Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { api, get, post } from './api.js';
import { h, esc, icon, toast, debounce } from './ui.js';
import { scryJson, exactUrl } from './images.js';
import { TAGS, slim, mergePrints, searchPrints, inDeck, foilOf, rememberForeign, rememberFoil } from './printfacts.js';
import { stillHolds, deckReplaced } from './decksave.js';

const CSS = `
dialog.modal.pr-dlg { width: min(1180px, calc(100vw / var(--a11y-zoom, 1) - 40px)); height: calc(92vh / var(--a11y-zoom, 1)); max-height: none; overflow: hidden; }
dialog.modal.pr-dlg[open], .pr-dlg > .pr-in { display: flex; flex-direction: column; }
.pr-dlg > .pr-in { position: relative; flex: 1 1 auto; min-height: 0; }
.pr-dlg .m-body { flex: 1 1 auto; min-height: 0; display: flex; flex-direction: column; }
.pr-dlg h2 small { font: 400 14px/1 var(--font); color: var(--ink-dim); margin-left: 8px; }
.pr-top { display: flex; gap: 12px; align-items: center; flex-wrap: wrap; }
.pr-top .search { flex: 1 1 260px; }
.pr-tags { flex: none; display: flex; gap: 6px; flex-wrap: wrap; margin-top: 10px; }
.pr-tags:empty { display: none; }
.pr-tags .btn[aria-pressed="true"] { border-color: var(--accent); color: var(--accent); }
.pr-note { margin: 10px 0 0; font-size: 13.5px; color: var(--ink-dim); }
.pr-note:empty { display: none; }
.pr-more { grid-column: 1 / -1; padding: 8px 4px; font-size: 13.5px; color: var(--ink-dim); }
.pr-grid { flex: 1 1 auto; min-height: 0; overflow-y: auto; overscroll-behavior: contain; margin: 12px -8px 0; padding: 4px 8px 16px; display: grid; grid-template-columns: repeat(auto-fill, minmax(196px, 1fr)); gap: 10px 8px; align-content: start; align-items: start; }
.pr-c { display: block; width: 100%; min-width: 0; padding: 4px; border: 0; background: none; color: var(--ink); font: inherit; text-align: left; cursor: pointer; content-visibility: auto; contain-intrinsic-size: auto 330px; border-radius: 12px; scroll-margin: 12px; }
.pr-c .card-img { display: block; --w: 196px; width: 100%; height: auto; aspect-ratio: 63 / 88; }
.pr-c:hover .card-img { box-shadow: 0 0 0 2px var(--line-strong), 0 14px 30px -12px rgba(0, 0, 0, .8); }
.pr-c:focus-visible { outline: none; }
.pr-c:focus-visible .card-img { box-shadow: 0 0 0 3px var(--sel); }
.pr-c[aria-selected="true"] .card-img { box-shadow: 0 0 0 3px var(--accent); }
.pr-c b { display: block; margin-top: 8px; font-size: 14px; line-height: 1.25; }
.pr-c .pr-s { display: block; font-size: 13px; color: var(--ink-dim); }
.pr-c .pr-now { color: var(--accent); font-weight: 700; }
.pr-foil { display: inline-flex; align-items: center; gap: 7px; min-height: 32px; padding: 0 8px 0 4px; font-size: 13.5px; color: var(--ink-dim); cursor: pointer; }
.pr-foil:has(input:checked) { color: var(--ink); }
.pr-foils { display: flex; flex-wrap: wrap; }
.pr-foil input { width: 16px; height: 16px; margin: 0; accent-color: var(--accent); }
html.phone .pr-foil { min-height: 44px; }
.pr-dlg .m-foot { align-items: center; }
.pr-all { margin-right: auto; display: flex; align-items: center; gap: 8px; min-height: 44px; cursor: pointer; }
.pr-all input { width: 18px; height: 18px; accent-color: var(--accent); }
html.phone dialog.modal.pr-dlg { height: 100%; }
html.phone .pr-dlg .m-body { overflow: hidden; }
html.phone .pr-dlg .m-foot .btn { display: none; }
html.phone .pr-dlg .m-foot { padding-top: 4px; padding-bottom: calc(4px + var(--safe-b, 0px)); }
html.phone .pr-grid { grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)); gap: 8px 4px; }
html.phone .pr-tags { flex-wrap: nowrap; overflow-x: auto; scrollbar-width: none; margin-top: 8px; }
html.phone .pr-tags .btn { flex: none; min-height: 40px; }
html.phone .pr-top { gap: 8px; }
html.phone.landscape .pr-dlg .m-body h2 { min-height: 0; margin: 0 0 4px; padding-top: 8px; font-size: 17px; }
html.phone.landscape .pr-tags { display: none; }
html.phone.landscape .pr-dlg .m-foot { min-height: 0; padding-top: 0; padding-bottom: var(--safe-b, 0px); border: 0; }
html.phone.landscape .pr-all { min-height: 40px; }
html.phone.landscape .pr-grid { margin-top: 4px; }
html.phone.landscape .pr-top input[type=search] { min-height: 38px; height: 38px; }`;

// ------------------------------------------------------------------ what Scryfall adds, kept for a day
const KEEP = 'stackwise.img.prints.v3', DAY = 864e5, LIMIT = 4000;   // (stackwise.img.*: a cache, never mirrored: prefsync.js)
const seen = new Map();   // name -> {at, list}
try { for (const [k, v] of JSON.parse(localStorage.getItem(KEEP) || '[]')) seen.set(k, v); } catch { /* none */ }
function keep(name, list) {
  seen.delete(name); seen.set(name, { at: Date.now(), list });
  const out = []; let n = 0;
  for (const e of [...seen].reverse()) if ((n += e[1].list.length) <= LIMIT) out.unshift(e);
  try { localStorage.setItem(KEEP, JSON.stringify(out)); } catch { /* full: this session only */ }
}
/** All of Scryfall's printings of a card, page by page (175 a page; Forest has six): onPage(list so far). False = no connection. */
async function fromScryfall(name, onPage, alive) {
  const old = seen.get(name);
  if (old) { onPage(old.list); if (Date.now() - old.at < DAY) return true; }
  const list = [];
  for (let page = 1; alive(); page++) {
    const t = {}, j = await scryJson(`/cards/search?q=${encodeURIComponent(`!"${name}"`)}&unique=prints&order=released&include_variations=true&page=${page}`, t);
    if (!alive()) return true;
    if (!j) return !t.transient;
    for (const c of j.data || []) if (c.name === name || (c.card_faces || []).some(f => f.name === name.split(' // ')[0])) list.push(slim(c, name.split(' // ')[0]));
    if (!old) onPage(list);
    if (!j.has_more || page > 12) { onPage(list); keep(name, list); return true; }
  }
  return true;
}

// ------------------------------------------------------------------ the window
/**
 * Choose a printing. card = {name, set, number, finish}, copies = how many of it the deck line has.
 * Resolves {print, foil (its name, finish and print, or null), copies (0 = all), all (every saved deck too)}, or null when it is closed.
 */
export function openPrintings(card, copies = 1, { allDecks = true } = {}) {   // allDecks: false = no "Use for all my decks" (the Deck Builder's deck isn't saved yet)
  if (!document.getElementById('pr-css')) document.head.append(Object.assign(document.createElement('style'), { id: 'pr-css', textContent: CSS }));
  const phone = document.documentElement.classList.contains('phone');
  const d = h(`<dialog class="modal wide m-full pr-dlg" aria-labelledby="pr-title"><div class="pr-in">
    <div class="m-body"><h2 id="pr-title">${esc(card.name)}<small></small></h2>
      <div class="pr-top"><div class="search">${icon('search', 'sm')}<input type="search" placeholder="${phone ? 'Set or year' : 'Set or year, e.g. Commander Legends, CMR, 2020'}" aria-label="Search by set or year" autocomplete="off" spellcheck="false" enterkeyhint="search"></div>
        ${copies > 1 ? `<select class="pr-copies" aria-label="How many copies to change"><option value="0">All ${copies} copies</option>${Array.from({ length: copies - 1 }, (_, i) => `<option value="${i + 1}">${i + 1} ${i ? 'copies' : 'copy'}</option>`).join('')}</select>` : ''}</div>
      <div class="pr-tags" role="group" aria-label="Show only"></div>
      <p class="pr-note" role="status"></p>
      <div class="pr-grid" role="listbox" aria-label="Printings"><div class="row"><span class="spinner"></span></div></div></div>
    <div class="m-foot"><label class="pr-all"${allDecks ? '' : ' style="visibility:hidden"'}><input type="checkbox"> Use for all my decks</label><button type="button" class="btn" data-close>Cancel</button></div></div></dialog>`);
  const $ = s => d.querySelector(s), grid = $('.pr-grid'), q = $('input[type=search]'), note = $('.pr-note');
  let own = null, prints = [], unknown = 0, shown = [], tag = '', result = null, open = true, settled = false;

  const near = new IntersectionObserver(es => es.forEach(e => { e.target.inView = e.isIntersecting; if (e.isIntersecting) picture(e.target); }), { root: grid, rootMargin: '300px' });
  function picture(c) {
    if (c.asked) return;
    const p = c.print, put = u => {
      const box = c.querySelector('.card-img'), ph = box.querySelector('.art-ph');
      if (!u) { ph.classList.remove('skeleton'); return; }
      const img = Object.assign(new Image(), { alt: '', decoding: 'async' });
      img.onload = () => { img.classList.add('loaded'); box.classList.add('has-img'); };
      img.onerror = () => { img.remove(); ph.classList.remove('skeleton'); offline(); };
      img.src = u;
      box.append(img);
    };
    if (p.url) { c.asked = true; put(p.url); }
    else if (settled) { c.asked = true; exactUrl({ name: card.name, set: p.set, collectorNumber: p.number, art: p.art }).then(put); }   // else its address is on the way
  }
  const isNow = p => inDeck(p, card);
  const cells = new Map();   // set|number -> cell: a filter only hides and shows, pictures stay
  function cell(p) {
    const k = p.scry + '|' + p.number;
    let c = cells.get(k);
    if (!c) {
      c = h('<button type="button" class="pr-c" role="option" tabindex="-1"><span class="card-img"><span class="frame"><span class="t"></span><span class="art-ph skeleton"></span></span></span><b></b><span class="pr-s"></span><span class="pr-s pr-w"></span></button>');
      c.querySelector('.t').textContent = card.name;
      // Foil is only said, never drawn: one box for each kind of foil this card was made in; ticking it takes the card that way
      c.box = h('<div role="none"><div class="pr-foils" role="group"></div></div>');
      c.box.prepend(c);
      cells.set(k, c);
      near.observe(c);
    }
    c.print = p;
    c.setAttribute('aria-selected', String(isNow(p)));
    c.querySelector('b').textContent = p.setName;
    c.querySelector('.pr-s').textContent = [p.code, p.year, '#' + p.number].filter(Boolean).join(' · ');
    const on = foilOf(p, card), box = c.box.lastElementChild;
    box.setAttribute('aria-label', `Foil, ${p.setName} ${p.number}`);
    box.replaceChildren(...p.foils.map(f => {
      const l = h(`<label class="pr-foil"><input type="checkbox" tabindex="-1"${f === on ? ' checked' : ''}${!p.regular && p.foils.length === 1 ? ' disabled' : ''}><span>${esc(f.name)}</span></label>`);
      l.firstChild.addEventListener('change', e => choose(p, e.target.checked || !p.regular ? f : null));
      return l;
    }));
    const w = [...(p.tags || []).filter(t => t !== 'Foil only'), p.lang].filter(Boolean).join(' · ');
    c.querySelector('.pr-w').innerHTML = (isNow(p) ? '<span class="pr-now">In your deck</span>' + (w ? ' · ' : '') : '') + esc(w);
    if (c.inView) picture(c);
    return c.box;
  }
  const tabTo = (c, on) => { [c, ...c.box.querySelectorAll('input')].forEach(x => { x.tabIndex = on ? 0 : -1; }); };   // one card at a time with Tab, its foils after it
  function draw() {
    const all = searchPrints(prints, q.value, tag);
    // what the deck has now stands first until something is searched
    shown = q.value.trim() || tag ? all : [...all.filter(isNow), ...all.filter(p => !isNow(p))];
    const at = grid.scrollTop;
    grid.replaceChildren(...shown.map(cell));
    if (!shown.length) grid.append(h(`<div class="empty small" style="grid-column:1/-1">No printing matches “${esc(q.value.trim() || tag)}”.</div>`));
    else shown.forEach((p, i) => { tabTo(cells.get(p.scry + '|' + p.number), !i); });
    if (unknown && shown.length) grid.append(h(`<div class="pr-more">${unknown === 1 ? 'One newer printing is' : unknown + ' newer printings are'} not in the game yet.</div>`));
    grid.scrollTop = at;
  }
  function tags() {
    const have = TAGS.filter(t => t !== 'Foil only' && prints.some(p => (p.tags || []).includes(t)) && !prints.every(p => (p.tags || []).includes(t)));
    if (tag && !have.includes(tag)) tag = '';
    $('.pr-tags').innerHTML = have.map(t => `<button type="button" class="btn sm" data-tag="${esc(t)}" aria-pressed="${t === tag}">${esc(t)}</button>`).join('');
  }
  function offline() { note.textContent = 'No internet connection: pictures you have not seen before are missing. You can still choose.'; }
  function take(list) {
    ({ prints, unknown } = mergePrints(own.prints, list, own));
    const n = searchPrints(prints, '').length;
    $('h2 small').textContent = `${n} printing${n === 1 ? '' : 's'}`;
    tags(); draw();
  }
  const choose = (p, foil) => { result = { print: foil ? foil.print : p, foil, copies: +($('.pr-copies') || { value: 0 }).value, all: $('.pr-all input').checked }; d.close(); };

  grid.addEventListener('click', e => { const c = e.target.closest('.pr-c'); if (c) choose(c.print, foilOf(c.print, card)); });
  $('.pr-tags').addEventListener('click', e => { const b = e.target.closest('[data-tag]'); if (b) { tag = tag === b.dataset.tag ? '' : b.dataset.tag; tags(); grid.scrollTop = 0; draw(); $(`[data-tag="${b.dataset.tag}"]`)?.focus(); } });
  $('[data-close]').onclick = () => d.close();
  d.addEventListener('click', e => { if (e.target === d) d.close(); });
  const search = debounce(() => { if (open) { grid.scrollTop = 0; draw(); } }, 90);
  q.addEventListener('input', search);
  q.addEventListener('keydown', e => {
    if (e.key === 'Enter') { e.preventDefault(); if (own && (q.value.trim() || tag)) { draw(); if (shown[0]) choose(shown[0], foilOf(shown[0], card, q.value)); } }
    else if (e.key === 'ArrowDown') { e.preventDefault(); grid.querySelector('.pr-c')?.focus(); }
  });
  grid.addEventListener('keydown', e => {
    const all = [...grid.querySelectorAll('.pr-c')], i = all.indexOf(document.activeElement);
    if (i < 0) return;
    const cols = Math.max(1, getComputedStyle(grid).gridTemplateColumns.split(' ').length);
    const to = { ArrowRight: i + 1, ArrowLeft: i - 1, ArrowDown: i + cols, ArrowUp: i - cols, Home: 0, End: all.length - 1 }[e.key];
    if (to == null) return;
    e.preventDefault();
    if (e.key === 'ArrowUp' && to < 0) { q.focus(); return; }
    const c = all[Math.max(0, Math.min(all.length - 1, to))];
    tabTo(all[i], false); tabTo(c, true); c.focus();
  });
  const away = () => d.close();
  window.addEventListener('hashchange', away);
  document.body.append(d);
  d.showModal();
  if (phone) { d.tabIndex = -1; d.focus(); } else q.focus();   // on a phone the keyboard waits for a tap on the box

  (async () => {
    try {
      own = await get('/api/deck/printings?name=' + encodeURIComponent(card.name));
      if (!own || own.ok === false) throw new Error((own && own.error) || 'The printings could not be read. Try again.');
    } catch (e) { if (open) { grid.innerHTML = ''; note.textContent = e.message; } return; }
    if (!open) return;
    take([]);
    const on = await fromScryfall(own.name, take, () => open);
    if (!open) return;
    settled = true;
    if (!on) offline();
    cells.forEach(c => { if (c.inView) picture(c); });
  })();

  return new Promise(done => d.addEventListener('close', () => {
    open = false; near.disconnect(); window.removeEventListener('hashchange', away);
    setTimeout(() => d.remove(), 50);
    done(result);
  }, { once: true }));
}

// ------------------------------------------------------------------ into the deck
/**
 * "Change printing" for a card of the list in a deck editor (common/deckeditor.js). card = {name, set, number}.
 * saved = the deck file this list belongs to: {file(), base(), rebase(text)}, so a change to all decks does not look like someone else's.
 */
let busy = false;   // one at a time: a second Enter opened the window again before the first choice was in the list
export async function changePrinting(ed, card, saved = null) {
  if (busy) return;
  busy = true;
  try { await change(ed, card, saved); } finally { busy = false; }
}
async function change(ed, card, saved) {
  if (!ed.fresh()) await ed.check();
  const lines = ((ed.result && ed.result.lines) || []).filter(l => l.ok && l.name === card.name && (card.set == null || l.set === card.set && l.number === card.number && (l.finish || '') === (card.finish || '')));
  if (!lines.length) return;
  const was = ed.text(), now = { name: card.name, set: card.set ?? lines[0].set, number: card.number ?? lines[0].number, finish: (card.set == null ? lines[0] : card).finish || '' };
  const r = await openPrintings(now, lines.reduce((n, l) => n + (l.count || 1), 0));
  if (!r) return;
  const p = r.print, what = `${p.setName} (${p.code}) ${p.number}${r.foil ? ', ' + r.foil.name.toLowerCase() : ''}`, finish = r.foil ? r.foil.finish : '';
  if (p.lang) rememberForeign(p.scry, p.number);
  if (r.foil && r.foil.finish === 'foil' && r.foil.name !== 'Foil') rememberFoil(p.scry, p.number, r.foil.name);
  try {
    // also the one it has by itself: written down, a later version can't show another one
    const a0 = await post('/api/deck/printings/set', { text: was, lines: lines.map(l => l.line), code: p.code, number: p.number, copies: r.copies, finish });
    if (!a0 || a0.ok === false) throw new Error((a0 && a0.error) || 'That did not work. Try again.');
    if (ed.text() !== was) { toast('The list changed meanwhile. Choose the printing again.', 'bad'); return; }
    const text = a0.text;
    if (text === was && !r.all) return;
    const put = t => { if (ed.text() !== t) ed.replaceText(t); };
    if (!r.all) {
      put(text);
      toast(`${card.name}: ${what}.`, 'good', 5000, { label: 'Undo', run: () => { if (ed.text() === text) put(was); else toast('The list has other changes since.', 'bad'); } });
      return;
    }
    const file = saved && saved.file(), base = saved && saved.base(), held = !!file && await stillHolds(file, base);
    const a = await post('/api/deck/printings/all', { name: card.name, code: p.code, number: p.number, finish });
    if (!a || a.ok === false) throw new Error((a && a.error) || 'That did not work. Try again.');
    put(text);
    const refresh = async files => { for (const f of files) { const t = await api.deckFile(f).catch(() => null); if (t && !t.error) { deckReplaced(f, t.text); if (held && f === file) saved.rebase(t.text); } } };
    await refresh(a.changed);
    const n = a.changed.length;
    toast(`${card.name}: ${what}, in ${n === 1 ? 'one saved deck' : n + ' saved decks'}.${a.failed ? ` Not changed: ${a.failed.join(', ')}.` : ''}`, 'good', 5000, a.undo ? { label: 'Undo', run: async () => {
      const u = await post('/api/deck/printings/undo', { undo: a.undo });
      if (!u || u.ok === false) throw new Error((u && u.error) || 'That could not be undone.');
      if (ed.text() === text) put(was);
      await refresh(u.restored);
      if (u.kept.length) toast(`Changed since, so left as they are: ${u.kept.join(', ')}.`, '', 8000);
    } } : null);
  } catch (e) { toast(e.message, 'bad'); }
}
