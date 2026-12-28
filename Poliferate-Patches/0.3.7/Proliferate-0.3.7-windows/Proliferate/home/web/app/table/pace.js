// R19 pause: Pause / Play and the game's speed (Smart / Slow / Normal / Fast), one compact group in the top bar beside
// Focus / Split / All. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// Owner: "I'm trying to talk to you right now but the AI keeps playing in the background" (fix #3). The group replaces the
// old animation-speed button (1×) and Watch the AI's Pause / speed row, so there is one speed control in every game.
//   - Pause / Play (P; Space too in Watch the AI): a normal game sends {"type":"settings","smartStops":{"pause":bool}}
//     (server: GamePause; the AIs stop at their next action, no timer counts the wait); a watch game uses its own
//     {"watch":{"paused":bool}} (watch.js). In a game with friends only the host can pause: a friend's table has no Pause
//     button and shows "Paused by <host>" (the server sends {"type":"pause","paused":bool,"by":name} and "pause" on states).
//   - 0.3.6, only while paused: Next (N) lets one thing happen, by any player, and the game holds again ({"step":true}; shown
//     when the server says it can: "steps" on state.watch / pause). Watch the AI also has Back (B): the table one thing
//     earlier (lookback.js); Next then goes forward again, at the newest moment it is Next once more. The chip says what
//     you look at.
//   - Smart / Slow / Normal / Fast: how long each action stays on screen and how fast the table animates. Smart (0.3.6, the
//     choice of a new player): quick when it doesn't concern you, slower for big plays and attacks on you; Slow weighs the same
//     way with more time (server: PaceWeight). A normal game: opponent
//     pace Smart / Relaxed / Normal / Fast (the server's presentation pauses) with animations 1× / 1× / 1× / 2×; a watch game: its speed
//     (every player paced) with the same animations. Finer choices (Instant animations, Opponent pace) stay in Settings.
//   - Paused: a calm chip in the top bar, in the step rail's place like the opponent-action ticker ("Paused  P to play",
//     or "Paused by Ashling"); pointing at the bar shows the steps.

import { el, esc, appDialogOpen } from './util.js';
import { device } from '../common/device.js';   // R23 table: touch wording before the table's own tw-touch class is set

// plain play / pause glyphs (the table's icon set has none)
const PAUSE_IC = '<svg class="tw-ic" viewBox="0 0 24 24" aria-hidden="true"><rect x="6.5" y="5" width="3.6" height="14" rx="1" fill="currentColor" stroke="none"/><rect x="13.9" y="5" width="3.6" height="14" rx="1" fill="currentColor" stroke="none"/></svg>';
const PLAY_IC = '<svg class="tw-ic" viewBox="0 0 24 24" aria-hidden="true"><path d="M8 5.5v13l10.5-6.5z" fill="currentColor" stroke="none"/></svg>';
const BACK_IC = '<svg class="tw-ic" viewBox="0 0 24 24" aria-hidden="true"><path d="M17.5 5.5v13L8.5 12z" fill="currentColor" stroke="none"/><rect x="5" y="5.5" width="2.6" height="13" rx="1" fill="currentColor" stroke="none"/></svg>';
const NEXT_IC = '<svg class="tw-ic" viewBox="0 0 24 24" aria-hidden="true"><path d="M6.5 5.5v13l9-6.5z" fill="currentColor" stroke="none"/><rect x="16.4" y="5.5" width="2.6" height="13" rx="1" fill="currentColor" stroke="none"/></svg>';
export { PAUSE_IC, PLAY_IC };

const SPEEDS = ['smart', 'slow', 'normal', 'fast'];
const LABEL = { smart: 'Smart', slow: 'Slow', normal: 'Normal', fast: 'Fast' };
/** A normal game's presets: the server's opponent pace and the table's animation speed. */
const PRESET = { smart: { pace: 'smart', anim: 1 }, slow: { pace: 'relaxed', anim: 1 }, normal: { pace: 'normal', anim: 1 }, fast: { pace: 'fast', anim: 2 } };
const PACE_TO = { smart: 'smart', relaxed: 'slow', normal: 'normal', fast: 'fast' };

export function createPace(ctx, { root, signal, send, anim, watch, look, isRemote, toast, onChange }) {
  const $ = s => root.querySelector(s);
  const cssHref = new URL('./pace.css', import.meta.url).href;   // its own sheet, once per document
  if (!document.querySelector('link[data-tw-pace]')) {
    const l = Object.assign(document.createElement('link'), { rel: 'stylesheet', href: cssHref });
    l.setAttribute('data-tw-pace', '');
    document.head.append(l);
  }
  let paused = false, by = '', localUntil = 0, over = false, practice = false;
  let steps = null, pressedAt = 0, slowT = 0, talked = false;   // steps: null = this server knows no Next; pressedAt: one is on its way

  // ---------------------------------------------------------------- the group (first in the top bar; Focus / Split / All
  // is put before it when there are opponents to arrange)
  const grp = el('div', 'tw-playgrp');
  grp.setAttribute('role', 'group'); grp.setAttribute('aria-label', 'Pause and game speed');
  grp.innerHTML = `<button class="tw-pp" aria-pressed="false"></button>`
    + `<button class="tw-stepb tw-back" hidden>${BACK_IC}<span>Back</span></button><button class="tw-stepb tw-next" hidden>${NEXT_IC}<span>Next</span></button>`
    + SPEEDS.map(v => `<button data-speed="${v}" aria-pressed="false">${LABEL[v]}</button>`).join('');
  $('.tw-topbtns').prepend(grp);
  const chip = el('div', 'tw-pausedchip');
  chip.hidden = true;
  chip.setAttribute('role', 'status'); chip.setAttribute('aria-live', 'polite');
  // in the top bar, in the step rail's place (as the opponent-action ticker does; pointing at the bar shows the rail): it
  // never covers a card or a board
  ($('.tw-ticker') || $('.tw-rail')).after(chip);

  const watching = () => !!watch?.active();
  /**
   * This table may pause: Watch the AI, or a game this computer hosts (vs the AI, or hosting friends). Not a friend's
   * table (the host pauses), not Practice (the dummy never acts; P opens the practice tools there).
   */
  const canPause = () => !over && (watching() || (!isRemote && !practice));
  const key = () => (watching() ? 'Space or P' : 'P');
  const keyHint = () => (device.touch ? '' : ` (${key()})`);   // R23 table: no keys on a phone

  function speedNow() {
    if (watching()) return watch.speed();
    return PACE_TO[ctx.settings.stops.oppPace || 'normal'] || 'normal';
  }
  function setSpeed(v) {
    if (!PRESET[v]) return;
    if (watching()) watch.setSpeed(v);
    else { ctx.settings.stops.oppPace = PRESET[v].pace; ctx.saveSettings(); }   // R8: sent in smartStops (opponent pace)
    if (anim.speed !== 0) anim.setSpeed(PRESET[v].anim);   // 0.3.3: "Instant" animations (settings) stay instant
    draw(); onChange?.();
    toast(`Speed: ${LABEL[v]}`, '', 1400);
  }
  function setPaused(p) {
    if (!canPause()) return;
    if (watching()) { watch.setPaused(p); return; }   // watch.js tells us back (onState / draw)
    paused = p; by = ctx.me || ''; localUntil = Date.now() + 2500;   // the server's echo may still show the old value a moment
    send({ type: 'settings', smartStops: { pause: p } });
    draw();
  }
  /** The server's word: it can do Next, and how many are still to come. */
  function hear(x) {
    if (!x || typeof x.steps !== 'number') { if (x) steps = null; return; }
    steps = x.steps;
    if (!steps) { pressedAt = 0; clearTimeout(slowT); }
  }
  const canStep = () => steps !== null && (watching() || !ctx.decision);   // (a question is open to you: the game waits for your answer, not for Next)
  function next() {
    if (!isPaused() || !canPause()) return;
    if (look.at) { look.forward(); return; }
    if (!canStep()) return;
    talked = true; pressedAt = Date.now();
    if (watching()) watch.step(); else send({ type: 'settings', smartStops: { step: true } });
    clearTimeout(slowT); slowT = setTimeout(draw, 700);   // an AI that thinks for a while: the chip says so
    draw();
  }
  function back() { if (isPaused() && canPause() && watching()) look.back(); }
  const toggle = () => setPaused(!isPaused());
  /** The action panel's line while paused and nothing is asked of you (decide.js). */
  ctx.pausedText = () => {
    const mine = watching() || !by || by === ctx.me;
    return mine ? `Paused: press Play${keyHint()} to go on${canStep() && canPause() ? `, or Next${device.touch ? '' : ' (N)'} for one thing at a time` : ''}` : `Paused by ${by}: the game goes on when they press Play`;
  };
  const isPaused = () => (watching() ? watch.isPaused() : paused);

  function tip(v) {
    const who = watching() ? "every player's actions" : "opponents' actions";
    return v === 'smart' ? `Smart: quick when it doesn't concern ${watching() ? 'the seat you watch' : 'you'}, slower for big plays and attacks on ${watching() ? 'it' : 'you'}`
      : v === 'slow' ? `Slow: ${who} stay on screen much longer, most of all what concerns ${watching() ? 'the seat you watch' : 'you'}`
      : v === 'fast' ? `Fast: ${who} move along quickly, animations 2×`
      : `Normal: ${who} stay on screen long enough to follow`;
  }
  const say = h => { if (chip._said !== h) { chip._said = h; chip.innerHTML = h; } };
  function draw() {
    const p = isPaused();
    const pb = grp.querySelector('.tw-pp');
    pb.hidden = !canPause();
    pb.innerHTML = p ? `${PLAY_IC}<span>Play</span>` : `${PAUSE_IC}<span>Pause</span>`;
    pb.title = p ? `Play: the game goes on (${key()})` : `Pause: the game waits, AIs included, until you press Play (${key()})`;
    pb.setAttribute('aria-pressed', p ? 'true' : 'false');
    pb.classList.toggle('tw-on', p);
    const on = p && !pb.hidden, bb = grp.querySelector('.tw-back'), nb = grp.querySelector('.tw-next');
    if (!p) { talked = false; pressedAt = 0; clearTimeout(slowT); }
    bb.hidden = !on || !watching();
    bb.disabled = !look.canBack();
    nb.hidden = !on || !(look.at || canStep());
    nb.classList.toggle('tw-busy', !!pressedAt && !look.at);
    const kb = device.touch ? '' : ' (B)', kn = device.touch ? '' : ' (N)';
    bb.title = bb.disabled ? 'Back: nothing earlier to show yet' : `Back: see the table one thing earlier; the game does not change${kb}`;
    nb.title = look.at ? `Next: one thing forward again${kn}` : `Next: one thing happens (a spell, a land, an attack\u2026), then the game waits again${kn}`;
    for (const b of [bb, nb]) b.setAttribute('aria-label', b.title);
    const sp = speedNow();
    grp.querySelectorAll('[data-speed]').forEach(b => {
      const on = b.dataset.speed === sp;
      b.classList.toggle('tw-on', on); b.setAttribute('aria-pressed', on ? 'true' : 'false');
      b.title = tip(b.dataset.speed);
    });
    root.classList.toggle('tw-paused', p);
    const was = !!ctx.paused;
    ctx.paused = p && !over;   // the table's own "nothing arrived for a while" timers and the action panel read this
    if (was !== ctx.paused) ctx.decide?.render();   // "Ashling is thinking…" becomes "Paused…" and back
    chip.hidden = !p || over;
    if (p) {
      const mine = watching() || !by || by === ctx.me, words = look.words(), slow = pressedAt && !look.at && Date.now() - pressedAt > 600;
      chip.classList.toggle('tw-pc-old', !!look.at);
      const tells = !!(look.at || slow || (words && mine && (watching() || talked)));
      chip.classList.toggle('tw-pc-tells', tells);
      if (tells) {   // what you look at: an old moment, or the last thing that happened
        say(`<span class="tw-pc-in">${PAUSE_IC}<b>${look.at ? `${look.at} back` : 'Paused'}</b><span class="tw-pc-what">${slow ? 'An AI is thinking\u2026' : words}</span></span>`);
        // a phone's top bar has no room for it: it lies on the line between the boards
        if (ctx.phone?.active) chip.style.setProperty('--pc-y', Math.round($('.tw-mid')?.getBoundingClientRect().top || innerHeight * .42) + 'px');
        chip.title = `${look.at ? `${look.at} back: ` : ''}${chip.querySelector('.tw-pc-what').textContent}${look.at ? '. The game itself has not changed: Play or Next bring you back to it' : ''}`;
        return;
      }
      say(`<span class="tw-pc-in">${PAUSE_IC}<b>Paused</b>${mine ? (canPause() ? `<span>${device.touch ? 'Tap to play' : esc(key()) + ' to play'}</span>` : '') : `<span>by ${esc(by)}</span>`}</span>`);
      chip.title = mine ? 'The game waits until you press Play' : `${by} paused the game; it goes on when they press Play`;
    }
  }

  // R23 table: on a touch screen the chip says "Tap to play" (no P key): a tap on it plays, like the Play button
  chip.addEventListener('click', e => {
    if (!device.touch || !isPaused() || !canPause() || !(watching() || !by || by === ctx.me)) return;
    e.stopPropagation(); if (look.at) look.live(); else toggle();
  }, { signal });
  grp.addEventListener('click', e => {
    const b = e.target.closest('button');
    if (!b) return;
    e.stopPropagation();
    if (b.classList.contains('tw-pp')) toggle();
    else if (b.classList.contains('tw-next')) next();
    else if (b.classList.contains('tw-back')) back();
    else if (b.dataset.speed) setSpeed(b.dataset.speed);
  }, { signal });
  // P pauses / plays (Space in Watch the AI: watch.js); never while typing or with a modifier
  addEventListener('keydown', e => {
    if (!root.isConnected || appDialogOpen() || e.ctrlKey || e.metaKey || e.altKey || e.repeat) return;
    if (e.target.closest?.('input, textarea, select, [contenteditable="true"]')) return;
    if (e.key !== 'p' && e.key !== 'P') return;
    if (!canPause() || !ctx.state || ctx.topWindow?.()?.name === 'tw-ask') return;   // 0.3.3 (D-143): behind any other window it works (util.js windowKey)
    e.preventDefault(); e.stopPropagation();
    toggle();
  }, { capture: true, signal });
  // 0.3.6: N = Next, B = Back, only while paused and with nothing open over the table (a question has its own N for No)
  addEventListener('keydown', e => {
    if (!root.isConnected || appDialogOpen() || e.ctrlKey || e.metaKey || e.altKey || !/^[nb]$/i.test(e.key)) return;
    if (e.target.closest?.('input:not([type="checkbox"]), textarea, select, [contenteditable="true"]')) return;
    if (!isPaused() || !canPause() || !ctx.state || ctx.windowOpen?.() || ctx.dialogs?.current) return;
    const nx = e.key.toLowerCase() === 'n', b = grp.querySelector(nx ? '.tw-next' : '.tw-back');
    if (b.hidden) return;
    e.preventDefault(); e.stopPropagation();
    if (!e.repeat) (nx ? next : back)();
  }, { capture: true, signal });

  return {
    /** {"type":"pause"} from the server (every seat; a friend's table learns the host paused). */
    onMessage(m) {
      if (!m || m.type !== 'pause' || watching()) return;
      paused = !!m.paused; by = m.by || ''; localUntil = 0; hear(m);
      draw();
    },
    /**
     * Every state: "pause" while paused. A state without it does not mean Play: a decision re-sent after a reload can
     * carry a state built before the pause; Play always comes as a "pause" message (or a welcome without "pause").
     */
    onState(s) {
      if (!s) return;
      practice = !!s.practice;
      hear(watching() ? s.watch : s.pause);
      if (!watching() && s.pause?.paused && Date.now() > localUntil) { paused = true; by = s.pause.by || by; }
      draw();
    },
    /** The welcome (a reload, a rejoin, a friend joining): "pause" says whether the game is paused right now. */
    onWelcome(m) {
      if (watching() || !m) return;
      paused = !!m.pause?.paused; by = m.pause?.by || ''; localUntil = 0; hear(m.pause);
      draw();
    },
    /** A question opened or closed: Next is for when nothing is asked of you. */
    asked() { if (ctx.paused) draw(); },
    /** Game over (or a new game at the same table). */
    gameOver(isOver) { over = !!isOver; if (over) paused = false; draw(); },
    /**
     * R21 android: the app went to the background (docs/ANDROID-PLAN.md 3.10): pause a game this table may pause (vs the
     * AI, Watch the AI, a game it hosts). No auto-resume: the player presses Play when back. True = it paused now.
     */
    pauseForBackground() {
      if (!canPause() || !ctx.state || isPaused()) return false;
      setPaused(true);
      return true;
    },
    /** Before conceding: a held game must go on, or the concession waits for Play. */
    release() { if (paused && !watching() && !isRemote) setPaused(false); },
    draw,
    isPaused,
    /** 0.3.6: the table's Settings (a phone's only place for the speed) set the watched game's speed too. */
    speed: speedNow, setSpeed, watching,
    /** R19 finish: the animation speed the top bar's choice gives (Settings' "Instant animations" turns back to it). */
    animSpeed: () => PRESET[speedNow()]?.anim ?? 1,
  };
}
