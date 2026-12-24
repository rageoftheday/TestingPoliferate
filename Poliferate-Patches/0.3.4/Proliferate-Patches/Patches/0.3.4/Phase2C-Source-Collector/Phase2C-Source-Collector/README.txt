Phase 2C Source Collector - Proliferate 0.3.4

1. Extract this ZIP anywhere under D:\Poliferate-Patches\0.3.4.
2. Open PowerShell 5.1 in the extracted directory.
3. Run: .\COLLECT-PHASE2C.bat
4. Upload the resulting Phase2C-Source.zip in ChatGPT.

Optionally pass a different Proliferate-main source directory in quotes.
The BAT reads and copies selected Java sources only; it never modifies your working source or installed game.
It intentionally does not collect deck lists, configuration secrets, personal data, or game logs.
It may omit GUI classes whose filenames do not indicate combat damage; those can be requested later.
Do not run APPLY or ROLLBACK for this collector; it performs no installation.
