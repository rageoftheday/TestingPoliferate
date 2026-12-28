// 0.3.6 (fb-0242): Play setup's "Free first mulligan" (views/play.js) and what the mulligan window says (table/dialogs.js)
// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import fs from 'node:fs'; import path from 'node:path';
export default async ({ eq, root }) => {
  const read = f => fs.readFileSync(path.join(root, 'bridge/web/app', f), 'utf8').replace(/\r/g, '');
  const cut = (s, a, b) => { const i = s.indexOf(a), j = s.indexOf(b, i); eq(`found: ${a.trim()}`, i > 0 && j > i, true); return s.slice(i, j); };
  const src = read('views/play.js'), win = read('table/dialogs.js');
  const saved = cut(src, '    freeMulligan: saved.', '\n'), logic = cut(src, '  const canFreeMull = ', '  // 0.3.4 (fb-0119'), send = cut(src, '      if (st.freeMulligan &&', '\n');
  const visit = (lobby, click, now = {}) => {
    const { practising = false, ...table } = now, on = { '#mullBox': {}, '#freeMull': {} }; let kept = lobby;
    const st = { format: 'commander', oppCount: 1, ...new Function('saved', `return {${saved}\n};`)(lobby), ...table };
    const env = { $: s => on[s], st, practice: { on: () => practising }, persist: () => { kept = JSON.parse(JSON.stringify(st)); } };
    const run = new Function('env', `const { $, st, practice, persist } = env;\n${logic}\nreturn { drawFreeMull, start() { const body = {};\n${send}\nreturn body; } };`)(env);
    run.drawFreeMull();
    if (click != null) on['#freeMull'].onchange({ target: { checked: click } });
    run.drawFreeMull();
    return { shown: !on['#mullBox'].hidden, ticked: on['#freeMull'].checked, sent: run.start(), kept };
  };
  const first = visit({});
  eq('two players: shown, off, not sent', [first.shown, first.ticked, first.sent], [true, false, {}]);
  const chosen = visit({}, true);
  eq('ticked: sent and remembered', [chosen.ticked, chosen.sent, chosen.kept.freeMulligan], [true, { freeMulligan: true }, true]);
  const next = visit(chosen.kept);
  eq('the next visit', [next.shown, next.ticked, next.sent], [true, true, { freeMulligan: true }]);
  eq('off again', [visit(chosen.kept, false).sent, visit(chosen.kept, false).kept.freeMulligan], [{}, false]);
  for (const [what, now, there] of [['three players', { oppCount: 2 }, false], ['four players', { oppCount: 3 }, false], ['Brawl', { format: 'brawl' }, false], ['Brawl 100', { format: 'brawl100' }, false],
    ['Practice', { practising: true }, false], ['Constructed', { format: 'constructed' }, true], ['Oathbreaker', { format: 'oathbreaker' }, true]])
    eq(what, [visit(chosen.kept, null, now).shown, visit(chosen.kept, null, now).sent], [there, there ? { freeMulligan: true } : {}]);

  // the window: "Free mulligan" only while the first one is
  const cost = new Function('d', 'ctx', 'n', `${cut(win, '    const multi = ', '    f.body.append')} return cost;`);
  const two = { state: { players: [1, 2] } }, four = { state: { players: [1, 2, 3, 4] } };
  eq('two players', [0, 1, 2].map(n => cost({}, two, n)), [1, 2, 3]);
  eq('two players, free first', [0, 1, 2].map(n => cost({ freeFirst: true }, two, n)), [0, 1, 2]);
  eq('four players', [0, 1].map(n => cost({ freeFirst: true }, four, n)), [0, 1]);
};
