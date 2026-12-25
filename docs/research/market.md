# Collection managers

Research for Collecium. Done 2026-12-25.
[V] verified in a source or by a test, [K] from knowledge, [U] unverified, test first.

Question: is there room for a free, open source collection manager for games, books, movies and coins, and what must version one do?

## Findings

- Open source managers that cover several media exist, but the active ones are web apps that need a server: DVinyl (MIT, 339 stars) [V](https://github.com/Kyonew/DVinyl), Koillection (MIT, 1,373 stars) [V](https://github.com/benjaminjonard/koillection), Hardcopy (two weeks old, no licence shown) [V](https://github.com/Breezyslasher/Hardcopy).
- The desktop ones have no full phone app. Data Crow's phone app is a reader [V](https://datacrow.org/2026/06/10/data-crow-5-1-2-your-collection-now-in-your-pocket/); GCstar has a viewer and separate scanner apps [U]; Tellico has none [V](https://mail.kde.org/pipermail/tellico-users/2026-April/002152.html).
- No open source Android app for this turned up in two searches. That is not proof there is none [U].
- DVinyl's README lists market values for records, cards and board games, not video games [V](https://github.com/Kyonew/DVinyl).
- PriceCharting's API and CSV are "licensed for internal use only"; showing the prices in an app used by others needs a commercial licence and written permission [V](https://www.pricecharting.com/api-documentation). About $49 a month for access, from second-hand sources [U].
- eBay gives production access to its Buy APIs only after an application, with no guarantee [V](https://developer.ebay.com/api-docs/buy/static/buy-requirements.html).
- LaunchBox's Metadata.zip (112 MB, 531 MB of XML inside, 194,253 games) needs no key. In a real 71-row GameEye export, 59 of 62 games matched by title and platform alone, and all 59 have a front cover [V] (tested 2026-12-25). With two more rules (keep the words in square brackets, read a slash as "and") all 62 matched [V]; two download-only games have no front cover [V].
- LaunchBox publishes no licence for that data. A forum post of about 10 years ago says any application may use it [U]. Attic already reads it.
- UPCitemdb knew 4 Switch games and 2 movies out of the 6 searches it answered; a seventh was refused as too fast [V] (tested 2026-12-25). Free use is 100 lookups a day (BenchLog's notes).
- TMDB is free for non-commercial use with a key, and its data may not be cached longer than 6 months [V](https://www.themoviedb.org/api-terms-of-use). It has no barcode lookup [U].
- Numista's free plan is 2,000 requests a month [V](https://en.numista.com/api/pricing.php). Whether each person can bring a key is not confirmed [U].
- IGDB is free for non-commercial use but needs a client secret, which an open source app can't ship [V](https://api-docs.igdb.com/).

## Likes and dislikes

GAMEYE has many reviews. For the others only their own pages and comparison sites were read, so their rows are thin.

| App | People like | People dislike | Sources |
| --- | --- | --- | --- |
| GAMEYE | Free; easy to navigate; scanning; value at a glance; detailed records | Can't log duplicate copies; hard to add a game its database lacks; some items have no price; report page with empty space after an update | [Play](https://play.google.com/store/apps/details?id=com.hairyharri.gameye), [reviews](https://justuseapp.com/en/app/1105342771/gameye/reviews) |
| DVinyl | Virtual shelves; custom types; imports | Needs a server | [README](https://github.com/Kyonew/DVinyl) |
| Koillection | Any kind of collection | Needs a server; no barcode scanning [U] | [repo](https://github.com/benjaminjonard/koillection) |
| Data Crow, GCstar, Tellico | Many media; coins in Tellico and GCstar | No full phone app | [comparison](https://appmus.com/vs/tellico-vs-data-crow) |

Patterns: scanning and seeing a value are expected. What nobody open source offers together is a native phone app, no server, and game values.

GAMEYE's store screenshots put a region flag, a console icon, a score, a condition and a price on every cover. The app itself was not walked through.

## Feature matrix

| Feature | GAMEYE | DVinyl | Data Crow | Version one? |
| --- | --- | --- | --- | --- |
| Native phone app, works offline | yes | no | reader | yes (S-003) |
| No server | yes | no | yes | yes |
| Import from GAMEYE | export only | CSV | [U] | yes (S-002) |
| Barcode scanning | yes | yes | yes | yes (S-005) |
| Scan loose cartridges | yes | no | no | no, Later |
| "Do I own this?" in a store | search | [U] | reader | yes (S-008) |
| Several copies of one game | disliked | yes | [U] | yes (S-007) |
| Add what the catalog lacks | hard | yes | yes | yes (S-006) |
| Completeness and condition per part | yes | [U] | custom fields | yes (S-007) |
| Price paid and value | yes | not for games | [U] | yes (S-004, S-018) |
| Live prices | yes | not for games | no | no (S-020 waits on permission) |
| Books, movies | guides only | yes | yes | M4 |
| Coins | no | custom type | [U] | M5 |

## Decisions

1. Android first, then the Mac and the iPhone from one Swift code base: scanning is the core action and needs a phone.
2. Games, consoles and accessories first; the data model holds every kind from day one.
3. The LaunchBox catalog is the first game source, built on the device, never redistributed, because it needs no key and matched all 62 games. Planned test: S-001 on a Pixel.
4. Barcodes are looked up from a paced queue and remembered locally, because the free service limits both speed and count. Planned test: S-005.
5. An item and a copy are separate records, because GAMEYE's users miss duplicates.
6. Values come from the import and from the person; no price is ever scraped, because PriceCharting's terms forbid it.
7. Scanning uses CameraX with an open source decoder, not Google's one-shot scanner, so scans can follow one another and the app can go on F-Droid. Planned test: S-005.

## Open questions

- [U] May an open source app read Metadata.zip and its images? Ask LaunchBox before the first public release (S-027).
- [U] Would PriceCharting allow a person's own token in an open source app? Ask (S-020).
- [U] Can a phone build the catalog in reasonable time and memory? S-001 measures it.
- [U] Does UPCitemdb cover Québec and European editions? S-005 records hits and misses.
