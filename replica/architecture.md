# Architecture: an IPTV player for Android (a rebuild of MaxPlayer's core features)

Reads: `replica/recon.md`, `replica/features.csv`. Schema: `replica/schema.sql`.

## The shape of it

This is a **local-first Android app**, not a web service. The user's playlist and the user's provider hold all the content. The app downloads the catalogue to the phone, stores it in a local database, and plays the streams straight from the provider. Nothing about channels, movies or the guide passes through a server of ours.

- **Phase 1 (no backend):** add a source, browse, search, favorites, guide, play. No account.
- **Phase 2 (cloud):** account, 5 devices, 5 sub-users, synced sources and favorites, ad removal that follows the account.

The recon marks the account as `should` and the multi-device features as `could`, so the cloud comes second. Everything in phase 1 works without it.

## Stack

| layer | choice | why |
| --- | --- | --- |
| app | Kotlin, Jetpack Compose for phone and tablet, Compose for TV (`androidx.tv`) for Android TV and Fire TV | One codebase for every Android target in scope. D-pad focus is a first-class feature there, and it is the hardest UI part of the recon. The default Expo stack is weaker on TV focus and on video. |
| player | Media3 ExoPlayer, libVLC as the alternative engine later | ExoPlayer plays HLS and most files and is the Android standard. libVLC covers the odd codecs and raw streams ExoPlayer rejects. This matches the original's "alternative player" setting. libVLC is LGPL, so keep it as a separate, replaceable library. |
| on-device database | Room (SQLite) with an FTS4 search table | Catalogues of 100,000+ rows must open instantly and work offline. |
| parsing | a streaming M3U parser written for this project, `XmlPullParser` for the XMLTV guide | A big playlist or guide must never be loaded into memory whole. |
| network | OkHttp | Custom User-Agent, gzip, timeouts, and redirect handling. |
| jobs | WorkManager | Scheduled guide updates that survive app restarts. |
| secrets | Android Keystore (AES-GCM) | Playlist URLs and passwords are credentials. |
| ads | Google AdMob with the UMP consent SDK | Official SDK. Consent is required in the EU and UK. |
| payments | Google Play Billing, one product: "remove ads" | A digital good sold inside an Android app goes through Play Billing. No Stripe in this product. |
| auth (phase 2) | Supabase Auth, email and password | Managed, with password reset and verification emails included. |
| database (phase 2) | Postgres on Supabase with row level security | Per-user rows only. Six small tables. |
| backend code (phase 2) | two Supabase Edge Functions: `verify-purchase`, `delete-account` | Both need the service role, so they cannot run on the device. |
| email (phase 2) | Supabase Auth emails, sent through Resend SMTP | Verification and password reset. |
| hosting | none in phase 1, Supabase in phase 2 | Nothing to host until accounts exist. |

If you want iOS and Apple TV later, Kotlin Multiplatform for the data layer plus native UI is the route that keeps the player and TV focus native. That is a rewrite of the UI layer, so treat it as a separate project.

## Schema

Tables: **11 on the device** (plus one search index) and **6 in the cloud** (phase 2). Full SQL in `replica/schema.sql`.

Access rules: **row level security** on every cloud table, one policy per table on `user_id`, plus composite foreign keys so that a favorite can never point at someone else's sub-user or source. The on-device database is private to the app.

On the device: `profile`, `app_setting`, `source`, `category`, `channel`, `movie`, `series`, `episode`, `epg_program`, `favorite`, `category_lock`, and `catalog_fts` for search.
In the cloud: `sub_users`, `devices`, `sources`, `favorites`, `settings`, `entitlements`.

Decisions worth knowing about:

- **Favorites and locks point at `item_key`, not at the row id.** A re-import deletes and recreates channels, and the favorites survive because they point at the provider's own id (or tvg-id, or a hash of group and name for plain M3U).
- **Limits are in the database.** The 5-device and 5-sub-user caps are triggers with an advisory lock, not UI checks, so two phones registering at the same moment cannot both get in as number 5 and 6.
- **The cloud never sees the provider.** `sources.payload_cipher` is an opaque blob encrypted on the device. The server stores it and cannot read it. The price is a sync passphrase the user types on a new device (see below). The alternative, server-side encryption with Supabase Vault, is simpler but means a breach of our database leaks every user's IPTV login.
- **The parental PIN is not synced.** A 4-digit PIN has 10,000 possibilities, so a hash of it can be brute-forced in an instant. It is a convenience lock for a child, not a security boundary, and it stays on each device.
- **Times** are unix seconds in UTC on the device and `timestamptz` in Postgres.
- **Search** is an FTS4 table with an accent-insensitive tokenizer, rebuilt per source at the end of each sync inside the same transaction.

## API

There is no API of our own in phase 1. The app is a **client of the user's own provider**. The Xtream Codes calls below are the de-facto convention that providers expose to any player. There is no official spec, so check each call against the provider you test with. Never use MaxPlayer's own endpoints, even if they can be seen on the network.

### Against the user's provider (phase 1): 12 routes

| method path | does | who | input | output | flow |
| --- | --- | --- | --- | --- | --- |
| GET `{m3u_url}` | downloads the playlist, streamed to the parser | the app | the user's URL, custom User-Agent | M3U text | F01 |
| GET `{server}/player_api.php?username&password` | checks the login, returns account status and expiry | the app | username, password | JSON | F01 |
| GET `…&action=get_live_categories` | live categories | the app | | JSON list | F01, F02 |
| GET `…&action=get_live_streams` | all live channels | the app | optional `category_id` | JSON list | F02 |
| GET `…&action=get_vod_categories` | movie categories | the app | | JSON list | F04 |
| GET `…&action=get_vod_streams` | all movies | the app | optional `category_id` | JSON list | F04 |
| GET `…&action=get_vod_info` | one movie's detail | the app | `vod_id` | JSON | F04 |
| GET `…&action=get_series_categories` | series categories | the app | | JSON list | F05 |
| GET `…&action=get_series` | all series | the app | optional `category_id` | JSON list | F05 |
| GET `…&action=get_series_info` | seasons and episodes of one series | the app | `series_id` | JSON | F05 |
| GET `…&action=get_short_epg` | the next programs of one channel | the app | `stream_id`, `limit` | JSON | F02, F03 |
| GET `{server}/xmltv.php` or `{epg_url}` | the full guide as XMLTV, possibly gzipped | the app | credentials or URL | XML, streamed | F03, F09 |

Stream URLs themselves (live, movie, series and the catch-up "timeshift" form) are built from the source and handed to the player. They are not fetched by app code.

### Cloud (phase 2): 11 routes, all through Supabase with the user's token

| method path | does | who | input | output | flow |
| --- | --- | --- | --- | --- | --- |
| Auth: sign up | creates the account, sends the verification email | anyone | email, password | session | F01 |
| Auth: sign in | opens a session | anyone | email, password | session | F01 |
| Auth: reset password | sends the reset email | anyone | email | none | F01 |
| RPC `register_device` | registers or refreshes this device, enforces the 5-device cap | signed in | device key, name, platform | device id, or a limit error | F08 |
| `devices` list and delete | shows the devices and removes one | signed in, own rows | id | rows | F08 |
| `sub_users` CRUD | manages the 5 profiles | signed in, own rows | name, flags | rows | F08 |
| `sources` CRUD | stores the encrypted connection blobs | signed in, own rows | type, name, cipher blob | rows | F01, F08 |
| `favorites` CRUD | syncs favorites | signed in, own rows | kind, item key | rows | F06 |
| `settings` get and put | syncs language, player engine, guide schedule | signed in, own row | fields | row | F09 |
| POST Edge Function `verify-purchase` | checks a Play purchase with Google and sets `ads_removed` | signed in | purchase token | entitlement | S18 |
| POST Edge Function `delete-account` | deletes the user and cascades every row | signed in | none | none | account deletion |

Webhooks in: none in phase 1. In phase 2, optionally Google Play real-time notifications, to switch ads back on if a purchase is refunded.
Webhooks out: none.

Jobs:
- `epg-refresh`: WorkManager, every 6, 12, 24 or 48 hours as the user sets (0 means manual). Downloads the guide, replaces the future programs, keeps past programs only as far back as the channels' catch-up window (default 7 days), deletes the rest. Prefers an unmetered network.
- `source-refresh`: re-imports a playlist on demand and on launch if the last sync is older than a day. Runs in a single write transaction per source.
- Cloud: none.

## The parts that bite

- **Time zones and daylight saving.** XMLTV times carry their own offset (for example `+0100`), so convert each one to UTC while parsing. Xtream's short guide and the catch-up "timeshift" URL are commonly expressed in the provider's local time, not UTC. Test with a provider in another time zone than the phone, and across a daylight saving change.
- **Huge playlists.** 100,000+ entries is normal. Parse as a stream, insert in batches inside one transaction, show progress, list screens through Paging 3, and set a time budget (for example 50,000 entries in under 30 seconds on a mid-range phone) and measure it. This is a target to test, not a promise.
- **Idempotent imports.** Upsert by `(source_id, item_key)`. Running a sync twice must give the same database. Favorites survive because they point at `item_key`.
- **Plain HTTP.** Many providers serve over `http://`, and Android blocks cleartext traffic by default. The app needs a network security configuration that allows it for user-supplied hosts, and the add-source screen should say plainly when a source is not encrypted.
- **Credentials leak by accident.** M3U URLs often carry the username and password. Strip them from logs and crash reports, turn off Android cloud backup for the database (`allowBackup` and data extraction rules), and encrypt the credential columns as in the schema.
- **Provider quirks, the likely cause of the "403" review.** Providers may reject unknown User-Agents, block data-centre or mobile IPs, and cap simultaneous connections per account (often 1 to 3). Make the User-Agent a setting, close the stream as soon as the player leaves, and show the provider's error text instead of "failed".
- **Playback variety.** Live streams arrive as HLS, raw MPEG-TS over HTTP, or odd containers, often with redirects and wrong content types. Plan the fallback from ExoPlayer to libVLC from the start. It is the same decision as the original's "alternative player".
- **Guide matching.** Match programs to channels by `tvg-id` first, then by a normalised channel name. Expect channels with no guide, and show them without one.
- **Search.** Titles have accents, brackets and country tags. The FTS table needs a tokenizer that ignores accents, and ranking that favours prefix matches.
- **Races.** A guide refresh and a source refresh must not write at the same time. Use one write queue. In Postgres, the device cap needs the advisory lock, and `INSERT … ON CONFLICT` cannot be used for device registration, because the cap check fires before the conflict check (this is why `register_device` updates first).
- **Purchases.** Play Billing purchases must be acknowledged within three days or Google refunds them. Verify on the server before setting `ads_removed`, and handle the purchase arriving twice.
- **Device limit UX.** When the sixth device registers, show the list of the five and let the user remove one. Do not show a bare error.
- **Sync passphrase.** Client-side encryption means a second device cannot read the sources until the user enters the passphrase. If it is lost, the sources cannot be recovered and the user re-adds them. Say this on screen. Decide before building phase 2 whether that trade is acceptable.
- **GDPR and the store.** Google Play requires in-app account deletion and a web link for it when accounts exist. AdMob needs the consent form in the EU and UK. The Play Data safety form must match what the app really sends.
- **Store review of IPTV apps.** Ship with no playlist, no sample URLs and no suggestion of where to find streams, and say in the listing that no content is provided. This is not legal advice.
- **Multi-tenancy, rate limits, file uploads, realtime, email deliverability:** not applicable in phase 1. In phase 2 only email deliverability matters, so set up SPF, DKIM and DMARC for the sending domain before launch.

## Build order

1. **Vertical slice.** The core loop, ugly: paste an M3U URL, import it, see the channels, tap one, it plays.
   Screens: S03 (M3U only), S06 (flat list with categories), S12 (basic player).
   Tables: `source`, `category`, `channel`, `app_setting`.
   Routes: the M3U download.
   Done when a real playlist plays on a phone and on an Android TV emulator with the D-pad.

2. **Must-haves** (`features.csv`, priority must).
   - Xtream Codes login and import (S03 Xtream tab), all 12 provider routes except the optional ones.
   - Home and navigation (S05), full live list (S06), movies (S08, S09), series (S10, S11).
   - TV guide grid (S07) with the XMLTV parser.
   - Favorites (S13) and search (S14).
   - D-pad focus on every screen, since "optimised for TV" is a must.
   Tables: `movie`, `series`, `episode`, `epg_program`, `favorite`, `catalog_fts`, `profile`.
   Jobs: `source-refresh`.

3. **Should-haves.**
   - Settings (S15): language, guide update schedule, player choice setting.
   - Parental control (S16) with the `category_lock` table.
   - Audio and subtitle tracks in the player, catch-up from the guide, local M3U file source, channel logos and numbers.
   - Android TV and Fire TV packaging and store listing.
   Jobs: `epg-refresh`.

4. **Could-haves (phase 2, the cloud).**
   - Account (S02), sources and profiles (S04), devices and sub-users (S17), remove ads (S18), AdMob.
   - The libVLC engine behind the "alternative player" setting.
   Tables: all six cloud tables. Routes: all 11 cloud routes.

5. **Fixes from `replica-entrepreneur`**, once it has run. Candidates already visible: the 403 errors on mobile data from the App Store review, and a faster import for very large playlists.

## Open questions for you

1. **Android only?** The plan assumes Android phone, tablet, Android TV and Fire TV. iPhone and Apple TV mean a second app, so say now if they matter.
2. **Is an account needed at launch?** The recon says the original requires one. This plan lets the app work without it and adds it in phase 2. That is faster to ship, but it differs from the original.
3. **Ads or paid?** The plan follows the original: free with ads and a one-time "remove ads" purchase. A paid app with no ads would remove AdMob, consent handling and the purchase verification function.
