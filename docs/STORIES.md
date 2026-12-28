# Collecium: user stories

See `BRIEF.md` for the app and `GLOSSARY.md` for its words. Screen names are snapshot pages.
`[unit]` unit test, `[self]` self-test in the app, `[snap]` snapshot looked at, `[live]` real device or service, `[manual]` done by a person.
Stories from M2 on get their `UX:` block when their milestone starts.

## M1 Your games on the phone (0.1.0, Android)

### S-001 Get the game catalog
As the user, I pick my platforms once and the phone downloads the game catalog, so titles and covers are found without an account or a key.
Screens: catalog-setup, settings-catalog
Acceptance:
- [unit] The reader streams Metadata.xml, keeps only the chosen platforms, and never holds the whole file in memory.
- [unit] A stopped or failed build leaves the previous catalog in place.
- [live] On a Pixel, the catalog for 9 platforms builds in the background in under 5 minutes; the time, peak memory and size are written in this story.
- [snap] One choice takes everything LaunchBox has; the other is a list of platforms, with a "Select all" per maker.
- [live] Adding a platform later rebuilds the catalog without touching the collection.
- [snap] Setup shows the platforms, the download size, and progress in words.
UX:
- Flow: second step of the setup (S-031) → everything, or choose platforms (or skip) → Download → browse while it builds → a line says it is ready
- Surface: a full screen at first launch; later a page in Settings
- States: no network "Connect to Wi-Fi to download the catalog."; mobile data asks first and gives the size; not enough space says how much is needed
- Words: "Get the game catalog" / « Obtenez le catalogue de jeux », "Everything" / « Tout », "Only my platforms" / « Seulement mes plateformes », "Download catalog" / « Télécharger le catalogue », "Skip for now" / « Plus tard »
- Access: platforms are checkboxes with names, 48 dp rows; progress is announced at start and end
Notes: the riskiest story, so it comes first. If a phone can't build it well, the Mac builds it and the phone uses TheGamesDB with the person's key.
Measured 2026-12-25 on a Pixel 10 Pro XL, asleep, on Wi-Fi: everything is 194,253 games and 122 MB, downloaded in 1 to 5 s and built in about a minute (29 s in one run with the phone awake); peak memory 279 MB (PSS). The file is the same 112 MB whatever is chosen, so one platform can't be downloaded alone. A build killed halfway left the catalog before it in place. The first try, as a plain background job, was stopped by Android one minute after the phone slept: it runs as a foreground service now. Regular expressions in the title keys took 250 MB outside the heap: they are plain loops now.
Status: in progress. Left: snapshots of the platform list and of the progress, and one build after adding a platform.

### S-031 Set up what I collect
As the user, I say what I collect at the first launch, and I'm led through what that needs: its catalog, then what I already have.
Screens: setup, setup1, setup2
Depends: S-001, S-002
Acceptance:
- [snap] First step: the types (video games, books, movies, coins). One that isn't built yet is shown as "Coming later" and can't be chosen.
- [unit] Each type brings its own steps; a type added to the app adds its catalog and imports without changing the others.
- [snap] Last step: import from another app, or start empty.
- [self] Every step can be passed, and Back goes to the one before with its choices kept.
- [self] The import can be done while the catalog is still building: titles come in at once, covers when it's ready.
- [self] A type can be added later from the collection.
UX:
- Flow: first launch → types → game catalog → import → collection
- Surface: full screens, one job each, with the buttons along the bottom
- Words: "What do you collect?" / « Que collectionnez-vous ? », "Coming later" / « À venir », "Start empty" / « Commencer à vide »
- Access: "Step 1 of 3" is read with the page; types are checkboxes
Result (2026-12-26): "New collection" / « Nouvelle collection » is in the menu, on the empty page and in Settings. The new one gets its page at once, with Scan and Add by title, and can be removed while it's empty. By taps on the Pixel, on sample data: started, removed, started again, a first movie added.
On the Mac the same day: New Collection is in the File menu, at the bottom of the sidebar and on the empty page. 14 self-test checks, and the searches tried on the real Open Library and Wikipedia.
The steps have their unit test (2026-12-26).
Status: in progress. Left: real taps through the setup.

### S-002 Import a GAMEYE export
As the user, I open my GAMEYE .csv and my collection appears with covers, prices paid and values.
Screens: import-preview, import-review, import-done
Depends: S-001
Acceptance:
- [unit] Reads decimals with a comma or a point in the same file, and the extra empty column each row has after the header.
- [unit] `-1.0`, `?` and `Missing Field` mean "not known". A price paid of 0.0 is also "not known", since GAMEYE writes it when nothing was entered.
- [unit] A word in the YourPrice column doesn't break the row.
- [unit] Dates in French and English month names (`23 juill. 2024`) become dates.
- [unit] New, CIB, CIB+, Loose and Dématérialisé map to a completeness; Wishlist rows become wanted copies; Loose, CIB and New prices become three values dated from the file.
- [unit] Titles match without "The", accents or punctuation; `[Complete Edition]` equals `: Complete Edition`, and `/` equals "and".
- [unit] Importing the same file twice adds nothing.
- [live] On the owner's export, all 62 games match with no help (they did in a test on 2026-12-25), and a game the catalog doesn't know is counted above the covers. Consoles and accessories aren't in the catalog and show their platform's tile. The file stays out of the repo.
UX:
- Flow: Settings › Import, or open the .csv with Collecium → preview with counts and currency → Import → done, with "Review 3" when some need it
- Surface: a full screen (a long, self-contained task)
- States: not a GAMEYE file "This isn't a GAMEYE export. Export a CSV from GAMEYE, then open it here."; a row that can't be read is listed, never dropped in silence
- Words: "Import 71 items" / « Importer 71 articles », "Prices are in" / « Prix en » (the file doesn't say; defaults to the phone's currency), "Undo import" / « Annuler l'importation »
- Access: counts read as one sentence; the review list works with TalkBack actions
Notes: test files in `shared/import/` are made up, with the same quirks as a real export. No real collection goes in a public repo.
Done 2026-12-25 on the owner's export, on the Pixel: 71 rows read, 60 games (62 copies) all found, 58 with a cover, covers 8.5 MB in WebP; a second import added nothing.
The review list (2026-12-25): the collection says how many are to review, barcodes and games together. A tap searches the catalog, games on the same platform first; "Leave as is" takes a game off the list until a newer catalog finds it. Both have Undo. Tried on the Pixel on sample data.
Result (2026-12-25): a .csv opened or shared from another app goes straight to the preview. On the Pixel, on the made-up sample, sent the way the Files app does: preview, import, Undo import by taps (nothing left), Collecium already open behind it (its list follows), a file that isn't GAMEYE's (the message). Not yet: tapping the file in the Files app itself, sharing it.
Status: in progress. Left: a tap on the file in the Files app itself, and a share.

### S-003 Browse the covers
As the user, I open the app and see my collection as covers, by platform, and find anything by typing a few letters.
Screens: collection-grid, collection-list, collection-empty, collection-search
Depends: S-002
Acceptance:
- [snap] Covers keep their real shape and are aligned at the bottom. Under each is the title and one line (the platform, or the value when sorted by value). Nothing covers the art: no flags, scores or badges.
- [snap] The platform tiles show two letters and a count, and filter the collection when tapped.
- [snap] A sealed copy has the plastic shine; an opened one doesn't.
- [snap] A missing cover shows the title on a plain tile, never a broken picture.
- [unit] Search ignores accents, case and "The", and finds a barcode.
- [unit] Sort by title, date added, value or price paid; filter by kind, platform and completeness.
- [live] 2,000 items scroll without dropped frames on a Pixel; covers are stored on the phone and show in airplane mode.
- [unit] A cover is kept as WebP, 1200 px at most (HEIC on the Mac and iPhone), and is never synced.
- [snap] Surfaces, fonts and controls are Material 3's, light and dark, with no lavender from an unset color.
- [unit] Every text and background pair passes 4.5:1 in light and dark, platform tiles included.
UX:
- Flow: open → grid → type to search or tap a filter → tap a cover → its page; Back clears the search first
- Surface: the first navigation destination
- States: empty "Nothing here yet" with Scan and Import; no result "No match for “zelad”" with "Add it" 
- Words: "Collection", "Search your collection" / « Rechercher dans la collection », "Sort" / « Trier », "Filter" / « Filtrer »
- Access: a cell reads "title, platform, completeness"; a tile reads "Nintendo Switch, 58 copies"; the grid follows the font size with fewer columns
Result (2026-12-25): search, sort and filters are built, with 4 unit tests for the first two. By taps on the Pixel, on sample data: "lant" found a wished and an owned game, "zelad" offered to add it, sorting by value showed the values with the unknown ones last. The order is remembered; filters aren't.
Filters by taps, and back to the same list from an item: checked.
2,000 items on the Pixel 10 Pro XL (2026-12-25; made-up rows, 300 different covers, a build that isn't optimized): imported in 0.24 s, open in half a second. 2.5 % of frames were late in normal scrolling, 0.4 to 1.1 % in hard flings, 6 of 98 while typing a search. About 558 MB of memory, graphics included.
The sealed shine, on New copies except books, and the completeness read with each cover: built 2026-12-26, and looked at on a Pixel 7 Pro in light and dark, on made-up copies without a picture.
On 2026-12-26, a cover with a picture: the shine in light and dark. A downloaded cover shows in airplane mode.
Status: in progress. Left: TalkBack by ear, and 2,000 items scrolling.

### S-004 Open an item
As the user, I tap a cover and read everything about that item and my copy.
Screens: item-game, item-console, item-two-copies
Depends: S-003
Acceptance:
- [snap] Order: cover and title; my copy (completeness, condition, price paid, value, place); then the facts (year, makers, genres, summary).
- [snap] The value is the only orange price sticker, and always shows its source and date ("Imported 25 Dec 2026").
- [snap] Unknown facts are left out, not shown as "?" or "0".
- [self] Two copies of one item show on one page.
UX:
- Flow: grid → page → Edit or Back, to the same place in the grid
- Surface: a screen; a detail pane beside the grid on a wide display
- States: no value "Add a value"; no summary, no section
- Words: "Your copy" / « Votre exemplaire », "Your copies" / « Vos exemplaires », "About" / « À propos »
- Access: headings for each section; the cover is described by the title
Result (2026-12-25): the page is built, with the summary from the catalog. Looked at in light, French, without a cover. "Add a value" and Edit open the copy's form (S-007), which says what to choose first when nothing is known of the copy. The page beside the covers from 840 dp wide (2026-12-26): on a Pixel 7 Pro held sideways, by taps: another cover changes it, Edit comes back to it, Back closes it before the search. Dark looked at too.
A cover with a picture, and two copies on one page, each with its own value: looked at on 2026-12-26.
Status: in progress. Left: TalkBack by ear.

### S-005 Add by scanning, one after another
As the user, I point the phone at one box after another and each is added without leaving the camera.
Screens: scan, scan-result, scan-review, scan-denied
Depends: S-001
Acceptance:
- [unit] UPC-A, EAN-13 and EAN-8 are read and refused on a bad check digit; a 12-digit UPC and its 13-digit EAN are the same code.
- [unit] "Bayonetta 3 - Nintendo Switch" becomes a title and a platform, then finds the item in the catalog.
- [unit] Lookups wait in a queue that slows down when the service says so and survives closing the app; a known barcode is never looked up again.
- [unit] A lookup sends only the barcode.
- [self] The same box held in view adds one copy, not five.
- [live] Ten boxes scanned in a row all end up added or in To review; hits and misses are written in this story.
UX:
- Flow: Scan → camera → a card slides up with the cover and "Added" → next box, or tap the card to change it
- Surface: a navigation destination, full screen camera; results in a sheet at the bottom
- States: camera refused, with a button to Settings and "Type a barcode"; offline "Saved. We'll look it up when you're online."; unknown barcode goes to To review; daily limit says when it continues
- Words: "Scan" / « Numériser », "Added" / « Ajouté », "Undo" / « Annuler », "To review" / « À vérifier »
- Access: a vibration and a spoken title for each scan; light button for dark shelves; typing a barcode always works
Notes: CameraX with an open source decoder, as a new AndroidLib module.
Result (2026-12-25), on the Pixel 10 Pro XL with a drawn barcode instead of the camera: read, looked up (1 hit of 1), matched and added; the same code again was "Already in your collection" with nothing added; Undo, Add another, Wrong game? and picking another game checked in the database. A wrong match is remembered as refused and never guessed again.
Real boxes with the live camera, tried by the owner: 1 matched (a Switch 2 game), 1 not: LaunchBox had it for Switch and Windows only. Now it's added for the box's platform, without a cover or a year, and matched by itself once a newer catalog has it; checked with that barcode.
Not yet: eight more real boxes, offline and daily limit on screen, the light.
Status: in progress

### S-006 Add by title, or by hand
As the user, I add a loose cartridge or anything the catalog doesn't have.
Screens: add-search, add-by-hand
Depends: S-001
Acceptance:
- [self] Typing three letters lists catalog matches with their platform's tile and year; one tap adds. (No covers: each search would download dozens that aren't yours.)
- [self] "Add by hand" needs only a title and a kind, and takes a photo as the cover.
- [unit] An item added by hand can be linked to the catalog later and keeps its copies.
UX:
- Flow: + on Collection → type → pick → the copy's details, already filled → Done
- Surface: a full screen (it uses the keyboard)
- States: no match shows "Add “…” by hand" as the first row; with matches it's the last one
- Words: "Add" / « Ajouter », "Add by hand" / « Ajouter à la main »
- Access: the field has the focus at once; results are announced by count
Result (2026-12-25): adding by hand is built, for the collection, the wishlist and a barcode nobody knows, 2 unit tests for its photos in backups. What the catalog doesn't have can be corrected from its page ("Edit item") or found ("Find in the catalog"). On the Pixel, on sample data, by taps: a title and a kind, an empty title, a platform, a cover (a test's picture), corrected to a title the catalog knows and matched with its copy and its photo kept, linked by hand to a catalog game (it takes its platform) and Undo, an unknown barcode, a wish, discarding. A backup brought an erased photo back.
Not yet: the unit test for linking later (the database needs a phone; checked there by taps instead), TalkBack. A photo taken and one chosen were checked on 2026-12-26, from an item's page (S-033).
Status: in progress

### S-007 Describe a copy
As the user, I set completeness, condition, price paid, date, place, tags and notes, and I can own two copies of one game.
Screens: copy-edit
Depends: S-004
Acceptance:
- [self] Completeness is one tap; condition asks only about the parts that completeness includes.
- [unit] Prices accept a comma or a point and are kept as cents with a currency.
- [self] "Add another copy" makes a second copy with its own details.
- [self] Deleting a copy can be undone; deleting the last one removes the item from the collection.
UX:
- Flow: item → Edit → change → Save; Back with changes asks once
- Surface: a full screen form; completeness is a row of buttons
- States: a wrong price "Enter an amount, like 49.99." under the field
- Words: "Loose, Complete, New, Digital" / « Sans boîte, Complet, Neuf, Dématérialisé », "Add another copy" / « Ajouter un exemplaire »
- Access: condition is a slider with a spoken value, 1 to 5; not shown by color alone
Result (2026-12-25): the page is built. By real taps on the Pixel: completeness changed and the value followed it, "1234,5" kept as 1,234.50 $, a wrong price refused, Discard kept nothing, a typed value shown as "Entered". Looked at in light and dark, French.
Also by taps: another copy, a condition, a new date, Delete and Undo (the last copy too), and the message under a wrong price in view with the keyboard up.
Selling (2026-12-26): "I sold it" on the item's page asks the price, which can be left out. The copy leaves the collection and stays on its item's page under Sold, where its price can be corrected or "Back to my collection" takes it back. A search finds it, marked Sold. Bought again, it's a new copy. 4 unit tests on Android's SQLite, 1 in Swift. The Mac leaves sold copies out of its lists and doesn't show them yet. An app from before this reads a sold copy as owned, or on Android closes on its page: update every synced device first.
By taps on a Pixel 7 Pro, on sample data: a wrong price refused, sold with and without a price, Undo, back to the collection, the form, the counts and the search. The sheet in English, light, and French, dark.
A sold price corrected by taps too, a wrong one refused.
Status: in progress. Left: a sale reaching the Mac by sync.

### S-008 Do I already own this?
As the user, in a store, I scan or type and see at once if I have it, and how.
Screens: scan-owned, scan-not-owned
Depends: S-003, S-005
Acceptance:
- [self] In Check mode a scan adds nothing by itself.
- [self] An owned barcode answers in airplane mode in under a second, with completeness and place.
- [self] The same game on another platform or edition is shown as "You have another version".
- [snap] Not owned shows "Add to wishlist" and "I bought it".
UX:
- Flow: Scan → Check (a switch at the top, remembered) → scan → the answer in large type → next
- Surface: the Scan screen, in its second mode
- States: offline and unknown barcode "Not one you've scanned. Search by title?"; many imported copies have no barcode yet, so search by title is always one tap away
- Words: "Check" / « Vérifier », "You own this" / « Vous l'avez déjà », "Not in your collection" / « Pas dans votre collection »
- Access: the answer is a word and an icon, not only a color, and is spoken
Result (2026-12-25): Check mode is built, 4 unit tests of its answers. On the Pixel, on sample data: not owned, owned, another version and unknown, nothing added by asking, wishlist and bought with their Undo, a wished game moved when it's bought, the mode remembered, search by title.
Airplane mode, on a Pixel 7 Pro (2026-12-26), in English, codes typed: an owned book answers with its cover, one never scanned says so, and one added offline is looked up by itself once online.
Not yet: the one second (not timed), an answer with completeness and place, a box through the camera, TalkBack, a look at "On your wishlist" under another version.
Status: in progress

### S-009 Keep a wishlist
As the user, I keep what I want apart from what I own, and move it over when I buy it.
Screens: wishlist, wishlist-empty
Depends: S-004
Acceptance:
- [unit] Wanted copies never count in the collection or its value.
- [self] "I bought it" asks for price and completeness, then moves the copy to the collection.
- [self] A wanted item I already own says so.
UX:
- Flow: Wishlist → item → I bought it → price → it is in the Collection, with Undo
- Surface: a navigation destination; the purchase is a bottom sheet
- States: empty "Nothing on your wishlist" with "Add"
- Words: "Wishlist" / « Liste de souhaits », "I bought it" / « Je l'ai acheté »
- Access: the action is a button, not only a swipe
Result (2026-12-25): built, 2 unit tests. The bar at the bottom has Collection, Scan and Wishlist, as the brief says. On the Pixel, on sample data, by taps: empty, a wish added by its title, "I bought it" with a price, a wrong price and what came with it, Undo bringing the wish back as it was, "You own this" on a wish.
Not yet: "You have another version" on the page itself (unit test only), buying from the item's page, TalkBack.
Status: in progress

### S-010 Back up and leave
As the user, my collection is saved to a folder I choose, and I can export it to a file any spreadsheet opens.
Screens: settings-backup
Depends: S-007
Acceptance:
- [unit] Exporting then importing on an empty phone gives the same collection.
- [unit] The CSV has one point-decimal format, ISO dates, a currency column and the barcodes.
- [self] A daily backup goes to the chosen folder; a failure is shown on the Settings page.
- [live] Restoring on a second install brings back copies, photos and values.
UX:
- Flow: Settings › Backup → choose a folder → done; Restore lists backups by date
- Surface: a Settings page; restoring asks to confirm, naming the date
- States: folder gone "Collecium can't reach the backup folder. Choose it again."
- Words: "Back up to a folder" / « Sauvegarder dans un dossier », "Export as CSV" / « Exporter en CSV »
- Access: the last backup reads as a full sentence
Result (2026-12-25): backup, restore and the CSV are built, 4 unit tests. On the Pixel, on sample data, by taps: a folder chosen, the day's file written with every row equal to the database's, Restore bringing back a deleted and a changed copy, its Undo, a damaged and a newer file refused with nothing changed, the CSV saved, and the message on the Backup page when the folder is gone.
The daily run, on a Pixel 7 Pro (2026-12-26), its schedule moved back a day: with Collecium closed it writes the day's file and plans the next. Android had it ready for 39 minutes and hadn't started it, so it was started with `cmd jobscheduler run -s`. With the folder gone, the collection page warns, and the Backup page says to choose it again: it closed the app until then, fixed with a unit test. Choosing it again clears the warning.
Not yet: a night's run that nobody starts, Save a copy and Choose a backup file through the file picker, restoring on a second phone.
Status: in progress

### S-032 Make it mine
As the user, I choose the theme, the color and the language, and find backups, imports and the catalog in one place.
Screens: settings
Depends: S-003
Acceptance:
- [unit] Text in every color reads at 4.5 to 1 or better, in light and dark, on pages, cards, sheets and buttons.
- [self] Theme, color, language and currency apply at once and are still there after a restart.
- [snap] The price sticker stays orange whatever the color.
UX:
- Flow: More options › Settings → a tap changes it
- Surface: one page, grouped
- Words: "Settings" / « Paramètres », "Theme" / « Thème », "Color" / « Couleur », "Your wallpaper's colors" / « Couleurs de votre fond d'écran »
- Access: the color chosen is also written; each one has its name for TalkBack
Result (2026-12-25): built, with 7 colors and the wallpaper's, contrast tested for the 7. On the Pixel, by taps: colors, light and dark, English and back, the currency, kept after a restart.
Not yet: the sticker beside another color, a price typed after changing the currency, larger text, TalkBack.
Status: in progress

## M2 The Mac and the iPhone (0.2.0)

### S-011 Browse on the Mac
As the user, I open Collecium on the Mac and see the same collection as covers or as a table, with the platforms in the sidebar and the selected copy in an inspector.
Screens: mac-collection, mac-table, mac-item
Depends: S-004
Acceptance:
- [unit] The Mac opens a library made on Android: both sides pass the case files in `shared/`.
- [self] The table sorts by any column; ⌘F searches.
- [snap] Grid, table and item page, light and dark, in English and French.
UX:
- Flow: File › Restore Backup… (⌘O), or drop the phone's backup file on the window → a yes that says what it replaces, and how many copies here aren't in it → the collection; ⌘Z brings back what was here
- Add: + or ⌘N adds to the collection on screen. Books and movies by title, anything by hand; the sheet stays open for the next one. Delete takes a copy out. ⌘Z undoes both
- File › Save Backup… (⌘S) writes the file the phone restores
- Surface: one window. Sidebar: Collection, Wishlist, To Review, then the platforms. Covers (⌘1) or list (⌘2). The chosen copy in the inspector
- States: empty says how to bring the phone's backup; no result; a filter with nothing, with "Show All Kinds"; a file that isn't a backup, or comes from a newer Collecium
- Words: the phone's, in Title Case; "Restore Backup…" / « Restaurer une sauvegarde… »
- Access: arrows move between covers; a cell reads "title, platform, value"
Result (2026-12-25): built. 11 Swift tests, on a library and a backup from Android and the case files Android's tests read too; 18 self-test checks; pages looked at in light and dark, English and French. One real cover came from LaunchBox and was kept as HEIC.
Not yet: a real collection on the Mac, the sandboxed Release build opened by hand, VoiceOver. A copy's price, completeness and notes can't be edited on the Mac, games can't be found by title there (no catalog), and nothing can be added to the wishlist.
Status: in review

### S-029 Browse on the iPhone
As the user, I have the same collection on an iPhone, and it feels like an iPhone app.
Screens: ios-collection, ios-spines, ios-item, ios-wishlist
Depends: S-011
Acceptance:
- [unit] It uses the same ColleciumKit as the Mac, with no copy of its logic.
- [snap] Tab bar, large title, grouped lists and glass bars are the system's, light and dark, in English and French, and at the largest text size.
- [self] Every action of M1 except scanning is there, with the same words.
Status: todo

### S-030 Scan with the iPhone
As the user, I scan box after box with the iPhone, to add or to check, as on Android.
Screens: ios-scan, ios-scan-owned
Depends: S-029
Acceptance:
- [unit] The barcode cases in `shared/` pass in Swift.
- [self] The same box held in view adds one copy, not five.
- [live] Ten boxes scanned in a row all end up added or in To review.
Notes: VisionKit's scanner, so nothing to add to the app.
Status: todo

### S-012 Edit many at once
As the user, I select several copies and set their place, tags or completeness together.
Screens: mac-multi-edit
Depends: S-011
Acceptance:
- [self] Changing 20 copies is one step for ⌘Z.
- [self] Fields that differ show "Multiple Values" and stay as they are unless changed.
Status: todo

### S-013 Sync the phones and the Mac
As the user, what I scan on a phone, Android or iPhone, appears on the Mac and on my other phone. I sign in with Google on each device, and that's all. If I'd rather keep it to myself, I use my own bucket and a passphrase.
Screens: mac-settings-sync, sync
Depends: S-011
Acceptance:
- [unit] The same edits on both sides, in any order, end in the same library.
- [unit] Offline work on both sides merges, and a deleted copy doesn't come back.
- [unit] Two collections that existed before sync become one: the same game, book or movie isn't doubled (`shared/sync.json`, on both sides).
- [self] The Mac syncs with a second device, both ways.
- [live] `tools/test-sync.sh`: the Mac's sync and Android's meet in a real bucket and end the same, photos too.
- [live] Google Drive: signed in on the phone and on the Mac, a scan shows on the Mac within a minute, with both open.
- [live] A second phone joins a bucket by scanning a QR code on the Mac.
Notes: SyncKit and AndroidLib's `:sync`, one format, from Slipway's sync. No server of ours. Google Drive works between the Mac and Android (docs/GOOGLE-DRIVE.md has what was checked and what wasn't). The same box scanned offline on two devices that already sync gives two copies: people do buy two.
Status: doing

### S-014 Import and scan on the Mac
As the user, I drop a GAMEYE export on the window, or use a USB scanner.
Screens: mac-import, mac-scan
Depends: S-011
Acceptance:
- [unit] The import cases of S-002 pass on the Mac.
- [self] A scanner that types digits and Return adds box after box.
Status: todo

### S-033 A cover for everything
As the user, I give a cover to a game, book or movie that has none, or a better one, on the phone or the Mac.
Screens: item, mac-inspector
Depends: S-013
Acceptance:
- [unit] A game LaunchBox has no scan of the box for gets the next best picture: a rebuilt front, a fan-made one, a poster, a square one, the box in 3D, the cartridge.
- [unit] A game LaunchBox only has on the console before or after (Switch and Switch 2, PS4 and PS5, Xbox One and Series) borrows that cover, until its own is there.
- [unit] A game found before without a cover gets one once a newer catalog has it, and a picture of the person's own is never replaced.
- [self] Mac: a picture is dropped on the cover, chosen, or pasted; ⌘Z takes it back; what isn't a picture is refused.
- [unit] Where a picture was taken is never kept.
- [live] Phone: a photo is taken or chosen, or a picture copied in the browser is pasted.
- [live] A cover chosen on the Mac shows on Android, and the other way around.
Notes: "Find on the web" opens an image search in the person's browser, and they pick the picture. Collecium takes nothing off the web by itself: those pictures belong to others, and search engines forbid it. On 2026-12-26, 52,526 of LaunchBox's 194,269 games had no scan of the box, and about half of those had one of the others.
On a Pixel 7 Pro (2026-12-26), a photo taken and one chosen: 1200 px at most, no place in them, nothing left in the camera's cache or the gallery. Left: a picture pasted from the browser.
A photo replaced or removed leaves the phone, unless another item, or what a restore or the first sync replaced, still names it; older strays go when the app starts (2026-12-26, 3 unit tests, not tried by taps). The Mac still keeps them.
Status: doing

### S-015 Photos of a copy
As the user, I photograph my copy and see the photos on both devices.
Screens: copy-photos
Depends: S-013
Acceptance:
- [self] A photo taken on the phone shows on the Mac after a sync.
- [unit] Location data is removed from photos before they are saved.
- [live] A photo syncs in the format it was made in: a WebP from the phone shows on the Mac, a HEIC from the iPhone shows on Android.
Status: todo

### S-028 Browse the spines
As the user, I switch from covers to spines and see most of my collection on one screen, like a real shelf.
Screens: collection-spines, mac-spines
Depends: S-003
Acceptance:
- [snap] Each spine has its platform's color at the top, a body color taken from the cover, and the title.
- [unit] The title is black or white, whichever reads better on the body color.
- [self] Tapping a spine pulls it out and shows its title and cover; a second tap opens the page.
- [self] The choice of covers or spines is remembered.
Notes: spines are narrower than a 48 dp touch target, so the first tap only previews. TalkBack reads the shelf as a list.
Status: todo

## M3 What it is worth (0.3.0)

### S-016 See the whole value
As the user, I see what the collection is worth, what I paid, and what makes up the total.
Screens: value
Depends: S-007
Acceptance:
- [unit] Gain counts only copies that have both a price paid and a value, and says how many were left out.
- [unit] Wanted, sold and digital copies are not in the total.
- [snap] Totals by platform and the ten most valuable copies.
Status: todo

### S-017 Keep the history of a value
As the user, I see how a value changed each time it was imported or typed.
Screens: item-value-history
Depends: S-016
Acceptance:
- [unit] A new import adds dated values and never overwrites old ones.
- [snap] One value shows as a sentence, two or more as a chart.
Status: todo

### S-018 Set a value
As the user, I type what a copy is worth, and open its price page on the web to check.
Screens: value-edit
Depends: S-004
Acceptance:
- [self] A typed value wins over an imported one until a newer import, and says "Typed by you".
- [self] "Look up the price" opens a PriceCharting search in the browser; the app reads nothing from it.
Status: todo

### S-019 A list for the insurer
As the user, I export a PDF of what I own, with values, photos and dates.
Screens: insurance-pdf
Depends: S-016
Acceptance:
- [snap] The PDF is in the app's language, with totals and a page number.
- [self] I choose which kinds and places are included.
Status: todo

### S-020 Prices with my own PriceCharting token
As the user with a paid PriceCharting plan, I enter my token and values update.
Screens: settings-prices
Depends: S-017
Acceptance:
- [manual] PriceCharting has agreed in writing that an open source app may do this. Without that, this story moves to Dropped.
- [unit] One call a second at most; the token is in the Keystore or the Keychain, never in a backup.
Status: todo

## M4 Books and movies (0.4.0)

### S-021 Add a book by its ISBN
As the user, I scan a book and get its title, authors, series and cover.
Screens: item-book
Depends: S-005
Acceptance:
- [unit] A 978 or 979 barcode goes to Open Library, not to the product service.
- [live] Ten books from the shelf, French ones included; hits and misses are written here.
- [unit] An ISBN-10 typed from an older book finds the same book; the X at its end can be left out.
- [unit] A game and a book of the same name aren't two versions of one thing.
Notes: Open Library first, then the Bibliothèque nationale de France, both free and without a key. Google Books, which Tome uses, now refuses requests without a key (seen 2026-12-25); Apple Books rarely answers for an ISBN. Not Tome's reading of Amazon's pages: their terms don't allow it in a public app.
Through the app's own code on 2026-12-25, 11 of 12 numbers were found, French and Québec ones included, 7 with a cover. The owner's shelf is still to try.
UX:
- Flow: scan the barcode → the book with its cover → New or used. Or + → Books → title or author → the edition
- Surface: the same scan, search and item pages as games; the author stands where the platform does
- States: "No book by that title" with Add by hand; "Open Library can't be reached" when offline
- Words: Books / Livres, Author / Auteur, Series / Série, New or used / Neuf ou usagé
- Access: the count of results is read as it changes
On the owner's phone on 2026-12-25, with made-up copies: three ISBNs looked up, an ISBN-10 typed into the check, the title search, the by-hand form and the edit page. The owner's library went from version 3 to 4 with every count the same.
Status: in progress. Left: the owner's ten books, adding a typed book by hand to the end, and the screens in English.

### S-034 Know what a book is about
As the user, I open a book and read its description, with its pages, genres and cover, without typing them.
Screens: item-book, mac-inspector
Depends: S-021
Acceptance:
- [unit] Open Library's answers are read the same way on Android and the Mac (`shared/online.json`): description, pages, genres, and another edition's cover when this one has none.
- [unit] A description in another language isn't shown: Wikipedia's is, when it has an article about the book itself, with a link to it.
- [unit] Only what's missing is filled in. A photo of the person's own stays, and a new title or author is looked up again.
- [unit] It's kept with the book: in backups, in sync, and offline.
- [live] A book scanned on the phone gets its description by itself.
- [live] Books added before get theirs, one by one, while Collecium is open.
Notes: Two to four requests a book, one a second. Only the ISBN, or the title and author, are sent, for books added by hand too. Nothing is taken from Amazon: see S-021. Library version 5: an app from before can't open this one's backups.
Through Android's own code on 2026-12-28, 12 well-known books, one of them both ways, so 13 lookups: a cover for all, pages for 9 of the 10 with an ISBN, genres for 11, a description for 9 in English and 7 in French, where a book under its English title rarely has one. The Mac's code gave the same for the 4 tried on both. On the Pixel 7 Pro the same day (Collecium Test): four books added in the version before were filled in within 22 seconds of the update, and one added in French by its number got Wikipedia's French text. The numbers were given to the scan page, not read by the camera.
Status: doing

### S-035 Look books up again
As the user, I ask for a book's details again, or for all of them, and see which ones nothing was found for.
Screens: item-book, settings-books, mac-inspector
Depends: S-034
Acceptance:
- [unit] What's found replaces the description, genres and pages. What isn't found stays, and so does the cover.
- [unit] One book's lookup can be undone, on both.
- [unit] All of them: each is asked about once, one that can't be read doesn't hold up the others, and without a connection it waits.
- [live] It counts the books done, goes on after Collecium is closed and opened again, and can be stopped.
- [snap] Books without a description are listed, with why when they can't be looked up, and open from there.
Notes: Which books were asked about since the person pressed the button is in `lookup`, so there's nothing more to keep than when that was. A lookup of all the books can't be undone.
On the Pixel 7 Pro on 2026-12-28 (Collecium Test, 5 real books): a lookup of all of them, closed by force after 2, did the other 3 a minute after Collecium opened again, each once; Stop ended another. Harry Potter got its French description in place of the English one, and Undo brought that back.
Status: doing

### S-022 Add a movie by its barcode
As the user, I scan a DVD, Blu-ray or 4K disc and get the movie and its format.
Screens: item-movie
Depends: S-005
Acceptance:
- [unit] The format comes from the product title and can be changed.
- [unit] A season's box keeps its number: two seasons aren't one thing owned twice.
- [unit] A player, a blank disc or a computer game on a DVD isn't a movie.
- [live] Ten discs from the shelf; hits and misses are written here.
Notes: the barcode service names the disc ("Awake (Blu-ray)(2007)"), and Wikipedia knows the film: English first, for the posters, then French. No key, no account. Not TMDB: it needs a key, and what it says must be removed after 6 months. Wikipedia refuses many requests at once, so the app asks one a second and waits when told to.
Through the app's own code on 2026-12-25, 20 of 21 disc names were found, Québec films and a season included; the miss is a box of two films. The barcode service knew only 2 of the first few discs tried (docs/research/market.md), so some will need the title. The owner's shelf is still to try.
UX:
- Flow: scan the barcode → the movie with its poster and format → Wrong movie? Or + → Movies → format → title
- Surface: the same scan, search and item pages as games; the format stands where the platform does
- States: "No movie by that title" with Add by hand; "Wikipedia can't be reached" when offline
- Words: Movies / Films, Director / Réalisation, Format / Format, Wrong movie? / Mauvais film ?
Status: in progress. Left: the owner's ten discs, and the screens on the phone.

### S-023 Each kind has its own place
As the user, I switch between games, books and movies, and each shows what matters for it.
Screens: collection-kinds
Depends: S-021, S-022
Acceptance:
- [snap] A collection has a page once it's started or I own something of its type. They are never mixed in one list.
- [self] A tab or a swipe goes from one to the other, and the app opens on the last one.
- [unit] Totals can be read by kind.
UX:
- Flow: Collection → a tab per collection, with its count → its own platforms or formats, sort, filters and things to review. + adds to the one on screen
- Surface: tabs under the title; none with a single collection
- Search looks in all of them, and the wishlist holds all of them, each under its collection's name
Result (2026-12-26): built on Android, asked for by the owner. By taps on the Pixel, on sample data: tabs, a swipe, + on the movies, a search, back to the same page.
On the Mac the same day: Video Games, Books and Movies are rows of the sidebar, each shown once it has something, and the one last opened is remembered. From one of them a search looks in all, as covers or as a list, each under its name. 4 self-test checks; looked at in French, light and dark.
Status: in progress. Left: totals across the types.

## M5 Coins and banknotes (0.5.0)

### S-024 Add a coin
As the user, I find a coin by country, year and face value, and keep its grade and mint mark.
Screens: coin-add, item-coin
Depends: S-006
Acceptance:
- [manual] Numista's API licence allows each person to use their own free key in this app.
- [unit] The month's 2,000 requests are counted, and the app stops before the limit.
- [self] A coin can be added by hand with no key.
Status: todo

### S-025 Both sides of a coin
As the user, I photograph the front and back and see them side by side.
Screens: item-coin-photos
Depends: S-015, S-024
Acceptance:
- [self] The camera asks for the front, then the back.
- [snap] Both sides are the same size, on a neutral background.
Status: todo

## M6 Out to everyone (1.0.0)

### S-026 Read it in French or English
As the user, I choose the language, and every screen of every milestone reads naturally in both.
Screens: all
Acceptance:
- [unit] No string is missing in either language on any system.
- [snap] No French text is cut off.
Status: todo

### S-027 Get the app
As a collector, I install Collecium on Android, the Mac or an iPhone, and it stays up to date.
Screens: none
Depends: S-026
Acceptance:
- [manual] LaunchBox has been asked about its data and images; the answer is written in `docs/research/market.md`.
- [live] A signed APK and a notarized Mac app are on the release page; the iPhone app is on TestFlight, then the App Store.
- [manual] README and README.fr.md, with pictures made from sample data.
- [live] The app builds with no Google Play Services, for F-Droid.
Status: todo

## Later

- iPad; Windows and Linux
- Scan loose cartridges and discs by their label
- Play status: playing, finished
- Loans: who has it, since when
- Vinyl and CDs, board games, trading cards, amiibo
- Import from other apps (Data Crow, Goodreads, Libib)
- eBay prices, if eBay approves the app
- A shared, open list of barcodes, built by people who choose to send theirs
- A widget and a quick settings tile for Check

## Dropped

- Accounts, public profiles and a hosted service: the data stays on the person's devices.
- Reading prices off PriceCharting's pages: its terms forbid it.
- Critic scores on covers: they crowd the grid and say nothing about the copy.
- IGDB: it needs a secret an open source app can't ship.
