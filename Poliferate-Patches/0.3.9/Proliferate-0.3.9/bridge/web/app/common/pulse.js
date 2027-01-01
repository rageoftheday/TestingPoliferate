// Proliferate: play with friends, "are you still there?" (docs/MULTIPLAYER.md, FriendPulse.java). Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// The host sends {"type":"hb"} every few seconds, the page sends it back at once, from the message itself: that works in a background tab too.
// Once the host has asked, its silence means that the line is dead: this side drops it and connects again.

export const BEAT = '{"type":"hb"}';

/**
 * answer(text) sends. start(lost): a new connection, lost() = drop it. heard(text): every message; true = nothing for the page in it.
 * hurry(): the network was gone and is back, so the line may be dead: only 8 s more of silence. check(): every 2 s. limit = how long the host may say nothing; each time that ran out it doubles (a slow line, up to four times).
 */
export function createPulse({ answer, limit = 25000, now = Date.now }) {
  let lost = null, asked = false, last = 0, seen = 0, times = 1;
  return {
    start(f) { lost = f; asked = false; last = seen = now(); },
    heard(text) {
      if (typeof text === 'string' && text.startsWith('{"type":"alive"')) return true;   // the relay's own: it says nothing about the host
      last = now();
      if (text !== BEAT) return false;
      asked = true;
      answer(BEAT);
      return true;
    },
    hurry() { if (asked) last = Math.min(last, now() - limit * times + 8000); },
    check() {
      const t = now(), gap = t - seen;
      seen = t;
      if (!asked) return;
      // the page itself was asleep (phone locked, another app): what came meanwhile is still waiting to be read, so ask the clock again in 8 s
      if (gap > 10000) { last = Math.max(last, t - limit * times + 8000); return; }
      if (t - last <= limit * times) return;
      asked = false; times = Math.min(4, times * 2);
      const f = lost; lost = null;
      f?.();
    },
  };
}
