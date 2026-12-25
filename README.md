# Collecium

A free, open source app to keep track of the things you collect: video games first, then books, movies and coins.
Native on Android, Mac and iPhone, in English and French. No account, no server, works offline.

**In the works.** The Android app comes first; it can build its game catalog today, and nothing else yet.

## Build the Android app

It needs JDK 21, the Android SDK, and [AndroidLib](https://github.com/matguitarist/AndroidLib) at
`../../android/libraries/AndroidLib`.

```zsh
cd android
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

## Where the games come from

The catalog is made on your device from the [LaunchBox Games Database](https://gamesdb.launchbox-app.com). Collecium
isn't affiliated with LaunchBox, and box art belongs to its owners.

## Licence

MIT. See `LICENSE`.
