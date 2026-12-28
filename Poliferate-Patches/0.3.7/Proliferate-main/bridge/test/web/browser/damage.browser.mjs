// Splitting combat damage: the player behind the blockers gets nothing before every blocker has lethal, and the box never sends what the
// server would refuse (a friend's game, Dec 24).  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/damage.browser.mjs      SHOTS=<folder> keeps pictures
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = path.join(root, 'bridge/web'), SHOTS = process.env.SHOTS; let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const one = JSON.parse(fs.readFileSync(path.join(WEB, 'app/table/fixtures/assignDamage.json'), 'utf8')), all = Array.isArray(one) ? one : [one];
const asked = after => all.map(m => m.kind !== 'assignDamage' ? m : { ...m, total: 7, options: m.options.map(o => o.id === 2 ? { ...o, lethal: 40, defender: 'Player 2', ...(after && { after: true }) } : o) });
const b = await browser();
for (const phone of [false, true]) for (const after of [true, false]) {
  const at = (phone ? 'phone: ' : '') + (after ? '' : 'free split: '), { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone });
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: asked(after) }));
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up`); p.setDefaultTimeout(5000);
  await p.waitForSelector('.tw-amounts'); await sleep(900);
  const row = n => p.locator('.tw-amt').nth(n), get = () => p.locator('.tw-amt-v').evaluateAll(l => l.map(x => Number(x.value)));
  const ok = () => p.evaluate(() => [...document.querySelectorAll('.tw-primary')].filter(x => x.textContent.trim() === 'OK').map(x => !x.disabled)[0]);
  await row(2).locator('.tw-rest').click();
  eq(at + 'Rest on the player', await get(), after ? [2, 3, 2] : [0, 0, 7]); eq(at + 'can be sent', await ok(), true);
  if (after) {
    await row(0).locator('.tw-dec').click(); await row(1).locator('.tw-inc').click();
    eq(at + 'a blocker below lethal', [await get(), await ok()], [[1, 4, 2], false]);
    eq(at + 'it says who needs more', /Giada.* needs 2 first/.test(await p.locator('.tw-remaining').innerText()), true);
    if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `damage${phone ? '-phone' : ''}.png`) });
    await p.locator('button', { hasText: /^Clear$/ }).click(); await row(2).locator('.tw-inc').click();
    eq(at + 'one more on the player: lethal for the others first', await get(), [2, 3, 1]);
  }
  if (!after) {   // fb-0275: the number can be typed; more than there is stops at what is left
    const f = n => row(n).locator('.tw-amt-v');
    await p.locator('button', { hasText: /^Clear$/ }).click();
    await f(0).fill('3'); await f(1).fill('99');
    eq(at + 'typed: 3, then the 4 left', [await get(), await ok()], [[3, 4, 0], true]);
    await f(1).fill(''); eq(at + 'an emptied field is 0 and cannot be sent', [await f(1).inputValue(), await ok()], ['', false]);
    await f(1).fill('1'); await f(2).fill('3'); eq(at + 'typed 3, 1, 3', [await get(), await ok()], [[3, 1, 3], true]);
    if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `typed${phone ? '-phone' : ''}.png`) });
  }
  await close();
}
eq('no page error', b.errors, []); await b.close();
console.log(`${passed} passed, ${failed} failed`); process.exit(failed ? 1 : 0);
