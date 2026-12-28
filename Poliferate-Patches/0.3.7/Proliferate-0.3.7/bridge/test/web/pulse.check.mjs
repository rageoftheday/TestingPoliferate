// a friend's page and the host's "are you still there?" (common/pulse.js)
export default async ({ eq, page }) => {
  let createPulse, BEAT; try { ({ createPulse, BEAT } = await page('common/pulse.js')); } catch { /* an older page */ }
  // says(t) = what the host sends in second t; asleep = the page's timers stand still then
  const run = (says, { until = 200, asleep = () => false } = {}) => {
    let now = 1e6; const at = s => (now - 1e6) / 1000, out = { lost: [], answers: 0, forPage: 0 };
    const p = createPulse({ answer: () => out.answers++, now: () => now }), start = () => p.start(() => { out.lost.push(at()); start(); });
    start();
    for (let s = 1; s <= until; s++) { now = 1e6 + s * 1000; const m = says(s); if (m && !p.heard(m)) out.forPage++; if (s % 2 === 0 && !asleep(s)) p.check(); }
    return out;
  };
  eq('asked every 5 s: every one is answered, nothing reaches the table, never dropped', run(s => s % 5 === 0 && BEAT), { lost: [], answers: 40, forPage: 0 });
  eq('a host that never asks (an older one) is never dropped', run(s => s === 1 && '{"type":"welcome"}'), { lost: [], answers: 0, forPage: 1 });
  eq('the host falls silent after 50 s: dropped at 76 s, and only once without a new question', run(s => s <= 50 && s % 5 === 0 && BEAT).lost, [76]);
  eq('the relay is alive, the host is not', run(s => s <= 50 && s % 5 === 0 ? BEAT : s % 30 === 0 && '{"type":"alive"}').lost, [76]);
  eq('any message counts: a board every 20 s keeps the line', run(s => s === 5 ? BEAT : s % 20 === 0 && '{"type":"update"}').lost, []);
  eq('a slow line gets twice the time after each drop', run(s => [5, 40, 100].includes(s) && BEAT, { until: 200 }).lost, [32, 92]);
  eq('the phone was asleep for a minute, the host asks on: nothing is dropped', run(s => s % 5 === 0 && !(s > 50 && s < 113) && BEAT, { asleep: s => s > 50 && s < 110 }).lost, []);
  eq('... and with a dead line 8 s after waking up', run(s => s <= 50 && s % 5 === 0 && BEAT, { asleep: s => s > 50 && s < 110 }).lost, [120]);
};
