# Plan 2.4: stash overflow

Status: batch 1 done (2.4.0-preview1, 2026-12-21); batch 2 waits for R to say "next". Living copy: https://claude.ai/artifact/6YYx7C8n9fdwhPYs7btQTf (private to R). This file is the repo copy.

Source: R, 2026-12-21: "The stash overflow data isn't handled or taken into consideration anywhere. This needs to be accounted for. Remember that the user can't change the data in it so it only works as a future step when the item becomes accessible."

Weights: S = 1, M = 2, L = 3.

## Where things stand (2.3.0)

- ARC Tracker's stash response carries an `overflow` list. Since 2.3, `ArcTrackerParser.splitOverflow` splits it into researched perks (marked done) and real items, but the real items are only **counted** (`AppState.arcOverflow`, shown as "N stacks in overflow" in the Stash header). Which items they are and how many is thrown away.
- So overflow items count nowhere: not in needs, the Wishlist shopping list, goal progress, Today steps or the optimizer.
- Live check 2026-12-21: R's overflow held 15 researched perks and 0 real items, so there is no real fixture yet. The ARC Tracker connector's inventory tool does not expose overflow; the check has to use the raw stash response (LiveAccountTest) or a hand-made fixture.

## Rule

Overflow items are **read-only and not usable yet**. The player can't sell, recycle, move or craft with them. They never count as stash: no slots, no sell/recycle/craft suggestions, no "Ready to build". They count only as a **future step**: "coming once it reaches your stash", which lowers what is still left to find but never what is ready now. Once a later sync shows the item in the stash, it is ordinary stock.

## Items

| # | Item | Size | What changes | Checked by |
| --- | --- | --- | --- | --- |
| 1 | Keep overflow items | S | `splitOverflow` returns the real entries (id, qty) instead of a count; stored apart from the stash as `AppState.overflow` (id -> qty, replaced on every sync, `arcOverflow` derived from it). Never in slots, `Optimizer` suggestions or swipe actions. | Unit test on a fixture with perks + real items; R's live response (0 real) still gives 0 |
| 2 | Overflow counts as a future step in plans | M | Needs and shopping list: have = stash; still to find = need - stash - overflow; a line "N in overflow, usable once it reaches your stash". Goal progress (Wishlist ring, quest/project/workshop rows) shows overflow as a lighter segment after the solid stash part; "Ready to build" and hand-in/craft steps use stash only. A goal fully covered only with overflow reads "Waiting on overflow", not Ready. | Unit tests in core (need math, ready vs waiting) |
| 3 | Overflow on the Stash screen | S | Stash header "N stacks in overflow" opens an Overflow sheet (Apple-style inset list, lock glyph, no swipe actions): each item with count and what it is for ("Wishlist: 3 of 5"), footnote "Read from the game. You can't change these here." Item sheet shows "+N in overflow". | Build + screenshot on emulator if available |
| 4 | Make room for overflow (R confirmed 2026-12-21: the game moves overflow into the stash on its own once there is room) | S | When overflow stacks exceed free slots and some overflow items are needed by a plan, Today shows one step "Free N slots so overflow can reach your stash", pointing at the existing sell/recycle steps. | Unit test on step order |

Total 5.

## Batches

| Batch | Items | Weight | Theme | Status |
| --- | --- | --- | --- | --- |
| 1 | 1, 2, 3 | 4 | Read overflow and count it as a future step | Done (2.4.0-preview1) |
| 2 | 4 + release 2.4.0 | 1 + release | Today step, release | Not started |

Each batch: tests, live check with R's account (raw stash response through the parser; overflow real items reported, or "none to check" if 0), push to main, signed preview APK; the final batch ships 2.4.0 with its Release.

## Answers from R (2026-12-21)

- The game moves overflow into the stash on its own once there is room, so item 4 stays.
- Overflow counts for quest hand-ins too (built that way in batch 1).

## Batch 1 result (2.4.0-preview1)

- Core: `Overflow.kt` (split need into have / waiting / short, goal counts), `AppState.overflow`, `splitOverflow` returns `OverflowSplit(perks, real)`, `Wishlist.allocate` hands overflow out top-down after the stash (`Progress.waiting`, `waitingOnly`, `withWaiting`; `ShopLine.waiting`). Optimizer untouched: overflow never takes slots or makes suggestions (test).
- App: sync keeps matched overflow items; Wishlist ring has a lighter overflow part, "Waiting on overflow" instead of Ready, "In overflow" tiles; shopping list "N in overflow"; Goals rows "N more in overflow", materials "Waiting on overflow"; Stash header "N stacks in overflow ›" opens the read-only Overflow sheet; item sheet "+N in overflow".
- Tests: all 116 core tests pass (7 new in OverflowTest).
- Live check, R's account 2026-12-21 17:20 UTC (raw stash response): slots 372 / 388; overflow = the same 15 researched perks as the fixture, 0 real items. Parser: 15 perks, 0 real, so the new waiting logic could not be checked against real overflow items; covered by fixtures only.
