// what the table says while a friend is slow, gone, or played by the AI (table/friends.js)
export default async ({ eq, page }) => {
  let waitLine, createFriends; try { ({ waitLine, createFriends } = await page('table/friends.js')); } catch { /* an older page */ }
  const at = (m, s, o) => { const l = waitLine({ name: 'Gus', seat: 2, ...m }, s, o); return [l.text, ...l.buttons]; };
  eq('before the first turn everybody reads what is going on', at({ first: true }, 4), ['The game is starting. Gus won the coin toss and picks who goes first…']);
  eq('a rematch: who lost picks', at({ first: true, lost: true }, 4), ['The next game is starting. Gus lost the last one and picks who goes first…']);
  const hand = (...choosing) => ({ hand: true, choosing });
  eq('opening hands: everybody chooses at once, and who is done reads who isn\'t', [at(hand('Gus'), 5), at(hand('Gus', 'Olga'), 5), at(hand('Gus', 'Olga', 'Pia'), 5)],
    [['Waiting for Gus to choose a hand…'], ['Waiting for Gus and Olga to choose their hands…'], ['Waiting for Gus, Olga and Pia to choose their hands…']]);
  eq('... after a while with the reminder, and the host\'s choice', [at({ ...hand('Gus'), nudge: true }, 31), at({ ...hand('Gus'), nudge: true, offer: 120 }, 130, { host: true })],
    [['Waiting for Gus to choose a hand… 0:31', 'nudge'], ['Gus has not answered for 2:10. What now?', 'keep', 'pass', 'ai']]);
  eq('a few seconds: only who', at({ for: 3 }, 5, { host: true }), ['Waiting for Gus…']);
  eq('half a minute: anybody may remind them', [at({ nudge: true }, 31), at({ nudge: true, offer: 120 }, 31, { host: true })], [['Waiting for Gus… 0:31', 'nudge'], ['Waiting for Gus… 0:31', 'nudge']]);
  eq('two minutes: the host has the choice, the friends don\'t', [at({ nudge: true, offer: 120 }, 130, { host: true }), at({ nudge: true, offer: 120 }, 130)],
    [['Gus has not answered for 2:10. What now?', 'keep', 'pass', 'ai'], ['Waiting for Gus… 2:10', 'nudge']]);
  eq('keep waiting: asked again two minutes later', [at({ nudge: true, offer: 120 }, 249, { host: true, keep: 250 }).length, at({ nudge: true, offer: 120 }, 250, { host: true, keep: 250 }).length], [2, 4]);
  eq('the game is paused: nobody is rushed', at({ nudge: true, offer: 120 }, 400, { host: true, paused: true }), ['Waiting for Gus… 6:40']);
  eq('away: what comes, and the host may let the AI play at once', [at({ disconnected: true, ai: true }, 172, { host: true }), at({ disconnected: true, ai: true }, 172)],
    [['Waiting for Gus to reconnect (2:52)… After that the AI plays for them.', 'ai', 'device'], ['Waiting for Gus to reconnect (2:52)… After that the AI plays for them.']]);
  eq('two are gone: both are named', at({ disconnected: true, ai: true, all: [{ name: 'Gus', seat: 2 }, { name: 'Pia', seat: 3 }] }, 172, { host: true }), ['Waiting for Gus and Pia to reconnect (2:52)… After that the AI plays for them.', 'ai', 'device']);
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
    { const mk = remote => { let b = null; const kids = (b, q) => q === 'span' ? b.kids[0] : null, r2 = { querySelector: s => s === '.tw-wantsback' && b && !b.gone ? b : null, appendChild: k => (b = Object.assign(k, { querySelector: q => kids(k, q) })) };
        const h = createFriends({ root: r2, ctx: { me: remote ? 'Gus' : 'Hana' }, el: node, toast() {}, isRemote: remote, send() {}, chime() {} }); h.wantsBack({ name: 'Gus', seat: 2 }); return [b, h]; };
      const [b, h] = mk(false); eq('0.3.8: somebody away asks from another device: the host reads it, with a button for the code', b?.kids.map(k => k.textContent), ['Gus wants the seat back, from another device or browser.', 'Get their code', 'Not now']);
      h.wantsBack({ name: 'Gus', seat: 2 }); eq('asked again: the same box', b.gone, undefined);
      h.seatAi({ seat: 2, name: 'Gus', ai: false, why: 'back' }); eq('... until they are back', b.gone, true);
      { let n = 0, last = null; const r3 = { querySelector: () => last && !last.gone ? last : null, appendChild: k => (n++, last = Object.assign(k, { querySelector: () => k.kids[0] })) }, x = createFriends({ root: r3, ctx: { me: 'Hana' }, el: node, toast() {}, isRemote: false, send() {}, chime() {} }), ask = since => x.wantsBack({ name: 'Gus', seat: 2, since });
        ask(1); last.kids[2].onclick(); ask(1); eq('"Not now" counts for this absence', n, 1); ask(2); eq('... the next one is asked about', n, 2); } eq('a friend\'s table says nothing', mk(true)[0], null); }
    f.seatAi({ seat: 2, name: 'Gus', ai: true, why: 'host' });
    eq('the host let the AI play: your open question goes, and only your click brings the seat back', [sent.length, dropped, bar.kids[0].textContent], [1, 2, 'Your host lets the AI play for you.']);
    bar.kids[1].onclick(); eq('... with a click', sent.length, 2);
    // "Let the AI play for me" on the leave button
    if (f.askLeave) {
      const q = {}, all = new Proxy({}, { get: (_, k) => q[k] ||= { textContent: '', focus() {}, querySelector: () => ({ textContent: '' }) } });
      const box = { hidden: true, innerHTML: '', querySelector: s => all[s], querySelectorAll: () => [] }; let left = 0, conceded = 0;
      const mk = remote => { sent.length = 0; left = 0; const c = { me: 'Gus', askConcede: () => conceded++ }; return createFriends({ root, ctx: c, el: node, toast: t => toasts.push(t), isRemote: remote, send: m => sent.push(m.type), dropQuestion() {}, release: () => sent.push('(play on)') }); };
      let g = mk(true); g.welcome({}); eq('an older host doesn\'t know it: as before', g.asksToLeave, false);
      g.welcome({ aiPlay: true }); eq('three ways to go', g.asksToLeave, true);
      const ask = () => g.askLeave(box, { exit: () => left++ });
      ask(); eq('a friend reads no word about the host\'s computer', [/Let the AI play for me/.test(box.innerHTML), /I'll be right back/.test(box.innerHTML), /Concede/.test(box.innerHTML), /has to stay open/.test(box.innerHTML)], [true, true, true, false]);
      const go = q['.tw-leave-ai'].onclick(); eq('asked for, and the table stays until the game says so', [sent, left], [['(play on)', 'aiPlay'], 0]);
      g.seatAi({ seat: 2, name: 'Gus', ai: true, why: 'left' }); await go; eq('then away, without taking the seat back on the way out', [left, sent.includes('takeBack')], [1, false]);
      const back = mk(true); globalThis.document.hidden = false; back.welcome({ aiPlay: true, seatAi: [{ seat: 2, name: 'Gus', ai: true, why: 'left' }] }); eq('here again: the seat is yours again by itself', sent, ['takeBack']);
      eq('the AI has the seat: nothing to ask', back.asksToLeave, false); back.seatAi({ seat: 2, name: 'Gus', ai: false });
      g = mk(true); g.welcome({ aiPlay: true }); ask(); q['.tw-leave-soon'].onclick(); eq('right back: as ever', [left, sent], [1, []]);
      ask(); q['.tw-leave-lose'].onclick(); eq('concede: asks as ever', [left, conceded], [1, 1]);
      g = mk(false); g.welcome({ aiPlay: true }); ask(); eq('the host is told that the game runs here', /Proliferate has to stay open on this computer, or the game ends for everyone/.test(box.innerHTML), true);
      eq('right back: the AI comes after 3 minutes, for the host too', /<b>I'll be right back<\/b><span>Your seat waits 3 minutes, then the AI plays until you're back. Keep Proliferate open on this computer: it runs the game for everyone.</.test(box.innerHTML), true);
      // 0.3.8 host switching: what happens to the game when the PC that runs it is gone, true in every case
      const talkOf = (heirs, runs) => ({ free: true, said: [], ...(heirs ? { heirs } : {}), ...(runs ? { runs } : {}) }), text = () => box.innerHTML;
      g.welcome({ aiPlay: true, talk: talkOf(['Ben']) }); ask(); eq('host, Ben could go on: closing is fine, and says where the game goes', [/the game goes on in Ben's Proliferate/.test(text()), /has to stay open|Keep Proliferate open/.test(text())], [true, false]);
      g.heirs({ names: [] }); ask(); eq('Ben falls behind or leaves: it has to stay open again', [/goes on in/.test(text()), /has to stay open/.test(text())], [false, true]);
      eq('host: nobody can go on, so nothing is promised', g.goesOnLine?.(), '');
      const h = mk(true); toasts.length = 0; h.welcome({ aiPlay: true, talk: talkOf(['Gus', 'Cara']) });
      eq('a friend whose own app can go on, while the host is silent', h.goesOnLine?.(), "Your host's PC doesn't answer. If it isn't back within about 3 minutes, the game goes on in your or Cara's Proliferate. Your seat is kept; just leave this page open.");
      eq('... and nobody took it: no promise any more', /nobody else runs the game yet/.test(h.goesOnLine?.(true)), true);
      { const w = mk(true); w.welcome({ aiPlay: true, talk: { ...talkOf([], ''), coming: ['Hana'] } }); eq('nobody is ready, one app catches up: said, without a time', w.goesOnLine(), "Your host's PC doesn't answer. Hana's Proliferate is getting ready to go on with the game. Your seat is kept; just leave this page open.");
        w.heirs({ names: ['Hana'] }); eq('it is ready', /goes on in Hana's Proliferate/.test(w.goesOnLine()), true); w.heirs({ names: [], coming: ['Ben', 'Hana'] }); eq('two catch up', /\. (Your or Hana's|Ben's or Hana's|Hana's or Ben's) Proliferate is getting ready/.test(w.goesOnLine()), true); w.heirs({ names: [] }); eq('nobody: nothing is promised', w.goesOnLine(), ''); }
      { const w = mk(true); w.welcome({ aiPlay: true, talk: talkOf(['Hana'], '') }); toasts.length = 0; const a = w.goesOnLine(); w.heirs({ names: ['Hana'] }); w.heirs({ names: ['Hana'] }); eq('the same names again right behind the welcome: nothing pops up, nothing changes', [toasts, w.goesOnLine() === a], [[], true]); }
      { const { safeLine } = await page('common/lobby.js'); eq('the box while an app catches up', [safeLine([], { coming: ['Ben'] }), safeLine([], { host: 'Hana', me: 'Ben', coming: ['Ben'] })], ["The game runs on your computer. Ben's Proliferate is getting ready to go on with the game. Keep Proliferate open until then.", "The game runs on Hana's PC. Your Proliferate is getting ready to go on with the game."]); }
      h.welcome({ aiPlay: true, talk: talkOf([], 'Gus') }); eq('it runs here now: said once', toasts, ['The game runs in your Proliferate now, so keep it open. The last step may be asked again.']);
      h.askLeave(box, { exit() {} }); eq('and leaving says so', /has to stay open/.test(text()), true);
      h.welcome({ aiPlay: true, talk: talkOf(['Hana'], 'Gus') }); h.askLeave(box, { exit() {} }); eq('the first host is back and could go on', [toasts.length, /goes on in Hana's Proliferate/.test(text())], [1, true]);
      const c = mk(true); toasts.length = 0; c.welcome({ aiPlay: true, talk: talkOf(['Hana'], 'Ben') }); eq('a page opened later: no news', toasts, []); c.welcome({ talk: talkOf([], 'Hana') }); eq('a browser reads where it runs', [toasts, c.goesOnLine()], [["The game goes on in Hana's Proliferate. Everybody keeps their seat. The last step may be asked again."], '']);
      c.welcome({ talk: { free: true, said: [] } }); eq('an older host says nothing about it', c.goesOnLine(), '');
    } else eq('the leave button asks how', 'missing', 'there');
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
        // typing at the table: what the host says counts; an older host says nothing, then what its room said
        const free0 = talk.free; talk.free = true; const free1 = talk.free; talk.free = false; eq('may people type: not before somebody said so', [free0, free1, talk.free], [false, true, false]);
        { const seen = [], g = createFriends({ root, ctx: { me: 'Gus' }, el: node, toast: (t, cls, ms) => { seen.push([t, cls, ms]); }, isRemote: true, send() {} });
          g.welcome({ talk: { free: true, said: [] } }); g.chat({ from: 'Gus', text: 'One sec', at: 5 }); muted.set('Pia', true); g.chat({ from: 'Pia', text: 'zxqv', at: 6 }); muted.set('Pia', false);
          g.chat({ from: 'Gus', text: 'x'.repeat(200), at: 7 }); eq('a line shows for a moment, a long one longer, a muted person\'s not at all', seen.map(([t, c, ms]) => [t.length, c, ms]), [[12, 'tw-said', 2600], [205, 'tw-said', 7000]]); }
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
