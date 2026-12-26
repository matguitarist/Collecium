# Collecium

A collection manager for games, then books, movies and coins: one app, native on Android, Mac and iPhone. No account,
no server. `docs/BRIEF.md` says what it is, `docs/STORIES.md` what's next, `docs/GLOSSARY.md` the names to use in
every string.

Shared rules for how every project is laid out and named:
@~/.claude/project-layout.md

## Layout

- `android/` Kotlin and Compose, `io.github.matguitarist.collecium` (`.debug`, test copy `.test` with `-PtestCopy`).
  `catalog/` reads LaunchBox's games into a small SQLite file on the phone; `scanning/` barcodes, their lookups and
  shop names; `backup/` the daily file, restoring and the CSV; `settings/` the theme, color and currency; `ui/` the screens. The camera is AndroidLib's `:barcode`.
- `App/` and `Packages/ColleciumKit`: the Mac and iPhone app, not started (M2).
- `shared/` cases the Kotlin and Swift sides are both held to. A rule that changes on one side changes here first.
- `design/mockups/` the look. Its covers and data are real, so git ignores them.

## Build and check

```zsh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH=/opt/homebrew/opt/openjdk@21/bin:$PATH
cd android && quiet ./gradlew -q :app:testDebugUnitTest && quiet ./gradlew -q :app:assembleDebug -PtestCopy
tools/snap-android.sh setup,home      # NIGHT=yes, LANG_TAG=fr; the phone must be unlocked
```

## Rules

- The catalog can always be built again and holds nothing of the person's: keep it out of backups and sync.
- Network only for the catalog, covers, barcode lookups and update checks, and nothing about the person in a request.
- No real collection, price or box art in the repo. Import samples in `shared/import/` are made up.
- Never scrape PriceCharting. No price data without its owner's permission.
