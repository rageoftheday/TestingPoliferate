// Blocking with and against piles of tokens (fb-0260, fb-0261), on the real table page, desktop and phone.  Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//   node bridge/test/web/browser/block.browser.mjs [case ...]      WEB=<another copy's bridge/web> runs it on that copy; SHOTS=<folder> keeps pictures
// exit code 0 = every case passed. Not part of run.mjs: it needs Playwright and an Edge or Chrome.
import fs from 'node:fs'; import path from 'node:path';
import { browser, fakeServer, sleep, root, ORIGIN } from './fake.mjs';

const WEB = process.env.WEB || path.join(root, 'bridge/web'), only = process.argv.slice(2), SHOTS = process.env.SHOTS;
let passed = 0, failed = 0;
const eq = (name, got, want) => { if (JSON.stringify(got) === JSON.stringify(want)) { passed++; return; } failed++; console.log(`FAIL ${name}\n     got:  ${JSON.stringify(got)}\n     want: ${JSON.stringify(want)}`); };

const token = (id, name, x = {}) => ({ id, name, types: ['Creature'], token: true, text: '', power: 2, toughness: 2, basePower: 2, baseToughness: 2, tapped: false, ...x });
const flying = { keywords: ['Flying'], text: 'Flying' }, decayed = { keywords: ['Flying', 'Decayed'], text: "Flying\nDecayed (This creature can't block. When it attacks, sacrifice it at end of combat.)" };
const some = (n, from, f) => Array.from({ length: n }, (_, i) => f(from + i));
/** The block question: your creatures, theirs that attack you, may(blocker, attacker). */
function question(mine, theirs, may = () => true, life = 40) {
  const m = JSON.parse(fs.readFileSync(path.join(root, 'bridge/web/app/table/fixtures/r18a-block.json'), 'utf8')), q = [].concat(m)[0], [me, foe] = q.state.players;
  me.life = life; me.battlefield = mine; foe.battlefield = [...foe.battlefield.filter(c => c.types.includes('Land')), ...theirs];
  q.state.combat = theirs.map(c => ({ ...c, attacking: 'You', blockedBy: [] }));
  q.options = mine.flatMap(b => theirs.filter(a => may(b, a)).map(a => ({ card: b, attacker: a }))).map((o, id) => ({ ...o, id, label: `${o.card.name} blocks ${o.attacker.name}` }));
  q.max = q.options.length;
  return [q];
}
async function table(b, messages, phone) {
  const { ctx, page: p, close } = await b.open(fakeServer(), { web: WEB, phone });
  await ctx.route('**/fixtures/made-up.json', r => r.fulfill({ json: messages }));
  await p.goto(`${ORIGIN}/app/table/standalone.html?fixture=made-up&steps=reply`); p.setDefaultTimeout(5000); await sleep(1500);
  const d = messages[0];
  return {
    p, close,
    click: async (id, n = 1) => { for (let i = 0; i < n; i++) { await p.locator(`.tw-card[data-cid="${id}"]`).first().click({ position: { x: 20, y: phone ? 40 : 20 } }); await sleep(250); } },
    /** The cards of a player's side with this name: "Zombie Token ×4: 3 …" = the count and what stands on the pile. */
    cards: name => p.evaluate(name => [...document.querySelectorAll('.tw-card[data-cid]')].filter(e => e.offsetWidth && e.closest('[data-row]') && (e.getAttribute('aria-label') || '').includes(name))
      .map(e => [e.querySelector(':scope > .tw-countb')?.textContent || '1', e.querySelector(':scope > .tw-stackn')?.innerText.replace(/\s+/g, ' ').trim() || ''].filter(Boolean).join(' ')), name),
    chips: () => p.evaluate(() => [...document.querySelectorAll('.tw-chip')].filter(x => x.offsetWidth).map(x => x.innerText.replace(/\s+/g, ' ').trim())),
    toasts: () => p.evaluate(() => [...document.querySelectorAll('.tw-toast')].map(x => x.innerText.trim())),
    press: async re => { await p.locator('.tw-actions button').filter({ hasText: re }).first().click(); await sleep(400); },
    shot: async n => { if (SHOTS) await p.screenshot({ path: path.join(SHOTS, `${n}${phone ? '-phone' : ''}.png`) }); },
    sent: () => p.evaluate(() => window.__lastReply?.choose || null).then(ids => ids && ids.map(i => `${d.options[i].card.id}>${d.options[i].attacker.id}`).sort().join(' ')),
  };
}
const cases = {}, wurm = token(500, 'Craw Wurm', { token: false, power: 6, toughness: 4 }), tribbles = n => some(n, 600, i => token(i, 'Tribble Token', { power: 1, toughness: 1 }));

for (const phone of [false, true]) {
  const at = phone ? 'phone: ' : '', open = 'unblocked', inChips = l => phone ? [] : l;   // (a phone says it on the cards alone: count, line and skull; the words hid the creatures)
  cases[at + 'mixed pile'] = async b => {
    // fb-0260: seven Zombies look alike, four of them have decayed and can't block
    const z = [...some(3, 101, i => token(i, 'Zombie Token', flying)), ...some(4, 104, i => token(i, 'Zombie Token', decayed))];
    const t = await table(b, question(z, [wurm, ...tribbles(4)], c => c.id < 104), phone);
    await t.shot('block-mixed-1');
    eq(at + 'Zombies that can block and Zombies with decayed are two piles', await t.cards('Zombie'), ['×3', '×4']);
    await t.click(500); await t.click(101, 3); await t.shot('block-mixed-2');
    eq(at + '... all three block', (await t.cards('Zombie'))[0].replace('− ', ''), '×3 ×3');
    await t.close();
  };
  cases[at + 'seven of seven'] = async b => {
    // every creature that may block does, one for each attacker of a pile, then several on one attacker
    const t = await table(b, question(some(7, 101, i => token(i, 'Zombie Token', flying)), [wurm, ...tribbles(9)]), phone);
    await t.click(600); await t.click(101, 7); await t.shot('block-seven');
    eq(at + 'seven clicks on the pile: seven block', (await t.cards('Zombie'))[0].replace('− ', ''), '×7 ×7');
    eq(at + '... two Tribbles are still open, said on their pile', await t.cards('Tribble'), ['×9 2 ' + open]);
    eq(at + '... and in the box', (await t.chips()).filter(x => /^Not blocked/.test(x)), inChips(['Not blocked: Craw Wurm, Tribble Token ×2']));
    eq(at + '... one line for the seven blocks', (await t.chips()).filter(x => /→/.test(x)).map(x => x.replace(/\s*☠\s*|\s+/g, ' ')), inChips(['Zombie Token ×7 → Tribble Token ×7 7 Tribble Token die']));
    await t.press(/^Block/);
    eq(at + '... each blocks another Tribble', await t.sent(), some(7, 0, i => `${101 + i}>${600 + i}`).join(' ')); await t.close();
    const u = await table(b, question(some(7, 101, i => token(i, 'Zombie Token', flying)), [wurm, ...tribbles(4)]), phone);
    await u.click(500); await u.click(101, 5); await u.click(600); await u.click(101, 2); await u.shot('block-gang'); await u.press(/^Block/);
    eq(at + 'five on one attacker, the other two on a pile', await u.sent(), '101>500 102>500 103>500 104>500 105>500 106>600 107>601'); await u.close();
  };
  cases[at + 'open and lethal'] = async b => {
    // fb-0261: "I block everything and it still says 4 damage, LETHAL": four Tribbles of the pile are open
    const t = await table(b, question(some(5, 101, i => token(i, 'Zombie Token', flying)), [wurm, ...tribbles(5)], () => true, 4), phone);
    await t.click(500); await t.click(101); await t.click(600); await t.click(101); await t.shot('block-lethal');
    eq(at + 'four of five Tribbles unblocked', await t.cards('Tribble'), ['×5 4 ' + open]);
    eq(at + 'the box says where the damage comes from', (await t.chips()).filter(x => /damage|Not blocked/.test(x)), ['4 damage to you — LETHAL', ...inChips(['Not blocked: Tribble Token ×4'])]);
    await t.click(101, 3); eq(at + 'one more is open', await t.cards('Tribble'), ['×5 1 ' + open]); await t.close();
  };
  cases[at + 'mixed attackers'] = async b => {
    // three of six Tribbles fly: your ground creature can block the others only
    const t = await table(b, question([token(101, 'Bear Token')], [...tribbles(3), ...some(3, 610, i => token(i, 'Tribble Token', { power: 1, toughness: 1, ...flying }))], (x, a) => a.id < 610), phone);
    eq(at + 'attackers you can block and those you can\'t are two piles', await t.cards('Tribble'), ['×3', '×3']); await t.close();
  };
  /** fb-0324: the stop as you are attacked, which comes before the block question. */
  const stop = (q, x) => ({ ...JSON.parse(JSON.stringify(q)), kind: 'priority', seq: q.seq - 1, prompt: 'Priority', stop: 'Bob attacks you with 1 creature', options: [{ id: 0, label: 'Pass', button: 'pass' }], min: 1, max: 1, state: { ...q.state, phase: 'COMBAT_DECLARE_ATTACKERS', stack: [] }, ...x });
  const bear = token(101, 'Grizzly Bears', { token: false }), giant = token(102, 'Hill Giant', { token: false, tapped: true, power: 3, toughness: 3 }), angel = token(500, 'Serra Angel', { token: false, power: 4, toughness: 4, ...flying });
  const tapped = { card: 102, why: "Hill Giant is tapped, so it can't block." }, flies = { attacker: 500, cards: [101], why: 'Serra Angel has flying: only creatures with flying or reach can block it.' };
  const said = t => t.toasts().then(l => l.at(-1) || ''), dock = t => t.p.evaluate(() => (document.querySelector('.tw-prompt').offsetHeight ? document.querySelector('.tw-prompt').innerText : 'hidden').replace(/\s+/g, ' ').trim()), main = t => t.p.evaluate(() => document.querySelector('.tw-primary-btn').innerText);
  cases[at + 'one step early'] = async b => {
    const [q] = question([bear, giant], [wurm], c => c.id === 101), t = await table(b, [stop(q, { canBlock: true, cantBlock: [tapped] }), q], phone);
    eq(at + 'attacked: the button and the text say that blocks come next', [await main(t), /Next you choose your blockers/.test(await dock(t))], ['To blocks', true]);
    await t.click(101); eq(at + 'a creature clicked too early: what to press', await said(t), 'Not yet: press "To blocks" first, then choose who blocks.');
    await t.click(102); eq(at + '... a tapped one: why not', await said(t), tapped.why);
    await t.click(500); eq(at + '... the attacker', await said(t), 'Not yet: press "To blocks" first, then choose who blocks.'); await t.shot('block-early');
    if (phone) {   // a finger lifts the card on a phone: the same words stand on it
      await sleep(400); await t.p.locator('.tw-card[data-cid="101"]').first().tap({ position: { x: 20, y: 40 } }); await sleep(400);
      eq(at + '... with a finger', await t.p.evaluate(() => document.querySelector('.tw-lift-why')?.innerText.trim()), 'Not yet: press "To blocks" first, then choose who blocks.');
      await t.p.locator('.tw-lift-x').tap(); await sleep(800);
    }
    await t.press(/^To blocks/); await sleep(1100); await t.click(101); eq(at + '... then it blocks', await main(t), 'Block (1)'); await t.close();
  };
  cases[at + 'nothing can block'] = async b => {
    const [q] = question([bear, giant], [angel], () => false), no = 'None of your creatures can block: Serra Angel has flying.', t = await table(b, [stop(q, { canBlock: false, noBlock: no, cantBlock: [tapped, flies] })], phone);
    eq(at + 'nothing can block: said before you pass', [await main(t), (await dock(t)).includes(no)], ['Pass', true]);
    await t.click(101); eq(at + '... and on the creature', await said(t), flies.why); await t.shot('block-none'); await t.close();
  };
  cases[at + 'why not'] = async b => {
    const [q] = question([bear, giant], [wurm, angel], (x, a) => x.id === 101 && a.id === 500 && a.name === 'Craw Wurm'); q.state.combat[1].id = q.state.players[1].battlefield.at(-1).id = 501; q.cantBlock = [tapped, { ...flies, attacker: 501 }];
    q.state.players[1].battlefield.push(token(502, 'Tribble Token')); q.state.combat.push({ ...token(502, 'Tribble Token'), attacking: q.state.players[1].name, blockedBy: [] });   // (only its owner is there to stand for the third player)
    const t = await table(b, [q], phone);
    await t.click(102); eq(at + 'a tapped creature says so', await said(t), tapped.why);
    await t.click(501); eq(at + 'an attacker nothing can block says why', await said(t), flies.why);
    await t.click(502); eq(at + 'an attacker of somebody else', await said(t), `Tribble Token attacks ${q.state.players[1].name}, not you.`); await t.close();
  };
  cases[at + 'menace'] = async b => {
    const [q] = question([bear, token(103, 'Giant Spider', { token: false })], [wurm]); q.needs = [{ attacker: 500, need: 2 }];
    const t = await table(b, [q], phone), short = 'Craw Wurm needs 2 blockers, it has 1'; await sleep(700);
    await t.click(101); eq(at + 'one blocker on menace: the box says it needs two', (await t.chips()).includes(short), true);
    await t.press(/^Block/); eq(at + '... it is not sent, and nothing is lost', [await said(t), await t.sent(), await main(t)], [short + '. Add one more or take it back.', null, 'Block (1)']); await t.shot('block-menace');
    await t.click(103); await t.press(/^Block/); eq(at + '... with a second one it goes', await t.sent(), '101>500 103>500'); await t.close();
  };
  // 0.3.6 (owner: the blocking arrows were gone before the damage was dealt, and an attacker that was blocked still pointed at him)
  cases[at + 'declared'] = async b => {
    const gob = some(6, 520, i => token(i, 'Goblin Token', { power: 1, toughness: 1 })), slugs = some(5, 111, i => token(i, 'Slug Token', { power: 1, toughness: 1 })), foes = [wurm, { ...angel, id: 501 }, ...gob];
    const [q] = question([bear, giant, ...slugs], foes), me = q.you || 'You', foe = q.state.players[1].name;
    const board = (phase, blocks, mine = [bear, giant, ...slugs]) => { const s = JSON.parse(JSON.stringify(q.state)); s.phase = phase; s.players[0].battlefield = mine; s.combat = foes.map(c => ({ ...c, attacking: me, blockedBy: (blocks[c.id] || []).map(id => [bear, giant, ...slugs].find(x => x.id === id)).filter(x => mine.includes(x)), ...(blocks[c.id] ? { blocked: true } : {}) })); return s; };
    const say = (event, state) => ({ type: 'update', event, turn: q.state.turn, log: [], state });
    const one = { 500: [101] }, two = { 500: [101, 102] }, many = { 500: [101, 102, 111], 501: [112], 520: [113], 521: [114], 522: [115] };
    const t = await table(b, [say('BlockersDeclared', board('COMBAT_DECLARE_BLOCKERS', one))], phone);
    const tell = async (...m) => { await t.p.evaluate(m => window.__sock.emit(m), say(...m)); await sleep(500); };
    const see = () => t.p.evaluate(() => { const g = s => [...document.querySelectorAll('.tw-arrows ' + s + ', svg ' + s)].filter((e, i, a) => a.indexOf(e) === i && e.querySelector('.tw-aline')); return { blue: g('.tw-arrow-block').length, red: g('.tw-arrow-attack').length, faded: document.querySelectorAll('.tw-asec').length }; });
    await sleep(400); const open = 2;   // the angel and one line for the pile of Goblins
    eq(at + 'a declared block: its line, and no long arrow from the attacker it holds', await see(), { blue: 1, red: open, faded: 0 }); await t.shot('block-held');
    await sleep(3500); eq(at + '... seconds later it is still there', (await see()).blue, 1);
    await tell('TurnPhase', board('COMBAT_FIRST_STRIKE_DAMAGE', two)); eq(at + 'two blockers on one attacker, first strike', (await see()).blue, 2);
    await tell('DamageDealt', board('COMBAT_DAMAGE', two)); eq(at + 'while the damage is dealt', (await see()).blue, 2);
    await tell('CreatureDied', board('COMBAT_DAMAGE', two, [bear, ...slugs])); eq(at + 'a blocker that is gone takes its line with it, the attacker stays held', await see(), { blue: 1, red: open, faded: 0 });
    await tell('BlockersDeclared', board('COMBAT_DECLARE_BLOCKERS', many)); await t.shot('block-held-many');
    const crowd = await see(); eq(at + 'many against many: every blocker has its line', crowd.blue >= (phone ? 5 : 7), true);
    if (!phone) {   // (a finger's tap opens the card there; the same class)
      await t.p.locator('.tw-card[data-cid="500"]').first().hover({ position: { x: 14, y: 40 }, force: true }); await sleep(500);
      eq('the attacker under the mouse: its three lines come forward, nothing fades', await t.p.evaluate(() => [document.querySelectorAll('.tw-arrow-block.tw-alead').length, document.querySelectorAll('.tw-asec').length]), [3, 0]);
      await t.p.mouse.move(3, 300);
    }
    await tell('TurnPhase', board('COMBAT_END', two)); eq(at + 'combat over: no lines', await see().then(x => [x.blue, x.red]), [0, 0]); await t.close();
    const again = await table(b, [say('TurnPhase', board('COMBAT_DAMAGE', two))], phone); await sleep(400);
    eq(at + 'the page loaded again in the middle of it: the lines are there', await again.p.evaluate(() => [...document.querySelectorAll('.tw-arrow-block')].filter(e => e.querySelector('.tw-aline')).length), 2); await again.close();
  };
  cases[at + 'space twice'] = async b => {
    const [q] = question([bear], [wurm]), t = await table(b, [stop(q, { canBlock: true, cantBlock: [] }), q], phone);
    await t.p.keyboard.press('Space'); await sleep(550); await t.p.keyboard.press('Space'); await sleep(300);
    eq(at + 'Space pressed twice does not run through the blocks', [await main(t), (await t.p.evaluate(() => window.__replies.length))], ['No blocks', 1]);
    await sleep(1400); await t.p.keyboard.press('Space'); await sleep(300); eq(at + '... a press you meant does (after a pause of 1.5 s)', await t.p.evaluate(() => window.__replies.length), 2); await t.close();
  };
}

const b = await browser();
try {
  for (const [name, run] of Object.entries(cases)) {
    if (only.length && !only.some(o => name.includes(o))) continue;
    try { await run(b); } catch (e) { failed++; console.log(`FAIL ${name} stopped: ${e && e.message || e}`); }
  }
  eq('no page errors', b.errors, []);
} finally { await b.close(); }
console.log(failed ? `${failed} FAILED` : `ALL ${passed} PASSED`);
process.exitCode = failed || !passed ? 1 : 0;
