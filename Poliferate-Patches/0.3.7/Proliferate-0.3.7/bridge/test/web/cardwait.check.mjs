// Settings, Card updates: cards that wait for a newer version of Proliferate are no failure (views/settings.js; fb-0215)
// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import fs from 'node:fs'; import path from 'node:path';
export default async ({ eq, root }) => {
  const src = fs.readFileSync(path.join(root, 'bridge/web/app/views/settings.js'), 'utf8').replace(/\r/g, '');
  const fails = fs.readFileSync(path.join(root, 'bridge/web/app/common/cardfail.js'), 'utf8').replace(/\r/g, '').replace(/^export /gm, '');
  const { cardsWaitText, failedCardsKey } = new Function(`${fails}\nreturn { cardsWaitText, failedCardsKey };`)();
  const cut = (a, b) => { const i = src.indexOf(a); return i < 0 ? '' : src.slice(i, src.indexOf(b, i) + b.length); };
  const { checkHtml, resultHtml } = new Function('esc', 'icon', 'plural', 'day', 'shortSha', 'autoLine', 'lastStatus', 'document', 'cardsWaitText',
    `${cut('  const checkHtml = c => {', '\n  };\n')}\n${cut('  const resultHtml = r => {', '\n  };\n')}\nreturn { checkHtml, resultHtml };`)(
    String, () => '', (n, w) => `${n} ${w}${n === 1 ? '' : 's'}`, String, String, () => '', null, { documentElement: { classList: { contains: () => false } } }, cardsWaitText);
  eq('the words', [cardsWaitText(1), cardsWaitText(116)], ['You have every card this version can use. 1 newer one waits for the next update.', 'You have every card this version can use. 116 newer ones wait for the next update.']);
  const text = h => h.replace(/<[^>]*>/g, ' ').replace(/\s+/g, ' ').trim(), kind = h => (/class="notice (\w+)"/.exec(h) || [])[1];
  // the notice with "Card updates: not installed" and "Try again" (updates.js) comes only with a key
  const job = { kind: 'update', running: false, startedAt: 7, phase: 'Done', result: { needsNewerEngine: 116 } };
  eq('no notice of a failure when only waiting cards are left', [failedCardsKey(job), failedCardsKey({ ...job, error: 'None of these cards could be installed. The first: Bad (no Name: line).' })], ['', 'cards-failed:7']);
  // a player, Dec 23: 209 cards went in, 116 were left out; Install again: "The card update failed", "Installed 0 cards"
  const waits = n => Array.from({ length: n }, (_, i) => ({ name: 'Card ' + i, error: 'uses "X$"', newerEngine: true }));
  const none = { cards: 0, tokens: 0, editions: 0 };
  let h = resultHtml({ installed: none, failed: waits(116) });
  eq('only waiting cards: calm words', [kind(h), text(h).includes(cardsWaitText(116)), /Installed 0|fail|not installed/i.test(text(h))], ['info', true, false]);
  eq('and which ones', (h.match(/<li>/g) || []).length, 116);
  h = resultHtml({ installed: { ...none, cards: 209 }, failed: waits(116) });
  eq('some went in, the rest waits: good', [kind(h), /Installed 209 cards\./.test(text(h)), text(h).includes(cardsWaitText(116)), /not installed/.test(text(h))], ['good', true, true, false]);
  h = resultHtml({ installed: none, failed: [...waits(3), { name: 'Bad', error: 'no Name: line', newerEngine: false }] });
  eq('a broken one: still a warning', [kind(h), /You have every card/.test(text(h))], ['warn', false]);
  const found = { counts: { cards: { new: 6, changed: 109 }, editions: { new: 0, changed: 0 }, tokens: { new: 0, changed: 1 } }, sampleNew: ['Clam I Am'], sampleChanged: [], new: 6, changed: 110 };
  h = checkHtml({ ...found, usable: 0 });
  eq('the check: nothing to install', [/Nothing new to install/.test(text(h)), text(h).includes(cardsWaitText(116)), /Clam I Am/.test(h)], [true, true, false]);
  h = checkHtml({ ...found, usable: 2 });
  eq('two can go in: the list as before', [/Nothing new to install/.test(text(h)), /6 new cards, 109 changed cards/.test(text(h))], [false, true]);
  h = checkHtml(found);
  eq('a check saved by an older version', /6 new cards, 109 changed cards/.test(text(h)), true);
};
