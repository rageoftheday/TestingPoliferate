# Proliferate

A free app for **Windows and Mac**: play Magic: The Gathering **Commander** (and other formats) against AI opponents or
with friends online, build decks and test them. The rules and the AI are [Forge](https://github.com/Card-Forge/forge)
(GPL-3.0). Proliferate adds its own table, Deck Builder, Deck Lab and collection on top of Tyler Domingue's original bridge
between Forge and a web table. Website: [proliferatemtg.com](https://proliferatemtg.com/)

**Proliferate is a free, unofficial fan project. It is not approved or endorsed by Wizards of the Coast.
Portions of the materials used are property of Wizards of the Coast. ©Wizards of the Coast LLC.**
It is free: no ads, no paid features, no account. Supporting it is optional and never unlocks anything.

![The game table](docs/pictures/game.jpg)
![Play with friends from one link](docs/pictures/friends.jpg)
![A finished deck in the Deck Builder](docs/pictures/deck-builder.jpg)
![My Collection](docs/pictures/collection.jpg)

## Download and run

**Windows 10/11 (64-bit):** get it free from the [Microsoft Store](https://apps.microsoft.com/detail/9PHPQQ023R9X). It
updates itself.

**Mac (macOS 11 or later):** see [Download and run (Mac)](#download-and-run-mac-macos-11-or-later) below.

**Windows without the Store (portable ZIP):**

1. Download `Proliferate-<version>-windows.zip` from the **Releases** page (about 120 MB; 210 MB unpacked).
2. Right-click the zip > **Extract All...** into a plain folder of its own, such as `C:\Proliferate` (not
   `C:\Program Files`: the app updates itself in place and cannot do that in a read-only folder). Windows cannot start it from
   a folder whose name has a semicolon (`;`), or letters your Windows language does not use (inside some user folders).
3. Double-click `Proliferate.exe`. The first start reads the card database (up to a minute); later starts are faster.

Updating by hand? Close every Proliferate window, wait half a minute, then unzip the new version to the same place as
before and let Windows replace the files. If you had added new cards, install them once more (Settings > Card updates).

**"Windows protected your PC" / SmartScreen.** The portable ZIP is not code-signed (signing certificates cost money
each year), so Windows may show a blue warning for a new download. Click **More info**, check that the file is
`Proliferate.exe`, then **Run anyway**. Some antivirus programs also scan the bundled Java for a while on the first
start. Every release zip is listed with its SHA-256 in `latest.json` and signed (see [SECURITY.md](SECURITY.md)); only
download it from this repository's Releases page.

It needs no Java install (Java is bundled) and uses Microsoft Edge (built into Windows) or Google Chrome for its window;
without either it opens in your default browser (then music starts after your first click).
Memory: 8 GB of RAM recommended; it adapts to 4 GB machines (Forge needs about 1-1.5 GB while playing).

Your decks and results live in `Documents\Proliferate` and are never touched by updates. Logs: `home\logs` in the
app folder (or `%LOCALAPPDATA%\Proliferate\logs` if the app folder is read-only). If the app cannot start, it shows a
message with the log file's location.

## Download and run (Mac, macOS 11 or later)

One app for Apple silicon and Intel Macs.

1. Download `Proliferate-<version>-mac.dmg` from the **Releases** page.
2. Open it and drag **Proliferate** into **Applications**.
3. Open Proliferate. The first time, macOS checks apps that come from outside the App Store: if it says it can't
   check Proliferate, press **Done**, then open **System Settings > Privacy & Security** and press **Open Anyway**
   next to Proliferate. You only do this once. (On macOS 14 or older, right-click > **Open** works too.)

Or install it from Terminal in one line (no Open Anyway step; it checks the download's SHA-256 first, and you can
read [the script](tools/mac/install.sh) before running it):

```
curl -fsSL https://github.com/cmiles7888/Proliferate/releases/latest/download/install.sh | bash
```

The window uses Google Chrome or Microsoft Edge if one is installed (Brave works too), otherwise Safari. Your decks
and results live in `Documents/Proliferate`; app data and logs in `~/Library/Application Support/Proliferate`.
Settings > App updates tells you when a new version is out (download it the same way; your decks are kept).
More: [docs/MAC.md](docs/MAC.md).

## Features

- Play Commander with up to three AI opponents, and other formats (Brawl, Oathbreaker, Planechase, Archenemy, Team, constructed)
  against Forge's AI, with undo, auto-pay, smart stops and a full game log.
- **Deck Lab**: import a list (Moxfield, Archidekt, MTGO, Arena or plain names), check it, estimate its bracket, see a
  "real" mana curve, run hundreds of AI games and read the results.
- **Play with friends** online, free: one link or room code, friends without the app join in a browser, own decks, chat, AI
  opponents in empty seats. See [docs/MULTIPLAYER.md](docs/MULTIPLAYER.md).
  Phone, web and Linux versions are on the list too. No dates.
- Friends list, open tables you can find, and invite links that open the app (Windows).
- **Deck Builder**: help choosing a commander, from your own cards or any budget, brackets 2 to 4, exact numbers if you want
  them, shopping list for TCGplayer or Card Kingdom.
- **My Collection**: import from other apps' lists or CSV.
- **Card art**: pick any printing; lists keep the versions they name.
- **Your numbers**: what your finished games add up to.
- Automatic updates (signed) and new card scripts from Forge.
- Player guide: [docs/PROLIFERATE-GUIDE.md](docs/PROLIFERATE-GUIDE.md).

## Privacy

No account, no ads, no tracking. The relay for online rooms counts how much it is used, as daily totals and never per person. Details: [PRIVACY.md](PRIVACY.md). In short, the app connects to:
Scryfall (card images and, in the Deck Lab, prices), GitHub (checking for app and card updates), Commander Spellbook
and Scryfall data (only when you switch on online deck insights), and our relay or your friends' computers (when you
open Play with friends, at the start once somebody is in your friends list, and, only after you switch on "Tell me when a
game opens", while the app is open: no name is sent, the relay sees only your internet address). Everything else,
your collection included, stays on your computer.

## Reporting bugs

Open an issue on this repository's **Issues** page (there is a bug-report template). Please include what you did,
what happened, your Proliferate version (Settings) and the log file `home\logs\server.log` (after a crash and a
restart, also `server.previous.log`; they contain your deck and card names but no personal data; remove anything you
don't want to share). Security problems: see
[SECURITY.md](SECURITY.md), please don't post them publicly.

## Credits

- **Original Proliferate by Smiles.** Copyright (C) 2026 Smiles; credits and the attribution term in [NOTICE.md](NOTICE.md).
- [Forge](https://github.com/Card-Forge/forge) and its contributors: the rules engine and AI (GPL-3.0).
- **RageOfAbyss:** ideas and findings for smarter AI opponents, from their own GPL-3.0 work on Proliferate's AI.
- **julianneil:** found a graphics memory leak while bringing the app to a tablet.
- **Tyler Domingue:** the original bridge between Forge and a web table, Copyright (C) 2026, GPL-3.0-or-later, used and
  extended with permission.
- [Scryfall](https://scryfall.com): card images and data (loaded at runtime, never bundled). Proliferate is not
  produced by or endorsed by Scryfall.
- [Commander Spellbook](https://commanderspellbook.com): combo data for the optional deck insights.
- Sound effects: CC0 recordings by Kenney and Freesound contributors ([tools/audio/SOURCES.md](tools/audio/SOURCES.md));
  music composed procedurally for this project.
- Bundled libraries and their licences: [tools/release/THIRD-PARTY-NOTICES.txt](tools/release/THIRD-PARTY-NOTICES.txt).

## License
GPL-3.0-or-later (see `LICENSE`). Forge is GPL-3.0 and the bridge links Forge's Java classes directly, so the whole
app is GPL-3.0; this repository is its complete source (the Forge engine is fetched at the commit in
`engine/FORGE_COMMIT`). Additional terms (GPL section 7, in [NOTICE.md](NOTICE.md)): copies and modified versions keep
the attribution "Original Proliferate by Smiles", say that they were changed, and use their own name and logo.

## Building on Proliferate
You're welcome to. Smarter AI, a tablet version, a fix for a card you love: that's how this gets better.

- **Want it in the app?** Open an issue or a pull request here, or come to the [Discord](https://discord.gg/Yka6ZMcmhU).
  Work that ends up in the app is credited by name.
- **Want your own version?** Give it its own name and logo, keep the line "Original Proliferate by Smiles" in the credits
  and in NOTICE.md, say what you changed, and share your source code under the GPL too.
- **Please don't** change the name and the colors and call it your own work. The licence doesn't allow that.

## For developers
[Forge](https://github.com/Card-Forge/forge) (rules engine and AI) → the bridge (`bridge/src/`, Java) → the app's pages (`bridge/web/app/`).

| Folder | What |
|---|---|
| `bridge/src/`, `bridge/Launcher.java` | the program around Forge, and the launcher that builds and starts it |
| `bridge/web/app/` | the app's pages: table, Deck Builder, Deck Lab, collection, Play with friends |
| `engine/patches/`, `engine/FORGE_COMMIT` | our changes to Forge ([what and why](engine/patches/README.md)) and the exact Forge version they belong to |
| `tools/` | packaging for Windows, Mac and the Store, signing, card and sound tools, the relay for a server of your own |
| `docs/` | how the pieces talk: [PROTOCOL.md](docs/PROTOCOL.md), [APP-API.md](docs/APP-API.md), [MULTIPLAYER.md](docs/MULTIPLAYER.md) |

This repository has the complete source of every released version, one entry for each.

**Build it yourself** (Windows, Mac or Linux; needs Git and a JDK 17):
```
java bridge/Launcher.java setup     # once: gets Maven and Forge, applies engine/patches, builds
java bridge/Launcher.java app       # starts the app
```
Step by step, and how to make the download: [docs/PC-SETUP.md](docs/PC-SETUP.md).
The version is in `version.txt`; where the app looks for updates is in `release.properties`.
