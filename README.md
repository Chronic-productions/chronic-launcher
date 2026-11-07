# Chronic Launcher

An Android launcher with an **AI companion** that earns skill points, levels up,
and evolves as you use it. Dark, minimal style throughout.

> The companion suggests; it never changes anything on its own.
> You always confirm before a change is applied.

## What is in v1

- **Launcher home screen** (`MainActivity`) — app grid (4 columns) and a dock,
  built from the apps installed on the phone. Tap an app to launch it.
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

All companion data is small and local (SharedPreferences). No account, no
cloud sync in v1.

## The companion

| Level | Lifetime SP | Stage | What changes |
| --- | --- | --- | --- |
| 1 | 0 | Spark | A small monochrome dot. Short one-line hints. |
| 5 | 250 | Glow | Simple shape with the accent color. Hints get specific. |
| 10 | 600 | Flare | Fuller shape, subtle animation. Themes, layouts, combo hints. |
| 15 | 1,200 | Nova | Distinct silhouette, more expressive. Suggestion sets. |
| 20 | 2,000 | Zenith | Final form, full personality. Proactive suggestions. |

Evolution changes **both** how the companion looks **and** what it can do and
how it talks (terse → helpful → playful → confident).

### Earning skill points

| Action | SP |
| --- | --- |
| Open the launcher (daily check-in) | +5 per day |
| Apply a hint the companion suggested | +15 |
| Make a customization change | +10 each |
| 7-day streak of opening the launcher | +25 bonus |
| Level up | +50 bonus |

Daily earning cap: 50 SP (level-up bonuses are not capped).

### Spending skill points

| Unlock | Cost |
| --- | --- |
| Font pack | 50 SP |
| Icon pack | 50 SP |
| Layout (grid style, dock style) | 75 SP |
| Theme | 100 SP |

Hints are always free. Spending never lowers your level.

## Build it (on your laptop)

No APK is built or signed here — building happens on your machine.

1. Open this repo in **Android Studio** (it will download Gradle 8.7 and the
   Android Gradle Plugin the first time).
2. Let the Gradle sync finish, then **Build → Make Project**.
   (Or run `./gradlew assembleDebug` from a terminal once Android Studio has
   generated the Gradle wrapper.)
3. Connect your phone with USB debugging on, then **Run → Run 'app'**,
   or install the debug APK from `app/build/outputs/apk/debug/`.

Minimum supported Android: 8.0 (API 26). Target: Android 14 (API 34).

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
        │   └── SettingsActivity.kt # unlock shop + hints screen
        └── res/
            ├── layout/             # activity_main, activity_settings, item_app
            ├── values/             # colors, strings, dark theme
            └── drawable/           # companion dot, card background
```

## Out of scope for v1

- Cloud sync, accounts, or payments.
- Auto-applying changes without confirmation.
- Real font/icon packs (the shop unlocks placeholders; real packs come later).
