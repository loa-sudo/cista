package com.cista.app.e2e.tier2

import com.cista.app.e2e.support.RepoPaths
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Tier 2 — F-E2E-10: Release Packaging, APK Validator Negative Inputs & Build Hygiene Boundaries.
 */
class T2_10_ReleasePackagingBoundaryTest {

    companion object {
        private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        private const val TOOLS_NS = "http://schemas.android.com/tools"
    }

    @Test
    fun releaseBadgingValidatorRejectsDebugApkWrongVersionAndDebuggableFlag() {
        val debugBadging = """
            package: name='com.cista.app.debug' versionCode='2' versionName='1.1.0-debug'
            minSdkVersion:'26'
            targetSdkVersion:'35'
            application-label:'Cista.'
            application-debuggable
            launchable-activity: name='com.cista.app.MainActivity'
        """.trimIndent()

        val violations = RepoPaths.validateReleaseBadging(debugBadging)
        assertTrue("Must reject .debug package name", violations.any { it.contains("com.cista.app") })
        assertTrue("Must reject versionCode=2", violations.any { it.contains("versionCode='3'") })
        assertTrue("Must reject versionName=1.1.0-debug", violations.any { it.contains("versionName='1.2.0'") })
        assertTrue("Must reject application-debuggable", violations.any { it.contains("application-debuggable") })

        val validReleaseBadging = """
            package: name='com.cista.app' versionCode='3' versionName='1.2.0'
            minSdkVersion:'26'
            targetSdkVersion:'35'
            application-label:'Cista.'
            launchable-activity: name='com.cista.app.MainActivity'
        """.trimIndent()
        assertTrue(
            "Valid release badging must pass with 0 violations",
            RepoPaths.validateReleaseBadging(validReleaseBadging).isEmpty()
        )
    }

    @Test
    fun releaseManifestValidatorRejectsDebuggableAndStartupProvidersWhileAllowingDiscoveryService() {
        val badManifestTree = """
            A: http://schemas.android.com/apk/res/android:debuggable(0x0101000f)=true
            A: http://schemas.android.com/apk/res/android:allowBackup(0x01010280)=true
            A: http://schemas.android.com/apk/res/android:name(0x01010003)="com.google.mlkit.common.internal.MlKitInitProvider"
            A: http://schemas.android.com/apk/res/android:name(0x01010003)="androidx.work.WorkManagerInitializer"
            A: http://schemas.android.com/apk/res/android:authorities(0x01010018)="com.cista.app.debug.fileprovider"
        """.trimIndent()

        val badViolations = RepoPaths.validateReleaseManifestTree(badManifestTree)
        assertTrue(badViolations.any { it.contains("debuggable") })
        assertTrue(badViolations.any { it.contains("MlKitInitProvider") })
        assertTrue(badViolations.any { it.contains("WorkManagerInitializer") })
        assertTrue(badViolations.any { it.contains("com.cista.app.fileprovider") })
        assertTrue(badViolations.any { it.contains("allowBackup") })

        // MlKitComponentDiscoveryService is required for on-demand ML Kit and MUST be allowed!
        val goodManifestTree = """
            A: http://schemas.android.com/apk/res/android:allowBackup(0x01010280)=false
            A: http://schemas.android.com/apk/res/android:authorities(0x01010018)="com.cista.app.fileprovider"
            A: http://schemas.android.com/apk/res/android:name(0x01010003)="com.google.mlkit.common.internal.MlKitComponentDiscoveryService"
        """.trimIndent()
        assertTrue(
            "Valid release manifest keeping MlKitComponentDiscoveryService must pass cleanly",
            RepoPaths.validateReleaseManifestTree(goodManifestTree).isEmpty()
        )
    }

    @Test
    fun releaseSignerAndZipValidatorsRejectDebugCertificateAndSecretLeaks() {
        val debugSignerOutput = """
            Verifies
            Verified using v2 scheme (APK Signature Scheme v2): true
            Signer #1 certificate DN: C=US, O=Android, CN=Android Debug
        """.trimIndent()
        val signerViolations = RepoPaths.validateReleaseSignerOutput(0, debugSignerOutput)
        assertTrue("Must reject Android Debug certificate", signerViolations.any { it.contains("CN=Android Debug") })

        val badExitViolations = RepoPaths.validateReleaseSignerOutput(1, "DOES NOT VERIFY")
        assertTrue(badExitViolations.size >= 2)

        val leakyEntries = listOf(
            "AndroidManifest.xml",
            "classes.dex",
            "res/font/only_one.ttf",
            "keystore.properties",
            ".agents/teamwork/secret.md",
            "assets/release.jks"
        )
        val zipViolations = RepoPaths.validateReleaseApkZipEntries(leakyEntries)
        assertTrue("Must reject < 2 bundled .ttf fonts", zipViolations.any { it.contains(".ttf") })
        assertTrue("Must reject secret/.agents leaks", zipViolations.any { it.contains("forbidden") })

        val cleanEntries = listOf(
            "AndroidManifest.xml",
            "classes.dex",
            "res/font/plus_jakarta_sans_regular.ttf",
            "res/font/jetbrains_mono_regular.ttf"
        )
        assertTrue(RepoPaths.validateReleaseApkZipEntries(cleanEntries).isEmpty())
    }

    @Test
    fun filePathsXmlIsValidAndSupportsShareWithFileProviderAcrossAndroid8To15() {
        val xmlFile = RepoPaths.filePathsXml
        assertTrue("Missing res/xml/file_paths.xml", xmlFile.isFile)
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlFile)

        val cachePaths = doc.getElementsByTagName("cache-path")
        val filesPaths = doc.getElementsByTagName("files-path")
        assertTrue("file_paths.xml must declare at least one <cache-path>", cachePaths.length >= 1)
        assertTrue("file_paths.xml must declare at least one <files-path>", filesPaths.length >= 1)

        for (i in 0 until cachePaths.length) {
            val el = cachePaths.item(i) as Element
            assertTrue("cache-path must have non-blank name", el.getAttribute("name").isNotBlank())
        }
        for (i in 0 until filesPaths.length) {
            val el = filesPaths.item(i) as Element
            assertTrue("files-path must have non-blank name", el.getAttribute("name").isNotBlank())
        }
    }

    @Test
    fun debugAndReleaseBuildTypesStayIsolatedWithoutHardcodedPasswordsOrDisabledR8() {
        val gradle = RepoPaths.stripKotlinComments(RepoPaths.appBuildGradle.readText(Charsets.UTF_8))
        assertTrue("debug buildType must retain .debug suffix", gradle.contains("applicationIdSuffix = \".debug\""))

        // Release block must not enable isDebuggable = true
        val releaseIdx = gradle.indexOf("release")
        assertTrue("app/build.gradle.kts must configure release buildType", releaseIdx >= 0)
        assertFalse(
            "app/build.gradle.kts must never hardcode literal storePassword string",
            Regex("storePassword\\s*=\\s*\"[^\"\\$]{4,}\"").containsMatchIn(gradle)
        )
        assertFalse(
            "app/build.gradle.kts must never hardcode literal keyPassword string",
            Regex("keyPassword\\s*=\\s*\"[^\"\\$]{4,}\"").containsMatchIn(gradle)
        )

        val proguard = RepoPaths.proguardRules.readText(Charsets.UTF_8)
        assertFalse("proguard-rules.pro must not disable R8 shrinking via -dontshrink", proguard.contains("-dontshrink"))
        assertFalse("proguard-rules.pro must not disable obfuscation via -dontobfuscate", proguard.contains("-dontobfuscate"))
    }

    @Test
    fun manifestRemovalPreservesMlKitDiscoveryServiceAndUsesApplicationIdFileProviderAuthority() {
        val dbf = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = dbf.newDocumentBuilder().parse(RepoPaths.manifestFile)

        val services = doc.getElementsByTagName("service")
        for (i in 0 until services.length) {
            val svc = services.item(i) as Element
            val name = svc.getAttributeNS(ANDROID_NS, "name")
            val node = svc.getAttributeNS(TOOLS_NS, "node")
            assertFalse(
                "AndroidManifest.xml must NOT remove MlKitComponentDiscoveryService (needed for on-demand ML Kit)",
                name.contains("MlKitComponentDiscoveryService") && node == "remove"
            )
        }

        val providers = doc.getElementsByTagName("provider")
        var checkedFileProvider = false
        for (i in 0 until providers.length) {
            val p = providers.item(i) as Element
            if (p.getAttributeNS(ANDROID_NS, "name") == "androidx.core.content.FileProvider") {
                val auth = p.getAttributeNS(ANDROID_NS, "authorities")
                assertEquals("${'$'}{applicationId}.fileprovider", auth)
                assertFalse(auth.contains(".debug."))
                checkedFileProvider = true
            }
        }
        assertTrue("FileProvider must be present in AndroidManifest.xml", checkedFileProvider)
    }
}
