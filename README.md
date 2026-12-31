<img src="hatch-icon.png" alt="Hatch icon" width="96">

# Hatch

A personal Android app store. Hatch installs and updates my own apps straight from my laptop over [Tailscale](https://tailscale.com).

## How it works

```
APKs on the laptop  →  server/store.py  →  tailscale serve  →  Hatch on the phone
```

- `server/store.py` serves the APKs listed in `server/apps.json`, listening on `127.0.0.1:8765`.
- `tailscale serve` makes that port reachable over HTTPS, from the tailnet only.
- The Android app (Kotlin, Jetpack Compose) lists the apps, downloads them and hands them to Android's package installer.

## Features

- Install, update and open apps, with search and filters (All, Updates, Installed, Not installed).
- Updates are detected by comparing the APK's SHA-256, so a rebuild counts even if the version is unchanged.
- Each download is checked against that hash before installing.
- Downloads continue in the background, with progress and cancel in the notification.
- Release notes, size and build time for each app.
- When the laptop is unreachable, installed apps can still be opened.

## Requirements

**Laptop** (the server currently expects Windows)

- Python 3
- Android SDK with build tools (`aapt2`), found through `ANDROID_HOME`, or at `~/Android/Sdk`
- Tailscale

**Building the app**

- JDK 17 or newer
- Android SDK Platform 37.1

**Phone**

- Android 8.0 (API 26) or newer
- Tailscale, signed in to the same tailnet

## Setup

1. Set `storeUrl` in `gradle.properties` to your laptop's Tailscale HTTPS address, without a trailing slash:

   ```properties
   storeUrl=https://<machine>.<tailnet>.ts.net
   ```

2. Build the app (`./gradlew` on macOS, Linux or Git Bash):

   ```powershell
   .\gradlew.bat assembleDebug
   ```

3. Create your app list from the example, then edit it (see [Adding an app](#adding-an-app)):

   ```powershell
   Copy-Item server/apps.example.json server/apps.json
   ```

   The first entry is Hatch itself, so keep it. Replace or remove the `myapp` placeholder. `server/apps.json` is ignored by Git.

4. Start the server, then publish it to your tailnet:

   ```powershell
   python server/store.py
   tailscale serve --bg 8765
   ```

5. On the phone, open the same address in a browser, download Hatch and install it. After that, Hatch handles installs and updates, including its own.

## Adding an app

Add an entry to `server/apps.json`:

```json
{
  "id": "myapp",
  "apk": "../../MyApp/app/build/outputs/apk/release/app-release.apk",
  "icon": "../../MyApp/icon.png",
  "notes": "../../MyApp/store-notes.txt"
}
```

| Field   | Meaning                                                      |
| ------- | ------------------------------------------------------------ |
| `id`    | Unique name used in URLs: letters, digits, `_` and `-`       |
| `apk`   | Path to the built APK                                        |
| `icon`  | Path to a PNG icon                                           |
| `notes` | Optional text file, shown under "What's new"                 |

Paths are relative to `server/`. Edits apply without restarting the server, and an app whose APK doesn't exist is left out of the list.

## Notes

- An update must be signed with the same key as the installed app, or Android refuses it.
- The first install needs "Install unknown apps" allowed for the browser, and later for Hatch.
- The server has no authentication of its own. Access control comes from your tailnet, so don't expose it with `tailscale funnel`.
