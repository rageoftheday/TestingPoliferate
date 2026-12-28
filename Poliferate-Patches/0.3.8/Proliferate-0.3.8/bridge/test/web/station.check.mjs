// fb-0379, fb-0337: "I can't use Evendo's ability that adds {G} for each creature": a click asked to station it again also when it had its
// 12 counters, and nothing said how many it needs
import fs from 'node:fs';
import path from 'node:path';
export default async ({ eq, page, root }) => {
  const { stationOf, stationHow, planetMana, tidyDecision } = await page('table/util.js');
  const evendo = n => ({ id: 1, name: 'Evendo, Waking Haven', counters: n ? { Charge: n } : undefined,
    text: 'This land enters tapped.\n\nSTATION 12+ {G}, {T}: Add {G} for each creature you control.\n\n{T}: Add {G}.\n\n Station (Tap another creature you control: Put charge counters equal to its power on this Planet. Station only as a sorcery.)' });
  const gives = '{G}, {T}: Add {G} for each creature you control.';
  eq('its counters and its next level', [stationOf(evendo(0)), stationOf(evendo(5)), stationOf(evendo(12)), stationOf({ text: 'Add {G}.' })],
    [{ have: 0, need: 12, gives }, { have: 5, need: 12, gives }, { have: 12, need: 0, gives: '' }, null]);
  eq('two levels: the next one', [2, 5, 12].map(n => stationOf({ text: 'STATION 3+\nWhenever you cast an artifact spell, draw a card.\nSTATION 12+\nFlying', counters: { CHARGE: n } }).need), [3, 12, 0]);
  const ask = n => tidyDecision({ kind: 'select', min: 1, max: 1, source: evendo(n), abilityText: 'Station (Tap another creature you control: ...)', prompt: 'Evendo, Waking Haven\n - Station (...)\nSelect a(n) Creature.Other to tap (1 left)', options: [] });
  eq('the question says it', [ask(5).prompt, ask(5).station], [`Evendo, Waking Haven\nTap another creature: its power is added as charge counters. 5 of 12 so far, for: ${gives}`, true]);
  // the click on it, with the real code of decide.js
  const src = fs.readFileSync(path.join(root, 'bridge/web/app/table/decide.js'), 'utf8').replace(/\r/g, '');
  const from = src.indexOf('        const real = handMana(d)'), to = src.indexOf('        // fb-0394 (the third to miss it');
  const click = (n, labels) => {
    const said = [], c = evendo(n), opts = labels.map((label, id) => ({ id, label, mana: label.startsWith('Tap'), card: { id: 1 } }));
    const real = new Function('stationHow', 'planetMana', 'ctx', 'd', 'opts', 'id', 'handMana', 'ownUse', `${src.slice(from, to)}; return real;`)(stationHow, planetMana, { me: 'You', findCard: () => c, player: () => ({ battlefield: [c] }), toast: t => said.push(t) }, {}, opts, 1, () => false, () => false);
    return [said[0] || '', (real || []).map(o => o.label.replace(/^.*?#1\): /, ''))];
  };
  const G = 'Tap for mana: Evendo, Waking Haven (You, #1): {T}: Add {G}.', S = 'Activate Evendo, Waking Haven (You, #1): Station (Tap another creature)', M = `Tap for mana: Evendo, Waking Haven (You, #1): ${gives}`;
  eq('12 counters: the mana is offered next to Station', click(12, [G, M, S]), ['', [gives, 'Station (Tap another creature)']]);
  eq('5 counters, your main phase: Station', click(5, [G, S]), ['', ['Station (Tap another creature)']]);
  eq('5 counters, any other time: how to', click(5, [G])[0], 'Evendo, Waking Haven has 5 of 12 charge counters. To add more, click it in your own main phase and tap another creature.');
  eq('12 counters on another turn: the mana', click(12, [G, M]), ['', [gives]]);
  // the same card tapped on a phone: the buttons on its big picture (touch.js)
  const touch = fs.readFileSync(path.join(root, 'bridge/web/app/table/touch.js'), 'utf8').replace(/\r/g, '');
  const line = touch.match(/  const realOpts = .*/)[0];
  const tap = n => new Function('planetMana', 'ctx', 'optsFor', `${line}\n return realOpts({}, 1);`)(planetMana, { decide: { handMana: () => false, ownUse: () => false }, findCard: () => evendo(n) },
    () => [G, M, S].map(label => ({ label, mana: label.startsWith('Tap') }))).map(o => o.label.replace(/^.*?#1\): /, ''));
  eq('tapped on a phone: the mana next to Station', tap(12), [gives, 'Station (Tap another creature)']);
  // fb-0394: a land with nothing else to do: its big picture has a "Tap for mana" button; a card in hand never gets one
  const shown = touch.match(/  const shownOpts = .*/)[0], land = zone => new Function('planetMana', 'ctx', 'optsFor', `${line}\n${shown}\n return [shownOpts({}, 1, '${zone}').length, realOpts({}, 1).length];`)(() => false, { decide: { handMana: () => false, ownUse: () => false }, findCard: () => ({ name: 'Mountain' }) }, () => [{ label: 'Tap for mana: Mountain', mana: true }]);
  eq('a land tapped on a phone: "Tap for mana" (the second tap still only puts it back)', [land('field'), land('hand')], [[1, 0], [0, 0]]);
  eq('tapped on a phone: it says how many counters are missing', /zone === 'field' && lifted\.e\.closest\('\.tw-myfield'\) && stationHow\(c\)/.test(touch), true);
};
