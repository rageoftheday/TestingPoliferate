// the phone's boards as square tiles (table/phonefield.js): everything in sight, never smaller than a finger, no needless jumps
export default async ({ eq, page }) => {
  const { bestField, bestShare, LEAST, GAP, LINE } = await page('table/phonefield.js');
  const fits = (o, f) => {
    if (f.mode === 'side') return Math.ceil(o.front / f.rows) * (f.w + GAP) + Math.ceil(o.rest / f.rows) * (f.w2 + GAP) <= o.W && f.rows * (f.w + LINE) - LINE <= o.H;
    const l = (n, w) => n ? Math.ceil(n / Math.floor((o.W + GAP) / (w + GAP))) : 0, a = l(o.front, f.w), b = l(o.rest, f.w2) + l(o.lands || 0, f.w2);
    return a * f.w + b * f.w2 + LINE * Math.max(0, a + b - 1) <= o.H;
  };
  let bad = [], small = [];
  for (const [W, H] of [[336, 200], [336, 170], [366, 230], [406, 260], [600, 90], [800, 110], [900, 130]]) for (let front = 0; front <= 25; front++) for (let rest = 0; rest <= 25; rest++) {
    const o = { W, H, front, rest }, f = bestField(o);
    if (!f.over && !fits(o, f)) bad.push(JSON.stringify([o, f]));
    if (f.w < LEAST || f.w2 < LEAST) small.push(JSON.stringify([o, f]));
  }
  eq('what is said to fit does fit', bad.slice(0, 3), []);
  eq('no tile is smaller than a finger', small.slice(0, 3), []);
  eq('an upright phone (366 x 230) holds 40 permanents and more a side only by scrolling, 24 without', [bestField({ W: 366, H: 230, front: 12, rest: 12 }).over, bestField({ W: 366, H: 230, front: 22, rest: 22 }).over], [false, true]);
  eq('few permanents are big', bestField({ W: 366, H: 230, front: 2, rest: 1 }).w >= 90, true);
  eq('a board too full says by how much', bestField({ W: 336, H: 100, front: 14, rest: 7 }).short > 0, true);
  const a = bestField({ W: 800, H: 110, front: 5, rest: 5 });
  eq('the same board asked again stays as it is', bestField({ W: 800, H: 110, front: 5, rest: 5, was: a.mode }).w + a.mode, a.w + a.mode);
  const big = { W: 366, front: 20, rest: 10 }, few = { W: 366, front: 2, rest: 1 };
  const s = bestShare({ T: 440, theirs: few, mine: big }), t = bestShare({ T: 440, theirs: big, mine: few });
  eq('the fuller board gets more of the height', [s.s < 45, t.s > 45], [true, true]);
};
