// mtg-ar bridge. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import forge.card.CardEdition;
import forge.item.IPaperCard;
import forge.item.PaperCard;
import forge.model.FModel;

/**
 * Which printing of a card a deck uses (fb-0082, fb-0103, fb-0135, fb-0222, fb-0236, fb-0255). Every printing comes from Forge's
 * own edition files, so the list works without internet; common/printings.js adds the pictures. The choice is kept in the
 * deck's text, "1 Sol Ring (C21) 263", the way Moxfield, Archidekt and ManaBox write it.
 *
 *   GET  /api/deck/printings?name=Sol Ring   all printings, newest first
 *   POST /api/deck/printings/set             {"text","lines":[4],"code":"C21","number":"263","copies":3} -> {"ok","text"}
 *   POST /api/deck/printings/all             {"name","code","number"} -> every saved deck: {"ok","changed":[files],"undo":"1"}
 *   POST /api/deck/printings/undo            {"undo":"1"} -> {"ok","restored":[files],"kept":[files changed since]}
 */
final class Printings {
    private Printings() {}

    // ------------------------------------------------------------------ set codes

    private static volatile Map<String, List<CardEdition>> byScryfall;   // Scryfall's code, where Forge uses another one

    private static List<CardEdition> editions(String code) {
        Map<String, List<CardEdition>> map = byScryfall;
        if (map == null) {
            map = new HashMap<>();
            for (CardEdition e : FModel.getMagicDb().getEditions())
                if (!e.getScryfallCode().equalsIgnoreCase(e.getCode())) map.computeIfAbsent(e.getScryfallCode().toUpperCase(Locale.ROOT), k -> new ArrayList<>()).add(e);
            byScryfall = map;
        }
        String up = code.toUpperCase(Locale.ROOT);
        List<CardEdition> out = new ArrayList<>();
        CardEdition own = FModel.getMagicDb().getEditions().get(up);
        if (own != null) out.add(own);
        for (CardEdition e : map.getOrDefault(up, List.of())) if (!out.contains(e)) out.add(e);
        return out;
    }

    /** The number as lists write it: "#263" and "0263" are 263. */
    private static String plainNumber(String n) {
        String s = n == null ? "" : n.trim().replaceFirst("^#", "");
        return s.matches("0+[1-9]\\d*\\D*") ? s.replaceFirst("^0+", "") : s;
    }

    private static final Pattern NUMBER = Pattern.compile("(?=.*\\d)[\\p{L}\\p{N}\\p{So}\\p{Po}-]{1,12}");
    /** The art index of a printing Forge doesn't list: no picture file on the PC is ever taken for it. */
    static final int NOT_LISTED = 99;

    /**
     * The printing a list names, or null when the set is unknown or the card isn't in it. A number Forge doesn't list for a set
     * it knows (a Secret Lair newer than this version) keeps the number, so the picture is the one the list means; the rules are the
     * card's own. Without a number: the set's usual printing.
     */
    static PaperCard resolve(String name, String set, String number) {
        var db = FModel.getMagicDb().getCommonCards();
        List<CardEdition> eds = editions(set);
        if (eds.isEmpty()) return stamped(name, set, number);
        String want = plainNumber(number);
        PaperCard inSet = null;
        for (CardEdition e : eds) {
            PaperCard pc = db.getCard(name, e.getCode());
            if (pc != null && sameSet(pc, e) && inSet == null) inSet = pc;
            if (want.isEmpty() || pc == null) continue;
            for (PaperCard p : db.getAllCards(pc.getName(), p -> sameSet(p, e)))
                if (want.equalsIgnoreCase(p.getCollectorNumber())) return p;
        }
        if (want.isEmpty() || !NUMBER.matcher(want).matches()) return inSet;
        PaperCard base = inSet != null ? inSet : db.getCard(name);
        CardEdition ed = eds.get(0);
        if (base == null) return null;
        // the set has that number for another card: a mistake in the list, not a new printing
        if (ed.getCardFromCollectorNumber(want) != null || (base.getRules().getMeldWith() != null && !base.getRules().getMeldWith().isEmpty()) || !base.getFunctionalVariant().equals(IPaperCard.NO_FUNCTIONAL_VARIANT)) return inSet;
        return new PaperCard(base.getRules(), ed.getCode(), base.getRarity(), NOT_LISTED, false, want, null, null);
    }

    /** "(PNEO) 356p", "(PNEO) 356s": a promo pack or prerelease copy is NEO 356's picture with a stamp; null when that isn't this card. */
    private static PaperCard stamped(String name, String set, String number) {
        String n = plainNumber(number);
        if (!set.matches("(?i)P[A-Z0-9]{3,4}") || !n.matches("\\d+[ps]") || editions(set.substring(1)).isEmpty()) return null;
        n = n.substring(0, n.length() - 1);
        PaperCard p = resolve(name, set.substring(1), n);
        return p != null && n.equals(p.getCollectorNumber()) && p.getArtIndex() != NOT_LISTED ? p : null;
    }

    private static boolean sameSet(PaperCard p, CardEdition e) { return p.getEdition().equalsIgnoreCase(e.getCode()) || p.getEdition().equalsIgnoreCase(e.getCode2()); }

    private static boolean same(PaperCard a, PaperCard b) {
        return a != null && b != null && a.getEdition().equals(b.getEdition()) && Objects.equals(a.getCollectorNumber(), b.getCollectorNumber());
    }

    /** The printing with the card's own name on it: the usual one of "Eleven, the Mage" is the one that says "Cecily, Haunted Mage". */
    static PaperCard ownName(PaperCard p) {
        if (p == null || p.getFunctionalVariant() == null || p.getFunctionalVariant().isEmpty()) return p;
        for (PaperCard q : FModel.getMagicDb().getCommonCards().getAllCards(p.getName())) if (q.getFunctionalVariant() == null || q.getFunctionalVariant().isEmpty()) return q;
        return p;
    }

    /** The set code to write for this printing: Scryfall's (other sites read it too) when it leads back to it, else Forge's; null when neither does. */
    static String code(PaperCard p) {
        String number = p.getCollectorNumber();
        if (number == null || number.isBlank() || number.equals(IPaperCard.NO_COLLECTOR_NUMBER)) return null;
        CardEdition e = FModel.getMagicDb().getEditions().get(p.getEdition());
        for (String c : e == null ? List.of(p.getEdition()) : List.of(e.getScryfallCode().toUpperCase(Locale.ROOT), e.getCode()))
            if (c.matches("[A-Za-z0-9]{2,6}") && same(resolve(p.getName(), c, number), p)) return c;
        return null;
    }

    /** " (C21) 263" for a list, "" for the printing the card gets by itself. */
    static String suffix(PaperCard p) {
        if (same(DeckImport.usual(FModel.getMagicDb().getCommonCards().getCard(p.getName())), p)) return "";
        String c = code(p);
        return c == null ? "" : " (" + c + ") " + p.getCollectorNumber();
    }

    // ------------------------------------------------------------------ the list for the window

    private static final Map<String, String> KINDS = Map.ofEntries(Map.entry("borderless", "Borderless"), Map.entry("etched", "Etched foil"), Map.entry("showcase", "Showcase"),
            Map.entry("full art", "Full art"), Map.entry("extended art", "Extended art"), Map.entry("alternate art", "Alternate art"), Map.entry("retro frame", "Old frame"),
            Map.entry("promo", "Promo"), Map.entry("buy a box", "Promo"), Map.entry("prerelease promo", "Promo"), Map.entry("bundle", "Promo"), Map.entry("box topper", "Promo"));

    /** All printings of a card, newest first: {"ok","name","usual":{"set","number"},"prints":[{"set","code","number","art","setName","year","date","artist","kind"}]}. */
    static JsonObject list(String asked) {
        LiveGame.initForge();
        var db = FModel.getMagicDb().getCommonCards();
        PaperCard any = DeckImport.find(asked == null ? "" : asked.trim(), null, false);
        if (any == null) return AppServer.error("no card called " + asked);
        String name = any.getName();
        List<PaperCard> all = new ArrayList<>(db.getAllCards(name));
        all.removeIf(p -> !p.getName().equals(name));
        var eds = FModel.getMagicDb().getEditions();
        Comparator<PaperCard> newest = Comparator.comparing((PaperCard p) -> { CardEdition e = eds.get(p.getEdition()); return e == null || e.getDate() == null ? 0L : -e.getDate().getTime(); });
        all.sort(newest.thenComparing(PaperCard::getEdition).thenComparing(PaperCard::getCollectorNumberSortingKey));
        JsonArray prints = new JsonArray();
        Set<String> seen = new HashSet<>();
        var day = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        for (PaperCard p : all) {
            String code = code(p);
            if (code == null || !seen.add(p.getEdition() + "|" + p.getCollectorNumber())) continue;
            CardEdition e = eds.get(p.getEdition());
            JsonObject o = new JsonObject();
            o.addProperty("set", p.getEdition());
            o.addProperty("code", code);
            o.addProperty("scry", e.getScryfallCode());
            o.addProperty("number", p.getCollectorNumber());
            o.addProperty("art", p.getArtIndex());
            o.addProperty("setName", e.getName());
            String date = e.getDate() == null ? "" : day.format(e.getDate());
            o.addProperty("date", date);
            o.addProperty("year", date.isEmpty() ? "" : date.substring(0, 4));
            if (!IPaperCard.NO_ARTIST_NAME.equals(p.getArtist())) o.addProperty("artist", p.getArtist());
            String kind = KINDS.get(String.valueOf(e.getSectionForCollectorNumber(p.getCollectorNumber())).toLowerCase(Locale.ROOT));
            if (kind != null) o.addProperty("kind", kind);
            prints.add(o);
        }
        JsonObject out = new JsonObject();
        out.addProperty("ok", true);
        out.addProperty("name", name);
        PaperCard usual = DeckImport.usual(db.getCard(name));
        out.addProperty("usual", usual.getEdition() + "|" + usual.getCollectorNumber());
        JsonArray sets = new JsonArray();   // the sets this version knows, so a printing only Scryfall lists can be told apart
        for (CardEdition e : eds) sets.add(e.getScryfallCode());
        out.add("sets", sets);
        out.add("prints", prints);
        return out;
    }

    // ------------------------------------------------------------------ writing it into a list

    private static final Pattern LEAD = Pattern.compile("\\[[A-Za-z0-9]{2,6}(?:[#:][^\\]]*)?\\]\\s+$");
    private static final Pattern OLD = Pattern.compile("^\\s*(?:\\([A-Za-z0-9]{2,6}\\)|\\[[A-Z0-9]{2,6}\\])(?:\\s*(?![xX]\\d)[^\\s\\[\\]*^<$#(|][^\\s\\[\\]*^<|]*)?");
    private static final Pattern PIPE = Pattern.compile("^(\\s*(?:SB:\\s*)?\\d+\\s+[^|]*[^|\\s])\\s*\\|.*$");
    private static final Pattern HEAD_COUNT = Pattern.compile("^(\\s*(?:[-*\\u2022]\\s+)?(?:SB:\\s*)?[xX]?\\s?)(\\d+)(?=\\s*[xX]?\\s)");
    private static final Pattern TAIL_COUNT = Pattern.compile("(\\s\\(?[xX]\\s?)(\\d{1,3})(?=\\)?\\s*$)");

    /**
     * The line with this printing instead of the one it names, everything else as it was (count, *F*, *CMDR*, [categories], comments).
     * typed = the name as DeckImport read it ("typed" of its lines). finish: "foil", "etched" or "" marks it so, null leaves it as it is.
     * null = a line this can't be written into (an MTGO .dek file's).
     */
    static String lineWith(String line, String typed, String code, String number, String finish) {
        Matcher p = PIPE.matcher(line);
        if (p.matches()) return plus(p.group(1), finish) + "|" + code + "|[" + number + "]";   // a .dck file's line, as Forge writes it
        if (line.trim().startsWith("<")) return null;
        String l = line.replaceAll("[\\u00A0\\u2000-\\u200A\\u202F\\u205F\\u3000]", " ").replaceAll("[\\uFEFF\\u200B-\\u200D\\u2060]", "");
        int at = l.indexOf(typed);
        if (at < 0) return null;
        String head = LEAD.matcher(l.substring(0, at)).replaceFirst(""), tail = l.substring(at + typed.length());
        if (tail.startsWith("\t")) tail = "";   // spreadsheet columns: the set is one of them
        tail = OLD.matcher(tail).replaceFirst("");
        if (finish != null && !finish.equals(finishOf(tail))) {
            tail = FOIL.matcher(tail).replaceAll("");
            if (!finish.isEmpty()) tail = (finish.equals("etched") ? " *E*" : " *F*") + (tail.isEmpty() || tail.startsWith(" ") ? "" : " ") + tail;
        }
        return head.replace('\t', ' ') + typed + " (" + code + ") " + number + (tail.isEmpty() || tail.startsWith(" ") ? "" : " ") + tail;
    }

    /** How a list says foil: Moxfield's *F* (and *E*, *F-Etch* for etched); *SF* is a surge foil: foil. */
    static final Pattern FOIL = Pattern.compile("\\s*\\*(?:F|SF|FOIL|F-ETCH|E|ETCHED)\\*", Pattern.CASE_INSENSITIVE);

    static String finishOf(String line) {
        Matcher m = FOIL.matcher(line);
        return !m.find() ? "" : m.group().toUpperCase(Locale.ROOT).contains("E") ? "etched" : "foil";
    }

    /** The same in a .dck file: a + behind the name. */
    private static String plus(String name, String finish) { return finish == null ? name : name.replaceFirst("\\+$", "") + (finish.isEmpty() ? "" : "+"); }

    static String withCount(String line, int n) {
        Matcher h = HEAD_COUNT.matcher(line);
        if (h.find()) return h.replaceFirst(Matcher.quoteReplacement(h.group(1) + n));
        Matcher t = TAIL_COUNT.matcher(line);
        return t.find() ? t.replaceFirst(Matcher.quoteReplacement(t.group(1) + n)) : n + " " + line.trim();
    }

    /** One line of a list to change: its place (from 0), the name as typed, how many copies it holds. */
    record Row(int at, String typed, int count) {}

    /** The list with up to this many copies of the rows as another printing (0 = all of them). A line is split when only some of its copies change. */
    static String change(String text, List<Row> rows, String code, String number, int copies, String finish) {
        List<String> lines = new ArrayList<>(Arrays.asList(text.split("\n", -1)));
        int left = copies <= 0 ? Integer.MAX_VALUE : copies;
        Map<Integer, List<String>> now = new HashMap<>();
        for (Row r : rows) {
            if (left <= 0 || r.at() < 0 || r.at() >= lines.size()) continue;
            String raw = lines.get(r.at()), end = raw.endsWith("\r") ? "\r" : "", line = raw.substring(0, raw.length() - end.length());
            String changed = lineWith(line, r.typed(), code, number, finish);
            if (changed == null) return null;
            int n = Math.min(left, Math.max(1, r.count()));
            left -= n;
            now.put(r.at(), n >= r.count() ? List.of(changed + end) : List.of(withCount(line, r.count() - n) + end, withCount(changed, n) + end));
        }
        List<String> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) out.addAll(now.getOrDefault(i, List.of(lines.get(i))));
        return String.join("\n", out);
    }

    private static List<Row> rows(DeckImport.Result r) {
        List<Row> out = new ArrayList<>();
        for (JsonElement e : r.lines()) {
            JsonObject o = e.getAsJsonObject();
            if (o.get("ok").getAsBoolean()) out.add(new Row(o.get("line").getAsInt() - 1, o.get("typed").getAsString(), o.get("count").getAsInt()));
        }
        return out;
    }

    private static final Pattern CODE_OK = Pattern.compile("[A-Za-z0-9]{2,6}");

    private static String bad(String code, String number) {
        return CODE_OK.matcher(code).matches() && NUMBER.matcher(number).matches() ? null : "that printing can't be written into a list";
    }

    private static String finish(JsonObject req) { return req.has("finish") ? str(req, "finish") : null; }

    static JsonObject set(JsonObject req) {
        String text = str(req, "text"), code = str(req, "code"), number = str(req, "number");
        String no = bad(code, number);
        if (no != null) return AppServer.error(no);
        Set<Integer> want = new HashSet<>();
        for (JsonElement e : req.getAsJsonArray("lines")) want.add(e.getAsInt() - 1);
        DeckImport.Result r = DeckImport.parse("list", text, true);
        List<Row> rows = rows(r).stream().filter(x -> want.contains(x.at())).toList();
        String now = rows.isEmpty() ? null : change(text, rows, code, number, req.has("copies") ? req.get("copies").getAsInt() : 0, finish(req));
        if (now == null) return AppServer.error("this line has no room for a printing. Write the card as: 1 Sol Ring");
        JsonObject out = new JsonObject();
        out.addProperty("ok", true);
        out.addProperty("text", now);
        return out;
    }

    // ------------------------------------------------------------------ all saved decks

    private record Before(byte[] old, byte[] now) {}
    private static final Map<String, Map<Path, Before>> UNDO = Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Map<Path, Before>> e) { return size() > 10; }
    });
    private static int undoNo;

    /** This printing for the card in every saved deck that has it. A deck that can't be read or written stays as it is ("failed"). */
    static synchronized JsonObject all(File dir, JsonObject req) {
        LiveGame.initForge();
        String code = str(req, "code"), number = str(req, "number");
        PaperCard card = DeckImport.find(str(req, "name"), null, false);
        String no = card == null ? "no card called " + str(req, "name") : bad(code, number);
        if (no != null) return AppServer.error(no);
        PaperCard want = resolve(card.getName(), code, number);
        JsonArray changed = new JsonArray(), failed = new JsonArray();
        Map<Path, Before> undo = new LinkedHashMap<>();
        File[] files = dir.listFiles(f -> f.isFile() && !f.getName().startsWith(".") && AppServer.isDeckName(f.getName()));
        if (files != null) Arrays.sort(files);
        for (File f : files == null ? new File[0] : files) {
            try {
                if (Notices.notADeck(f) != null) continue;
                String text = DeckImport.readText(f.toPath());
                boolean dck = f.getName().toLowerCase(Locale.ROOT).endsWith(".dck");
                String now = dck ? inDck(text, card.getName(), want == null ? code : want.getEdition(), number, finish(req)) : inText(text, card.getName(), code, number, finish(req));
                if (now == null || now.equals(text)) continue;
                byte[] old = Files.readAllBytes(f.toPath());
                AppServer.writeAtomic(f.toPath(), now);
                undo.put(f.toPath(), new Before(old, now.getBytes(StandardCharsets.UTF_8)));
                changed.add(f.getName());
            } catch (IOException | RuntimeException e) {
                failed.add(f.getName());
            }
        }
        JsonObject out = new JsonObject();
        out.addProperty("ok", true);
        out.add("changed", changed);
        if (!failed.isEmpty()) out.add("failed", failed);
        if (!undo.isEmpty()) {
            String id = String.valueOf(++undoNo);
            UNDO.put(id, undo);
            out.addProperty("undo", id);
        }
        return out;
    }

    static String inText(String text, String name, String code, String number, String finish) {
        List<Row> rows = new ArrayList<>();
        DeckImport.Result r = DeckImport.parse("list", text, true);
        List<Row> all = rows(r);
        int i = 0;
        for (JsonElement e : r.lines()) if (e.getAsJsonObject().get("ok").getAsBoolean()) { Row row = all.get(i++); if (name.equals(e.getAsJsonObject().get("name").getAsString())) rows.add(row); }
        return rows.isEmpty() ? null : change(text, rows, code, number, 0, finish);
    }

    /** A Forge .dck file: "1 Sol Ring|C21" (a foil is "Sol Ring+"). */
    static String inDck(String text, String name, String edition, String number, String finish) {
        String[] lines = text.split("\n", -1);
        boolean any = false;
        for (int i = 0; i < lines.length; i++) {
            Matcher m = Pattern.compile("^(\\s*\\d+\\s+)([^|]+?)(\\+?)\\s*(\\|.*)?(\\r?)$").matcher(lines[i]);
            if (!m.matches() || !m.group(2).equalsIgnoreCase(name) && !m.group(2).equalsIgnoreCase(name.split(" // ")[0])) continue;
            lines[i] = m.group(1) + plus(m.group(2) + m.group(3), finish) + "|" + edition + "|[" + number + "]" + m.group(5);
            any = true;
        }
        return any ? String.join("\n", lines) : null;
    }

    /** The decks as they were before {@link #all}; one changed since then is left alone. */
    static synchronized JsonObject undo(JsonObject req) throws IOException {
        Map<Path, Before> m = UNDO.remove(str(req, "undo"));
        if (m == null) return AppServer.error("this can't be undone any more");
        JsonArray restored = new JsonArray(), kept = new JsonArray();
        for (var e : m.entrySet()) {
            Path f = e.getKey();
            boolean as = Files.isRegularFile(f) && Arrays.equals(Files.readAllBytes(f), e.getValue().now());
            if (as) Files.write(f, e.getValue().old());
            (as ? restored : kept).add(f.getFileName().toString());
        }
        JsonObject out = new JsonObject();
        out.addProperty("ok", true);
        out.add("restored", restored);
        out.add("kept", kept);
        return out;
    }

    private static String str(JsonObject o, String k) { return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : ""; }
}
