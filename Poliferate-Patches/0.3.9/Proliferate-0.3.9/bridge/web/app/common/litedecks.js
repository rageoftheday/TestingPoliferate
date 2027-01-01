// Proliferate, light version for phones: the decks on this phone, as rows and as one choice. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { decks } from './api.js';
import { h, esc, icon, pips, isDeckFile, deckTitle } from './ui.js';
import { preconItems } from './precons.js';
import { deckInfo } from './decktile.js';
import { fillDeckMeta, deckMeta } from './decksave.js';
import { artInto } from './images.js';
import { recentDecks } from './store.js';

export const SITE = 'proliferatemtg.com';

/** Everything that can be played: {mine: [deck], ready: [deck]}; a deck = {id, file | precon, name, sub, colors, commander, cards, ok}. */
export async function allDecks(force = false) {
  const r = await decks(force);
  return { mine: (r.mine || []).filter(isDeckFile).map(mineDeck), ready: preconItems(r.precons || []).map(readyDeck), mtimes: r.mtimes || {} };
}
export function mineDeck(file) {
  const i = deckInfo({ file }), m = deckMeta(file), cmd = (i.commanders || []).filter(Boolean);
  return { id: 'file:' + file, file, name: deckTitle(file), commander: cmd[0] || '', sub: cmd.join(' and ') || (m && m.cards ? 'No commander' : ''), colors: i.colors,
    bad: !!m && m.cards != null && !cmd.length };
}
function readyDeck(p) {
  return { id: 'precon:' + p.precon, precon: p.precon, name: p.label, commander: p.commanders[0] || '', sub: p.commanders.join(' and '), colors: p.colors, year: p.group, find: `${p.label} ${p.find}`.toLowerCase() };
}
/** The commanders and colours of my own decks come one by one (each list is read once): onUpdate(file). */
export const learnDecks = (list, onUpdate, alive) => fillDeckMeta(list.map(d => d.file).filter(Boolean), onUpdate, alive);

/** The deck a new game starts with: the last one played, else my newest, else one of the newest ready-made ones. */
export function firstDeck({ mine, ready, mtimes }, last = '') {
  const all = [...mine, ...ready], by = id => all.find(d => d.id === id && !d.bad);
  if (by(last)) return by(last);
  for (const r of recentDecks()) { const d = by(r.file ? 'file:' + r.file : 'precon:' + r.precon); if (d) return d; }
  return mine.filter(d => !d.bad).sort((a, b) => (mtimes[b.file] || 0) - (mtimes[a.file] || 0))[0] || ready[Math.floor(Math.random() * Math.min(5, ready.length))] || null;
}

/** One deck as a row: its commander's picture, its name, the commander's name and the colours. */
export function deckRow(d, { on = false, end = '' } = {}) {
  const b = h(`<button type="button" class="lt-deck${on ? ' on' : ''}${d.bad ? ' bad' : ''}" data-id="${esc(d.id)}"${on ? ' aria-pressed="true"' : ''}>
    <span class="lt-art" aria-hidden="true"><span>${esc((d.name.trim()[0] || '?').toUpperCase())}</span></span>
    <span class="lt-dtxt"><b>${esc(d.name)}</b><small>${esc(d.bad ? 'No commander: open it on your computer' : d.sub || ' ')}</small></span>
    ${d.colors != null ? `<span class="lt-pips">${pips(d.colors)}</span>` : ''}${end}</button>`);
  art(b, d);
  return b;
}
const seen = typeof IntersectionObserver === 'function' ? new IntersectionObserver(l => { for (const e of l) if (e.isIntersecting) { seen.unobserve(e.target); e.target._art?.(); } }, { rootMargin: '200px' }) : null;
function art(row, d) {
  if (!d.commander) return;
  row._art = () => {
    const img = new Image();
    img.alt = ''; img.decoding = 'async'; img.draggable = false;
    row.querySelector('.lt-art').append(img);
    artInto(img, d.commander);
  };
  if (seen) seen.observe(row); else row._art();
}

/** The two lists on one page, with a search once there is more than a screenful. pick(deck) on a tap. */
export function deckList(box, data, { chosen = '', pick, empty = null }) {
  box.innerHTML = `<label class="lt-search">${icon('search', 'sm')}<input type="search" placeholder="Search decks" aria-label="Search decks" autocomplete="off" autocapitalize="off" spellcheck="false" enterkeyhint="search"></label>
    <section class="lt-mine"><h2>From your computer</h2><div></div></section>
    <section class="lt-ready"><h2>Ready to play</h2><div></div></section><p class="lt-none dim" hidden>No deck like that here.</p>`;
  const [mineBox, readyBox] = box.querySelectorAll('section > div'), q = box.querySelector('input');
  const row = d => { const r = deckRow(d, { on: d.id === chosen }); r.onclick = () => pick(d); return r; };
  const fill = () => {
    mineBox.replaceChildren(...data.mine.map(row));
    if (!data.mine.length && empty) mineBox.append(empty());
    box.querySelector('.lt-mine').hidden = !data.mine.length && !empty;
  };
  fill();
  readyBox.replaceChildren(...data.ready.map(row));
  const find = () => {
    const t = q.value.trim().toLowerCase(), has = d => !t || `${d.find || d.name} ${d.sub}`.toLowerCase().includes(t);
    let n = 0;
    for (const [list, el] of [[data.mine, mineBox], [data.ready, readyBox]]) {
      let k = 0;
      list.forEach((d, i) => { const e = el.children[i]; if (e) { e.hidden = !has(d); if (has(d)) k++; } });
      el.parentElement.hidden = t ? !k : el === mineBox && !data.mine.length && !empty;
      n += k;
    }
    box.querySelector('.lt-none').hidden = !t || n > 0;
  };
  q.oninput = find;
  q.onkeydown = e => { if (e.key === 'Enter') q.blur(); };
  return { fill: () => { fill(); find(); } };
}

/** A full page over the screen to choose one deck; resolves to the deck, or null (Back). */
export function chooseDeck(data, chosen) {
  return new Promise(done => {
    const dlg = h(`<dialog class="lt-page" aria-label="Choose a deck"><header class="lt-head"><button type="button" class="lt-back" aria-label="Back">${icon('chev')}</button><h1>Choose a deck</h1></header><div class="lt-scroll"></div></dialog>`);
    let got = null;
    document.body.append(dlg);
    const list = deckList(dlg.querySelector('.lt-scroll'), data, { chosen, pick: d => { if (d.bad) return; got = d; dlg.close(); } });
    dlg._fill = list.fill;
    dlg.querySelector('.lt-back').onclick = () => dlg.close();
    dlg.addEventListener('close', () => { dlg.remove(); done(got); });
    dlg.showModal();
    document.activeElement?.blur();
    dlg.querySelector('.on')?.scrollIntoView({ block: 'center' });
  });
}
