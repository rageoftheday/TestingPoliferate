// Proliferate bridge. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.3.8 (in one week nine people could not start the app, five had antivirus warnings; the box then said things like "CreateProcess
 * error=2" or "stopped while starting (exit code 1)"): puts the causes that can be told apart into plain words, with the next step.
 * Used only when the start has failed or cannot succeed; a cause it does not know stays with the old message (null here). It never
 * says "switch your antivirus off". What stops Proliferate.exe itself, before Java runs, can't be said from here.
 */
final class StartTrouble {
    private StartTrouble() {}

    /** Which copy this is: the way to put its files back differs. */
    enum Copy { ZIP, STORE, MAC }

    static Copy copy() { return Release.storeBuild() ? Copy.STORE : ProliferateMain.isMac() ? Copy.MAC : Copy.ZIP; }

    private static final String SORRY = "Proliferate could not start: ";
    private static final String DECKS_SAFE = "\n\nYour decks and settings are not in that folder; they stay as they are.";

    // ------------------------------------------------------------------ before the server starts

    /** The program's own files without which nothing can work: what to say when one is gone, else null. */
    static String missing(Path root, Path java, Copy copy) {
        for (Path p : List.of(root.resolve("app").resolve("forge.jar"), root.resolve("home").resolve("web").resolve("app").resolve("index.html"),
                root.resolve("home").resolve("forge-run").resolve("res"), java)) {
            if (!Files.exists(p)) return missingFile(root, p, copy);
        }
        return null;
    }

    private static String missingFile(Path root, Path file, Copy copy) {
        String name = file.startsWith(root) ? root.relativize(file).toString() : file.toString();
        String what = SORRY + "a part of the program is missing.\n(" + name + ")\n\n";
        if (openedInsideZip(root, copy)) return what + "It looks like it was opened inside the zip, without unpacking it first.\n\nWhat to do:\n"
                + "1. Close this message and the zip.\n2. Right-click the zip > Extract All..., into a folder such as C:\\Proliferate.\n"
                + "3. Open that folder and double-click Proliferate.exe there.";
        return what + "Either not everything was unpacked or installed, or a security program took the file away.\n\nWhat to do:\n"
                + "1. If your antivirus showed a warning and you got Proliferate from proliferatemtg.com, its GitHub page or the Microsoft Store: "
                + "open the antivirus' Quarantine (Avast calls it Virus Chest) and restore the file.\n"
                + "2. " + again(copy) + "\n3. If the file goes missing again, please tell us the antivirus' name and what its warning said." + DECKS_SAFE;
    }

    private static String again(Copy copy) {
        return switch (copy) {
            case STORE -> "Open Windows' Settings > Apps > Installed apps > Proliferate > Advanced options, and press Repair.";
            case MAC -> "Download Proliferate again from its website and put it into Applications in place of this one.";
            case ZIP -> "Download the zip again, right-click it > Extract All..., into a new folder such as C:\\Proliferate, and start it from there.";
        };
    }

    /** Windows, WinRAR and 7-Zip open a program inside an archive from a folder of these names in the temp folder. */
    static boolean openedInsideZip(Path root, Copy copy) {
        return copy == Copy.ZIP && Pattern.compile("(?i)[\\\\/](Temp\\d+_[^\\\\/]*\\.zip|[^\\\\/]*\\.zip\\.[0-9a-f]{3}|Rar\\$[^\\\\/]*|7z[OE][^\\\\/]*)([\\\\/]|$)").matcher(root.toString()).find();
    }

    // ------------------------------------------------------------------ Windows would not start the server program

    private static final Pattern CREATE = Pattern.compile("CreateProcess error=(\\d+)");

    /** The words for an error while starting the server program, or null when they are not known. */
    static String fromError(Throwable e, Path root, Path java, Copy copy) {
        for (int i = 0; e != null && i < 10; e = e.getCause(), i++) {
            Matcher m = CREATE.matcher(String.valueOf(e.getMessage()));
            if (m.find()) {
                String said = "\n\n(Windows' error " + m.group(1) + ", " + java + ")";
                switch (m.group(1)) {
                    case "2", "3": return Files.exists(java) ? null : missingFile(root, java, copy);
                    case "5": return SORRY + "Windows or a security program does not let it start its own Java.\n\n" + allow(copy) + said;
                    case "225", "226": return SORRY + "your antivirus took one of its files for a virus and stopped it.\n\n" + allow(copy) + said;
                    case "1260", "4551": return SORRY + "a Windows rule on this PC blocks programs it does not know.\n\n"
                            + (copy == Copy.STORE ? "On a PC from work or school, ask the person who looks after it."
                            : "What to do: install Proliferate from the Microsoft Store instead (free, the same app; your decks stay).\n"
                            + "On a PC from work or school, ask the person who looks after it.") + said;
                    case "206": return SORRY + "its folder is too deep, so the names of its files get too long for Windows.\n\n"
                            + "What to do: move the whole Proliferate folder to a short place such as C:\\Proliferate, and start it from there." + said;
                    case "8", "14", "1450", "1455": return memory() + said;
                    case "32": return SORRY + "another program is holding one of its files, often an antivirus that is still checking it.\n\n"
                            + "What to do: wait a minute, then start Proliferate again." + said;
                    case "193", "216": return SORRY + "its Java is damaged or does not fit this Windows (it needs 64-bit Windows 10 or 11).\n\nWhat to do: "
                            + again(copy) + said;
                    default: return null;
                }
            }
        }
        return null;
    }

    private static String allow(Copy copy) {
        return "What to do:\n1. Open your antivirus and look for the newest alert or its Quarantine (Avast calls it Virus Chest).\n"
                + "2. Only if you got Proliferate from proliferatemtg.com, its GitHub page or the Microsoft Store: restore the file and allow Proliferate there.\n"
                + "3. Start Proliferate again. If a file is gone: " + again(copy) + "\n"
                + "Please leave the antivirus itself on, and send its maker the file as a \"false positive\": that helps everybody.";
    }

    private static String memory() {
        return SORRY + "this PC has not enough free memory right now.\n\n"
                + "What to do:\n1. Close other programs (browsers with many tabs and games use the most), or restart the PC.\n2. Start Proliferate again.";
    }

    // ------------------------------------------------------------------ the server started and ended again

    /** The words for a server that ended while starting, from the end of its log, or null when it is none of the known causes. */
    static String fromLog(String log, int exit, Path root, Path java, Copy copy) {
        String gone = missing(root, java, copy);   // taken away while it was starting
        if (gone != null) return gone;
        if (exit == 3 || has(log, "Could not reserve enough space", "insufficient memory for the Java Runtime Environment", "OutOfMemoryError", "paging file is too small"))
            return memory();
        if (has(log, "There is not enough space on the disk", "No space left on device"))
            return SORRY + "the disk is full.\n\nWhat to do: free some space (about 1 GB is plenty), then start Proliferate again.";
        // only what ended it: such lines also come from things the server goes on without
        int at = log.lastIndexOf("Exception in thread \"main\"");
        String end = at < 0 ? "" : log.substring(at);
        if (has(end, "java.net.BindException"))
            return SORRY + "another program took the connection it uses on this PC, or a second Proliferate is starting.\n\n"
                    + "What to do: wait half a minute, then start Proliferate again. If it stays: restart the PC.";
        if (has(end, "java.nio.file.AccessDeniedException"))
            return SORRY + "it may not use one of its files.\n(" + after(end, "java.nio.file.AccessDeniedException") + ")\n\nWhat to do:\n"
                    + (copy == Copy.ZIP ? "1. Move the whole Proliferate folder to a plain place such as C:\\Proliferate (not Program Files), and start it from there.\n"
                    : "1. Restart the PC and start Proliferate again.\n")
                    + "2. If your antivirus or Windows showed a warning about Proliferate, allow it there.";
        if (has(log, "Could not find or load main class") || has(end, "NoClassDefFoundError", "ClassNotFoundException", "java.util.zip.ZipException", "ClassFormatError"))
            return SORRY + "a part of the program is damaged, for example because the download stopped early.\n\nWhat to do: " + again(copy) + DECKS_SAFE;
        return null;
    }

    private static boolean has(String text, String... any) {
        for (String s : any) if (text.contains(s)) return true;
        return false;
    }

    /** What the first line that names this error says after it. */
    private static String after(String text, String error) {
        String rest = text.substring(text.indexOf(error) + error.length()).replaceFirst("^[: ]+", "");
        return rest.lines().findFirst().orElse("").trim();
    }

    /** No Edge, no Chrome, and Windows could not open the address either: nothing would show at all. */
    static String noBrowser(String url) {
        return "Proliferate is running, but it could not open its window: no Microsoft Edge, Google Chrome or other browser answered.\n\n"
                + "What to do: install Microsoft Edge or Google Chrome, then start Proliferate again.\n"
                + "Or open a browser yourself now and go to this address on this PC:\n" + url;
    }
}
