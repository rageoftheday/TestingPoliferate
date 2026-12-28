// Proliferate, light version for phones: Play vs AI. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// Everything is chosen already: Home, "Play vs AI", "Start". Commander, against ready-made decks.
import { startGame } from '../common/game.js';
import { AI_NAMES, readJson, writeJson, pushRecent } from '../common/store.js';
import { api } from '../common/api.js';
import { esc, icon } from '../common/ui.js';
import { allDecks, mineDeck, learnDecks, firstDeck, deckRow, chooseDeck } from '../common/litedecks.js';

const KEY = 'lite.play';   // {deck, rivals, strong}

export async function render(view, params = {}) {
  let alive = true, data = null, deck = null;
  const st = { rivals: 3, strong: false, ...(readJson(KEY, null) || {}) };
  if (![1, 2, 3].includes(st.rivals)) st.rivals = 3;
  const keep = () => writeJson(KEY, { deck: st.deck, rivals: st.rivals, strong: st.strong });
  view.classList.add('lt', 'lt-play');
  view.innerHTML = `
    <header class="lt-head"><button type="button" class="lt-back" aria-label="Back">${icon('chev')}</button><h1>Play vs AI</h1></header>
    <div class="lt-form">
      <section><h2>Your deck</h2><div class="lt-mydeck"><div class="lt-deck lt-wait"><span class="spinner"></span> <span>Getting your decks…</span></div></div></section>
      <section><h2 id="ltN">Opponents</h2><div class="lt-seg" role="group" aria-labelledby="ltN">${[1, 2, 3].map(n => `<button type="button" data-n="${n}">${n}</button>`).join('')}</div></section>
      <section><h2 id="ltS">How strong</h2><div class="lt-seg" role="group" aria-labelledby="ltS"><button type="button" data-s="">Normal</button><button type="button" data-s="1">Strong</button></div>
        <p class="lt-note" id="ltAbout"></p></section>
    </div>
    <footer class="lt-foot"><p class="lt-err" role="alert"></p><button type="button" class="btn xl primary lt-start" disabled>${icon('swords')} Start</button></footer>`;
  const $ = s => view.querySelector(s), start = $('.lt-start'), err = $('.lt-err');
  $('.lt-back').onclick = () => window.proliferateBack();
  const draw = () => {
    for (const b of view.querySelectorAll('[data-n]')) b.setAttribute('aria-pressed', String(+b.dataset.n === st.rivals));
    for (const b of view.querySelectorAll('[data-s]')) b.setAttribute('aria-pressed', String(!!b.dataset.s === st.strong));
    $('#ltAbout').textContent = st.strong ? 'Looks further ahead. Its turns can take longer.' : 'A good game at a quick pace.';
  };
  for (const b of view.querySelectorAll('[data-n]')) b.onclick = () => { st.rivals = +b.dataset.n; keep(); draw(); };
  for (const b of view.querySelectorAll('[data-s]')) b.onclick = () => { st.strong = !!b.dataset.s; keep(); draw(); };
  draw();
  const drawDeck = () => {
    if (!deck) { $('.lt-mydeck').innerHTML = '<p class="lt-note">No deck is on this phone yet.</p>'; return; }
    const row = deckRow(deck, { end: '<span class="lt-change">Change</span>' });
    row.setAttribute('aria-label', `Your deck: ${deck.name}. Change it`);
    row.onclick = async () => {
      const got = await chooseDeck(data, deck.id);
      if (got && alive) { deck = got; st.deck = got.id; err.textContent = ''; keep(); drawDeck(); }
    };
    $('.lt-mydeck').replaceChildren(row);
  };
  const load = async () => {
    err.textContent = '';
    try { data = await allDecks(); } catch (e) {
      if (!alive) return;
      $('.lt-mydeck').innerHTML = `<button type="button" class="lt-deck lt-wait">${icon('warn')} <span>Your decks did not load. Tap to try again.</span></button>`;
      $('.lt-mydeck button').onclick = load;
      return;
    }
    if (!alive) return;
    deck = firstDeck(data, params.deck || st.deck);
    drawDeck();
    start.disabled = !deck;
    learnDecks(data.mine, f => {
      const i = data.mine.findIndex(d => d.file === f);
      if (i >= 0) data.mine[i] = mineDeck(f);
      if (deck && deck.file === f && alive) { deck = data.mine[i]; if (deck.bad) deck = firstDeck(data); drawDeck(); }
      document.querySelector('dialog.lt-page')?._fill?.();
    }, () => alive);
  };
  load();

  let going = false;
  start.onclick = async () => {
    if (going || !deck) return;
    going = true; err.textContent = '';
    const label = start.innerHTML;
    start.disabled = true; start.innerHTML = '<span class="spinner"></span> Shuffling…';
    try {
      let mine = { precon: deck.precon };
      if (deck.file) {
        const f = await api.deckFile(deck.file);
        if (!f || f.error || !f.text) throw new Error('This deck could not be read. Bring it over from your computer again.');
        const r = await api.check(f.text, 'commander', f.commanders || []);
        if (!(r.commanders || []).length) throw new Error('This deck has no commander. Choose one on your computer, then bring it here again.');
        if (!r.ok) throw new Error('This deck breaks a rule of Commander. Open it on your computer to see which one, or play another deck.');
        mine = { file: deck.file };
      }
      const opponents = AI_NAMES.slice(0, st.rivals).map(name => ({ name, deck: { random: true }, style: 'Default' }));
      const g = await startGame({ format: 'commander', you: { name: 'You', deck: mine }, opponents, seed: null, strongAi: st.strong });
      if (!g) return;
      st.deck = deck.id; keep();
      pushRecent({ file: deck.file, precon: deck.precon, name: deck.name, format: 'commander', commander: deck.commander, colors: deck.colors });
    } catch (e) { if (alive) err.textContent = e.message; } finally {
      going = false; start.disabled = !deck; start.innerHTML = label;
    }
  };
  return () => { alive = false; document.querySelector('dialog.lt-page')?.close(); };
}
