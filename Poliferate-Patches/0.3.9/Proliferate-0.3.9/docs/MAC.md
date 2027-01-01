# Proliferate on the Mac

Started 2026-12-20. One app, `Proliferate.app`, for Apple silicon and Intel Macs (macOS 11 or later), shipped as
`Proliferate-<version>-mac.dmg`.

## How it is built

`tools/package-mac.sh` (runs on a Mac):

- the same `bridge.jar` / `forge.jar` / web pages / card database as the Windows build (same leave-outs, same public
  switches: `online=on`, `flavour=public`, `store=off`);
- two jlink'd Java 17 runtimes inside the app, `runtime-arm64` and `runtime-x64` (jlink links the Intel one from the
  Intel JDK's jmods, so one Apple silicon runner builds both);
- `Contents/MacOS/Proliferate` is a small script (`tools/mac/launcher.sh`) that picks the runtime for this Mac and
  starts `mtgar.bridge.ProliferateMain`; `tools/mac/Info.plist`; the icon is `tools/mac/Proliferate-1024.png`
  (made from `docs/brand/proliferate-icon-1024.png` on Apple's icon grid);
- every Mach-O file and then the app are signed: ad-hoc by default (no Apple account), or with a Developer ID (below);
- a compressed `.dmg` with the app and an Applications shortcut.


## What is different on the Mac (code)

- `ProliferateMain`: app window in Chrome, Edge, Brave or Chromium (`/Applications` or `~/Applications`), else Safari
  or the default browser (`open`). The window profile, logs and a copy of the card data (Forge runs from it, as in the
  Store build) live in `~/Library/Application Support/Proliferate`: nothing inside `Proliferate.app` is ever written
  (that would break its seal). Chromium's `SingletonLock` link marks the profile in use. Chrome on the Mac keeps
  running after its last window closes, so the server is not held by the profile lock: it ends when the page stops
  asking (the usual 150 s), and the launcher then ends the app window's browser process. The Dock: clicking
  Proliferate again opens the window again; Quit in the Dock quits the app. "Open the log folder" opens Finder.
- Server: Finder for "Open folder", the default browser for outside links, no Dock icon of its own;
  `/api/status` has `"os":"mac"` and the page gets `html.mac` (Mac wording, e.g. Reduced motion follows "your Mac").
- Updates: the Mac app checks `latest.json` like the zip (signature checked) and, when a newer version exists,
  Settings offers **Get <version>**, which opens `https://proliferatemtg.com/download/`. It does not replace itself
  (an app bundle changed in place fails macOS's checks). `latest.json` itself is unchanged (it still describes the
  Windows zip the Windows updater installs); the Mac only reads its version.
- Option+1..7 switch screens on Mac keyboards (the key code is used, Option+1 types "¡").
- A friend's link (`proliferate://join/<CODE>`, 0.3.6): `Info.plist` names the address, macOS hands it to the launcher as an event
  (`ProliferateMain.macDock`, `Desktop.setOpenURIHandler`), which opens a window on the join screen. **Does not work yet** (tried on GitHub's Mac,
  Dec 25, 2026: no window opened; perhaps because Java's main bundle is its runtime folder, not the app). So join.html and seek.html
  copy the link for the app's Join there, in place of opening it.
  What a real fix needs: macOS sends the address as an Apple event to the program in `Contents/MacOS`. Ours is a shell script that becomes `runtime-*/bin/java`, which macOS does not take for Proliferate.app.
  So `Contents/MacOS/Proliferate` has to be a real program: jpackage's launcher (starts Java inside its own process; then `setOpenURIHandler` can work as it is), or a few lines of Swift that take the event
  and start Java with the address as its one argument (`JoinLink.code(args)` reads that already). For both chips (`lipo`), signed again, and tried on a real Mac. About a day; it changes how the app starts, so it needs the whole Mac test. To check once it works: the app running and not running (then Home and the join screen both open), and Safari as the asking browser.
- Decks: `~/Documents/Proliferate` (macOS asks once whether Proliferate may use the Documents folder).

## Rosetta

The main program is a script, and macOS may run a script as an Intel program on Apple silicon. Then a Mac without Rosetta is
asked to install it, and the first Chrome window is slow. `LSArchitecturePriority` in Info.plist asks for the Apple half, the
app starts its browser with `arch -arm64 -x86_64`, and `launcher.log` says `translated 0` (native) or `translated 1`
(Rosetta).

## Terminal install (tools/mac/install.sh)

Attached to each release as `install.sh`:
`curl -fsSL https://github.com/cmiles7888/Proliferate/releases/latest/download/install.sh | bash`.
It reads `latest.json`'s `"mac"` entry (`tools/release/ReleaseTool.java --mac`, signed like the zip: version + the
.dmg's SHA-256), downloads the `.dmg`, checks its SHA-256, copies the app to `/Applications` (or `~/Applications`),
signs the copy ad-hoc and opens it. Files fetched by curl carry no quarantine flag, so there is no Open Anyway step.

## Signing later (Developer ID, $99/year)

No Apple Developer account for now. The app ships ad-hoc signed; the hooks below stay
so it can be switched on later.

Without a Developer ID the app is ad-hoc signed: macOS shows "can't check it" once, and the user allows it in
System Settings > Privacy & Security > Open Anyway. With one, the same build is signed and notarized and opens
without that step. `tools/package-mac.sh` already does it when these are set:

- `MAC_SIGN_IDENTITY` = `Developer ID Application: <Name> (<TEAMID>)`, with the certificate imported into the
  runner's keychain first (e.g. a base64 `.p12` secret + `security import`);
- `MAC_NOTARY_APPLE_ID` + `MAC_NOTARY_PASSWORD` (an app-specific password) + `MAC_NOTARY_TEAM_ID`, or a
  `MAC_NOTARY_PROFILE` stored with `xcrun notarytool store-credentials`.

The script then signs with the hardened runtime and `tools/mac/entitlements.plist` (what a Java runtime needs), signs
the `.dmg`, submits it to Apple's notary service and staples the ticket. Still to check on the first notarized run:
native libraries packed inside `forge.jar` (Apple's notary looks inside jars) may need to be signed or left out.
