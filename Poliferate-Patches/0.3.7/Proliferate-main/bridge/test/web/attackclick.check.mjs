// fb-0234 "I pick a creature, then the player, and it attacks somebody else": a click on a player (planeswalker, battle) sends
// there what was picked before it; what was set with "Attack here too", or picked after a player, stays (table/decide.js aimAttack)
import fs from 'node:fs';
import path from 'node:path';
export default async ({ eq, page, root }) => {
  const split = await page('table/split.js'), src = fs.readFileSync(path.join(root, 'bridge/web/app/table/decide.js'), 'utf8').replace(/\r/g, '');
  const fn = name => new RegExp(`\\n  function ${name}\\([\\s\\S]*?\\n?  ?\\}\\n(?=  [^ ]|\\n)`).exec(src)?.[0] || '';
  const lets = [...src.matchAll(/\n  let (?:loose|filled|aimFirst|tookOut|splitCard|fullCue|lastAtkClick|defender|atk) =[^\n]*/g)].map(m => m[0]).join('');
  const code = `${lets}\n${/\n  const mustCards = [^\n]*/.exec(src)[0]}\n${/\n  const isMinus = [^\n]*/.exec(src)[0]}\n${/\n  const rulesNow = [^\n]*/.exec(src)?.[0] || ''}\n${['mustCount', 'defenders', 'bestOpt', 'barredBy', 'elsewhereNote', 'settled', 'aimAttack', 'toggleAttacker', 'onPlayerClick'].map(fn).join('')}
    const open = () => { const d = ctx.decision, defs = defenders(d); defender = defs.find(x => ctx.player(x)); const mustSet = mustCards(d); ${/\n(?:      \/\/ no\. 46[^\n]*\n      if \(rules\.legal[^\n]*\n      else |      )for \(const id of mustSet\) if \(!atk\.has\(id\)\) \{[^\n]*(?:\n      trimAttack[^\n]*)?(?:\n      filled = [^\n]*)?/.exec(src)[0].replace(/^/, "const rules = typeof rulesNow === 'undefined' ? null : rulesNow(d);")} };
    return { open, card: (id, ev) => { lastAtkClick = { id: null, at: 0 }; toggleAttacker(id, ev); }, player: onPlayerClick, now: () => ctx.decision.options.filter(o => atk.get(o.card.id) === o.id).map(o => o.card.name + '>' + o.defender).join(' ') };`;
  /** cards: name -> what it can attack ("!Bob" = goaded so that it must attack Bob or whoever else has the mark; "?Bob" = Bob too, when those have no room) */
  const table = (cards, piles = {}, rules = null) => {
    const options = [], ids = new Map(Object.keys(cards).map((n, i) => [n, i + 1])), says = [];
    for (const [name, defs] of Object.entries(cards)) for (const x of defs) {
      const next = x[0] === '?', must = next || x[0] === '!', to = x.replace(/[!?]/, '');
      options.push({ id: options.length, card: { id: ids.get(name), name, ...(must ? { goadedBy: ['Ann', 'Bob', 'Cas'].filter(p => !defs.includes('!' + p)) } : {}) }, defender: to, ...(to === 'Jace' ? { defenderId: 99 } : {}), ...(must ? { mustAttack: true, mustBest: !next } : {}), ...(next ? { mustNext: true } : {}) });
    }
    const ctx = { me: 'Me', anim: { shake() {} }, state: rules && { attackRules: { ...rules, legal: (rules.legal || []).map(l => ({ card: ids.get(l.split('>')[0]), defender: l.split('>')[1] })) } }, decision: { kind: 'attack', options }, player: n => ['Me', 'Ann', 'Bob', 'Cas'].includes(n) ? { name: n } : null, pileMembers: id => (piles[id] || []), findCard: () => null, toast: t => says.push(t) };
    const t = new Function('ctx', 'cardEl', 'render', 'splitOf', 'sendTo', 'attackRules', 'tooMany', 'trimAttack', 'limitSaid', 'setSplit', 'sendRest', 'isCreature', 'stackFull', 'queueInput', 'defenderCard', 'performance', 'stackOf', code)(ctx, () => null, () => room(), split.splitOf, split.sendTo, split.attackRules, split.tooMany, split.trimAttack, split.limitSaid, split.setSplit, split.sendRest, () => true, () => {}, () => {}, () => null, performance, id => [id, ...(piles[id] || [])]);
    const room = () => { const d = ctx.decision, atk = new Map(d.options.filter(o => t.now().split(' ').includes(o.card.name + '>' + o.defender)).map(o => [o.card.id, o.id])); split.goadRoom?.(atk, d.options, split.attackRules(d, ctx.state)); };   // renderAttack does this
    t.open(); room();
    return { says, now: t.now, click: (...what) => { for (const w of what) ids.has(w) ? t.card(ids.get(w)) : w === 'Jace' ? t.card(99) : w[0] === '+' ? t.player(w.slice(1), true) : t.player(w); return t.now(); } };
  };
  const all = ['Ann', 'Bob', 'Cas', 'Jace'], two = { Bear: all, Elf: all }, three = { ...two, Ox: all };
  eq('a creature, then the player', table(two).click('Bear', 'Cas'), 'Bear>Cas');
  eq('several creatures, then the player', table(three).click('Bear', 'Elf', 'Ox', 'Bob'), 'Bear>Bob Elf>Bob Ox>Bob');
  eq('split: creature, player, creature, player', table(two).click('Bear', 'Cas', 'Elf', 'Bob'), 'Bear>Cas Elf>Bob');
  eq('the player first, as before', table(two).click('Cas', 'Bear', 'Bob', 'Elf'), 'Bear>Cas Elf>Bob');
  eq('changed your mind: the last player clicked before the next creature counts', table(two).click('Bear', 'Cas', 'Bob', 'Elf', 'Ann'), 'Bear>Cas Elf>Bob');
  eq('"Attack here too" leaves the others where they are', table(three).click('Bear', '+Bob', 'Elf', '+Cas', 'Ox'), 'Bear>Ann Elf>Bob Ox>Cas');
  eq('and what it set stays when a player is clicked later', table(three).click('Bear', '+Bob', 'Elf', 'Cas', 'Ox'), 'Bear>Ann Elf>Bob Ox>Cas');
  eq('a planeswalker or battle', table(two).click('Bear', 'Jace', 'Elf', 'Bob'), 'Bear>Jace Elf>Bob');
  eq('a creature, then the player it attacks already', table(two).click('Bear', 'Ann', 'Elf', 'Bob'), 'Bear>Ann Elf>Bob');
  const goad = { Toxrill: ['!Bob', '!Ann'], Bear: all };
  eq('goaded, filled in: goes to the player you click', table(goad).click('Bob'), 'Toxrill>Bob');
  eq('goaded, clicked, then the player', table(goad).click('Toxrill', 'Bob'), 'Toxrill>Bob');
  eq('goaded by the player you click: it stays, the other one goes', table(goad).click('Bear', 'Cas'), 'Toxrill>Bob Bear>Cas');
  { const t = table({ Bear: ['Ann', 'Bob'] }); eq('a creature that can\'t attack them stays, and it is said', [t.click('Bear', 'Cas'), t.says], ['Bear>Ann', ['None of your creatures can attack Cas right now.']]); }
  { const t = table({ Bear: ['Ann', 'Bob'], Elf: all }); eq('one of two can', [t.click('Bear', 'Elf', 'Cas'), t.says], ['Bear>Ann Elf>Cas', ["Bear can't attack Cas, so it attacks Ann"]]); }
  { const t = table({ R1: all, R2: all, R3: all }, { 1: [2, 3] }); eq('two of a stack, then the player; the third to another', t.click('R1', 'R1', 'Bob', 'R1', 'Cas').split(' ').sort().join(' '), 'R1>Bob R2>Bob R3>Cas'); }
  // no. 46: two goaded creatures, but only one may attack (Silent Arbiter), or only so many one player (Crawlspace)
  const goads = { Ox: ['!Ann', '!Bob'], Elf: ['!Ann', '!Bob'], Bear: ['Ann', 'Bob', 'Cas'] }, arbiter = { max: 1, legal: ['Ox>Ann'] };
  eq('Silent Arbiter: one is filled in', table(goads, {}, arbiter).now(), 'Ox>Ann');
  eq('the other one instead', table(goads, {}, arbiter).click('Elf'), 'Elf>Ann');
  eq('and to the player you click', table(goads, {}, arbiter).click('Elf', 'Bob'), 'Elf>Bob');
  { const t = table(goads, {}, arbiter); eq('not one that is free to stay home', [t.click('Bear'), t.says], ['Ox>Ann', ['Only 1 creature can attack each combat, and Ox must attack.']]); }
  eq('no goad: the next creature takes the place', table(two, {}, { max: 1 }).click('Bear', 'Elf', 'Bob'), 'Elf>Bob');
  { const t = table(three, {}, { each: [{ defender: 'Bob', max: 2 }] }); eq('Crawlspace: two go to Bob, the third stays where it was', [t.click('Bear', 'Elf', 'Ox', 'Bob'), t.says], ['Bear>Bob Elf>Bob Ox>Ann', ['Only 2 creatures can attack Bob each combat']]); }
  { const t = table(three, {}, { each: [{ defender: 'Bob', max: 2 }] }); eq('Crawlspace: a third one at Bob', [t.click('Bob', 'Bear', 'Elf', 'Ox'), t.says], ['Bear>Bob Elf>Bob', ['Only 2 creatures can attack Bob each combat. Take one back first.']]); }
  // goaded by Bob and Cas, and only two can attack Ann (Crawlspace): the other two attack Bob or Cas, nobody else does
  const four = Object.fromEntries(['Ox', 'Elf', 'Bear', 'Cat'].map(n => [n, ['!Ann', '?Bob', '?Cas']])), crawl = { each: [{ defender: 'Ann', max: 2 }], legal: ['Ox>Ann', 'Elf>Ann', 'Bear>Bob', 'Cat>Bob'] };
  eq('goaded by two, a limit at the third: all four are filled in', table(four, {}, crawl).now(), 'Ox>Ann Elf>Ann Bear>Bob Cat>Bob');
  eq('one of the two that found no room goes to the other player', table(four, {}, crawl).click('+Cas', 'Bear'), 'Ox>Ann Elf>Ann Bear>Cas Cat>Bob');
  eq('one of them to Ann instead: the one it replaces takes its place', table(four, {}, crawl).click('Bear').split(' ').sort().join(' '), 'Bear>Ann Cat>Bob Elf>Ann Ox>Bob');
  eq('and a click on the other player sends both there', table(four, {}, crawl).click('Cas'), 'Ox>Ann Elf>Ann Bear>Cas Cat>Cas');
  eq('the ones at Ann stay there: she would have room', table(four, {}, crawl).click('Bob', 'Ox', 'Ox'), 'Ox>Ann Elf>Ann Bear>Bob Cat>Bob');
  if (split.sendRest) {
    const options = Object.keys(four).flatMap((n, i) => ['Ann', 'Bob', 'Cas'].map((x, k) => ({ id: i * 3 + k, card: { id: i }, defender: x, mustAttack: true, mustBest: !k, ...(k ? { mustNext: true } : {}) }))), rules = { max: Infinity, each: new Map([['Ann', 2]]) };
    const atk = new Map([[0, 0], [1, 3]]);
    split.sendRest(atk, [0, 1, 2, 3], options, 'Cas', rules);
    eq('"All to Cas": two at Ann, the others at Cas', [...split.splitOf(atk, [0, 1, 2, 3], options)], [['Ann', 2], ['Cas', 2]]);
    const none = new Map(); split.sendRest(none, [0, 1], options, 'Cas', rules);
    eq('nobody goes to Cas while Ann has room', none.size, 0);
  } else eq('the attack screen knows where goaded creatures go when there is no room', false, true);
  if (split.attackRules) {
    const d = { prompt: 'Declare attackers (choose none to not attack). Last try was invalid: At most 1 creature can attack each combat (you sent 2)', options: [] };
    eq('without the rules (an older host): from the refusal', split.attackRules(d, {}).max, 1);
    eq('one player', [...split.attackRules({ ...d, prompt: 'At most 2 creatures can attack Bob each combat (you sent 3)' }, {}).each], [['Bob', 2]]);
  }
  eq('the button keeps, a click on the panel or a phone\'s chip sends', [/ctx\.aimAt\(x, true\)/.test(src), /ctx\.aimAt = \(name, keep\) => \{[^\n]*onPlayerClick\(name, keep\)/.test(fs.readFileSync(path.join(root, 'bridge/web/app/table/table.js'), 'utf8'))], [true, true]);
};
