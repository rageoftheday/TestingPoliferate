// Proliferate: other people at your table (docs/MULTIPLAYER.md): who the game waits for and what you can do about it, a reminder for you, and
// the AI on a friend's seat. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// Nobody ever loses by time: everything here is said or offered, and only a click does something.

import { QUICK_CHAT, muted, talk } from '../common/lobby.js';
import { icon } from './util.js';

const sound = () => import('../common/audio.js');   // (when it is needed: the page's checks run without a browser)
const SPEAKER = '<svg class="tw-ic" viewBox="0 0 24 24" aria-hidden="true"><path d="M4 9.5v5h3.5L12 18.5v-13L7.500 9.5zM15.500 9a4.200 4.200 0 0 1 0 6M18 6.500a7.800 7.800 0 0 1 0 11"/></svg>';

const clock = s => `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;

/**
 * What the line says now, and its buttons. m = the host PC's "waitingFor"; s = seconds waited (away: seconds left to come back);
 * host = this is the host's own table; keep = "keep waiting" was pressed, ask again at this second; paused = the game stands still on purpose.
 */
export function waitLine(m, s, { host = false, keep = 0, paused = false } = {}) {
  if (m.disconnected) {
    if (m.link) return { text: 'The online connection is down. It comes back by itself, and everybody keeps their seat.', buttons: host && m.ai ? ['ai'] : [] };
    const text = `Waiting for ${m.name} to reconnect (${clock(s)})…${m.ai ? ' After that the AI plays for them.' : ''}`;
    return { text, buttons: host ? [...(m.ai ? ['ai'] : []), 'device'] : [] };
  }
  if (m.first && s < 30) return { text: `The game is starting. ${m.name} won the coin toss and picks who goes first…`, buttons: [] };
  const text = s < 30 ? `Waiting for ${m.name}…` : `Waiting for ${m.name}… ${clock(s)}`;
  if (paused) return { text, buttons: [] };
  if (host && m.offer && s >= Math.max(m.offer, keep)) return { text: `${m.name} has not answered for ${clock(s)}. What now?`, buttons: ['keep', 'pass', 'ai'] };
  return { text, buttons: m.nudge ? ['nudge'] : [] };
}

const LABEL = { nudge: 'Remind them', keep: 'Keep waiting', pass: 'Pass for them this once', ai: 'Let the AI play for them', device: 'Other device?' };
const TIP = {
  nudge: 'A sound and a glow at their table',
  pass: 'Their open question gets no answer. On their own turn that ends the turn. They stay in the game.',
  ai: 'The AI plays their cards until they are back. They can take the seat back at any time.',
  device: 'A code that gives them this seat on another device',
};

/** o: {root, ctx, el, toast, isRemote, send, dropQuestion(), chime(), signal, post?} */
export function createFriends(o) {
  const { root, ctx, el, toast, isRemote, send, signal } = o;
  const post = o.post || (async (url, body) => (await import('../common/api.js')).post(url, body));
  let timer = 0, now = null, t0 = 0, keep = 0, nudgedAt = -1e9, mine = null, asked = false, title = '';
  const ais = new Map();   // seat -> name: who the AI plays for
  signal?.addEventListener('abort', () => { clearInterval(timer); if (title) document.title = title; });

  /** In the action panel, which has nothing to ask while the table waits for somebody: it covers no board there. With a question of
   *  yours, on a phone, or without room for it: under the row with the other players, never over it. */
  const place = w => {
    const box = root.querySelector('.tw-actions'), P = !ctx.decision && !root.classList.contains('tw-m') && box?.getBoundingClientRect?.(), low = box?.querySelector?.('.tw-primary-btn')?.getBoundingClientRect?.();
    if (P && P.width && low) {
      const R = root.getBoundingClientRect(), z = R.width / (root.offsetWidth || R.width) || 1;   // (z: larger text zooms the page)
      root.classList.add('tw-waitdock');
      Object.assign(w.style, { left: (P.left - R.left) / z + 13 + 'px', top: (P.top - R.top) / z + 9 + 'px', width: P.width / z - 26 + 'px' });
      const last = w.lastElementChild?.childElementCount ? w.lastElementChild : w.firstElementChild;
      if (last && last.getBoundingClientRect().bottom <= low.top - 2) return;
    }
    root.classList.remove('tw-waitdock'); w.style.removeProperty('left'); w.style.removeProperty('width');
    const strip = root.querySelector('.tw-opptabs'), r = strip && !strip.hidden && strip.getBoundingClientRect?.();
    if (r && r.height) w.style.top = Math.round(r.bottom - root.getBoundingClientRect().top + 6) + 'px'; else w.style.removeProperty('top');
  };

  function waiting(m) {
    let w = root.querySelector('.tw-waiting');
    clearInterval(timer); timer = 0;
    if (!m || !m.name) { now = null; root.classList.remove('tw-waitdock'); if (w) w.hidden = true; return; }
    if (!w) { w = el('div', 'tw-waiting'); w.setAttribute('role', 'status'); root.appendChild(w); }
    if (!now || now.seat !== m.seat || (Number(m.for) || 0) < 4) keep = 0;
    now = m;
    w.hidden = false;
    w.textContent = '';
    const says = w.appendChild(el('span', '')), btns = w.appendChild(el('span', 'tw-wait-btns'));
    t0 = Date.now() - 1000 * (Number(m.for) || 0);   // (0.3.6: the server says it a few seconds late, on purpose)
    const until = Date.now() + 1000 * (Number(m.graceLeft) || 0);
    let shown = '';
    const paint = () => {
      const s = m.disconnected ? Math.max(0, Math.round((until - Date.now()) / 1000)) : Math.floor((Date.now() - t0) / 1000);
      const line = waitLine(m, s, { host: !isRemote, keep, paused: ctx.paused });
      if (says.textContent !== line.text) says.textContent = line.text;
      const key = line.buttons.join();
      if (key !== shown) { shown = key; btns.textContent = ''; for (const b of line.buttons) btns.appendChild(button(b, m, () => { keep = Math.floor((Date.now() - t0) / 1000) + 120; paint(); })); }
      place(w);
      const n = btns.querySelector?.('[data-b="nudge"]');
      if (n) { const done = Date.now() - nudgedAt < 20000; n.disabled = done; n.textContent = done ? 'Reminded' : LABEL.nudge; }
    };
    paint();
    timer = setInterval(paint, 1000);
  }

  function button(what, m, keepOn) {
    const b = el('button', 'tw-wait-b', LABEL[what]);
    b.type = 'button'; b.dataset.b = what;
    if (TIP[what]) b.title = TIP[what];
    b.onclick = async () => {
      if (what === 'keep') { keepOn(); return; }
      if (what === 'nudge') { nudgedAt = Date.now(); b.disabled = true; b.textContent = 'Reminded'; send({ type: 'nudge' }); return; }
      b.disabled = true;
      try {
        if (what === 'device') ctx.tell(await (await import('../common/backcode.js')).returnCode({ name: m.name }));
        else { const r = await post('/api/online/' + what, { seat: String(m.seat), on: true }); if (!r || r.ok === false) throw new Error((r && r.error) || 'That did not work. Try again.'); }
      } catch (e) { toast(e.message, 'bad'); }
      b.disabled = false;
    };
    return b;
  }

  /** Somebody waits for you: a sound, a glow around your question, and the tab's title when you look at something else. */
  function nudged(m) {
    if (!ctx.decision || m.by && muted.has(m.by)) return;
    o.chime?.();
    toast(m.by ? `${m.by} is waiting for you.` : "It's your move. The others are waiting for you.", '', 5000);
    root.classList.remove('tw-nudged'); void root.offsetWidth; root.classList.add('tw-nudged');
    setTimeout(() => root.classList.remove('tw-nudged'), 6000);
    if (document.hidden && !title) {
      title = document.title; document.title = 'Your move! ' + title;
      document.addEventListener('visibilitychange', function seen() { if (document.hidden) return; document.removeEventListener('visibilitychange', seen); document.title = title; title = ''; });
    }
  }

  /** The AI plays a seat, or its player does again. first = read in the welcome: no word about it. */
  function seatAi(m, first = false) {
    if (m.ai) ais.set(m.seat, m.name); else ais.delete(m.seat);
    if (m.name === ctx.me) return own(m, first);
    if (!first) toast(m.ai ? `The AI plays for ${m.name} now. They can come back at any time.` : `${m.name} is back and plays again.`, '', 5000);
    o.redraw?.();
  }

  function own(m, first) {
    let b = root.querySelector('.tw-aiseat');
    if (!m.ai) { mine = null; asked = false; b?.remove(); if (!first) toast('You play again, from your next decision on.', '', 4000); o.redraw?.(); return; }
    mine = m;
    o.dropQuestion?.();
    if (!b) {
      b = root.appendChild(el('div', 'tw-aiseat'));
      b.setAttribute('role', 'status');
      b.appendChild(el('span', '', m.why === 'host' ? 'Your host lets the AI play for you.' : 'You were away, so the AI plays for you.'));
      const k = b.appendChild(el('button', 'tw-btn', 'Take my seat back')); k.type = 'button'; k.onclick = takeBack;
    }
    o.redraw?.();
    goBack();
  }
  function takeBack() {
    if (!mine || asked) return;
    asked = true;
    send({ type: 'takeBack' });
    const k = root.querySelector('.tw-aiseat button'); if (k) { k.disabled = true; k.textContent = 'Coming back…'; }
    setTimeout(() => { asked = false; if (k && mine) { k.disabled = false; k.textContent = 'Take my seat back'; } }, 5000);   // (the line dropped at that moment)
  }
  /** Who was only away has the seat again as soon as they look at the table. (The host's word stands until you press the button.) */
  const goBack = () => { if (mine && mine.why === 'away' && !document.hidden) takeBack(); };
  document.addEventListener('visibilitychange', goBack, { signal });

  // ------------------------------------------------------------------ the friends at this table: a quick word, Mute, and (host) Remove
  let people = [], panel = null;
  const say = text => isRemote ? send({ type: 'chat', text }) : post('/api/online/chat', { text }).catch(e => toast(e.message, 'bad'));
  /** Who sits here besides you. The button is only there when somebody does. */
  function sitting(list) {
    people = (list || []).filter(p => p.name !== ctx.me);
    const bar = root.querySelector('.tw-topbtns');
    let b = root.querySelector('.tw-b-friends');
    if (!people.length) { b?.remove(); root.querySelector('.tw-b-sound')?.remove(); closePanel(); return; }
    sound().then(a => a.audioWithFriends(true)).catch(() => {});
    if (b || !bar) return;
    b = el('button', 'tw-ibtn tw-b-friends', icon('chat'));
    b.type = 'button'; b.title = talk.link ? 'Talk to your friends' : 'Say something to your friends'; b.setAttribute('aria-label', 'Friends'); b.setAttribute('aria-expanded', 'false');
    b.onclick = () => { if (panel && !panel.classList.contains('tw-soundbox')) closePanel(); else openPanel(); };   // (the click goes on: on a phone it closes the More menu)
    bar.insertBefore(b, bar.querySelector('.tw-b-log'));
    // 0.3.6 (owner): the sound of the game over a friend's voice: one click, no settings
    const v = el('button', 'tw-ibtn tw-b-sound', SPEAKER);
    v.type = 'button'; v.title = 'How loud the game is. It starts low with friends, so you can hear each other.'; v.setAttribute('aria-label', 'Game volume'); v.setAttribute('aria-expanded', 'false');
    v.onclick = () => { if (panel?.classList.contains('tw-soundbox')) closePanel(); else openSound(); };
    bar.insertBefore(v, b.nextSibling);
    ctx.refold?.();
    document.addEventListener('pointerdown', e => { if (panel && !e.target.closest?.('.tw-friends, .tw-b-friends, .tw-b-sound')) closePanel(); }, { capture: true, signal });
    addEventListener('keydown', e => { if (e.key === 'Escape' && panel) { e.preventDefault(); e.stopImmediatePropagation(); closePanel(); } }, { capture: true, signal });
  }
  async function openSound() {
    const { getAudio, setAudio } = await sound();
    closePanel();
    panel = root.appendChild(el('div', 'tw-friends tw-soundbox'));
    panel.setAttribute('role', 'dialog'); panel.setAttribute('aria-label', 'Game volume');
    root.querySelector('.tw-b-sound')?.setAttribute('aria-expanded', 'true');
    const a = getAudio(), row = panel.appendChild(el('label', 'tw-sound-row', '<span>Game volume</span><input type="range" min="0" max="100" step="1"><output></output>'));
    const range = row.querySelector('input'), out = row.querySelector('output'), off = panel.appendChild(el('button', 'tw-fr-say'));
    const paint = () => { const s = getAudio(); out.textContent = Math.round(s.master * 100) + '%'; off.textContent = s.muted ? 'Sound on' : 'Mute the game'; off.setAttribute('aria-pressed', String(!!s.muted)); };
    range.value = String(Math.round(a.master * 100)); range.setAttribute('aria-label', 'Game volume');
    range.oninput = () => { setAudio({ master: Number(range.value) / 100, ...(getAudio().muted ? { muted: false } : {}) }); paint(); };
    off.type = 'button'; off.onclick = () => { setAudio({ muted: !getAudio().muted }); paint(); };
    panel.appendChild(el('p', 'tw-sound-note', 'Music and game sounds together, for games with friends. Your games against the AI keep their own volume.'));
    paint(); range.focus();
  }
  function closePanel() { panel?.remove(); panel = null; root.querySelector('.tw-b-sound')?.setAttribute('aria-expanded', 'false'); root.querySelector('.tw-b-friends')?.setAttribute('aria-expanded', 'false'); }
  function openPanel() {
    closePanel();
    panel = root.appendChild(el('div', 'tw-friends'));
    panel.setAttribute('role', 'dialog'); panel.setAttribute('aria-label', 'Friends');
    root.querySelector('.tw-b-friends')?.setAttribute('aria-expanded', 'true');
    if (talk.link) { const v = panel.appendChild(el('button', 'tw-fr-say tw-fr-talk', 'Talk on Discord')); v.type = 'button'; v.title = talk.tip; v.onclick = () => { talk.open(); closePanel(); }; }
    const words = panel.appendChild(el('div', 'tw-fr-words'));
    for (const q of QUICK_CHAT) { const b = words.appendChild(el('button', 'tw-fr-say')); b.type = 'button'; b.textContent = q; b.onclick = () => { say(q); closePanel(); }; }
    for (const p of people) {
      const row = panel.appendChild(el('div', 'tw-fr-row')), name = row.appendChild(el('span', 'tw-fr-name')); name.textContent = p.name;
      const mute = row.appendChild(el('button', 'tw-fr-b')); mute.type = 'button';
      const paint = () => { const on = muted.has(p.name); mute.textContent = on ? 'Muted' : 'Mute'; mute.setAttribute('aria-pressed', String(on)); mute.title = on ? 'Show what they say again' : "Hide what they say. They don't notice."; };
      mute.onclick = () => { muted.set(p.name, !muted.has(p.name)); paint(); };
      paint();
      if (isRemote) continue;
      const out = row.appendChild(el('button', 'tw-fr-b tw-fr-out')); out.type = 'button'; out.textContent = 'Remove';
      out.onclick = async () => {
        if (!out.dataset.sure) { out.dataset.sure = '1'; out.textContent = 'Sure? They lose the game'; return; }
        out.disabled = true;
        try {
          const r = await post('/api/online/kick', { seat: String(p.seat) });
          if (!r || r.ok === false) throw new Error((r && r.error) || 'That did not work. Try again.');
          people = people.filter(x => x !== p); toast(`${p.name} is out. "New code" in the room keeps them from coming back.`, '', 7000); closePanel(); sitting(people);
        } catch (e) { toast(e.message, 'bad'); out.disabled = false; }
      };
    }
  }

  return {
    waiting, nudged, seatAi,
    /** You don't want to read what this person says. */
    mutes: name => muted.has(name),
    /** The result screen: one word to the others. */
    goodGame(box) {
      if (!people.length || !box) return;
      const b = el('button', 'tw-btn tw-over-gg'); b.type = 'button'; b.textContent = 'Say good game';
      b.onclick = () => { b.disabled = true; b.textContent = 'Said'; say('Good game'); };
      box.appendChild(b);
    },
    closePanel,
    /** A new connection: who the AI plays for now, who is here. */
    welcome(m) { sitting(m.people); ais.clear(); mine = null; asked = false; root.querySelector('.tw-aiseat')?.remove(); for (const a of m.seatAi || []) seatAi(a, true); },
    passed(m) { o.dropQuestion?.(); toast(m.text || 'Your host passed for you this once.', '', 5000); },
    playedByAi: name => [...ais.values()].includes(name),
    get away() { return !!mine; },
    get othersFirst() { return !!now && !now.disconnected; },   // the game is there, somebody else is asked
  };
}
