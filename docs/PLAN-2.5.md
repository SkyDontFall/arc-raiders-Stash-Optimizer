# Plan 2.5: fixes

Status: item 1 done, released as v2.4.1 (2026-12-21); R chose to ship it right away. Living copy: https://claude.ai/artifact/M3j8Fhsed8vfqCTbS4Z7vd (private to R). This file is the repo copy.

Weights: S = 1, M = 2, L = 3.

## 1. Intro screen colours (S)

Source: R, 2026-12-21: the intro's background and text colours look wrong after Settings > Help > Replay the intro; unsure whether first launch is affected.

- Cause: `IntroScreen` (ui/Onboarding.kt) is drawn before the app's `Scaffold`, so nothing sets a content colour for it. The Column paints the theme background, but the card title (`Text(c.title)`) has no colour of its own and falls back to Compose's default, black. On every dark theme (ARC Dark is the default) that is black text on a near-black background.
- First launch: same code path (AppRoot shows `IntroScreen` whenever `intro_done` is false), so new users on a dark theme see it too. Light theme looks fine.
- Fix: wrap the intro in `Surface(color = background, contentColor = onBackground)` instead of a bare `.background(...)`, so every text inherits the theme's text colour. One file, no behaviour change.
- Checked by: build, then screenshots of the intro on ARC Dark, OLED and Light, from first launch and from Replay the intro.

Result (v2.4.1): IntroScreen now sits in a Surface with background/onBackground; release build signed with the usual key. No emulator in the build environment, so the on-device screenshots are left to R.

Total 1.
