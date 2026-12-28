// Proliferate: a friend at your table changed to another device or browser: the code that gives them their own seat there
// (docs/MULTIPLAYER.md, "Coming back"). Only the host's own page can ask for it. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { get, post } from './api.js';

/** who = {id} (the lobby's seat) or {name} (the table knows only that). Returns what to tell them. */
export async function returnCode({ id, name }) {
  if (!id) id = ((await get('/api/online/lobby')).seats || []).find(s => s.kind === 'friend' && s.name === name)?.id;
  const r = id ? await post('/api/online/back', { id }) : null;
  if (!r || r.ok === false) throw new Error((r && r.error) || 'No code came. Try again.');
  return `Tell ${r.name}: join room ${r.room} on the other device, then type the return code ${r.code}. It works once, for ${r.minutes} minutes.`;
}
