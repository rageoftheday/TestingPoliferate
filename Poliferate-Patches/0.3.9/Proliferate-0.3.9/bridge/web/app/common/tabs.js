// Tabs: one group of a page or window in view at a time. Settings and the table's settings window use it. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
// The page draws the buttons (role="tab", data-tab) in a role="tablist"; this sets aria-selected and the keys (Left / Right, Home / End) and
// remembers the choice under `key` until the app is closed (sessionStorage, so it is in no saved setting).
const kept = {};
export function lastTab(key) { try { return sessionStorage.getItem(key) || kept[key] || ''; } catch { return kept[key] || ''; } }

/** show(name) puts that group in view. Returns pick(name): the same as a click on it, without moving the focus. */
export function bindTabs(list, { key, start, show }) {
  const tabs = [...list.querySelectorAll('[role="tab"]')], seen = () => tabs.filter(t => !t.hidden);
  const pick = name => {
    const to = seen().find(t => t.dataset.tab === name) || seen()[0];
    if (!to) return;
    for (const t of tabs) { t.setAttribute('aria-selected', String(t === to)); t.tabIndex = t === to ? 0 : -1; }
    kept[key] = to.dataset.tab;
    try { sessionStorage.setItem(key, to.dataset.tab); } catch { /* storage blocked: kept is enough */ }
    show(to.dataset.tab);
  };
  for (const t of tabs) t.onclick = () => pick(t.dataset.tab);
  list.onkeydown = e => {
    const l = seen(), i = l.indexOf(e.target.closest('[role="tab"]')), n = { ArrowRight: i + 1, ArrowLeft: i - 1, Home: 0, End: l.length - 1 }[e.key];
    if (i < 0 || n === undefined || e.ctrlKey || e.altKey || e.metaKey) return;
    e.preventDefault(); e.stopPropagation();   // (at the table the arrows scroll a big hand)
    const to = l[(n + l.length) % l.length];
    pick(to.dataset.tab); to.focus();
  };
  pick(start || lastTab(key));
  return pick;
}
