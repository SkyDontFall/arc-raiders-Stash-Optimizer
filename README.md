# Stash Optimizer for ARC Raiders

**A free Android companion app for ARC Raiders that frees up stash space without throwing away what you still need.**

[![Download APK](https://img.shields.io/badge/download-latest%20APK-2ea44f?logo=android&logoColor=white)](../../releases/latest)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin + Jetpack Compose](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)

Stash full again? Stash Optimizer reads your stash (synced from ARC Tracker, or pasted as a list) and tells you
exactly what to craft, sell, recycle, move into Outpost furniture or hand in for research, while keeping every
material your workshop upgrades, projects, quests, blueprints and wishlist still need.

<p align="center">
  <img src="docs/screenshots/today.png" width="19%" alt="Today: free slots and next steps">
  <img src="docs/screenshots/plan.png" width="19%" alt="Plan: what to craft and why">
  <img src="docs/screenshots/stash.png" width="19%" alt="Stash list with slots and value">
  <img src="docs/screenshots/goals.png" width="19%" alt="Goals: workshop levels synced from ARC Tracker">
  <img src="docs/screenshots/outpost.png" width="19%" alt="Outpost: rooms, furniture and storage">
</p>

## Key features

- **Step-by-step cleanup plan**: a Today screen with the next best moves, and a stash map showing every slot now and after the plan.
- **Never sell what you need**: tick the upgrades, projects, quests and researches you care about and their materials are kept.
- **Wishlist and shopping list**: star goals or items, see progress, and get best-map hints from community drop rates.
- **ARC Tracker sync**: stash, workshop levels, quests, projects, blueprints, Outpost and loadout, with background sync.
- **Up-to-date game data**: items, prices, recipes and icons from MetaForge; workshop, Outpost and Research Station costs from ARC Tracker.
- **Private by design**: API keys are encrypted on the phone, never logged and left out of backups. No ads, no tracking.
- **Multiple game accounts**, light, dark and OLED themes, and offline use with the bundled game data.

## Install

1. Download the latest `StashOptimizer-<version>.apk` from the [Releases page](../../releases/latest).
2. Open it on your Android phone (8.0 or newer) and allow installs from your browser or file manager when asked.
3. Optional: add your ARC Tracker key in Settings to sync your stash automatically.

Every release lists a SHA-256 checksum so you can verify the download. Updates install over the previous version,
with one exception: versions after 2.4.1 use a new signing key. To move from 2.4.1 or older, save a backup in
Settings, uninstall the app, install the new version, then restore the backup and enter your API keys again.

> Fan-made and unofficial. Not affiliated with or endorsed by Embark Studios, ARC Tracker or MetaForge.
> ARC Raiders is a trademark of Embark Studios.

## Details (version 2.4.1)

An Android app for ARC Raiders that frees up stash space. It loads your stash from ARC Tracker (or a pasted
list), then suggests what to craft, what to move into Outpost furniture, what to sell or recycle, and which
research items to hand in, while keeping the materials for the upgrades, projects, quests and researches you tick.

- Item data, prices, recipes and icons: MetaForge. Which items fit in furniture: [raider-tools.app](https://raider-tools.app/outpost/storage/). Workshop, Outpost, project and Research Station costs:
  ARC Tracker (a copy ships in the app; Refresh updates it). Stash and workshop levels: ARC Tracker, with your keys.
- Keys are encrypted on the phone (Tink + Android Keystore), never logged, and left out of backups.
- The Plan has two pages, Steps and Stash map, a swipe apart. The map shows every slot grouped by kind, now or after the plan.
- Stash size comes from ARC Tracker when it reports one, or from the Storage screen's picker (expansion level 1 to 12,
  plus 12 slots per Expedition). When ARC Tracker reports used slots, the Plan uses its count.
- More than one game account: add each in Settings, Accounts. Each has its own stash, choices and API key; the app key
  and game data are shared. Background sync and backups cover every account.

## Build

Needs JDK 21 and the Android SDK (compileSdk 36).

    ./gradlew :core:test          # unit tests
    ./gradlew :app:assembleRelease

Release signing reads `keystore.properties` (see `keystore.properties.example`). That file and the keystore
are never committed.

## Game data

- `app/src/main/assets/gamedata.json` is built by `./gradlew :core:buildSnapshot -PmfDir=… -Pcommunity=… -Parctracker=… -Pout=…`.
- `app/src/main/assets/arctracker.json` is built by `tools/at/build_arctracker.py` from `tools/at/research.txt`.
