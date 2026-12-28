// Proliferate: searchable pick list (decks, precons). Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { esc, icon, pips } from './ui.js';
import { deckTile } from './decktile.js';

/**
 * makePicker(root, items, opts)
 *   items: [{value, label, colors?, sub?, note? (small, behind the name), find? (what else the search looks at), group?}]
 *     group: items with the same one come together under a heading ("2025 · 13"); they have to stand in order already
 *   opts: {selected, onPick(value, item), placeholder, maxHeight, label, empty,
 *     tiles: deck tiles with the commander's picture (items need precon, commanders), as in My decks: a choice stays marked, nothing folds,
 *     beside: html next to the search box}
 * Returns {set(value), value(), setItems(items)}.
 * 0.3.6 (owner: "it doesn't just pick the deck and then go back to a small format"): a choice folds the list to one row with
 * "Change"; the row opens it again, Esc folds it without a new choice.
 * Keyboard: type in the box, ArrowDown into the list, arrows move, Enter/Space picks.
 */
export function makePicker(root, items, opts = {}) {
  let selected = opts.selected ?? null, all = items;
  const tiles = !!opts.tiles && !document.documentElement.classList.contains('phone'), ITEM = tiles ? '.dtile-main' : '.list-item';
  root.innerHTML = `
    ${opts.beside ? '<div class="deck-filters">' : ''}<div class="search">${icon('search', 'sm')}<input type="search" placeholder="${esc(opts.placeholder || 'Search…')}" aria-label="${esc(opts.label || 'Search')}"></div>${opts.beside ? opts.beside + '<span class="dim small nowrap" data-count></span></div>' : ''}
    <div class="${tiles ? 'list cmd-grid dgrid' : 'list'}" role="listbox" aria-label="${esc(opts.label || 'Choices')}"${tiles ? '' : ` style="margin-top:10px;${opts.maxHeight ? 'max-height:' + opts.maxHeight + 'px' : ''}"`}></div>`;
  const input = root.querySelector('input');
  const list = root.querySelector('.list');

  const fold1 = s => String(s || '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();   // "lathril" and "Lathril", "eomer" and "Éomer"
  /** The items that have every word of the search. */
  const search = text => { const words = fold1(text).split(/\s+/).filter(Boolean); return words.length ? all.filter(i => { const t = fold1(`${i.label} ${i.sub || ''} ${i.find || ''}`); return words.every(w => t.includes(w)); }) : all; };
  const rowHtml = i => `<button type="button" class="list-item" role="option" data-v="${esc(i.value)}" aria-selected="${i.value === selected}">
        ${i.colors != null ? pips(i.colors) : ''}<span class="name">${esc(i.label)}${i.note ? ` <small>${esc(i.note)}</small>` : ''}</span>${i.sub ? `<span class="dim tiny nowrap">${esc(i.sub)}</span>` : ''}</button>`;
  const headHtml = (g, n) => `<div class="pick-group" role="presentation"><b>${esc(g)}</b><span>${n}</span></div>`;
  const rowsHtml = shown => { const n = new Map(); for (const i of shown) n.set(i.group, (n.get(i.group) || 0) + 1); let at; return shown.map(i => (i.group && i.group !== at ? headHtml(at = i.group, n.get(at)) : '') + rowHtml(i)).join(''); };
  const made = new Map();
  function tileOf(i) {
    if (!made.has(i.value)) {
      const t = deckTile({ precon: i.precon, name: i.label, colors: i.colors, commanders: i.commanders, note: i.note }, { option: true, manage: false, label: d => `${d.name}${i.note ? ', ' + i.note : ''}` });
      t.querySelector('.dtile-main').dataset.v = i.value;
      made.set(i.value, t);
    }
    const t = made.get(i.value);
    t.classList.toggle('sel', i.value === selected);
    t.querySelector('.dtile-main').setAttribute('aria-selected', String(i.value === selected));
    return t;
  }
  function drawTiles(shown) {
    const n = new Map(), out = []; let at;
    for (const i of shown) n.set(i.group, (n.get(i.group) || 0) + 1);
    for (const i of shown) { if (i.group && i.group !== at) { at = i.group; const d = document.createElement('div'); d.innerHTML = headHtml(at, n.get(at)); out.push(d.firstChild); } out.push(tileOf(i)); }
    list.replaceChildren(...out);
  }

  function draw() {
    const q = input.value.trim().toLowerCase();
    const shown = search(q), count = root.querySelector('[data-count]');
    if (count) count.textContent = `${shown.length} of ${opts.total || all.length}`;
    if (!shown.length) {
      list.innerHTML = `<div class="empty small" style="padding:20px">${esc(q ? `Nothing matches “${input.value}”.` : (opts.empty || 'Nothing here yet.'))}</div>`;
      return;
    }
    if (tiles) drawTiles(shown); else list.innerHTML = rowsHtml(shown);
  }
  input.addEventListener('input', draw);
  input.addEventListener('keydown', e => {
    if (e.key === 'ArrowDown') { e.preventDefault(); const f = list.querySelector(ITEM); f && f.focus(); }
    if (e.key === 'Enter') { e.preventDefault(); const f = list.querySelector(ITEM); f && f.click(); }
  });
  list.addEventListener('keydown', e => {
    const items = [...list.querySelectorAll(ITEM)];
    const i = items.indexOf(document.activeElement);
    if (tiles && i >= 0) {   // the rows of a group end where they end: up and down go to the nearest tile of the next row
      const step = { ArrowRight: 1, ArrowLeft: -1 }[e.key], down = e.key === 'ArrowDown', up = e.key === 'ArrowUp';
      if (!step && !down && !up) return;
      e.preventDefault();
      if (step) { items[i + step]?.focus(); return; }
      const box = x => x.getBoundingClientRect(), me = box(items[i]), row = items.filter(x => down ? box(x).top > me.top + 4 : box(x).top < me.top - 4);
      if (!row.length) { if (up) input.focus(); return; }
      const top = down ? Math.min(...row.map(x => box(x).top)) : Math.max(...row.map(x => box(x).top));
      row.filter(x => Math.abs(box(x).top - top) < 4).reduce((a, x) => Math.abs(box(x).left - me.left) < Math.abs(box(a).left - me.left) ? x : a).focus();
      return;
    }
    if (e.key === 'ArrowDown' && i < items.length - 1) { e.preventDefault(); items[i + 1].focus(); }
    if (e.key === 'ArrowUp') { e.preventDefault(); i > 0 ? items[i - 1].focus() : input.focus(); }
  });
  list.addEventListener('click', e => {
    const b = e.target.closest(ITEM);
    if (!b) return;
    selected = b.dataset.v;
    list.querySelectorAll(ITEM).forEach(x => { x.setAttribute('aria-selected', String(x === b)); if (tiles) x.closest('.dtile').classList.toggle('sel', x === b); });
    const byKey = e.detail === 0;
    fold(true); if (byKey && !tiles) field.focus();   // (the keyboard goes on from the row)
    paintField();   // 0.3.3: the narrow layout's row too: it kept the old name when the window was made narrow later
    opts.onPick && opts.onPick(selected, all.find(i => i.value === selected));
  });
  draw();
  const toChoice = () => { const s = list.querySelector('[aria-selected="true"]'); if (s) requestAnimationFrame(() => { list.scrollTop += s.getBoundingClientRect().top - list.getBoundingClientRect().top - 60; }); };
  function fold(on) {
    if (tiles) return;
    on = on && all.some(i => i.value === selected);   // (nothing chosen, or it is gone: the list stays)
    root.classList.toggle('pick-folded', on);
    if (on && input.value) { input.value = ''; draw(); }
  }
  root.addEventListener('keydown', e => { if (e.key === 'Escape' && !root.classList.contains('pick-folded') && all.some(i => i.value === selected)) { e.preventDefault(); e.stopPropagation(); fold(true); field.focus(); } });
  if (selected) toChoice();
  // R29 screens: on a phone the inline search + list (184 precons: a 14,000 px page, or a small box that trapped swipes)
  // is replaced by one row showing the choice; a tap opens a full-screen picker (search on top, the list fills the
  // screen). The row is hidden everywhere else (mobile.css), so the desktop keeps its inline list.
  const field = document.createElement('button');
  field.type = 'button';
  field.className = 'm-pick-field';
  field.setAttribute('aria-haspopup', 'dialog');
  const paintField = () => {
    const it = all.find(i => i.value === selected);
    field.innerHTML = it ? `${it.colors != null ? pips(it.colors) : ''}<span class="name">${esc(it.label)}</span><span class="m-pick-go" aria-hidden="true">Change</span>`
      : `<span class="name dim">${esc(opts.choose || `Choose… (${all.length})`)}</span><span class="m-pick-go" aria-hidden="true">${icon('search', 'sm')}</span>`;
    field.setAttribute('aria-label', `${opts.label || 'Choice'}: ${it ? it.label : 'none chosen'}. Tap to choose.`);
  };
  paintField();
  root.prepend(field);
  fold(true);
  field.addEventListener('click', () => {
    if (document.documentElement.classList.contains('phone')) { openFull(); return; }
    fold(false); toChoice();
    if (!document.documentElement.classList.contains('touch')) input.focus();
  });
  function openFull() {
    const d = document.createElement('dialog');
    d.className = 'modal wide m-full m-picker';
    d.setAttribute('aria-label', opts.label || 'Choose');
    d.innerHTML = `<form method="dialog"><div class="m-body"><h2>${esc(opts.label || 'Choose')}</h2>
      <div class="search">${icon('search', 'sm')}<input type="search" placeholder="${esc(opts.placeholder || 'Search…')}" aria-label="${esc(opts.label || 'Search')}" autocomplete="off" spellcheck="false"></div>
      <div class="list" role="listbox" aria-label="${esc(opts.label || 'Choices')}"></div></div></form>`;
    const q = d.querySelector('input'), box = d.querySelector('.list');
    const paint = () => {
      const t = q.value.trim().toLowerCase();
      const shown = search(t);
      box.innerHTML = shown.length ? rowsHtml(shown)
        : `<div class="empty small" style="padding:20px">${esc(t ? `Nothing matches “${q.value}”.` : (opts.empty || 'Nothing here yet.'))}</div>`;
    };
    q.addEventListener('input', paint);
    q.addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); box.querySelector('.list-item')?.click(); } });
    box.addEventListener('click', e => {
      const b = e.target.closest('.list-item');
      if (!b) return;
      selected = b.dataset.v;
      draw(); paintField(); fold(true);
      d.close();
      opts.onPick && opts.onPick(selected, all.find(i => i.value === selected));
    });
    d.addEventListener('close', () => setTimeout(() => d.remove(), 50));
    paint();
    document.body.append(d);
    d.showModal();
    d.tabIndex = -1; d.focus();   // no keyboard pop-up until the search box is tapped
    const s = box.querySelector('[aria-selected="true"]');
    if (s) requestAnimationFrame(() => s.scrollIntoView({ block: 'center' }));
  }
  return {
    value: () => selected,
    set: v => { const same = v === selected; selected = v; draw(); paintField(); if (!same || !all.some(i => i.value === v)) fold(true); },
    setItems: it => { all = it; draw(); paintField(); if (root.classList.contains('pick-folded')) fold(true); },
    /** Opens the list (a filter above it was used). */
    open: () => fold(false),
    /** Draws the list again: the brackets came. */
    redraw: () => { if (!tiles) draw(); },
    /** The choice in sight (the list was hidden when it was drawn). */
    show: toChoice,
    input,
  };
}
