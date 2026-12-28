// Your numbers (0.3.6): the words, the strip of games, Home's link and the result screen's line. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
export default async ({ eq, page }) => {
  const N = await page('common/numbers.js');
  eq('records and shares', [N.record({ wins: 7, losses: 10, draws: 0 }), N.record({ wins: 1, losses: 0, draws: 2 }), N.recordWords({ wins: 1, losses: 1, draws: 1 }), N.share({ wins: 1, games: 3 }), N.share({ wins: 0, games: 0 })],
    ['7–10', '1–0–2', '1 win, 1 loss, 1 draw', 33, 0]);
  eq('minutes as people say them', [24, 60, 80, 1337].map(N.howLong), ['24 min', '1 h', '1 h 20 min', '22 h']);
  eq('only a run of wins is worth a word', [{ result: 'win', n: 3 }, { result: 'win', n: 1 }, { result: 'loss', n: 5 }, null].map(N.streakText), ['3 wins in a row', '', '', '']);
  const strip = N.formStrip([{ result: 'loss', deck: '<b>', at: Date.now() }, { result: 'win', deck: 'A', at: Date.now() }], 30);
  eq('the strip: one bar a game, spoken as one sentence, names made safe', [(strip.match(/<i /g) || []).length, /1 of your last 2 games won/.test(strip), strip.includes('<b>')], [2, true, false]);
  const was = { fetch: globalThis.fetch, setTimeout: globalThis.setTimeout };
  try {
    globalThis.setTimeout = f => was.setTimeout(f, 0);
    const at = 1e12, game = (r, t) => ({ result: r, deck: 'Krenko', at: t });
    const say = (...answers) => { globalThis.fetch = async () => { const b = JSON.stringify(answers.length > 1 ? answers.shift() : answers[0]); return new Response(b, { status: 200, headers: { 'Content-Type': 'application/json' } }); }; };
    const with_ = (t, d) => ({ ok: true, games: d.games, wins: d.wins, losses: d.losses, draws: 0, form: [game(d.streak.result, t)], decks: [{ name: 'Old', lastAt: t - 9e6, games: 40, wins: 1, losses: 39, streak: { result: 'loss', n: 9 } }, { name: 'Krenko', lastAt: t, ...d }] });
    const d = { games: 9, wins: 5, losses: 4, draws: 0, streak: { result: 'win', n: 3 } };
    say(with_(at - 6e6, d), with_(at + 50, d));
    eq('the line waits for this game and speaks of its deck', await N.resultLine(at), 'Krenko is 5–4 now. That’s 3 wins in a row.');
    say(with_(at, { ...d, streak: { result: 'loss', n: 4 } }));
    eq('a loss: the record, no word about the run', await N.resultLine(at), 'Krenko is 5–4 now.');
    say(with_(at, { ...d, games: 1 }));
    eq('a first game', await N.resultLine(at), 'That was your first finished game with Krenko.');
    say(with_(at - 6e6, d));
    eq('a game that was not filed: no line', await N.resultLine(at), '');
    say({ ok: false, off: true });
    eq('no records on this server: no line, no link', [await N.resultLine(at), await N.numbersLink()], ['', null]);
  } finally { Object.assign(globalThis, was); }
};
