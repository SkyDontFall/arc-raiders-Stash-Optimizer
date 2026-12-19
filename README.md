<img src="assets/icon.svg" width="64" height="64" alt="">

# Stash Optimizer

An Android app for ARC Raiders that frees up stash space. It loads your stash from ARC Tracker (or you
paste or type it), then tells you what to craft, what to move into outpost furniture and what to sell,
while keeping what your workshop, quests and projects still need.

- Works offline. The internet is used only to sync with ARC Tracker and to refresh game data.
- Your two ARC Tracker keys are encrypted on the phone (Tink + Android Keystore). They are never
  logged, never in the code or on GitHub, and left out of Android's cloud backup and of the app's own
  backup file.
- No screenshots, no image reading, no AI services.

## Install it on your phone from Android Studio

1. Install the latest stable [Android Studio](https://developer.android.com/studio). It must support
   Android Gradle Plugin 9.5.
2. **File > Open** and choose this project folder. Wait for "Gradle sync" to finish (the first time
   downloads a lot).
3. On the phone, turn on developer mode: **Settings > About phone**, tap **Build number** 7 times.
4. Then **Settings > System > Developer options**, turn on **USB debugging**.
5. Plug the phone in with a USB cable and tap **Allow** on the phone when it asks.
6. In Android Studio, pick your phone in the device list at the top and press the green **Run** ▶ button.

The app opens on Settings the first time so you can add your keys.

## Build a signed APK (to install without Android Studio)

Release signing is already set up on this computer (see "Your signing key" below).

1. In Android Studio: **View > Tool Windows > Build Variants**, set `app` to **release**.
2. **Build > Generate App Bundles or APKs > Generate APKs**.
3. The APK is `app/build/outputs/apk/release/app-release.apk`.

Or from a terminal in the project folder: `gradlew assembleRelease` (Windows: `gradlew.bat assembleRelease`).

To install: copy the APK to the phone and open it (allow "install unknown apps" for your file manager
when asked), or with the phone plugged in run `adb install -r app/build/outputs/apk/release/app-release.apk`.

A release build and a debug build (from the Run button) are signed with different keys, so Android
won't install one over the other. Uninstall the other one first, after making a backup with
**Settings > Back up**.

### Your signing key

The release key is **outside** this project, so it never goes to git:

`C:\Users\dot mash\Documents\StashOptimizer-signing\stash-optimizer-release.jks`

The password is in `READ ME - back this folder up.txt` in the same folder, and in `keystore.properties`
in this project folder (git ignores that file).

**Back up that folder** (USB stick, password manager). Without it you can't install updates over the
installed app; you'd have to uninstall it and lose its data.

On another computer, copy the folder over and create `keystore.properties` in the project folder:

```properties
storeFile=C\:/path/to/stash-optimizer-release.jks
storePassword=...
keyAlias=stash-optimizer
keyPassword=...
```

Without `keystore.properties` the release build is simply unsigned.

## ARC Tracker keys

You need two keys, both from [arctracker.io](https://arctracker.io):

- **App key** (starts `arc_k1_`): Developer Dashboard > register an app.
- **Personal key** (starts `arc_u1_`): Settings > Developer Access > create a key. Tick `stash:read`,
  plus `hideout:read`, `quests:read` and `projects:read` so the app knows what you still need.

Paste them in the app's **Settings** and press **Test**.

ARC Tracker doesn't document the exact field names in its replies, so the app reads them leniently. If a
sync looks wrong, **Settings > Open the debug screen** shows exactly what ARC Tracker sent (never your keys).

## Game data

A copy of the game data (items, recipes, workshop, quests, projects) from
[RaidTheory/arcraiders-data](https://github.com/RaidTheory/arcraiders-data) is bundled in
`data/src/main/assets/gamedata.json`, so the app works on first launch. The app refreshes it weekly on
Wi-Fi, or when you press **Refresh game data now** in Settings.

To update the bundled copy: download the repository zip and run
`python tools/build_gamedata.py path/to/arcraiders-data-main.zip`.

## For developers

| Module | What's in it |
| --- | --- |
| `core` | Plain Kotlin: the optimizer, goals and needs, paste parsing, ARC Tracker reply parsing. |
| `data` | Room database, ARC Tracker and GitHub clients, encrypted key store, backups, WorkManager jobs. |
| `app` | Compose screens, the design system (`ui/theme`, `ui/components`) and the home-screen widget. |

Design system notes: [docs/design/DESIGN.md](docs/design/DESIGN.md).

Tests: `gradlew test`.

- `core`: the optimizer and paste parser are checked against the original web prototype's own JavaScript
  (`tools/golden/make_golden.js` writes the expected results).
- `data`: Room, the bundled game data import, backups and a full sync against a fake ARC Tracker server,
  on Robolectric.
- `app`: a smoke test that starts the real app and opens every screen.

One deliberate difference from the prototype: a pasted line like `Mystery Box 2` now keeps its name
(the prototype read it as "Mystery Bo" × 2).
