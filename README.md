# ArtCraft Launcher on Android (arm64-v8a)

Android port of [ArtCraft Launcher](https://github.com/storytold/craft-launcher) v0.4.1 — the
installer/updater for the Craft App Suite, written in pure Rust + egui/eframe.

The launcher's real egui interface (`artcraft-launcher-ui-egui`) and its real backend
(`artcraft-launcher-native`: GitHub release lookups, downloads, SHA-256 verification) are reused
**unchanged**. The port adds only a platform crate plus five small upstream changes, all kept as a
patch in `ports/craft-launcher-android/upstream/`.

| | |
|---|---|
| Package | `ai.storyteller.artcraftlauncher` (upstream's bundle id is `ai.storyteller.artcraft-launcher`; a hyphen is not legal in an Android applicationId) |
| minSdk / targetSdk | 31 / 35 |
| ABI | arm64-v8a |
| APK | 23,547,020 bytes, SHA-256 `f3e3dc339ad37c02f03f063e53c0f07084ab1bb80a6bf5b47d46a49440283437` |

## Download addresses point at our own releases

This port changes **where the launcher looks releases up**: `RELEASE_OWNER` +
`CraftApp::release_repo()` in `crates/core/src/catalog.rs`, applied at the single seam every release
lookup and download goes through (`feed_repo` in `crates/native/src/backend.rs`). The download
prefix becomes `https://github.com/tzhazuma/<app>-android/releases/download/` instead of upstream's
desktop releases. Documentation links (`repo_url`, `releases_url`, `website`) deliberately stay on
upstream.

See [docs/LAUNCHER-DOWNLOAD-URLS.md](docs/LAUNCHER-DOWNLOAD-URLS.md) for the full chain and the
test that proves it.

## Build

```bash
git clone --depth 1 https://github.com/storytold/craft-launcher.git src/craft-launcher
cd src/craft-launcher
git apply ../../ports/craft-launcher-android/upstream/0001-release-owner-override.patch
cd ../..
source scripts/env.sh && artcraft_check_env
scripts/build-so.sh craft-launcher
scripts/make-shell.sh "$PWD/src/craft-launcher" craft-launcher-android \
    ai.storyteller.artcraftlauncher "ArtCraft Launcher" 0.4.1 craft-launcher
scripts/build-apk.sh craft-launcher
```

→ `out/ArtCraftLauncher-0.4.1-android-arm64.apk`

See [STATUS.md](STATUS.md) for the measured evidence and the complete pitfall list.

## Licence

Derived from upstream, licensed `MIT OR Apache-2.0`; the same terms apply. Upstream is not
affiliated with this port.
