# Android Port of Spooner Systems (unofficial, test build)

**Ported by grrminator. All credit for Spooner Systems goes to CitizenSpooner.**

> **Unofficial.** This port is not made, maintained, supported or endorsed by CitizenSpooner. Please don't send him questions or bug reports about the Android version; open an issue here instead.

An unofficial Android port of **Spooner Systems**, which is created by **CitizenSpooner** (https://github.com/citizenspooner/SpoonerSystems-Beta). He allowed the port to be made; that is not an endorsement of it. Free and non-commercial. His dashboard is shown exactly as he designed it.
Star Citizen®, its ship models and all game content belong to Cloud Imperium Rights LLC and Ltd. Not affiliated with or endorsed by Cloud Imperium.

**This repo holds only the Android parts.** CitizenSpooner's program (his dashboard, service and data) is not stored here: each build downloads it from [his repo](https://github.com/citizenspooner/SpoonerSystems-Beta) at the version set in `gradle.properties`, and packs it into the app unchanged.

See [PORT_PLAN.md](PORT_PLAN.md) for how it works and what's next.

## What this build does

- Runs **his own service** (`server/dash_server.pyc`, unchanged) on the phone or tablet, in Python 3.13.
- Shows **his dashboard** in full screen.
- Connects to **SpoonerRelay on your game PC** (the same relay the second-PC setup uses, in Game PC mode). No Spooner PC is needed. Over Wi-Fi it gets:
  - live telemetry,
  - the live `Game.log`, `USER.cfg` and keybinds (`actionmaps.xml`). The game PC's copies always win, and a copy from the phone that would remove one of your settings is refused,
  - whether Star Citizen is running,
  - **button presses**: tap a dash button and the key is pressed on the game PC, only while Star Citizen is the window in front there.

**Tested off-device** (Python 3.13 with no grpcio, his real service, a stand-in game PC relay, a fake gRPC game):
- The service starts, the Windows-only functions are swapped, `Game.log` is read and telemetry goes live.
- The relay client mirrors the files, follows game start and stop, and tunnels telemetry.
- The game PC's `USER.cfg` replaces a stale mirror copy, and a removed setting is refused.
- Keys arrive as down/up pairs with modifiers around them, with the same 120 ms limit as the Windows app.

## Connect it to your game PC

1. On the game PC, run **SpoonerRelay** in **Game PC** mode, with the firewall rule from its README. Note its **LAN address** and **token** (Settings shows both).
2. Start the app. On first run it asks for the **game PC address**, **port** (50600) and **token**. Tap **Test connection**, then **Save & connect**.
3. To change them later, press the phone's **Back** button.

The phone must be on the same network as the game PC. The relay only accepts local-network addresses.

## Build it

You need, on the PC you build on:

1. **Android Studio** (current version).
2. **Python 3.13** from python.org, with "Add python.exe to PATH" ticked. The build uses it to prepare the app's Python packages (Chaquopy requires the same Python version as the app). Check with `py -3.13 --version`.

Then:

1. In Android Studio: **File > Open** and pick this repo's folder.
2. Let it **sync**. The first sync downloads Gradle and the plugins, which takes a while. If Android Studio offers to upgrade the Android Gradle Plugin, **say no** for now: the Python plugin (Chaquopy 17.0.0) supports AGP up to 9.1.
3. Pick a device:
   - **Phone/tablet:** turn on Developer options and USB debugging, plug it in, and allow the PC.
   - **Emulator:** Device Manager > create a device with an **x86_64** system image (API 26 or newer).
4. Press **Run ▶**. The first build downloads Spooner's files from his GitHub (about 65 MB, once per version, kept in `.spooner/`).

The first launch copies his files into app storage (a few seconds), starts Python, then shows the dashboard.

### If something goes wrong

- **Sync fails mentioning Python:** install Python 3.13 and make sure `py -3.13` works, then **File > Sync Project with Gradle Files**.
- **"Spooner's service didn't start":** open **Logcat**, filter on `python.stderr` and `SpoonerAndroid`, and send the lines.
- **"Couldn't list Spooner ... on GitHub":** check your internet connection and that `spooner.version` is one of [his release tags](https://github.com/citizenspooner/SpoonerSystems-Beta/tags). If GitHub says you hit its rate limit (HTTP 403), wait an hour, or set a `GITHUB_TOKEN` environment variable.
- **Build is huge or slow:** the 3D ship holograms (`models/`, ~1.1 GB) are left out by default; the app downloads each ship from his repo the first time it's shown. Set `spooner.includeModels=true` in `gradle.properties` to put them all in the APK instead.

### Updating to a new Spooner version

1. In `gradle.properties`, set `spooner.version` to his new tag (for example `v0.1.40`).
2. Sync and Run. The build downloads that version.
3. Check the app starts and goes live. If his service changed a lot, `android_main.py` logs a `WARNING` for anything it couldn't swap.

## What's where

| File | What it does |
|---|---|
| `app/src/main/java/.../MainActivity.java` | Copies his files, starts Python, shows the page, handles the page's messages to the "Windows app" (copy, open link, quit, press), game PC connection settings. |
| `app/src/main/java/.../RelayClient.java` | Talks to SpoonerRelay on the game PC: same protocol and rules as the relay's Spooner-PC side (`Sink.cs`, `FileSync.cs`). |
| `app/src/main/java/.../Keys.java` | Key names to scan codes, the same table as the Windows app's `Keys.Build()`. |
| `app/src/main/assets/bridge.js` | Stands in for WebView2's `window.chrome.webview`, injected in front of his page's scripts. |
| `app/src/main/python/android_main.py` | Loads his `dash_server.pyc` and swaps its 7 Windows-only functions (game running, game exe, memory x3, FPS, self-update). |
| `app/src/main/python/grpc/` | Small pure-Python replacement for `grpcio`, which has no Android builds. |
| `app/build.gradle.kts` | Downloads his `app/`, `server/`, `keybinds/` (at `spooner.version`) and packs them into the APK at build time. His files are never edited. |
