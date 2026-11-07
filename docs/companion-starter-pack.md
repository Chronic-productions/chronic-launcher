# Chronic Launcher — AI Companion Starter Pack (v1)

A complete v1 design for the launcher's AI companion: skill points, level-up evolution, and customization hints. Dark, minimal style throughout. This pack covers the companion system only — not the full launcher build — and is ready to drop into chronic-launcher once the repo rename is done.

## The companion at a glance

- The companion lives on the home screen and grows as you use the launcher.
- Core loop: use the launcher → earn skill points → spend points on customization → level up → the companion evolves → its hints get better.
- The companion suggests; it never changes anything on its own. You always confirm before a change is applied.
- Default style: near-black background, white and gray text, one accent color. The companion itself is monochrome plus that accent. Small footprint, no clutter.

## Skill points (SP)

Two numbers matter, and they are tracked separately:

- **Balance SP**: points you can spend. Spending never lowers your level.
- **Lifetime SP**: total points ever earned. This drives your level, even after you spend.

### Earning SP

| Action | SP |
| --- | --- |
| Open the launcher (daily check-in) | +5 per day |
| Apply a hint the companion suggested | +15 |
| Make a customization change (font, icon pack, theme, layout) | +10 each |
| 7-day streak of opening the launcher | +25 bonus |
| Level up | +50 bonus |

- Daily earning cap: 50 SP. This keeps progress steady and stops grinding.
- A first unlock is reachable in about 2 days of normal use.

### Spending SP

| Unlock | Cost |
| --- | --- |
| Font pack | 50 SP |
| Icon pack | 50 SP |
| Layout (grid style, dock style) | 75 SP |
| Theme | 100 SP |

- Hints themselves are always free. Applying one earns SP instead of costing it.
- Locked items show their cost; there are no hidden prices.

## Levels and evolution

Evolution changes **both** how the companion looks **and** what it can do and how it talks. Each milestone is automatic the moment the lifetime SP threshold is reached.

| Level | Lifetime SP | Look | What changes |
| --- | --- | --- | --- |
| 1 — Spark | 0 | A small monochrome dot | Short one-line hints. Suggests fonts and icons. |
| 5 — Glow | 250 | Simple shape with the accent color | Hints get specific ("try this font with these icons"). Remembers one preference. |
| 10 — Flare | 600 | Fuller shape, subtle animation | Suggests full themes and layouts, and explains why ("this font reads better at small sizes"). |
| 15 — Nova | 1,200 | Distinct silhouette, more expressive | Chains suggestions into sets (font + icons + layout together). Tone gets playful. Recalls past choices. |
| 20 — Zenith | 2,000 | Final form, full personality | Proactive suggestions, max one per day. Can preview full combinations before you apply them. |

- Personality grows with level: terse → helpful → playful → confident.
- Hint length grows with level too: one line at Spark, up to two short sentences at Nova and above.
- Rough pace at the 50 SP daily cap: level 5 in about 5 days, level 10 in about 12 days, level 15 in about 24 days, level 20 in about 40 days.

## Customization hints

Rules for all hints:

- Max one hint per day at levels 1–9, so it never nags.
- A hint never suggests something you already use.
- Applying a hint earns +15 SP. Ignoring one costs nothing.
- Every hint is one or two short sentences.

### Font hint examples

- "Try a rounded sans font — it reads softer on dark backgrounds."
- "Your app names are long — a condensed font fits more text on screen."
- "Mono font for the clock plus a clean sans for app names is a sharp combo."
- "This font is thin — it may be hard to read at small sizes. Try a slightly bolder one."

### Icon hint examples

- "Outline icons match a minimal dark home screen better than filled ones."
- "One icon pack across the whole drawer looks cleaner than mixed sets."
- "Round icons plus a dark wallpaper looks softer. Square icons look sharper."
- "Your icons and your font are clashing — try this icon pack with your current font."

### Combo hint examples (level 10+)

- "Try this as a set: condensed font, outline icons, and a 5-column grid."
- "Dark wallpaper, gray text, and one accent color would tie this screen together."

## Data the companion keeps

Small and local. No account, no cloud sync in v1.

- `lifetime_sp` — total earned, drives level.
- `balance_sp` — spendable points.
- `level` — derived from `lifetime_sp`.
- `streak_days` — consecutive days the launcher was opened.
- `unlocked_items` — fonts, icon packs, themes, layouts owned.
- `preferences` — what the user already uses and likes, so hints stay relevant.

## Out of scope for v1

- The launcher shell itself (home screen, app drawer) — this pack is only the companion system.
- Cloud sync, accounts, or payments.
- Auto-applying changes without confirmation.
