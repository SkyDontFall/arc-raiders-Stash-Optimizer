# Architecture
Architecture overview (code map, decisions, roadmap) for contributors and future sessions. Read first; update in the same commit as any change. Terse by design.

## Conventions
- Every change set: commit + push to `main`, message = what + why (bullets). One logical set per commit.
- Release = bump `versionCode`/`versionName` (app/build.gradle.kts), signed APK -> `releases/StashOptimizer-X.Y.Z.apk`, notes -> `releases/notes/X.Y.Z.md` (user-facing "What's new"), README version line, push to main. `.github/workflows/release.yml` then publishes GitHub Release `vX.Y.Z` (APK + .sha256, install steps, checksum, signing cert, versionName check). Sessions here cannot call the Releases API (403), so the workflow is the route; rerun via Actions > Release > Run workflow.
- UI/UX: design as an Apple UX/UI designer would (Human Interface Guidelines, adapted to Compose).
- Signing: keystore never committed (`keystore.properties`, `*.jks` ignored). Key kept in project files `stash-optimizer/android/signing-key/`.
- Plans are built in batches of 3 items with balanced work (S=1, M=2, L=3), batch table in the plan doc; next batch only after R says "next". Batches end with a real-account check (R's live data via the ARC Tracker connector -> core parsers, fixtures in core/src/test/resources, RealAccountTest) and a signed preview APK; the final version gets the Release.
- Update this file's Status, Design decisions and Roadmap when anything here goes stale.

## Status
v2.1.0 (code 9) released; main is 2.2.0-preview1 (code 10, 2.2 batch 1; preview APK in project files only, no Release). Android, Kotlin, Jetpack Compose M3, minSdk see app/build.gradle.kts, JDK 21, compileSdk 36.
Build: `./gradlew :core:test` ; `./gradlew :app:assembleRelease` (needs sdk.dir in local.properties; signing via STASHOPT_STORE_FILE/_STORE_PASSWORD/_KEY_ALIAS/_KEY_PASSWORD env or keystore.properties).

## Code map
core/ (pure Kotlin, unit-tested)
- Model.kt: GameData, GameItem(id,n,b=benches,bl=bench lvl,q,rp=research pts), Goal(id,g=group,n,req,lv,st,rp,k,pre,x), Station, AppState(inv,goals,done,bench,slots,slotsFrom,furn,...)
- Optimizer.kt: Plan(usedNow,usedAfter,reserve,steps,...). Keeps materials for goals in `goals - done`.
- StashSize.kt: 64 + 24*(lvl-1), lvl 1..12 (328 max) + 12/Expedition + 12/Ermal Stash Expansion (0..10). FROM_ARC vs FROM_YOU.
- Model.kt also: AppState.loadoutMods/furnSynced/outpostCode/outpostFrom(me|code)/outpostStats (OutpostStats), StashCategory (12 game-type groups), GoalState/GoalStates (none|saving|done, syncDone adds syncedDone badge), Groups.FURNITURE, Goal.how/item (furniture), AppState.ermal/syncedDone/owned/player/playerLevel/learned.
- Rarity (Model.kt): MetaForge "Amplified" -> Legendary; splitPerks for "Amplified X (perks)" names.
- StashView.kt: StashSort (8 sorts) + arrange() sections for the Stash list; bySlots for the summary bar; planned(plan).
- UserSync.kt: lenient readers for /v2/user/quests|projects|blueprints|profile -> goal ids done; profile() prefers game level (playerLevel, player/game/stats.level) over plain `level` (site level); loadout() -> Loadout(sections in game order Weapons|Equipment|Backpack|Quick use|Safe pocket, mods = weapon -> attachments), reads single slot objects too; outpostRoomsDone(research lvl).
- OutpostSync.kt: parse() Outpost layout (data.layout.rooms[].placements[] room|station|furniture, roomIds, stats, worth, tier) -> OutpostLayout; owned() applies synced furniture counts (hand edit wins until that piece's synced count changes; AppState.furnSynced); withOwnedQty() (shared with the VM); roomsDone(); code() share codes.
- ArcTrackerParser: stash entries; Research-type entries -> StashPage.research (perkGoals maps to r_<slug> perk goals); overflow.
- Workshop.kt also: WsFurniture + furnitureGoals (f_<id>, from arctracker.json "furniture", built from tools/at/furniture.txt).
- Workshop.kt, GameDataBuilder.kt (buildSnapshot task), ArcTrackerParser.kt (stash JSON -> entries, capacity, used), Matcher.kt (name norm), Profiles.kt, Backup.kt, Limits.kt, DataHealth.kt
app/src/main/java/app/stashopt/
- Avatar: title = app account name, subtitle Level N · @ARC Tracker username · synced; level hidden when 1 while quests are synced done (shownLevel).
- ui/AppRoot.kt: 4 tabs today|stash|goals|outpost (NavController.switchTab: reselect pops to root; go() routes tab links through it). Large title bar with (i) + avatar (AvatarSheet: accounts, Settings, help). Overlays settings|debug|keyhelp|load|setup?step=. Old routes plan/storage/load map to new tabs. Shake to undo.
- ui/TodayScreen.kt: ring gauge, "Free N slots", Saving for card (SavingForSheet), top 5 steps (swipe right done, left/long-press hide = AppState.never), Recent rows with per-step Undo (vm.recent, cleared on leaving Today), SuggestionRows, "See all N steps" tonal button (StepsPage). AppCard/EmptyCard/SyncLine helpers.
- ui/Suggestions.kt: SuggestionRows + SuggestionSheet (Hidden steps = never, Always kept = keep), also Settings > Suggestions.
- ui/StashExtras.kt: StashSummary (value, overflow), LoadoutCard (game sections; WeaponRow = gun tile + tier badge + attachment tiles).
- ui/StashScreen.kt: List|Map segments, sort sheet (UiPrefs.sort), category chips, sticky collapsible headers, item edit sheet, add sheet, pull to refresh (vm.refreshAll).
- ui/StashMapUi.kt: summary segmented bar (tap jumps), dense icon tiles 8/10/14 cols (pinch or button), sticky headers, plan corner marks, After-the-plan fade, filters, bottom sheet.
- ui/GoalsScreen.kt: segmented Quests|Projects|Research|Workshop (starred first). ResearchTab = level picker 01-04 + BLUEPRINTS/DESIGNS/RESEARCH (perks). GoalRow = star + swipe left done; doneWord() Learned/Researched/Built/Owned/Done; "from ARC Tracker" text (no cloud icon). SavingForSheet. Workshop crafts show unlearned blueprints.
- ui/OutpostScreen.kt: OutpostWorthCard (rooms, furniture, stations, worth, tier; from last Outpost sync), OutpostCodeCard (route B: paste public share code; shown when /api/me/outpost refused), stash size card, rooms, furniture catalogue (Own it -> Own ×N stepper = AppState.ownedQty, Want to craft, starter shortcut), StorageSection (StorageScreen.kt).
- ui/Onboarding.kt: IntroScreen (3 cards), TipBanner (one-time per screen), HelpSheet ((i): parts with their on-screen icon (PART_ICONS) + glossary). HELP map per screen.
- ui/Theme.kt: AppTheme (7), schemeFor, LocalLook (hairline, card border on OLED/HC, tile backing), typography, CategoryColors. ui/UiPrefs.kt: per-phone theme, sort, map cols, tips, intro.
- ui/MainViewModel.kt: state flows, change{} with undo, setGoalState/setOwned/ownStarters, setStationLevel, refreshAll, progressNote.
- data/Repository.kt: persistence, game data choice (bundled vs refreshed; withFurniture adds catalogue goals to older data), sync: stash, syncHideout (+ Outpost rooms), syncProgress (quests, projects, blueprints, profile, loadout, then syncOutpost; 403 = missing scope). syncOutpost: route A /api/me/outpost with the user key, else route B public code; sets furniture counts, rooms done, station levels (only raises), outpostStats.
- net/Clients.kt: MetaForge (items, public; transient IOExceptions retried 2 s/6 s, 3 tries; Errors.plain names the cause: DNS, connect, timeout, TLS) ; ARC Tracker `/api/v2/user/stash` (paged 500), `/api/v2/user/hideout`, public `/api/hideout|projects`; Outpost: `/api/me/outpost` (user key, undocumented) and public `/api/v1/outposts/{code}`. Headers X-App-Key + Bearer user key (KeyVault, Tink).
- ui/ItemArt.kt: icons assets/icons/<id>.webp, refreshed in files/icons. BenchIcons.kt: station glyphs drawn after the in-game workshop bar (ImageVector paths, slate circle), BENCH_ORDER (game order), roman().
- widget/StashWidget.kt, work/Jobs.kt (background sync).
assets: gamedata.json (MetaForge snapshot), arctracker.json (tools/at/build_arctracker.py from research.txt), community.json, icons/
tools/: extract_community.py, at/ (ARC Tracker data builder)
releases/: signed APKs + notes/<ver>.md. .github/workflows/release.yml: publishes missing Releases (no build, no keystore on CI).

## Data sources
ARC Tracker REST (docs arctracker.io/developers/docs). User, scoped key:
stash(stash:read, has capacity+used) | hideout(hideout:read) | quests(quests:read) | projects(projects:read, season) | blueprints(blueprints:read, learned/missing) | profile | loadout | rounds.
USED: stash (+ Research entries = perks, overflow), loadout, hideout, quests (filter=completed), projects, blueprints (filter=learned), profile. Field names inside data are undocumented: UserSync tries several spellings; Debug screen shows raw bodies of the last sync. Verify against R's real responses.
Perks researched: in the stash as 0-value items of type `Research` (perk ids, e.g. `compact_combustion_charges`); take no slot. Amplified variants (`*_amplified_*`) are Legendary in ARC Tracker, missing from MetaForge. Loadout: `/api/v2/user/loadout` (loadout:read).
NOT IN THE PUBLIC DOCS: owned Outpost furniture. The website uses `GET /api/me/outpost` (auth user, progress:read; untested with API keys) and public `GET /api/v1/outposts/{code}` (published Outposts: data.layout.rooms[].placements[] kind room|station|furniture, itemId, level, decorations[{itemId,amount}]; data.roomIds incl. base_room, data.stats{rooms,furniture,stations,stationLevels,decorations,displaySlots}, worth, worthParts, tier e.g. citadel; checked on a public Outpost 2026-12-21; station itemIds = app station ids). Website also lists `/api/outposts/pool` (daily public codes) and `/api/me/outpost/share` (publish). Website also uses `GET /api/me/progress` (auth user, progress:read: player level, quests in progress, workshop incl. `stash` module level, projects, blueprints, skills) and `/api/me` (game:read); untested with the app's user key. Design research done: maybe in /api/me/progress. Outpost rooms installed = Research Station level (1 room per level, 4 = all).
Ermal (Nomadic Envoys trader): Stash Expansion +12 slots, 200k coins of items; max count unknown. Expedition Vault (<=5) is not stash.
MetaForge: items, prices, recipes, icons.

## Known issues
- User endpoint parsers (quests/projects/blueprints/profile) are unverified against live responses (docs give no field names). Check Debug screen after a sync; adjust UserSync.
- No UI tests: Robolectric needs gcp.mirrors.maven.org (blocked here) and no KVM for an emulator. Core logic is unit-tested; screens checked by build only plus a slow software emulator when possible.
- Good/Warn colours are fixed; on the Light theme they are lower contrast than on dark ones.
- Fixed in 2.0: Plan tab opening Storage (tabs never stack: switchTab); Done chip with no visible effect (one goal state).

## Design decisions
- Auto game data refresh on launch is quiet: skipped when offline (NET_CAPABILITY_VALIDATED), a failure clears the banner (reason kept in Settings > Game data), and no auto retry for 6 h after a failure (Repository.RETRY_AFTER_FAIL_MS). Manual Update game data always shows errors.
- Goal state = none | saving | done(synced or manual). Done collapses into a section named by doneWord.
- Hiding a step = AppState.never (crafts, sells, hand-ins skip it; moves can't be hidden). Hidden until restored (R, 20 Dec). Everything set from a suggestion is reversible: Undo toast, per-step Undo card, Hidden steps / Always kept sheets.
- Outpost furniture by room is not possible: no source says which room a piece stands in, so counts per piece instead.
- Synced size is default; hand picker is fallback: level + expeditions + Ermal expansions.
- Stash map: summary segmented bar, 10-col icon tiles w/ counts, sticky group headers, plan corner marks, bottom-sheet detail (no scroll jump), filters, list view.
- 2.0 nav: Today | Stash (incl. Load/sync) | Goals (segments) | Outpost; Settings + account under avatar. Apple HIG feel in Compose: large titles, inset grouped lists, sheets, swipe actions. Dark #0B0B0C, card #1C1C1E, accent ARC yellow #F2C14E, Inter.
- Stash categories = game item types (as on in-game item cards; MetaForge `t`), 12 groups in game order: Weapons, Mods, Augments+shields, Ammo, Quick use, Keys, Materials (tiered), Nature, Recyclables, Research items, Trinkets, Other. Replaces Kind's 6 groups in the Stash screen.
- Stash sort (remembered): Game order (default), Biggest category first (groups by slots), Most slots, Rarity, Value (qty x v), Plan first, A to Z, Quantity. Grouped sorts = sticky collapsible headers; filter chips per group.
- Themes (Settings > Appearance, instant, remembered; Follow system pairs a light + dark pick): ARC Dark (default), OLED Black (#000, hairline borders), Light, Material You, Midnight, Rust, High contrast. Rarity/group colours >= 4.5:1 on every theme's cards.
- Onboarding: 3 skippable intro cards; one-time per-screen tip (Got it / Learn more); (i) sheet per screen with annotated picture + glossary; Settings > Help: Replay intro, Reset tips. Built in 2.0 so tips match the new screens.
- Icons on every item mention (20/32/44); blueprint = product icon + corner mark; fallback rarity tile + initials.

## Roadmap (in order)
- [x] 1.5.1 game data error on every launch (quiet auto refresh, retries, clearer errors)
- [x] Plan-tab nav bug; tick+Done -> one state; stash size picker + Ermal expansions (shipped in 2.0)
- [x] stash categories + sort options; theme picker (shipped in 2.0)
- [x] 1.6 sync quests/projects/blueprints/profile; derive Outpost rooms; auto-done goals w/ sync badge; icons on goals (shipped in 2.0)
- [x] 1.7 new stash map; furniture catalogue (100 confirmed pieces) + Own/Want-to-craft goals (shipped in 2.0)
- [x] 2.0 4-tab nav, visual language, Today screen, onboarding
- [ ] 2.2 (approved, building in 4 batches, see docs/PLAN-2.2.md Batches: B1 items 1-3 sync DONE in 2.2.0-preview1, B2 4/5/10 look, B3 6/7/8 manual inputs, B4 9 Wishlist + release; full plan: docs/PLAN-2.2.md, living copy https://claude.ai/artifact/5CgDH9tembB5ytoUQHBGz7): (1) avatar sheet title = app account name, ARC Tracker username as @handle, real game level (profile `level` reads 1, game is 75; prefer playerLevel/player.level); (2) loadout reads single equipped objects too (gun with tier + attachments as children, augment, shield), game section names/order; (3) Outpost furniture + station sync via undocumented `/api/me/outpost` (user auth, progress:read) else public `/api/v1/outposts/{code}` (R publishes once, pastes code); placements kind room|station(level)|furniture(itemId = f_<id>, decorations); Outpost worth card; (4) shared InsetGroup (12dp clipped corners, hairline dividers) for avatar sheet, every Settings section incl. Help/Suggestions, sheets; (5) Appearance = segmented Light|Dark|Automatic + swatches, Automatic = Day theme / Night theme rows; (6) drop the Stash toolbar clipboard (Load screen) button: + opens Add an item | Paste a list, sync review via the "Synced N min ago" line; (7) retrace BenchIcons glyphs from docs/reference/ingame-station-icons.png (thin even strokes, game fill ratio, no selected state; Explosives is a hand on a detonator, not a bomb); (8) auto-fill audit: hide manual pickers when synced (stash size from capacity + hideout `stash` module lvl, rooms/furniture/storage+displayed items from Outpost layout, designs via /api/me/progress if the user key works, matches by ARC Tracker id); read-only "from ARC Tracker" rows with Edit override; manual only for unsynced accounts; stays manual: stars, keep, hidden steps, want to craft, gear switch; (9) Wishlist: star = wish on any goal or craftable item; Goals first segment Wishlist (replaces Saving for): Ready to build, ordered wishes (drag, progress ring), merged Shopping list with best-map hint from ARC Tracker drop rates (+ confidence; none for Abundant/Common); item wishes have a count; (10) collapsible section headers on every long screen (count + chevron, state remembered in UiPrefs, "Show all N" for long open sections; defaults: Loadout and furniture catalogue closed); Today Wishlist card; optimizer reserves for wishes in priority order; starred goals carry over
- [ ] 2.0.1 verify user endpoint parsing with R's raw responses; trader portraits / project emblems (no source yet); Inter font; contrast-aware Good/Warn
- [x] 2.1 (shipped 2.1.0; plan doc https://claude.ai/artifact/DnJpNwh9Ax88fq8TqZkpzv): Amplified weapons Legendary colour + perk subtitle; perks synced from stash Research items (excluded from slots); stash value/overflow/loadout; workshop icons traced from in-game glyphs in game order; Today: "See all N steps" tonal button, swipe left = hide step (Undo toast; "N hidden steps" row under Today steps + All steps opens Hidden steps sheet with Restore / Restore all; also Settings > Suggestions > Hidden steps; hidden until restored); "Always keep" reversible: Undo toast, "N items always kept" row + Always kept sheet (Stop keeping / all), Kept tag + Stop keeping in item sheet; Sold/Recycled/Moved/Done cards collapse in place with Undo, fix green swipe bleed at card corners; Goals: 4-part segmented control (Saving for -> starred first + Today card), Research as in game (level picker + Blueprints/Designs/Research), Learned/Researched wording, drop cloud tick; (i) sheet: real previews instead of numbered boxes; Outpost: room-by-room manual checklist, ask ARC Tracker for a user outpost endpoint (sync in 2.2 if added)
Roadmap doc: https://claude.ai/artifact/1iQfmKaruWJxh3wwV9ca9Z . Mockups: docs/redesign/mockups.html (also https://claude.ai/artifact/F3vskjZBZV1WpyFKEJZhNj). Both private to R.

## Changelog
GitHub Releases v1.3.0, v1.4.0, v1.5.0 come from the Release workflow once it is on main (legacy tag `1.3` kept).
1.0 paste list -> plan | 1.1 | 1.2 icons | 1.3 workshop/Outpost/projects/Research | 1.4 game data sync | 1.5 stash size, accounts, swipe Plan, bench icons | 1.5.1 quiet auto refresh, network retries, clearer errors | 2.1 Amplified gold, perk sync, value/overflow/loadout, in-game workshop icons, hide/restore steps, per-step Undo, Always kept sheet, Goals segmented + research bench, furniture counts | 2.0 four tabs (Today/Stash/Goals/Outpost), stash categories + 8 sorts, new stash map, one goal state, quests/projects/blueprints/profile sync, Outpost furniture goals, Ermal expansions, 7 themes incl. OLED Black, onboarding
