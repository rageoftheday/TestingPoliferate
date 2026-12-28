// Proliferate: Your numbers (0.3.6): what the games you finished add up to. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { esc, h, icon, pips, timeAgo, errorNotice, isDeckFile } from '../common/ui.js';
import { numbers, record, recordWords, share, howLong, formStrip, plural, FEW } from '../common/numbers.js';
import { deckInfo, tileCards, preconCommanders, tileShort, tileBracket, bracketWords, ensureExtras } from '../common/decktile.js';
import { fillDeckMeta } from '../common/decksave.js';
import { cardImage } from '../common/images.js';
import { decks as deckList } from '../common/api.js';
import { preconTitle } from '../common/precons.js';
import { openInLab } from './home.js';

const SHOWN = 6;   // decks before "Show all"

export async function render(view) {
  let alive = true, days = 0, all = false, turn = 0;
  const here = () => alive && view.isConnected;
  view.classList.add('nb');
  view.innerHTML = `
    <div class="page-head"><div><div class="eyebrow">The games you finished</div><h1>Your numbers</h1></div>
      <div class="actions"><div class="seg" role="group" aria-label="Which games">
        <button type="button" data-days="0" aria-pressed="true">All time</button><button type="button" data-days="30" aria-pressed="false">Last 30 days</button></div></div></div>
    <div data-body aria-live="polite"><div class="nb-wait dim"><span class="spinner"></span> Adding up your games…</div></div>`;
  const body = view.querySelector('[data-body]'), seg = view.querySelector('.seg');
  seg.onclick = e => {
    const b = e.target.closest('[data-days]');
    if (!b || +b.dataset.days === days) return;
    days = +b.dataset.days; all = false;
    seg.querySelectorAll('button').forEach(x => x.setAttribute('aria-pressed', String(x === b)));
    load();
  };

  async function load() {
    const mine = ++turn;
    try {
      const n = await numbers(days);
      if (!here() || mine !== turn) return;
      seg.hidden = !n || !n.ever;
      if (!n || !n.games) empty(n); else draw(n);
    } catch (e) {
      if (!here() || mine !== turn) return;
      body.innerHTML = errorNotice(e, '<div style="margin-top:8px"><button type="button" class="btn sm">Try again</button></div>');
      body.querySelector('button').onclick = load;
    }
  }

  function empty(n) {
    body.innerHTML = `<section class="panel nb-empty"><span class="mode-ico" aria-hidden="true">${icon('crown', 'lg')}</span>
      <h2>${days ? 'No games in the last 30 days' : 'Your first game starts this page'}</h2>
      <p>${n && n.houseRules ? 'Games with banned cards allowed are not counted here. ' : ''}Finish a game and your wins, your best decks and how your games end show up here.</p>
      <a class="btn lg primary" href="#/play">${icon('play')} Play</a></section>`;
  }

  function draw(n) {
    const enough = n.games >= FEW, first = n.first && n.first.games >= FEW ? n.first : null;
    const facts = [
      n.minutes && [howLong(n.minutes.usual), 'a usual game', n.ownTurns ? `about ${plural(n.ownTurns, 'turn')} of your own` : ''],
      n.minutes && [howLong(n.minutes.total), 'at the table', `since ${new Date(n.since).toLocaleDateString(undefined, { month: 'long', day: 'numeric', ...(Date.now() - n.since > 300 * 864e5 ? { year: 'numeric' } : {}) })}`],
      first && [`${share(first)}%`, 'won when you go first', `${first.wins} of ${first.games} games`],
    ].filter(Boolean);
    const s = n.streak, now = s.n > 1 && s.result !== 'draw' ? `${s.n} ${s.result === 'win' ? 'wins' : 'losses'} in a row right now. ` : '';
    const best = n.bestStreak > 1 ? (s.result === 'win' && s.n === n.bestStreak ? 'That is your best run.' : `Your best run is ${n.bestStreak} wins.`) : '';
    body.innerHTML = `
      <section class="panel nb-top">
        <div class="nb-win">
          <div class="nb-big">${enough ? `${share(n)}<small>%</small>` : record(n)}</div>
          <div class="nb-winside"><b>${enough ? 'of your games won' : 'so far'}</b><span>${recordWords(n)}</span></div>
          ${enough ? `<div class="nb-bar" role="img" aria-label="You won ${share(n)} percent. An even share would be ${n.fair} percent."><i style="width:${share(n)}%"></i><u style="left:${n.fair}%"></u></div>
          <p>The white mark is an even share: ${n.fair}%.</p>` : '<p>Percentages start after five games.</p>'}
        </div>
        <div class="nb-form"><h2>${n.form.length > 1 ? `Your last ${n.form.length} games` : 'Your first game'}</h2>${formStrip(n.form)}<p>${now}${best}</p></div>
        <dl class="nb-facts">${facts.map(f => `<div><dt>${f[1]}</dt><dd>${f[0]}</dd><span>${f[2]}</span></div>`).join('')}</dl>
      </section>
      <div class="nb-two">
        <section class="panel nb-decks"><h2>Your decks</h2><div data-decks></div></section>
        <section class="panel nb-ends"><h2>How your games end</h2>${ways('When you win', n.won, n.wins)}${ways('When you lose', n.lost, n.losses, true)}${rival(n)}</section>
      </div>
      ${n.houseRules ? `<p class="tiny dim nb-foot">${plural(n.houseRules, 'game')} with banned cards allowed ${n.houseRules === 1 ? 'is' : 'are'} not counted.</p>` : ''}`;
    decks(n);
  }

  function ways(title, list, total, low) {
    if (!total) return '';
    return `<h3>${title}</h3><div class="nb-ways${low ? ' low' : ''}">${list.slice(0, 4).map(w => `<div title="${esc(w.by)}: ${w.n} of ${total}"><span>${esc(w.by)}</span><i><b style="width:${100 * w.n / total}%"></b></i><em>${w.n}</em></div>`).join('')}</div>`;
  }

  // Only when one of them stands out: a rival with one win says nothing yet
  function rival(n) {
    const [a, b] = n.rivals || [];
    if (!a || a.wins < 2 || b && b.wins === a.wins) return '';
    return `<p class="nb-rival">${icon('swords')}<span><b>${esc(a.name)}</b> beats you most: ${a.wins} of the ${n.losses} games you lost.</span></p>`;
  }

  function decks(n) {
    const box = body.querySelector('[data-decks]'), list = all ? n.decks : n.decks.slice(0, SHOWN);
    box.replaceChildren(...list.map(row));
    if (n.decks.length > SHOWN) {
      const more = h(`<button type="button" class="btn sm ghost nb-more" aria-expanded="${all}">${all ? 'Show fewer' : `Show all ${n.decks.length}`}</button>`);
      more.onclick = () => { all = !all; decks(n); body.querySelector('.nb-more').focus(); };
      box.append(more);
    }
    fillDeckMeta(list.map(d => d.file).filter(f => f && isDeckFile(f)), f => { const el = [...box.children].find(x => x._deck && x._deck.file === f); if (el) { picture(el); marks(el); } }, here);
  }

  function row(d) {
    const open = !!(d.file || d.precon), enough = d.games >= FEW;
    const el = h(`<${open ? 'button type="button"' : 'div'} class="nb-deck"${open ? ` title="Open ${esc(d.name)} in the Deck Lab"` : ''}>
      <span class="nb-pic" aria-hidden="true"></span>
      <span class="nb-name"><b>${esc(d.precon ? preconTitle(d.name) : d.name)}</b><small>${plural(d.games, 'game')} · ${timeAgo(d.lastAt)}</small></span>
      <span class="nb-track" aria-hidden="true"><i style="width:${share(d)}%"></i></span>
      <span class="nb-rec"><b aria-label="${esc(recordWords(d))}">${record(d)}</b><small>${enough ? share(d) + '%' : ''}</small></span></${open ? 'button' : 'div'}>`);
    el._deck = d;
    if (open) marks(el);
    if (open) el.onclick = () => openInLab(d.file ? { file: d.file } : { precon: d.precon, name: d.name });
    picture(el);
    return el;
  }
  /** 0.3.6 my-cards: the colors and the bracket, as on the deck's tile. */
  function marks(el) {
    const d = el._deck, key = d.file ? 'file:' + d.file : 'precon:' + d.precon, line = el.querySelector('.nb-name small');
    Promise.all([ensureExtras(), d.precon ? deckList().catch(() => null) : null]).then(([, all]) => {
      const b = tileShort(key), colors = d.file ? deckInfo({ file: d.file }).colors : (((all || {}).precons || []).find(p => p.name === d.precon) || {}).colors;
      if (colors && !line.querySelector('.pips')) line.prepend(h(`<span>${pips(colors)}</span>`), ' ');
      if (b && !line.querySelector('.nb-br')) line.append(h(`<span class="nb-br" title="Bracket ${esc(bracketWords(tileBracket(key)))}">${b}</span>`));
    });
  }
  async function picture(el) {
    const d = el._deck, info = d.file ? deckInfo({ file: d.file }) : { ...d };
    const name = d.precon ? (await preconCommanders(d.precon))[0] : tileCards(info).names[0];
    if (!name || !here()) return;
    const img = cardImage({ name, ...((info.pics || {})[name] || {}) }, { noPreview: true });
    img.style.setProperty('--w', '100%');
    el.querySelector('.nb-pic').replaceChildren(img);
  }

  const again = () => { if (here()) load(); };
  window.addEventListener('records-changed', again);
  await load();
  return () => { alive = false; window.removeEventListener('records-changed', again); };
}
