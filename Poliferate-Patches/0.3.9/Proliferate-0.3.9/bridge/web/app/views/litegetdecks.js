// Proliferate, light version for phones: decks from the computer. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// #/getdecks, or #/getdecks?link=... when the phone's camera read the computer's QR code.
import { esc, icon, toast } from '../common/ui.js';
import { decks } from '../common/api.js';
import { getDecks } from '../common/decklink.js';
import { SITE } from '../common/litedecks.js';

export async function render(view, params = {}) {
  let alive = true;
  view.classList.add('lt', 'lt-get');
  view.innerHTML = `
    <header class="lt-head"><button type="button" class="lt-back" aria-label="Back">${icon('chev')}</button><h1>Bring decks</h1></header>
    <ol class="lt-steps"><li>Open Proliferate on your computer, on the same Wi-Fi as this phone.</li>
      <li>Go to <b>Deck Library</b> and press <b>Send to phone</b>.</li>
      <li>Point this phone’s camera at the picture there, or type the six letters here.</li></ol>
    <form class="lt-code"><input type="text" aria-label="The six letters" placeholder="ABC123" maxlength="7" autocomplete="off" autocapitalize="characters" autocorrect="off" spellcheck="false" enterkeyhint="go">
      <p class="lt-err" role="alert"></p><button type="submit" class="btn xl primary">Get my decks</button></form>
    <p class="lt-note">No Proliferate on your computer yet? It is free for PC and Mac at <b>${esc(SITE)}</b>.</p>`;
  const $ = s => view.querySelector(s), input = $('input'), btn = $('.btn'), err = $('.lt-err');
  $('.lt-back').onclick = () => window.proliferateBack();
  let going = false;
  const run = async what => {
    if (going) return;
    going = true; err.textContent = ''; btn.disabled = true; btn.innerHTML = '<span class="spinner"></span> Getting your decks…';
    try {
      const said = await getDecks(what);
      if (!said) return;   // (the player looked and said no)
      await decks(true).catch(() => {});
      if (!alive) return;
      toast(said, 'good');
      location.replace('#/decks');
    } catch (e) { if (alive) err.textContent = e.message; } finally { going = false; btn.disabled = false; btn.textContent = 'Get my decks'; }
  };
  $('form').onsubmit = e => {
    e.preventDefault();
    const code = input.value.replace(/[^a-z0-9]/gi, '').toUpperCase();
    if (code.length !== 6) { err.textContent = 'The code has six letters or numbers. Your computer shows it.'; input.focus(); return; }
    input.blur();
    run({ code });
  };
  input.oninput = () => { err.textContent = ''; };
  if (params.link) run({ link: params.link });
  return () => { alive = false; };
}
