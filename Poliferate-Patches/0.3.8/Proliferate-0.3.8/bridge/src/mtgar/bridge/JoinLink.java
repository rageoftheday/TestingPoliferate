// mtg-ar bridge. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.3.6: "Open in Proliferate" on a friend's page: proliferate://join/K7QP4M opens this app on Play with friends > Join with the
 * code filled in (docs/MULTIPLAYER.md, "The link that opens the app"). Any web page can send such an address, so only the six
 * letters of a room code are ever taken from it, and nothing is joined: the person still presses Join.
 *
 * Who tells the system about proliferate://  Store: the package's manifest (tools/package-store.ps1). Mac: Info.plist. The zip has no
 * installer: it writes HKEY_CURRENT_USER\Software\Classes\proliferate itself when it starts (register; again when Play with friends is
 * opened, for a start that could not), and takes it away again in Settings (remove). JDK only: the launcher runs without Gson.
 */
final class JoinLink {
    private JoinLink() {}

    /** The whole address, in the room codes' own letters (OnlineHost.CODE_CHARS, lobby.js CODE_RE). */
    private static final Pattern ADDRESS = Pattern.compile("(?i)proliferate://(?:join/([A-HJ-NP-Z2-9]{6})|table/([A-HJ-NP-Z2-9]{16}))/?");

    /**
     * The room code of a join address, or null for anything else. Also the 16 letters of a table that looks for players on Discord
     * (proliferate://table/..., web/app/seek.html): the app shows that table on Play with friends, and the person presses "Ask to join".
     */
    static String code(String address) {
        if (address == null || address.length() > 64) return null;
        Matcher m = ADDRESS.matcher(address);
        return m.matches() ? (m.group(1) != null ? m.group(1) : m.group(2)).toUpperCase(Locale.ROOT) : null;
    }

    /** The code this program was started with: exactly one argument, and that a join address; else null (it starts as from its icon). */
    static String code(String[] args) { return args != null && args.length == 1 ? code(args[0]) : null; }

    static String address(String code) { return "proliferate://" + (code.length() > 6 ? "table/" : "join/") + code; }

    /** Where the app's window opens for it (views/online.js). */
    static String place(String code) { return "#/online?" + (code.length() > 6 ? "table=" : "join=") + code; }

    // ------------------------------------------------------------------ one window for one link

    private static boolean mine;

    /**
     * Two launchers with the same link (a double click, or a second click while the app starts): one window is enough. False = another
     * launcher of this install opens it, or did within a moment before this one started. Call it while the start lock is held.
     */
    static boolean claim(Path root, String code, long started) {
        if (mine) return true;
        Path f = Release.dataDir().resolve("join-" + ProliferateMain.installId(root) + ".txt");
        try {
            if (Files.exists(f) && Files.getLastModifiedTime(f).toMillis() >= started - 3000 && Files.readString(f).trim().equals(code)) return false;
            Files.writeString(f, code + "\n");
        } catch (IOException | RuntimeException e) {
            // no such file possible: at worst two windows
        }
        return mine = true;
    }

    // ------------------------------------------------------------------ Windows, the zip: the entry in the registry (this user only)

    /** What may stand in "shell\open\command" for us to touch it: a Proliferate.exe, one argument. Anything else is another program's. */
    private static final Pattern OURS = Pattern.compile("(?i)\"([^\"]+\\\\Proliferate\\.exe)\" \"%1\"");

    /** Set for a try-out copy or a test: Windows starts Proliferate.exe without them, so a link would open the usual decks and ports instead. */
    private static final List<String> OWN_PLACE = List.of("QUIET", "DOCS_DIR", "DATA_DIR", "PROFILE_DIR", "PORT", "WS_PORT");

    /** Tests write under a name of their own (PROLIFERATE_LINK_KEY=proliferate-selftest...); a copy that was started for a place of its own not at all. */
    static String keyName() {
        String k = ProliferateMain.env("LINK_KEY");
        if (k != null) return k.matches("proliferate-selftest[a-z0-9-]{0,30}") ? k : null;
        return OWN_PLACE.stream().anyMatch(e -> ProliferateMain.env(e) != null) ? null : "proliferate";
    }

    static String command(Path exe) { return "\"" + exe + "\" \"%1\""; }

    /** none = no entry, here = opens this copy, gone = a copy of ours that is not there any more, copy = another one that is, other = not ours. */
    static String state(String command, Path exe) {
        if (command == null) return "none";
        Matcher m = OURS.matcher(command);
        if (!m.matches()) return "other";
        try {
            Path theirs = Path.of(m.group(1)).toAbsolutePath().normalize();
            return theirs.equals(exe.toAbsolutePath().normalize()) ? "here" : Files.exists(theirs) ? "copy" : "gone";
        } catch (RuntimeException e) {
            return "other";
        }
    }

    /** Switched off in Settings: not written again by itself. */
    private static Path offFile() { return Release.dataDir().resolve("join-link.off"); }

    private static boolean asked;

    /** At the start of the app (ProliferateMain) and when Play with friends is opened (AppServer): once per run, in the background. root = AppUpdate.packagedRoot(). Nothing goes online for it. */
    static void registerOnce(Path root) {
        synchronized (JoinLink.class) {
            if (asked || root == null || !can()) return;
            asked = true;
        }
        Thread t = new Thread(() -> {
            try {
                Path exe = root.resolve("Proliferate.exe");   // (none: a run from the project)
                if (Files.exists(exe) && !Files.exists(offFile())) register(keyName(), exe, false);
            } catch (Exception e) {
                System.err.println("Join links: " + e);   // the code can still be typed or pasted
            }
        }, "join-link");
        t.setDaemon(true);
        t.start();
    }

    private static boolean can() { return ProliferateMain.isWindows() && !Release.storeBuild() && keyName() != null; }

    /**
     * Writes the entry when there is none, or the copy of ours in it is gone. Another copy that is there keeps it, unless the person
     * asks for this one in Settings (take). Another program's entry is never touched.
     * @return the state afterwards
     */
    static synchronized String register(String key, Path exe, boolean take) throws IOException {
        String now = state(read(key), exe);
        if (now.equals("here") || now.equals("other") || now.equals("copy") && !take) return now;
        String at = "[HKEY_CURRENT_USER\\Software\\Classes\\" + key;
        String text = "Windows Registry Editor Version 5.00\r\n\r\n"
                + at + "]\r\n@=\"URL:Proliferate\"\r\n\"URL Protocol\"=\"\"\r\n\r\n"
                + at + "\\DefaultIcon]\r\n@=\"" + quoted("\"" + exe + "\",0") + "\"\r\n\r\n"
                + at + "\\shell\\open\\command]\r\n@=\"" + quoted(command(exe)) + "\"\r\n";
        Path f = temp();
        try {
            Files.write(f, ("\uFEFF" + text).getBytes(StandardCharsets.UTF_16LE));   // a file and not "reg add": any folder name comes through
            reg("import", f.toString());
        } finally {
            Files.deleteIfExists(f);
        }
        return state(read(key), exe);
    }

    /** Takes the entry away when it opens this copy (or one that is gone). @return the state afterwards */
    static synchronized String remove(String key, Path exe) throws IOException {
        String now = state(read(key), exe);
        if (!now.equals("here") && !now.equals("gone")) return now;
        reg("delete", "HKCU\\Software\\Classes\\" + key, "/f");
        return state(read(key), exe);
    }

    /** The entry's command; null = no entry; "" = an entry without one (not ours). */
    static String read(String key) throws IOException {
        if (reg("query", "HKCU\\Software\\Classes\\" + key) != 0) return null;
        Path f = temp();
        try {
            if (reg("export", "HKCU\\Software\\Classes\\" + key, f.toString(), "/y") != 0) return "";   // exported, not queried: the console's letters lose some folder names
            String s = new String(Files.readAllBytes(f), StandardCharsets.UTF_16LE);
            Matcher m = Pattern.compile("\\\\" + Pattern.quote(key) + "\\\\shell\\\\open\\\\command\\]\\r?\\n@=\"((?:[^\"\\\\]|\\\\.)*)\"", Pattern.CASE_INSENSITIVE).matcher(s);
            return m.find() ? m.group(1).replaceAll("\\\\(.)", "$1") : "";
        } finally {
            Files.deleteIfExists(f);
        }
    }

    private static String quoted(String s) { return s.replace("\\", "\\\\").replace("\"", "\\\""); }

    private static Path temp() throws IOException { return Files.createTempFile(Files.createDirectories(Release.dataDir()), "join-link", ".reg"); }

    private static int reg(String... args) throws IOException {
        String win = System.getenv("SystemRoot");
        List<String> cmd = new ArrayList<>(List.of(Path.of(win == null ? "C:\\Windows" : win, "System32", "reg.exe").toString()));
        cmd.addAll(List.of(args));
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        try {
            if (p.waitFor(15, TimeUnit.SECONDS)) return p.exitValue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        p.destroy();
        throw new IOException("reg.exe " + args[0] + " did not finish");
    }

    /**
     * Settings: GET /api/online/link = {"ok","state"}; POST {"on":true|false}. state: see state(), or "" where there is nothing to
     * switch (the Store and the Mac do it themselves; a run from the project has no program to open).
     */
    static String settings(Path root, Boolean on) throws IOException {
        if (root == null || !can()) return "";
        Path exe = root.resolve("Proliferate.exe");
        if (on == null) return state(read(keyName()), exe);
        if (on) {
            Files.deleteIfExists(offFile());
            return register(keyName(), exe, true);
        }
        Files.writeString(offFile(), "Join links were switched off in Settings.\n");
        return remove(keyName(), exe);
    }
}
