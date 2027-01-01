// Proliferate: the app was closed in the middle of a friend's game: at the next start a notice brings you back to the table, wherever you are (0.3.8).
// Asked is the host, with the key this app kept for its own seat: nothing is shown for a game that is over. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.

import { connectLobby, forgetRoom, savedSeats, seatGone, seatHeld } from './lobby.js';
import { toast } from './ui.js';

/** The host's name if this seat is in a game that runs right now, null if it isn't, undefined = nobody answered in time. */
export function stillOn(s, app = '', ms = 8000) {
  return new Promise(done => {
    let line = null;
    const t = setTimeout(() => end(undefined), ms), end = v => { clearTimeout(t); setTimeout(() => line?.close(), 0); done(v); };
    line = connectLobby(s.url, { room: s.code, name: s.name, key: s.key, app, onLobby: m => end(m.started && m.seats.find(x => x.you)?.inGame ? String(m.host || 'your friend') : null), onGone: (t, why) => { if (seatGone(why)) forgetRoom(s.url, s.key); end(null); } });
  });
}

/** Once, at the start. in = is this app at a table, or on Play with friends (where the same way back stands) already? */
export async function offerStillOn({ busy, app = '', waits = [15000, 45000] }) {
  const s = savedSeats()[0];
  if (!s || busy() || s.ran || s.out || await seatHeld(s.url, s.key)) return;   // (ran: a game this PC hosted has words of its own; out: you lost there and left)
  let host = await stillOn(s, app);
  for (const ms of waits) {   // no answer: this PC has just started and has no network yet, or the host's line is broken for a moment
    if (host !== undefined) break;
    await new Promise(r => setTimeout(r, ms));
    if (busy()) return;
    host = await stillOn(s, app);
  }
  if (!host || busy()) return;
  toast(`Your game with ${host} is still on.`, '', 30000, { label: 'Go back', run: () => {
    try { sessionStorage.setItem('online.guest', JSON.stringify({ url: s.url, code: s.code, name: s.name, key: s.key })); } catch { /* the page has the button too */ }
    location.hash = '#/online';
  } });
}
