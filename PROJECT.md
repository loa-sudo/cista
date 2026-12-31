# Project: Cista. v1.2.0

## Architecture
Cista. is a serverless native Android photo & video gallery backed by a private Telegram channel/group via the Bot API (`minSdk 26`, `targetSdk 35`, Kotlin `2.0.21`, Jetpack Compose BOM `2024.10.01`, Material 3, Room, WorkManager, Coil, Media3, OkHttp, ML Kit on-demand).

v1.2.0 upgrades five architectural layers while maintaining strict backward compatibility with existing Telegram indexes (`cista-index.json.gz`), 19 MB chunked uploads, and Room v2 → v3 migration:
1. **Startup, Build & Persistence Layer (M1)**: R8-minified signed `release` APK (`com.cista.app`, `versionName = "1.2.0"`, `versionCode = 3`), lazy WorkManager & ML Kit init, split `SecureConfigStore` (fast UI prefs vs lazy IO `EncryptedSharedPreferences` for bot secrets), Room DB v3 (`MIGRATION_2_3`, `exportSchema = true`, `BatchSessionEntity`, `localHdPreviewPath`, composite indices, chunked bulk DAOs), Gradle `-PincludeE2eTests=true` sourceSet hook, and `.gitignore` hygiene (`.agents/`, `.kotlin/`).
2. **Transfer & Cloud-Only Preview Engine (M2)**: Persistent `BatchSessionEntity` multi-batch full-album upload engine (device folders + virtual albums) on a single serialized WorkManager queue (`"cista_transfer_queue"`), streaming 19 MB chunker, 429 retry-after respect, Bot API `attach://thumb` fix, persistent `noBackupFilesDir` dual-tier previews (`320px` JPEG + crisp `~900px` WebP under configurable LRU cap), EXIF orientation fix, Coil custom `CloudMediaThumbFetcher` (`Semaphore(4)`) & API 29+ `LocalVideoThumbFetcher`, throttled real byte-level progress + atomic `.tmp` downloads, and Android 8–15 compatible Free Up Space (full, per-album, single-item).
3. **Anti-"AI-Slop" Design System (M3)**: 3-layer token architecture (`ui-ux-pro-max-skill` v2.15.0) — Primitive → Semantic (`ColorScheme` + `LocalCistaExtendedColors`) → Component (`CistaSpacing`, `CistaRadii`, `CistaMotion`), 7 mathematically WCAG 2.1 AA verified themes (new default `Estudio Neutro`, new signature `Nostalgia DSi`, refined `Arcilla Editorial`, `Bosque Libélula`, `Noche OLED`, `Océano Pizarra`, `Material You`), bundled offline OFL fonts (`Plus Jakarta Sans` + `JetBrains Mono` with `tnum`), theme-tinted dragonfly mark, bespoke 4-leaf clover vector, status/nav bar contrast sync, and decluttered `MediaThumbCard` + tactile album components.
4. **Fluid ViewModel & Nintendo DSi-Inspired Album Gallery (M4)**: Off-main-thread `Dispatchers.Default` derived flows (`filteredMedia`, debounced search, date grouping, album strip slots, batch preview, cache sizing) with `@Immutable` models; visual 2-column printed-cover `AlbumsScreen`; dedicated dual-mode `AlbumDetailScreen` defaulting to **Modo Mesa** (framed Hero Preview stage over subtle 2–3% archival micro-texture disabled in OLED + bottom-right tabular film-date ribbon + caret-anchored 4-button Sticker & Telegram capsule + horizontal snapping filmstrip with inline dark Date Milestone tiles `→ 26 AGO 2025` + timeline scrubber with 48dp `◀`/`▶` arrows + Presentación slideshow + landscape 2-pane reflow) with 1-tap toggle to **Cuadrícula** (persisted); and compact `AlbumBackupConfirmSheet`.
5. **Full-App Polish & Immersive UX (M5)**: Single root `Scaffold` shell keeping `GalleryScreen`/`AlbumDetailScreen` mounted behind an edge-to-edge immersive `MediaViewerScreen` (own `SnackbarHost`, scoped per-item transfer progress, atomic Share with `ClipData`, single-item Free Up Space), real moving fast-scroll thumb + multi-select Share/Download/Free-Space in `GalleryScreen`, aggregate `BatchSessionMonitorCard` + retry failed in `BatchesScreen`, mini-card theme picker + Compose M3 `TimePicker` + HD preview LRU controls in `SettingsScreen`, clean `OnboardingScreen`, and 100% `collectAsStateWithLifecycle()` migration.
6. **Dual-Track E2E Suite & Final Release (E2E Track + M6)**: Independent requirement-driven 4-tier opaque-box E2E suite (`TEST_INFRA.md` → `TEST_READY.md`, `app/src/e2eTest/java/com/cista/app/e2e/`, `scripts/run_e2e_suite.sh`), sequential Tier 1 → 2 → 3 → 4 pass, Tier 5 white-box adversarial hardening, signed R8 release APK verification (`apksigner verify`), `README.md` update, `apk-downloads` branch publish, and GitHub Release `v1.2.0`.

## Code Layout & Exclusive File Ownership
```
/home/antigravity/cista/
├── .gitignore                                         [M1]
├── .github/workflows/build-apk.yml                    [M6]
├── README.md                                          [M6]
├── PROJECT.md                                         [Project Orchestrator]
├── TEST_INFRA.md                                      [E2E Testing Track]
├── TEST_READY.md                                      [E2E Testing Track]
├── scripts/run_e2e_suite.sh                           [E2E Testing Track]
├── app/
│   ├── build.gradle.kts                               [M1, M6 version/signing check]
│   ├── proguard-rules.pro                             [M1]
│   ├── schemas/                                       [M1 generated Room schemas]
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml                    [M1]
│       │   ├── baseline-prof.txt                      [M1]
│       │   ├── res/
│       │   │   ├── font/                              [M3 bundled OFL .ttf]
│       │   │   ├── drawable/                          [M3 themeable vectors]
│       │   │   └── xml/file_paths.xml                 [M2 if needed for noBackupFilesDir]
│       │   └── java/com/cista/app/
│       │       ├── MainActivity.kt                    [M5 unified Scaffold + permissions/delete]
│       │       ├── core/
│       │       │   ├── CistaApp.kt                    [M1 lazy WM, M2 Coil ImageLoader]
│       │       │   └── AppContainer.kt                [M1, M2 wiring]
│       │       ├── data/
│       │       │   ├── local/
│       │       │   │   ├── SecureConfigStore.kt       [M1 split prefs, CistaThemePreset, AlbumViewMode, TelegramConfig/CistaConfig]
│       │       │   │   ├── Entities.kt                [M1 Room v3 entities; existing tables telegram_chunks, album_media_cross_ref]
│       │       │   │   ├── Daos.kt                    [M1 chunked DAOs + BatchSessionDao]
│       │       │   │   └── CistaDatabase.kt           [M1 MIGRATION_2_3 + exportSchema]
│       │       │   ├── media/
│       │       │   │   ├── ThumbnailGenerator.kt      [M2 EXIF + dual-tier WebP + video scaled]
│       │       │   │   ├── PreviewStorageManager.kt   [M2 noBackupFilesDir + LRU caps]
│       │       │   │   ├── CloudMediaThumbFetcher.kt  [M2 Coil Semaphore(4) + disk verify]
│       │       │   │   ├── LocalVideoThumbFetcher.kt  [M2 API 29+ loadThumbnail]
│       │       │   │   ├── FileChunker.kt             [M2 streaming 19MB chunker]
│       │       │   │   ├── MediaStoreScanner.kt       [M2 API 26-35 delete + restore fixes]
│       │       │   │   └── OnDemandVisualAnalyzer.kt  [M1 lazy ML Kit init if needed, M4 batched DB writes]
│       │       │   └── telegram/
│       │       │       ├── TelegramBotApiClient.kt    [M2 attach://thumb + atomic .tmp + progress]
│       │       │       └── IndexSyncManager.kt        [M2 rate-limited push + localHdPreviewPath]
│       │       ├── domain/
│       │       │   ├── MediaTransferEngine.kt         [M2 retry-after, chunk thumb, progress, trash fix]
│       │       │   ├── VisualSearchEngine.kt          [M4 optimized search]
│       │       │   ├── AlbumStripBuilder.kt           [M4 pure Kotlin DSi strip slot builder]
│       │       │   └── batch/
│       │       │       ├── BatchPlanner.kt            [M2 exclude QUEUED + planAllBatches]
│       │       │       ├── BatchManager.kt            [M2 BatchSession + single serialized queue]
│       │       │       ├── BatchTransferWorker.kt     [M2 CancellationException, session handoff, index checkpoint]
│       │       │       └── AutoBackupWorker.kt        [M2 serialized queue integration]
│       │       ├── util/
│       │       │   └── Formatters.kt                  [M4 fast cached formatters]
│       │       └── ui/
│       │           ├── theme/
│       │           │   ├── CistaTokens.kt             [M3 3-layer primitives/spacing/radii/motion]
│       │           │   ├── Color.kt                   [M3 7 WCAG palettes + LocalCistaExtendedColors]
│       │           │   ├── Type.kt                    [M3 bundled OFL typography + tnum]
│       │           │   ├── Shape.kt                   [M3 unified shapes]
│       │           │   ├── Theme.kt                   [M3 CistaTheme + bar contrast sync]
│       │           │   └── WcagContrast.kt            [M3 pure contrast utility for verification]
│       │           ├── components/
│       │           │   ├── CistaIcons.kt              [M3 4-leaf clover + dragonfly composable]
│       │           │   ├── MediaThumbCard.kt          [M3 decluttered @Immutable Coil card]
│       │           │   └── TactileAlbumComponents.kt  [M3 PrintedPhotoFrame, ArchivalStageBackground, FilmTimestampRibbon, ThemePreviewCard]
│       │           ├── CistaViewModel.kt              [M4 off-main-thread flows + session/album/free-space APIs]
│       │           ├── albums/
│       │           │   ├── AlbumsScreen.kt            [M4 visual printed-cover shelf]
│       │           │   ├── AlbumDetailScreen.kt       [M4 Modo Mesa + Cuadrícula + Slideshow + 2-pane]
│       │           │   └── AlbumBackupConfirmSheet.kt [M4 full-album vs 1-batch confirmation sheet]
│       │           ├── gallery/GalleryScreen.kt       [M5 precomputed sections, moving fast-scroll, selection bar]
│       │           ├── viewer/MediaViewerScreen.kt    [M5 immersive viewer, SnackbarHost, real progress, ClipData, single free-space]
│       │           ├── batches/BatchesScreen.kt       [M5 aggregate session monitor, retry failed, editorial layout]
│       │           ├── settings/SettingsScreen.kt     [M5 theme preview cards, Compose TimePicker, HD preview LRU, album view pref]
│       │           └── onboarding/OnboardingScreen.kt [M5 editorial polish, theme-tinted dragonfly]
│       ├── test/java/com/cista/app/                   [Unit tests owned by respective M1–M5]
│       └── e2eTest/java/com/cista/app/e2e/            [E2E Testing Track + M6 Tier 5]
```
**Strict Rule**: `.agents/teamwork/` holds agent metadata only and MUST NEVER contain source code, tests, or data, and MUST NEVER be committed to git.

## Feature Inventory
Every Survey finding and user-approved requirement is assigned to a milestone (0 unassigned):

| # | Feature | Description | Milestone | Source |
|---|---------|-------------|-----------|--------|
| F1 | Git & Workspace Hygiene | Ignore `.agents/`, `.kotlin/`, temporary signing artifacts in `.gitignore`; never commit `.agents/teamwork/` or keystores | M1 | survey_1, ORIGINAL_REQUEST |
| F2 | Build/R8 Optimization & Signing Config | Bump `v1.2.0` (`versionCode = 3`), enable `isMinifyEnabled = true` + `isShrinkResources = true`, complete `proguard-rules.pro`, remove unused `navigation-compose`, add `baseline-prof.txt`, `-PincludeE2eTests=true` sourceSet hook, clean signed release APK build support | M1 | survey_1, Follow-up #6 |
| F3 | Lazy Startup Initialization | Defer `MlKitInitProvider` & `WorkManagerInitializer` via manifest removal + `CistaApp : Configuration.Provider` | M1 | survey_1 |
| F4 | Split `SecureConfigStore` | Separate fast plain UI preferences (`themePreset = STUDIO_NEUTRAL`, `albumDefaultViewMode = MESA`, `hdCloudPreviewsEnabled = true`, `hdPreviewBudgetMb = 300`, etc.) from lazy off-Main-Thread `EncryptedSharedPreferences` (`botToken`, `chatId`) | M1 | survey_1, Follow-up #1,#2,#4 |
| F5 | Room DB v3 & Chunked Bulk DAOs | `MIGRATION_2_3`, `exportSchema = true`, `BatchSessionEntity`, `sessionId`/`batchIndex`/`totalBatchesInSession`/`chargingOnly` on `BatchJobEntity`, `localHdPreviewPath` on `MediaItemEntity`, composite indices `(isTrashed, dateTaken)` & `(isTrashed, bucketName, dateTaken)`, chunked(500) `@Transaction` bulk updates, `VirtualAlbumSummary` with `coverMediaId` | M1 | survey_1, survey_2, Follow-up #5 |
| F6 | Full-Album Multi-Batch Upload Engine | Exclude `SyncState.QUEUED` in `BatchPlanner`, `planAllBatches()` partitioning full device/virtual albums into ~100-file / 1 GiB sub-batches, persistent `BatchSessionEntity`, single serialized `"cista_transfer_queue"` WorkManager queue, Pause/Resume/Cancel/Retry-Failed, `CancellationException` rethrow, per-sub-batch `cista-index.json.gz` checkpoint, Wi-Fi/charging/battery constraints | M2 | survey_2, Follow-up #5 |
| F7 | Streaming 19 MB Chunker & Transfer Reliability | Stream one 19 MiB temp part at a time in `FileChunker`, persist `telegramThumbFileId` right after part 1, Bot API `attach://thumb`, 429 `retry_after` respect (up to 600s / `Result.retry()`), throttled byte-level `onProgress` on uploads/downloads, atomic `.tmp` rename downloads | M2 | survey_2 |
| F8 | Persistent Dual-Tier Cloud-Only Previews & Coil Fetchers | Move thumbs to `noBackupFilesDir/cista_thumbs` (+ migrate legacy `cacheDir`), generate crisp ~900px WebP local previews in `noBackupFilesDir/cista_previews_hd` with configurable LRU budget (~300 MB default) + 500 MB LRU on `cista_cloud_previews`, fix EXIF rotation & API 27+ scaled video frames, custom `CloudMediaThumbFetcher` (`Semaphore(4)` + `.exists()` check + dedup) & API 29+ `LocalVideoThumbFetcher`, tuned Coil `ImageLoader` | M2 | survey_1, survey_2, Follow-up #4 |
| F9 | Free Up Space & Restore Compatibility | Chunked API 30+ `createDeleteRequest` (~250 URIs), API 29 `RecoverableSecurityException` handling, API 26–28 `WRITE_EXTERNAL_STORAGE` support, fix `TrashDeletionScope.DEVICE_ONLY` MediaStore deletion, preserve `DATE_TAKEN` & `bucketName` + delete duplicate temp preview on gallery restore, support per-album & single-item Free Up Space | M2 | survey_2, Follow-up #4 |
| F10 | 3-Layer Token System & 7 WCAG-Verified Themes | `CistaTokens`, `Color.kt`, `Shape.kt`, `Theme.kt`, `LocalCistaExtendedColors`, full M3 `surfaceContainer*` ladders, 7 WCAG 2.1 AA verified themes (`Estudio Neutro` default, `Nostalgia DSi`, `Arcilla Editorial`, `Bosque Libélula`, `Noche OLED`, `Océano Pizarra`, `Material You`), status/nav bar contrast sync, `WcagContrast` verification helper | M3 | survey_1, survey_3, Follow-up #1 |
| F11 | Curated Offline Bundled Typography | Bundle OFL fonts (`Plus Jakarta Sans` + `JetBrains Mono`) in `res/font/`, complete 15-role Material 3 `Type.kt` + mandatory `tnum` tabular numerals for timestamps, counts, bytes, durations | M3 | survey_1, survey_3, Follow-up #6 |
| F12 | Unified Iconography & Shared Tactile Components | Bespoke 4-leaf clover vector (`CistaIcons`), theme-tinted dragonfly mark, unified `Icons.Rounded.*` discipline, decluttered `@Immutable` `MediaThumbCard` (hide noisy `LOCAL_ONLY` badge, remembered sized Coil requests, ≥12sp duration), `PrintedPhotoFrame`, `ArchivalStageBackground` (2–3% micro-texture auto-disabled on OLED/reduced motion), `FilmTimestampRibbon`, `ThemePreviewCard` | M3 | survey_1, survey_3, Follow-up #3 |
| F13 | High-Fluidity `CistaViewModel` Refactor | All derived flows (`filteredMedia`, debounced search, date grouping, album strip slots, stats, cache size, batch preview) on `Dispatchers.Default` + `distinctUntilChanged()`, `@Immutable` UI states, VM-scoped `pendingFreeSpaceRequest`, VM-guarded initial MediaStore scan, batched `OnDemandVisualAnalyzer` writes, full-album session & per-album/single-item Free Up Space actions | M4 | survey_1, survey_2 |
| F14 | Visual Printed-Cover Album Shelf (`AlbumsScreen`) | Top WCAG-tinted quick-filter sticker & smart capsule strip, 2-column (3–4 col wide) visual album cover grid (virtual + device folders) using real cover photography, stacked-print silhouette, tabular counts, discrete backup ring/bar, 1-tap Respaldar (opens confirmation sheet), per-album Free Up Space, delete confirmation for virtual albums | M4 | survey_1, survey_3, Follow-up #2,#5 |
| F15 | Dual-Mode DSi-Inspired Album Viewer (`AlbumDetailScreen`) | Defaults to **Modo Mesa** (persisted toggle `Mesa` ↔ `Cuadrícula`): Hero `PrintedPhotoFrame` over subtle archival texture + bottom-right tabular `FilmTimestampRibbon` + caret-anchored 4-button capsule (`⭐`/`🍀`/`❤️`/Telegram smart Upload-Download) + snapping horizontal filmstrip with inline dark Date Milestone tiles (`→ 26 AGO 2025`) + tactile scrubber with 48dp `◀`/`▶` arrows + Presentación slideshow + landscape/tablet 2-pane reflow + `AlbumBackupConfirmSheet` | M4 | survey_1, survey_3, Follow-up #2,#3,#5 |
| F16 | Unified Single-Scaffold Shell (`MainActivity`) | Eliminate nested `Scaffold`s, refined outlined→filled bottom nav bar, keep gallery/album mounted beneath overlay `MediaViewerScreen`, 100% `collectAsStateWithLifecycle()` across all screens, API 26–35 Free Up Space permission/IntentSender wiring | M5 | survey_1, survey_2, survey_3 |
| F17 | Immersive `MediaViewerScreen` Overhaul | Own `SnackbarHost`, edge-to-edge tap-to-toggle scrims, spring swipe-down dismiss with background fade, per-`mediaId` transfer state with live byte progress & anti-double-tap guard, `ClipData` on `ACTION_SEND`, crisp HD WebP `CLOUD_ONLY` preview, single-item Free Up Space action, zero Main-Thread `File.exists()` | M5 | survey_1, survey_2, Follow-up #4 |
| F18 | `GalleryScreen` Fluency & Polish | Consume precomputed `@Immutable` sections, `contentType`, decoupled smooth pinch-zoom, real moving fast-scroll thumb + vertically tracking date bubble + conflated scroll job, clean headers, 360dp-friendly selection bar with multi-select Share/Download/Free-Space, vector filter chips (zero emojis/`AutoAwesome`) | M5 | survey_1, survey_2, survey_3 |
| F19 | Editorial `BatchesScreen`, `SettingsScreen` & `OnboardingScreen` | `BatchesScreen` aggregate `BatchSessionMonitorCard` + single/full-album mode + Retry Failed + async preview; `SettingsScreen` editorial grouped sections + 7 visual `ThemePreviewCard`s + Compose M3 `TimePicker` + HD preview LRU toggle/slider + default album view pref; `OnboardingScreen` theme-tinted dragonfly & zero raw emojis | M5 | survey_1, survey_2, survey_3 |
| F20 | E2E Test Suite (Tiers 1–4) | Independent opaque-box 4-tier E2E suite (`TEST_INFRA.md` → `TEST_READY.md`, `scripts/run_e2e_suite.sh`, `app/src/e2eTest/`) covering all user-facing features, boundaries, pairwise combos, and end-to-end scenarios; 100% pass sequentially Tier 1→2→3→4 | E2E Track & M6 | Project Pattern |
| F21 | Tier 5 Adversarial Coverage Hardening | White-box Challenger-initiated adversarial tests & fixes until Challengers confirm zero remaining gaps | M6 | Project Pattern |
| F22 | Signed Release APK v1.2.0 & Publication | Build & verify signed R8 `app-release.apk` (`com.cista.app`, `v1.2.0`, `versionCode = 3`, `apksigner verify`), update `.github/workflows/build-apk.yml`, update `README.md` with v1.2.0 highlights & clean-install Telegram-index restore note, push `main` (zero `.agents/`/`.kotlin/`/keystores committed), publish signed APK to `apk-downloads`, create GitHub Release `v1.2.0` | M6 | Follow-up #6, ORIGINAL_REQUEST |

## Milestones
| # | Name | Scope | Dependencies | Status | Sub-Orch Conv ID |
|---|------|-------|--------------|--------|------------------|
| M1 | Foundation: Build/R8, Split Prefs & Room v3 | F1, F2, F3, F4, F5 | none | IN_PROGRESS | cdc42c52df87e4a2e77f7756c7973317 |
| M2 | Engine: Full-Album Multi-Batch & Cloud-Only Previews | F6, F7, F8, F9 | M1 | PLANNED | — |
| M3 | Design System: Anti-AI-Slop Tokens, 7 WCAG Themes & Bundled Fonts | F10, F11, F12 | M1 | PLANNED | — |
| M4 | Fluid ViewModel & DSi-Inspired Album Gallery | F13, F14, F15 | M2, M3 | PLANNED | — |
| M5 | Full-App Polish: Immersive Viewer, Gallery, Batches, Settings, Onboarding | F16, F17, F18, F19 | M4 | PLANNED | — |
| E2E | E2E Testing Track (Opaque-Box Suite Design & Authoring) | F20 (suite + `TEST_INFRA.md` + `TEST_READY.md`) | Parallel (compiles against contracts after M1–M4) | IN_PROGRESS | ea60eeb7d1a03115df537cfcb17a86b1 |
| M6 | Final Milestone: Tiers 1–4 Pass, Tier 5 Adversarial Hardening & v1.2.0 Release | F20 (pass), F21, F22 | M5, E2E (`TEST_READY.md`) | PLANNED | — |

*(Note: M2 and M3 run in parallel once M1 passes because M2 exclusively owns `data/`+`domain/` and M3 exclusively owns `ui/theme/`+`ui/components/`+`res/` — zero shared files!)*

## Interface Contracts

### 1. Build & Test Commands (VM Mirror Constraint)
- **Gradle Init Script (MANDATORY — Maven Central returns 429)**:
  `/home/antigravity/.gemini/jetski/brain/v1/default/jetski_remote_agents_3p_devbox/2a451e72-5dbc-47c2-bfac-88fd5a0dfb45/scratch/mirror.init.gradle.kts`
- **Unit Tests**:
  `./gradlew --init-script /home/antigravity/.gemini/jetski/brain/v1/default/jetski_remote_agents_3p_devbox/2a451e72-5dbc-47c2-bfac-88fd5a0dfb45/scratch/mirror.init.gradle.kts testDebugUnitTest --offline`
- **E2E Suite Hook (added in M1 `app/build.gradle.kts`)**:
  ```kotlin
  if (project.hasProperty("includeE2eTests")) {
      sourceSets.getByName("test").java.srcDir("src/e2eTest/java")
  }
  ```
  Invoked via: `./gradlew --init-script .../mirror.init.gradle.kts testDebugUnitTest -PincludeE2eTests=true --tests "com.cista.app.e2e.*" --offline` (and wrapped by `scripts/run_e2e_suite.sh`).
- **Release Signing Contract (M1 & M6)**:
  `app/build.gradle.kts` reads signing properties from env vars (`CISTA_KEYSTORE_PATH`, `CISTA_KEYSTORE_PASSWORD`, `CISTA_KEY_ALIAS`, `CISTA_KEY_PASSWORD`) OR local untracked `keystore.properties` (gitignored), with a generated local keystore at `/home/antigravity/.cista-release-keystore.jks` (outside `/home/antigravity/cista` so it can NEVER be committed to git!).

### 2. Preferences & Theme Contract (`com.cista.app.data.local`)
```kotlin
enum class CistaThemePreset(val displayName: String, val accentHex: Long) {
    STUDIO_NEUTRAL("Estudio Neutro", 0xFFB84F10L),
    NOSTALGIA_DSI("Nostalgia DSi", 0xFFB84F10L),
    EDITORIAL_CLAY("Arcilla Editorial", 0xFFA84326L),
    DRAGONFLY_FOREST("Bosque Libélula", 0xFF1E6B4BL),
    OLED_NIGHT("Noche OLED", 0xFF000000L),
    OCEAN_SLATE("Océano Pizarra", 0xFF1E5A8AL),
    MATERIAL_YOU("Material You", 0xFF5A6578L);

    companion object {
        fun fromStoredName(raw: String?): CistaThemePreset = when (raw) {
            "TERRACOTTA" -> EDITORIAL_CLAY // graceful migration from v1.1.0
            else -> entries.firstOrNull { it.name == raw } ?: STUDIO_NEUTRAL
        }
    }
}

enum class AlbumViewMode(val label: String) {
    MESA("Mesa"),
    GRID("Cuadrícula")
}
```
`TelegramConfig` (`typealias CistaConfig = TelegramConfig`) additions (stored in fast plain `SharedPreferences`, NOT `EncryptedSharedPreferences`):
- `themePreset: CistaThemePreset = CistaThemePreset.STUDIO_NEUTRAL`
- `albumDefaultViewMode: AlbumViewMode = AlbumViewMode.MESA`
- `hdCloudPreviewsEnabled: Boolean = true`
- `hdPreviewBudgetMb: Int = 300` (range `100..500`)
- `mesaBackdropTextureEnabled: Boolean = true`
- `botToken` & `chatId` (and optional `messageThreadId`) remain strictly in lazy IO `EncryptedSharedPreferences`.

### 3. Room v3 Schema & DAO Contract (`com.cista.app.data.local`)
- `CistaDatabase(version = 3, exportSchema = true)` with `MIGRATION_1_2` and `MIGRATION_2_3`.
- `MediaItemEntity`: add `val localHdPreviewPath: String? = null`; composite indices `Index(value = ["isTrashed", "dateTaken"])`, `Index(value = ["isTrashed", "bucketName", "dateTaken"])`.
- `BatchSessionStatus`: `enum class BatchSessionStatus { RUNNING, PAUSED, COMPLETED, PARTIAL_FAILED, CANCELLED }`
- `BatchSessionEntity` (`@Entity(tableName = "batch_sessions")`):
  `id: String`, `title: String`, `direction: BatchDirection`, `status: BatchSessionStatus`, `totalBatches: Int`, `completedBatches: Int`, `totalItems: Int`, `completedItems: Int`, `failedItems: Int`, `totalBytes: Long`, `transferredBytes: Long`, `wifiOnly: Boolean`, `chargingOnly: Boolean`, `createdAt: Long`, `updatedAt: Long`.
- `BatchJobEntity`: add `sessionId: String? = null`, `batchIndex: Int = 1`, `totalBatchesInSession: Int = 1`, `chargingOnly: Boolean = false`.
- `VirtualAlbumSummary`: `albumId: String`, `name: String`, `createdAt: Long`, `itemCount: Int`, `backedUpCount: Int`, `totalBytes: Long`, `coverMediaId: String?`.
- Chunked bulk DAO methods (`chunked(500)` inside `@Transaction`): `updateSyncStateBatch(ids, state, error)`, `markLocalFreedBatch(ids)`, `setDsiMarkBatch(ids, mark)`.

### 4. Multi-Batch Planner & Manager Contract (`com.cista.app.domain.batch`)
- `BatchPlanner.plan(allMedia, criteria): PlannedBatch` — excludes `SyncState.QUEUED`, `SyncState.UPLOADING`, `SyncState.BACKED_UP` on `UPLOAD`.
- `BatchPlanner.planAllBatches(allMedia, criteria, subBatchMaxFiles = 100, subBatchMaxBytes = 1024L * 1024L * 1024L): List<PlannedBatch>` — deterministically partitions ALL eligible items (device folder, virtual album via `explicitIds`, or custom filter) into sequential sub-batches with zero duplicates and zero silent drops.
- `BatchManager.UNIQUE_TRANSFER_QUEUE = "cista_transfer_queue"` — single serialized WorkManager queue.
- `BatchManager.startFullAlbumSession(title, allMedia, criteria, chargingOnly = false, subBatchMaxFiles = 100, subBatchMaxBytes = 1024L * 1024L * 1024L): BatchSessionEntity?`
- `BatchManager.pauseSession(sessionId)`, `resumeSession(sessionId)`, `cancelSession(sessionId)`, `retryFailedInSession(sessionId)`.

### 5. Cloud-Only Preview Storage & EXIF Contract (`com.cista.app.data.media`)
- `PreviewStorageManager(context)`:
  - `thumbsDir` = `File(context.noBackupFilesDir, "cista_thumbs")` (320px JPEG for Telegram + grid fallback; migrates legacy `cacheDir/cista_thumbs` files on init)
  - `hdPreviewsDir` = `File(context.noBackupFilesDir, "cista_previews_hd")` (~900px WebP local crisp preview; enforced LRU cap `hdPreviewBudgetMb`, default 300 MB)
  - `cloudCacheDir` = `File(context.cacheDir, "cista_cloud_previews")` (full-res temporary viewer/share downloads; enforced LRU cap 500 MB)
  - `evictLruIfNeeded(dir: File, maxBytes: Long): Int` (pure file-system LRU by `lastModified`, testable on JVM!)
- `ThumbnailGenerator`:
  - `generateUploadPreviews(localUri, mediaId, isVideo, generateHdWebp): GeneratedPreviews(telegramThumbFile: File?, hdPreviewFile: File?)`
  - Applies EXIF orientation matrix (`ORIENTATION_ROTATE_90/180/270`, flips) on photos before scaling.
  - Uses `MediaMetadataRetriever.getScaledFrameAtTime` on API 27+ for videos.
- `FileChunker.splitStreaming(input, mediaId, partSizeBytes, onPartReady: suspend (partIndex, totalParts, partFile, partSha256) -> Unit)` — writes & cleans one chunk at a time.

### 6. Design System & Contrast Verification Contract (`com.cista.app.ui.theme`)
- `WcagContrast.contrastRatio(fgArgb: Long, bgArgb: Long): Double` (pure JVM function implementing W3C WCAG 2.1 relative luminance).
- Every static `CistaThemePreset` (Light & Dark) MUST satisfy:
  - `onPrimary` on `primary` ≥ 4.5:1
  - `onBackground` on `background` ≥ 4.5:1
  - `onSurface` on `surface` ≥ 4.5:1
  - `onSurfaceVariant` on `surfaceVariant` & `surfaceContainer` ≥ 4.5:1
  - `outline` on `surface` ≥ 3.0:1
  - Every `LocalCistaExtendedColors` DSi sticker icon on its tinted container ≥ 4.5:1
  - Every `LocalCistaExtendedColors` sync badge foreground on badge background ≥ 4.5:1
  - `dateMilestoneFg` on `dateMilestoneBg` ≥ 7.0:1
- `CistaTheme` exposes `LocalCistaExtendedColors` and `LocalReducedMotion`.

### 7. Nintendo DSi-Inspired Album Strip Contract (`com.cista.app.domain`)
```kotlin
sealed interface AlbumStripSlot {
    val slotKey: String
    data class DateMilestone(
        override val slotKey: String,
        val dayMonthLabel: String, // e.g. "26 AGO"
        val yearLabel: String,     // e.g. "2025"
        val firstMediaIndex: Int,
        val itemCountOnDay: Int
    ) : AlbumStripSlot
    data class MediaSlot(
        override val slotKey: String,
        val mediaId: String,
        val mediaIndex: Int
    ) : AlbumStripSlot
}

object AlbumStripBuilder {
    fun build(items: List<MediaItemEntity>, zoneId: ZoneId = ZoneId.systemDefault()): List<AlbumStripSlot>
    fun slotIndexForMediaIndex(slots: List<AlbumStripSlot>, mediaIndex: Int): Int
    fun nextMediaIndex(currentMediaIndex: Int, totalMedia: Int): Int
    fun prevMediaIndex(currentMediaIndex: Int, totalMedia: Int): Int
}
```
Pure Kotlin / JVM-testable! Powers `AlbumDetailScreen` Modo Mesa's horizontal filmstrip, inline charcoal Date Milestone cards, and `◀` / `▶` step navigation.
