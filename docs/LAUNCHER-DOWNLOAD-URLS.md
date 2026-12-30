# Launcher 下载地址：共享 Android 套件 release feed（`tzhazuma/artcraft-android` `v2026.12.22`）

## 目标

ArtCraft Launcher Android 版的所有查询与下载都必须来自**共享的 Android 套件发布仓库**
`tzhazuma/artcraft-android` 的 release `v2026.12.22`，而不是上游 `storytold/*` 的桌面版 release
或上游托管 feed（`release_info.json`）。

## 上游链路

`owner/repo` 决定一切：

| 位置 | 代码 | 作用 |
|---|---|---|
| `crates/core/src/release.rs` `download_prefix(repo)` | `https://github.com/{repo}/releases/download/` | 资产 URL 与 `SHA256SUMS.txt` 前缀 |
| `crates/native/src/source.rs` `ask_pages` | Android：固定 `v2026.12.22` 的 `SHA256SUMS.txt`（其他平台：`releases/latest` 重定向） | 免 API 配额的兜底查询 |
| `crates/native/src/source.rs` `ask_api` | Android 稳定版：`/repos/tzhazuma/artcraft-android/releases/tags/v2026.12.22`（预发布/其他平台仍用上游路径） | REST 查询（etag） |
| `crates/native/src/backend.rs` `feed_repo(feed, app)` | `feed.map_or_else(\|\| app.repo, \|f\| f.repo_for(app))` | **唯一接缝** |

## 改动（`ports/craft-launcher-android/upstream/0004-port-suite-feed.patch` + `0001-platform-android.patch`）

在 `crates/native/src/backend.rs`：

```rust
#[cfg(target_os = "android")]
pub const PORT_RELEASE_REPO: &str = "tzhazuma/artcraft-android";

fn feed_repo(feed: Option<&Feed>, app: &CraftApp) -> String {
    #[cfg(target_os = "android")]
    {
        let _ = (feed, app);
        return PORT_RELEASE_REPO.to_string();
    }
    feed.map_or_else(|| app.repo.to_string(), |f| f.repo_for(app))
}

fn feed_url() -> String {
    if cfg!(target_os = "android") {
        return String::new();   // 上游托管 feed 是桌面版，Android 直接跳过、走 GitHub
    }
    …
}
```

- `feed_repo()` 在 Android 上**对所有 app（含 launcher 自身）** 返回同一个仓库，资产下载 URL
  指向 `tzhazuma/artcraft-android`。`0006` 再把查询固定到 release tag `v2026.12.22`，不再请求
  `/releases/latest`：该仓库后来发布的单应用热修 tag（如 `solidcraft-fix-20261229`）会被 GitHub
  标为 Latest，但里面只有那一个应用的 APK，会让其余全部卡片显示 `Not available`。
- Android 只接受 `tag == v2026.12.22` 的缓存条目（旧版缓存下来的热修 release 及其 ETag 会被忽略），
  并把新鲜缓存共享给同一轮 sweep 的 worker；`ask_pages` 也直接拉固定 tag 的 `SHA256SUMS.txt`。
- 共享 tag `v2026.12.22` 解析出的 `2026.12.22` 不是各应用版本；`publish_latest` 在 Android 上把
  `release.version` 改为该应用命中的 APK 文件名中的版本，使已装且版本一致的卡片显示 `UpToDate`/`Open`。
- `feed_url()` 返回空串；`0006` 还让 `feed_and_fallback` 在 Android 直接返回 `None` 和
  `trust_feed = false`（连本地 `feed.json` 缓存也不读），不会出现缓存的桌面 feed 在后续轮次
  被当成 Fresh 覆盖仓库查询的情况。
- `crates/core/src/release.rs` `ReleaseQuery::for_app` 在 Android 上把 `former_repo` 设为 `None`，
  避免 `with_former` 在无结果时回退到上游的旧仓库名。
- `launcher_update()` 在 Android 上直接返回：启动器自身没有应用内自更新，更新通过浏览器下载 APK。
- 非 Android 构建（包括 host 测试）完全保持上游行为。

## 资产命名

`parse_asset_name` 期望 `<stem>-<version>-<os>-<arch>.<ext>`，`v2026.12.22` release 里每个 APK 使用
**catalog id** 作为 stem（PrintCraft 的 catalog id 是 `pdfcraft`，旧名 `printcraft` 也在
`stems()` 中）：

```
photocraft-<ver>-android-arm64.apk      vectorcraft-<ver>-android-arm64.apk
filmcraft-<ver>-android-arm64.apk       lightcraft-<ver>-android-arm64.apk
pdfcraft-<ver>-android-arm64.apk        effectcraft-<ver>-android-arm64.apk
designcraft-<ver>-android-arm64.apk     figcraft-<ver>-android-arm64.apk
wordcraft-<ver>-android-arm64.apk       soundcraft-<ver>-android-arm64.apk
deckcraft-<ver>-android-arm64.apk       cadcraft-<ver>-android-arm64.apk
gridcraft-<ver>-android-arm64.apk       solidcraft-<ver>-android-arm64.apk
mailcraft-<ver>-android-arm64.apk       notecraft-<ver>-android-arm64.apk
artcraft-launcher-<ver>-android-arm64.apk（本移植）
```

`v2026.12.22` 是稳定 semver tag（解析为 `2026.12.22`），`ordinary_release_allowed` /
`choose_version_with_policy` 的稳定通道过滤通过；`SHA256SUMS.txt` 列出 release 中每个 APK 的
sha256，下载时逐个校验。

## 验证

host 测试（CI 中运行）：

```bash
cd src/craft-launcher
cargo +stable test -p artcraft-launcher-core platform
```

`platform::tests::android_selects_arm64_apk_from_the_suite_release` 断言
`parse_asset_name("photocraft-0.24.6-android-arm64.apk", &["photocraft"])`、`pdfcraft-…`、
`artcraft-launcher-0.21.1-android-arm64.apk` 均解析为 `PackageKind::Apk` 且
`pick_asset` 在 `Platform { os: Os::Android, arch: Arch::Arm64 }` 上命中正确的 arm64 APK，其他
Android 架构不命中。
