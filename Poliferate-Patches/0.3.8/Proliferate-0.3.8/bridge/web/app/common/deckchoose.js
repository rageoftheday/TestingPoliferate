// Proliferate: the deck for a friend's game: my decks and the ready-made ones as cards, or a pasted list (views/online.js). Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { h, esc, icon, deckTitle } from './ui.js';
import { deckTile } from './decktile.js';
import { preconItems } from './precons.js';
import { onlyLink, LINK_HELP } from './pastelist.js';

/** A window. files = my deck files, precons = /api/decks precons, selected = "file:..." or "precon:...". Resolves with such a value, or null. */
export function chooseDeck({ files, precons, selected }) {
  return new Promise(done => {
    const d = h(`<dialog class="modal wide m-full dk-dlg" aria-label="Choose your deck"><form method="dialog">
      <div class="m-body"><h2>Choose your deck</h2>
        <div class="row dk-top"><div class="seg" role="group" aria-label="Which decks"><button type="button" data-k="mine">My decks</button><button type="button" data-k="pre">Ready-made decks</button></div>
          <div class="search">${icon('search', 'sm')}<input type="search" placeholder="Search…" aria-label="Search the decks" autocomplete="off" spellcheck="false"></div></div>
        <div class="dgrid dk-grid" role="listbox" aria-label="Decks"></div></div>
      <div class="m-foot"><button class="btn">Cancel</button></div></form></dialog>`);
    const grid = d.querySelector('.dk-grid'), q = d.querySelector('input'), plain = s => String(s || '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
    const all = { mine: files.map(f => ({ value: 'file:' + f, find: deckTitle(f), tile: f })), pre: preconItems(precons, 'precon:').map(i => ({ value: i.value, find: `${i.label} ${i.find}`, tile: { precon: i.precon, name: i.label, colors: i.colors, commanders: i.commanders, note: i.note } })) };
    const tiles = new Map();
    let kind = String(selected || '').startsWith('precon:') || !files.length ? 'pre' : 'mine', picked = null;
    const tileOf = i => {
      if (!tiles.has(i.value)) {
        const t = deckTile(i.tile, { option: true, manage: false, selected: i.value === selected });
        t.querySelector('.dtile-main').onclick = () => { picked = i.value; d.close(); };
        tiles.set(i.value, t);
      }
      return tiles.get(i.value);
    };
    const draw = () => {
      const words = plain(q.value).split(/\s+/).filter(Boolean), shown = all[kind].filter(i => words.every(w => plain(i.find).includes(w)));
      d.querySelectorAll('[data-k]').forEach(b => b.setAttribute('aria-pressed', String(b.dataset.k === kind)));
      if (shown.length) grid.replaceChildren(...shown.map(tileOf));
      else grid.innerHTML = `<p class="small dim">${q.value.trim() ? `Nothing matches “${esc(q.value.trim())}”.` : 'You have no saved decks yet. Take a ready-made one, or paste a list.'}</p>`;
    };
    d.querySelectorAll('[data-k]').forEach(b => { b.onclick = () => { kind = b.dataset.k; draw(); grid.scrollTop = 0; }; });
    q.oninput = draw;
    q.onkeydown = e => { if (e.key === 'Enter') { e.preventDefault(); if (q.value.trim()) grid.querySelector('.dtile-main')?.click(); } };
    d.addEventListener('close', () => { done(picked); setTimeout(() => d.remove(), 50); });
    draw(); document.body.append(d); d.showModal();
    d.tabIndex = -1; d.focus();   // (no keyboard pop-up on a phone)
    const at = grid.querySelector('.dtile.sel'); if (at) requestAnimationFrame(() => at.scrollIntoView({ block: 'center' }));
  });
}

/** A window for a list copied from another site or program. Resolves with its text, or null. */
export function pasteDeck(text = '') {
  return new Promise(done => {
    const d = h(`<dialog class="modal wide dk-dlg" aria-label="Paste a list"><form method="dialog">
      <div class="m-body"><h2>Paste a list</h2><p class="small dim">From Moxfield, Archidekt, Arena or MTGO. Put your commander under the word "Commander".</p>
        <textarea spellcheck="false" aria-label="Your deck list" placeholder="Commander&#10;1 Lathril, Blade of the Elves&#10;&#10;Deck&#10;1 Llanowar Elves&#10;..."></textarea><div data-say></div></div>
      <div class="m-foot"><button class="btn">Cancel</button><button type="button" class="btn primary" data-use>Use this list</button></div></form></dialog>`);
    const t = d.querySelector('textarea'); let out = null;
    t.value = text;
    d.querySelector('[data-use]').onclick = () => {
      const why = !t.value.trim() ? 'Paste a deck list first.' : onlyLink(t.value) ? LINK_HELP : '';
      if (why) { d.querySelector('[data-say]').innerHTML = `<div class="notice bad" style="margin-top:10px"><div>${esc(why)}</div></div>`; return; }
      out = t.value; d.close();
    };
    d.addEventListener('close', () => { done(out); setTimeout(() => d.remove(), 50); });
    document.body.append(d); d.showModal(); t.focus();
  });
}
