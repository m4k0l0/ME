# Build log: KrakenTV (Android)

| ID | Screen | Status | Missing / notes |
|----|--------|--------|-----------------|
| S03 | Add M3U source | partial | Written. No local file import, no Xtream login, no edit/delete source. Uncompiled. |
| S06 | Live channel list | partial | Written. Paging 3 + category chips. No search, favorites, EPG, TV grid layout. Uncompiled. |
| S12 | Player | partial | Written. Media3 default controls; custom controls, audio/subtitle picker, channel zapping missing. Uncompiled. |

## Verified vs not
- Verified (run here): `core` module, 27 unit tests (parser, item keys, URL redaction, URL validation), mutation-checked; SQL schemas on SQLite and Postgres; design tokens pass WCAG AA.
- Checked only for syntax: Android Kotlin (no parse errors), XML well-formed, all string keys exist in EN and ES.
- NOT verified: Gradle sync, Compose/Room/Media3 compilation, any run on a device. The sandbox blocks Google and Maven hosts, so no Android SDK. Expect a few compile errors on first build.

## Harder than it looked
- Room wraps checked exceptions inside transactions: `ImportFailure` is a RuntimeException.
- No launcher icon or TV banner yet (replica-brand step).
