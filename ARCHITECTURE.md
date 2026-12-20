# Architecture
Architecture overview (code map, decisions, roadmap) for contributors and future sessions. Read first; update in the same commit as any change. Terse by design.

## Conventions
- Every change set: commit + push to `main`, message = what + why (bullets). One logical set per commit.
- Release = bump `versionCode`/`versionName` (app/build.gradle.kts), signed APK -> `releases/StashOptimizer-X.Y.Z.apk`, notes -> `releases/notes/X.Y.Z.md` (user-facing "What's new"), README version line, push to main. `.github/workflows/release.yml` then publishes GitHub Release `vX.Y.Z` (APK + .sha256, install steps, checksum, signing cert, versionName check). Sessions here cannot call the Releases API (403), so the workflow is the route; rerun via Actions > Release > Run workflow.
- UI/UX: design as an Apple UX/UI designer would (Human Interface Guidelines, adapted to Compose).
- Signing: keystore never committed (`keystore.properties`, `*.jks` ignored). Key kept in project files `stash-optimizer/android/signing-key/`.
- Update this file's Status, Design decisions and Roadmap when anything here goes stale.

## Status
v1.5.1 (code 7) on main. Android, Kotlin, Jetpack Compose M3, minSdk see app/build.gradle.kts, JDK 21, compileSdk 36.
Build: `./gradlew :core:test` ; `./gradlew :app:assembleRelease`.

## Code map
core/ (pure Kotlin, unit-tested)
- Model.kt: GameData, GameItem(id,n,b=benches,bl=bench lvl,q,rp=research pts), Goal(id,g=group,n,req,lv,st,rp,k,pre,x), Station, AppState(inv,goals,done,bench,slots,slotsFrom,furn,...)
- Optimizer.kt: Plan(usedNow,usedAfter,reserve,steps,...). Keeps materials for goals in `goals - done`.
- StashSize.kt: 64 + 24*(lvl-1), lvl 1..12 (328 max) + 12/Expedition. FROM_ARC vs FROM_YOU. NOT yet: Ermal Stash Expansion (+12 each).
- Workshop.kt, GameDataBuilder.kt (buildSnapshot task), ArcTrackerParser.kt (stash JSON -> entries, capacity, used), Matcher.kt (name norm), Profiles.kt, Backup.kt, Limits.kt, DataHealth.kt
app/src/main/java/app/stashopt/
- ui/AppRoot.kt: Scaffold, NavHost, bottom tabs plan|stash|goals|storage|load; overlays settings|debug|keyhelp; setup?step=
- ui/PlanScreen.kt: header + HorizontalPager(Steps, Stash map). ui/StashMapUi.kt: slot grid (12 cols, big squares).
- ui/GoalsScreen.kt: tabs Workshop|Goals|Research. GoalRow = Checkbox(toggleGoal) + FilterChip Done(toggleDone).
- ui/StorageScreen.kt: stash size picker (StashSizeUi.kt) + Outpost furniture (manual, s.furn).
- ui/MainViewModel.kt: state flows, change{} with undo, toggleGoal/toggleDone/setStationLevel/readHideoutLevels.
- data/Repository.kt: persistence, game data choice (bundled vs refreshed), sync.
- net/Clients.kt: MetaForge (items, public; transient IOExceptions retried 2 s/6 s, 3 tries; Errors.plain names the cause: DNS, connect, timeout, TLS) ; ARC Tracker `/api/v2/user/stash` (paged 500), `/api/v2/user/hideout`, public `/api/hideout|projects`. Headers X-App-Key + Bearer user key (KeyVault, Tink).
- ui/ItemArt.kt: icons assets/icons/<id>.webp, refreshed in files/icons. BenchIcons.kt: station icons.
- widget/StashWidget.kt, work/Jobs.kt (background sync).
assets: gamedata.json (MetaForge snapshot), arctracker.json (tools/at/build_arctracker.py from research.txt), community.json, icons/
tools/: extract_community.py, at/ (ARC Tracker data builder)
releases/: signed APKs + notes/<ver>.md. .github/workflows/release.yml: publishes missing Releases (no build, no keystore on CI).

## Data sources
ARC Tracker REST (docs arctracker.io/developers/docs). User, scoped key:
stash(stash:read, has capacity+used) | hideout(hideout:read) | quests(quests:read) | projects(projects:read, season) | blueprints(blueprints:read, learned/missing) | profile | loadout | rounds.
USED: stash, hideout. UNUSED (planned): quests, projects, blueprints, profile.
NOT AVAILABLE anywhere: owned Outpost furniture, perk/design research done. Outpost rooms installed = Research Station level (1 room per level, 4 = all).
Ermal (Nomadic Envoys trader): Stash Expansion +12 slots, 200k coins of items; max count unknown. Expedition Vault (<=5) is not stash.
MetaForge: items, prices, recipes, icons.

## Known issues
- Plan tab opens Storage: in-screen `go("storage")` pushes Storage on top of Plan; tab tap saves it under Plan (popUpTo start + saveState); Plan tab restoreState brings it back. Fix: route in-screen links through tab-switch helper; reselect tab = pop to root; nav test.
- Done chip has no visible effect (only drops reserve). Merge tick+Done into one state.

## Design decisions
- Auto game data refresh on launch is quiet: skipped when offline (NET_CAPABILITY_VALIDATED), a failure clears the banner (reason kept in Settings > Game data), and no auto retry for 6 h after a failure (Repository.RETRY_AFTER_FAIL_MS). Manual Update game data always shows errors.
- Goal state = none | saving | done(synced or manual). Done collapses into "Done (n)" section.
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
- [ ] 1.5.2 Plan-tab nav bug; tick+Done -> one state; stash size picker + Ermal expansions
- [ ] 1.5.3 stash categories + sort options; theme picker (OLED Black and others)
- [ ] 1.6 sync quests/projects/blueprints/profile; derive Outpost rooms; auto-done goals w/ sync badge; icons everywhere
- [ ] 1.7 new stash map; furniture catalogue (103 pieces, ARC Tracker get_outposts) + Own/Want-to-craft goals
- [ ] 2.0 4-tab nav, visual language, Today screen, onboarding
Roadmap doc: https://claude.ai/artifact/1iQfmKaruWJxh3wwV9ca9Z . Mockups: docs/redesign/mockups.html (also https://claude.ai/artifact/F3vskjZBZV1WpyFKEJZhNj). Both private to R.

## Changelog
GitHub Releases v1.3.0, v1.4.0, v1.5.0 come from the Release workflow once it is on main (legacy tag `1.3` kept).
1.0 paste list -> plan | 1.1 | 1.2 icons | 1.3 workshop/Outpost/projects/Research | 1.4 game data sync | 1.5 stash size, accounts, swipe Plan, bench icons | 1.5.1 quiet auto refresh, network retries, clearer errors
