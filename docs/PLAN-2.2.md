# Stash Optimizer 2.2 plan

Status: done, released as 2.2.0 (2026-12-21); all 4 batches built. Living copy: https://claude.ai/artifact/5CgDH9tembB5ytoUQHBGz7 (private to R). This file is the repo copy.

## Summary

Version 2.2 fixes the sync and display bugs found in 2.1.0, fills every manual input ARC Tracker knows, and adds a Wishlist and collapsible sections. No app code changes until R approves this plan.

| # | Change | Area | Size |
| --- | --- | --- | --- |
| 1 | Show your own account name; read the real player level | Profile sheet | S |
| 2 | Show equipped gun, augment and shield in Loadout | Stash | M |
| 3 | Sync owned furniture and station levels from ARC Tracker | Outpost | L |
| 4 | One rounded inset-group style for every list (Settings, Help, sheets) | All screens | M |
| 5 | Appearance: Light / Dark / Automatic with day and night theme | Settings | M |
| 6 | Remove the clipboard button from the Stash toolbar; paste moves into the + menu | Stash | S |
| 7 | Redraw the workshop station icons to match the in-game station rail | Goals, Outpost | M |
| 8 | Replace every manual input ARC Tracker can fill; hide the manual control when synced | All screens | L |
| 9 | Wishlist: the star becomes a wishlist of anything you want, with one shopping list | Goals, Today, item sheet | L |
| 10 | Collapsible sections on every long screen, remembered per section | All screens | M |

Still on the roadmap from 2.1: checking the loadout and overflow parsing against R’s raw responses, which items 1 and 2 cover.

## Batches

R’s rule (2026-12-21): implement 3 items at a time, balanced so each batch is about the same amount of work, and start the next batch only when R says “next”. Sizes count S = 1, M = 2, L = 3; each batch of 3 totals 6. Ten items leave a last batch of one, which also carries the 2.2.0 release.

| Batch | Items | Work | Theme | Status |
| --- | --- | --- | --- | --- |
| 1 | 1 Profile name and level (S), 2 Loadout gun, augment, shield (M), 3 Outpost furniture sync (L) | 6 | Sync parsing | Done (2.2.0-preview1) |
| 2 | 4 Inset-group style (M), 5 Appearance Light/Dark/Automatic (M), 10 Collapsible sections (M) | 6 | Look and layout | Done (2.2.0-preview2) |
| 3 | 6 Stash toolbar clipboard (S), 7 Station icons (M), 8 Auto-fill audit (L) | 6 | Fewer manual controls | Done (2.2.0-preview3) |
| 4 | 9 Wishlist (L), then build, sign and release 2.2.0 | 3 + release | Wishlist and release | Done (2.2.0) |

Why this order: batch 1 is the sync groundwork item 8 builds on; item 10’s collapsible headers reuse item 4’s InsetGroup; item 8 needs item 3’s Outpost layout. Each batch ends with a check against R’s real account (R, 2026-12-21): R’s live ARC Tracker data run through the app’s parsers, with a note of what matched and what could not be checked. Each of batches 1 to 3 also ends with tests passing, a commit to main and a signed preview APK (2.2.0 preview N) in the thread for R to try; it is not a GitHub Release. Batch 4 ships 2.2.0 with its Release.

## Sync fixes

### 1. Profile name and level

The avatar sheet shows “TestRaider”, R’s ARC Tracker username, instead of R’s account name “R”, and shows Level 1 when the game level is 75 (ARC Tracker, read 2026-12-21).

- Title = the app account name R set. Subtitle = “Level 75 · @TestRaider · Synced 16 min ago”.
- `UserSync.profile` takes `level` from the first object it finds, which is likely ARC Tracker’s own site level. Read the game level first (`playerLevel`, `player.level`, `game.level`), and use plain `level` only when nothing else is there.
- Check the field names against R’s raw `/api/v2/user/profile` body (Debug screen) before shipping.
- Hide the level rather than show a wrong one when it is missing or 1 while quests are done.

### 2. Loadout: gun, augment and shield missing

The Loadout card shows the attachments, backpack and quick items, but not the Renegade IV, Looting Mk. 3 or Medium Shield. `UserSync.loadout` reads only arrays of items. ARC Tracker sends equipped slots as single objects, so they are skipped, and the gun’s nested attachments array becomes a section of its own.

- Read single item objects as well as arrays. A weapon slot becomes one entry with its tier (IV) and its attachments as children.
- Sections in game order, with game names: Weapons, Equipment (augment, shield), Backpack, Quick use, Safe pocket. Map raw keys such as `quickItems` to labels instead of showing them.
- Weapons row: the gun tile with a tier badge, its attachments as small tiles under it, as in the game and on arctracker.io.
- Unit test with a fixture shaped like R’s real response.

### 3. Outpost furniture sync

The public API docs have no Outpost endpoint, but the arctracker.io website uses two (checked 2026-12-21):

| Endpoint | Auth | What it gives |
| --- | --- | --- |
| `GET /api/me/outpost` | user (scope `progress:read`) | R’s own Outpost |
| `GET /api/v1/outposts/{code}` | public | A published Outpost: rooms, stations with levels, furniture with `itemId`, decorations, worth |

Furniture `itemId`s (e.g. `ornate_stash`, `study_piano`) match the app’s `f_<id>` furniture goals.

- Route A: call `/api/me/outpost` with the app key and R’s user key. If it answers, sync is automatic and private.
- Route B, the fallback: R taps “Make your Outpost public” on arctracker.io once and pastes the 8-letter code into Outpost > Sync. Downside: anyone can browse the Outpost.
- From the layout: owned count per furniture piece (`AppState.ownedQty`), rooms installed, station levels, and an Outpost worth card (rooms, furniture, stations, worth, tier) at the top of the Outpost tab.
- Synced counts get the same “from ARC Tracker” badge as synced goals; manual edits still win until the next sync changes that piece.
- Both endpoints are undocumented and can change. Parse leniently, show the raw body on the Debug screen, and fall back to manual if parsing fails.

## UI fixes

### 4. One inset-group style everywhere

The avatar sheet’s list, Settings > Suggestions and Settings > Help draw as hard-edged or ungrouped rectangles, while Appearance is a rounded card. Lists should look like iOS inset grouped lists on every screen.

- One shared `InsetGroup` composable: 12dp corners, clipped background (`surfaceContainer`), 16dp side margins, 0.5dp hairline dividers inset to the text, a small caps section header above and optional footnote below.
- On OLED Black and High contrast, a hairline border instead of a fill, as `LocalLook` does for cards today.
- Use it in: the avatar sheet (Accounts, Settings, About this screen), every Settings section (Appearance, Suggestions, Help, Data, Accounts), the Hidden steps and Always kept sheets, the item sheet’s action list.
- Sweep all `ModalBottomSheet` and `ListItem` uses so no list keeps a square background.

### 5. Appearance: Light, Dark, Automatic

With “Follow system” on, one long list shows two selected radios, lists Material You twice and does not say which theme is in use now.

- Top: a segmented control, Light | Dark | Automatic (replaces the Follow system switch).
- Light or Dark: a row of round theme swatches for that mode with names under them; the selected one gets a ring.
- Automatic: two inset rows, “Day theme” and “Night theme”, each showing its current theme and opening a small sheet with that mode’s swatches. A line under them says which one is showing now.
- Material You is offered in both modes but appears once per picker. Hidden below Android 12.
- Existing settings carry over: Follow system on becomes Automatic with the same two themes.

### 6. Stash toolbar: drop the clipboard button

The clipboard icon opens “Load your stash”, the 1.x screen for pasting a stash list or reviewing a sync. Since 2.0 the stash syncs on its own and pull to refresh re-syncs, so the icon is unexplained clutter next to Sort and +.

- Remove it. Toolbar = List | Map, Sort, +.
- The + button opens a small menu: Add an item, Paste a list. Paste a list opens the same paste sheet.
- Sync review (what changed in the last sync) moves to the “Synced N min ago” line: tap it to see the changes.
- The empty-stash “Load my stash” button stays for first-time setup.

### 7. Workshop station icons as in the game

The 2.1 glyphs are rough approximations: the Explosives one is a cartoon bomb, and the strokes are thicker and blobbier than the game’s. The reference is the in-game station rail R sent, saved in the repo as `docs/reference/ingame-station-icons.png`.

| Game order | Station | In-game glyph |
| --- | --- | --- |
| 1 | Scrappy | Rooster |
| 2 | Workbench | Bench |
| 3 | Gear Bench | Shield with a U |
| 4 | Gunsmith | Gun with a gear |
| 5 | Explosives Station | Grenade with its lever (seen in the reference) |
| 6 | Utility Station | Crossed tools |
| 7 | Refiner | Atom with orbits |
| 8 | Medical Lab | Plus in a rounded square |
| 9 | Research Station | Microscope |

- Retrace each glyph from the reference as a vector (`BenchIcons.kt`), matching the game’s thin, even strokes and how much of the circle the glyph fills, on the same slate circle.
- No selected state: every icon uses the same slate circle and light glyph.
- Check every icon side by side with the reference at 24, 40 and 56dp before shipping.
- Open question: a larger, sharper capture of the rail (or each icon) would make the trace exact.

## Manual inputs ARC Tracker can fill

### 8. Auto-fill everything ARC Tracker knows

All 13 manual inputs below can come from ARC Tracker: 6 are already synced and only need their manual controls hidden, 7 are new or need fixing. Five other settings are R’s own choices and stay manual. Checked against R’s account on 2026-12-21 (game data read 2026-12-21, 00:37 UTC) and the endpoints the arctracker.io website uses.

| Manual input today | Where in the app | ARC Tracker source | Plan |
| --- | --- | --- | --- |
| Stash items and counts | Stash: + and item sheet | `/api/v2/user/stash` (synced) | Already synced; manual edits only for unsynced accounts |
| Stash size: expansion level, Expeditions, Ermal expansions | Outpost: stash size card | Stash capacity from `/user/stash`; Stash module level (12) from `/user/hideout` | Hide the three pickers when synced; show “328 slots, from ARC Tracker” |
| Workshop station levels | Goals > Workshop, Outpost | `/user/hideout` (synced) | Already synced; level picker only when not synced |
| Outpost rooms installed | Outpost: room checklist | Outpost layout (item 3), today guessed from Research Station level | Read rooms from the layout; drop the guess |
| Furniture owned and how many | Outpost: Own it / stepper, starter shortcut | Outpost layout (item 3) | Synced counts; drop the starter shortcut when synced |
| Storage furniture and what is stored in it | Outpost: storage section | Outpost layout: each piece’s `decorations` (items on display) | Fill from the layout: which cabinets and shelves R has and what sits on them |
| Quests done | Goals > Quests | `/user/quests` (synced) | Already synced; also show in-progress steps (e.g. 2/7 objectives) |
| Project phases done | Goals > Projects | `/user/projects` (synced) | Already synced |
| Blueprints learned | Goals > Research | `/user/blueprints` (synced: 90 of 91) | Already synced |
| Weapon perks researched | Goals > Research | Stash Research entries (synced) | Already synced |
| Outpost designs researched | Goals > Research > Designs | `/api/me/progress` (website, user auth) may carry it; not in the public API | Try `/api/me/progress` with R’s key; manual if it refuses |
| Player name and level | Avatar sheet | `/user/profile`; game level 75 also in `/api/me/progress` | Item 1 |
| Item matches picked by hand | Item sheet: “Match to” | ARC Tracker item ids | Match by ARC Tracker id first; the picker only for leftovers |

Stay manual, because they are R’s choices: goals R is saving for (stars), Always keep amounts, hidden steps, Want to craft, and the “also suggest crafting weapons, shields and attachments” switch.

Rules for the screens:

- When a value comes from ARC Tracker, show it read-only with “from ARC Tracker” and no picker. An Edit action in the row’s sheet lets R override, marked “set by you” until the next sync changes it.
- Manual pickers appear only for accounts without an ARC Tracker key.
- Setup asks for the key first, then skips every step sync can fill.

Open question: `/api/me/progress` and `/api/me/outpost` are website endpoints marked “user” auth. Whether they accept the app’s user key is tested from the Debug screen before building on them.

## Wishlist

### 9. The star becomes a Wishlist

Today the star marks a goal as “Saving for” and only floats it to the top of its Goals segment. In 2.2 the star adds anything to one Wishlist: a quest, project phase, workshop level, blueprint craft, Outpost room or furniture piece, or any craftable item (a gun, shield, attachment). The Wishlist is the app’s answer to “what am I working towards, and what do I still need?”

Where it lives:

- Goals tab, first segment: **Wishlist** | Quests | Projects | Research | Workshop. It replaces the current “Saving for” segment.
- Today: the “Saving for” card becomes a compact Wishlist card (top 3 wishes with progress rings, “See all” opens the segment).
- A star in the top corner of every goal row, the item sheet and the furniture sheet. Tapping adds or removes, with an Undo toast.

The Wishlist page, top to bottom:

1. **Ready to build**: wishes whose materials are all in the stash, with the bench and level needed. Swipe right = Done.
2. **Wishes** in R’s priority order, drag to reorder. Each row: icon, name, kind (Quest, Gunsmith IV, Furniture), a progress ring (materials owned out of needed), and the missing count (“needs 3 more”).
3. **Shopping list**: every missing material across all wishes, merged, with how many to find, which wishes use it, and the best map with its drop rate and confidence when ARC Tracker has one. Tap opens the item sheet.

How it changes the plan:

- The optimizer keeps materials for wishes first, in the order R set, before other goals. A material two wishes need goes to the higher one; the row says “shared with Bettina III”.
- Sell and recycle steps never touch wishlist materials; Today says why (“kept for Ornate Stash”).
- A finished wish (synced or swiped) moves to a collapsed “Done” group, so R sees progress, and clears after 7 days.

Carry over: every goal starred today becomes a wish, in its current order. Undo and Always keep work as now.

Decided with R (2026-12-21):

- Item wishes have a count: a stepper in the item sheet (“Wish for 3”), and progress and the shopping list scale with it.
- The shopping list shows the best map per material from ARC Tracker’s public drop rates, with the confidence level; no hint when there is no data, and no hint for Abundant or Common materials.

## Long screens

### 10. Collapsible sections

Several sections run a full screen or more and bury what sits below them, for example the furniture catalogue (100+ pieces), the theme list, the Loadout card, the Research lists and Today’s steps. Every section with more than a handful of rows gets a collapsible header, as in iOS Files and Settings.

- Header row: section title, a count on the right (“103”, “10 items”) and a chevron that turns when tapped. The whole row is the tap target (at least 44pt).
- Collapsed, the header stays as a single row, so R can see everything a screen holds at a glance and open only what is needed.
- Open or closed is remembered per section on the phone (UiPrefs), so the screen looks the same next time.
- Long sections that stay open show their first rows and a “Show all N” row, rather than everything at once.
- Sticky headers where lists scroll (Stash already has them), so the open section’s title stays on screen.
- Smooth expand and collapse animation; respects Reduce motion.

| Screen | Sections | Default |
| --- | --- | --- |
| Today | Steps, Recent, Wishlist, Suggestions | All open |
| Stash | Summary, Loadout, each category | Loadout closed, rest open |
| Goals | Wishlist parts (Ready, Wishes, Shopping list); quest traders; project list; Research levels | Open |
| Outpost | Stash size, Rooms, Furniture catalogue (by kind), Storage | Catalogue closed |
| Settings | Appearance, Suggestions, Data, Help | Open; Appearance shows only the current theme until opened |

## Order, testing and release

One build, released as 2.2.0 with a GitHub Release (signed APK, notes, checksum).

1. Sync parsing (items 1 to 3) in `core`, with unit tests from fixtures shaped like R’s raw responses.
2. `InsetGroup` and the sweep (item 4), then Appearance (item 5) on top of it.
3. Outpost worth card and synced furniture counts in the Outpost tab.
4. Mockup of only the changed screens (avatar sheet, Loadout card, Settings Appearance, Outpost header) for R to check before the build.
5. Build, sign, release 2.2.0; update ARCHITECTURE.md.

## Open questions

- [ ] Route B needs the Outpost made public. Is R fine with that if Route A does not work?
- [ ] R’s raw profile and loadout bodies from the Debug screen would confirm the field names before coding. Can R send a screenshot or copy?
- [ ] Anything else for 2.2?

## Batch 4 notes and follow-ups (2026-12-21)

- Drop rates: ARC Tracker has no public drop-rate endpoint (the connector has them, the app's API key does not). The shopping list shows where to look from MetaForge's loot areas (“Look in Exodus areas”, “Dropped by ARC machines”) and an ↗ button that opens the item on arctracker.io with its drop rates by map. A real best-map hint waits for an ARC Tracker endpoint.
- Station icons (R, 2026-12-21: “soft edges when the original has sharp edges”): redrawn from exact shapes fitted to the game picture (tools/station-icons), shipped in 2.2.0.
- Real-account check: R's 21 open item quests from ARC Tracker's Needed Items vs the app. The 7 quests the app knows match item for item and the Wishlist's shopping list gives the same counts (15 Wires, 1 Leaper Pulse Unit). **Follow-up for the next plan:** 14 quests (Clean Hands, Sizing Things Up, Nothing Ventured, Taking Stock, Belly of the Beast, A Prime Specimen, Bait Fetch Blast, Bombing Run, Combat Recon, Nothing Gained, Ruins and Reverberations, Settled in Full, Tracks of the Beast, Wires Crossed) have no item list in MetaForge's quest data, so the app can't plan for them. Fix idea: take quest needs from ARC Tracker (user quests endpoint or a bundled ARC Tracker quest snapshot). Not implemented until R says so.

## Live check with R's own keys (2026-12-21 11:40 UTC)

R's keys added as a network secret; every user endpoint called live and run through the app's parsers (LiveAccountTest, fixtures in core/src/test/resources/live-2026-12-21). All 106 core tests pass.

Works: stash (all 8 pages, 372 stacks, every item matched), workshop levels (all 9 stations + stash level 12), completed quests (10 goals), project phases (26), loadout (gun with tier and 3 attachments, shield, augment, backpack, quick use, safe pocket), profile name.

Follow-ups for the next plan (not implemented until R says so):
1. **Stash size and slots used not read.** ARC Tracker sends `data.slots {used, max}` (372 of 388); the parser looks for a plain number, so both come back empty and stash size falls back to the stash level.
2. **Perks and overflow.** `data.overflow` is a list (here 15 researched weapon perks), not a count. The app reads neither: the overflow count stays empty and perks don't sync from it.
3. **12 weapon blueprints don't match** (Anvil, Aphelion, Bettina, Bobcat, Burletta, Hullcracker, Il Toro, Osprey, Tempest, Torrente, Venator, Vulcano): MetaForge names weapons by tier (“Anvil I”). The response has `targetItemId`, which the parser ignores.
4. **Game level:** the public API's `playerLevel` is 1 for R (game: 75). No public endpoint has the real level.
5. **Quest objectives:** the incomplete-quests endpoint has no objective counts, so “a/b objectives” never shows from a real sync.
6. **Private routes:** `/api/me/outpost` and `/api/me/progress` refuse the app (“X-ArcTracker-Client is missing”, website-only). Outpost sync works only through a public share code; designs can't sync.
