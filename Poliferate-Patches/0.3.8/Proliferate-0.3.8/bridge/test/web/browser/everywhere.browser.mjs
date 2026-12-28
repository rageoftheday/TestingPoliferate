// The same things look the same on every page: precons by year with their commander, the filters of Play and the Library, choices that
// stand apart, the brackets' words, Settings in columns. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   CHANNEL=chrome node bridge/test/web/browser/everywhere.browser.mjs [case]
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, go, read, root, ORIGIN } from './fake.mjs';
let passed = 0, failed = 0; const only = process.argv.slice(2);
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const precons = [
  { name: 'Abzan Armor [TDC] [2025]', colors: 'WBG', commanders: ['Felothar the Steadfast'], set: 'Tarkir: Dragonstorm Commander' },
  { name: 'Adaptive Enchantment [C18] [2018]', colors: 'WUG', commanders: ['Estrid, the Masked'], set: 'Commander 2018' },
  { name: 'First Flight [SCD] [2022]', colors: 'WU', commanders: ['Isperia, Supreme Judge'], set: 'Starter Commander Decks' },
  { name: 'Jeskai Striker [TDC] [2025]', colors: 'WUR', commanders: ['Shiko and Narset, Unified'], set: 'Tarkir: Dragonstorm Commander' }];
const cards = (name, n = 99) => `Commander\n1 ${name}\nDeck\n${n} Mountain`;
function server(more = {}) {
  const s = fakeServer({ decks: { 'Krenko.txt': cards('Krenko, Mob Boss'), 'Sixty.txt': '4 Opt\n56 Island' }, ...more }), base = s.answer;
  const brief = { bracket: 2, name: 'Battlecruiser', gc: 0, applies: true, rules: 'x' };
  s.answer = r => {
    const p = new URL(r.request().url()).pathname;
    const o = { '/api/decks': { ready: true, mine: Object.keys(s.decks), precons, mtimes: {} }, '/api/bracket/decks': { ready: true, decks: { 'Krenko.txt': brief } },
      '/api/bracket/precons': { ready: true, precons: Object.fromEntries(precons.map(x => [x.name, brief])) } }[p];
    return o ? r.fulfill({ json: { ok: true, ...o } }).catch(() => {}) : base(r);
  };
  return s;
}
const heads = l => l.locator('.pick-group').evaluateAll(x => x.map(e => [e.querySelector('b').textContent, e.querySelector('span').textContent]));
const names = l => l.locator('.dtile-name').allInnerTexts();
const cases = {
  async friends(b) {
    const s = server(), base = s.answer;
    s.answer = r => { const j = { '/api/status': { ready: true, status: 'idle', platform: 'desktop', os: 'windows', online: true }, '/api/online/info': { ok: true, ready: true, relayDefault: 'wss://relay.example', lanPort: 7780, addresses: [] }, '/api/online/lobby': { ok: true, hosting: false } }[new URL(r.request().url()).pathname]; return j ? r.fulfill({ json: j }) : base(r); };
    const { page: p, close } = await b.open(s, { hash: '#/online' }); await sleep(600);
    await p.evaluate(() => { document.querySelector('#frMore') || document.querySelector('#olUp').click(); document.querySelector('[data-tab="host"]').click(); }); await p.waitForSelector('#olDeck');
    eq('Play with friends: precons by year, plain names, the bracket', await p.locator('#olDeck optgroup').evaluateAll(l => l.map(g => g.label + ': ' + [...g.children].map(o => o.text).join(', '))),
      ['My decks: Krenko (B2), Sixty', 'Precons, 2025: Abzan Armor (B2), Jeskai Striker (B2)', 'Precons, 2022: First Flight (B2)', 'Precons, 2018: Adaptive Enchantment (B2)']);
    await p.selectOption('#olDeck', 'precon:First Flight [SCD] [2022]'); await p.evaluate(() => { document.querySelector('#frMore') || document.querySelector('#olUp').click(); document.querySelector('[data-tab="join"]').click(); }); await sleep(200); await p.evaluate(() => { document.querySelector('#frMore') || document.querySelector('#olUp').click(); document.querySelector('[data-tab="host"]').click(); }); await sleep(400);
    eq('the choice stays, by its full name', await p.locator('#olDeck').inputValue(), 'precon:First Flight [SCD] [2022]');
    await close();
  },
  async precons(b) {
    const s = server(), { page: p, close } = await b.open(s, { hash: '#/play' });
    await p.locator('[data-you="precon"]').click(); await sleep(900);
    const pane = p.locator('[data-pane="precon"]'), q = pane.locator('input[type=search]');
    eq('by year, the newest first', await heads(pane), [['2025', '2'], ['2022', '1'], ['2018', '1']]);
    eq('plain names', await names(pane), ['Abzan Armor', 'Jeskai Striker', 'First Flight', 'Adaptive Enchantment']);
    eq('the commander\'s picture, the set', await pane.locator('.dtile').first().evaluate(t => [JSON.parse(t.querySelector('.dtile-art').dataset.cards), t.querySelector('.dtile-own').textContent]), [['Felothar the Steadfast'], 'Tarkir: Dragonstorm']);
    await q.fill('isperia'); eq('found by its commander', await names(pane), ['First Flight']);
    await q.fill('dragonstorm jeskai'); eq('by its set and a word of the name', await names(pane), ['Jeskai Striker']);
    await q.fill('2018'); eq('by the year', await names(pane), ['Adaptive Enchantment']);
    await q.fill(''); await pane.locator('[data-col="U"]').click();
    eq('blue ones', [await names(pane), await pane.locator('[data-count]').innerText()], [['Jeskai Striker', 'First Flight', 'Adaptive Enchantment'], '3 of 4']);
    await pane.locator('.dtile-main').first().click(); await sleep(300);
    eq('picked: marked, the others stay, the summary says it', [await pane.locator('.dtile.sel .dtile-name').allInnerTexts(), (await names(pane)).length, /You: Jeskai Striker/.test(await p.locator('#summary').innerText())], [['Jeskai Striker'], 3, true]);
    eq('its full name is kept', (await read(p, 'stackwise.lobby')).precon, 'Jeskai Striker [TDC] [2025]');
    await pane.locator('.dtile-main').first().focus(); await p.keyboard.press('ArrowDown');
    eq('arrow down: the next year', await p.evaluate(() => document.activeElement.querySelector('.dtile-name')?.textContent), 'First Flight');
    await p.locator('.opp [data-m="precon"]').first().click(); await sleep(500);
    eq('a rival\'s: by year, with the bracket', [(await heads(p.locator('[data-o="precon"]').first())).length, await p.locator('[data-o="precon"]').first().locator('.list-item').first().evaluate(x => x.innerText.replace(/\s+/g, ' ').trim())], [3, 'W B G Abzan Armor Tarkir: Dragonstorm B2']);
    await go(p, '#/lab?tab=test&pick=1', 1200); await p.locator('[data-src="precon"]').click(); await sleep(400);
    eq('Test vs AI: the same', await names(p.locator('.tchoose [data-pane="precon"]')), ['Abzan Armor', 'Jeskai Striker', 'First Flight', 'Adaptive Enchantment']);
    await p.locator('.tchoose [data-pane="precon"] .dtile-main').first().click(); await sleep(900);
    eq('what is tested: the plain name', await p.locator('.tdeck b').innerText(), 'Abzan Armor');
    eq('its opponents by year', await p.locator('#opps select').first().locator('optgroup').evaluateAll(l => l.map(x => x.label)), ['My decks', 'Precons, 2025', 'Precons, 2022', 'Precons, 2018']);
    await close();
  },
  async phone(b) {
    const { page: p, close } = await b.open(server(), { hash: '#/play', phone: true });
    await p.locator('[data-you="precon"]').click(); await sleep(300); await p.locator('[data-pane="precon"] .m-pick-field').click(); await sleep(400);
    const d = p.locator('dialog.m-picker'); eq('phone: the full-screen list, by year', await heads(d), [['2025', '2'], ['2022', '1'], ['2018', '1']]);
    await d.locator('input').fill('estrid'); await d.locator('.list-item').first().click(); await sleep(300);
    eq('phone: picked', (await p.locator('[data-pane="precon"] .m-pick-field .name').innerText()), 'Adaptive Enchantment');
    await close();
  },
  async library(b) {
    const { page: p, close } = await b.open(server(), { hash: '#/decks' }); await sleep(900);
    const shown = () => p.locator('#grid .dtile[data-file] .dtile-name').allInnerTexts();
    eq('all', await shown(), ['Krenko', 'Sixty']);
    await p.locator('.lib-bar [data-kind="cmd"]').click(); eq('Commander decks', await shown(), ['Krenko']);
    await p.locator('.lib-bar [data-kind="other"]').click(); eq('the others', await shown(), ['Sixty']);
    await p.locator('.lib-bar [data-kind="cmd"]').click(); await p.locator('.lib-bar [data-col="G"]').click();
    eq('none: said', await p.locator('#grid').innerText(), 'No deck matches these filters.');
    eq('the bracket in words', await p.evaluate(async () => { document.querySelector('.lib-bar [data-col="G"]').click(); await new Promise(r => setTimeout(r, 300)); return document.querySelector('#grid .dbadge.br').title; }), 'Bracket 2 · Battlecruiser, like a precon (estimated)');
    await close();
  },
  async look(b) {
    const { page: p, close } = await b.open(server(), { hash: '#/play' }); await sleep(500);
    eq('a line between two choices, none beside the chosen one', await p.locator('.page-head .seg button').evaluateAll(l => l.map(x => { const c = getComputedStyle(x, '::before'); return c.content !== 'none' && c.width === '1px' && c.opacity === '1' ? '|' : ''; })), ['', '', '|', '|', '|']);
    eq('no color is faded', await p.locator('.pip-filter .pip').evaluateAll(l => l.every(x => getComputedStyle(x).opacity === '1')), true);
    const usual = () => p.locator('#lifeSeg [data-life=""]').innerText();
    const a = await usual(); await p.locator('[data-format="constructed"]').click(); await sleep(400);
    eq('the usual life is a number, and follows the format', [a, await usual()], ['Usual: 40', 'Usual: 20']);
    await go(p, '#/settings?show=display', 900); await p.setViewportSize({ width: 1366, height: 700 }); await sleep(300);
    eq('Settings, 1366 wide: two columns', await p.evaluate(() => new Set([...document.querySelectorAll('.set-group.on > .panel')].map(x => Math.round(x.getBoundingClientRect().left))).size), 2);
    await close();
  },
  /** Home: the last played deck first, then the newest; the ways to the Deck Builder and My Collection stand on the decks' own line. */
  async home(b) {
    const day = 864e5, now = Date.now(), s = server({ decks: Object.fromEntries(['Aaa', 'Bbb', 'Ccc', 'Ddd', 'Eee'].map(n => [n + '.txt', cards('Krenko, Mob Boss')])) }), base = s.answer;
    s.answer = r => { const p = new URL(r.request().url()).pathname, j = { '/api/decks': { ready: true, mine: Object.keys(s.decks), precons, mtimes: { 'Aaa.txt': now - 9 * day, 'Bbb.txt': now - day, 'Ccc.txt': now - 5 * day, 'Ddd.txt': now, 'Eee.txt': now - 2 * day } },
      '/api/records/numbers': { games: 2, wins: 1, losses: 1, draws: 0, form: [], decks: [{ name: 'Eee', file: 'Eee.txt', games: 1, lastAt: now - 3 * day }, { name: 'Aaa', file: 'Aaa.txt', games: 1, lastAt: now - 4 * day }] } }[p];
      return j ? r.fulfill({ json: { ok: true, ...j } }).catch(() => {}) : base(r); };
    const { page: p, close } = await b.open(s, { hash: '#/home', state: { 'stackwise.recent': JSON.stringify([{ file: 'Ccc.txt', at: now - 6 * day }]) } }); await sleep(1200);
    eq('last played first, then newest first', await p.locator('#recent .dtile-name, .dtile[data-file] .dtile-name').allInnerTexts().then(l => [...new Set(l)]), ['Eee', 'Aaa', 'Ccc', 'Ddd', 'Bbb']);
    const line = () => p.evaluate(() => Math.round(document.querySelector('.section-title:has(#recentTitle)').getBoundingClientRect().height));
    const tall = await line(); eq('two small ways in', await p.locator('.home-ways a').evaluateAll(l => l.map(a => [a.innerText.trim(), a.getAttribute('href')])), [['Build a deck', '#/builder'], ['My Collection', '#/collection']]);
    await p.evaluate(() => { document.querySelector('.home-ways').style.display = 'none'; }); eq('they make Home no taller', tall - await line(), 0);
    await close();
  },
  /** Alt + a number: the old ones as they were, the newer pages on the free ones; About lists every page of the menu. */
  async keys(b) {
    const { page: p, close } = await b.open(server(), { hash: '#/about' }); await sleep(500);
    const list = await p.locator('.alt-nums > span').evaluateAll(l => l.map(x => [x.querySelector('kbd').textContent, x.textContent.replace(/^\d\s*/, '').trim()]));
    eq('About names what the menu has, in its order', list.map(x => x[1]), await p.locator('.nav-item:not(.store-only)').evaluateAll(l => l.map(a => a.innerText.replace(/\bsoon\b/i, '').trim())));
    const went = []; for (const [n] of list) { await p.keyboard.press('Alt+' + n); await sleep(350); went.push(await p.evaluate(() => location.hash.replace(/^#\/|\?.*/g, ''))); }
    eq('and each number goes there', went, ['home', 'play', 'online', 'decks', 'collection', 'builder', 'lab', 'settings', 'support', 'about']);
    await go(p, '#/lab?tab=test&pick=1', 1000); await p.locator('.tchoose [data-pane] .dtile-main').first().click(); await sleep(900);
    eq('Test vs AI: the 20 it starts with has its button, marked', await p.locator('.tgames button').evaluateAll(l => l.map(x => x.textContent.trim() + (x.getAttribute('aria-pressed') === 'true' ? '*' : ''))), ['1', '5', '10', '20*', '25']);
    await close();
  },
  /** The end of a game: your deck and its record on top, three numbers, the rest folded. */
  async result(b) {
    const base = JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/r10-gameover.json'), 'utf8')), s = server(), old = s.answer;
    let filed = true; s.answer = r => filed && new URL(r.request().url()).pathname === '/api/records/numbers' ? r.fulfill({ json: { ok: true, games: 18, form: [{ result: 'win', at: Date.now() + 5000 }], decks: [{ name: 'Gold Rush [OTC] [2024]', precon: true, games: 18, wins: 10, losses: 8, draws: 0, lastAt: 1, streak: { result: 'win', n: 3 } }] } }) : old(r);
    const { ctx, page: p, close } = await b.open(s); let how = 'won'; await p.setViewportSize({ width: 1366, height: 700 });
    await ctx.route('**/fixtures/made-up.json', r => { const m = structuredClone(base), o = m.at(-1); for (const x of m) for (const q of x.state?.players || []) if (q.name === 'You') q.commanders = [{ id: 901, name: 'Krenko, Mob Boss', zone: 'Command', timesCast: 1 }];
      if (how !== 'won') { o.winner = 'Player 2'; o.survivors = ['Player 2']; o.eliminated = [{ player: 'You', how: how === 'lost' ? 'combat damage' : 'conceded', turn: 8 }]; } r.fulfill({ json: m }); });
    const show = async () => { await p.goto('about:blank'); await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up&step=60`); await p.waitForSelector('.tw-over-box', { timeout: 15000 }); await sleep(1500); };
    const says = () => p.evaluate(() => { const o = document.querySelector('.tw-over-box'), t = q => { const e = o.querySelector(q); return e && e.checkVisibility() ? e.innerText.trim() : ''; }; return [t('h2'), t('h2 ~ .tw-dim'), t('.tw-over-deck b'), t('.tw-over-num')]; });
    await show(); eq('won', await says(), ['Victory', 'You are the last one standing.', 'Krenko, Mob Boss', 'Gold Rush is 10–8 now. That’s 3 wins in a row.']);
    eq('three numbers in one row, the rest folded', await p.evaluate(() => [[...document.querySelectorAll('.tw-over-stats span')].map(x => x.textContent.replace(/^Sec/, 'Min').replace(/ · .*/, '')), new Set([...document.querySelectorAll('.tw-over-stats > div')].map(x => x.offsetTop)).size, document.querySelector('.tw-over-more').open]), [['Turns', 'Min played', 'Decisions'], 1, false]);
    eq('the buttons are in view', await p.evaluate(() => { const r = [...document.querySelectorAll('.tw-over-btns button')].at(-1).getBoundingClientRect(); return r.bottom <= innerHeight && r.top > 0; }), true);
    how = 'lost'; await show(); eq('lost', (await says()).slice(0, 2), ['Player 2 wins', 'Better luck next game.']);
    how = 'conceded'; filed = false; await show(); eq('conceded: said; a game that is not on file has the deck but no record', await says(), ['Player 2 wins', 'You conceded on turn 8.', 'Krenko, Mob Boss', '']);
    await close();
  },
};
const b = await browser();
for (const [name, run] of Object.entries(cases)) if (!only.length || only.includes(name)) { const p0 = passed, f0 = failed; try { await run(b); } catch (e) { failed++; console.log(`FAIL ${name} stopped: ${String(e.message || e).split('\n')[0]}`); } console.log(`${name.padEnd(10)} ${passed - p0} passed, ${failed - f0} failed`); }
eq('no page error', b.errors, []); await b.close();
console.log(failed ? `${failed} BROWSER CHECKS FAILED` : `ALL ${passed} BROWSER CHECKS PASSED`); process.exit(failed || !passed ? 1 : 0);
