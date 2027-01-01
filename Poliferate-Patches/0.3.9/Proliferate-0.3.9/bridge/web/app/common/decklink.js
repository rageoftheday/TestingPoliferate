// Proliferate: decks from the computer to the phone over the same Wi-Fi. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// Phone: views/litegetdecks.js. Computer: sendDecks() below (a button of the Deck Library, only where the server can do it).
// Server: /api/phone/send (start, look, stop) and /api/phone/get (look, then take). Off until the phone app is out: release.properties phone=off.
import { get, post, decks } from './api.js';
import { esc, dialog, isDeckFile, deckTitle, confirmDialog } from './ui.js';
import { qrSvg } from './qr.js';

/** Can this computer send decks to a phone? */
export const canSend = () => get('/api/status').then(r => !!r && r.sendToPhone === true, () => false);

const HELP_MS = 30000;   // nothing arrived for so long: what usually is in the way
/** The computer's side: which decks, then a QR code and six letters until it is closed. */
export async function sendDecks() {
  const mine = ((await decks()).mine || []).filter(isDeckFile);
  if (!mine.length) { await dialog({ title: 'Send to phone', body: '<p>You have no decks yet. Build or import one first.</p>' }); return; }
  const picked = await dialog({ title: 'Send to phone', wide: true,
    body: `<p class="dim">Proliferate on your phone gets a copy. Your decks stay here too.</p>
      <label class="sp-row"${mine.length < 2 ? ' hidden style="display:none"' : ''}><input type="checkbox" data-all checked> <b>All ${mine.length} decks</b></label>
      <div class="sp-list">${mine.map(f => `<label class="sp-row"><input type="checkbox" value="${esc(f)}" checked> <span>${esc(deckTitle(f))}</span></label>`).join('')}</div>`,
    buttons: [{ label: 'Cancel', value: null }, { label: 'Next', value: true, kind: 'primary' }],
    onOpen: d => {
      const all = d.querySelector('[data-all]'), one = [...d.querySelectorAll('.sp-list input')], next = d.querySelector('[data-primary]');
      const look = () => { const n = one.filter(i => i.checked).length; all.checked = n === one.length; all.indeterminate = n > 0 && n < one.length; next.disabled = !n; };
      all.onchange = () => { for (const i of one) i.checked = all.checked; look(); };
      for (const i of one) i.onchange = look;
    } });
  if (!picked || !picked.value) return;
  const files = [...picked.dialog.querySelectorAll('.sp-list input:checked')].map(i => i.value);
  let s;
  try { s = await post('/api/phone/send', { files }); if (!s || s.ok === false) throw new Error(s && s.error || 'That did not work. Try again.'); } catch (e) {
    await dialog({ title: 'Send to phone', body: `<p>${esc(e.message)}</p>` }); return;
  }
  let timer = 0;
  const from = Date.now(), mac = document.documentElement.classList.contains('mac');
  // the window goes without "Close" (the page loaded again, the app closed): the PC stops listening at once; else after a minute without the questions below
  const gone = () => { try { navigator.sendBeacon('/api/phone/send/stop', ''); } catch { /* a minute later then */ } };
  addEventListener('pagehide', gone);
  const said = r => r.taken ? 'Done: your phone has them.' : r.open === false ? 'This code has run out. Close this and send again.' : `Waiting for your phone. The code works for ${Math.max(1, Math.ceil((r.secondsLeft || 0) / 60))} more minute${Math.ceil((r.secondsLeft || 0) / 60) > 1 ? 's' : ''}.`;
  await dialog({ title: `Send to phone: ${files.length === 1 ? 'one deck' : `${files.length} decks`}`, wide: true,
    body: `<div class="sp-go"><div class="sp-qr">${qrSvg(s.link)}</div><div><p>Point your phone’s camera at this picture and open the link.</p>
      <p>Or in Proliferate on your phone: <b>My decks</b>, <b>Bring decks</b>, then type</p><p class="sp-code">${esc(s.code)}</p>
      <p class="dim small">Your phone has to be on the same Wi-Fi as this computer.</p><p class="sp-state" role="status">${esc(said(s))}</p>
      <p class="sp-help small" hidden>Nothing yet? Check that your phone is on this computer’s Wi-Fi, not on mobile data or a guest network. ${mac ? 'If your Mac asks whether to allow incoming connections, press Allow.' : 'If Windows asks about “OpenJDK Platform binary”, that is Proliferate: press Allow.'} A VPN can be in the way too.</p></div></div>`,
    buttons: [{ label: 'Close', value: true, kind: 'primary' }],
    onOpen: d => { timer = setInterval(async () => { try { const r = await get('/api/phone/send'); if (d.isConnected) { d.querySelector('.sp-state').textContent = said(r); d.querySelector('.sp-help').hidden = !!r.taken || !r.open || Date.now() - from < HELP_MS; } } catch { /* asked again */ } }, 2000); } });
  clearInterval(timer); removeEventListener('pagehide', gone);
  post('/api/phone/send/stop', {}).catch(() => {});
}

const names = l => l.length < 2 ? l[0] || '' : `${l.slice(0, -1).join(', ')} and ${l.at(-1)}`;
/** The phone's side. what = {link} or {code}. Shows whose decks and which before it takes them. Resolves to a line that says what happened,
 *  '' when the player said no; throws an Error with words to show. */
export async function getDecks(what) {
  const ask = async q => { const r = await post('/api/phone/get', q); if (!r || r.ok === false) throw new Error(r && r.error || 'Your computer did not answer. Try again.'); return r; };
  const seen = await ask(what), n0 = seen.decks.length;
  const yes = await dialog({ title: n0 === 1 ? 'Take this deck?' : `Take these ${n0} decks?`,
    body: `<p>From ${seen.pc ? `the computer <b class="sp-pc">${esc(seen.pc)}</b>` : 'your computer'}:</p><ul class="sp-names">${seen.decks.map(f => `<li>${esc(deckTitle(f))}</li>`).join('')}</ul>`,
    buttons: [{ label: 'Cancel', value: false }, { label: n0 === 1 ? 'Take it' : 'Take them', value: true, kind: 'primary' }] });
  if (!yes || !yes.value) return '';
  const r = await ask({ take: true });
  let saved = r.saved || [];
  const other = r.changed || [];
  if (other.length && await confirmDialog(other.length === 1 ? 'A newer list?' : 'Newer lists?',
    `${names(other.map(deckTitle))} ${other.length === 1 ? 'is' : 'are'} already on this phone with other cards. Use the ${other.length === 1 ? 'list' : 'lists'} from your computer? The old ${other.length === 1 ? 'one is' : 'ones are'} kept beside ${other.length === 1 ? 'it' : 'them'}.`, 'Use the computer’s', 'primary', 'Keep mine')) {
    saved = [...saved, ...((await ask({ take: true, replace: true })).saved || [])];
  }
  const n = new Set(saved).size;
  return n ? `${n === 1 ? 'One deck is' : `${n} decks are`} on this phone now.` : 'Your phone already has these decks.';
}
