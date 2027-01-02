# Chronic Launcher

An Android launcher with an **AI companion** that earns skill points, levels up,
and evolves as you use it. Dark, minimal style throughout.

> The companion suggests; it never changes anything on its own.
> You always confirm before a change is applied — except look rotation,
> which the companion does on its own every few days (free, and you can
> turn it off in Settings).

## What is in v1

- **Launcher home screen** (`MainActivity`) — swipeable pages and a dock:
  page 1 is the companion panel + folders, page 2 is all apps A–Z, and
  you can add custom pages (7 pages max) with pinned apps/folders
  (long-press an app/folder → "Add to page…"; long-press empty space or
  Settings → Home pages to add/rename/move/delete pages and pick a
  start page). Page dots sit above the dock, Home returns to page 1,
  and pages can be turned off in Settings for the old single
  scrolling home. Tap an app to launch it.
- **Home-page widgets** (`HomeWidgets.kt`) — real Android app widgets
  on the Folders page and custom pages (All apps stays a clean A–Z
  list): tap "+ Widget" in a page header or long-press empty space →
  "Add widget…", pick from a searchable list, approve the system
  bind screen if asked, and finish the widget's own setup if it has
  one. Widgets stack above the page grid (4 per page max); tap a
  widget's ✎ handle to resize (width × height in cells) or remove
  it. Placements persist across updates; a widget whose app is
  uninstalled shows a removable placeholder.
- **AI companion panel** — shows skill points (balance + lifetime), level,
  current evolution stage, progress to the next stage, and today's hint.
- **Companion logic** (`Companion.kt`, `CompanionStore.kt`) — skill points,
  levels, and evolution, exactly as designed in
  [`docs/companion-starter-pack.md`](docs/companion-starter-pack.md).
- **Settings / hints screen** (`SettingsActivity`) — current setup, unlock shop
  (spend SP on font packs, icon packs, layouts, themes), and the font/icon
  customization hints from the starter pack.
- **Dark minimal theme** — near-black background, white/gray text, one accent
  color (`#7C6CFF`).
- **Automatic look rotation** (`ThemeRotation.kt`) — every few days the
  AI companion changes the icons and background theme **on its own**
  (Smoke → Violet Night → Ember → Frost → Midnight → Forest → Crimson,
  then back around). Free, no SP.
  It announces each change in the companion panel ("New look today…").
- **Weekly suggestions** (`Suggestions.kt`) — the companion watches how
  the launcher is actually used (which apps get opened, when) and turns
  that into little subtle suggestions through the week, matched to its
  evolution stage. Suggestions only — you confirm before one is applied.
- **Detailed companion avatars** (`CompanionAvatarView.kt`) — each
  evolution stage is a code-drawn character (glowing body, eyes, aura,
  particles, wings/halo/flame hair/star crown/jets/crown), auto-applied
  on evolution.
- **Avatar customization** (`AvatarCustomization.kt` +
  `AvatarCustomizeActivity.kt`) — tap the avatar (or Settings →
  Companion avatars) for a live-preview editor per stage: 16 free
  color palettes + classic body colors, 7 eye styles, 5 mouths,
  feather/flame/crystal wings, halo/crown/antenna/horns/bow/
  headphones, glow/particle/ring/flame auras, blush, crest, and
  background circle. Browsing is free; Apply saves and earns
  customization SP once per exact look per day. Reset returns to the
  stage default. Existing style+color choices migrate in unchanged.
- **Premium-ready, no payments yet** — some options (Cosmic Dragon /
  Infinity Shade / Supernova / Zenith Prime palettes, galaxy/spiral
  eyes, fang grin, dragon/aurora wings, galaxy headphones, dragon
  horns, cosmic crown, supernova/rainbow auras, infinity/dragon
  crests, nebula background) are flagged `Tier.PREMIUM` in
  `AvatarCustomization.kt` and shown locked ("Premium — coming
  soon"). To sell a pack later: verify the purchase with whatever
  billing JP chooses, then set the `premium_avatar_pack_unlocked`
  preference — every premium option unlocks, no other code change.
  Until then there is no store, checkout, or charge of any kind.
- **Detailed icon tiles** — gradient tile, glow stroke, top shine and
  inner shadow around a duotone app glyph that stays recognizable.
- **40 collectible drop look series** (`DropLooks.kt`) — Common 16,
  Rare 12, Epic 8, Legendary 4 (Blood Moon, Emerald Void, Solar Gold,
  Neon District, Event Horizon, Zenith Prime, …). Looks drop randomly
  at daily check-in (20–30%) and level-ups (35%), and always on
  evolution. No duplicates; a completed collection converts drops to
  bonus SP. Owned vs locked (???) collection in Settings; tap to equip.
  The 8 starter looks are owned by default, and auto-rotation only
  cycles through looks you own.

All companion data is small and local (SharedPreferences). No account, no
cloud sync in v1.

## Automatic look rotation

The companion cycles through seven dark minimal looks:

| Look | Icons | Background |
| --- | --- | --- |
| Smoke | Monochrome outline, gray | Soft black gradient |
| Violet Night | Filled, violet accent | Deep night gradient |
| Ember | Round, warm ember accent | Dark warm gradient |
| Frost | Square, cool frost accent | Dark blue gradient |
| Midnight | Filled, deep blue accent | Dark navy gradient |
| Forest | Outline, forest green accent | Dark green gradient |
| Crimson | Round, dark rose accent | Dark crimson gradient |

- Default: rotation **on**, every **3 days**. Change it in
  Companion Settings → Auto-rotation: on/off toggle, and an interval
  picker (every 2 / 3 / 5 / 7 days).
- **Change my look now** button in Settings applies the next look
  immediately — also free.
- Rotation never costs skill points and never touches your level.
  The companion only changes the *look*; everything else (fonts, layouts,
  shop unlocks) still needs your confirmation, as in v1.

## Weekly suggestions

The companion watches how the launcher is actually used — which apps get
opened, when, and which suggestions were applied — and turns that into
little subtle suggestions through the week. Everything is local
(SharedPreferences); no account, no cloud.

- **One suggestion per day at most**, a different kind each day: Monday
  is your morning app offered a dock spot, Wednesday is a layout idea,
  Friday is a combo (font + icons + layout) once combos unlock at
  level 10, Sunday is a quiet recap of your week. Suggestions match
  the companion's level — short one-liners at Spark, specific once it
  remembers a preference (level 5), sets from level 15, proactive
  from Glow (level 20) up.
- **Suggestions only — you confirm.** Nothing is applied without a tap
  (look rotation is the one automatic exception). Applying a suggestion
  earns **+15 SP**, same as applying a hint. Dismissing one costs
  nothing, and the companion won't nag with the same one again.
- **Controls** in Companion Settings → Weekly suggestions: on/off toggle,
  and how often — a few times a week (Mon, Wed, Fri) or every day.
  Default: on, a few times a week.

## The companion

The companion levels from **1 to 99**. Each level costs a little more
lifetime SP than the last (level 2 is 30 SP, and every level after
that costs 1 SP more), so level 99 takes 7,693 lifetime SP in total —
a long-term goal. A named **evolution** lands every 20 levels, with
the final form at 99:

| Level | Lifetime SP | Stage | What changes |
| --- | --- | --- | --- |
| 1 | 0 | Spark | A small monochrome dot. Short one-line hints. |
| 20 | 741 | Glow | Simple shape with the accent color. Hints get specific, previews unlock. +100 SP evolution bonus. |
| 40 | 1,911 | Flare | Fuller shape, subtle animation. Themes, layouts, suggestion sets. +150 SP bonus. |
| 60 | 3,481 | Nova | Distinct silhouette, more expressive. Two hints a day. +200 SP bonus. |
| 80 | 5,451 | Quasar | Bright core with an orbit ring. Weekly suggestion plan. +300 SP bonus. |
| 99 | 7,693 | Zenith | Final form, full personality. Proactive suggestions, three hints a day. +500 SP bonus. |

Evolution changes **both** how the companion looks **and** what it can do and
how it talks (terse → helpful → playful → confident → wise).

Between evolutions, **level perks** unlock on their own: Memory at
level 5 (dock suggestions), Combos at 10 (combo hints, themes,
layouts), Sets at 15, then bigger earnings — the daily SP cap rises
200 → 260 (level 25) → 325 (50) → 400 (75) → 500 (99), the streak
bonus grows at 35 and 70, customization earns +15 SP from 45,
check-in earns +10 from 65, and applying a hint earns +20 from 85.

The unlock shop also sells **companion upgrades** — cosmetic
unlocks that open at set levels (Accent Trail at 10, Glow Aura at
20, Orbit Ring at 30, Flare Halo at 40, Twin Orbit at 55, Nova Core
at 70, Quasar Beam at 85, and the Zenith Crown at 99).

### Earning skill points

| Action | SP |
| --- | --- |
| Open the launcher (daily check-in) | +5 per day |
| Apply a hint the companion suggested | +15 |
| Apply a suggestion the companion made | +15 |
| Make a customization change | +10 each |
| 7-day streak of opening the launcher | +25 bonus |
| Evolve (levels 20/40/60/80/99) | +100 / +150 / +200 / +300 / +500 bonus |

Daily earning cap: 200 SP at first, rising with level perks to 500 SP at
level 99 (evolution bonuses are not capped).

### Spending skill points

| Unlock | Cost |
| --- | --- |
| Font pack | 50 SP |
| Icon pack | 50 SP |
| Layout (grid style, dock style) | 75 SP |
| Theme | 100 SP |

Hints are always free. Spending never lowers your level.

## Build it (on your laptop)

No APK is built or signed here by hand. GitHub builds one for you on
every push (see the next section), or you can build it on your machine.

1. Open this repo in **Android Studio** (it will download Gradle 8.7 and the
   Android Gradle Plugin the first time).
2. Let the Gradle sync finish, then **Build → Make Project**.
   (Or run `./gradlew assembleDebug` from a terminal once Android Studio has
   generated the Gradle wrapper.)
3. Connect your phone with USB debugging on, then **Run → Run 'app'**,
   or install the debug APK from `app/build/outputs/apk/debug/`.

Minimum supported Android: 8.0 (API 26). Target: Android 14 (API 34).

## Get the APK without Android Studio

Every push to `main` builds the debug APK in the cloud (GitHub Actions),
so no Android Studio is needed — handy on a Snapdragon/ARM laptop, where
Android Studio isn't officially supported.

1. Open the repo on GitHub → **Actions** tab → the latest
   **Build debug APK** run (green check = good).
2. Scroll to **Artifacts** and download
   **chronic-launcher-debug-apk** (a zip — unzip it to get
   `app-debug.apk`).
3. On your phone, open the downloaded APK. Android will ask to allow
   installing from your browser/files app — allow it for this install.
4. Once installed, press Home → pick **Chronic Launcher** → **Always**.

The APK is a debug build, not signed for the Play Store — it's only for
installing on your own phone.

### Signing / updates

All builds (debug and release) are signed with one stable key so updates
install over the existing app. The keystore is stored base64-encoded in
`app/signing/chronic.keystore.b64.txt` and decoded by the build script;
alias `chronic`, password `chroniclauncher` (intentionally public — this
is a free beta app, and a stable signature matters more than key secrecy
here). Builds before v0.1.3 used throwaway per-runner debug keys, so
updating from those to v0.1.3+ requires uninstalling the old app once
first (which resets SP/level/folders); every update after that installs
in place.

## Use it as your launcher

1. Install the app on your phone.
2. Press the Home button — Android will ask which launcher to use.
   Pick **Chronic Launcher**, then **Always**.
   (Or: Settings → Apps → Default apps → Home app → Chronic Launcher.)
3. Open the launcher each day to check in (+5 SP). Apply a hint to earn +15 SP.

To go back to your old launcher, repeat step 2 and pick the other one.

## Project layout

```
chronic-launcher/
├── README.md
├── docs/
│   └── companion-starter-pack.md   # the companion design (authoritative)
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradle/wrapper/gradle-wrapper.properties
└── app/
    ├── build.gradle.kts
    └── src/main/
        ├── AndroidManifest.xml     # HOME launcher activity
        ├── java/com/chronicproductions/launcher/
        │   ├── MainActivity.kt     # home screen: grid, dock, companion panel
        │   ├── AppAdapter.kt       # app grid / dock list
        │   ├── Companion.kt        # SP, levels, evolution, hints
        │   ├── CompanionStore.kt   # local-only companion data
        │   ├── ThemeRotation.kt    # automatic look rotation (icons + themes)
        │   ├── Suggestions.kt      # weekly suggestions (usage-based, stage-matched)
        │   └── SettingsActivity.kt # unlock shop + hints screen
        └── res/
            ├── layout/             # activity_main, activity_settings, item_app
            ├── values/             # colors, strings, dark theme
            └── drawable/           # companion dot, card background
```

## Support

Chronic Launcher is free. If you like it and want to support development,
you can tip on Chime: **$chronicup** (open the Chime app → Pay → search
$chronicup). There's also a Support / Donate button in the app's Settings
that copies the $ChimeSign for you. Thank you!

Questions, bugs, or ideas? Email **jpkosinski004@gmail.com** (there's also a
Contact / Email button in the app's Settings).

## Out of scope for v1

- Cloud sync, accounts, or payments (premium avatar options are
  defined and locked, but nothing can be bought yet — see above).
- Auto-applying anything except look rotation (rotation is the one
  automatic change, and it can be turned off in Settings).
- Real font/icon packs (the shop unlocks placeholders; real packs come later).
