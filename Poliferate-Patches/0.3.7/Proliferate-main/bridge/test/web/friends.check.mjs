// what the table says while a friend is slow, gone, or played by the AI (table/friends.js)
export default async ({ eq, page }) => {
  let waitLine, createFriends; try { ({ waitLine, createFriends } = await page('table/friends.js')); } catch { /* an older page */ }
  const at = (m, s, o) => { const l = waitLine({ name: 'Gus', seat: 2, ...m }, s, o); return [l.text, ...l.buttons]; };
  eq('before the first turn everybody reads what is going on', at({ first: true }, 4), ['The game is starting. Gus won the coin toss and picks who goes first…']);
  eq('a few seconds: only who', at({ for: 3 }, 5, { host: true }), ['Waiting for Gus…']);
  eq('half a minute: anybody may remind them', [at({ nudge: true }, 31), at({ nudge: true, offer: 120 }, 31, { host: true })], [['Waiting for Gus… 0:31', 'nudge'], ['Waiting for Gus… 0:31', 'nudge']]);
  eq('two minutes: the host has the choice, the friends don\'t', [at({ nudge: true, offer: 120 }, 130, { host: true }), at({ nudge: true, offer: 120 }, 130)],
    [['Gus has not answered for 2:10. What now?', 'keep', 'pass', 'ai'], ['Waiting for Gus… 2:10', 'nudge']]);
  eq('keep waiting: asked again two minutes later', [at({ nudge: true, offer: 120 }, 249, { host: true, keep: 250 }).length, at({ nudge: true, offer: 120 }, 250, { host: true, keep: 250 }).length], [2, 4]);
  eq('the game is paused: nobody is rushed', at({ nudge: true, offer: 120 }, 400, { host: true, paused: true }), ['Waiting for Gus… 6:40']);
  eq('away: what comes, and the host may let the AI play at once', [at({ disconnected: true, ai: true }, 172, { host: true }), at({ disconnected: true, ai: true }, 172)],
    [['Waiting for Gus to reconnect (2:52)… After that the AI plays for them.', 'ai', 'device'], ['Waiting for Gus to reconnect (2:52)… After that the AI plays for them.']]);
  eq('an older host: as before', at({ disconnected: true }, 172, { host: true }), ['Waiting for Gus to reconnect (2:52)…', 'device']);
  // the AI on my own seat
  const had = globalThis.document; let seen = null;
  const node = (tag, cls, text) => ({ tag, cls, textContent: text || '', kids: [], dataset: {}, style: {}, appendChild(k) { this.kids.push(k); return k; }, remove() { this.gone = true; }, setAttribute() {} });
  globalThis.document = { hidden: true, title: 'x', addEventListener: (n, f) => { seen = f; } };
  try {
    const sent = [], toasts = []; let bar = null, dropped = 0;
    const root = { querySelector: s => bar && !bar.gone ? s === '.tw-aiseat' ? bar : s === '.tw-aiseat button' ? bar.kids[1] : null : null, appendChild: k => bar = k };
    const f = createFriends({ root, ctx: { me: 'Gus' }, el: node, toast: t => toasts.push(t), isRemote: true, send: m => sent.push(m.type), dropQuestion: () => dropped++ });
    f.welcome({ seatAi: [{ seat: 2, name: 'Gus', ai: true, why: 'away' }, { seat: 3, name: 'Olga', ai: true, why: 'host' }] });
    eq('back, but looking at something else: the AI goes on', [bar?.kids.map(k => k.textContent), sent, f.playedByAi('Olga')], [['You were away, so the AI plays for you.', 'Take my seat back'], [], true]);
    globalThis.document.hidden = false; seen(); seen();
    eq('... until you look at the table: your seat, asked for once', sent, ['takeBack']);
    f.seatAi({ seat: 2, name: 'Gus', ai: false, why: 'back' });
    eq('you play again', [bar.gone, toasts, f.away], [true, ['You play again, from your next decision on.'], false]);
    f.seatAi({ seat: 2, name: 'Gus', ai: true, why: 'host' });
    eq('the host let the AI play: your open question goes, and only your click brings the seat back', [sent.length, dropped, bar.kids[0].textContent], [1, 2, 'Your host lets the AI play for you.']);
    bar.kids[1].onclick(); eq('... with a click', sent.length, 2);
    // 0.3.6: Mute: what they say and their reminders; the table's own reminder still comes
    if (f.mutes) {
      const store = new Map(), had = globalThis.sessionStorage;
      globalThis.sessionStorage = { getItem: k => store.get(k) ?? null, setItem: (k, v) => store.set(k, v) };
      try {
        const { muted, talk } = await page('common/lobby.js');
        eq('no voice room: no link', talk.link, '');
        talk.link = 'https://relay.example/talk/K7QP4M'; eq('Talk on Discord: the table knows the link of the room', talk.link, 'https://relay.example/talk/K7QP4M');
        talk.link = 'javascript:alert(1)//talk/K7QP4M'; eq('... only a web address', talk.link, '');
        talk.link = undefined; eq('... gone with the next home game', talk.link, '');
        eq('nobody is muted by itself', f.mutes('Olga'), false);
        muted.set('Olga', true); eq('muted: only she', [f.mutes('Olga'), f.mutes('Hana')], [true, false]);
        const n = toasts.length; globalThis.document.hidden = false;
        const f2 = createFriends({ root, ctx: { me: 'Gus', decision: {} }, el: node, toast: t => toasts.push(t), isRemote: true, send() {} });
        f2.nudged({ by: 'Olga' }); eq('her reminders too', toasts.length, n);
      } finally { globalThis.sessionStorage = had; }
    } else eq('Mute at the table', 'missing', 'there');
    f.seatAi({ seat: 3, name: 'Olga', ai: false }); eq('Olga is back', [f.playedByAi('Olga'), toasts.at(-1)], [false, 'Olga is back and plays again.']);
  } finally { globalThis.document = had; }
};
