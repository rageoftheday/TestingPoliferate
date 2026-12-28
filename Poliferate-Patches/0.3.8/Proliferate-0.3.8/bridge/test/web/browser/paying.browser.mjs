// What is left to pay, what your lands gave and your floating mana, in the panel while you pay: no Java.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/paying.browser.mjs      WEB=<another copy's bridge/web>   SHOTS=<folder> keeps the pictures
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';
const WEB = process.env.WEB || path.join(root, 'bridge/web'), SHOTS = process.env.SHOTS;
let passed = 0, failed = 0;
const ok = (name, yes, got) => { if (yes) passed++; else { failed++; console.log(`FAIL ${name}: ${JSON.stringify(got)}`); } };
const first = JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/r10-autopay.json'), 'utf8'));
// the dual land tapped for {R}, a floating {C}{C}{U}: {1} is still owed
const half = structuredClone(first), you = half.state.players.find(p => p.name === half.state.you) || half.state.players[0];
half.prompt = half.prompt.replace('{1}{R}', '{1}'); half.options = half.options.filter(o => o.card?.id !== 87); half.plannedTaps = [{ id: 61, name: 'Plains' }]; half.autoPayText = 'Auto-pay will tap: Plains';
half.paidWith = [{ id: 87, name: 'Sundown Pass', canUntap: true, mana: '{R}' }]; you.battlefield.find(c => c.id === 87).tapped = true; you.manaPool = { C: 2, U: 1 };
// nine lands of five names: their mana, in one short line
const many = structuredClone(half); many.paidWith = ['Forest:{G}', 'Forest:{G}', 'Forest:{G}', 'Island:{U}', 'Island:{U}', 'Swamp:{B}', 'Sol Ring:{C}{C}', 'Sundown Pass:{R}', 'Plains:{W}'].map((x, i) => ({ id: 900 + i, name: x.split(':')[0], canUntap: true, mana: x.split(':')[1] }));
const other = structuredClone(half); other.prompt = 'Pay {1} or else?'; delete other.paidWith; you.manaPool && (other.state.players.find(p => p.name === you.name).manaPool = {});
// ("Let me pick": a phone with Smart auto-pay pays at once and never shows this)
const b = await browser();
await Promise.all([[1366, 768], [1920, 1080], [390, 844], [844, 390]].flatMap(([w, h]) => [['first', first], ['half', half], ['many', many], ['other', other]].map(async ([name, fixture]) => {
  const phone = Math.min(w, h) < 500, { page: p, errors = [], close } = await b.open(fakeServer(), { web: WEB, state: { 'play.settings': JSON.stringify({ autoPay: false }) }, ...(phone ? { phone: true } : {}) });
  await p.setViewportSize({ width: w, height: h });
  await p.route('**/fixtures/r10-autopay.json*', r => r.fulfill({ contentType: 'application/json', body: JSON.stringify(fixture) }));
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=r10-autopay`); await p.waitForSelector('.tw-actions .tw-why', { timeout: 30000 }).catch(() => {}); await sleep(1500);
  const got = await p.evaluate(() => {
    const seen = e => { if (!e) return null; const r = e.getBoundingClientRect(), t = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2); return { w: r.width, h: r.height, inside: r.left >= 0 && r.top >= 0 && r.right <= innerWidth + 1 && r.bottom <= innerHeight + 1, free: !!t && (e.contains(t) || t.contains(e)) }; };
    const pips = e => [...(e?.querySelectorAll('.tw-pip') || [])].map(x => x.textContent).join(''), q = s => document.querySelector('.tw-actions ' + s), chip = q('.tw-chip-paid'), pool = [...document.querySelectorAll('.tw-chip-pool, .tw-pool')].filter(e => e.offsetHeight && getComputedStyle(e).visibility === 'visible' && e.querySelector('.tw-pip')), why = q('.tw-why');
    return { why: why?.textContent.trim(), cost: pips(why), whySeen: seen(why), size: why?.querySelector('.tw-pip')?.offsetWidth, text: q('.tw-ptext')?.textContent, gave: chip?.textContent.replace(/\s+/g, ' ').trim(), chipPips: pips(chip), chipSeen: seen(chip), pool: pool.map(pips), poolSeen: pool.some(e => { const s = seen(e); return s.inside && s.free; }), auto: seen(q('.tw-primary-btn')), errs: window.__errs };
  });
  if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `${name}-${w}.png`) });
  const at = `${w}x${h} ${name}`, plain = s => s && s.inside && s.free;
  if (name === 'other') { ok(`${at}: Forge's own words stay as they are`, got.why === 'Pay the cost' && /Pay \{1\} or else/.test(got.text) && !got.gave, got); }
  else {
    ok(`${at}: the cost in mana symbols`, got.cost === (name === 'first' ? '1R' : '1') && got.why.startsWith(name === 'first' ? 'To pay' : 'Left to pay') && got.size >= 13 && plain(got.whySeen), got);
    ok(`${at}: which card`, /^For Twinferno/.test(got.text || ''), got);
    if (name === 'first') ok(`${at}: nothing tapped, nothing floating: no line`, !got.gave, got);
    else {
      ok(`${at}: what each source gave`, name === 'half' ? got.gave === 'Tapped: R Sundown Pass' : got.chipPips === 'GGGUUBCCRW' && got.gave === 'Tapped: GGGUUBCCRW' && got.chipSeen.h < 60, got);
      ok(`${at}: that line is on screen, and so is the button`, plain(got.chipSeen) && plain(got.auto), got);
      ok(`${at}: what floats, by your life and in the panel (a phone: only there)`, got.poolSeen && got.pool.every(x => x === 'CU') && got.pool.length === (phone ? 1 : 2), got);
    }
  }
  ok(`${at}: no page errors`, !got.errs.length && !errors.length, [got.errs, errors]);
  await close();
})));
console.log(`${failed ? 'FAILED' : 'ALL PASSED'}: ${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
