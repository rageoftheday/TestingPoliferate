# Build Proliferate yourself

Only needed if you want to change the code. To play, take the download (see the [README](../README.md)).

## What you need
- **Temurin JDK 17** (a JDK, not only a runtime): https://adoptium.net/temurin/releases/?version=17
- **Git**: https://git-scm.com/downloads
- About 3 GB of space and 8 GB of memory. On Windows a short folder such as `C:\Proliferate-source`: Forge has very long file names.

## Get it and build it
```
git clone https://github.com/cmiles7888/Proliferate.git C:\Proliferate-source
cd C:\Proliferate-source
java bridge/Launcher.java setup
```
(or double-click `setup.bat`). It downloads Maven and the exact Forge version in `engine/FORGE_COMMIT`, copies `engine/patches` over it, builds
both, and packs Forge's card files. The first time takes 5 to 20 minutes and ends with `SETUP DONE`.
`java bridge/Launcher.java check` says what is there and what is missing.

For an older version: `git checkout v0.3.8` (any released version has its tag) before `setup`.

## Start it
| Windows | Any system | |
|---|---|---|
| `app.bat` | `java bridge/Launcher.java app` | the app |
| `tester.bat` | `java bridge/Launcher.java tester --open-window true` | only the deck tester, in the browser |
| `window.bat`, `play.bat`, `client.bat` | `java bridge/Launcher.java live ...` / `client ...` | a bare game over the [protocol](PROTOCOL.md), in a plain page or the terminal |

Your deck lists go into `my-decks`, test reports into `results`.

## Make the download
- **Windows:** `powershell -ExecutionPolicy Bypass -File tools\package-app.ps1 -Zip` makes `dist\Proliferate-<version>-windows.zip` with its own Java.
  It checks the finished zip and stops when something in it is old. The Store package: `tools\package-store.ps1`.
- **Mac:** `tools/package-mac.sh`, on a Mac; see [MAC.md](MAC.md).

If you pass on your own version: its own name and logo, the credit line kept, your changes named, and your source shared too
([NOTICE.md](../NOTICE.md), [AGENTS.md](../AGENTS.md)). In `release.properties` put your own address or an empty `publicKey=`, or your copy will offer
its users the updates of the original.

## When something fails
- **"release version 17 not supported" or no compiler:** `java -version` shows another Java. Set `JAVA_HOME` to the JDK 17.
- **"Filename too long":** `git config --global core.longpaths true`, or a shorter folder.
- **The Forge download stops half-way:** delete `engine/forge` and run `setup` again.
- **"The Forge jar was built from older engine\patches":** run `setup` again after a change in `engine/patches`.
- **The port is in use:** another Proliferate is still running. Close it first.
