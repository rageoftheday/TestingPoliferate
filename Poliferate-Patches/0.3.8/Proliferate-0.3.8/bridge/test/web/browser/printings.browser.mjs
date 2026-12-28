// "Change art" on the real page files (fake.mjs: made-up server; Scryfall answered from here, never asked).  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/printings.browser.mjs [case ...]    PICS=<folder> saves pictures. PRINTS=<folder with Sol_Ring.json, Forest.json> = real lists
// exit code 0 = every case passed. Not part of run.mjs: it needs Playwright and an Edge or Chrome.
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, go } from './fake.mjs';

const only = process.argv.slice(2), PICS = process.env.PICS, cases = {};
const TEXT = 'Commander\n1 Krenko, Mob Boss\nDeck\n1 Sol Ring (C21) 263 *F* [Ramp]\n20 Forest\n5 Forest (BLB) 278\n73 Mountain';
const usual = { 'Krenko, Mob Boss': ['FDN', '204'], 'Sol Ring': ['TRC', '499'], Forest: ['MDD', '296'], Mountain: ['MDD', '298'] };
const many = name => Array.from({ length: name === 'Forest' ? 700 : 40 }, (_, i) => ({ set: `S${i % 90}`, code: `S${i % 90}`, scry: `s${i % 90}`, number: String(i + 1), art: 1, setName: `Set ${i % 90}`, date: `${2026 - i % 30}-01-01`, year: String(2026 - i % 30), ...(i % 9 ? {} : { kind: 'Borderless' }) }));
const prints = name => {
  const f = process.env.PRINTS && path.join(process.env.PRINTS, name.replace(/ /g, '_') + '.json');
  if (f && fs.existsSync(f)) return JSON.parse(fs.readFileSync(f, 'utf8'));
  const extra = [['CMR', '472', 'Commander Legends', '2020'], ['C21', '263', 'Commander 2021', '2021'], ['BLB', '278', 'Bloomburrow', '2024'], [...usual[name], 'Usual Set', '2026']].map(([set, number, setName, year]) => ({ set, code: set, scry: set.toLowerCase(), number, art: 1, setName, date: year + '-01-01', year }));
  return { ok: true, name, usual: usual[name].join('|'), sets: ['cmr', 'c21', 'blb', 'sld'], prints: [...extra, ...many(name)] };
};
/** The made-up server with the printings' routes, and a Scryfall that knows two of them and one the game doesn't list. */
function server(opts = {}) {
  const s = fakeServer({ decks: { 'Krenko.txt': TEXT, 'Other.txt': 'Commander\n1 Krenko, Mob Boss\nDeck\n1 Sol Ring\n98 Mountain' } }), base = s.answer;
  Object.assign(s, { scry: [], sets: [], asked: 0, ...opts });
  const read = l => { const m = /^(\d+) (.+?)(?: \((\w+)\) (\S+))?((?: \*\w+\*)*(?: \[.*\])?)$/.exec(l.trim()); return m && { count: +m[1], name: m[2], set: m[3], number: m[4], rest: m[5] || '' }; };
  const change = (text, at, code, number, copies) => text.split('\n').flatMap((l, i) => { const m = at.includes(i + 1) && read(l); if (!m) return [l]; const n = copies ? Math.min(copies, m.count) : m.count, now = `${n} ${m.name} (${code}) ${number}${m.rest}`; return n < m.count ? [l.replace(/^\d+/, m.count - n), now] : [now]; }).join('\n');
  s.answer = async r => {
    const u = new URL(r.request().url()), b = r.request().postData() ? JSON.parse(r.request().postData()) : null;
    if (u.pathname === '/api/deck/printings') return r.fulfill({ json: prints(u.searchParams.get('name')) });
    if (u.pathname === '/api/deck/printings/set' && s.failing) return r.fulfill({ json: { ok: false, error: 'No room.' } });
    if (u.pathname === '/api/deck/printings/set') { s.sets.push(b); return r.fulfill({ json: { ok: true, text: change(b.text, b.lines, b.code, b.number, b.copies) } }); }
    if (u.pathname === '/api/deck/printings/all') { s.before = { ...s.decks }; const changed = []; for (const f in s.decks) { const at = s.decks[f].split('\n').map((l, i) => (read(l) || {}).name === b.name ? i + 1 : 0).filter(Boolean); if (at.length) { s.decks[f] = change(s.decks[f], at, b.code, b.number, 0); changed.push(f); } } return r.fulfill({ json: { ok: true, changed, undo: '1' } }); }
    if (u.pathname === '/api/deck/printings/undo') { Object.assign(s.decks, s.before); return r.fulfill({ json: { ok: true, restored: Object.keys(s.before), kept: [] } }); }
    if (u.pathname === '/api/check') {
      let sec = 'main'; const lines = [], cmd = [];
      b.text.split('\n').forEach((l, i) => { if (/^commander$/i.test(l)) { sec = 'commander'; return; } if (/^deck$/i.test(l)) { sec = 'main'; return; } const m = read(l); if (!m) return; if (sec === 'commander') cmd.push(m.name);
        const [set, number] = m.set ? [m.set, m.number] : usual[m.name] || ['FDN', '1']; lines.push({ line: i + 1, typed: m.name, ok: true, name: m.name, count: m.count, section: sec, set, number, art: 1 }); });
      const cards = lines.reduce((n, l) => n + l.count, 0);
      return r.fulfill({ json: { ok: true, cards, mainCards: cards - 1, commanders: cmd, commanderOptions: cmd, lines, problems: [], issues: [], banned: [] } });
    }
    return base(r);
  };
  return s;
}
const svg = (a, b) => `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 63 88"><rect width="63" height="88" rx="3" fill="#111"/><rect x="3" y="3" width="57" height="82" rx="2" fill="hsl(${[...a + b].reduce((n, c) => n * 31 + c.charCodeAt(0) | 0, 7) % 360} 45% 38%)"/><text x="31" y="42" font-size="9" fill="#fff" text-anchor="middle">${a}</text><text x="31" y="54" font-size="7" fill="#fff" text-anchor="middle">${b}</text></svg>`;
async function scryfall(ctx, s) {
  await ctx.route(/scryfall\.(com|io)/, async r => {
    if (s.offline) return r.abort();
    const u = new URL(r.request().url());
    s.scry.push(u.pathname + u.search);
    if (u.hostname === 'cards.scryfall.io') { const m = /\/([^/]+)~([^/]+)\.jpg/.exec(decodeURIComponent(u.pathname)) || [0, '?', '?']; return r.fulfill({ contentType: 'image/svg+xml', body: svg(m[1].toUpperCase(), m[2]) }); }
    const c = (set, n, x = {}) => ({ name: s.name || 'Sol Ring', set, collector_number: n, set_name: set === 'sld' ? 'Secret Lair Drop' : set.toUpperCase(), released_at: '2026-02-01', lang: 'en', finishes: ['nonfoil'], image_uris: { normal: `https://cards.scryfall.io/normal/${set}~${n}.jpg` }, ...x });
    if (u.pathname === '/cards/search') {
      const name = (/"(.+)"/.exec(u.searchParams.get('q')) || [])[1]; s.name = name;
      return r.fulfill({ json: { has_more: false, data: [...prints(name).prints.map(p => c(p.scry, p.number, { released_at: p.date })), c('sld', '7777', { border_color: 'borderless' }), c('zzz', '1')] } });
    }
    const m = /^\/cards\/(\w+)\/(.+)$/.exec(decodeURIComponent(u.pathname));
    return m && m[1] !== 'named' ? r.fulfill({ json: c(m[1], m[2]) }) : r.fulfill({ status: 404, json: {} });
  });
}
const LIST = '#editor textarea.list', DLG = 'dialog.pr-dlg[open]';
async function lab(b, s, opts = {}) {
  const o = await b.open(s, { hash: '#/home', ...opts });
  await scryfall(o.ctx, s);
  if (opts.size) await o.page.setViewportSize(opts.size);
  o.page.setDefaultTimeout(6000);
  await go(o.page, '#/decks', 1200);
  await o.page.locator('.dtile[data-file="Krenko.txt"] .dtile-main').click(); await sleep(1500);
  return o;
}
const text = p => p.evaluate(() => document.querySelector('#editor textarea.list').value);
const shown = p => p.evaluate(() => [...document.querySelectorAll('dialog.pr-dlg .pr-c')].map(c => c.querySelector('.pr-s').textContent));
const line = async (p, n) => { await p.evaluate(n => { const t = document.querySelector('#editor textarea.list'); t.focus(); const at = t.value.split('\n').slice(0, n - 1).join('\n').length + (n > 1 ? 2 : 0); t.setSelectionRange(at, at); t.dispatchEvent(new Event('click', { bubbles: true })); }, n); await sleep(100); };
const openLine = async (p, n) => { await line(p, n); await p.locator('.ed-line button').click(); await p.waitForSelector(DLG + ' .pr-c'); await sleep(500); };
const done = async p => { await p.locator('.pr-done').click(); await sleep(200); };
const title = p => p.locator('.pr-dlg h2 span').innerText();
const pos = p => p.evaluate(() => document.querySelector('.pr-pos').firstChild.textContent);
const pic = async (p, name) => { if (PICS) await p.screenshot({ path: path.join(PICS, name + '.png') }); };

cases.choose = async (b, eq) => {
  const s = server(), { page: p, close } = await lab(b, s);
  await line(p, 4);
  eq('the line names its card', await p.locator('.ed-line').innerText().then(t => t.replace(/\s+/g, ' ').trim()), 'Change art Sol Ring C21 263');
  await openLine(p, 4);
  eq('the one in the deck is first and marked', await p.evaluate(() => { const c = document.querySelector('.pr-c'); return [c.querySelector('.pr-s').textContent, c.getAttribute('aria-selected'), c.querySelector('.pr-now')?.textContent]; }), ['C21 · 2021 · #263', 'true', 'In your deck']);
  eq('typing goes to the search box', await p.evaluate(() => document.activeElement.type), 'search');
  await p.keyboard.type('cmr'); await sleep(200);
  eq('a set code finds it', (await shown(p))[0], 'CMR · 2020 · #472');
  await p.keyboard.press('Enter'); await sleep(500);
  eq('Enter takes it, the rest of the line stays', (await text(p)).split('\n')[3], '1 Sol Ring (CMR) 472 *F* [Ramp]');
  eq('the window stays, the picture is marked where it stands, Enter would go on', await p.evaluate(() => [document.querySelector('.pr-now').closest('.pr-c').querySelector('.pr-s').textContent, document.querySelectorAll('.pr-now').length, document.activeElement.className]), ['CMR · 2020 · #472', 1, 'btn pr-next']);
  await done(p); eq('Done closes it', await p.locator(DLG).count(), 0);
  await p.locator('.toast button', { hasText: 'Undo' }).click(); await sleep(400);
  eq('Undo', await text(p), TEXT);
  await openLine(p, 4); await p.keyboard.type('cmr'); await p.keyboard.press('Enter'); await p.keyboard.press('Enter'); await sleep(700);
  eq('Enter twice: chosen once, then the next card', [await p.locator(DLG).count(), await title(p), (await text(p)).split('\n').slice(3, 5)], [1, 'Forest', ['1 Sol Ring (CMR) 472 *F* [Ramp]', '20 Forest']]);
  await done(p);
  await p.locator('.toast button', { hasText: 'Undo' }).last().click(); await sleep(400);
  await openLine(p, 4); await p.keyboard.press('Escape'); await sleep(200);
  eq('Escape closes it, nothing changed', [await p.locator(DLG).count(), await text(p)], [0, TEXT]);
  await openLine(p, 4); await p.keyboard.press('ArrowDown'); await p.keyboard.press('ArrowRight'); await p.keyboard.press('ArrowRight');
  const want = await p.evaluate(() => document.activeElement.querySelector('.pr-s').textContent);
  eq('arrows walk the pictures', want === (await shown(p))[2], true);
  await p.keyboard.press('Enter'); await sleep(400);
  const [code, , no] = want.split(' · ');
  eq('Enter on a picture takes it', (await text(p)).split('\n')[3], `1 Sol Ring (${code}) ${no.slice(1)} *F* [Ramp]`);
  await done(p);
  await openLine(p, 4);
  eq('one Scryfall only lists, of a set the game knows', (await shown(p)).some(t => t.startsWith('SLD') && t.endsWith('#7777')), true);
  eq('one of a set it does not know is only counted', await p.locator('.pr-more').innerText(), 'One newer version is not in the game yet.');
  await p.evaluate(() => window.proliferateBack()); await sleep(200);
  eq('Back closes it', await p.locator(DLG).count(), 0);
  await close();
};
cases.walk = async (b, eq) => {   // the whole deck, card by card
  const s = server(), { page: p, close } = await lab(b, s), next = p.locator('.pr-next'), prev = p.locator('.pr-prev');
  await line(p, 1); eq('beside the list', await p.locator('.ed-line').innerText().then(t => t.replace(/\s+/g, ' ').trim()), 'Choose art Card by card, or click a card in the list.');
  await p.locator('.ed-line button').click(); await p.waitForSelector(DLG + ' .pr-c');
  eq('it begins with the commander', [await title(p), await pos(p), await prev.isDisabled(), await next.isDisabled()], ['Krenko, Mob Boss', '1 of 5', true, false]);
  await next.click(); await sleep(300); eq('Next', [await title(p), await pos(p), (await shown(p))[0]], ['Sol Ring', '2 of 5', 'C21 · 2021 · #263']);
  await p.locator('.pr-c', { hasText: 'Commander Legends' }).click(); await sleep(600);
  eq('a click takes it and stays', [await title(p), (await text(p)).split('\n')[3]], ['Sol Ring', '1 Sol Ring (CMR) 472 *F* [Ramp]']);
  await p.keyboard.press('ArrowRight'); await sleep(300); eq('the right key goes on', [await title(p), await pos(p)], ['Forest', '3 of 5']);
  await p.keyboard.press('ArrowLeft'); await sleep(300); eq('the left key goes back, with the new art first', [await title(p), (await shown(p))[0]], ['Sol Ring', 'CMR · 2020 · #472']);
  await p.locator('.pr-dlg input[type=search]').fill('c21'); await p.keyboard.press('ArrowRight'); await sleep(200); eq('in a typed word the arrows move in the word', await title(p), 'Sol Ring');
  await p.locator('.pr-dlg input[type=search]').fill(''); for (const _ of [1, 2, 3]) await p.keyboard.press('ArrowRight'); await sleep(500);
  eq('the end', [await title(p), await pos(p), await next.isDisabled()], ['Mountain', '5 of 5', true]);
  await p.keyboard.press('ArrowRight'); await p.keyboard.press('b'); eq('no further; typing searches', [await pos(p), await p.locator('.pr-dlg input[type=search]').inputValue()], ['5 of 5', 'b']);
  await p.locator('.pr-dlg input[type=search]').fill('blb'); await p.keyboard.press('Enter'); await sleep(500);
  await done(p); eq('said once', await p.locator('.toast').last().innerText().then(t => t.replace(/\s+/g, ' ').trim()), '2 cards have new art. Undo');
  await p.locator('.toast button', { hasText: 'Undo' }).last().click(); await sleep(500); eq('Undo takes back the walk', await text(p), TEXT);
  s.failing = true; await openLine(p, 4); await p.locator('.pr-c', { hasText: 'Commander Legends' }).click(); await sleep(400);
  eq('a server that fails: said in the window, the mark goes back', [await p.locator('.pr-note').innerText(), await p.evaluate(() => document.querySelector('.pr-now').closest('.pr-c').querySelector('.pr-s').textContent), await text(p)], ['No room.', 'C21 · 2021 · #263', TEXT]);
  await done(p); await close();
};
cases.basics = async (b, eq) => {
  const s = server(), { page: p, close } = await lab(b, s);
  await line(p, 5);
  const t0 = Date.now(); await p.locator('.ed-line button').click(); await p.waitForSelector(DLG + ' .pr-c');
  const ms = Date.now() - t0, n = (await shown(p)).length;
  eq(`${n} Forests are there at once (${ms} ms)`, n > 600 && ms < 1500, true);
  await sleep(1500);
  const loaded = await p.evaluate(() => document.querySelectorAll('.pr-c img').length);
  eq(`only the pictures in view are loaded (${loaded})`, loaded > 3 && loaded < 60, true);
  await p.locator('.pr-copies').selectOption('3');
  await p.keyboard.press('Tab'); await p.locator('.pr-dlg input[type=search]').fill('blb 278'); await sleep(250);
  await p.locator('.pr-dlg input[type=search]').press('Enter'); await sleep(400);
  eq('three of the twenty', (await text(p)).split('\n').slice(4, 7), ['17 Forest', '3 Forest (BLB) 278', '5 Forest (BLB) 278']);
  eq('the window goes on with the other seventeen', [await pos(p), await p.locator('.pr-copies option').first().innerText()], ['3 of 5', 'All 17 copies']);
  await done(p);
  await p.locator('[data-tab="cards"], [role=tab]:has-text("Cards")').first().click(); await sleep(900);
  eq('the Cards tab shows both kinds of Forest', await p.evaluate(() => [...document.querySelectorAll('.lc-card')].filter(c => /Forest/.test(c.textContent + (c.querySelector('[data-card]') || {}).dataset?.card)).length), 2);
  await p.locator('.lc-card', { hasText: 'Forest' }).first().hover(); await sleep(400); await pic(p, 'cards-1400x900'); await p.locator('.lc-card', { hasText: 'Forest' }).first().locator('.lc-pr').click(); await p.waitForSelector(DLG + ' .pr-c');
  await pic(p, 'forest-1400x900');
  eq('a card of the Cards tab opens it', await p.locator('.pr-dlg h2').innerText().then(t => t.startsWith('Forest')), true);
  await close();
};
cases.all = async (b, eq) => {
  const s = server(), { page: p, close } = await lab(b, s);
  await openLine(p, 4);
  eq('all decks is not the default', await p.locator('.pr-all input').isChecked(), false);
  await p.locator('.pr-all input').check(); await p.locator('.pr-dlg input[type=search]').fill('commander legends'); await p.locator('.pr-dlg input[type=search]').press('Enter'); await sleep(900); await done(p);
  eq('both saved decks', [s.decks['Krenko.txt'].includes('1 Sol Ring (CMR) 472 *F* [Ramp]'), s.decks['Other.txt'].includes('1 Sol Ring (CMR) 472')], [true, true]);
  eq('the open one shows it too', (await text(p)).split('\n')[3], '1 Sol Ring (CMR) 472 *F* [Ramp]');
  await p.locator('.toast button', { hasText: 'Undo' }).click(); await sleep(900);
  eq('Undo takes both back', [s.decks['Krenko.txt'], s.decks['Other.txt'].includes('CMR'), await text(p)], [TEXT, false, TEXT]);
  await openLine(p, 4); await p.locator('.pr-dlg input[type=search]').fill('commander legends'); await p.keyboard.press('Enter'); await sleep(500);
  eq('without the tick only this deck', s.decks['Other.txt'].includes('CMR'), false);
  await p.locator('.pr-all input').check(); await sleep(900); eq('ticked after the click: the others too', s.decks['Other.txt'].includes('1 Sol Ring (CMR) 472'), true);
  await p.locator('.pr-next').click(); await sleep(300); eq('the next card starts without the tick', await p.locator('.pr-all input').isChecked(), false);
  await done(p); await p.locator('.toast button', { hasText: 'Undo' }).last().click(); await sleep(900);
  eq('Undo takes all of it back', [s.decks['Krenko.txt'], s.decks['Other.txt'].includes('CMR'), await text(p)], [TEXT, false, TEXT]);
  await close();
};
cases.usual = async (b, eq) => {
  const s = server(), { page: p, close } = await lab(b, s);
  await openLine(p, 2); await p.locator('.pr-c[aria-selected="true"]').click(); await sleep(400); await done(p);
  eq('the one it had by itself, chosen: written down', (await text(p)).split('\n')[1], '1 Krenko, Mob Boss (FDN) 204');
  await openLine(p, 2); await p.locator('.pr-c[aria-selected="true"]').click(); await sleep(400); await done(p);
  eq('chosen again: nothing to say', await p.locator('.toast').count(), 1);
  await close();
};
cases.offline = async (b, eq) => {
  const s = server({ offline: true }), { page: p, close } = await lab(b, s);
  await openLine(p, 4); await sleep(1500);
  eq('the list is there, and one plain line', [(await shown(p)).length > 20, await p.locator('.pr-note').innerText()], [true, 'No internet connection: pictures you have not seen before are missing. You can still choose.']);
  await pic(p, 'offline');
  await p.keyboard.type('cmr'); await sleep(200); await p.keyboard.press('Enter'); await sleep(400); await done(p);
  eq('choosing works', (await text(p)).split('\n')[3], '1 Sol Ring (CMR) 472 *F* [Ramp]');
  await close();
};
cases.sizes = async (b, eq) => {
  for (const [w, h, phone] of [[1366, 768], [1920, 1080], [1000, 620], [390, 844, true], [844, 390, true]]) {
    const s = server(), { page: p, close } = await lab(b, s, { phone: !!phone, size: { width: w, height: h } });
    await pic(p, `lab-${w}x${h}`);
    if (phone) { await p.getByRole('button', { name: 'Edit list' }).click(); await sleep(600); await p.evaluate(() => { const x = document.querySelector('.m-ed-pr[aria-label*="Sol Ring"]'); x.scrollIntoView({ block: 'center' }); }); await pic(p, `rows-${w}x${h}`); await p.evaluate(() => document.querySelector('.m-ed-pr[aria-label*="Sol Ring"]').click()); }
    else await openLine(p, 4);
    await p.waitForSelector(DLG + ' .pr-c'); await sleep(1800);
    await pic(p, `sol-${w}x${h}`);
    const g = await p.evaluate(() => { const d = document.querySelector('dialog.pr-dlg').getBoundingClientRect(), g = document.querySelector('.pr-grid').getBoundingClientRect(), c = [...document.querySelectorAll('.pr-c .card-img')].map(x => x.getBoundingClientRect()); const top = c.filter(r => Math.abs(r.top - c[0].top) < 2);
      return { fits: d.left >= 0 && d.right <= innerWidth + 1 && d.top >= 0 && d.bottom <= innerHeight + 1, side: document.querySelector('.pr-grid').scrollWidth <= document.querySelector('.pr-grid').clientWidth + 1, columns: top.length, width: Math.round(c[0].width), share: +(g.height / innerHeight).toFixed(2), reach: ['.pr-prev', '.pr-pos', '.pr-next', '.pr-done'].every(s => { const r = document.querySelector(s).getBoundingClientRect(), t = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2); return r.width > 30 && r.left >= 0 && r.right <= innerWidth && r.bottom <= innerHeight && (!!t && (document.querySelector(s).contains(t) || t.contains(document.querySelector(s)))); }) }; });
    eq(`${w}x${h}: it fits, the pictures have the room (${JSON.stringify(g)})`, g.fits && g.side && g.reach && g.columns >= 2 && g.width >= 140 && g.share > .45, true);
    await close();
  }
};

const b = await browser(); let bad = 0, n = 0;
for (const [name, f] of Object.entries(cases)) {
  if (only.length && !only.includes(name)) continue;
  const eq = (what, got, want) => { n++; const ok = JSON.stringify(got) === JSON.stringify(want); if (!ok) bad++; console.log(`${ok ? 'ok  ' : 'FAIL'} ${name}: ${what}${ok ? '' : `\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`}`); };
  try { await f(b, eq); } catch (e) { bad++; console.log(`FAIL ${name} stopped: ${e.stack.split('\n').slice(0, 5).join('\n')}`); }
}
if (b.errors.length) { bad++; console.log('FAIL page errors:\n' + b.errors.join('\n')); }
await b.close(); console.log(`${n - bad} passed, ${bad} failed`); process.exit(bad ? 1 : 0);
