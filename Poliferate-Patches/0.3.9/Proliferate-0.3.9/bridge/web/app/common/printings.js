// Proliferate: "Change art": all printings of a card as pictures; one click puts that one into the deck, Previous and Next go
// through the whole deck card by card. The list comes from
// this PC (/api/deck/printings), so it is there without internet; Scryfall is asked only while the window is open, for the
// pictures (common/images.js: its pause between requests). Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { api, get, post } from './api.js';
import { h, esc, icon, glyph, toast, debounce } from './ui.js';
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
dialog.modal.pr-dlg .m-foot { display: grid; grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr); align-items: center; padding-top: 12px; padding-bottom: 14px; }
.pr-foot-l { min-width: 0; font-size: 13.5px; color: var(--accent); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.pr-nav { grid-column: 2; display: flex; align-items: center; gap: 10px; }
.pr-nav[hidden] { display: none; }
.pr-nav .btn { min-width: 112px; justify-content: center; }
.pr-prev .ico { transform: rotate(180deg); }
.pr-pos { min-width: 76px; text-align: center; font-size: 14px; color: var(--ink-dim); white-space: nowrap; font-variant-numeric: tabular-nums; }
.pr-done { grid-column: 3; justify-self: end; min-width: 96px; justify-content: center; }
.pr-wait { animation: pr-in .01s .3s both; }
@keyframes pr-in { from { opacity: 0; } }
.pr-all { color: var(--ink); display: flex; align-items: center; gap: 8px; min-height: 44px; cursor: pointer; }
.pr-all input { width: 18px; height: 18px; accent-color: var(--accent); }
html.phone dialog.modal.pr-dlg { height: 100%; }
html.phone .pr-dlg .m-body { overflow: hidden; }
html.phone dialog.modal.pr-dlg .m-foot { display: flex; padding-top: 8px; padding-bottom: calc(8px + var(--safe-b, 0px)); }
html.phone .pr-foot-l:not(:has(.pr-all)) { position: absolute; width: 1px; height: 1px; clip: rect(0 0 0 0); }
html.phone .pr-foot-l { flex: 1 1 100%; }
html.phone .pr-nav { flex: 1 1 auto; gap: 6px; }
html.phone dialog.modal.pr-dlg .m-foot .btn { flex: 1 1 auto; min-width: 0; min-height: 44px; padding: 6px 10px; }
html.phone dialog.modal.pr-dlg .m-foot .pr-done { flex: 0 1 auto; padding: 6px 18px; }
html.phone .pr-pos { min-width: 70px; font-size: 14px; }
html.phone .pr-grid { grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)); gap: 8px 4px; }
html.phone .pr-tags { flex-wrap: nowrap; overflow-x: auto; scrollbar-width: none; margin-top: 8px; }
html.phone .pr-tags .btn { flex: none; min-height: 40px; }
html.phone .pr-top { gap: 8px; }
html.phone.landscape .pr-dlg .m-body h2 { min-height: 0; margin: 0 0 4px; padding-top: 8px; font-size: 17px; }
html.phone.landscape .pr-tags { display: none; }
html.phone.landscape dialog.modal.pr-dlg .m-foot { flex-wrap: nowrap; min-height: 0; padding-top: 2px; padding-bottom: calc(2px + var(--safe-b, 0px)); border: 0; }
html.phone.landscape .pr-foot-l { flex: 1 1 0; }
html.phone.landscape .pr-all { min-height: 40px; }
html.phone.landscape dialog.modal.pr-dlg .m-foot .btn { min-height: 38px; }
html.phone.landscape .pr-grid { margin-top: 4px; }
html.phone.landscape .pr-top input[type=search] { min-height: 38px; height: 38px; }`;

// ------------------------------------------------------------------ what Scryfall adds, kept for a day
const KEEP = 'stackwise.img.prints.v3', DAY = 864e5, LIMIT = 4000;   // (stackwise.img.*: a cache, never mirrored: prefsync.js)
const AGAIN = [8000, 20000, 60000];   // a picture that didn't load is asked for again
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
 * Choose the art of the cards of a deck. list = [{name, set, number, finish, copies, guess: true = nobody chose this one yet, it is only what the page shows}], at = the card it opens with; Previous, Next
 * and the left and right keys go through the list. A picture that is clicked is taken at once and the window stays, until Done.
 * pick(card, {print, foil (its name, finish and print, or null), copies (0 = all), all (every saved deck too)}) puts it into the deck;
 * it may answer with {list, at} when the list is another one by then, and throws what the window should say.
 * Resolves with the number of cards that got another picture, when it is closed.
 */
export function openPrintings(list, at, { allDecks = true, pick }) {   // allDecks: false = no "Use for all my decks" (the Deck Builder's deck isn't saved yet)
  if (!document.getElementById('pr-css')) document.head.append(Object.assign(document.createElement('style'), { id: 'pr-css', textContent: CSS }));
  const phone = document.documentElement.classList.contains('phone');
  const d = h(`<dialog class="modal wide m-full pr-dlg" aria-labelledby="pr-title"><div class="pr-in">
    <div class="m-body"><h2 id="pr-title"><span></span><small></small></h2>
      <div class="pr-top"><div class="search">${icon('search', 'sm')}<input type="search" placeholder="${phone ? 'Set or year' : 'Set or year, e.g. Commander Legends, CMR, 2020'}" aria-label="Search by set or year" autocomplete="off" spellcheck="false" enterkeyhint="search"></div></div>
      <div class="pr-tags" role="group" aria-label="Show only"></div>
      <p class="pr-note" role="status"></p>
      <div class="pr-grid" role="listbox" aria-label="Art to choose from"></div></div>
    <div class="m-foot"><div class="pr-foot-l"${allDecks ? '' : ' role="status"'}>${allDecks ? '<label class="pr-all"><input type="checkbox"> Use for all my decks</label>' : ''}</div>
      <div class="pr-nav" role="group" aria-label="Cards of the deck"><button type="button" class="btn pr-prev" title="Previous card (left arrow key)" aria-label="Previous card">${icon('chev', 'sm')} Previous</button><span class="pr-pos" aria-live="polite"></span><button type="button" class="btn pr-next" title="Next card (right arrow key)" aria-label="Next card">Next ${icon('chev', 'sm')}</button></div>
      <button type="button" class="btn primary pr-done">Done</button></div></div></dialog>`);
  const $ = s => d.querySelector(s), grid = $('.pr-grid'), q = $('input[type=search]'), note = $('.pr-note'), all = $('.pr-all input');
  let card = null, first = null, own = null, prints = [], unknown = 0, shown = [], tag = '', open = true, settled = false, turn = 0, last = null;
  let busy = null;   // the picture that is on its way into the deck
  let missed = 0, answered = false, said = '';   // pictures in a row that didn't load, whether one ever did, and what was said about it
  const changed = new Set();

  const near = new IntersectionObserver(es => es.forEach(e => { e.target.inView = e.isIntersecting; if (e.isIntersecting) picture(e.target); }), { root: grid, rootMargin: '300px' });
  function picture(c) {
    if (c.asked) return;
    const p = c.print, put = u => {
      const box = c.querySelector('.card-img'), ph = box.querySelector('.art-ph');
      if (!u) { ph.classList.remove('skeleton'); return; }
      const img = Object.assign(new Image(), { alt: '', decoding: 'async' });
      img.onload = () => { img.classList.add('loaded'); box.classList.add('has-img'); missed = 0; answered = true; if (note.textContent === said) note.textContent = said = ''; };
      img.onerror = () => {
        img.remove(); ph.classList.remove('skeleton');
        if (++missed >= 3 || !answered) offline();   // one picture that is gone says nothing about the connection
        const n = c.again = (c.again || 0) + 1;
        if (n <= AGAIN.length) setTimeout(() => { if (open && c.isConnected) { c.asked = false; if (c.inView) picture(c); } }, AGAIN[n - 1]);
      };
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
    c.querySelector('.pr-w').innerHTML = (isNow(p) ? `<span class="pr-now">${card.guess ? 'Shown now' : 'In your deck'}</span>` + (w ? ' · ' : '') : '') + esc(w);
    if (c.inView) picture(c);
    return c.box;
  }
  const tabTo = (c, on) => { [c, ...c.box.querySelectorAll('input')].forEach(x => { x.tabIndex = on ? 0 : -1; }); };   // one card at a time with Tab, its foils after it
  function draw() {
    const all = searchPrints(prints, q.value, tag);
    // what the deck has now stands first until something is searched
    // (it keeps its place when another one is picked: nothing jumps under the pointer)
    const was = p => inDeck(p, first);
    shown = q.value.trim() || tag ? all : [...all.filter(was), ...all.filter(p => !was(p))];
    const at = grid.scrollTop;
    grid.replaceChildren(...shown.map(cell));
    if (!shown.length) grid.append(h(`<div class="empty small" style="grid-column:1/-1">No art matches “${esc(q.value.trim() || tag)}”.</div>`));
    else shown.forEach((p, i) => { tabTo(cells.get(p.scry + '|' + p.number), !i); });
    if (unknown && shown.length) grid.append(h(`<div class="pr-more">${unknown === 1 ? 'One newer version is' : unknown + ' newer versions are'} not in the game yet.</div>`));
    grid.scrollTop = at;
  }
  function tags() {
    const have = TAGS.filter(t => t !== 'Foil only' && prints.some(p => (p.tags || []).includes(t)) && !prints.every(p => (p.tags || []).includes(t)));
    if (tag && !have.includes(tag)) tag = '';
    $('.pr-tags').innerHTML = have.map(t => `<button type="button" class="btn sm" data-tag="${esc(t)}" aria-pressed="${t === tag}">${esc(t)}</button>`).join('');
  }
  /** Scryfall's pictures don't come. "No internet" is only said when this PC says so itself: on Dec 29, 2026 it was Scryfall's picture server that didn't answer. */
  function offline() {
    if (note.textContent && note.textContent !== said) return;   // something more important stands there
    note.textContent = said = (navigator.onLine === false ? 'No internet connection' : 'Scryfall, where the card pictures come from, is not answering') + ': pictures you have not seen before are missing. You can still choose.';
  }
  function take(list) {
    ({ prints, unknown } = mergePrints(own.prints, list, own));
    const n = searchPrints(prints, '').length;
    $('h2 small').textContent = n === 1 ? 'only one version' : `${n} versions`;
    tags(); draw();
  }
  /** Into the deck, at once. The mark is there before the answer, and goes back when it did not work. */
  async function choose(p, foil) {
    if (busy) return;
    const was = card, r = { print: foil ? foil.print : p, foil, copies: +($('.pr-copies') || { value: 0 }).value, all: !!all && all.checked };
    card = { ...card, set: r.print.set, number: r.print.number, finish: foil ? foil.finish : '', guess: false };
    note.textContent = '';
    draw();
    const to = $('.pr-next').disabled || $('.pr-nav').hidden ? $('.pr-done') : $('.pr-next');
    if (!phone || document.activeElement !== q) to.focus({ preventScroll: true });   // the arrow keys and Enter go on from here
    busy = pick(was, r);
    try {
      const now = await busy;
      if (now) { list = now.list; at = now.at; card = list[at] || card; } else list = list.map((x, i) => i === at ? card : x);
      changed.add(was.name); last = r;
      if (!allDecks) $('.pr-foot-l').textContent = `${foil ? foil.name + ': ' : ''}${p.setName} #${r.print.number} is in your deck.`;
      bar();
    } catch (e) { card = was; note.textContent = e.message; }
    busy = null;
    if (open) draw();
  }
  function bar() {
    const n = list.length, i = document.activeElement;
    $('.pr-nav').hidden = n < 2;
    $('.pr-pos').textContent = `${at + 1} of ${n}`;
    $('.pr-pos').append(h(`<span class="sr-only">: ${esc(card.name)}</span>`));
    $('.pr-prev').disabled = at < 1; $('.pr-next').disabled = at >= n - 1;
    if (i && i.disabled) (at < 1 && n > 1 ? $('.pr-next') : $('.pr-done')).focus({ preventScroll: true });
    $('.pr-copies')?.remove();
    const c = card.copies || 1;
    if (allDecks && c > 1) $('.pr-top').append(h(`<select class="pr-copies" aria-label="How many copies to change"><option value="0">All ${c} copies</option>${Array.from({ length: c - 1 }, (_, i) => `<option value="${i + 1}">${i + 1} ${i ? 'copies' : 'copy'}</option>`).join('')}</select>`));
  }
  async function go(by) {
    if (busy) await busy.catch(() => {});
    if (open && list[at + by]) { at += by; load(); }
  }

  grid.addEventListener('click', e => { const c = e.target.closest('.pr-c'); if (c) choose(c.print, foilOf(c.print, card)); });
  $('.pr-tags').addEventListener('click', e => { const b = e.target.closest('[data-tag]'); if (b) { tag = tag === b.dataset.tag ? '' : b.dataset.tag; tags(); grid.scrollTop = 0; draw(); $(`[data-tag="${b.dataset.tag}"]`)?.focus(); } });
  $('.pr-done').onclick = () => d.close();
  $('.pr-prev').onclick = () => go(-1);
  $('.pr-next').onclick = () => go(1);
  if (all) all.onchange = () => { if (all.checked && last && !busy) choose(last.print, last.foil); };   // ticked after the click: the picture of this card goes into the others too
  d.addEventListener('click', e => { if (e.target === d) d.close(); });
  const search = debounce(() => { if (open) { grid.scrollTop = 0; draw(); } }, 90);
  q.addEventListener('input', search);
  q.addEventListener('keydown', e => {
    if (e.key === 'Enter') { e.preventDefault(); if (own && !e.repeat && (q.value.trim() || tag)) { draw(); if (shown[0]) choose(shown[0], foilOf(shown[0], card, q.value)); } }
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
  d.addEventListener('keydown', e => {
    const t = e.target;
    if (e.defaultPrevented || e.altKey || e.ctrlKey || e.metaKey || e.shiftKey) return;
    if (e.key === 'Enter' && e.repeat) { e.preventDefault(); return; }   // a key held down doesn't run through the deck
    if (t.tagName === 'SELECT' || grid.contains(t)) return;
    if ((e.key === 'ArrowLeft' || e.key === 'ArrowRight') && !(t === q && q.value)) { e.preventDefault(); go(e.key === 'ArrowLeft' ? -1 : 1); }
    else if (e.key === 'ArrowDown' && t !== q) { e.preventDefault(); grid.querySelector('.pr-c')?.focus(); }
    else if (t !== q && /^[\p{L}\p{N}#]$/u.test(e.key)) q.focus();   // typing always searches
  });
  const away = () => d.close();
  window.addEventListener('hashchange', away);
  window.addEventListener('popstate', away);
  document.body.append(d);
  d.showModal();
  if (phone) { d.tabIndex = -1; d.focus(); } else q.focus();   // on a phone the keyboard waits for a tap on the box

  /** The card at this place of the list: its name at once, its pictures as they come. */
  async function load() {
    const my = ++turn, here = () => open && my === turn;
    card = first = list[at];
    own = null; prints = []; shown = []; unknown = 0; tag = ''; settled = false; last = null;
    q.value = ''; note.textContent = ''; if (all) all.checked = false; else $('.pr-foot-l').textContent = '';
    $('h2 span').textContent = card.name; $('h2 small').textContent = '';
    $('.pr-tags').innerHTML = '';
    near.disconnect(); cells.clear();
    grid.innerHTML = '<div class="row pr-wait"><span class="spinner"></span></div>'; grid.scrollTop = 0;
    bar();
    try {
      const got = await get('/api/deck/printings?name=' + encodeURIComponent(card.name));
      if (!here()) return;
      if (!got || got.ok === false) throw new Error((got && got.error) || 'The pictures of this card could not be read. Try again.');
      own = got;
    } catch (e) { if (here()) { grid.innerHTML = ''; note.textContent = e.message; } return; }
    take([]);
    if (my > 1) { await new Promise(r => setTimeout(r, 250)); if (!here()) return; }   // clicked on quickly: Scryfall is only asked for a card somebody looks at
    const on = await fromScryfall(own.name, l => { if (here()) take(l); }, here);
    if (!here()) return;
    settled = true;
    if (!on) offline();
    cells.forEach(c => { if (c.inView) picture(c); });
  }
  load();

  return new Promise(done => d.addEventListener('close', async () => {
    if (busy) await busy.catch(() => {});
    open = false; near.disconnect(); window.removeEventListener('hashchange', away); window.removeEventListener('popstate', away);
    setTimeout(() => d.remove(), 50);
    done(changed.size);
  }, { once: true }));
}

// ------------------------------------------------------------------ into the deck
/**
 * "Change art" in a deck editor (common/deckeditor.js), beginning with this card; null = the first one. card = {name, set, number, finish}.
 * saved = the deck file this list belongs to: {file(), base(), rebase(text)}, so a change to all decks does not look like someone else's.
 */
let busy = false;   // one at a time: a second Enter opened the window again before the first one was there
export async function changePrinting(ed, card, saved = null) {
  if (busy) return;
  busy = true;
  try { await change(ed, card, saved); } finally { busy = false; }
}
const same = (a, b) => a.name === b.name && a.set === b.set && a.number === b.number && (a.finish || '') === (b.finish || '');
/** The cards of the list, each version once, the commander first. */
export function artCards(ed) {
  const out = [], ok = ((ed.result && ed.result.lines) || []).filter(l => l.ok && l.set);
  for (const l of [...ok.filter(l => l.section === 'commander'), ...ok.filter(l => l.section !== 'commander')]) {
    const old = out.find(c => same(c, l));
    if (old) old.copies += l.count || 1; else out.push({ name: l.name, set: l.set, number: l.number, finish: l.finish || '', copies: l.count || 1 });
  }
  return out;
}
async function change(ed, card, saved) {
  if (!ed.fresh()) await ed.check();
  const list = artCards(ed), at = card ? list.findIndex(c => same(c, card)) : 0;
  if (at < 0 || !list.length) return;
  const start = ed.text(), all = [];   // all: what the server keeps to take back a change of every deck
  let mine = start, said = '';
  const put = async t => { if (ed.text() !== t) { ed.replaceText(t); await ed.check(); } };
  const refresh = async (files, held) => { for (const f of files) { const t = await api.deckFile(f).catch(() => null); if (t && !t.error) { deckReplaced(f, t.text); if (held && f === held) saved.rebase(t.text); } } };
  const holds = async () => { const file = saved && saved.file(); return file && await stillHolds(file, saved.base()) ? file : null; };
  const n = await openPrintings(list, at, { pick: async (c, r) => {
    const p = r.print, finish = r.foil ? r.foil.finish : '', was = ed.text();
    if (was !== mine) throw new Error('The list changed meanwhile. Close this window and open it again.');
    if (p.lang) rememberForeign(p.scry, p.number);
    if (r.foil && r.foil.finish === 'foil' && r.foil.name !== 'Foil') rememberFoil(p.scry, p.number, r.foil.name);
    const lines = ed.result.lines.filter(l => l.ok && same(l, c));
    // also the one it has by itself: written down, a later version can't show another one
    const a0 = await post('/api/deck/printings/set', { text: was, lines: lines.map(l => l.line), code: p.code, number: p.number, copies: r.copies, finish });
    if (!a0 || a0.ok === false) throw new Error((a0 && a0.error) || 'That did not work. Try again.');
    if (ed.text() !== was) throw new Error('The list changed meanwhile. Close this window and open it again.');
    said = `${c.name}: ${p.setName} (${p.code}) ${p.number}${r.foil ? ', ' + r.foil.name.toLowerCase() : ''}`;
    if (r.all) {
      const held = await holds(), a = await post('/api/deck/printings/all', { name: c.name, code: p.code, number: p.number, finish });
      if (!a || a.ok === false) throw new Error((a && a.error) || 'That did not work. Try again.');
      if (a.undo) all.push(a.undo);
      mine = a0.text; await put(mine);
      await refresh(a.changed, held);
      const m = a.changed.length;
      said += `, in ${m === 1 ? 'one saved deck' : m + ' saved decks'}`;
      if (a.failed && a.failed.length) said += `. Not changed: ${a.failed.join(', ')}`;
    } else { mine = a0.text; await put(mine); }
    // the same card in the new list: of some copies the others are what is left to choose for
    const now = artCards(ed), left = r.copies && r.copies < c.copies ? now.findIndex(x => same(x, c)) : -1;
    const to = left >= 0 ? left : now.findIndex(x => x.name === c.name && String(x.number) === String(p.number) && [p.set, p.code].includes(x.set) && (x.finish || '') === finish);
    return { list: now, at: to >= 0 ? to : Math.max(0, now.findIndex(x => x.name === c.name)) };
  } });
  if (mine === start && !all.length) return;
  toast(n > 1 ? `${n} cards have new art.` : said + '.', 'good', 5000, { label: 'Undo', run: async () => {
    const kept = new Set();
    for (const id of all.splice(0).reverse()) {
      const held = await holds(), u = await post('/api/deck/printings/undo', { undo: id });
      if (!u || u.ok === false) throw new Error((u && u.error) || 'That could not be undone.');
      await refresh(u.restored, held);
      u.kept.forEach(f => kept.add(f));
    }
    if (ed.text() === mine) await put(start); else toast('The list has other changes since.', 'bad');
    if (kept.size) toast(`Changed since, so left as they are: ${[...kept].join(', ')}.`, '', 8000);
  } });
}
