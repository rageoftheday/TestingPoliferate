// Play setup: a deck picked for a rival folds to one row, and nothing says which cards the AI leaves out.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/picker.browser.mjs      SHOTS=<folder> keeps pictures
import path from 'node:path';
import { browser, fakeServer, sleep, go, root } from './fake.mjs';
const SHOTS = process.env.SHOTS; let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const decks = Object.fromEntries(Array.from({ length: 15 }, (_, i) => [`Deck ${String(i + 1).padStart(2, '0')}.txt`, 'Commander\n1 Krenko, Mob Boss\nDeck\n99 Mountain']));
const b = await browser();
for (const phone of [false, true]) {
  const at = phone ? 'phone: ' : '', { page: p, close } = await b.open(fakeServer({ decks }), { web: path.join(root, 'bridge/web'), phone });
  await go(p, '#/play', 1300);
  await p.locator('[data-count="3"]').click(); await sleep(300);
  const seat = n => p.locator('.opp-mine').nth(n), tall = () => p.evaluate(() => [...document.querySelectorAll('.opp-mine')].map(x => Math.round(x.getBoundingClientRect().height)));
  for (let n = 0; n < 3; n++) await p.locator('[data-m="mine"]').nth(n).click();
  await sleep(300); const before = await tall();
  if (!phone) eq('nothing chosen: the lists are open', before.every(h => h > 200), true);
  for (let n = 0; n < 3; n++) {
    if (phone) { await seat(n).locator('.m-pick-field').click(); await p.locator('dialog.m-picker .list-item').nth(n + 4).click(); } else await seat(n).locator('.list-item').nth(n + 4).click();
    await sleep(250);
  }
  eq(at + 'chosen: one row each', (await tall()).every(h => h > 30 && h < 75), true);
  eq(at + 'with the name and Change', await p.locator('.opp-mine .m-pick-field').allInnerTexts().then(l => l.map(t => t.replace(/\s+/g, ' ').trim())), ['Deck 05 Change', 'Deck 06 Change', 'Deck 07 Change']);
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `picker${phone ? '-phone' : ''}.png`), fullPage: true });
  if (!phone) {
    await seat(1).locator('.m-pick-field').click(); await sleep(200);
    eq('Change opens the list, the cursor in the search', [(await tall())[1] > 200, await p.evaluate(() => document.activeElement.type)], [true, 'search']);
    await p.keyboard.type('12'); await p.keyboard.press('Enter'); await sleep(250);
    eq('typed and Enter: folded again, the new deck', [(await tall())[1] < 75, (await seat(1).locator('.m-pick-field .name').innerText())], [true, 'Deck 12']);
    await seat(1).locator('.m-pick-field').click(); await p.keyboard.press('Escape'); await sleep(200);
    eq('Esc: folded, the same deck', [(await tall())[1] < 75, (await seat(1).locator('.m-pick-field .name').innerText())], [true, 'Deck 12']);
    await go(p, '#/home'); await go(p, '#/play', 1300);
    eq('back on the page: still folded', (await tall()).every(h => h > 30 && h < 75), true);
    await p.locator('[data-m="precon"]').first().click(); await sleep(200);
    await p.locator('[data-o="precon"] .list-item').first().click().catch(() => {}); await sleep(200);
    eq('a precon folds too', await p.evaluate(() => document.querySelector('[data-o="precon"]').classList.contains('pick-folded')), true);
  }
  eq(at + 'no option is wider than its panel', await p.evaluate(() => [...document.querySelectorAll('#setup select, #setup .opt-line > *')].filter(e => e.offsetWidth && e.getBoundingClientRect().right > e.closest('.panel').getBoundingClientRect().right).map(e => e.id || e.className)), []);
  await close();
}
eq('no page error', b.errors, []); await b.close();
console.log(`${passed} passed, ${failed} failed`); process.exit(failed ? 1 : 0);
