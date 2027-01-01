# Chronic Launcher — AI Companion Starter Pack (v1)

A complete v1 design for the launcher's AI companion: skill points, level-up evolution, and customization hints. Dark, minimal style throughout. This pack covers the companion system only — not the full launcher build — and is ready to drop into chronic-launcher once the repo rename is done.

## The companion at a glance

- The companion lives on the home screen and grows as you use the launcher.
- Core loop: use the launcher → earn skill points → spend points on customization → level up → the companion evolves → its hints get better.
- The companion suggests; it never changes anything on its own. You always confirm before a change is applied. (The one exception is look rotation, which changes icons and background themes on its own every few days.)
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
| Apply a suggestion the companion made | +15 |
| Make a customization change (font, icon pack, theme, layout) | +10 each |
| 7-day streak of opening the launcher | +25 bonus |
| Evolve (levels 20/40/60/80/99) | +100 / +150 / +200 / +300 / +500 bonus |

- Daily earning cap: 200 SP at first, rising with level perks to 500 SP at level 99. This keeps progress steady and stops grinding.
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

The companion levels from **1 to 99** (added Dec 21, 2026 at JP's
request). Each level costs a little more lifetime SP than the last:
level 2 costs 30 SP, and every level after that costs 1 SP more
than the one before. Level 99 needs **7,693 lifetime SP** in total,
so it is a long-term goal. Early levels come fast; the last levels
take about a week of normal use each.

A named **evolution** lands every 20 levels, with the final form
at 99. Evolution changes **both** how the companion looks **and**
what it can do and how it talks. Each evolution is automatic the
moment its level is reached, and pays a one-time SP bonus
(bypassing the daily cap).

| Level | Lifetime SP | Stage | Look | What changes |
| --- | --- | --- | --- | --- |
| 1 | 0 | Spark | A small monochrome dot | Short one-line hints. Suggests fonts and icons. |
| 20 | 741 | Glow | Simple shape with the accent color | Hints get specific. Remembers preferences, previews changes. +100 SP bonus. |
| 40 | 1,911 | Flare | Fuller shape, subtle animation | Full themes and layouts, explains why, suggestion sets. +150 SP bonus. |
| 60 | 3,481 | Nova | Distinct silhouette, more expressive | Two hints a day. Recalls past choices. +200 SP bonus. |
| 80 | 5,451 | Quasar | Bright core with an orbit ring | Previews full combinations, weekly suggestion plan. +300 SP bonus. |
| 99 | 7,693 | Zenith | Final form, full personality | Proactive suggestions, three hints a day, highest daily cap. +500 SP bonus. |

- Personality grows with evolution: terse → helpful → playful →
  confident → wise.
- Between evolutions, **level perks** unlock automatically:
  Memory at level 5 (dock suggestions), Combos at 10 (combo hints,
  themes, layouts), Sets at 15 (font + icon + layout sets), then
  bigger earnings — daily cap 200 → 260 at 25, → 325 at 50, → 400 at
  75, → 500 at 99; streak bonus +35 at 35 and +50 at 70;
  customization +15 SP from 45; check-in +10 SP from 65; applying a
  hint +20 SP from 85.
- The unlock shop sells **companion upgrades**: cosmetic unlocks
  gated by level and bought with balance SP — Accent Trail (level
  10, 100 SP), Glow Aura (20, 150), Orbit Ring (30, 200), Flare
  Halo (40, 250), Twin Orbit (55, 300), Nova Core (70, 400),
  Quasar Beam (85, 500), Zenith Crown (99, 750).
- Rough pace: Glow in about 2–3 weeks of normal use, Flare in
  about 6 weeks, Nova in about 3 months, Quasar in about 5 months,
  and Zenith in about 7–10 months. Spending SP never slows this
  down — level runs on lifetime SP.

## Customization hints

Rules for all hints:

- Max one hint per day until Nova (level 60), then two, and three at Zenith (99), so it never nags.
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

### Combo hint examples (level 10+, the Combos perk)

- "Try this as a set: condensed font, outline icons, and a 5-column grid."
- "Dark wallpaper, gray text, and one accent color would tie this screen together."

## Weekly suggestions

The companion gives little subtle suggestions through the week, based on
how the launcher is actually used, and matched to its level and evolution stage.

- Usage is local only: which apps are opened, when, and which suggestions
  were applied. No account, no cloud. Old habits fade over time, so the
  companion keeps up with how the phone is used now.
- One suggestion per day at most, a different kind each day of the week:
  your morning app offered a dock spot, a layout idea, a combo, a quiet
  streak nudge, a weekly recap. Level-matched: one-liners at Spark,
  specific once it remembers a preference (level 5), combos from
  level 10, sets from level 15, proactive from Glow (level 20) up.
- Suggestions are suggestions only — you confirm before one is applied.
  (Look rotation is the one thing the companion changes on its own.)
  Applying a suggestion earns +15 SP, same as applying a hint. Dismissing
  one costs nothing, and the companion won't nag with the same one again.
- Settings: on/off toggle, and a few times a week (Mon, Wed, Fri, the
  default) or every day.

## Data the companion keeps

Small and local. No account, no cloud sync in v1.

- `lifetime_sp` — total earned, drives level.
- `balance_sp` — spendable points.
- `level` — derived from `lifetime_sp`.
- `streak_days` — consecutive days the launcher was opened.
- `unlocked_items` — fonts, icon packs, themes, layouts owned.
- `preferences` — what the user already uses and likes, so hints stay relevant.
- `usage` — which apps are opened and when (top apps, morning app, busiest
  time of day), so weekly suggestions match real use. Local only, counts
  fade over time.
- `suggestion settings` — weekly suggestions on/off, and how often
  (a few times a week or every day).

## Out of scope for v1

- The launcher shell itself (home screen, app drawer) — this pack is only the companion system.
- Cloud sync, accounts, or payments.
- Auto-applying changes without confirmation.
