// Proliferate bridge. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.List;

import com.google.gson.JsonObject;

import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * 0.3.6 (a player's Eldritch Evolution "ended up without anything"): while you search a library the spell is already resolving and
 * paid for, so its "Cancel" never took anything back: it found nothing. The words for that: the button says what it does, and one
 * question comes before a search ends early. got = the cards chosen before this one, when they are asked for one after another.
 */
record LibrarySearch(String card, boolean spell, int got, int more) {

    /** Null when this isn't a search of a library. prompt = Forge's question ("... (2 / 3)" when asked one by one), or null. */
    static LibrarySearch of(SpellAbility sa, List<ZoneType> origin, String prompt, int max) {
        if (sa == null || sa.getHostCard() == null || origin == null || !origin.contains(ZoneType.Library)) return null;
        int got = 0, more = max;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\((\\d+) / (\\d+)\\)\\s*$").matcher(String.valueOf(prompt));
        if (m.find()) {
            got = Integer.parseInt(m.group(1)) - 1;
            more = Integer.parseInt(m.group(2)) - got;
        }
        SpellAbility root = sa.getRootAbility();
        return new LibrarySearch(sa.getHostCard().getDisplayName(), root != null && root.isSpell(), got, more);
    }

    String stopLabel() { return got == 0 ? "Find nothing" : got == 1 ? "Take only this one" : "Take only these " + got; }

    String question() {
        if (got == 0) return "Find no card? " + (spell ? card + " is used up" : "The ability of " + card + " is used up") + " and finds nothing.";
        return "Take only the " + (got == 1 ? "card" : got + " cards") + " you have chosen? " + card + " may still find " + more + " more.";
    }

    String nothingFits() { return card + " finds nothing: no card there fits."; }

    /** "search":true on the question, so the table keeps the way out quiet. extra may be null. */
    static JsonObject mark(LibrarySearch s, JsonObject extra) {
        if (s == null) return extra;
        JsonObject e = extra == null ? new JsonObject() : extra;
        e.addProperty("search", true);
        return e;
    }
}
