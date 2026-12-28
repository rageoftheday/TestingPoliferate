// Proliferate, light version for phones: Home. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { gameState, mountGame, startGame, lastWs } from '../common/game.js';
import { savedSeats } from '../common/lobby.js';
import { h, esc, icon, toast } from '../common/ui.js';
import { get, post } from '../common/api.js';

export async function render(view) {
  let alive = true;
  view.classList.add('lt', 'lt-home');
  view.innerHTML = `
    <a class="lt-gear" href="#/settings" aria-label="Settings">${icon('settings')}</a>
    <div class="lt-brand"><img class="lt-bloom" src="assets/brand/proliferate-bloom-symbol-color.svg" alt="">
      <img class="lt-word" src="assets/brand/proliferate-bloom-wordmark-gold.svg" alt="Proliferate"></div>
    <nav class="lt-menu" aria-label="Main">
      <a class="lt-go" href="#/play">${icon('play')}<span><b>Play vs AI</b><small>Against one to three AI players</small></span></a>
      <a class="lt-go" href="#/online">${icon('users')}<span><b>Join friends</b><small>With the link or code they sent you</small></span></a>
      <a class="lt-go" href="#/decks">${icon('decks')}<span><b>My decks</b><small>From your computer, or ready to play</small></span></a>
    </nav>`;
  const menu = view.querySelector('.lt-menu');
  const go = (title, sub, act) => {
    menu.querySelector('.lt-on')?.remove();
    const b = h(`<button type="button" class="lt-go lt-on">${icon('swords')}<span><b>${esc(title)}</b><small>${esc(sub)}</small></span></button>`);
    b.onclick = act;
    menu.prepend(b);
  };
  const look = async () => {
    const g = await gameState();
    if (!alive) return;
    if (g.kind === 'running' && !(g.out && !g.watch)) {
      const who = g.players.filter(p => !p.out && !(p.seat === 1 && !p.ai)).map(p => p.name || p);
      go('Continue', [g.turn ? `Turn ${g.turn}` : '', who.length ? `with ${who.join(', ')}` : ''].filter(Boolean).join(' · ') || 'Your game is waiting', () => mountGame(lastWs()));
    } else if (savedSeats().length) go('Continue', 'Back to your friend’s table', () => { location.hash = '#/online'; });
    else menu.querySelector('.lt-on')?.remove();
  };
  // Android closed the app in the middle of a game: said once, with the same decks one tap away
  const left = async () => {
    const l = (await get('/api/game/left').catch(() => null))?.left; if (!alive || !l) return;
    const done = () => { box.remove(); return post('/api/game/left', {}).catch(() => {}); };
    const box = h(`<div class="notice lt-left" role="status"><p>Your phone closed Proliferate while you were away, and your game${l.turn ? ` on turn ${esc(l.turn)}` : ''} with it.</p>
      <div class="row">${l.request ? '<button type="button" class="btn primary" data-again>Same decks again</button>' : ''}<button type="button" class="btn" data-ok>OK</button></div></div>`);
    box.querySelector('[data-ok]').onclick = done;
    const again = box.querySelector('[data-again]');
    if (again) again.onclick = async () => { again.disabled = true; try { if (await startGame(l.request)) await done(); else again.disabled = false; } catch (e) { again.disabled = false; toast(e.message || String(e), 'bad'); } };
    menu.before(box);
  };
  await Promise.race([Promise.all([look(), left()]), new Promise(r => setTimeout(r, 400))]);   // (the buttons don't move under a finger)
  return () => { alive = false; };
}
