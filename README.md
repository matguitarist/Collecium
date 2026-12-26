# Collecium

A free, open source app to keep track of the things you collect: video games first, then books, movies and coins.
Native on Android, Mac and iPhone, in English and French. No account, no server, works offline.

**In the works, no release yet.** The Android app adds games and books by barcode, title or hand, and games from GAMEYE, and keeps a
wishlist and backups. The Mac app shows a backup from the phone as covers or a list. Movies and coins come later.

## Build the Android app

It needs JDK 21, the Android SDK, and [AndroidLib](https://github.com/matguitarist/AndroidLib) at
`../../android/libraries/AndroidLib`.

```zsh
cd android
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

## Build the Mac app

It needs macOS 26, Xcode 27 and [XcodeGen](https://github.com/yonaskolb/XcodeGen).

```zsh
./build.sh --open
```

## Where the games come from

The catalog is made on your device from the [LaunchBox Games Database](https://gamesdb.launchbox-app.com). Collecium
isn't affiliated with LaunchBox, and box art belongs to its owners.

## Licence

MIT. See `LICENSE`.
