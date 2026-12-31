package com.cista.app.e2e.tier1

import com.cista.app.e2e.support.RepoPaths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Tier 1 — F-E2E-2: Curated Offline Typography & Anti-AI-Slop Static Contracts.
 */
class T1_02_TypographyAndAntiAiSlopTest {

    @Test
    fun bundledOfflineOflFontsExistWithValidTrueTypeOrOpenTypeHeaders() {
        val fontDir = RepoPaths.mainFontDir
        assertTrue("Expected bundled fonts directory at ${fontDir.absolutePath}", fontDir.isDirectory)

        val fontFiles = fontDir.listFiles { f ->
            f.isFile && (f.extension == "ttf" || f.extension == "otf")
        }?.sortedBy { it.name }.orEmpty()

        assertTrue(
            "Expected >= 4 bundled font files (Plus Jakarta Sans weights + JetBrains Mono), found ${fontFiles.map { it.name }}",
            fontFiles.size >= 4
        )
        assertTrue(
            "Expected at least one monospace font (e.g. jetbrains_mono) in res/font/",
            fontFiles.any { it.name.contains("mono", ignoreCase = true) }
        )
        assertTrue(
            "Expected at least one curated sans-serif font (e.g. plus_jakarta_sans) in res/font/",
            fontFiles.any { !it.name.contains("mono", ignoreCase = true) }
        )

        for (font in fontFiles) {
            assertTrue("Font ${font.name} must be > 10 KB (actual=${font.length()})", font.length() > 10_000L)
            val header = font.inputStream().use { ins ->
                ByteArray(4).also { buf -> assertEquals(4, ins.read(buf)) }
            }
            assertTrue(
                "Font ${font.name} does not start with valid TTF/OTF magic header",
                isValidFontMagic(header)
            )
        }
    }

    @Test
    fun typeKtLoadsBundledFontsDeclaresAllFifteenM3RolesAndEnablesTabularNumerals() {
        val typeFile = File(RepoPaths.mainUiDir, "theme/Type.kt")
        assertTrue("Expected dedicated typography file at ${typeFile.absolutePath}", typeFile.isFile)
        val source = RepoPaths.stripKotlinComments(typeFile.readText(Charsets.UTF_8))

        assertTrue("Type.kt must load bundled fonts via R.font.*", source.contains("R.font."))
        assertTrue(
            "Type.kt must configure tabular numerals (fontFeatureSettings = \"tnum\")",
            Regex("fontFeatureSettings\\s*=\\s*\"tnum\"").containsMatchIn(source)
        )

        val requiredRoles = listOf(
            "displayLarge", "displayMedium", "displaySmall",
            "headlineLarge", "headlineMedium", "headlineSmall",
            "titleLarge", "titleMedium", "titleSmall",
            "bodyLarge", "bodyMedium", "bodySmall",
            "labelLarge", "labelMedium", "labelSmall"
        )
        val missingRoles = requiredRoles.filterNot { role ->
            Regex("""\b$role\s*=""").containsMatchIn(source)
        }
        assertTrue(
            "Type.kt must declare all 15 Material 3 Typography roles; missing: $missingRoles",
            missingRoles.isEmpty()
        )
    }

    @Test
    fun zeroLifecycleUnsafeCollectAsStateCallsExistAcrossMainSources() {
        val ktFiles = RepoPaths.allMainKotlinFiles()
        assertTrue("Expected Kotlin source files in app/src/main/java", ktFiles.isNotEmpty())

        val unsafeCallRegex = Regex("""\bcollectAsState\s*\(""")
        val unsafeImportRegex = Regex("""^\s*import\s+androidx\.compose\.runtime\.collectAsState\b""", RegexOption.MULTILINE)
        val lifecycleCallRegex = Regex("""\bcollectAsStateWithLifecycle\s*\(""")

        val violations = mutableListOf<String>()
        var lifecycleCount = 0

        for (file in ktFiles) {
            val code = RepoPaths.stripKotlinComments(file.readText(Charsets.UTF_8))
            if (unsafeCallRegex.containsMatchIn(code)) {
                violations.add("${file.relativeTo(RepoPaths.repoRoot)}: uses lifecycle-unsafe collectAsState(")
            }
            if (unsafeImportRegex.containsMatchIn(code)) {
                violations.add("${file.relativeTo(RepoPaths.repoRoot)}: imports androidx.compose.runtime.collectAsState")
            }
            lifecycleCount += lifecycleCallRegex.findAll(code).count()
        }

        assertTrue(
            "Found lifecycle-unsafe collectAsState() usages:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
        assertTrue(
            "Expected UI screens to collect flows via collectAsStateWithLifecycle(), found $lifecycleCount",
            lifecycleCount >= 5
        )
    }

    @Test
    fun dragonflyMarkHasNoHardcodedTerracottaAndBespokeCloverIconExists() {
        val dragonflyXml = File(RepoPaths.mainDrawableDir, "ic_cista_dragonfly.xml")
        if (dragonflyXml.isFile) {
            val xml = dragonflyXml.readText(Charsets.UTF_8)
            val forbiddenHexes = listOf("#C45B3B", "#E48464", "#C85A32")
            for (hex in forbiddenHexes) {
                assertFalse(
                    "ic_cista_dragonfly.xml must not hardcode legacy Terracotta color $hex",
                    xml.contains(hex, ignoreCase = true)
                )
            }
        }

        val iconsFile = File(RepoPaths.mainUiDir, "components/CistaIcons.kt")
        assertTrue("Expected bespoke icon library at ${iconsFile.absolutePath}", iconsFile.isFile)
        val iconsCode = RepoPaths.stripKotlinComments(iconsFile.readText(Charsets.UTF_8))
        assertTrue(
            "CistaIcons.kt should define a bespoke 4-leaf clover vector icon",
            iconsCode.contains("Clover", ignoreCase = true)
        )
        assertTrue(
            "CistaIcons.kt should provide a theme-tinted dragonfly mark",
            iconsCode.contains("Dragonfly", ignoreCase = true)
        )
        for (legacyHex in listOf("0xFFC45B3B", "0xFFE48464", "0xFFC85A32")) {
            assertFalse(
                "CistaIcons.kt must not hardcode legacy Terracotta hex $legacyHex",
                iconsCode.contains(legacyHex, ignoreCase = true)
            )
        }
    }

    @Test
    fun uiSourcesContainZeroAutoAwesomeZeroEcoPlaceholderAndZeroRawUiEmojis() {
        val allFiles = RepoPaths.allMainKotlinFiles()
        val autoAwesomeHits = allFiles.filter { file ->
            RepoPaths.stripKotlinComments(file.readText(Charsets.UTF_8)).contains("AutoAwesome")
        }
        assertTrue(
            "Found prohibited AI-slop AutoAwesome icon in: ${autoAwesomeHits.map { it.name }}",
            autoAwesomeHits.isEmpty()
        )

        val uiFiles = RepoPaths.allMainKotlinFiles(RepoPaths.mainUiDir) +
            listOf(File(RepoPaths.mainJavaDir, "com/cista/app/MainActivity.kt")).filter { it.isFile }
        assertTrue("Expected UI Kotlin files", uiFiles.isNotEmpty())

        val ecoRegex = Regex("""Icons\.\w+\.Eco\b""")
        val rawEmojis = listOf("✨", "❤️", "🍀", "⭐", "🔥", "🚀", "🎉", "📸")
        val uiViolations = mutableListOf<String>()

        for (file in uiFiles) {
            val raw = file.readText(Charsets.UTF_8)
            val code = RepoPaths.stripKotlinComments(raw)
            if (ecoRegex.containsMatchIn(code)) {
                uiViolations.add("${file.name}: uses Icons.*.Eco placeholder instead of bespoke 4-leaf clover")
            }
            for (literal in RepoPaths.extractKotlinStringLiterals(raw)) {
                val hit = rawEmojis.firstOrNull { literal.contains(it) }
                if (hit != null) {
                    uiViolations.add("${file.name}: raw UI emoji '$hit' inside string literal \"$literal\"")
                }
            }
        }
        assertTrue(
            "Anti-AI-slop UI hygiene violations:\n${uiViolations.joinToString("\n")}",
            uiViolations.isEmpty()
        )
    }

    @Test
    fun gitRepositoryTracksZeroAgentMetadataOrKotlinCacheFiles() {
        val trackedAgents = RepoPaths.runProcess(listOf("git", "ls-files", ".agents"))
        assertEquals("git ls-files .agents failed: ${trackedAgents.output}", 0, trackedAgents.exitCode)
        assertTrue(
            ".agents/ must NEVER be tracked by git; found:\n${trackedAgents.output}",
            trackedAgents.output.isBlank()
        )

        val trackedKotlin = RepoPaths.runProcess(listOf("git", "ls-files", ".kotlin"))
        assertEquals("git ls-files .kotlin failed: ${trackedKotlin.output}", 0, trackedKotlin.exitCode)
        assertTrue(
            ".kotlin/ must NEVER be tracked by git; found:\n${trackedKotlin.output}",
            trackedKotlin.output.isBlank()
        )

        val gitignore = RepoPaths.gitignoreFile.readText(Charsets.UTF_8)
        assertTrue(".gitignore must ignore .agents/", gitignore.contains(".agents"))
        assertTrue(".gitignore must ignore .kotlin/", gitignore.contains(".kotlin"))
    }

    private fun isValidFontMagic(header: ByteArray): Boolean {
        val b0 = header[0].toInt() and 0xFF
        val b1 = header[1].toInt() and 0xFF
        val b2 = header[2].toInt() and 0xFF
        val b3 = header[3].toInt() and 0xFF
        val isTrueType = b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00
        val isOpenType = b0 == 0x4F && b1 == 0x54 && b2 == 0x54 && b3 == 0x4F // OTTO
        val isAppleTrue = b0 == 0x74 && b1 == 0x72 && b2 == 0x75 && b3 == 0x65 // true
        return isTrueType || isOpenType || isAppleTrue
    }
}
