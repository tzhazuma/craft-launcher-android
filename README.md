# ArtCraft Launcher on Android (arm64-v8a)

Android port of [ArtCraft Launcher](https://github.com/storytold/craft-launcher) **v0.21.1**
(upstream commit `ec343ef5c9321e11c08530111dc8409040db233f`) — the installer/updater for the Craft
App Suite, written in pure Rust + egui/eframe.

The launcher's real egui interface (`artcraft-launcher-ui-egui`) and its real backend
(`artcraft-launcher-native`: GitHub release lookups, downloads, SHA-256 verification) are reused.
The port adds an Android shell crate (`ports/craft-launcher-android/`) plus six focused upstream
patches (`ports/craft-launcher-android/upstream/0001`–`0006`).

| | |
|---|---|
| Package | `ai.storyteller.artcraftlauncher` (upstream's bundle id is `ai.storyteller.artcraft-launcher`; a hyphen is not legal in an Android applicationId) |
| minSdk / targetSdk | 31 / 35 |
| ABI | arm64-v8a |
| Release signing | persistent keystore in repository secrets (`LAUNCHER_KEYSTORE_B64` / `LAUNCHER_KEYSTORE_PASSWORD`), applied with `apksigner` |

## Where releases come from: the shared Android suite feed

Every release lookup and download in the Android build goes through one seam, `feed_repo()` in
`crates/native/src/backend.rs`. On Android it returns the single suite release repository
`tzhazuma/artcraft-android`, whose release `v2026.12.22` carries every Craft App's APK plus a
`SHA256SUMS.txt` listing every asset:

```
https://github.com/tzhazuma/artcraft-android/releases/download/v2026.12.22/<catalog-id>-<version>-android-arm64.apk
```

- `crates/core/src/platform.rs` adds `Os::Android` and `PackageKind::Apk`; the Android platform
  matches the `android-arm64` asset token only, and every app is offered as an `.apk`.
- `feed_url()` returns an empty string on Android, so upstream's hosted desktop feed is never
  consulted (and the repo-move following that could reach `storytold/*` is disabled, including
  `ReleaseQuery::former_repo`).
- `v2026.12.22` parses as a stable semver tag, so the ordinary release picker accepts it; the
  SHA-256 of every downloaded APK is verified against the release's `SHA256SUMS.txt`.
- The launcher's own in-app self-updater is disabled on Android (`launcher_update` returns early);
  launcher updates are installed by downloading the APK from the release page.

See [docs/LAUNCHER-DOWNLOAD-URLS.md](docs/LAUNCHER-DOWNLOAD-URLS.md) for the full chain.

## Installing apps on Android

`install.rs` handles `PackageKind::Apk` by opening the asset's HTTPS GitHub release URL in the
system browser (`/system/bin/am start -a android.intent.action.VIEW -d <url>`). Android's
DownloadManager fetches the APK and the system package installer asks the person to install it.
The system owns installed packages, so the launcher does not write a desktop install record; it
detects installed APKs through `PackageManager` and starts them with their launcher Intent.

`MainActivity` writes `<package id>\t<version name>` lines to `files/installed-apps.txt` before
`super.onCreate()` (so the first native detection already sees them) and on `onResume()`. It probes
the candidate package ids explicitly via `getPackageInfo` in addition to listing `ai.storyteller.*`
packages, and `<queries>` names every candidate explicitly. Android package ids that differ from
the catalog bundle id are mapped in `crates/native/src/android.rs` (`package_ids`): PdfCraft →
`ai.storyteller.printcraft` (also `ai.storyteller.pdfcraft`), MailCraft → `work.mailcraft.android`
(also legacy `ai.storyteller.mailcraft` and `io.github.billsecond.mailcraft`), and SolidCraft's
declared and `ai.storyteller.solidcraft` ids are both tried.

For `Open`, Rust records the detected package id in `files/launch-request.txt` via an atomic rename;
`MainActivity` watches that file, calls `getLaunchIntentForPackage` (falling back to a queried
`MAIN`/`LAUNCHER` component), and calls `startActivity` with `FLAG_ACTIVITY_NEW_TASK`. Installed APKs are system-managed (`externally_managed: true`), so their primary button is
`Open` (`UpToDate` when versions match, `Installed` otherwise). Uninstalled catalog entries with no
APK in the pinned suite release (e.g. unported apps) still honestly report `Not available`.

## TLS on Android

`ureq`'s `RootCerts::PlatformVerifier` needs a Kotlin/Maven `rustls-platform-verifier` component
the shell does not ship, so `http.rs` reads Android's system trust store directly from
`/system/etc/security/cacerts` (one PEM root per file) into `RootCerts::new_with_certs`. Non-Android
builds keep `PlatformVerifier`.

## Patches (apply in order on a pristine checkout of the target tag)

| Patch | Area |
|---|---|
| `0001-platform-android.patch` | `Os::Android` + `PackageKind::Apk`, Android asset matching and test, no former-repo fallback on Android, exhaustive `Os` arms in `nightly_profile.rs` and `ui-egui/install_target.rs` |
| `0002-paths-root.patch` | `paths::set_root(PathBuf)` override checked first in `Paths::new` and `Paths::new_resolved` (`dirs` answers nothing on Android) |
| `0003-android-tls-roots.patch` | `root_certs()` reads `/system/etc/security/cacerts` on Android |
| `0004-port-suite-feed.patch` | `feed_repo()` → `tzhazuma/artcraft-android` on Android, `feed_url()` empty, no in-app launcher self-update on Android |
| `0005-android-apk-install.patch` | `available_kinds()` → `[Apk]` on Android; `install()` opens the APK URL in the browser |
| `0006-android-availability.patch` | Pinned `v2026.12.22` lookup + cache isolation + per-APK version; `InstallSource::Apk`; Android package snapshot detection and file-bridge `launch` with package mapping and tests |

## Build (GitHub Actions)

`.github/workflows/build-launcher.yml` (`workflow_dispatch`, inputs `upstream_tag` and
`release_tag`, both default `v0.21.1`) checks out upstream at the tag into `src/craft-launcher`,
applies all six patches, runs the host platform tests, builds `libmain.so` with
`cargo ndk -t arm64-v8a` (`scripts/build-so.sh craft-launcher`), generates the Gradle shell
(`scripts/make-shell.sh` with package `ai.storyteller.artcraftlauncher` and the `craft-launcher`
icon set), assembles the APK (`scripts/build-apk.sh`), signs and verifies it with `apksigner` /
`zipalign -P 16` / `aapt2`, and publishes the standalone release on this repository
(`ArtCraftLauncher-<version>-android-arm64.apk` + `SHA256SUMS.txt`).

The shared suite asset `artcraft-launcher-<version>-android-arm64.apk` is uploaded into
`tzhazuma/artcraft-android` release `v2026.12.22` with `/home/azuma/bin-suite/upload_suite_apk.sh`,
which also rebuilds that release's `SHA256SUMS.txt` from the API asset digests.

### Local build

```bash
git clone --depth 1 --branch v0.21.1 https://github.com/storytold/craft-launcher.git src/craft-launcher
for p in ports/craft-launcher-android/upstream/*.patch; do git -C src/craft-launcher apply "$PWD/$p"; done
(cd src/craft-launcher && cargo +stable test -p artcraft-launcher-core platform)
source scripts/env.sh && artcraft_check_env
bash scripts/build-so.sh craft-launcher
bash scripts/make-shell.sh "$PWD/src/craft-launcher" craft-launcher-android \
    ai.storyteller.artcraftlauncher "ArtCraft Launcher" 0.21.1 craft-launcher
GRADLE_BIN=gradle bash scripts/build-apk.sh craft-launcher 0.21.1
```

→ `out/ArtCraftLauncher-0.21.1-android-arm64.apk`

### Availability fix verification (patches `0001`–`0006`)

- Host tests: `cargo test -p artcraft-launcher-core` (131 passed, 1 ignored) and
  `cargo test -p artcraft-launcher-native --lib android` (5 passed, covering package-id aliases and
  invalid launch targets, pinned-tag API URL and stale-tag cache rejection, per-app asset versions,
  and absence of a Photocraft asset in a SolidCraft-only release). On the port baseline the full
  native `--lib` run has one pre-existing `nightly_profile` registry-count mismatch in an untouched
  module; HTTP mock tests also need `ALL_PROXY` unset when `ureq` is built without `socks-proxy`.
- Android release APK assembled with Gradle, `zipalign -P 16` checked and `apksigner` verified
  against the same debug certificate as the previously installed `0.21.1` build.
- Device verification (cold start after `pm install -r`): all 15 installed Craft APKs on the phone
  moved from `Not available` (showing a shared `solidcraft-fix-20261229` version) to their own
  `Current Version` and an `Open` button, sorted ahead of uninstalled cards. Tapping `Open` on
  CADCraft, DeckCraft, PdfCraft (`ai.storyteller.printcraft`), MailCraft (`work.mailcraft.android`)
  and PhotoCraft switched the top resumed activity to each matching package; MailCraft's window
  rendered fully in the screenshot, while the other wgpu apps' own surfaces captured white on this
  ROM. Uninstalled catalog entries that have no APK in `v2026.12.22` (AniCraft, BoxCraft, Craft
  Anything, LoopCraft, TextureCraft, MaterialCraft, StencilCraft) still honestly show `Not available`.

See [STATUS.md](STATUS.md) for measured evidence and known limits.

## Licence

Derived from upstream, licensed `MIT OR Apache-2.0`; the same terms apply. Upstream is not
affiliated with this port.
