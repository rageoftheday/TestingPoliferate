// Proliferate: Settings. Table preferences live in "play.settings" (the game table reads them); shell preferences
// in "app.settings". Every change saves at once. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// R23 shell: in the phone app (html.android) Reduced motion's "System" follows the phone's setting, not Windows'.
import { loadPlaySettings, savePlaySettings, PLAY_DEFAULTS, loadAppSettings, saveAppSettings, APP_DEFAULTS, resetBanner,
  linkIsSet, KOFI_PLACEHOLDER, SPONSORS_PLACEHOLDER } from '../common/store.js';
import { esc, icon, toast, confirmDialog } from '../common/ui.js';
import { applyAppSettings } from '../shell.js';
import { get, post, askAgainIn } from '../common/api.js';
import { mountAudioControls } from '../common/audioui.js';
import { resetAudio } from '../common/audio.js';
import { mountAppUpdates, mountAutoCards, restartApp } from '../common/updates.js';
import { cardFailText, cardsWaitText, failedCardsKey } from '../common/cardfail.js';
import { bindTabs } from '../common/tabs.js';
import { switchTell } from '../common/opentable.js';
import { insightsOn, setInsights } from '../common/insights.js';   // R13 online deck insights
import { reenable as reenableNudge } from '../common/supportnudge.js';   // R15 screens-settings
import { beginnerTipsOn, setBeginnerTips } from '../table/tips.js';   // R15 newcomer

let audioCleanup = null;   // the Sound controls listen for changes made elsewhere (Shift+M, the table)

const STEPS = [['UPKEEP', 'Upkeep'], ['DRAW', 'Draw'], ['MAIN1', 'Main 1'], ['COMBAT_BEGIN', 'Beginning of combat'],
  ['COMBAT_DECLARE_ATTACKERS', 'Declare attackers'], ['COMBAT_DECLARE_BLOCKERS', 'Declare blockers'], ['COMBAT_DAMAGE', 'Combat damage'],
  ['COMBAT_END', 'End of combat'], ['MAIN2', 'Main 2'], ['END_OF_TURN', 'End step']];

const sw = (id, label, sub, on) => `<div class="set-row"><div class="lbl"><b id="l-${id}">${label}</b>${sub ? `<span>${sub}</span>` : ''}</div>
  <label class="switch"><input type="checkbox" id="${id}" ${on ? 'checked' : ''} aria-labelledby="l-${id}"><span class="track"></span></label></div>`;
const seg = (id, label, sub, options, value) => `<div class="set-row"><div class="lbl"><b>${label}</b>${sub ? `<span>${sub}</span>` : ''}</div>
  <div class="seg" role="group" aria-label="${esc(label)}" data-seg="${id}">${options.map(([v, l]) => `<button type="button" data-v="${v}" aria-pressed="${String(v) === String(value)}">${l}</button>`).join('')}</div></div>`;

// 0.3.7: one group in view at a time. The heading and the tabs stand still, only
// what is under them changes (it scrolls by itself if it has to). A phone shows no tabs: there every section folds (common/mobile.js).
// The table's settings window has the same names (table.js renderSettings).
const GROUPS = [['stops', 'Stops'], ['playing', 'Playing'], ['display', 'Display &amp; sound'], ['updates', 'Updates'], ['data', 'Data &amp; support']];
const TAB_KEY = 'app.settingsTab';

/** QA #37: the donation-link fields are for the app's owner only: shown with #/settings?owner=1 (remembered). */
function ownerMode(params) {
  try {
    if (params && params.owner === '1') localStorage.setItem('stackwise.owner', 'true');
    if (params && params.owner === '0') localStorage.removeItem('stackwise.owner');
    return localStorage.getItem('stackwise.owner') === 'true';
  } catch { return false; }
}

export function render(view, params = {}) {
  const key = document.documentElement.matches('.android, .lite, .phone') ? '' : ' (S)';   // (a phone has no S key)
  const owner = ownerMode(params);
  const play = loadPlaySettings();
  const app = loadAppSettings();
  // 0.3.3 (formats audit #8): "Always target X" is a remembered answer too; "Always let X resolve" is for one game only (A-72)
  const remembered = Object.keys(play.remembered || {}).length + Object.keys(play.rememberedOrders || {}).length
    + Object.keys(play.rememberedTargets || {}).length;

  view.innerHTML = `
    <div class="page-head"><div><div class="eyebrow">Settings</div><h1>Make it yours</h1><p>Changes are saved and apply at once.</p></div>
      <div class="actions"><button type="button" class="btn" data-tour-replay title="A one-minute tour of the app's screens">${icon('info', 'sm')} Take the tour</button></div></div><!-- R19 tutorial: common/tour.js -->
    <div class="settings">
      <div class="tabs set-tabs" role="tablist" aria-label="Settings">
        ${GROUPS.map(([id, name]) => `<button type="button" role="tab" id="tab-${id}" data-tab="${id}" aria-controls="set-${id}">${name}</button>`).join('')}
      </div>
      <div class="set-body">
        <div class="set-group" role="tabpanel" id="set-stops" data-group="stops" aria-labelledby="tab-stops">
        <section class="panel" data-m-fold id="s-stops" aria-labelledby="h-stops">
          <h2 id="h-stops">Stops</h2>
          <p class="dim small">A stop is a moment where the game waits for you. Fewer stops = faster games; smart stops still catch the moments that matter.</p>
          <div class="stops-in"><div class="stops-rows">
          ${sw('stopsEnabled', 'Smart stops', 'Skip moments where you have nothing useful to do; stop when something needs your attention. Off: you are asked at every chance to act, and End turn, Resolve all, Hold, your ticked steps and Opponent pace do nothing.', play.stops.enabled)}
          ${sw('stopWhenTargeted', 'Stop when something targets me or my stuff', '', play.stops.stopWhenTargeted)}
          ${sw('stopWhenAttacked', 'Stop when I am attacked', 'So you can block or respond.', play.stops.stopWhenAttacked)}
          ${sw('stopOnMassEffects', 'Stop on board wipes and mass effects', 'Only when you hold something you could answer with. To see every action, turn on "Show each action in the middle of the table" in the table\'s Settings' + key + '.', play.stops.stopOnMassEffects)}
          ${sw('stopBeforeMyTurn', 'Stop at the end of the turn before mine', 'Your last chance to cast instants before your turn.', play.stops.stopBeforeMyTurn)}
          ${sw('stopOnEveryOpponentSpell', 'Stop on every opponent spell', 'Slower, but you see everything as it is cast.', play.stops.stopOnEveryOpponentSpell)}
          ${sw('stopToPlay', 'Stop once in my turn while I can still play a card', 'For a turn without a stop in your main phases. Not after you press End turn.', play.stops.stopToPlay !== false)}
          ${sw('endTurnInterrupts', '"End turn" still stops for threats', 'When you skip to the end of the turn, a targeted spell or an attack still stops you.', play.stops.endTurnInterrupts)}
          </div><div class="stops-steps">
          <button type="button" class="btn sm m-adv-btn ph-only" aria-expanded="false" aria-controls="stepGrid">Advanced: steps where the game stops</button><!-- R29 screens: folded on a phone -->
          <div class="set-row m-adv" style="align-items:flex-start"><div class="lbl"><b>Steps where the game stops for you</b><span>When you have something to play then. On your turn and on opponents' turns.</span></div></div>
          <div class="grid c2 m-adv" id="stepGrid" style="gap:14px;margin-bottom:6px">
            <div><div class="small dim" style="margin-bottom:6px">My turn</div><div class="step-grid">${STEPS.map(([k, l]) => `<label><input type="checkbox" data-step="${k}" data-which="myStops" ${play.stops.myStops.includes(k) ? 'checked' : ''}>${l}</label>`).join('')}</div></div>
            <div><div class="small dim" style="margin-bottom:6px">Opponents' turns</div><div class="step-grid">${STEPS.map(([k, l]) => `<label><input type="checkbox" data-step="${k}" data-which="theirStops" ${play.stops.theirStops.includes(k) ? 'checked' : ''}>${l}</label>`).join('')}</div></div>
          </div></div></div>
        </section>
        </div>
        <div class="set-group" role="tabpanel" id="set-playing" data-group="playing" aria-labelledby="tab-playing">
        <section class="panel" data-m-fold id="s-auto" aria-labelledby="h-auto">
          <h2 id="h-auto">At the table</h2>
          <div class="set-row"><div class="lbl"><b>Opponent pace</b><span>How long each opponent action (attack, target, spell resolving) stays on screen. Smart: quick when it doesn't concern you, slower for big plays and attacks on you. Slow: more time for everything.</span></div>
            <div class="seg" role="group" aria-label="Opponent pace" id="oppPace">${[['smart', 'Smart'], ['relaxed', 'Slow'], ['normal', 'Normal'], ['fast', 'Fast']].map(([v, l]) => `<button type="button" data-v="${v}" aria-pressed="${(play.stops.oppPace || 'normal') === v}">${l}</button>`).join('')}</div></div><!-- R19 screens: the same segmented control as every other choice on this page (was the page's only drop-down) -->
          ${sw('autoPay', 'Pay mana automatically', 'Pay costs for you, keeping lands open for the instants in your hand. Pick Smart, Forge\'s plan or Let me pick in the table settings.', play.autoPay)}
          ${sw('commanderHome', 'Always send my commander home', 'When your commander would die or be exiled, move it to the command zone without asking.', play.commanderHome)}
        </section>
        <section class="panel" data-m-fold id="s-answers" aria-labelledby="h-answers">
          <h2 id="h-answers">Tips and remembered answers</h2>
          ${sw('beginnerTips', 'Show beginner tips', 'A few calm one-line hints in your first game (how to play a card, pay, target, attack, block), each shown once. Turn on again to see them in your next game.', beginnerTipsOn())}
          <div class="set-row"><div class="lbl"><b>Forget remembered answers</b><span>The table can remember answers like "always yes" for a trigger. <span id="remCount">${remembered} remembered.</span></span></div>
            <button class="btn danger" id="forget" ${remembered ? '' : 'disabled'}>${icon('trash', 'sm')} Forget all</button></div>
        </section>
        </div>
        <div class="set-group" role="tabpanel" id="set-display" data-group="display" aria-labelledby="tab-display">
        <section class="panel" data-m-fold id="s-display" aria-labelledby="h-display">
          <h2 id="h-display">Display</h2>
          ${seg('animSpeed', 'Animation speed', 'How fast cards move and panels slide.', [[0.5, '0.5×'], [1, '1×'], [2, '2×'], [0, 'Instant']], app.animSpeed)}
          ${seg('cmdEntrance', 'Commander entrance', "When anyone's commander is cast, its card is shown large for a moment, wrapped in a swirl of its colors.", [['full', 'Full'], ['short', 'Short'], ['off', 'Off']], app.cmdEntrance || 'full')}<!-- R19 commander -->
          ${seg('cardSize', 'Card size', 'Hand, previews and sample hands.', [['sm', 'Small'], ['md', 'Medium'], ['lg', 'Large']], app.cardSize)}
          ${seg('textSize', 'Text size', 'Bigger words everywhere: menus, the game log, dialogs and the labels at the table.', [['100', '100%'], ['115', '115%'], ['130', '130%']], String(app.textSize || '100'))}
        </section>
        <section class="panel" data-m-fold id="s-access" aria-labelledby="h-access">
          <h2 id="h-access">Accessibility</h2>
          ${seg('reducedMotion', 'Reduced motion', `Replaces movement with short fades. "System" follows your ${document.documentElement.matches('.android, .lite') ? 'phone' : document.documentElement.classList.contains('mac') ? 'Mac' : 'Windows'} setting.`, [['system', 'System'], ['on', 'On'], ['off', 'Off']], app.reducedMotion)}
          ${sw('highContrast', 'High contrast', 'Solid dark panels, brighter text and clear outlines, in the menus and at the table.', !!app.highContrast)}
          ${sw('palette', 'Color-blind-safe palette', 'Blue/orange status and combat colors that stay distinct with red-green color blindness. Shapes and labels always back up color.', app.palette === 'cb')}
        </section>
        <section class="panel" data-m-fold id="s-sound" aria-labelledby="h-sound">
          <h2 id="h-sound">Sound</h2>
          <p class="dim small">Music and effects for the game table and the menus.${document.documentElement.classList.contains('touch') ? '' : ' Shift+M mutes everything at any time.'}</p><!-- R23 shell2: no keyboard hint on a touch screen -->
          <div id="soundControls"></div>
        </section>
        </div>
        <div class="set-group" role="tabpanel" id="set-updates" data-group="updates" aria-labelledby="tab-updates">
        <section class="panel" data-m-fold id="s-cards" aria-labelledby="h-cards">
          <h2 id="h-cards">Card updates</h2>
          <!-- R17 finish: intro and the Install row said the same thing twice -->
          <p class="dim small">New cards are scripted by the Forge project, often weeks before a set releases. Only new or changed scripts are downloaded; each is checked against this version of the rules engine, and a backup lets you undo it.</p>
          <div class="set-row"><div class="lbl"><b>Your card scripts</b><span id="cuInstalled">Loading…</span></div>
            <button class="btn" id="cuCheck">${icon('search', 'sm')} Check for updates</button></div>
          <div id="cuCheckOut" aria-live="polite"></div>
          <div class="set-row"><div class="lbl"><b>Install updates</b><span>Cards this version can't use yet are left out and listed.</span></div>
            <button class="btn primary" id="cuInstall">${icon('import', 'sm')} Install updates</button></div>
          <div id="cuProgress" hidden style="padding:6px 0 14px"><div class="progress" role="progressbar" aria-label="Card update progress"><div class="fill"></div></div>
            <div class="small dim" id="cuPhase" style="margin-top:6px"></div></div>
          <div id="cuResult" aria-live="polite"></div>
          <div class="set-row"><div class="lbl"><b>Undo last update</b><span>Puts back the card files from before the last update (from its backup).</span></div>
            <button class="btn danger" id="cuUndo" disabled>Undo last update</button></div>
          ${sw('autoCards', 'Install new cards automatically', 'Proliferate looks for new cards once a day. Off: it asks first. On: it installs them in the background and tells you to restart.', false)}
        </section>
        <section class="panel" data-m-fold id="s-updates" aria-labelledby="h-updates">
          <h2 id="h-updates">App updates</h2>
          <p class="dim small">New versions of Proliferate (new rules, fixes, features). Your decks, results and settings are kept when you update.</p>
          <div id="appUpdates"><p class="dim small">Loading…</p></div>
        </section>
        </div>
        <div class="set-group" role="tabpanel" id="set-data" data-group="data" aria-labelledby="tab-data">
        <section class="panel" data-m-fold id="s-data" aria-labelledby="h-data">
          <h2 id="h-data">Data</h2>
          <div class="set-row"><div class="lbl"><b>Report a bug</b><span>Gathers your version and platform for a report you paste into Discord or GitHub. For a problem in a game, use Report a bug in the table's settings${key}: it adds the board.</span></div>
            <button class="btn" id="bugReport">${icon('external', 'sm')} Report a bug</button></div>
          <div class="set-row"><div class="lbl"><b>Reset all settings</b><span>Back to the defaults (your decks are not touched).</span></div>
            <button class="btn" id="resetAll">Reset</button></div>
          <div id="joinLinks" hidden></div>
        </section>
        <section class="panel" data-m-fold id="s-insights" aria-labelledby="h-insights">
          <h2 id="h-insights">Online deck insights</h2><!-- R17 screens: the switch no longer repeats the heading -->
          ${sw('onlineInsights', 'Look up prices, combos and brackets online', "Deck Lab looks up today's card prices (Scryfall, including a background download of its card data at most once a day), combos and a second-opinion bracket (Commander Spellbook). Only card names are sent; off means no lookups at all.", insightsOn())}
        </section>
        ${document.documentElement.matches('.online-off, .lite') ? '' : `<section class="panel" data-m-fold id="s-online" aria-labelledby="h-online">
          <h2 id="h-online">Play with friends</h2>
          ${sw('openGames', 'Tell me when a game opens', 'Open games that fit your deck: a small, silent card in the menus, and a silent message on your screen while another window is in front. Never while you play.', app.openGames === true)}
        </section>`}
        <section class="panel" data-m-fold id="s-support" aria-labelledby="h-support">
          <h2 id="h-support">Support</h2>
          ${owner ? `<p class="dim small"><span class="chip">Owner only</span> Where the Support buttons go. Until a real page is set, players don't see the donation buttons at all.
            (Hide these fields again with <code>#/settings?owner=0</code>.)</p>
          <div class="set-row"><div class="lbl"><b>Ko-fi page ("Buy me a coffee")</b><span id="kofiState"></span></div>
            <input type="url" id="donateUrl" value="${esc(app.donateUrl)}" style="width:340px" spellcheck="false" aria-label="Ko-fi page URL"></div>
          <div class="set-row"><div class="lbl"><b>GitHub Sponsors page</b><span id="sponsorState"></span></div>
            <input type="url" id="sponsorsUrl" value="${esc(app.sponsorsUrl)}" style="width:340px" spellcheck="false" aria-label="GitHub Sponsors URL"></div>` : ''}
          ${sw('showSupportBanner', 'The small line about supporting Proliferate', 'A few times ever, after a win or a finished deck test, never during a game. Any button on it ends it. Switching this on again brings it back.', app.showSupportBanner)}
        </section>
        </div>
        ${document.documentElement.classList.contains('lite') ? `<a class="btn lg" href="#/about" style="justify-content:center">${icon('info', 'sm')} About Proliferate</a>` : ''}
      </div>
    </div>`;
  const $ = s => view.querySelector(s);
  const savePlay = () => savePlaySettings(play);
  const saveApp = () => { saveAppSettings(app); applyAppSettings(app); };

  // stops + automation
  const stopKeys = ['stopWhenTargeted', 'stopWhenAttacked', 'stopOnMassEffects', 'stopBeforeMyTurn', 'stopOnEveryOpponentSpell', 'endTurnInterrupts', 'stopToPlay'];
  for (const k of stopKeys) $('#' + k).onchange = e => { play.stops[k] = e.target.checked; savePlay(); };
  $('#stopsEnabled').onchange = e => { play.stops.enabled = e.target.checked; savePlay(); };
  $('#autoPay').onchange = e => { play.autoPay = e.target.checked; savePlay(); };
  $('#commanderHome').onchange = e => { play.commanderHome = e.target.checked; savePlay(); };
  $('#beginnerTips').onchange = e => setBeginnerTips(e.target.checked);   // R15 newcomer
  view.querySelectorAll('[data-step]').forEach(cb => cb.onchange = () => {
    const list = new Set(play.stops[cb.dataset.which]);
    cb.checked ? list.add(cb.dataset.step) : list.delete(cb.dataset.step);
    play.stops[cb.dataset.which] = STEPS.map(s => s[0]).filter(s => list.has(s));
    savePlay();
  });
  $('#oppPace').onclick = e => {   // R8: same setting as the table's "Opponent pace"; R19 screens: a segmented control
    const b = e.target.closest('button[data-v]');
    if (!b) return;
    play.stops.oppPace = b.dataset.v;
    $('#oppPace').querySelectorAll('button').forEach(x => x.setAttribute('aria-pressed', String(x === b)));
    savePlay();
  };

  // display + accessibility + sound
  view.querySelectorAll('[data-seg]').forEach(g => g.addEventListener('click', e => {
    const b = e.target.closest('button[data-v]');
    if (!b) return;
    const key = g.dataset.seg;
    app[key] = key === 'animSpeed' ? Number(b.dataset.v) : b.dataset.v;
    // 0.3.3 (formats audit #6): the table's cards move at the table's own speed ("play.speed"): Settings sets it too
    if (key === 'animSpeed') { try { localStorage.setItem('play.speed', String(app.animSpeed)); } catch { /* blocked */ } }
    g.querySelectorAll('button').forEach(x => x.setAttribute('aria-pressed', String(x === b)));
    saveApp();
  }));
  $('#palette').onchange = e => { app.palette = e.target.checked ? 'cb' : 'default'; saveApp(); };
  $('#highContrast').onchange = e => { app.highContrast = e.target.checked; saveApp(); };   // R10 value pack (common/a11y.css)

  // support links
  const linkState = () => {
    if (!owner) return;
    $('#kofiState').innerHTML = linkIsSet(app.donateUrl, KOFI_PLACEHOLDER) ? `<span style="color:var(--good)">${icon('check', 'sm')} Set</span>` : 'Not set yet — enter your full page, e.g. https://ko-fi.com/yourname';
    $('#sponsorState').innerHTML = linkIsSet(app.sponsorsUrl, SPONSORS_PLACEHOLDER) ? `<span style="color:var(--good)">${icon('check', 'sm')} Set</span>` : 'Not set yet — e.g. https://github.com/sponsors/yourname';
  };
  for (const id of owner ? ['donateUrl', 'sponsorsUrl'] : []) {
    $('#' + id).addEventListener('change', e => {
      const v = e.target.value.trim();
      if (v && !/^https:\/\//i.test(v)) { toast('Use a full https:// address.', 'bad'); e.target.value = app[id]; return; }
      app[id] = v || APP_DEFAULTS[id];
      e.target.value = app[id];
      saveApp(); linkState();
    });
  }
  linkState();
  $('#onlineInsights').onchange = e => { setInsights(e.target.checked); app.onlineInsights = e.target.checked; };   // R13 (saves app.settings itself)
  if ($('#openGames')) $('#openGames').onchange = e => { app.openGames = e.target.checked; if (app.openGames) delete app.tableCards; else app.tableCards = false; switchTell(app.openGames); };
  $('#showSupportBanner').onchange = e => { app.showSupportBanner = e.target.checked; if (e.target.checked) { resetBanner(); reenableNudge(); } saveApp(); };

  // data
  $('#forget').onclick = async () => {
    if (!await confirmDialog('Forget remembered answers?', `The table will ask again for the ${remembered} answer${remembered === 1 ? '' : 's'} it remembered.`, 'Forget all', 'danger')) return;
    play.remembered = {}; play.rememberedOrders = {}; play.rememberedTargets = {};
    savePlay();
    $('#remCount').textContent = '0 remembered.'; $('#forget').disabled = true;
    toast('Remembered answers cleared.', 'good');
  };
  $('#bugReport').onclick = () => import('../common/bugreport.js').then(m => m.reportBug(null)).catch(() => toast('Could not build the report.', 'bad'));   // 0.3.3
  $('#resetAll').onclick = async () => {
    if (!await confirmDialog('Reset all settings?', 'Stops, display, accessibility and sound go back to their defaults.', 'Reset', 'danger')) return;
    // R15 screens-settings: remembered answers have their own "Forget all" (with a count and its own question); Reset
    // used to wipe them too without saying so. They are kept.
    const kept = loadPlaySettings();
    // 0.3.3 (formats audit #8): remembered targets are remembered answers too: kept as well
    const fresh = { ...structuredClone(PLAY_DEFAULTS), remembered: kept.remembered || {}, rememberedOrders: kept.rememberedOrders || {}, rememberedTargets: kept.rememberedTargets || {} };
    savePlaySettings(fresh);
    try { localStorage.removeItem('play.speed'); } catch { /* blocked */ }   // 0.3.3 (formats audit #6): the table's own speed too
    saveAppSettings({ ...APP_DEFAULTS });
    resetAudio();
    applyAppSettings();
    toast('Settings reset.', 'good');
    render(view, { owner: params.owner });   // (the tab stays; a link to a section is done)
  };
  joinLinks($('#joinLinks'));
  cardUpdates(view);
  mountAutoCards($('#autoCards'));
  mountAppUpdates($('#appUpdates'));
  if (audioCleanup) audioCleanup();
  audioCleanup = mountAudioControls($('#soundControls'), { btnClass: 'btn' });

  // R29 screens: the step check boxes sit under "Advanced" on a phone
  const adv = view.querySelector('.m-adv-btn');
  if (adv) adv.onclick = () => { const s = view.querySelector('#s-stops'); const open = !s.classList.contains('m-adv-open'); s.classList.toggle('m-adv-open', open); adv.setAttribute('aria-expanded', String(open)); };

  // the tabs; a group that has nothing on this device (the phone app: card and app updates) has none
  const body = $('.set-body'), groups = [...view.querySelectorAll('.set-group')];
  for (const g of groups) $('#tab-' + g.dataset.group).hidden = [...g.children].every(x => getComputedStyle(x).display === 'none');
  // #/settings?show=cards (or updates, sound, ...): that section's tab, and on a phone the section open
  const sec = /^[a-z]+$/.test(params.show || '') ? $('#s-' + params.show) : null;
  bindTabs($('.set-tabs'), { key: TAB_KEY, start: sec && sec.closest('.set-group').dataset.group, show: name => {
    for (const g of groups) g.classList.toggle('on', g.dataset.group === name);
    body.scrollTop = 0;
  } });
  $('.set-tabs').addEventListener('click', () => { if (/\?/.test(location.hash)) history.replaceState(history.state, '', '#/settings'); });   // Back leads to the tab last open, not to the one of the link
  if (sec) {
    const head = sec.querySelector('.m-fold-h');
    sec.classList.add('m-open');
    if (head) head.setAttribute('aria-expanded', 'true');
    // 0.3.3: from the message about a failed card update: to the reason once the server has answered (else to the section), clear of a phone's bottom bar
    let looks = 0;
    const go = () => {
      const why = params.show === 'cards' && sec.querySelector('#cuResult .notice');
      if (params.show === 'cards' && sec.isConnected && !why && looks++ < 20) { setTimeout(go, 100); return; }
      if (sec.isConnected && sec.offsetParent) (why || sec).scrollIntoView({ block: why ? 'center' : 'start' });   // (another tab picked meanwhile: nothing)
    };
    setTimeout(go, 150);
  }
}

/** 0.3.6: a friend's link opens this app (JoinLink.java). Only where there is something to switch: Windows, not from the Store, online play on. */
async function joinLinks(box) {
  let s;
  try { s = await get('/api/online/link'); } catch { return; }   // no online play in this build
  const paint = () => {
    box.hidden = !s.ok || !s.state;
    const also = s.state === 'copy' ? 'Now they open another copy of Proliferate on this PC. Switch this on to use this copy.'
      : s.state === 'other' ? 'Another program on this PC uses these links, so they stay with it.' : 'You still press Join yourself. Switch this off before you delete Proliferate.';
    box.innerHTML = sw('joinLinksOn', "Friends' links open Proliferate", `"Open in Proliferate" on a friend's page brings you here with the room code filled in. ${also}`, s.state === 'here');
    const c = box.querySelector('#joinLinksOn');
    c.disabled = s.state === 'other';
    c.onchange = async () => {
      const on = c.checked;
      c.disabled = true;
      try {
        const r = await post('/api/online/link', { on });
        if (r.ok === false) throw new Error(r.error);
        s = r;
        if ((s.state === 'here') !== on) throw new Error('Windows did not take the change.');
      } catch (e) { toast(`Could not change it: ${e.message}`, 'bad'); }
      paint();
    };
  };
  paint();
}

// ------------------------------------------------------------------ card updates (GET/POST /api/cards/..., see docs/APP-API.md)
const plural = (n, word) => `${n} ${word}${n === 1 ? '' : 's'}`;
const day = iso => { try { return new Date(iso).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' }); } catch { return iso || ''; } };
const shortSha = sha => sha ? String(sha).slice(0, 10) : '';

function cardUpdates(view) {
  const $ = s => view.querySelector(s);
  let timer = null, lastJob = null, lastStatus = null;
  let autoCards = null;   // R15 shell-polish: the daily check behind the reminder on other screens (/api/update/status)
  const busy = on => { $('#cuCheck').disabled = on; $('#cuInstall').disabled = on; };
  // R15 shell-polish (U2): the reminder outside Settings and this panel come from two checks (the daily one counts only
  // scripts this engine can use; "Check now" counts every changed script), so "1 fix" there and "131 changed" here
  // looked contradictory. Say what each number is when they differ.
  const autoLine = cards => {
    const a = autoCards;
    if (!a || !a.upstreamCommit || a.installing || a.pendingRestart) return '';
    const n = (a.newCards || 0) + (a.changedCards || 0);
    if (n === cards.new + cards.changed) return '';
    const what = [a.newCards ? plural(a.newCards, 'new card') : '', a.changedCards ? `${a.changedCards} fix${a.changedCards === 1 ? '' : 'es'}` : ''].filter(Boolean).join(', ') || 'nothing';
    // R17 finish: shorter, same facts (which check, when, what it counts, what an install leaves out)
    return `<div class="small dim" style="margin-top:4px">The reminder on other screens says ${esc(what)} (daily check${a.checkedAt ? `, ${esc(day(a.checkedAt))}` : ''}): it counts only the scripts this engine can use. The numbers above count every new or changed script; an install leaves out the ones that need a newer engine.</div>`;
  };

  const checkHtml = c => {
    if (!c) return '';
    if (c.upToDate) return `<div class="notice good" style="margin:4px 0 10px">${icon('check')}<div><b>Your cards are up to date</b> with Forge (${esc(shortSha(c.upstreamCommit))}, ${esc(day(c.upstreamDate))}).</div></div>`;
    const cards = c.counts.cards, eds = c.counts.editions, tok = c.counts.tokens;
    const kept = (c.keptManual || []).length;
    // QA3 N23: the "changed" cards are often exactly the scripts the last update left out because they need a newer
    // engine; installing again would only leave them out again. Say so instead of offering a pointless install.
    const lu = lastStatus && ((lastStatus.staged && lastStatus.staged.lastUpdate) || lastStatus.lastUpdate);
    const newerNames = new Set(((lu && lu.failed) || []).filter(f => f.newerEngine).map(f => f.name));
    // fb-0215: the server knows which files wait for a newer version, new cards too (usable: how many do not)
    if (c.usable === 0) return `<div class="notice info" style="margin:4px 0 10px">${icon('info')}<div><b>Nothing new to install.</b>
        ${cardsWaitText(c.new + c.changed)}
        <span class="dim">· Forge ${esc(shortSha(c.upstreamCommit))} (${esc(day(c.upstreamDate))}), checked ${esc(day(c.checkedAt))}</span></div></div>`;
    const sample = c.sampleChanged || [];
    if (!cards.new && cards.changed && newerNames.size && cards.changed <= newerNames.size && sample.every(n => newerNames.has(n))
        && !eds.new && !tok.new) {
      return `<div class="notice info" style="margin:4px 0 10px">${icon('info')}<div><b>Nothing new to install.</b>
        ${cardsWaitText(cards.changed)}
        <span class="dim">· Forge ${esc(shortSha(c.upstreamCommit))} (${esc(day(c.upstreamDate))}), checked ${esc(day(c.checkedAt))}</span>${autoLine(cards)}</div></div>`;
    }
    return `<div class="notice info" style="margin:4px 0 10px">${icon('info')}<div><b>${plural(cards.new, 'new card')}, ${plural(cards.changed, 'changed card')}</b>
      <span class="dim">· ${plural(eds.new + eds.changed, 'set file')}${tok.new + tok.changed ? ' · ' + plural(tok.new + tok.changed, 'token') : ''} · Forge ${esc(shortSha(c.upstreamCommit))} (${esc(day(c.upstreamDate))}), checked ${esc(day(c.checkedAt))}</span>
      ${(c.sampleNew || []).length ? `<div class="small" style="margin-top:6px">New: ${c.sampleNew.map(esc).join(', ')}${cards.new > c.sampleNew.length ? (document.documentElement.classList.contains('phone') ? ` and ${cards.new - c.sampleNew.length} more` : '…') : ''}</div>` : ''}
      ${(c.newEditions || []).length ? `<div class="small dim">New sets: ${c.newEditions.map(esc).join(', ')}</div>` : ''}
      ${kept ? `<div class="small dim" style="margin-top:4px">${plural(kept, 'card')} you changed by hand ${kept === 1 ? 'stays as it is' : 'stay as they are'}.</div>` : ''}${autoLine(cards)}</div></div>`;
  };

  /** A failed update that changed nothing: said, or "Undo last update" looks like the way to clean up and takes back the last good one. */
  const untouched = (job, st) => job.kind === 'update' && !st.pendingRestart
    && !Object.values((job.result && job.result.installed) || {}).some(n => n > 0);
  const resultHtml = r => {
    if (!r) return '';
    const inst = r.installed || { cards: 0, tokens: 0, editions: 0 };
    const failed = r.failed || [];
    const newer = failed.filter(f => f.newerEngine), broken = failed.filter(f => !f.newerEngine);
    const list = arr => arr.map(f => `<li><b>${esc(f.name)}</b> <span class="dim">— ${esc(f.error)}</span></li>`).join('');
    // fb-0215: nothing went in, and all of it only waits for a newer version: no failure (it said "failed" and "Installed 0 cards")
    if (newer.length && !broken.length && !(inst.cards + inst.tokens + inst.editions)) return `<div class="notice info" style="margin:4px 0 10px">${icon('info')}<div>
      <b>Nothing new to install.</b> ${cardsWaitText(newer.length)}
      <details style="margin-top:6px"><summary>Which ones</summary><ul class="small" style="margin:6px 0 0 18px">${list(newer)}</ul></details></div></div>`;
    return `<div class="notice ${broken.length ? 'warn' : 'good'}" style="margin:4px 0 10px">${icon(broken.length ? 'warn' : 'check')}<div>
      <b>Installed ${plural(inst.cards, 'card')}${inst.editions ? ', ' + plural(inst.editions, 'set file') : ''}${inst.tokens ? ', ' + plural(inst.tokens, 'token') : ''}.</b>
      ${newer.length ? `<details style="margin-top:6px"><summary>${broken.length ? `${newer.length} ${newer.length === 1 ? 'newer card waits' : 'newer cards wait'} for the next update` : cardsWaitText(newer.length)}</summary><ul class="small" style="margin:6px 0 0 18px">${list(newer)}</ul></details>` : ''}
      ${broken.length ? `<details style="margin-top:6px"><summary>${plural(broken.length, 'script')} could not be used</summary><ul class="small" style="margin:6px 0 0 18px">${list(broken)}</ul></details>` : ''}
      ${failed.length ? '<div class="small dim" style="margin-top:4px">A changed card that was left out keeps its current version.</div>' : ''}</div></div>`;
  };

  const render = st => {
    lastStatus = st;
    const parts = [];
    if (st.installedCommit) parts.push(`Updated to Forge ${esc(shortSha(st.installedCommit))} (${esc(day(st.installedCommitDate))}) on ${esc(day(st.installedAt))}.`);
    else if (!st.staged) parts.push(`The cards that came with this engine${st.enginePackedAt ? ` (packed ${esc(day(st.enginePackedAt))})` : ''}; no update installed yet.`);
    const lu = (st.staged && st.staged.lastUpdate) || st.lastUpdate;
    if (st.staged) parts.push(`Update to Forge ${esc(shortSha(st.staged.upstreamCommit))} installed ${esc(day(st.staged.stagedAt))}${st.inUseAsLooseFiles ? ' (in use)' : ' (waiting for a restart)'}.`);
    if (lu && lu.installed) parts.push(`Last update: ${plural(lu.installed.cards, 'card')}${(lu.newCards || []).length ? ` (${lu.newCards.length} new: ${lu.newCards.slice(0, 6).map(esc).join(', ')}${lu.newCards.length > 6 ? (document.documentElement.classList.contains('phone') ? ` and ${lu.newCards.length - 6} more` : '…') : ''})` : ''}${(lu.failed || []).length ? `, ${lu.failed.length} left out` : ''}.`);
    // R15 final-shell: a fresh install has no check result yet (the package no longer ships the build PC's one)
    if (!st.lastCheck && !(st.job && st.job.running)) parts.push('Not checked for new cards yet.');
    $('#cuInstalled').innerHTML = parts.join(' ');
    $('#cuUndo').disabled = !st.canUndo || !!(st.job && st.job.running);
    $('#cuUndo').textContent = 'Undo last update';   // 2026-12-18 QA m1: said "Cancel" while a restart was pending
    const job = st.job;
    const running = !!(job && job.running);
    busy(running);
    // 2026-12-18 QA m1: an installed update waiting for a restart: nothing to install until then, and the old check
    // result ("15 new, 152 changed") is no longer what is on offer
    if (st.pendingRestart) {
      $('#cuInstall').disabled = true;
      if (!running) $('#cuCheckOut').innerHTML = '';
    }
    $('#cuProgress').hidden = !running;
    if (running) {
      const pct = job.total > 0 ? Math.round(100 * job.done / job.total) : 8;
      $('#cuProgress .fill').style.width = pct + '%';
      $('#cuPhase').textContent = job.phase + (job.total > 0 ? ` (${job.done} of ${job.total})` : '…');
    }
    if (!running && !st.pendingRestart && !$('#cuCheckOut').innerHTML && st.lastCheck) $('#cuCheckOut').innerHTML = checkHtml(st.lastCheck);
    if (job && !running && (lastJob ? lastJob.running : failedCardsKey(job))) {   // a job just finished, or an update failed before this page was opened
      if (job.error || failedCardsKey(job)) $('#cuResult').innerHTML = `<div class="notice bad" style="margin:4px 0 10px">${icon('warn')}<div><b>The card ${esc(job.kind)} failed.</b> ${esc(cardFailText(job.error))}${untouched(job, st) ? `<div class="small dim" style="margin-top:4px">Your cards are as they were${st.canUndo ? '. Undo would take back the update before this one.' : ', so there is nothing to undo.'}</div>` : ''}</div></div>`
        + (job.result && (job.result.failed || []).length ? resultHtml(job.result) : '');   // every card refused: which ones, and why
      else if (job.kind === 'check') $('#cuCheckOut').innerHTML = checkHtml(job.result);
      else { $('#cuCheckOut').innerHTML = ''; $('#cuResult').innerHTML = resultHtml(job.result); }
    }
    if (!running && job && !lastJob && job.kind === 'update' && job.result && !job.error) $('#cuResult').innerHTML = resultHtml(job.result);
    let note = $('#cuRestartNote');
    const noteHtml = st.inUseAsLooseFiles
      ? `${icon('info')}<div><b>The new cards are in use.</b> <span class="dim">Another Forge window kept the packed card file open, so the update finishes by itself at a later start.</span></div>`
      : `${icon('hourglass')}<div><b>Installed: restart Proliferate to finish.</b> <span class="dim">The new cards are applied as it starts.</span>
         <div style="margin-top:8px"><button class="btn primary" id="cuRestartNow">Restart now</button></div></div>`;
    if (st.pendingRestart && !note) {
      $('#cuResult').insertAdjacentHTML('beforeend', `<div class="notice ${st.inUseAsLooseFiles ? 'info' : 'warn'}" id="cuRestartNote" style="margin:4px 0 10px">${noteHtml}</div>`);
      if ($('#cuRestartNow')) $('#cuRestartNow').onclick = () => restartApp();
    } else if (!st.pendingRestart && note) note.remove();
    lastJob = job || null;
    return running;
  };

  let missed = 0;   // looks in a row without an answer
  const poll = async () => {
    clearTimeout(timer);
    if (!view.isConnected) return;
    let st, lost = '';
    try { st = await get('/api/cards/status'); if (st.ok === false) lost = st.error; } catch (e) { lost = e.message; }
    if (!view.isConnected) return;
    clearTimeout(timer);   // (a second poll meanwhile: never two loops)
    // 0.3.3 (hunt): one missed answer left the bar at "Downloading" for good: look again, less often each time
    if (lost) { $('#cuInstalled').textContent = lost; timer = setTimeout(poll, askAgainIn(missed++)); return; }
    missed = 0;
    if (render(st)) timer = setTimeout(poll, 700);
  };

  const startJob = async (path, label) => {
    $('#cuResult').innerHTML = '';
    try {
      const r = await post(path, {});
      if (r.ok === false) { toast(r.error, 'bad'); return; }
      lastJob = { running: true };
      busy(true);
      toast(label);
      poll();
    } catch (e) { toast(e.message, 'bad'); }
  };

  $('#cuCheck').onclick = () => startJob('/api/cards/check', 'Checking Forge for new and changed cards…');
  $('#cuInstall').onclick = async () => {
    if (!await confirmDialog('Install card updates?', 'This downloads the new and changed card scripts, checks them against this engine and installs the good ones. Your current card files are backed up first, and you can undo it here. A game in progress is not affected; restart the app afterwards to use the new cards.', 'Install updates')) return;
    startJob('/api/cards/update', 'Installing card updates…');
  };
  $('#cuUndo').onclick = async () => {
    if (!await confirmDialog('Undo the last card update?', 'The card files from before the last update come back (from its backup). Restart the app afterwards if asked.', 'Undo', 'danger')) return;
    try {
      const r = await post('/api/cards/rollback', {});
      if (r.ok === false) { toast(r.error, 'bad'); return; }
      $('#cuResult').innerHTML = `<div class="notice good" style="margin:4px 0 10px">${icon('check')}<div>${esc(r.message)}</div></div>`;
      $('#cuCheckOut').innerHTML = '';
      poll();
    } catch (e) { toast(e.message, 'bad'); }
  };
  // R15 shell-polish: read the daily check first (for autoLine), then the panel as before
  get('/api/update/status').then(s => { autoCards = s && s.cards || null; }, () => {}).finally(poll);
}
