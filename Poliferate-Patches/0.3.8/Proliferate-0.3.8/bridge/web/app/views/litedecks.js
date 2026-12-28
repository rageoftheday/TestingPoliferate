// Proliferate, light version for phones: My decks. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { h, esc, icon } from '../common/ui.js';
import { allDecks, mineDeck, learnDecks, deckList, deckRow, SITE } from '../common/litedecks.js';
import { deleteDeckFlow } from '../common/decksave.js';

export async function render(view) {
  let alive = true, data = null, list = null;
  view.classList.add('lt', 'lt-decks');
  view.innerHTML = `
    <header class="lt-head"><button type="button" class="lt-back" aria-label="Back">${icon('chev')}</button><h1>My decks</h1>
      <button type="button" class="btn lt-bring" hidden>${icon('plus', 'sm')} Bring decks</button></header>
    <div class="lt-list"><p class="lt-note"><span class="spinner"></span> Getting your decks…</p></div>`;
  const $ = s => view.querySelector(s);
  $('.lt-back').onclick = () => window.proliferateBack();
  const bring = () => { location.hash = '#/getdecks'; };
  $('.lt-bring').onclick = bring;
  /** No decks from the computer yet: what this is for, and where the app is. */
  const card = () => {
    const c = h(`<div class="lt-card"><b>Your own decks, on the go</b>
      <p>Build decks in the free Proliferate app for PC or Mac, then bring them here. You find it at <b>${esc(SITE)}</b>.</p>
      <button type="button" class="btn">${icon('plus', 'sm')} Bring decks here</button></div>`);
    c.querySelector('button').onclick = bring;
    return c;
  };
  async function load(force = false) {
    try { data = await allDecks(force); } catch (e) {
      if (!alive) return;
      $('.lt-list').innerHTML = `<div class="lt-card"><b>Your decks did not load</b><p>${esc(e.message)}</p><button type="button" class="btn">Try again</button></div>`;
      $('.lt-list button').onclick = () => load(true);
      return;
    }
    if (!alive) return;
    $('.lt-bring').hidden = !data.mine.length;
    list = deckList($('.lt-list'), data, { pick: open, empty: card });
    learnDecks(data.mine, f => { const i = data.mine.findIndex(d => d.file === f); if (i >= 0) { data.mine[i] = mineDeck(f); if (alive) list.fill(); } }, () => alive);
  }
  /** One deck: play it, or take it off this phone. */
  function open(d) {
    const dlg = h(`<dialog class="lt-sheet" aria-label="${esc(d.name)}"><div class="lt-sheetrow"></div>
      ${d.bad ? '<p class="lt-note">This deck has no commander, so it can’t be played yet. Choose one on your computer, then bring it here again.</p>' : `<button type="button" class="btn xl primary" data-play>${icon('play')} Play this deck</button>`}
      <div class="lt-two">${d.file ? `<button type="button" class="btn lg" data-off>${icon('trash', 'sm')} Delete</button>` : ''}<button type="button" class="btn lg" data-close>Close</button></div></dialog>`);
    const row = deckRow(d); row.disabled = true; dlg.querySelector('.lt-sheetrow').append(row);
    dlg.addEventListener('click', e => { if (e.target === dlg || e.target.closest('[data-close]')) dlg.close(); });
    dlg.addEventListener('close', () => dlg.remove());
    dlg.querySelector('[data-play]')?.addEventListener('click', () => { dlg.close(); location.hash = '#/play?deck=' + encodeURIComponent(d.id); });
    dlg.querySelector('[data-off]')?.addEventListener('click', async () => { dlg.close(); if (await deleteDeckFlow(d.file) && alive) load(true); });
    document.body.append(dlg);
    dlg.showModal();
    document.activeElement?.blur();
  }
  const back = e => { if (e.detail?.kind === 'restore') load(true); };   // Undo
  window.addEventListener('decks-changed', back);
  load();
  return () => { alive = false; window.removeEventListener('decks-changed', back); document.querySelector('dialog.lt-sheet')?.close(); };
}
