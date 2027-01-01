// Proliferate bridge. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Typed chat at a table where strangers sit (OnlineHost.strangers): the host's app reads every line before anybody else gets it, whatever app
 * or page it was written in. Hate, threats, harassment, links and contact details stay here; swear words get stars; everything else, trash talk
 * too, goes out as it was written. The words: TableWordList. What was not sent is not kept and not logged.
 *
 * It looks through the usual tricks (spaces and dots between letters, 0 1 3 @ $ for letters, letters of other alphabets that look the same,
 * invisible characters, repeated letters), and only ever at whole words, so that no card name is hit.
 */
final class TableChat {
    private TableChat() {}

    /** THE SWITCH. "off" = as before: with strangers at the table there are only the ready phrases. */
    static final String DEFAULT = "on";
    static boolean on() { return !"off".equals(System.getProperty("proliferate.tableChat", DEFAULT)); }

    /** So many lines of one person not sent in one game: from then on that person has only the ready phrases at this table. */
    static final int ENOUGH = 3;
    static final String FRIENDLY = "Not sent. Let's keep it friendly here.", CONTACT = "Not sent. Links and contact details stay out of the chat at an open table.",
            ENOUGH_NOW = "Not sent. From now on you have the ready phrases at this table.", ONLY_READY = "At this table there are only the ready phrases right now.";

    /** text = what goes out (null: nothing), why = what the writer is told then. */
    record Line(String text, String why) {}

    static Line check(String raw) {
        String text = tidy(raw);
        if (contact(text)) return new Line(null, CONTACT);
        Read r = new Read(text);
        for (Word w : r.words) if (NEVER.matcher(w.text).matches()) return new Line(null, FRIENDLY);
        if (SENTENCES.matcher(r.sentence).find()) return new Line(null, FRIENDLY);
        StringBuilder out = new StringBuilder(text);
        List<Word> rude = new ArrayList<>();
        for (Word w : r.words) if (STARS.matcher(w.text).matches() && !(text.substring(w.from, w.to).indexOf('*') > 0 && w.text.matches("[^aeiou013@!]+"))) rude.add(w);   // (somebody starred it already)
        rude.sort((a, b) -> b.from != a.from ? b.from - a.from : b.to - a.to);
        int done = Integer.MAX_VALUE;
        for (Word w : rude) {   // from the end, so that the places stay right
            if (w.to > done) continue;
            int first = w.from + Character.charCount(text.codePointAt(w.from));
            out.replace(first, w.to, "*".repeat(Math.max(1, w.letters - 1)));
            done = w.from;
        }
        return new Line(out.toString(), null);
    }

    /** Without what can't be seen, and without towers of accents. */
    private static String tidy(String raw) {
        return (raw == null ? "" : raw).replaceAll("[\\p{Cc}\\p{Zl}\\p{Zp}]", " ").replaceAll("[\\p{Cf}\\p{Co}\\p{Cn}\\p{Cs}\u115f\u1160\u3164\uffa0\u034f]", "").replaceAll("(\\p{M}{2})\\p{M}+", "$1").trim();
    }

    // ------------------------------------------------------------------ links and contact details

    private static final String APPS = "(?:snap|snapchat|insta|instagram|ig|whatsapp|telegram|discord|facebook|tiktok|kik|skype|e-?mail)";
    private static final Pattern CONTACT_IN = Pattern.compile(String.join("|",
            "h(?:tt|xx)ps?\\s*:", "\\bwww\\s*\\.",
            "[a-z0-9-]\\.(?:com|net|org|io|xyz|biz|tv|edu|gov|ru|co\\.uk)(?![a-z0-9])",
            "[a-z0-9-]\\.(?:gg|me|ly|be|co|app|link|site|online|shop|store|live|club|cc|to|info|dev|us|uk|de|fr|es|it|nl|eu|pl|br|ca|cz|se|at|ch)/\\S",
            "[a-z0-9-]{2,}(?: \\. | ?\\(\\.\\) ?| ?[\\[(]dot[\\])] ?| dot )(?:com|net|org|gg|io|tv)\\b",
            "\\b(?:discord|dsc|guilded)(?:app)?\\s*(?:\\.|\\bdot\\b|[\\[(]dot[\\])])\\s*(?:gg|com|me|io)\\b", "\\bdiscord\\s*gg\\s*/", "\\bdiscordgg", "\\bdiscord\\s+(?:server\\s+)?invite\\s+\\S*\\d",
            "[\\w.+-]{2,}@[a-z0-9-]+\\.[a-z]{2,}", "(?:@|\\bat\\b|[\\[(]at[\\])])\\s*(?:gmail|hotmail|outlook|yahoo|icloud|protonmail|proton|gmx|aol)\\b", "\\b(?:gmail|hotmail|icloud|protonmail)\\s*(?:\\.|dot)\\s*com\\b",
            "[\\w.]{2,32}#\\d{4}(?!\\d)",
            "\\b(?:add|message|text|dm|hit|find|follow) me (?:up )?(?:on|at) (?:my )?" + APPS + "\\b", "\\bmy " + APPS + "(?: (?:name|id|tag|handle|user|username|address))?(?: is\\b|\\s*[:=])", "\\bmy (?:home )?address is\\b",
            "(?<![\\d.])\\d{1,3}(?:\\.\\d{1,3}){3}(?![\\d.])",
            "\\+\\d{1,3}[ .()-]*\\d(?:[ .()-]*\\d){6,13}(?!\\d)", "(?<!\\d)(?:1[ .-]?)?\\(?\\d{3}\\)?[ .-]{1,2}\\d{3}[ .-]\\d{4}(?!\\d)", "(?<!\\d)0\\d{1,4}[ ./-]\\d{2,4}(?:[ .-]?\\d{2,4}){1,4}(?!\\d)", "(?<!\\d)0\\d(?:[ .-]\\d\\d){4}(?!\\d)"));
    private static final Pattern LONG_NUMBER = Pattern.compile("(?<!\\d)\\d{9,13}(?!\\d)");

    private static boolean contact(String text) {
        StringBuilder b = new StringBuilder();
        for (char c : Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).toCharArray()) {
            int digit = Character.digit(c, 10);
            b.append(digit >= 0 ? (char) ('0' + digit) : c == '\u3002' || c == '\u2024' || c == '\uff61' || c == '\u00b7' || c == '\u2022' ? '.' : SAME.indexOf(c) >= 0 ? AS.charAt(SAME.indexOf(c)) : c);
        }
        if (CONTACT_IN.matcher(b).find()) return true;
        for (Matcher m = LONG_NUMBER.matcher(b); m.find();) if (!m.group().matches(".*0{5}") && m.group().chars().distinct().count() > 3) return true;   // (not "1000000000 damage", not "999999999")
        return false;
    }

    // ------------------------------------------------------------------ reading the words

    /** Letters of other alphabets that look like ours, and what they look like. */
    private static final String SAME = "\u0430\u0435\u043e\u0440\u0441\u0443\u0445\u043a\u043c\u043d\u0432\u0442\u0456\u0458\u0455\u0501\u04bb\u0433\u043f\u0438\u044f\u0446\u0448\u044c\u0437"
            + "\u03b1\u03b2\u03b3\u03b5\u03b7\u03b9\u03ba\u03bd\u03bf\u03c1\u03c3\u03c2\u03c4\u03c5\u03c7\u03c9"
            + "\u0131\u0261\u0251\u00f8\u0142\u0111\u00df\u0280\u0274\u026a\u029f\u0262\u0299\u1d00\u1d04\u1d05\u1d07\u1d0a\u1d0b\u1d0d\u1d0f\u1d18\u1d1b\u1d1c\u1d20\u1d21\u1d22\u028f\u029c\ua730\ua731\u01dd\u00a2\u20ac\u00a3\u00a5\u0192";
    private static final String AS = "aeopcyxkmhbtijsdhrnnruwbeabyenikvopsstuxwigaoldsrnilgbacdejkmoptuvwzyhfsecelyf";

    /** One word as it may be meant: from and to = where it stands in the line. */
    private record Word(String text, int from, int to, int letters) {}

    private static final class Read {
        final List<Word> words = new ArrayList<>();
        final String sentence;
        private final StringBuilder s = new StringBuilder();
        private final List<int[]> at = new ArrayList<>();   // for each character of s: from, to in the line

        Read(String text) {
            for (int i = 0; i < text.length();) {
                int c = text.codePointAt(i), end = i + Character.charCount(c);
                String x = c >= 0x1f150 && c <= 0x1f169 ? "" + (char) ('a' + c - 0x1f150) : c >= 0x1f170 && c <= 0x1f189 ? "" + (char) ('a' + c - 0x1f170) : c >= 0x1f1e6 && c <= 0x1f1ff ? "" + (char) ('a' + c - 0x1f1e6)
                        : Normalizer.normalize(new String(Character.toChars(c)), Normalizer.Form.NFKD).toLowerCase(Locale.ROOT);
                for (char k : x.toCharArray()) {
                    if (Character.getType(k) == Character.NON_SPACING_MARK || "'\u2019\u2018`\u00b4".indexOf(k) >= 0) continue;   // ("you're" is "youre")
                    int same = SAME.indexOf(k);
                    s.append(same >= 0 ? AS.charAt(same) : k);
                    at.add(new int[] {i, end});
                }
                i = end;
            }
            // the words as they stand; a chunk like "a.b-c" also as one
            List<int[]> parts = new ArrayList<>();
            for (int i = 0; i < s.length();) {
                if (Character.isWhitespace(s.charAt(i))) { i++; continue; }
                int e = i;
                while (e < s.length() && !Character.isWhitespace(s.charAt(e))) e++;
                int n = parts.size();
                for (int k = i; k < e;) {
                    if (!letter(s.charAt(k))) { k++; continue; }
                    int z = k;
                    while (z < e && letter(s.charAt(z))) z++;
                    int a = k, b = z;
                    while (a < b && "*!|+".indexOf(s.charAt(a)) >= 0) a++;
                    while (b > a && "*!|+".indexOf(s.charAt(b - 1)) >= 0) b--;
                    if (b > a) parts.add(new int[] {a, b});
                    if (b > a && b < z && s.charAt(b) == '!' && !STARS.matcher(s.substring(a, b)).matches()) add(a, b + 1, false);   // (a "!" for the last letter)
                    k = z;
                }
                String chunk = s.substring(i, e);
                if (parts.size() > n && chunk.matches("[a-z0-9@$!|+*._~^=:\\-]*") && (parts.size() > n + 1 || chunk.indexOf('*') > 0)) add(parts.get(n)[0], parts.get(parts.size() - 1)[1], true);
                i = e;
            }
            StringBuilder said = new StringBuilder();
            for (int i = 0; i < parts.size(); i++) {
                int[] p = parts.get(i);
                add(p[0], p[1], false);
                said.append(i == 0 ? "" : " ").append(s, p[0], p[1]);
                // one letter at a time
                int e = i;
                while (e < parts.size() && parts.get(e)[1] - parts.get(e)[0] == 1) e++;
                if (e - i > 2 && (i == 0 || parts.get(i - 1)[1] - parts.get(i - 1)[0] != 1)) add(p[0], parts.get(e - 1)[1], true);
                // cut in two or three
                if (i + 1 < parts.size()) {
                    int[] q = parts.get(i + 1);
                    boolean one = p[1] - p[0] == 1 && "aeiou".indexOf(s.charAt(p[0])) < 0 && !(i > 0 && s.charAt(p[0]) == 's') || q[1] - q[0] == 1 && "aeiou".indexOf(s.charAt(q[0])) < 0;   // (not "put a", not "it's hit" without the apostrophe)
                    if ((one ? WHOLE : STRONG).matcher(join(p, q)).matches()) add(p[0], q[1], true);
                    if (i + 2 < parts.size() && STRONG.matcher(join(p, q, parts.get(i + 2))).matches()) add(p[0], parts.get(i + 2)[1], true);
                }
            }
            sentence = FINE_SENTENCES.matcher(said).replaceAll("_");
            if (!sentence.contentEquals(said)) {   // (what is fine there is no word on its own)
                List<Word> ok = new ArrayList<>();
                for (Word w : words) if (!partOfFine(said, w.text)) ok.add(w);
                words.clear();
                words.addAll(ok);
            }
        }

        private static boolean partOfFine(CharSequence said, String word) {
            for (Matcher m = FINE_SENTENCES.matcher(said); m.find();) if ((" " + m.group() + " ").contains(" " + word + " ")) return true;
            return false;
        }

        private String join(int[]... parts) { StringBuilder b = new StringBuilder(); for (int[] p : parts) b.append(s, p[0], p[1]); return b.toString(); }

        private static boolean letter(char c) { return c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || "@$!|+*".indexOf(c) >= 0; }

        private void add(int a, int b, boolean squeeze) {
            String w = s.substring(a, b);
            if (squeeze) w = w.replaceAll("[^a-z0-9@$!|+]", "");
            if (w.length() < 3 || w.length() > 60 || w.chars().noneMatch(c -> c >= 'a' && c <= 'z')) return;
            if (FINE.matcher(w).matches()) return;
            words.add(new Word(w, at.get(a)[0], at.get(b - 1)[1], w.length()));
        }
    }

    // ------------------------------------------------------------------ the lists as patterns

    private static final Pattern FINE = Pattern.compile(String.join("|", TableWordList.FINE));
    private static final Pattern NEVER = words(TableWordList.NEVER, true), STARS = words(TableWordList.STARS, false), STRONG = whole(true), WHOLE = whole(false);
    private static final Pattern SENTENCES = sentences(TableWordList.SENTENCES), FINE_SENTENCES = sentences(TableWordList.FINE_SENTENCES);

    /** One letter and what stands in for it. hidden = a star may stand for a vowel (in the words that are never sent: a swear word somebody starred already is fine). */
    private static String like(char c, boolean hidden) {
        String x = switch (c) {
            case 'a' -> "a4@"; case 'b' -> "b8"; case 'e' -> "e3"; case 'g' -> "g96"; case 'i' -> "i1!|l"; case 'l' -> "l1|i";
            case 'o' -> "o0"; case 's' -> "s5$z"; case 't' -> "t7+"; case 'u' -> "uv"; default -> "" + c;
        };
        return "[" + x + (hidden && "aeiou".indexOf(c) >= 0 ? "*" : "") + "]";
    }

    /** Letters as groups of lookalikes, each as often as somebody likes ("sooo"); two in the word are at least two. The rest of the pattern stays. */
    private static String letters(String w, boolean hidden) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < w.length();) {
            char c = w.charAt(i);
            if (c == ' ' && i + 1 < w.length() && w.charAt(i + 1) == '?') { b.append(" *"); i += 2; continue; }
            if (c < 'a' || c > 'z') { b.append(c == ' ' ? " +" : c == '(' && w.charAt(i + 1) != '?' ? "(?:" : "" + c); i++; continue; }
            int n = i;
            while (n < w.length() && w.charAt(n) == c) n++;
            boolean maybe = n < w.length() && w.charAt(n) == '?';
            if (maybe) n--;
            if (n > i) b.append(like(c, hidden && i > 0)).append(n - i > 1 ? "{" + (n - i) + ",}" : "+");
            if (maybe) { b.append(like(c, hidden)).append('*'); n += 2; }
            i = n;
        }
        return b.toString();
    }

    private static Pattern words(String[] list, boolean hidden) {
        List<String> all = new ArrayList<>();
        for (String w : list) {
            String x = letters(w.replace("*", ""), hidden);
            all.add(w.startsWith("*") ? ".*" + x + ".*" : w.endsWith("*") ? x + ".*" : x + (w.matches(".*(s|x|z|ch|sh)") ? "(?:[e3][s5$z])?" : "[s5$z]*"));
        }
        return Pattern.compile(String.join("|", all));
    }

    /** The words themselves, for one that was cut in pieces. strong = only those no ordinary word is made of. */
    private static Pattern whole(boolean strong) {
        List<String> all = new ArrayList<>();
        for (String[] list : new String[][] {TableWordList.NEVER, TableWordList.STARS}) for (String w : list) if (!strong || w.startsWith("*")) all.add(letters(w.replace("*", ""), false) + "(?:s|z|ing|er|ers|ed)?");
        return Pattern.compile(String.join("|", all));
    }

    private static Pattern sentences(String[] list) {
        List<String> all = new ArrayList<>();
        for (String s : list) all.add(letters(s, false));
        return Pattern.compile("(?<![^ ])(?:" + String.join("|", all) + ")(?![^ ])");
    }
}
