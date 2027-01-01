// Proliferate: other people at your table (docs/MULTIPLAYER.md): who the game waits for and what you can do about it, a reminder for you, and
// the AI on a friend's seat. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// Nobody ever loses by time: everything here is said or offered, and only a click does something.

import { QUICK_CHAT, muted, talk, typed, readable, chatNote, safeLine, readyLine, whoseApp } from '../common/lobby.js';
import { icon } from './util.js';

const sound = () => import('../common/audio.js');   // (when it is needed: the page's checks run without a browser)
const SPEAKER = '<svg class="tw-ic" viewBox="0 0 24 24" aria-hidden="true"><path d="M4 9.5v5h3.5L12 18.5v-13L7.500 9.5zM15.500 9a4.200 4.200 0 0 1 0 6M18 6.500a7.800 7.800 0 0 1 0 11"/></svg>';

const clock = s => `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;

const list = n => n.length < 2 ? n.join('') : n.slice(0, -1).join(', ') + ' and ' + n.at(-1);

/**
 * What the line says now, and its buttons. m = the host PC's "waitingFor"; s = seconds waited (away: seconds left to come back);
 * host = this is the host's own table; keep = "keep waiting" was pressed, ask again at this second; paused = the game stands still on purpose.
 */
export function waitLine(m, s, { host = false, keep = 0, paused = false, safe = '' } = {}) {   // (safe = whose app goes on when this PC stays offline, 0.3.8)
  if (m.disconnected) {
    if (m.link) return { text: `The online connection is down. It comes back by itself, and everybody keeps their seat.${safe ? ` If it takes longer than about 3 minutes, the game goes on in ${safe} Proliferate.` : ''}`, buttons: host && m.ai && !safe ? ['ai'] : [] };   // (an AI set now would be gone after the change)
    const text = `Waiting for ${m.all ? list(m.all.map(x => x.name)) : m.name} to reconnect (${clock(s)})…${m.ai ? ' After that the AI plays for them.' : ''}`;
    return { text, buttons: host ? [...(m.ai ? ['ai'] : []), 'device'] : [] };
  }
  if (m.first && s < 30) return { text: m.lost ? `The next game is starting. ${m.name} lost the last one and picks who goes first…` : `The game is starting. ${m.name} won the coin toss and picks who goes first…`, buttons: [] };
  // opening hands: everybody chooses at the same time, and whoever is done reads who isn't
  const who = !m.hand ? m.name : (m.choosing || []).length > 1 ? `${list(m.choosing)} to choose their hands` : `${m.name} to choose a hand`;
  const text = s < 30 ? `Waiting for ${who}…` : `Waiting for ${who}… ${clock(s)}`;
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
  let timer = 0, now = null, t0 = 0, keep = 0, nudgedAt = -1e9, mine = null, asked = false, title = '', canLeave = false, leaving = null;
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
    if (!m || !m.name) { now = null; root.classList.remove('tw-waitdock'); if (w) { w.hidden = true; w.textContent = ''; } return; }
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
      const line = waitLine(m, s, { host: !isRemote, keep, paused: ctx.paused, safe: whoseApp(others2().length ? others2() : offlineHeirs(m)) });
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
        for (const x of m.all || [m]) {   // (two people gone: one line, one button for both)
          if (what === 'device') ctx.tell(await (await import('../common/backcode.js')).returnCode({ name: x.name }));
          else { const r = await post('/api/online/' + what, { seat: String(x.seat), on: true }); if (!r || r.ok === false) throw new Error((r && r.error) || 'That did not work. Try again.'); }
        }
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

  /** They are here: what the host read about them goes. */
  function isBack(name) { const b = root.querySelector('.tw-wantsback'); if (b && b.dataset.who === name) b.remove(); }
  /** 0.3.8 (host): somebody who was away opened the link on another device, and needs the code for it. */
  const notNow = new Set();   // (their absence the host said "Not now" to: not asked about again)
  function wantsBack(m) {
    const which = `${m.since}|${m.name}`, old = root.querySelector('.tw-wantsback');
    if (isRemote || !m.name || notNow.has(which) || old?.dataset.who === m.name) return;   // (it is on the screen already, perhaps with the code)
    old?.remove();
    const b = root.appendChild(el('div', 'tw-wantsback')); b.setAttribute('role', 'status'); b.dataset.who = m.name;
    b.appendChild(el('span', '', '')).textContent = `${m.name} wants the seat back, from another device or browser.`;
    const add = (text, f) => { const k = b.appendChild(el('button', 'tw-btn', text)); k.type = 'button'; k.onclick = f; return k; };
    const yes = add('Get their code', async () => {
      yes.disabled = true;
      try { const t = await (await import('../common/backcode.js')).returnCode({ name: m.name }); b.querySelector('span').textContent = t; yes.remove(); no.textContent = 'Done'; } catch (e) { toast(e.message, 'bad'); yes.disabled = false; }
    });
    const no = add('Not now', () => { if (no.textContent === 'Not now') notNow.add(which); b.remove(); });
    o.chime?.();
  }

  /** The AI plays a seat, or its player does again. first = read in the welcome: no word about it. */
  function seatAi(m, first = false) {
    if (m.ai) ais.set(m.seat, m.name); else ais.delete(m.seat);
    if (!m.ai) isBack(m.name);
    if (m.name === ctx.me) return own(m, first);
    if (!first) toast(m.ai ? `The AI plays for ${m.name} now. They can come back at any time.` : `${m.name} is back and plays again.`, '', 5000);
    o.redraw?.();
  }

  function own(m, first) {
    let b = root.querySelector('.tw-aiseat');
    if (!m.ai) { mine = null; asked = false; b?.remove(); if (!first) toast('You play again, from your next decision on.', '', 4000); o.redraw?.(); return; }
    mine = m;
    o.dropQuestion?.();
    if (leaving) { leaving(); return; }   // (they are on their way out)
    if (!b) {
      b = root.appendChild(el('div', 'tw-aiseat'));
      b.setAttribute('role', 'status');
      b.appendChild(el('span', '', m.why === 'host' ? 'Your host lets the AI play for you.' : m.why === 'left' ? 'The AI plays for you, as you asked.' : 'You were away, so the AI plays for you.'));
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
  /** Who was only away, or left the seat to the AI, has it again as soon as they look at the table. (The host's word stands until you press the button.) */
  const goBack = () => { if (mine && mine.why !== 'host' && !leaving && !document.hidden) takeBack(); };
  document.addEventListener('visibilitychange', goBack, { signal });

  /** "Let the AI play for me": true once the game has said that it does. */
  const aiPlays = () => new Promise(done => {
    let t = 0;
    const end = ok => { clearTimeout(t); if (!ok) leaving = null; done(ok); };
    leaving = () => end(true);
    t = setTimeout(() => end(false), 4000);
    send({ type: 'aiPlay' });
  });
  // 0.3.8 host switching: whose Proliferate runs the game when it isn't the first host's any more, and whose could go on with it (null = not said)
  // coming = apps that still catch up with the game: they can go on with it too, only later
  const catching = m => (Array.isArray(m?.coming) ? m.coming : []).map(String);
  let runs = '', safe = null, coming = [], greeted = false, paintSafe = null;
  const here = () => !isRemote || !!runs && runs === ctx.me;   // the game runs in this very app
  // our own line is down: nobody's app answers any more, but whoever could go on until then still can
  let dropped = null, linkAt = 0;
  const offlineHeirs = m => { if (!m.link) { linkAt = 0; return []; } linkAt ||= Date.now(); return dropped && Math.abs(linkAt - dropped.at) < 60000 ? dropped.names : []; };
  const others2 = () => (safe || []).filter(n => n !== ctx.me);
  const hold = () => others2().length ? ` If you close Proliferate, the game goes on in ${whoseApp(others2())} Proliferate.` : ' Keep Proliferate open on this computer: it runs the game for everyone.';
  const ago = () => here() ? `Your seat waits 3 minutes, then the AI plays until you're back.${hold()}` : 'Your seat waits 3 minutes. After that the AI plays until you are back.';
  function runsIn(name, first) {
    if (!name || name === runs) return false;
    runs = name;
    if (first) return false;   // (a page that was opened just now: nothing changed for it)
    toast(name === ctx.me ? 'The game runs in your Proliferate now, so keep it open. The last step may be asked again.' : `The game goes on in ${name}'s Proliferate. Everybody keeps their seat. The last step may be asked again.`, '', 7000);
    return true;
  }
  /** The leave button in a game with other people: how do you want to go? box = the table's small question window. */
  function askLeave(box, { exit, refocus }) {
    const row = (cls, name, text) => `<button type="button" class="tw-btn tw-leave-b ${cls}"><b>${name}</b><span>${text}</span></button>`;
    box.innerHTML = `<div class="tw-ask-box tw-leave" role="dialog" aria-label="Leave the table"><h3>${icon('exit')} Leave the table?</h3>
      ${row('tw-leave-ai', 'Let the AI play for me', !here() ? 'It takes over right away, so nobody waits. Come back any time and play on yourself.'
        : `It takes over right away, so nobody waits.${others2().length ? hold() : ' Proliferate has to stay open on this computer, or the game ends for everyone.'}`)}
      ${row('tw-leave-soon', "I'll be right back", ago())}
      ${row('tw-leave-lose', 'Concede', 'You lose this game. The others can play on.')}
      <div class="tw-ask-btns"><button type="button" class="tw-btn tw-ask-no">Keep playing <kbd>Esc</kbd></button></div></div>`;
    box.hidden = false;
    const close = () => { box.hidden = true; box.innerHTML = ''; refocus?.(); };
    const on = (q, f) => { box.querySelector(q).onclick = f; };
    box.onclick = e => { if (e.target === box) close(); };
    on('.tw-ask-no', close);
    on('.tw-leave-soon', () => { close(); exit(); });
    on('.tw-leave-lose', () => { close(); ctx.askConcede(); });
    on('.tw-leave-ai', async () => {
      const all = [...box.querySelectorAll('button')], b = box.querySelector('.tw-leave-ai');
      all.forEach(x => { x.disabled = true; });
      b.querySelector('span').textContent = 'One moment…';
      o.release?.();   // (the host's Pause would hold the AI too)
      if (await aiPlays()) { close(); exit(); return; }
      close();
      toast('That did not get through: no connection right now. Try again in a moment.', 'bad');
    });
    setTimeout(() => box.querySelector('.tw-ask-no')?.focus(), 30);
  }

  // ------------------------------------------------------------------ the friends at this table: talking, Mute, and (host) Remove
  let people = [], panel = null, paintLines = null;
  let open = false, phrases = false;   // open = strangers sit here, and the host's app reads every line first; phrases = the host switched typing off
  let free = false, known = false, lines = [], seen = 0, draft = '';   // free = people may type here; seen = the newest line you had in front of you (the host's clock); draft = typed, not sent
  /** One line to the others; false = there is no connection right now. */
  const say = async text => {
    if (!isRemote) { try { const r = await post('/api/online/chat', { text }); if (r && r.ok === false) throw new Error(r.error || 'That did not work. Try again.'); return true; } catch (e) { toast(e.message, 'bad'); return false; } }
    if (o.online && !o.online()) { toast('Not sent: no connection right now. Try again in a moment.', 'bad'); return false; }
    send({ type: 'chat', text }); return true;
  };
  const talking = () => !!panel && !panel.classList.contains('tw-soundbox');
  const news = on => { root.classList.toggle('tw-talknew', on); const b = root.querySelector('.tw-b-friends'); if (b) b.title = on ? 'New message' : tipOf(); };
  const hides = l => !readable(l, open), types = () => free && !(open && typed.hidden);
  const tipOf = () => !open && (talk.link || free) ? 'Talk to your friends' : 'Say something to the others';
  const others = l => l.from !== ctx.me && !hides(l);
  /** Somebody said something: it shows for a moment in the top bar's row, where no card and no question is, and stays in the box. */
  function chat(m) {
    const line = { from: String(m.from || 'Friend'), text: String(m.text), at: Number(m.at) || Date.now() };
    lines.push(line); if (lines.length > 40) lines.shift();
    if (hides(line)) return;
    if (talking()) { seen = Math.max(seen, line.at); paintLines(); return; }
    if (others(line)) news(true);
    const text = `${line.from}: ${line.text}`, t = toast(text, 'tw-said', Math.min(7000, 2600 + 40 * Math.max(0, text.length - 40)));
    if (!t || !t.isConnected) return;
    t.textContent = text;   // (as it was written: the table's own words are changed for a finger, "click" to "tap")
    (root.querySelector('.tw-saids') || root.appendChild(el('div', 'tw-saids'))).replaceChildren(t);
  }
  /** What the host's game knows about talking here: at every new connection, so that a line said while you were away is there too. */
  function talkIs(t, first = false) {
    const was = `${free} ${open} ${phrases}`; let moved = false;
    free = t && typeof t === 'object' ? t.free === true : isRemote && talk.free;   // (an older host doesn't say it: what the room said)
    open = !!t && t.open === true; phrases = open && t.phrases === true;
    if (t && typeof t === 'object') { if ('heirs' in t || first) { safe = Array.isArray(t.heirs) ? t.heirs : null; coming = catching(t); } moved = runsIn(t.runs, first && !greeted); }
    if (first) greeted = true;
    paintSafe?.();
    if (t && Array.isArray(t.said)) {
      lines = t.said.filter(l => l && l.text).map(l => ({ from: String(l.from || 'Friend'), text: String(l.text), at: Number(l.at) || 0 }));
      const newest = Math.max(0, ...lines.filter(others).map(l => l.at));
      if (!known || talking()) seen = Math.max(seen, newest); else if (newest > seen) news(true);
      known = true;
    }
    if (talking()) { if (was !== `${free} ${open} ${phrases}`) openPanel(); else paintLines(); }
    return moved;   // (the game runs in somebody else's app now)
  }
  /** Who sits here besides you. The button is only there when somebody does. */
  function sitting(list) {
    people = (list || []).filter(p => p.name !== ctx.me);
    const bar = root.querySelector('.tw-topbtns');
    let b = root.querySelector('.tw-b-friends');
    if (!people.length) { b?.remove(); root.querySelector('.tw-b-sound')?.remove(); if (b) news(false); closePanel(); return; }
    sound().then(a => a.audioWithFriends(true)).catch(() => {});
    if (b) b.title = root.classList.contains('tw-talknew') ? b.title : tipOf();
    if (b || !bar) return;
    b = el('button', 'tw-ibtn tw-b-friends', icon('chat'));
    b.type = 'button'; b.title = tipOf(); b.setAttribute('aria-label', 'Friends'); b.setAttribute('aria-expanded', 'false');
    b.onclick = () => { if (talking()) closePanel(); else openPanel(); };   // (the click goes on: on a phone it closes the More menu)
    bar.insertBefore(b, bar.querySelector('.tw-b-log'));
    // 0.3.6: the sound of the game over a friend's voice: one click, no settings
    const v = el('button', 'tw-ibtn tw-b-sound', SPEAKER);
    v.type = 'button'; v.title = 'How loud the game is. It starts low when you play with others, so you can hear each other.'; v.setAttribute('aria-label', 'Game volume'); v.setAttribute('aria-expanded', 'false');
    v.onclick = () => { if (panel?.classList.contains('tw-soundbox')) closePanel(); else openSound(); };
    bar.insertBefore(v, b.nextSibling);
    ctx.refold?.();
    document.addEventListener('pointerdown', e => { if (panel && !e.target.closest?.('.tw-friends, .tw-b-friends, .tw-b-sound')) closePanel(); }, { capture: true, signal });
    addEventListener('keydown', e => { if (e.key === 'Escape' && panel && !e.isComposing) { e.preventDefault(); e.stopImmediatePropagation(); closePanel(); } }, { capture: true, signal });
    addEventListener('resize', () => fit(), { signal });
    for (const ev of ['resize', 'scroll']) globalThis.visualViewport?.addEventListener(ev, () => fit(), { signal });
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
    panel.appendChild(el('p', 'tw-sound-note', 'Music and game sounds together, for games with other people. Your games against the AI keep their own volume.'));
    paint(); range.focus();
  }
  function closePanel() { panel?.remove(); panel = paintLines = paintSafe = null; root.querySelector('.tw-b-sound')?.setAttribute('aria-expanded', 'false'); root.querySelector('.tw-b-friends')?.setAttribute('aria-expanded', 'false'); }
  /** Where the box is: under its button and over the stack; with too little room there, beside the stack and over your hand. On a phone: right over the keyboard. */
  function fit() {
    if (!talking()) return;
    const log = panel.querySelector('.tw-fr-log'); log.style.maxHeight = '';
    measure();
    if (log.scrollHeight > log.clientHeight) { log.style.maxHeight = Math.floor(log.clientHeight / 20) * 20 + 'px'; log.scrollTop = log.scrollHeight; }   // (whole lines)
  }
  function measure() {
    const R = root.getBoundingClientRect(), z = R.width / (root.offsetWidth || R.width) || 1, set = (k, v) => panel.style.setProperty(k, Math.round(v / z) + 'px'), vv = globalThis.visualViewport;
    if (root.classList.contains('tw-m')) {
      const top = vv ? Math.max(0, vv.offsetTop - R.top) : 0, end = vv ? Math.min(R.height, vv.offsetTop + vv.height - R.top) : R.height;
      set('--fr-low', R.height - end); set('--fr-top', top); set('--fr-max', end - top - 16); panel.classList.toggle('tw-fr-tight', (end - top) / z < 260);   // (a phone on its side with its keyboard: the lines need the room)
      return;
    }
    const r = q => { const x = root.querySelector(q)?.getBoundingClientRect(); return x && x.height ? x : null; }, top = R.top + 56 * z, stack = r('.tw-stack'), hand = Math.min(...[...root.querySelectorAll('.tw-hand > .tw-card')].map(c => c.getBoundingClientRect().top), (r('.tw-actions') || R).top || R.bottom);
    set('--fr-right', 8 * z); set('--fr-max', (stack && stack.left > R.left + R.width / 2 ? stack.top : hand) - 8 - top);
    if (stack && panel.scrollHeight > panel.clientHeight + 1) { set('--fr-right', R.right - stack.left + 8); set('--fr-max', Math.max(160, hand - 8 - top)); }
  }
  function openPanel() {
    closePanel();
    panel = root.appendChild(el('div', 'tw-friends tw-talk'));
    panel.setAttribute('role', 'dialog'); panel.setAttribute('aria-label', 'Friends');
    root.querySelector('.tw-b-friends')?.setAttribute('aria-expanded', 'true');
    const log = panel.appendChild(el('div', 'tw-fr-log')); log.setAttribute('aria-live', 'polite');
    paintLines = () => {
      const l = lines.filter(x => !hides(x));
      log.replaceChildren(...l.map(x => { const row = el('div', ''), who = row.appendChild(el('b', '')), what = row.appendChild(el('span', '')); who.textContent = x.from; what.textContent = x.text; return row; }));
      log.hidden = !l.length; fit(); log.scrollTop = log.scrollHeight;
    };
    seen = Math.max(seen, ...lines.map(l => l.at)); news(false); root.querySelector('.tw-saids')?.replaceChildren();   // (it is in the box now)
    let field = null;
    if (open) {
      const p = panel.appendChild(el('div', 'tw-fr-note')); p.appendChild(el('span', '')).textContent = chatNote({ typing: free, phrases });
      if (!phrases) { const h = p.appendChild(el('button', 'tw-fr-talk tw-fr-hide')); h.type = 'button'; h.textContent = typed.hidden ? 'Show chat' : 'Hide chat'; h.title = typed.hidden ? 'Read and write typed messages again' : 'You see only the ready phrases, here and at the next open tables. Nobody else notices.'; h.onclick = () => { typed.hidden = !typed.hidden; openPanel(); }; }
    }
    if (types()) {
      const form = panel.appendChild(el('form', 'tw-fr-form'));
      field = form.appendChild(el('input', 'tw-fr-in')); Object.assign(field, { type: 'text', maxLength: 200, placeholder: 'Say something…', autocomplete: 'off', enterKeyHint: 'send', value: draft }); field.setAttribute('aria-label', 'Message to your friends');
      field.oninput = () => { draft = field.value; };
      const go = form.appendChild(el('button', 'tw-fr-say tw-fr-send', 'Send')); go.type = 'submit';
      form.onsubmit = async e => {
        e.preventDefault();
        const text = field.value.trim(); if (!text) return;
        field.value = draft = '';
        if (!await say(text) && !draft) { draft = text; if (field.isConnected) field.value = text; }   // (what did not go out is not lost)
      };
    }
    const words = panel.appendChild(el('div', 'tw-fr-words'));
    for (const q of QUICK_CHAT) { const b = words.appendChild(el('button', 'tw-fr-say')); b.type = 'button'; b.textContent = q; b.onclick = () => { say(q); closePanel(); }; }
    const list = panel.appendChild(el('div', 'tw-fr-people'));
    for (const p of people) {
      const row = list.appendChild(el('div', 'tw-fr-row')), name = row.appendChild(el('span', 'tw-fr-name')); name.textContent = p.name;
      const mute = row.appendChild(el('button', 'tw-fr-b')); mute.type = 'button';
      const paint = () => { const on = muted.has(p.name); mute.textContent = on ? 'Muted' : 'Mute'; mute.setAttribute('aria-pressed', String(on)); mute.title = on ? 'Show what they say again' : "Hide what they say. They don't notice."; };
      mute.onclick = () => { muted.set(p.name, !muted.has(p.name)); paint(); paintLines?.(); };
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
    if (open && !isRemote) {   // the host's own switch
      const l = list.appendChild(el('label', 'tw-fr-only')), c = l.appendChild(el('input', '')); c.type = 'checkbox'; c.checked = phrases; l.appendChild(el('span', '')).textContent = 'Only ready phrases'; l.title = 'Nobody can type at this table while this is on';
      c.onchange = async () => { c.disabled = true; try { const r = await post('/api/online/phrases', { on: c.checked }); if (!r || r.ok === false) throw new Error((r && r.error) || 'That did not work. Try again.'); } catch (e) { toast(e.message, 'bad'); c.checked = phrases; } c.disabled = false; };
    }
    const safeP = list.appendChild(el('p', 'tw-sound-note', ''));
    paintSafe = () => { safeP.textContent = safeLine(here() ? safe && others2() : safe, here() ? { coming: coming.filter(n => n !== ctx.me) } : { host: runs || 'the host', me: ctx.me, coming }); safeP.hidden = !safeP.textContent; };
    paintSafe();
    if (talk.link) { const v = list.appendChild(el('button', 'tw-fr-talk', 'Talk on Discord')); v.type = 'button'; v.title = talk.tip; v.onclick = () => { talk.open(); closePanel(); }; }
    paintLines();
    const type = () => { if (field?.isConnected && !root.classList.contains('tw-touch')) field.focus({ preventScroll: true }); };   // (a finger opens the keyboard itself)
    panel.addEventListener('click', e => { if (e.target.closest('.tw-fr-people, .tw-fr-send')) type(); });
    type();
  }

  return {
    waiting, nudged, seatAi, wantsBack, chat,
    /** {"type":"talk"}: somebody from the open list sat down, or the last one left; the host's switch; or you have only the ready phrases now. */
    talk: m => talkIs(m),
    /** {"type":"heirs"}: whose app could run the game on. Read in the friends' box and when somebody leaves; no message pops up. */
    heirs(m) { if (others2().length && !m.names?.length) dropped = { names: others2(), at: Date.now() }; safe = Array.isArray(m.names) ? m.names : null; coming = catching(m); paintSafe?.(); },
    /** The host's PC is silent (table.js showAway): what happens next when somebody here can run the game on; '' = nobody can, as far as we know. late = nobody has by now. */
    goesOnLine(late, sure = true) {
      const l = (safe || []).filter(n => n !== runs);
      const soon = l.length ? [] : coming.filter(n => n !== runs);
      if (!l.length && !soon.length) return '';
      const pc = sure ? `${runs ? runs + "'s" : "Your host's"} PC doesn't answer` : `The connection to ${runs || 'your host'} is down`;   // (not sure: it may be our own line)
      return late ? `${pc}, and nobody else runs the game yet. Your seat is kept; this page keeps trying. If nothing happens in the next minutes, open a new table together.`
        : soon.length ? `${pc}. ${readyLine(soon, ctx.me)} Your seat is kept; just leave this page open.`
        : `${pc}. If ${sure ? 'it' : 'their PC'} isn't back within about 3 minutes, the game goes on in ${whoseApp(l, ctx.me)} Proliferate. Your seat is kept; just leave this page open.`;
    },
    /** The game is over: the box makes room for the result, unless you are writing. */
    over() { if (!(draft && talking())) closePanel(); },
    /** You don't want to read what this person says. */
    mutes: name => muted.has(name),
    /** ... or this line: "Hide chat". */
    hides,
    /** The result screen: one word to the others. */
    goodGame(box) {
      if (!people.length || !box) return;
      const b = el('button', 'tw-btn tw-over-gg'); b.type = 'button'; b.textContent = 'Say good game';
      b.onclick = () => { b.disabled = true; b.textContent = 'Said'; say('Good game'); };
      box.appendChild(b);
    },
    closePanel, askLeave,
    /** Does the leave button ask how? (An older host's game doesn't know it; and nothing to ask when the AI has the seat already.) */
    get asksToLeave() { return canLeave && !mine; },
    /** A new connection: who the AI plays for now, who is here. */
    welcome(m) { canLeave = !!m.aiPlay; const moved = talkIs(m.talk, true); sitting(m.people); ais.clear(); mine = null; asked = false; root.querySelector('.tw-aiseat')?.remove(); for (const a of m.seatAi || []) seatAi(a, true); return moved; },
    passed(m) { o.dropQuestion?.(); toast(m.text || 'Your host passed for you this once.', '', 5000); },
    /** In whose app the game runs, when it isn't the first host's any more; else ''. */
    get moved() { return runs; },
    playedByAi: name => [...ais.values()].includes(name),
    get away() { return !!mine; },
    get othersFirst() { return !!now && !now.disconnected; },   // the game is there, somebody else is asked
  };
}
