# Plan 2.5: fixes

Status: DONE (2026-12-21). Item 1 released as v2.4.1; item 2 is repo-only (README, screenshots), so no version change or release. Living copy: https://claude.ai/artifact/M3j8Fhsed8vfqCTbS4Z7vd (private to R). This file is the repo copy.

Weights: S = 1, M = 2, L = 3.

## 1. Intro screen colours (S)

Source: R, 2026-12-21: the intro's background and text colours look wrong after Settings > Help > Replay the intro; unsure whether first launch is affected.

- Cause: `IntroScreen` (ui/Onboarding.kt) is drawn before the app's `Scaffold`, so nothing sets a content colour for it. The Column paints the theme background, but the card title (`Text(c.title)`) has no colour of its own and falls back to Compose's default, black. On every dark theme (ARC Dark is the default) that is black text on a near-black background.
- First launch: same code path (AppRoot shows `IntroScreen` whenever `intro_done` is false), so new users on a dark theme see it too. Light theme looks fine.
- Fix: wrap the intro in `Surface(color = background, contentColor = onBackground)` instead of a bare `.background(...)`, so every text inherits the theme's text colour. One file, no behaviour change.
- Checked by: build, then screenshots of the intro on ARC Dark, OLED and Light, from first launch and from Replay the intro.

Result (v2.4.1): IntroScreen now sits in a Surface with background/onBackground; release build signed with the usual key. No emulator in the build environment, so the on-device screenshots are left to R.

## 2. GitHub repo discoverability (S, no app change)

Source: R, 2026-12-21: polish the GitHub repo so it is easier to find, alongside sharing it on Discord and Reddit.

- Done: README opens with a one-line pitch, download and platform badges, Key features, a 3-step Install from the latest Release APK and an unofficial fan-made disclaimer. Earlier README content kept below. No app screenshots in the repo yet.
- Waiting on R: description and topics are repo settings (About gear on the repo page); this environment cannot write them.
  - Description: Free Android companion app for ARC Raiders: frees up stash space by telling you what to craft, sell, recycle or keep for upgrades, quests and projects. Syncs with ARC Tracker.
  - Topics: arc-raiders, arcraiders, android, android-app, kotlin, jetpack-compose, material3, stash-manager, inventory-management, game-companion, companion-app, extraction-shooter, arc-tracker
- Screenshots: DONE. Five of R's phone screenshots (Today, Plan, Stash, Goals, Outpost) in docs/screenshots, 540 px wide, with the account name, avatar and Outpost code painted out.

Total 2.
