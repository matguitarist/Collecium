# Collecium

A collection manager for games, then books, movies and coins: one app, native on Android, Mac and iPhone. No account
needed, no server of ours: sync is a choice, in the person's own Google Drive or bucket. `docs/BRIEF.md` says what it is, `docs/STORIES.md` what's next, `docs/GLOSSARY.md` the names to use in
every string.

Shared rules for how every project is laid out and named:
@~/.claude/project-layout.md

## Layout

- `android/` Kotlin and Compose, `io.github.matguitarist.collecium` (`.debug`, test copy `.test` with `-PtestCopy`).
  `catalog/` reads LaunchBox's games into a small SQLite file on the phone; `scanning/` barcodes, their lookups and
  shop names; `books/` ISBNs, Open Library and the BnF, and a book's description from Open Library or Wikipedia; `movies/` disc names and Wikipedia; `backup/` the daily file, restoring and the CSV; `sync/` sync on AndroidLib's `:sync`; `settings/` the theme, color and currency; `ui/` the screens. The camera is AndroidLib's `:barcode`.
- `App/Mac` the Mac app, from `project.yml` (XcodeGen). `Packages/ColleciumKit` what it shares with the iPhone app to come: the library, backups, covers, sorting and search.
- `Icon/AppIcon.icon` the logo, for Icon Composer; Xcode compiles it, `tools/icon_review.sh` shows every look. Android's `ic_launcher_foreground.xml` is the same drawing: change both.
- `shared/` cases the Kotlin and Swift sides are both held to. A rule that changes on one side changes here first. `library/` is a library and a backup made on Android.
- `design/mockups/` the look. Its covers and data are real, so git ignores them.

## Build and check

```zsh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21 PATH=/opt/homebrew/opt/openjdk@21/bin:$PATH
cd android && quiet ./gradlew -q :app:testDebugUnitTest && quiet ./gradlew -q :app:assembleDebug -PtestCopy
tools/snap-android.sh setup,home      # NIGHT=yes, LANG_TAG=fr; the phone must be unlocked

./build.sh --open                     # Mac: "Collecium Debug", with its own library
tools/install.sh                      # the signed app in Applications, which may hold the owner's real library
swift test --package-path Packages/ColleciumKit --scratch-path ~/Library/Developer/Collecium/kit
tools/test-sync.sh                    # the Mac's sync and Android's, through a real bucket on this Mac
tools/selftest.sh; tools/snap.sh; tools/l10n-check.sh; tools/grid-lint.sh     # APP_LANG=fr
```

## Rules

- Ask before installing on the owner's phone, and never while Collecium is on screen: the black screens that needed a
  restart came after such installs. `INSTALL=yes tools/snap-android.sh` closes it first and keeps the phone's log.
- The catalog can always be built again and holds nothing of the person's: keep it out of backups and sync.
- Network only for the catalog, covers, barcode and book lookups and update checks, and nothing about the person in a request. Sync
  is the exception, only once the person turns it on, and only to their own Google Drive or bucket.
- How two collections become one is in `Merging.swift` and `Merging.kt`, held to `shared/sync.json`: change all three.
- No real collection, price or box art in the repo. Import samples in `shared/import/` are made up.
- Never scrape PriceCharting. No price data without its owner's permission.
