// fb-0442: "Always give this answer" for Suture Priest on the real table page, desktop and phone: tick it once, and the next creatures ask no more.
//   node bridge/test/web/browser/keptanswer.browser.mjs      WEB=<another copy's bridge/web> runs it on that copy; SHOTS=<folder> keeps pictures
// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later. Not part of run.mjs: it needs Playwright and an Edge or Chrome.
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';

const WEB = process.env.WEB || path.join(root, 'bridge/web'), SHOTS = process.env.SHOTS;
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };
const { state } = JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/r18a-goad.json'), 'utf8')).find(m => m.state);
const ask = (seq, by, text, trigger) => ({ type: 'decision', kind: 'confirm', seq, min: 1, max: 1, state, anyCard: true, abilityText: text, abilityTrigger: trigger, prompt: `Use triggered ability of Suture Priest?\nTriggered by: ${by}`,
  source: { id: 9001, name: 'Suture Priest', types: ['Creature'], colors: ['W'], text: 'Whenever another creature you control enters, you may gain 1 life.\n\nWhenever a creature an opponent controls enters, you may have that player lose 1 life.' },
  options: [{ button: 'ok', id: 0, label: 'Yes' }, { button: 'cancel', id: 1, label: 'No' }] });
const gain = (n, by) => ask(n, by, 'You gain 1 life.', 'Whenever another creature you control enters, you may gain 1 life.');
const lose = (n, by) => ask(n, by, 'That player loses 1 life.', 'Whenever a creature an opponent controls enters, you may have that player lose 1 life.');

const b = await browser();
try {
  for (const phone of [false, true]) {
    const at = phone ? 'phone: ' : '', { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone });
    await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: [gain(1, 'Grizzly Bears'), gain(2, 'Hunted Troll'), gain(3, 'Faerie Token'), lose(4, 'Hill Giant')] }));
    await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up&steps=reply`); p.setDefaultTimeout(5000); await sleep(1500);
    const box = p.locator('label.tw-check', { hasText: 'Always give this answer' }).filter({ visible: true }), sent = () => p.evaluate(() => (window.__replies || []).filter(r => r.choose).map(r => r.choose[0]));
    if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `kept${phone ? '-phone' : ''}.png`) });
    await box.click(); await p.locator('button[data-key="y"]').filter({ visible: true }).click(); await sleep(1800);
    eq(at + 'one Yes with the box ticked answers the next two creatures; her other ability still asks', [await sent(), await box.count()], [[0, 0, 0], 1]);
    if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `kept-other${phone ? '-phone' : ''}.png`) });
    await close();
  }
  eq('no page errors', b.errors, []);
} finally { await b.close(); }
console.log(failed ? `${failed} FAILED` : `ALL ${passed} PASSED`);
process.exitCode = failed || !passed ? 1 : 0;
