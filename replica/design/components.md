# Components

The recon had no screenshots to measure, so these specs are our own design for the screens in `recon.md`, written for two ways of using the app: touch on a phone, and a remote control on a TV. Anything marked "tune" is a first guess to check on a real device.

Tokens are named as in `tokens.json`. Sizes are dp (text in sp). Icons: Material Symbols (Apache 2.0), never the original's icons. Every label and empty-state text is written fresh in the build.

## Rules that apply to every component

- **Touch:** every tappable thing is at least 48 x 48 dp, even when it looks smaller.
- **Remote:** every interactive thing can take focus, and the focus ring is always visible. The ring is the `focus` colour, 3 dp wide, 2 dp outside the edge, and the item scales to 1.05 over 150 ms. On a phone with a keyboard or switch access, the same ring shows.
- **Focus order** follows reading order (left to right, top to bottom). Back always goes up one level, and from the top level it leaves the app. Focus is remembered when you come back to a list.
- **Not by colour alone:** locked, favorite, live and error states always have an icon or a word as well as a colour.
- **Screen reader (TalkBack):** every control has a spoken label that says what it does and its state ("Channel 12, News One, now playing Evening Report, favorite"). Lists announce position. Dialogs take focus and return it on close.
- **Reduced motion:** when the system asks for it, scale and slide animations become instant. The focus ring stays.

## Button

```
Button
  variants  primary, secondary, ghost, danger
  sizes     md 48 (phone), lg 56 (TV). Text buttons keep a 48 touch area.
  states    default, focused (ring), pressed, disabled, loading
  tokens    primary: bg accent, text on-accent. secondary: bg surface-raised, text text.
            ghost: no bg, text accent. danger: bg danger, text on-accent. radius md, font base/600
  a11y      role button. Loading keeps the label and announces "loading". Disabled says why when it can.
  used on   S02, S03, S09, S11, S16, S18
```

## Text field and password field

```
TextField
  variants  text, password, URL, search
  sizes     height 56 phone, 64 TV
  states    default, focused, filled, error, disabled
  tokens    bg surface, border border-input (1 dp, 2 dp when focused in accent), text text,
            placeholder text-muted, error border and message in danger, radius md, font base
  a11y      visible label above the field (not only a placeholder), error text linked to the field,
            password has a show/hide toggle with a spoken label. On TV the field opens the system
            keyboard on select, and typing a long URL can be done by the phone-as-keyboard of the TV.
  used on   S02, S03, S14
```

## Navigation (phone: bottom bar, TV: side rail)

```
Navigation
  variants  phone bottom bar (Live, Movies, Series, Favorites, Settings), TV side rail
  sizes     phone bar 64 high. TV rail 72 wide, expands to 220 with labels when focused
  states    unselected, selected (accent icon, indicator, bold label), focused
  tokens    bg surface, selected accent, unselected text-muted, border top border
  a11y      role tab bar, selected state announced. On TV, Right from the rail moves into the content.
            Search sits at the top of the content, not in the rail.
  used on   S05 and all the main screens
```

## Category list

```
CategoryList
  variants  chips (phone, horizontal scroll), vertical list (TV, left column)
  sizes     chip 40 high with a 48 touch area. TV row 56 high
  states    default, selected, focused, locked (padlock icon plus the word "Locked" for screen readers)
  tokens    default bg surface-raised, selected bg accent with text on-accent, radius pill for chips and md for rows
  a11y      selected state announced, locked announced, count of items spoken when known
  used on   S06, S08, S10
```

## Channel row

```
ChannelRow
  variants  with logo and current program, compact (favorites)
  sizes     phone 64 high. TV 80 high
  states    default, focused, favorite (filled star), locked, playing now (accent bar on the left), no guide data
  tokens    bg surface, focused bg surface-raised plus ring, title text base/600, program text-muted sm,
            progress bar of the current program in accent on border
  anatomy   logo 48 square (or the first letter on surface-raised if the logo fails), channel number,
            name, current program title, thin progress bar
  a11y      one spoken sentence for the row. Favorite is a separate action: a star button on a phone,
            long-press of the select button on a TV (the list shows a hint the first time).
  used on   S06, S13, S14
```

## Poster card

```
PosterCard
  variants  movie, series
  sizes     aspect 2:3. Width fills the column: 2 columns on a phone, 4 on a tablet, 6 on a TV
  states    default, focused (ring and scale), loading (grey block), image failed (title on a plain block)
  tokens    bg surface-raised, radius md, title text sm/600 under the poster, one line, then text-muted xs for the year
  a11y      spoken as "Movie, title, year". Never put the only copy of the title inside the image.
  used on   S08, S10, S14
```

## Guide grid (EPG)

```
EpgGrid
  variants  phone (scrolls both ways), TV (focus moves cell by cell)
  sizes     time scale 3 dp per minute on a phone and 5 on a TV (tune). Row 56 phone, 72 TV.
            Channel column 120 phone, 200 TV, fixed on the left
  states    program cell: default, focused, now (accent top edge), past with catch-up (replay icon),
            past without catch-up (dimmed), no data (a plain row that says "No guide")
  tokens    cell bg surface, border border, now line accent 2 dp, text text, time text-muted xs
  a11y      a cell is spoken as "channel, program, start to end time, now / replay available".
            Times are shown in the viewer's own time zone.
  used on   S07
```

## Player controls

```
PlayerControls
  variants  phone (touch overlay), TV (remote overlay)
  states    hidden, visible, buffering (spinner at the centre), error (message plus a retry and a
            "try the other player" button)
  tokens    scrim: black at 70% behind the controls, from the edges inward. Text text.
            Contrast was checked against the worst case (white video), see overlay-worst
  anatomy   top: back, title, current program. Centre: play or pause. Bottom: seek bar (not for live),
            audio and subtitles, aspect ratio, channel up and down (live), favorite
  behaviour hides after 4 seconds of no input, any key or tap shows it. On TV, Up and Down change
            channel while the overlay is hidden. The first Back press closes the overlay, the second leaves.
  a11y      every icon button has a spoken label. Controls stay available when a screen reader is on.
  used on   S12
```

## Track picker

```
TrackPicker
  variants  audio, subtitles, aspect ratio, player engine
  states    list with the current choice marked by a check and the word "Selected"
  tokens    bg surface-raised, radius lg, shadow pop. On a phone it is a bottom sheet, on a TV a side panel
  a11y      focus goes to the current choice, Back closes
  used on   S12
```

## PIN pad

```
PinPad
  variants  set (enter twice), enter
  states    empty, filling (dots), wrong (shake, or a short message when motion is reduced), locked out for 30 seconds after 5 wrong tries
  tokens    keys bg surface-raised, text xl/700, dots accent, error danger
  a11y      keys are real buttons with spoken digits, the PIN is never read back. On a TV the remote's number keys also work
  used on   S16
```

## Dialog and toast

```
Dialog
  variants  confirm, destructive confirm, info
  tokens    bg surface-raised, radius lg, shadow pop, title lg, body base, buttons right aligned (phone) or stacked (TV)
  states    open, with a default focused button (never the destructive one)
  a11y      focus is trapped and returns to where it came from. Back closes the dialog.

Toast
  variants  info, success, error
  tokens    bg surface-raised, a leading icon in success or danger or accent, text sm, shown 4 seconds
  a11y      announced politely. Anything the user must act on is a dialog, not a toast.
  used on   all screens
```

## Source card (new)

```
SourceCard
  states    ok (last synced time), syncing (progress), failed (reason in plain words and a retry)
  tokens    bg surface, radius md, status icon in success, accent or danger
  used on   S04
```

## Badge, empty state, progress (new)

```
Badge        LIVE, locked, HD. Pill, xs/500, bg surface-raised, text text, an icon where it has one.
EmptyState   icon, one sentence on what is missing, one primary action ("Add a source"). Never blames the user.
Progress     linear (accent on border) and a spinner. A sync shows the count ("12,400 of 50,000 channels"), not only a spinner.
```

## Settings row (new)

```
SettingsRow
  variants  navigates, toggle, picker, info
  sizes     56 phone, 72 TV
  states    default, focused, disabled
  tokens    bg surface, divider border, title base, value text-muted sm
  a11y      toggle announces on or off. The row is one focus stop.
  used on   S15, S17
```

## Icons

Material Symbols, rounded, 24 dp (32 on TV). No emoji as icons. The app logo and the launcher icon are made in `replica-brand`.

## Not decided yet

- Light theme. The system is dark only. A light theme is a second set of colour values with the same names, and `contrast.py` must pass for it too.
- The palette is now KrakenTV's, measured from the logos in `replica/brand/`: orchid `accent` for actions and selection, neon green `accent-2` only for "now" signals (the playing bar, the progress of the current program, the guide's now line), and the logo's red as a lighter `danger`. The logos themselves (`krakentv-logo.png`, `krakentv-wordmark.png`) have black and white outlines made for dark backgrounds. The launcher icon and the store assets are still to make (replica-brand).
- Fonts: Inter is open (SIL OFL) and is the plan. Until the font files are in the project the theme uses the system font.
