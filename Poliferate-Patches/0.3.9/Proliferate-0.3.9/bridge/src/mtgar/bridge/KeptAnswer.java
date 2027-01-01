// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import forge.game.spellability.SpellAbility;
import forge.game.trigger.WrappedAbility;

/**
 * fb-0442 (Suture Priest asked for every creature, although "Always give this answer" was ticked): the question ends with "Triggered by:
 * Grizzly Bears", so the answer was kept for that creature's name alone. Here: does it matter which card set the ability off? "You gain
 * 1 life" is the same for every creature, "return that card to your hand" is not. Not sure = it matters, and the answer stays with the name.
 */
final class KeptAnswer {
    private KeptAnswer() {}

    private static final Pattern PLAYER = Pattern.compile("Triggered\\w*?(?:Controller|Owner|Activator|Player)\\b");
    private static final Pattern THAT = Pattern.compile("Triggered|Remembered|Replaced|Imprinted");
    private static final Pattern WORD = Pattern.compile("[A-Za-z]\\w*");
    private static final Pattern THAN = Pattern.compile("(?:LE|EQ|GE|LT|GT|NE)([A-Z]\\w*)");   // "cmcLEX", "totalPT_EQX": the value is X
    private static final Pattern SIDE = Pattern.compile("(?:OppCtrl|YouCtrl|OppOwn|YouOwn)\\b");

    /** The answer is as good for whatever sets this ability off the next time. */
    static boolean anyCard(WrappedAbility wrapper) {
        try {
            SpellAbility sa = wrapper.getWrappedAbility();
            // "that player": only when the trigger itself says whose side the card is on (an opponent's, for Suture Priest)
            String valid = wrapper.getTrigger().getParamOrDefault("ValidCard", "");
            boolean side = !valid.isEmpty();
            for (String v : valid.split(",")) side &= SIDE.matcher(v).find();
            for (SpellAbility s = sa; s != null; s = s.getSubAbility()) {
                if (!s.getAdditionalAbilities().isEmpty() || !s.getAdditionalAbilityLists().isEmpty()) return false;
                for (Map.Entry<String, String> e : s.getMapParams().entrySet())
                    if (!e.getKey().endsWith("Description") && about(s, e.getValue(), side, new HashSet<>())) return false;
            }
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Does this part of the script, or a value it names, speak of the card (or, with no side given, the player) that set it off? */
    private static boolean about(SpellAbility s, String text, boolean side, Set<String> seen) {
        if (text == null) return false;
        if (THAT.matcher(side ? PLAYER.matcher(text).replaceAll("") : text).find()) return true;
        for (Matcher m = WORD.matcher(text); m.find();) if (named(s, m.group(), side, seen)) return true;
        for (Matcher m = THAN.matcher(text); m.find();) if (named(s, m.group(1), side, seen)) return true;
        return false;
    }

    private static boolean named(SpellAbility s, String value, boolean side, Set<String> seen) {
        return seen.add(value) && s.hasSVar(value) && about(s, s.getSVar(value), side, seen);
    }
}
