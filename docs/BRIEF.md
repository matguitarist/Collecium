# Collecium

A free, open source app to keep track of the things you collect (video games first, then books, movies and coins), for a collector who wants it on their own devices.

Name: "collection" with the ending of a chemical element, like calcium. Chosen by the owner, 2026-12-25; no app called just "Collecium" found on the App Store, Google Play or GitHub that day.

## Replaces
GAMEYE, which has the right features under a crowded screen, covers games only, and is not open source.

## Main jobs
1. **Add**: scan a shelf, barcode after barcode, or import a GAMEYE export.
2. **Check in a store**: "do I already own this?", answered in two seconds, offline.
3. **Look after it**: browse the covers, and know what each copy cost, its condition, and what it is worth.

## Data
Every record has a UUID, `createdAt`, `updatedAt` and `deletedAt`, so sync needs no migration. Money is integer cents with a currency.
- **Item** (what the catalog knows): kind (game, console, accessory, book, movie, coin), title, platform or format, edition, region, year, makers, genres, summary, cover, barcodes, source ids, extra fields per kind
- **Copy** (one you own or want): item, status (owned, wanted, sold), completeness (loose, complete, new, digital), condition of each part, price paid, date, place, tags, notes
- **Value**: item, completeness, amount, source (import, typed), date
- **Photo**: copy, file

## Platforms
One app on three systems, with the same words, pages and data, and each system's own controls. Chosen by the owner, 2026-12-25.
1. **Android** (`android/`): Kotlin, Compose, Material 3. `io.github.matguitarist.collecium`
2. **Mac and iPhone** (`App/`, one Xcode project from `project.yml`, like Slipway): Swift 6, SwiftUI, GRDB, with their shared logic in `Packages/ColleciumKit`
3. Later: iPad, Windows and Linux (C#, Avalonia)

`docs/SCHEMA.md` and the case files in `shared/` keep the Swift and Kotlin sides in agreement.

**Pictures.** Each system keeps the format it writes best: WebP on Android (AndroidLib's `PictureStyle.Cover`), HEIC on the Mac and iPhone (PictureKit's `.cover`), 1200 px at most. Android reads HEIC but needs the phone's own HEVC encoder to write it, and Slipway met Mac-made HEIC files that Android showed blank. On 20 real covers: 28.3 MB as downloaded, 4.6 MB in HEIC, 3.3 MB in WebP, each at its encoder's quality 80 (the scales differ, so this is not a contest). Covers are never synced: each device fetches its own. Photos are, in the format they were made in, and both sides read both.

## Shape
Phones: three destinations (Collection, Scan, Wishlist). Mac: a window with a sidebar, the collection, and an inspector for the selected copy. Local SQLite, works offline, no account needed. Sync is a choice: with the person's Google account, in a hidden folder of their Drive, or in a bucket of their own with a passphrase. No server of ours. *(decided by the owner, 2026-12-26)*

## Reused
- Attic: the LaunchBox catalog reader, ported to Kotlin for the phone
- BenchLog: barcode rules and lookup, backups
- Slipway: sync, now SyncKit and AndroidLib's `:sync`
- Tome: book lookup
- AndroidLib and the Mac kits. A barcode scanner module is new, and goes in AndroidLib.

## System hooks
Camera, opening a .csv from the share sheet or Finder, widget and tile later. Network only for the catalog, covers, barcode lookups and update checks. A lookup sends the barcode or the title, nothing else.

## Reference
GAMEYE, from its store screenshots. See `docs/research/market.md`.

## Look
Native first: the system's own light and dark colors, fonts, bars and controls. Mockups: `design/mockups/` (`mac.png`, `phones.png`; `first-look.png` is an earlier cardboard version, not used).

| | Mac | iPhone | Android |
| --- | --- | --- | --- |
| Moving around | sidebar with the platforms | tab bar, search beside it | navigation bar |
| A copy | inspector | pushed page, grouped list | screen, Material card |
| Covers or spines | toolbar control | toolbar button | top bar button |
| Bars | Liquid Glass | Liquid Glass | Material 3, neutral surfaces set by hand so nothing turns lavender |
| Font | SF | SF | Roboto |

The same everywhere, and what makes it Collecium:
- **Element tiles**: every platform has two letters, a color and a count (Sw 58, Ga 3). They filter on phones and sit in the sidebar on the Mac. A screen reader says the full name.
- **Covers** aligned at the bottom, their real shapes kept, nothing printed over them. Under each: the title and one line.
- **Spines**: the collection as a shelf, each spine in its platform's color and its cover's color.
- **The price sticker**: the value on a copy's page, dark text on orange (`#FF5B1F`, dark `#FF6A2E`). Nowhere else.
- **Sealed copies** have a light plastic shine; it goes when the copy is opened.
- **Accent**: orange, as text and icons `#B83A00` in light, `#FF9366` (Apple) and `#FFB59A` (Android) in dark. The person can choose another: Slipway's blue, teal, green, plum, rose and graphite, with the same values, or Android's own from the wallpaper. The price sticker stays orange.
- **Logo**: an orange tile, "Co", 27 (cobalt's number) and a barcode along the bottom.
- English and French from the first screen.
## Accepted gaps
Things GAMEYE does that version one doesn't: live prices, price history charts, scanning loose cartridges, critic scores, play status.

## Not in version one
1. Books, movies and coins (M4 and M5; the data model is ready for them)
2. Live prices: PriceCharting forbids it without a licence
3. Accounts, public profiles, sharing, a hosted service

Licence: MIT, like BenchLog, Tome and Attic. *(decided by the agent)*
