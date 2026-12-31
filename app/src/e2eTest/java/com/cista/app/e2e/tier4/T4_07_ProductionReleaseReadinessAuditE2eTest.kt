package com.cista.app.e2e.tier4

import androidx.work.Configuration
import com.cista.app.data.local.CistaDatabase
import com.cista.app.e2e.support.RepoPaths
import com.cista.app.e2e.support.RoomMigrationHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Tier 4 — End-to-End Application Journey #7:
 * Complete Cista v1.2.0 Production Release Readiness Audit unifying offline typography,
 * anti-AI-slop code hygiene, git secret protection, Room v3 migration/schema parity, lazy startup
 * configuration, R8 release packaging, and signed Release APK binary verification.
 */
class T4_07_ProductionReleaseReadinessAuditE2eTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun productionReleaseV120ReadinessQualityGateEndToEnd() {
        // 1. Offline curated typography + tnum
        val fontFiles = RepoPaths.mainFontDir.listFiles { f ->
            f.isFile && (f.extension == "ttf" || f.extension == "otf")
        }.orEmpty()
        assertTrue("Expected >= 4 bundled OFL fonts in res/font/", fontFiles.size >= 4)
        val typeKt = RepoPaths.stripKotlinComments(File(RepoPaths.mainUiDir, "theme/Type.kt").readText(Charsets.UTF_8))
        assertTrue(typeKt.contains("R.font.") && typeKt.contains("\"tnum\""))

        // 2. Anti-AI-slop & lifecycle hygiene across entire main source tree
        val allKotlin = RepoPaths.allMainKotlinFiles()
        val unsafeCollectRegex = Regex("""\bcollectAsState\s*\(""")
        val ecoRegex = Regex("""Icons\.\w+\.Eco\b""")
        for (file in allKotlin) {
            val code = RepoPaths.stripKotlinComments(file.readText(Charsets.UTF_8))
            assertFalse("${file.name} uses lifecycle-unsafe collectAsState(", unsafeCollectRegex.containsMatchIn(code))
            assertFalse("${file.name} uses prohibited AutoAwesome icon", code.contains("AutoAwesome"))
            if (file.canonicalPath.startsWith(RepoPaths.mainUiDir.canonicalPath)) {
                assertFalse("${file.name} uses Icons.*.Eco placeholder", ecoRegex.containsMatchIn(code))
            }
        }
        val viewerCode = RepoPaths.stripKotlinComments(
            File(RepoPaths.mainUiDir, "viewer/MediaViewerScreen.kt").readText(Charsets.UTF_8)
        )
        assertFalse(
            "MediaViewerScreen must not call File(...).exists() on Main Thread",
            Regex("""File\s*\([^)]*\)\s*\.exists\s*\(\s*\)""").containsMatchIn(viewerCode)
        )

        // 3. Git & secret hygiene
        val trackedAgents = RepoPaths.runProcess(listOf("git", "ls-files", ".agents", ".kotlin", "*.jks", "*.keystore", "keystore.properties"))
        assertEquals(0, trackedAgents.exitCode)
        assertTrue("Forbidden files tracked in git:\n${trackedAgents.output}", trackedAgents.output.isBlank())

        // 4. Room v3 migration & exported 3.json parity
        val migrationSql = RoomMigrationHarness.captureMigrationSql(CistaDatabase.MIGRATION_2_3)
        val sqliteReport = RoomMigrationHarness.replayV2ToV3OnSqlite(tempFolder.newFolder("release_audit_sqlite"), migrationSql)
        val schema3 = RoomMigrationHarness.parseSchema3()
        assertEquals(3, schema3.version)
        val schemaMismatches = RoomMigrationHarness.crossCheckMigratedSqliteAgainstSchema3(schema3, sqliteReport)
        assertTrue("Schema 3 mismatch:\n${schemaMismatches.joinToString("\n")}", schemaMismatches.isEmpty())

        // 5. Lazy startup & R8 release configuration
        val manifestText = RepoPaths.manifestFile.readText(Charsets.UTF_8)
        assertTrue(manifestText.contains("MlKitInitProvider") && manifestText.contains("tools:node=\"remove\""))
        assertTrue(manifestText.contains("WorkManagerInitializer"))
        assertTrue(Configuration.Provider::class.java.isAssignableFrom(Class.forName("com.cista.app.core.CistaApp")))

        val gradle = RepoPaths.stripKotlinComments(RepoPaths.appBuildGradle.readText(Charsets.UTF_8))
        assertTrue(gradle.contains("applicationId = \"com.cista.app\""))
        assertTrue(gradle.contains("versionName = \"1.2.0\""))
        assertTrue(Regex("""versionCode\s*=\s*3\b""").containsMatchIn(gradle))
        assertTrue(Regex("""isMinifyEnabled\s*=\s*true""").containsMatchIn(gradle))
        assertTrue(Regex("""isShrinkResources\s*=\s*true""").containsMatchIn(gradle))
        assertFalse(gradle.contains("navigation-compose"))
        assertTrue(RepoPaths.baselineProf.isFile && RepoPaths.baselineProf.length() > 0L)

        // 6. Live signed Release APK binary verification gate (fails if missing unless -Dcista.e2e.skipApkBinary=true)
        if (!RepoPaths.isApkBinaryCheckSkipped()) {
            val apkViolations = RepoPaths.verifyLiveReleaseApk()
            assertTrue(
                "Signed Release APK binary gate failed:\n${apkViolations.joinToString("\n")}",
                apkViolations.isEmpty()
            )
        }
    }
}
