# Stash Optimizer (version 1.4)

An Android app for ARC Raiders that frees up stash space. It loads your stash from ARC Tracker (or a pasted
list), then suggests what to craft, what to move into Outpost furniture, what to sell or recycle, and which
research items to hand in, while keeping the materials for the upgrades, projects, quests and researches you tick.

- Item data, prices, recipes and icons: MetaForge. Workshop, Outpost, project and Research Station costs:
  ARC Tracker (a copy ships in the app; Refresh updates it). Stash and workshop levels: ARC Tracker, with your keys.
- Keys are encrypted on the phone (Tink + Android Keystore), never logged, and left out of backups.

## Build

Needs JDK 21 and the Android SDK (compileSdk 36).

    ./gradlew :core:test          # unit tests
    ./gradlew :app:assembleRelease

Release signing reads `keystore.properties` (see `keystore.properties.example`). That file and the keystore
are never committed.

## Game data

- `app/src/main/assets/gamedata.json` is built by `./gradlew :core:buildSnapshot -PmfDir=… -Pcommunity=… -Parctracker=… -Pout=…`.
- `app/src/main/assets/arctracker.json` is built by `tools/at/build_arctracker.py` from `tools/at/research.txt`.
