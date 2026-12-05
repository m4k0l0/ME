# KrakenTV (Android)

Local-first IPTV player: paste an M3U URL, import, browse live channels, play.

## Open it
1. Android Studio (Ladybug or newer), JDK 17. File > Open this folder.
2. Let Gradle sync, then run the `app` configuration on a phone, emulator or Android TV.
3. If your Gradle wrapper is missing: `gradle wrapper --gradle-version 8.10.2`.

## Layout
- `core/`: pure Kotlin (M3U parser, item keys, URL redaction/validation). `gradle :core:test` runs 41 tests.
- `app/`: Compose UI, Room, Media3. Strings in English and Spanish.

## Features in this version
M3U address and Xtream login, live channels with categories, search, favorites, player, English/Spanish, phone and TV layouts (basic).

## Launch kit
`launch/` has the store listing, privacy policy, pricing note and landing page. `.github/workflows/android.yml` builds on GitHub, which is the easiest first compile if Android Studio is not at hand.

## Honest status
`core` was compiled and tested. `app` was written without an Android SDK and has never been compiled or run: expect small compile fixes on first build. See `replica/build-log.md`.
Only use playlists you have the right to use. Nothing is bundled.
