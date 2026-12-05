# Recon map: MaxPlayer: IPTV M3U Player (Android phone, tablet and TV)

Scope: the core loop of the Android app. Add your own M3U or Xtream Codes source, browse live TV, movies and series, use the TV guide, and play. Account sync, parental controls and the other platforms are listed but ranked below the core.
For: assumed to be the user's own product, to be rebranded before launch. To confirm.
Date: 2026-12-03

## How reliable this map is

The sources are store listings. They list features but none of them describes the screens, and the screenshots are marked "for illustration only". So **features are confirmed, screens and flows are inferred** from the feature list and from how IPTV players usually work. Every screen below is marked `inferred`. The layouts, the exact number of clicks and the real empty and error states need a walkthrough of the user's own copy of the app (screenshots into `replica/screens/`). No help center, changelog or API docs were found publicly.

## Sources

| # | source | URL | notes |
| --- | --- | --- | --- |
| 1 | Google Play listing | https://play.google.com/store/apps/details?id=tv.maxplayer.android | MaxPlayer: IPTV M3U Player, developer E Galactic e.U., 1M+ downloads, 4.0 stars from 2.81K reviews, updated 15 Nov 2026. Feature list and platform list. No price or purchase details shown. |
| 2 | App Store listing | https://apps.apple.com/us/app/maxplayer/id1660982028 | 3.4 stars from 20 ratings. Version history: 1.1.3 option to remove ads, 1.2.3 multi-language, 1.2.9 alternative player selection, 1.2.11 latest. Needs a MaxPlayer account. Links a Discord, privacy policy and terms. |
| 3 | Microsoft Store listing | https://apps.microsoft.com/detail/9njp3ph1hxl6?hl=en-US | Login requires an account created at my.maxplayer.tv. Developer site maxplayer.tv. |
| 4 | BlueStacks listing | https://www.bluestacks.com/campaign/tv.maxplayer.android/pt-br/ | Repeats the Play feature list. Mentions an embedded tutorial video that was not reviewed. |
| 5 | Official site maxplayer.tv | https://maxplayer.tv | Could not be fetched in this session. Needs a look by hand: pricing, FAQ, tutorials. |

## Core loop

You bring your own M3U playlist or Xtream Codes account and the app turns it into a clean TV experience: channels with a guide, movies, series and catch-up, on a phone or on the big screen, with favorites and search.

## Screens

All rows are `inferred` unless stated.

| ID | screen | route / how to reach | purpose | key components | states seen |
| --- | --- | --- | --- | --- | --- |
| S01 | Splash and loading | app start | open the app, restore the session | logo, spinner | loading |
| S02 | Sign in and create account | first run if an account is required (confirmed on iOS and Windows) | account for multi-device use | email and password fields, buttons | empty, error (wrong password), loading |
| S03 | Add source | first run or Settings, Sources | connect an M3U URL, an M3U file or Xtream Codes login | source type picker, URL field, server/user/password fields, name field | empty, invalid URL, auth failed, loading, success |
| S04 | Sources and profiles | Settings or the first screen after sign in | switch between sources and sub-users | source list, profile avatars, add and delete | empty, filled |
| S05 | Home | after a source is loaded | entry to Live, Movies and Series | tabs or nav, recent and favorites rows | empty, loading, filled |
| S06 | Live TV list | Home, Live | browse channels by category | category list, channel row (logo, name, current program), search icon | loading, filled, empty category, locked category |
| S07 | TV guide (EPG) grid | Live, Guide | see what is on now and next | time grid, channel column, program cells, now line | loading, filled, no EPG data |
| S08 | Movies list | Home, Movies | browse VOD by category | category chips, poster grid | loading, filled, empty |
| S09 | Movie detail | tap a poster | see info and start playback | poster, title, plot, play button, favorite button | loading, filled |
| S10 | Series list | Home, Series | browse series by category | category chips, poster grid | loading, filled, empty |
| S11 | Series detail | tap a series | pick a season and episode | season picker, episode list, play button | loading, filled |
| S12 | Player | tap any channel, movie or episode | full screen playback | video surface, play and pause, seek bar, audio and subtitle picker, aspect ratio, channel up and down, catch-up control | buffering, playing, stream error, ended |
| S13 | Favorites | Home or nav | quick access to saved channels | favorite channel list | empty, filled |
| S14 | Search | search icon | find a channel, movie or series by name | search field, results by type | empty, results, no results |
| S15 | Settings | nav | language, player choice, EPG update schedule, ads, account | settings rows, pickers | default |
| S16 | Parental control | Settings | PIN to lock categories or the app | PIN setup, PIN pad prompt | not set, set, wrong PIN |
| S17 | Devices and sub-users | Settings, account | manage up to 5 devices and 5 sub-users | device list, sub-user list, remove buttons | filled, limit reached |
| S18 | Remove ads | Settings or a banner | one-time purchase to remove ads | purchase dialog | default, purchased |

## Flows

```
F01 First run: from install to the first channel playing
    S01 -> S02 -> S03 -> S05 -> S06 -> S12
    happy path clicks: about 8 plus typing the credentials (to verify on a real copy)
    edge: invalid M3U URL, Xtream login refused, 403 error on mobile data or slow Wi-Fi
    (one App Store review reports constant 403 errors on cellular), very large playlist,
    expired subscription at the provider

F02 Watch a live channel
    S05 -> S06 -> S12
    happy path clicks: 3 (inferred)
    edge: stream fails, then switch to the alternative player (release note 1.2.9)

F03 Use the TV guide and catch-up
    S06 -> S07 -> S12
    edge: no EPG data for a channel, the provider offers no catch-up for that channel

F04 Watch a movie
    S05 -> S08 -> S09 -> S12

F05 Watch a series episode
    S05 -> S10 -> S11 -> S12

F06 Favorite a channel and find it again
    S06 -> (favorite) -> S13 -> S12   and   S14 -> S12

F07 Lock content with parental controls
    S15 -> S16 -> S06 (locked category asks for the PIN)

F08 Add a device or a sub-user
    S15 -> S17
    edge: sixth device or sixth sub-user (limit reached)

F09 Set how often the TV guide updates
    S15 (EPG update schedule)
```

## Components

| component | variants | states | used on |
| --- | --- | --- | --- |
| Button | primary, secondary, text | default, focused, pressed, disabled, loading | all |
| Text and password field | text, password, URL | empty, filled, error | S02, S03 |
| Tabs or top navigation | phone, TV | selected, focused | S05 |
| Category list or chips | list, chips | selected, locked | S06, S08, S10 |
| Channel row | with logo, with current program | default, focused, favorite, locked | S06, S13, S14 |
| Poster card | movie, series | default, focused | S08, S10, S14 |
| EPG grid | now, past, future | focused, selected | S07 |
| Player controls overlay | phone, TV remote | visible, hidden | S12 |
| Track picker | audio, subtitles, aspect | open, closed | S12 |
| PIN pad | set, enter | empty, wrong | S16 |
| Dialog and toast | confirm, error, info | open | all |
| TV focus ring | all focusable items | focused | all (TV) |

## Inferred data model

```
Account     id, email, password_hash, created_at
            evidence: S02, Apple and Microsoft listings ("requires a MaxPlayer account")
            confidence: high

Device      id, account_id, name, platform, last_seen   (limit 5 per account)
            evidence: "up to 5 devices" in all listings
            confidence: high

SubUser     id, account_id, name, pin (nullable), parental_level   (limit 5 per account)
            evidence: "5 sub-users", "parental controls"
            confidence: medium (what a sub-user keeps separate is a guess)

Source      id, account_id, type (m3u | xtream), name, url or server, username, password, epg_url, last_sync
            evidence: S03, "M3U playlists or Xtream Codes API"
            confidence: high for the fields, guess for whether sources live in the account or on the device

Category    id, source_id, kind (live | movie | series), name, locked
            confidence: high (every IPTV format has categories)

Channel     id, source_id, category_id, name, logo_url, stream_url, epg_channel_id, catchup_days
            evidence: S06, S07, "catch-up TV"
            confidence: high

Movie       id, source_id, category_id, title, poster_url, plot, stream_url
Series      id, source_id, category_id, title, poster_url, plot
Episode     id, series_id, season, number, title, stream_url
            confidence: medium (fields come from how Xtream Codes returns VOD)

EpgProgram  id, epg_channel_id, start_at, end_at, title, description
            evidence: S07, "scheduled EPG updates"
            confidence: high

Favorite    id, sub_user_id, kind, item_id
            evidence: S13
            confidence: high

Setting     sub_user_id or device_id, language, player_engine, epg_update_schedule, ads_removed
            evidence: release notes 1.2.3 and 1.2.9, EPG scheduling, ad removal
            confidence: medium
```

Relationships: Account 1-n Device, Account 1-n SubUser, Account 1-n Source, Source 1-n Category, Category 1-n Channel / Movie / Series, Series 1-n Episode, Channel 1-n EpgProgram (through epg_channel_id), SubUser 1-n Favorite.

## Feature matrix

See `features.csv`. Must: 11, should: 9, could: 9, skip: 6.

## Out of scope (cannot or should not be cloned)

- **Channels, streams and subscriptions.** The original provides none and says so. The clone should not bundle, link to or recommend playlists either.
- **The MaxPlayer name, logo, store art, copy and the my.maxplayer.tv account service.** The clone gets its own brand and its own account system (replica-brand).
- **Other platforms in the first version:** iPhone, iPad, Apple TV, Samsung Tizen, LG webOS and Windows are separate codebases. Android phone, tablet, Android TV and Fire TV share one build.
- **Their user base and ad revenue.**
- **Legal note:** an IPTV player is a legal product, but what people load into it is their responsibility. Stores review IPTV apps closely, so the listing should say clearly that no content is provided. This is not legal advice.

## Size

Screens 18, flows 9, entities 11. Hard parts: video playback of mixed stream types (HLS, TS and others, with a fallback player), parsing and searching very large playlists quickly, an EPG parser (XMLTV) with scheduled updates and channel matching, Xtream Codes API integration including catch-up URLs, and TV remote focus navigation. Size: **M** for a core Android phone and TV app without an account, **L** with the account, devices and sub-users, **XL** for every platform listed.
