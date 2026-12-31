# Cista. v1.2.0 — Independent E2E Testing Infrastructure (`TEST_INFRA.md`)

> **Track**: Dual-Track Independent, Opaque-Box, Requirement-Driven E2E Testing Suite  
> **Target Release**: Cista. `v1.2.0` (`com.cista.app`, `versionCode = 3`, `minSdk = 26`, `targetSdk = 35`)  
> **Sources of Truth**: `.agents/teamwork/ORIGINAL_REQUEST.md` (Initial + Follow-up #1–#6) & `PROJECT.md` (§ Feature Inventory, § Interface Contracts #1–#7)

---

## 1. Design Philosophy & Isolation Rules

1. **Opaque-Box & Requirement-Driven**: Every test validates user-visible behavior and public contracts from `ORIGINAL_REQUEST.md` and `PROJECT.md § Interface Contracts` — never internal/private helper implementations.
2. **Exclusive E2E Ownership**:
   - Owned by E2E Track: `TEST_INFRA.md`, `TEST_READY.md`, `scripts/run_e2e_suite.sh`, `app/src/e2eTest/java/com/cista/app/e2e/**`.
   - Never touched by E2E Track: `app/src/main/**`, `app/src/test/**`, `app/build.gradle.kts`.
3. **Zero New Maven Dependencies (VM HTTP 429 Offline Constraint)**:
   - Uses **strictly** already-cached dependencies from `app/build.gradle.kts`:
     - `junit:junit:4.13.2` (`@Test`, `@Rule TemporaryFolder`, `org.junit.Assert.*`)
     - `org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0` (`runTest`)
     - `com.squareup.okhttp3:mockwebserver:4.12.0` (`MockWebServer`)
     - `org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3` (`Json`, `JsonObject`)
     - Main classpath JVM-safe libraries: Compose `Color`/`ColorScheme` (verified pure Kotlin bit-math), Room `Migration`/`SupportSQLiteDatabase` (JDK `Proxy`), `WorkManager` `Configuration.Provider`, JDK 21 (`java.io`, `java.nio`, `java.time`, `java.security`, `java.util.zip`, `javax.xml.parsers`, `java.lang.reflect.Proxy`)
     - VM native/CLI tools: `$ANDROID_HOME/build-tools/<latest>/{aapt2,apksigner,zipalign}`, `unzip`, `git`, `python3` (stdlib SQLite `3.45.1`), `sha256sum`.
   - **Prohibited** (not cached offline): Robolectric, Mockito, MockK, `room-testing`, `work-testing`, `kotlin-reflect`, JUnit 5, `navigation-compose` (removed in M1).

---

## 2. Gradle Wiring & Mirror Command Contract

### 2.1 Gradle SourceSet Hook (Owned by M1 in `app/build.gradle.kts`)
```kotlin
if (project.hasProperty("includeE2eTests")) {
    sourceSets.getByName("test").java.srcDir("src/e2eTest/java")
}
```
- **Nuance**: Because `project.hasProperty("includeE2eTests")` evaluates `true` for any value (even `false`), omit `-PincludeE2eTests` entirely when running regular unit tests, and pass `-PincludeE2eTests=true` when running E2E tests.
- **Unit-Test Runtime**: `testOptions.unitTests.isReturnDefaultValues = true` is enabled in `app/build.gradle.kts`.
- **Working Directory**: Gradle runs `:app:testDebugUnitTest` with `user.dir = <repo>/app`. All static/repo-inspection tests resolve the repo root via `support/RepoPaths.kt` (checks `-Dcista.repoRoot`, `CISTA_REPO_ROOT`, then walks upward for `settings.gradle.kts` + `app/build.gradle.kts`).
- **Stale-Cache Guard**: `scripts/run_e2e_suite.sh` always passes `--rerun` on `:app:testDebugUnitTest` (Gradle 8.8) so filesystem/manifest/git checks never return stale `UP-TO-DATE` results.

### 2.2 Canonical Offline Mirror Init Script
- Path: `/home/antigravity/.gemini/jetski/brain/v1/default/jetski_remote_agents_3p_devbox/2a451e72-5dbc-47c2-bfac-88fd5a0dfb45/scratch/mirror.init.gradle.kts`
- Direct Gradle invocation example (Tier 1):
  ```bash
  ./gradlew \
    --init-script /home/antigravity/.gemini/jetski/brain/v1/default/jetski_remote_agents_3p_devbox/2a451e72-5dbc-47c2-bfac-88fd5a0dfb45/scratch/mirror.init.gradle.kts \
    :app:testDebugUnitTest --rerun \
    -PincludeE2eTests=true \
    -Dcista.repoRoot=/home/antigravity/cista \
    --tests "com.cista.app.e2e.tier1.*" \
    --offline
  ```

---

## 3. Runner Script Specification (`scripts/run_e2e_suite.sh`)

Executable Bash script (`#!/usr/bin/env bash`, `set -euo pipefail`) supporting fail-fast sequential execution and Release APK binary verification.

### 3.1 CLI Interface
| Flag | Values / Default | Behavior |
|---|---|---|
| `--tier <val>` | `1 \| 2 \| 3 \| 4 \| apk \| all` (default: `all`) | `1..4` runs `com.cista.app.e2e.tierN.*`; `apk` runs only the binary Release APK gate; `all` executes **sequentially** Tier 1 → Tier 2 → Tier 3 → Tier 4 → Binary APK gate (fail-fast). |
| `--skip-apk` | flag (default: off) | Skips binary `app-release.apk` verification (passes `-Dcista.e2e.skipApkBinary=true` to Tier 4 and skips the shell APK gate). Only for pre-M6 intermediate checks before `assembleRelease`. |
| `--apk <path>` | default: `app/build/outputs/apk/release/app-release.apk` | Explicit path to the signed release APK under test. |
| `--init-script <path>` | default: VM mirror init script if present | Overrides Gradle init script (omitted cleanly if absent on external CI). |
| `--online` | flag (default: `--offline`) | Omits `--offline` when explicitly requested. |
| `-h \| --help` | flag | Prints usage and exits `0`. |

### 3.2 Deterministic Android Build-Tools Discovery
`aapt2`, `apksigner`, and `zipalign` live under `$ANDROID_HOME/build-tools/<ver>/` (e.g., `/opt/android-sdk/build-tools/35.0.0/`) and are NOT on default `PATH`. The runner discovers SDK root from `$ANDROID_HOME` → `$ANDROID_SDK_ROOT` → `local.properties` (`sdk.dir`) → `/opt/android-sdk`, then picks the highest semver directory under `build-tools/` containing executable `aapt2` and `apksigner`.

### 3.3 JUnit XML Integrity Enforcement
Before each tier run, the runner clears stale `TEST-com.cista.app.e2e.tier${tier}.*.xml` files, executes Gradle, and parses generated JUnit XML reports to enforce:
- `tests > 0` (catches misconfigured filters / missing `-PincludeE2eTests=true`)
- `failures == 0`, `errors == 0`, `skipped == 0` (zero silent skips allowed!).

### 3.4 Release APK Binary Verification Gate (6 Mandatory Checks)
1. **Existence & Size**: Release APK exists and size `> 1 MiB`.
2. **Cryptographic Signature (`apksigner verify --verbose --print-certs`)**: exits `0`, prints `Verifies`, APK Signature Scheme v2 verified (`true`), Signer DN MUST NOT contain `CN=Android Debug`.
3. **Badging (`aapt2 dump badging`)**: `package: name='com.cista.app'`, `versionCode='3'`, `versionName='1.2.0'`, `minSdkVersion:'26'`, `targetSdkVersion:'35'`, `application-label:'Cista.'`, `launchable-activity: name='com.cista.app.MainActivity'`, and **ABSENCE** of `application-debuggable`.
4. **Merged Manifest (`aapt2 dump xmltree "$APK" --file AndroidManifest.xml`)**:
   - **ABSENT**: `android:debuggable` `=true`
   - **ABSENT**: `com.google.mlkit.common.internal.MlKitInitProvider` (while allowing `MlKitComponentDiscoveryService`)
   - **ABSENT**: `androidx.work.WorkManagerInitializer`
   - **PRESENT**: `com.cista.app.fileprovider`
   - **PRESENT**: `allowBackup` disabled (`false` / `0x0`).
5. **Alignment & Packaging Hygiene (`zipalign -c 4` + `unzip -l`)**:
   - 4-byte aligned (`zipalign -c 4`)
   - Contains `classes.dex`, `AndroidManifest.xml`, and `>= 2` `.ttf` bundled font entries under `res/`
   - Contains **ZERO** `.jks`, `.keystore`, `keystore.properties`, or `.agents/` entries.
6. **Audit Summary**: prints APK byte size, DEX count, and `sha256sum`.

### 3.5 Exit Codes
- `0`: All selected tiers & enabled gates passed (`failures=0, errors=0, skipped=0`).
- `1`: One or more E2E test tiers failed (or 0 tests / skipped tests detected).
- `2`: Invalid CLI usage / arguments.
- `3`: Missing prerequisite (`gradlew`, `aapt2`/`apksigner`, or missing release APK when `--skip-apk` is not passed).
- `4`: Release APK binary verification gate failed.

---

## 4. Test Suite Layout & 4-Tier Architecture (N = 10 Features, Target ≥ 145 Tests)

```
app/src/e2eTest/java/com/cista/app/e2e/
├── support/
│   ├── RepoPaths.kt                     # Upward repo-root locator + git/aapt2/apksigner helpers
│   ├── E2eFixtures.kt                   # Named-arg MediaItemEntity / album / vacation dataset builders
│   ├── ThemeReflector.kt                # Zero-coupling ColorScheme & LocalCistaExtendedColors WCAG inspector
│   ├── JvmStorageContext.kt             # ContextWrapper(null) mapping noBackupFilesDir/cacheDir/filesDir to temp dirs
│   └── RoomMigrationHarness.kt          # JDK Proxy SupportSQLiteDatabase + real SQLite 3.45.1 replay + Proxy MediaDao chunker
├── tier1/  (10 classes — Feature Coverage, target 60 tests, min 50, >= 5 per feature)
│   ├── T1_01_ThemePresetsAndWcagTest.kt
│   ├── T1_02_TypographyAndAntiAiSlopTest.kt
│   ├── T1_03_DsiAlbumStripNavigationTest.kt
│   ├── T1_04_MultiBatchAlbumPlanningTest.kt
│   ├── T1_05_StreamingFileChunkingTest.kt
│   ├── T1_06_CloudOnlyPreviewsAndLruTest.kt
│   ├── T1_07_TelegramIndexAndCaptionsTest.kt
│   ├── T1_08_VisualSearchDsiAndScheduleTest.kt
│   ├── T1_09_RoomV3MigrationAndBulkTest.kt
│   └── T1_10_ReleaseApkAndStartupHygieneTest.kt
├── tier2/  (10 classes — Boundaries, Corner Cases & Negative Robustness, target 60 tests, min 50, >= 5 per feature)
│   ├── T2_01_ThemeAndWcagBoundaryTest.kt
│   ├── T2_02_StaticHygieneBoundaryTest.kt
│   ├── T2_03_DsiAlbumStripBoundaryTest.kt
│   ├── T2_04_MultiBatchBoundaryTest.kt
│   ├── T2_05_StreamingChunkerBoundaryTest.kt
│   ├── T2_06_PreviewStorageLruBoundaryTest.kt
│   ├── T2_07_IndexCodecAndCaptionBoundaryTest.kt
│   ├── T2_08_SearchDsiAndScheduleBoundaryTest.kt
│   ├── T2_09_RoomV3SchemaBoundaryTest.kt
│   └── T2_10_ReleasePackagingBoundaryTest.kt
├── tier3/  (3 classes — Cross-Feature Pairwise Combinations, target 18 tests, min 15)
│   ├── T3_01_ThemeTypographyDsiPairsTest.kt
│   ├── T3_02_BatchChunkerPreviewPairsTest.kt
│   └── T3_03_CloudRestoreIndexMigrationPairsTest.kt
└── tier4/  (7 classes — Real-World End-to-End Application Scenarios, target 7 tests, min 6)
    ├── T4_01_VacationAlbumFullLifecycleE2eTest.kt
    ├── T4_02_CleanInstallIndexRestoreE2eTest.kt
    ├── T4_03_InterruptedSessionResumeAndRetryE2eTest.kt
    ├── T4_04_StorageReclaimAndLruBudgetPressureE2eTest.kt
    ├── T4_05_MultiTimezoneDsiCuratorWorkflowE2eTest.kt
    ├── T4_06_OvernightAutoBackupAndPrivacyE2eTest.kt
    └── T4_07_ProductionReleaseReadinessAuditE2eTest.kt
```

---

## 5. End-User Feature Traceability Matrix (F-E2E-1 .. F-E2E-10)

| Feature ID | Requirement Area | PROJECT.md Features | Tier 1 | Tier 2 | Tier 3 | Tier 4 |
|---|---|---|---|---|---|---|
| **F-E2E-1** | Theme Presets & WCAG 2.1 AA Contrast (7 themes, `STUDIO_NEUTRAL` default, `TERRACOTTA`→`EDITORIAL_CLAY`, `OLED_NIGHT` borders, `≥4.5`/`≥3.0`/`≥7.0`) | F4, F10 | `T1_01` (7) | `T2_01` (6) | `T3_01` | `T4_01`, `T4_05` |
| **F-E2E-2** | Curated Offline Typography & Anti-AI-Slop Static Contracts (`res/font/*.ttf`, `tnum`, zero `collectAsState()`, zero Terracotta dragonfly, zero `AutoAwesome`/`Eco`/UI emojis, git `.agents/` hygiene) | F1, F11, F12, F16, F17, F18, F19 | `T1_02` (6) | `T2_02` (6) | `T3_01` | `T4_07` |
| **F-E2E-3** | Nintendo DSi-Inspired Album Strip & Navigation (`AlbumStripBuilder`, Date Milestones, `slotIndexForMediaIndex`, `next`/`prevMediaIndex`, `AlbumViewMode.MESA`, 0/1/1000+ items) | F4, F14, F15 | `T1_03` (6) | `T2_03` (7) | `T3_01` | `T4_01`, `T4_02`, `T4_05` |
| **F-E2E-4** | Full-Album Multi-Batch Planning (`BatchPlanner.planAllBatches`, `QUEUED` exclusion, 100-file / 1 GiB sub-batches, device folders + `explicitIds` virtual albums, >2 GiB oversize) | F6 | `T1_04` (6) | `T2_04` (6) | `T3_01`, `T3_02`, `T3_03` | `T4_01`, `T4_02`, `T4_03`, `T4_05`, `T4_06` |
| **F-E2E-5** | Streaming 19 MB File Chunking & SHA-256 Reassembly (`FileChunker.splitStreaming`, `splitStream`, `reassemble`, corrupted chunk rejection, zero temp leftovers) | F7 | `T1_05` (6) | `T2_05` (6) | `T3_02` | `T4_01`, `T4_02` |
| **F-E2E-6** | Cloud-Only Previews & LRU Cache Budget (`PreviewStorageManager.evictLruIfNeeded`, `noBackupFilesDir`, 300 MB HD WebP cap, stale detection, legacy migration) | F4, F8, F9 | `T1_06` (6) | `T2_06` (6) | `T3_02`, `T3_03` | `T4_01`, `T4_04` |
| **F-E2E-7** | Telegram Index Codec & Metadata Preservation (`IndexCodec` gzip round-trip, `CLOUD_ONLY` + `telegramThumbFileId` + DSi marks + virtual albums + chunks, `TelegramCaptionFormatter` Spanish HTML no-GPS default) | F7, F8 | `T1_07` (6) | `T2_07` (6) | `T3_01`, `T3_02`, `T3_03` | `T4_01`, `T4_02`, `T4_03`, `T4_06` |
| **F-E2E-8** | Visual Search, DSi Markers & Auto-Backup Schedule (`VisualSearchEngine` incl. `CLOUD_ONLY`, exclusive DSi marks, `ColorClassifier`, `SpanishLabelTranslator`, `BackupScheduleWindow` overnight/daytime) | F6, F13, F18 | `T1_08` (6) | `T2_08` (6) | `T3_01`, `T3_02`, `T3_03` | `T4_02`, `T4_04`, `T4_05`, `T4_06` |
| **F-E2E-9** | Room v3 Migration & Chunked Bulk Data Contracts (`MIGRATION_2_3` real SQLite replay, exported `3.json` schema cross-check, `BatchSessionEntity`/`BatchSessionStatus`, composite indices, 500-item bulk chunking for >999 IDs) | F5 | `T1_09` (6) | `T2_09` (5) | `T3_02`, `T3_03` | `T4_03`, `T4_04`, `T4_06`, `T4_07` |
| **F-E2E-10** | R8 Release APK Packaging, Signing & Startup Hygiene (`com.cista.app`, `1.2.0`, `versionCode=3`, `debuggable=false`, valid v2 signature, lazy `MlKitInitProvider`/`WorkManagerInitializer` removal, `.gitignore`) | F1, F2, F3, F22 | `T1_10` (5) | `T2_10` (6) | `T3_01`, `T3_03` | `T4_01`, `T4_07` + Shell APK Gate |

---

## 6. Known JVM Traps & M6 Contract-Reconciliation Notes

1. **Room Annotations (`RetentionPolicy.CLASS`)**: Room `@Entity`, `@Database`, `@Index`, `@Dao`, `@Transaction` are NOT retained at runtime. F-E2E-9 MUST validate via `MIGRATION_2_3.migrate(proxyDb)` + real SQLite 3.45.1 replay + exported Room schema `app/schemas/com.cista.app.data.local.CistaDatabase/3.json` (never `getAnnotation(...)`).
2. **Dynamic `MediaDao` Proxy**: Never implement `class FakeMediaDao : MediaDao` (breaks if M1–M5 add queries). Use `java.lang.reflect.Proxy` forwarding default methods via JDK 21 `InvocationHandler.invokeDefault` / `MediaDao$DefaultImpls`.
3. **Filesystem `lastModified` Granularity**: Always space synthetic preview timestamps by `>= 10_000L` ms in LRU tests to avoid 1-second ext4 mtime ties.
4. **Timezone & Locale Determinism**: Always pass explicit `ZoneOffset.UTC` (or named `ZoneId.of("America/Caracas")`, `ZoneId.of("Asia/Tokyo")`) and explicit `nowMillis` to `AlbumStripBuilder`, `VisualSearchEngine`, and `TelegramCaptionFormatter`. Normalize optional trailing dots on JDK Spanish month abbreviations (e.g., `"AGO."` → `"AGO"`).
5. **Canonical Package & Parallel-Track Contract Checkpoints**:
   - `com.cista.app.data.local` — `SecureConfigStore`, `CistaThemePreset`, `AlbumViewMode`, `AppearanceMode`, `TelegramConfig` (`typealias CistaConfig = TelegramConfig`), `CistaDatabase`, `MediaItemEntity`, `BatchSessionEntity`, `BatchSessionStatus`, `BatchJobEntity`, `VirtualAlbumSummary`, `MediaDao` (confirmed canonical by Project Orchestrator; existing Room tables include `telegram_chunks` and `album_media_cross_ref`).
   - `com.cista.app.core` — `CistaApp`, `AppContainer`, `HumanErrorMapper`, `TelegramApiException`.
   - `com.cista.app.data.telegram` — `FileChunker`, `FileChunkSpec`, `IndexCodec`, `CloudIndexSnapshot`, `CloudIndexedMedia`, `CloudIndexedChunk`, `CloudIndexedAlbum`, `CloudIndexedAlbumLink`.
   - `com.cista.app.data.media` — `PreviewStorageManager`, `TelegramCaptionFormatter`, `RichMediaMetadata`, `OnDemandVisualAnalyzer`.
   - `com.cista.app.domain.search` — `VisualSearchEngine`, `AdvancedSearchFilters`, `ColorClassifier`, `SpanishLabelTranslator`, `DominantColorBucket`.
   - `com.cista.app.domain.batch` — `BatchPlanner`, `BatchSelectionCriteria`, `PlannedBatch`, `BatchManager`, `BackupScheduleWindow`.
   - `com.cista.app.domain` — `AlbumStripBuilder`, `AlbumStripSlot`.
   - `com.cista.app.ui.theme` — `WcagContrast`, `LocalCistaExtendedColors`, `LocalReducedMotion`.
   - **M2/M6 Signature Checkpoints**: `FileChunker.splitStreaming(...)` exact parameter list and `PreviewStorageManager.evictLruIfNeeded(dir, maxBytes): Int` (instance vs companion) once M2 lands.
