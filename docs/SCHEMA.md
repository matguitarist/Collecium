# The library's schema

One SQLite file per device. The Kotlin (`data/Library.kt`) and Swift sides both follow this page: change it first.
The catalog is another file, made on each device, and is never synced or backed up.

Every table has `id` (UUID), `createdAt`, `updatedAt`, `deletedAt` (ISO 8601, UTC; `deletedAt` is empty until it's
deleted) and `importBatch` (the import that added it, so it can be undone).
Money is whole cents with an ISO 4217 currency. Empty means not known, never 0 or "?".

## item: what a thing is
| Column | Holds |
| --- | --- |
| kind | `game`, `console`, `accessory`, `book`, `movie` (later `coin`) |
| title | as the person or their import wrote it |
| platform | LaunchBox's name for it, or the import's when Collecium doesn't know it. A movie's is its format: `DVD`, `Blu-ray`, `4K Ultra HD`, `VHS`, `LaserDisc` |
| author, series | a book's, which has no platform; `author` is also who directed a movie; several authors are separated by commas, and the series ends with the book's number in it (since version 4) |
| pages | a book's, from its edition: only known with its ISBN (since version 5) |
| summary | what a book is about, in the language the app was in; from Wikipedia, its last line is the page's address, which has to be shown (since version 5) |
| country | where this edition was sold |
| year, developer, publisher, genres | facts; the catalog fills the empty ones. Genres are separated by `; `: a book's are the English names both apps translate |
| catalogId | LaunchBox's DatabaseID, empty until the game is found |
| cover | LaunchBox's file name for the front cover, kept beside the library and never synced; `openlibrary-<id>.jpg`, a book's from Open Library; `wikipedia-<page>.jpg`, a movie's, from that page of the English Wikipedia; or `photo-<uuid>.webp`, the person's own, which backups hold and sync carries |
| isLeft | 1 when the person said the catalog doesn't have it: still tried with each new catalog, no longer to review (since version 3) |

## copy: one you own, want, or sold
| Column | Holds |
| --- | --- |
| itemId | its item |
| status | `owned`, `wanted`, `sold` (since 2026-12-26: an app from before reads it as owned). One it doesn't know is read as `owned` |
| completeness | `loose`, `complete`, `new`, `digital`. A book is `new`, `complete` (shown as Used) or `digital` (E-book) |
| conditionItem, conditionBox, conditionManual, conditionOther | 1 to 5 |
| paidCents, soldCents, currency | both prices are in the one currency; `soldCents` counts once the copy is `sold` |
| addedOn | a day, `2026-12-25` |
| place, tags, notes | free text |
| importKey | the export's row, so the same file adds nothing twice |

## barcode: what a code on a box is (since version 2)
| Column | Holds |
| --- | --- |
| code | its digits, a UPC as 12; one row each |
| name | what the lookup service calls it; empty when it doesn't know |
| itemId | its item, once found or picked. A code with a row is never looked up again |
| isRefused | 1 when the person said the game found was wrong: it isn't guessed again |

## scan: boxes scanned on this device (since version 2, never synced)
code, state (`waiting`, `added`, `owned`, `wanted`, `bought`, `review`), itemId, copyId. Settled ones go at the next scanning session.

## lookup: books asked about on this device (since version 5, never synced or backed up)
itemId, askedAt. A book that lacks something is asked about again a month later, or once its title, author or cover changes. When the person looks up all the books, the ones not asked about since then are left to do; that moment is a setting, `booksAskedAt`.

## value: what an item is worth
itemId, completeness, cents, currency, source (`import`, `typed`), asOf (a day). A new value is a new row: the old ones are the history.

## Sync

`item`, `copy`, `value` and `barcode` are synced, field by field, without `id`, `deletedAt` and `importBatch`. A deleted row
is sent as deleted, and stays here with its `deletedAt`. A barcode's record is named by its code, so two devices that scan
one box agree: `barcode/012345678905`. A new column is synced once it's in the lists of `Merging.swift` and `Merging.kt`,
with a case in `shared/sync.json`. `scan` stays on its device.
