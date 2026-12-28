// Proliferate: the filters above a list of decks (Play and the Deck Library): colors, Commander or not. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { deckMeta } from './decksave.js';

const COLOURS = { W: 'White', U: 'Blue', B: 'Black', R: 'Red', G: 'Green' };
/** Colour pip toggles (W U B R G): a deck shows when it has every colour that is switched on. */
export function colourFilter() {
  return `<div class="pip-filter" role="group" aria-label="Filter by color">${Object.entries(COLOURS).map(([c, n]) =>
    `<button type="button" class="pip ${c}" data-col="${c}" aria-pressed="false" title="Only decks with ${n.toLowerCase()}">${c}</button>`).join('')}</div>`;
}
export function wireColourFilter(root, onChange) {
  const want = new Set();
  root.querySelectorAll('[data-col]').forEach(b => b.onclick = () => {
    const c = b.dataset.col;
    if (want.has(c)) want.delete(c); else want.add(c);
    b.setAttribute('aria-pressed', String(want.has(c)));
    onChange(want);
  });
  return want;
}
export const kindFilter = () => '<div class="seg" role="group" aria-label="Deck kind"><button type="button" data-kind="all" aria-pressed="true">All</button><button type="button" data-kind="cmd">Commander</button><button type="button" data-kind="other">Other</button></div>';

/** Both filters of root; returns passes(file). */
export function wireDeckFilters(root, onChange) {
  let kind = 'all';
  const want = wireColourFilter(root, onChange);
  root.querySelectorAll('[data-kind]').forEach(b => b.onclick = () => {
    kind = b.dataset.kind;
    root.querySelectorAll('[data-kind]').forEach(x => x.setAttribute('aria-pressed', String(x === b)));
    onChange();
  });
  return f => {
    const m = deckMeta(f) || {};
    if (kind === 'cmd' && !m.commander) return false;
    if (kind === 'other' && m.commander) return false;
    return !want.size || (m.colors != null && [...want].every(c => m.colors.includes(c)));
  };
}
