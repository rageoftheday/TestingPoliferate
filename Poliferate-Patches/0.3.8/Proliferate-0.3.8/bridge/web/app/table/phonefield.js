// The boards on a phone: square tiles (the card's name and picture), as many lines as the board holds, everything in sight.
// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
//
// Whole cards on a phone were 48 x 67 px: their rules text was a grey smear that took a third of every row, a tapped card
// took a card and a half of width, and a crowded row hid its end behind an arrow. A square shows the part people know a card
// by (the picture), stands or lies in the same room, and two lines fit where one did. Holding a tile shows the whole card.
//
// bestField() is plain sums (no page): the biggest tile with which a board holds everything. table.js sizeField asks
// layField() on a phone; phonelight.css draws it.

export const LEAST = 44;                                     // a finger's width: never smaller
const STEPS = [44, 47, 50, 54, 58, 62, 67, 72, 78, 84, 90, 96];   // few sizes, so that one more permanent seldom changes them
export const GAP = 4, LINE = 6;                              // between tiles, between lines
const FOLD = 74;                                             // right of lands laid out open: the Fold button's room (phonelight.css, too)
const SIDE = 14;                                             // on its side: between creatures and the rest
const back = w => Math.max(LEAST, Math.round(w * 0.86));     // artifacts, enchantments and lands are a little smaller

const perLine = (W, w) => Math.max(1, Math.floor((W + GAP) / (w + GAP)));
const lines = (n, W, w) => n ? Math.ceil(n / perLine(W, w)) : 0;

/**
 * The biggest tiles for a board of W x H px with `front` creatures and planeswalkers and `rest` other permanents (a stack of
 * lands is one), lands = lands laid out open (lines of their own). up = height above a line for what is attached to a card.
 * big = the most a tile may be.
 * {w, w2, mode: 'stack' (the rest under the creatures) | 'side' (beside them), rows: lines in all, over / short: it does not fit even at the least size, by so many px}
 */
export function bestField({ W, H, front, rest, lands = 0, upF = 0, upR = 0, big = 96, was = '' }) {
  const sizes = STEPS.filter(s => s <= Math.max(LEAST, big)).reverse();
  let best = null;
  for (const mode of ['stack', 'side']) {
    for (const w of sizes) {
      const w2 = front ? back(w) : w;
      let h, rows, ok;
      if (mode === 'stack') {
        const a = lines(front, W, w), b = lines(rest, W, w2) + lines(lands, W - FOLD, w2);
        rows = a + b; h = a * (w + upF) + b * (w2 + upR) + LINE * Math.max(0, rows - 1); ok = h <= H;
      } else {
        if (!front || !rest || lands || W < H * 1.6) break;   // (upright the boards are about as high as wide: one under the other)
        rows = 1; ok = false;
        for (; rows <= 4; rows++) {   // the fewest lines that hold both beside each other
          h = rows * (w + Math.max(upF, upR)) + LINE * (rows - 1);
          if (h > H) break;
          const a = Math.ceil(front / rows), b = Math.ceil(rest / rows);
          if (a * (w + GAP) + b * (w2 + GAP) + SIDE <= W) { ok = true; break; }
        }
      }
      if (!ok) continue;
      // the same arrangement as before unless the other shows clearly bigger tiles: nothing jumps about for two pixels
      const score = w * (mode === was ? 1.09 : 1);
      if (!best || score > best.score) best = { w, w2, mode, rows, score, over: false, short: 0 };
      break;
    }
  }
  if (best) return best;
  const w = LEAST, a = lines(front, W, w), b = lines(rest, W, w) + lines(lands, W - FOLD, w);
  return { w, w2: w, mode: 'stack', rows: a + b, score: 0, over: true, short: Math.max(1, a * (w + upF) + b * (w + upR) + LINE * (a + b - 1) - H) };
}

/**
 * How the height T is shared between the opponent's board and yours: the smaller of the two tiles as big as it can be. was = the share now.
 * {s: their part in percent, w: the smaller tile, short: px that are missing}
 */
export function bestShare({ T, theirs, mine, was = 0 }) {
  let best = null;
  for (let s = 32; s <= 60; s += 2) {
    const o = bestField({ ...theirs, H: T * s / 100 - (theirs.off || 0) }), m = bestField({ ...mine, H: T * (100 - s) / 100 - (mine.off || 0) });
    const v = Math.min(o.w, m.w) * 2 + Math.max(o.w, m.w) * 0.5 - o.short * 0.5 - m.short * 0.6 - Math.abs(s - 45) * 0.15 + (s === was ? 5 : 0);
    if (!best || v > best.v) best = { v, s, w: Math.min(o.w, m.w), short: o.short + m.short };
  }
  return best;
}

/** Lays one board out. field = .tw-field, lst = its lands are one stack, dims = {W, H} read before. */
export function layField(field, { lst, W, H, big }) {
  const [cre, pw, oth, land] = ['cre', 'pw', 'oth', 'land'].map(n => field.querySelector(`[data-row="${n}"]`));
  const nc = cre.children.length, np = pw.children.length, no = oth.children.length, nl = lst ? (land.children.length ? 1 : 0) : land.children.length;
  const f = bestField({ ...countField(field, lst), W: W - 8, H: H - 8, big, was: field._mode || '' });
  if (field._mode !== f.mode) { field._mode = f.mode; field.classList.toggle('tw-pf-side', f.mode === 'side'); }
  if (f.mode === 'side') {   // each group exactly as wide as its columns
    const n = countField(field, lst), px = (k, w) => Math.ceil(k / f.rows) * (w + GAP) - GAP + 1 + 'px';
    field.style.setProperty('--pf-fw', px(n.front, f.w)); field.style.setProperty('--pf-rw', px(n.rest, f.w2));
  }
  const set = (row, w) => { if (row._cw !== w) { row._cw = w; row.style.setProperty('--cw', w + 'px'); } if (row._ov !== '0.0px') { row._ov = '0.0px'; row.style.setProperty('--ov', '0px'); } row.classList.remove('tw-squeezed', 'tw-p2-rscroll', 'tw-wrap2'); };
  set(cre, f.w); set(pw, f.w); set(oth, f.w2); set(land, f.w2);
  for (const b of [land, oth]) if (b.style.maxWidth) b.style.maxWidth = '';
  const t = (c, on) => { if (field.classList.contains(c) !== !!on) field.classList.toggle(c, !!on); };
  t('tw-nooth', !no); t('tw-noland', !nl); t('tw-nopw', !np); t('tw-nocre', !nc); t('tw-noback', !(no + nl)); t('tw-line1', false); t('tw-pf-over', f.over);
  return f;
}

/** What bestField needs to know about a board. */
export function countField(field, lst) {
  const n = r => field.querySelector(`[data-row="${r}"]`).children.length;
  const up = rs => { let m = 0; for (const r of rs) for (const e of field.querySelectorAll(`[data-row="${r}"] > .tw-hosting`)) m = Math.max(m, Math.min(4, e.querySelectorAll(':scope > .tw-tuck > .tw-card').length)); return m * 12; };
  const open = !lst && field.querySelector('[data-row="land"]').classList.contains('tw-p2-lopen');
  return { front: n('cre') + n('pw'), rest: n('oth') + (lst ? Math.min(1, n('land')) : open ? 0 : n('land')), lands: open ? n('land') : 0,
    upF: up(['cre', 'pw']), upR: up(['oth', 'land']) };
}
