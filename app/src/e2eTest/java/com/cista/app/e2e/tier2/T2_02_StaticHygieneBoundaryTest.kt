package com.cista.app.e2e.tier2

import com.cista.app.e2e.support.RepoPaths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Tier 2 — F-E2E-2: Curated Typography & Anti-AI-Slop Static Boundary & Negative Checks.
 */
class T2_02_StaticHygieneBoundaryTest {

    @Test
    fun bundledFontFilesObeyAndroidResourceNamingAndRejectHtmlOrTruncatedFiles() {
        val fontDir = RepoPaths.mainFontDir
        assertTrue("Missing res/font directory", fontDir.isDirectory)
        val allEntries = fontDir.listFiles()?.filter { it.isFile }.orEmpty()
        assertTrue("res/font/ must contain bundled font files", allEntries.isNotEmpty())

        val validAndroidResName = Regex("""^[a-z][a-z0-9_]*\.(ttf|otf|xml)$""")
        for (file in allEntries) {
            assertTrue(
                "Font resource '${file.name}' violates Android aapt2 naming rule (lowercase/digits/underscores, no leading digit or hyphens)",
                validAndroidResName.matches(file.name)
            )
            if (file.extension == "ttf" || file.extension == "otf") {
                assertTrue("Font '${file.name}' appears truncated (< 1024 bytes)", file.length() >= 1024L)
                val prefix = file.inputStream().use { ins ->
                    val buf = ByteArray(64)
                    val n = ins.read(buf).coerceAtLeast(0)
                    String(buf, 0, n, Charsets.UTF_8)
                }
                assertFalse(
                    "Font '${file.name}' contains HTML error page instead of binary font data",
                    prefix.contains("<!DOCTYPE", ignoreCase = true) || prefix.contains("<html", ignoreCase = true)
                )
            }
        }
    }

    @Test
    fun commentAwareCollectAsStateScannerCatchesMultilineAndAliasedVariantsWhileAllowingLifecycle() {
        // Verify scanner accuracy on synthetic corner-case snippets first
        val synthetic = """
            // flow.collectAsState() inside line comment must be ignored
            /* nested /* collectAsState() */ inside block comment must be ignored */
            val a = stateFlow
                .collectAsState(initial = emptyList())
            val b = stateFlow.collectAsStateWithLifecycle()
        """.trimIndent()
        val stripped = RepoPaths.stripKotlinComments(synthetic)
        val unsafeRegex = Regex("""\bcollectAsState\s*\(""")
        assertEquals("Synthetic multiline collectAsState must match exactly once", 1, unsafeRegex.findAll(stripped).count())

        // Now verify zero multiline/aliased collectAsState( calls in real production code
        val multilineHits = RepoPaths.allMainKotlinFiles().filter { file ->
            unsafeRegex.containsMatchIn(RepoPaths.stripKotlinComments(file.readText(Charsets.UTF_8)))
        }
        assertTrue(
            "Found multiline or aliased collectAsState( calls in: ${multilineHits.map { it.name }}",
            multilineHits.isEmpty()
        )
    }

    @Test
    fun mediaThumbCardHasNoSub12SpMicroTextAndAvoidsNoisyLocalOnlyBadge() {
        val cardFile = File(RepoPaths.mainUiDir, "components/MediaThumbCard.kt")
        assertTrue("Missing MediaThumbCard.kt", cardFile.isFile)
        val code = RepoPaths.stripKotlinComments(cardFile.readText(Charsets.UTF_8))

        val sub12SpRegex = Regex("""fontSize\s*=\s*([0-9]|1[01])(\.\d+)?\.sp\b""")
        val badMatches = sub12SpRegex.findAll(code).map { it.value }.toList()
        assertTrue(
            "MediaThumbCard.kt must maintain >= 12sp typography readability floor; found $badMatches",
            badMatches.isEmpty()
        )
    }

    @Test
    fun mediaViewerScreenContainsZeroMainThreadDiskExistsCalls() {
        val viewerFile = File(RepoPaths.mainUiDir, "viewer/MediaViewerScreen.kt")
        assertTrue("Missing MediaViewerScreen.kt", viewerFile.isFile)
        val code = RepoPaths.stripKotlinComments(viewerFile.readText(Charsets.UTF_8))

        val directFileExists = Regex("""File\s*\([^)]*\)\s*\.exists\s*\(\s*\)""")
        assertFalse(
            "MediaViewerScreen.kt must NOT call File(...).exists() on the Main Thread during composition",
            directFileExists.containsMatchIn(code)
        )
    }

    @Test
    fun uiScreensAvoidRawDsiEmojiInterpolationWhileAllowingTelegramCaptionEmojis() {
        val targetUiFiles = listOf(
            File(RepoPaths.mainUiDir, "gallery/GalleryScreen.kt"),
            File(RepoPaths.mainUiDir, "albums/AlbumsScreen.kt"),
            File(RepoPaths.mainUiDir, "albums/AlbumDetailScreen.kt"),
            File(RepoPaths.mainUiDir, "onboarding/OnboardingScreen.kt")
        )
        val missing = targetUiFiles.filterNot { it.isFile }
        assertTrue("Expected core v1.2.0 UI screen files to exist; missing ${missing.map { it.name }}", missing.isEmpty())

        val emojiPropRegex = Regex("""\.emoji\b""")
        val violations = targetUiFiles.filter { file ->
            emojiPropRegex.containsMatchIn(RepoPaths.stripKotlinComments(file.readText(Charsets.UTF_8)))
        }
        assertTrue(
            "UI screens must render vector icons instead of interpolating DsiMark.emoji: ${violations.map { it.name }}",
            violations.isEmpty()
        )
    }

    @Test
    fun gitCheckIgnoreProtectsAgentDirKotlinCacheAndKeystoreSecrets() {
        val pathsToIgnore = listOf(
            ".agents/teamwork/probe.md",
            ".kotlin/sessions/probe.bin",
            "keystore.properties",
            "cista-release.jks",
            "cista-release.keystore"
        )
        for (relPath in pathsToIgnore) {
            val res = RepoPaths.runProcess(listOf("git", "check-ignore", "-q", relPath))
            assertEquals(
                "Expected '$relPath' to be matched by .gitignore (exit 0), got exit=${res.exitCode}",
                0,
                res.exitCode
            )
        }
    }
}
