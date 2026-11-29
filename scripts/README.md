# Audio SaaS emulator launcher

On Windows, double-click `start-audio-saas.bat`. It is self-contained: only this file is needed. Edit the blank `set` variables at the top to override discovery. It runs its embedded PowerShell code in memory, without a separate or extracted .ps1 file. The window pauses on errors so you can read the message. No machine-wide execution policy changes are made.

Alternatively, run from any working directory:

```powershell
.\scripts\start-audio-saas.bat
```

```sh
sh scripts/start-audio-saas.sh
```

The Windows launcher uses built-in Windows PowerShell 5.1 or newer. The sh variant targets Linux/macOS and also handles SDK paths under Git Bash on Windows. It requires `curl`, `jq`, standard Unix tools, and `sha256sum` or `shasum` when GitHub supplies a checksum.

Install Android SDK Emulator and Platform Tools, and create an AVD in Android Studio Device Manager first. The launcher does not install SDK components or create virtual devices.

## Configuration

All optional overrides are blank at the top of each script:

| Windows BAT variable | sh | Meaning |
| --- | --- | --- |
| AUDIOSAAS_EMULATOR_PATH | EMULATOR_PATH | Full emulator executable path |
| AUDIOSAAS_ADB_PATH | ADB_PATH | Full adb executable path |
| AUDIOSAAS_SDK_ROOT | SDK_ROOT | Android SDK directory |
| AUDIOSAAS_AVD_NAME | AVD_NAME | Name shown by emulator -list-avds |
| AUDIOSAAS_DEVICE_SERIAL | DEVICE_SERIAL | Emulator serial, such as emulator-5554 |
| AUDIOSAAS_PACKAGE_NAME | PACKAGE_NAME | Defaults to dev.alnoer.audiosaas |
| AUDIOSAAS_APK_ASSET | APK_ASSET | Defaults to app-release.apk |
| AUDIOSAAS_REPOSITORY | REPOSITORY | Defaults to Stock-Inc/audio-saas-mobile |
| AUDIOSAAS_GITHUB_TOKEN | GITHUB_TOKEN_OVERRIDE | Optional API token; falls back to GITHUB_TOKEN environment variable |

Tool discovery checks the configured SDK, ANDROID_SDK_ROOT, ANDROID_HOME, the repository's local.properties, conventional Android Studio SDK directories, and PATH. This does not scan every disk. Explicit paths must point to existing tools.

With no AVD/serial override, reuse the only running emulator, or start the first installed AVD alphabetically. Multiple running emulators require an override. Physical devices are ignored. With an AVD override, reuse its running instance if found. When setting both AVD and serial, ensure they refer to the same device; serial selects the target.

Only one launcher may run at a time. It checks host emulator processes as well as ADB before starting an instance; an unidentified or offline emulator must finish starting or be closed normally before retrying. Newly started emulators use `-no-snapshot` (cold boot, no Quick Boot load/save). Installed apps and files are preserved; the previous running screen/RAM state is not restored. The sh launcher removes its lock on normal exit; if force-killed, remove the stale lock directory named in its error after confirming no launcher is still running.

The emulator starts before GitHub is queried. After Android boot and package scanning finish, check exact package presence for user 0 and compare its versionName against the latest stable GitHub release tag. The log names the device and package. If only the Android Studio debug package is present, say so explicitly; it is a separate installation. An unreadable installed version or failed package query is an error, never treated as an absent app. Download only when absent or older, verify GitHub's SHA-256 digest when supplied, wait for Android boot, and install with adb install -r. Then reverse tcp:9090 and tcp:8081 and resolve/start the launcher activity.

Versions must use major.minor.patch, optionally prefixed with v. Release tags must match the APK's versionName, and versionCode must increase for upgrades. Prereleases are excluded by GitHub's latest-release endpoint. The debug package dev.alnoer.audiosaas.debug is a separate app and is not compared or overwritten by default. Leave AUDIOSAAS_PACKAGE_NAME at its default for the published APK.

The launcher stops on network/API errors, missing assets, checksum errors, boot timeout, or install errors. It never uninstalls an existing app or forces a downgrade. Signature conflicts and insufficient emulator storage must be resolved separately. Boot timeout is configurable below the blank overrides (300 seconds by default). Downloaded temporary files are removed after use; the sh emulator startup log is kept in the temporary directory.

The backend and Keycloak must already run on the host. Port reversal does not start those services.

## Checks without starting or modifying an emulator

```powershell
.\scripts\start-audio-saas.bat -SelfTest
.\scripts\start-audio-saas.bat -CheckOnly
```

```sh
sh -n scripts/start-audio-saas.sh
sh scripts/start-audio-saas.sh --self-test
sh scripts/start-audio-saas.sh --check
```

Self-tests exercise version ordering, including equal/newer installed versions and double-digit components. Check mode discovers tools and checks the live release metadata and asset name; it does not boot, install, reverse ports, or launch the app.
