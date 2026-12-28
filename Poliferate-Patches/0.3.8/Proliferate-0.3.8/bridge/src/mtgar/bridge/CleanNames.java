// Proliferate bridge. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Names strangers read at an open table. The same rules and lists as the relay's (tools/relay-cloudflare/src/names.js, with the reasons; friendslist.check.mjs compares them). */
final class CleanNames {
    private CleanNames() {}

    private static final List<String> ANYWHERE = List.of("nigger nigga niqqer niqqa faggot kike wetback fuck fvck cunt whore rapist hitler nazi pussy penis vagina porn shithead bitch asshole dickhead kkk killyourself killurself".split(" "));
    private static final List<String> ALONE = List.of("fag fags gook chink spic coon tranny retard shit slut rape cock cum tits anal nazis heil jizz twat wank kys discord".split(" "));
    private static final List<String> FINE = List.of("therapist grapist scunthorpe".split(" "));
    private static final Pattern ADDRESS = Pattern.compile("://|www\\.|[a-z0-9-]\\.(com|net|org|gg|io|me|tv|co|us|uk|ca|de|fr|es|it|nl|eu|ru|pl|br|xyz|info|app|dev|link|site|online|shop|store|live|club|ly|to|cc|top|biz|edu|gov)(?![a-z])|\\bdot (com|net|org|gg)\\b|\\bgg/|@[a-z0-9_]|(?:\\p{Nd}[ .-]?){7,}", Pattern.CASE_INSENSITIVE);
    private static final Pattern LATIN = Pattern.compile("\\p{IsLatin}"), OTHER = Pattern.compile("[\\p{IsCyrillic}\\p{IsGreek}]");

    static boolean rude(String name) {
        StringBuilder b = new StringBuilder();
        for (char c : Normalizer.normalize(name, Normalizer.Form.NFKD).toLowerCase(Locale.ROOT).toCharArray()) {
            int at = "013457@$!".indexOf(c);
            char l = at < 0 ? c : "oieastasi".charAt(at);
            if (l == ' ' || l >= 'a' && l <= 'z') b.append(l);
        }
        List<String> words = new ArrayList<>();
        for (String w : b.toString().split(" ")) if (!w.isEmpty() && !FINE.contains(w)) words.add(w);
        String all = String.join("", words);
        if (all.contains("killyourself") || all.contains("killurself")) return true;
        if (words.stream().allMatch(w -> w.length() < 3)) words.add(all);
        for (String w : words) {
            if (ALONE.contains(w)) return true;
            for (String x : ANYWHERE) if (w.contains(x)) return true;
        }
        return false;
    }

    private static boolean mixed(String n) {
        for (String w : n.split(" ")) if (LATIN.matcher(w).find() && OTHER.matcher(w).find()) return true;
        return false;
    }

    /** At most 24 characters; a rude name, a link, an e-mail address or a phone number becomes "Player". */
    static String clean(String raw) {
        String n = raw == null ? "" : Normalizer.normalize(raw, Normalizer.Form.NFKC).replaceAll("[\\p{C}\\p{Z}\\s]+", " ").replaceAll("[<>\"`\\\\]", "").replace('\u2024', '.').trim();
        if (n.codePointCount(0, n.length()) > 24) n = n.substring(0, n.offsetByCodePoints(0, 24)).trim();
        return n.isEmpty() || n.equalsIgnoreCase("You") || rude(n) || mixed(n) || ADDRESS.matcher(n).find() ? "Player" : n;
    }
}
