# Plan 2.3: sync fixes from the live check

Status: approved by R (2026-12-21), building; batches 1-2 done (2.3.0-preview2). Living copy: https://claude.ai/artifact/Km14FYECP6NJYrivZx2drM (private to R). This file is the repo copy.

Source: the live check with R's own ARC Tracker keys (docs/PLAN-2.2.md, LiveAccountTest) and the 2.2 Wishlist check (14 quests with no item list). Weights: S = 1, M = 2, L = 3. Total 11.

| # | Item | Size | What changes | Checked by |
| --- | --- | --- | --- | --- |
| 1 | Stash size and slots used | S | Read `slots {used, max}` from the stash response; stash level stays the fallback. | Live fixture: 388 / 372 |
| 2 | Researched perks and overflow | M | `overflow` list = researched perks (15 for R): mark the perk goals Researched; count only real items as overflow. | 15 perks, overflow 0 |
| 3 | Weapon blueprints | S | Use `targetItemId`; weapon -> its tier I item. | 90 of 90 match |
| 4 | Game level | S | API says 1 (game 75): hide it, "Set your level" by hand, take ARC Tracker's when > 1. | Unit test |
| 5 | Quest objectives | S | No counts and no in-progress state in the API: the line shows only when a sync carries counts, and a sync without them clears old ones. ("In progress" dropped: the API can't tell started from not started.) | Live fixture |
| 6 | Outpost and designs without private routes | M | Stop calling website-only /api/me/*; share code is the Outpost route with clear steps; designs manual. | No failing calls |
| 7 | Quest item lists from ARC Tracker | L | Quest needs from ARC Tracker game data (or bundled snapshot), MetaForge fallback. | Wishlist = 41 items / 18 kinds |

## Batches

| Batch | Items | Weight | Theme | Status |
| --- | --- | --- | --- | --- |
| 1 | 1, 2, 3 | 4 | Read what stash and blueprints already send | Done (2.3.0-preview1) |
| 2 | 4, 5, 6 | 4 | Honest fallbacks | Done (2.3.0-preview2) |
| 3 | 7 + release 2.3.0 | 3 + release | New data source, release | Waiting |

Each batch: tests, live check with R's keys, push to main, signed preview APK; batch 3 ships 2.3.0 with its Release.
