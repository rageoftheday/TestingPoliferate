// Proliferate: Support page. Free forever; optional tips via Ko-fi (primary) or GitHub Sponsors. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
import { loadAppSettings, linkIsSet, KOFI_PLACEHOLDER, SPONSORS_PLACEHOLDER, YOUTUBE_CHANNEL_URL } from '../common/store.js';
import { icon, toast } from '../common/ui.js';
import { LEGAL_HTML } from '../common/legal.js';
import { openDonate } from './home.js';
import * as nudge from '../common/supportnudge.js';

const FRIEND_LINK = 'https://proliferatemtg.com';

export function render(view) {
  const s = loadAppSettings();
  const kofiSet = linkIsSet(s.donateUrl, KOFI_PLACEHOLDER), ghSet = linkIsSet(s.sponsorsUrl, SPONSORS_PLACEHOLDER);
  view.innerHTML = `
    <div class="page-head support-head"><div><div class="eyebrow">Support</div></div></div><!-- R19 screens: the same head (and Back button) as every other screen -->
    <section class="support-hero">
      <div class="cup">${icon('coffee')}</div>
      <h1>Free forever. Powered by coffee.</h1>
      <p>Every feature works without paying, and it stays that way. No account, no ads, nothing locked.
         If Proliferate has brought you some good games and you ever feel like buying me a coffee, it goes right back into the app.
         No pressure at all. Showing it to a friend helps just as much.</p>
      <div class="row support-ways">
        ${kofiSet ? `<button class="btn xl primary" data-kofi><span class="dollar" aria-hidden="true">$</span> Support Proliferate</button>` : ''}
        ${ghSet ? `<button class="btn xl${kofiSet ? '' : ' primary'}" data-gh>${icon('heart')} Sponsor on GitHub</button>` : ''}
        <button class="btn xl" data-friend>${icon('users')} ${document.documentElement.classList.contains('phone') ? 'Share it with a friend' : 'Copy the link for a friend'}</button>
      </div>
      ${kofiSet ? `<p class="small">Ko-fi opens in your browser. You pick the amount there, once or every month.</p>` : ''}
      ${kofiSet || ghSet ? `<label class="small supporter-toggle"><input type="checkbox" data-supporter ${nudge.isSupporter() ? 'checked' : ''}> I already support it: no line about it after a game</label>
      <p class="small supporter-thanks" ${nudge.isSupporter() ? '' : 'hidden'}>♥ Thank you for supporting Proliferate!</p>` : ''}
    </section>

    <div class="grid c2" style="margin-top:22px">
      <div class="panel"><h3>${icon('coffee', 'sm')} Where it goes</h3><p class="dim small">Back into the app: rules fixes, new cards and new features. It buys nothing extra, no features and no priority, and the app doesn't know who gave.</p></div>
      <div class="panel" style="margin-top:0"><h3>${icon('star', 'sm')} Other ways to help</h3><p class="dim small"><a href="https://github.com/cmiles7888/Proliferate/issues" target="_blank" rel="noopener">Report bugs</a>, share decks the AI struggles with, or <a href="${YOUTUBE_CHANNEL_URL}" target="_blank" rel="noopener">subscribe on YouTube</a>. It all helps.</p></div>
    </div>

    <section class="panel" style="margin-top:22px">
      <div class="legal">${LEGAL_HTML}</div>
    </section>`;
  const kofi = view.querySelector('[data-kofi]'), gh = view.querySelector('[data-gh]');
  if (kofi) kofi.onclick = () => { nudge.end(); openDonate(s.donateUrl, KOFI_PLACEHOLDER, 'Ko-fi'); };
  if (gh) gh.onclick = () => { nudge.end(); openDonate(s.sponsorsUrl, SPONSORS_PLACEHOLDER, 'GitHub Sponsors'); };
  view.querySelector('[data-friend]').onclick = async () => {
    const host = window.ProliferateHost, phone = document.documentElement.classList.contains('phone');
    try {
      if (host && typeof host.share === 'function') { host.share('Proliferate', FRIEND_LINK); return; }   // (as common/share.js)
      if (phone && typeof navigator.share === 'function') { await navigator.share({ title: 'Proliferate', url: FRIEND_LINK }); return; }
      await navigator.clipboard.writeText(FRIEND_LINK);
      toast('Link copied. Paste it to your friend. Thank you!', 'good', 5000);
    } catch (err) { if (err?.name !== 'AbortError') toast(`The link is ${FRIEND_LINK}`, '', 9000); }
  };
  const sup = view.querySelector('[data-supporter]');
  if (sup) sup.onchange = () => { nudge.markSupporter(sup.checked); const t = view.querySelector('.supporter-thanks'); if (t) t.hidden = !sup.checked; };
}
