package com.cista.app.e2e.support

import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

data class ProcessResult(
    val exitCode: Int,
    val output: String
)

/**
 * Deterministic repository, Android SDK build-tools, source-hygiene, and Release APK inspection
 * utilities shared across all E2E tiers.
 */
object RepoPaths {

    val repoRoot: File by lazy { resolveRepoRoot() }
    val appDir: File get() = File(repoRoot, "app")
    val mainSrcDir: File get() = File(appDir, "src/main")
    val mainJavaDir: File get() = File(mainSrcDir, "java")
    val mainUiDir: File get() = File(mainJavaDir, "com/cista/app/ui")
    val mainResDir: File get() = File(mainSrcDir, "res")
    val mainFontDir: File get() = File(mainResDir, "font")
    val mainDrawableDir: File get() = File(mainResDir, "drawable")
    val filePathsXml: File get() = File(mainResDir, "xml/file_paths.xml")
    val manifestFile: File get() = File(mainSrcDir, "AndroidManifest.xml")
    val appBuildGradle: File get() = File(appDir, "build.gradle.kts")
    val proguardRules: File get() = File(appDir, "proguard-rules.pro")
    val baselineProf: File get() = File(mainSrcDir, "baseline-prof.txt")
    val gitignoreFile: File get() = File(repoRoot, ".gitignore")
    val schema3Json: File
        get() = File(appDir, "schemas/com.cista.app.data.local.CistaDatabase/3.json")

    val releaseApkFile: File
        get() {
            val explicit = System.getProperty("cista.releaseApk")
                ?.takeIf { it.isNotBlank() }
                ?: System.getenv("CISTA_RELEASE_APK")?.takeIf { it.isNotBlank() }
            return if (explicit != null) {
                File(explicit).let { if (it.isAbsolute) it else File(repoRoot, explicit) }
            } else {
                File(appDir, "build/outputs/apk/release/app-release.apk")
            }
        }

    fun isApkBinaryCheckSkipped(): Boolean {
        return System.getProperty("cista.e2e.skipApkBinary")
            ?.equals("true", ignoreCase = true) == true
    }

    private fun resolveRepoRoot(): File {
        val explicit = System.getProperty("cista.repoRoot")
            ?: System.getenv("CISTA_REPO_ROOT")
        if (!explicit.isNullOrBlank()) {
            val candidate = File(explicit).canonicalFile
            if (isRepoRoot(candidate)) return candidate
        }
        var current: File? = File(System.getProperty("user.dir") ?: ".").canonicalFile
        repeat(8) {
            val dir = current
            if (dir != null && isRepoRoot(dir)) return dir
            current = dir?.parentFile
        }
        error("Could not locate Cista repository root from user.dir=${System.getProperty("user.dir")}")
    }

    private fun isRepoRoot(dir: File): Boolean =
        File(dir, "settings.gradle.kts").isFile && File(dir, "app/build.gradle.kts").isFile

    fun resolveSdkDir(): File? {
        val candidates = mutableListOf<String>()
        System.getenv("ANDROID_HOME")?.takeIf { it.isNotBlank() }?.let(candidates::add)
        System.getenv("ANDROID_SDK_ROOT")?.takeIf { it.isNotBlank() }?.let(candidates::add)
        val localProps = File(repoRoot, "local.properties")
        if (localProps.isFile) {
            localProps.readLines()
                .firstOrNull { it.trimStart().startsWith("sdk.dir=") }
                ?.substringAfter("sdk.dir=")
                ?.trim()
                ?.replace("\\:", ":")
                ?.replace("\\\\", "\\")
                ?.takeIf { it.isNotBlank() }
                ?.let(candidates::add)
        }
        candidates.add("/opt/android-sdk")
        return candidates.map(::File).firstOrNull { it.isDirectory }
    }

    fun resolveBuildToolsDir(): File? {
        val sdkDir = resolveSdkDir() ?: return null
        val btRoot = File(sdkDir, "build-tools")
        if (!btRoot.isDirectory) return null
        val dirs = btRoot.listFiles { f -> f.isDirectory } ?: return null
        return dirs
            .sortedWith { a, b -> compareSemver(b.name, a.name) }
            .firstOrNull { dir ->
                File(dir, "aapt2").canExecute() && File(dir, "apksigner").canExecute()
            }
    }

    private fun compareSemver(a: String, b: String): Int {
        val pa = a.split('.', '-').map { it.toIntOrNull() ?: 0 }
        val pb = b.split('.', '-').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(pa.size, pb.size)
        for (i in 0 until maxLen) {
            val diff = (pa.getOrElse(i) { 0 }).compareTo(pb.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return a.compareTo(b)
    }

    fun runProcess(
        command: List<String>,
        workDir: File = repoRoot,
        timeoutSeconds: Long = 30L
    ): ProcessResult {
        val process = ProcessBuilder(command)
            .directory(workDir)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) {
            process.destroyForcibly()
            return ProcessResult(-1, "TIMEOUT after ${timeoutSeconds}s running ${command.joinToString(" ")}\n$output")
        }
        return ProcessResult(process.exitValue(), output)
    }

    /**
     * Strips `//` line comments and nested `/* ... */` block comments while preserving string
     * and char literals untouched.
     */
    fun stripKotlinComments(source: String): String {
        val out = StringBuilder(source.length)
        var i = 0
        val n = source.length
        while (i < n) {
            val c = source[i]
            val next = if (i + 1 < n) source[i + 1] else '\u0000'
            when {
                // Triple-quoted raw string
                c == '"' && i + 2 < n && source[i + 1] == '"' && source[i + 2] == '"' -> {
                    out.append("\"\"\"")
                    i += 3
                    while (i < n) {
                        if (source[i] == '"' && i + 2 < n && source[i + 1] == '"' && source[i + 2] == '"') {
                            out.append("\"\"\"")
                            i += 3
                            break
                        }
                        out.append(source[i])
                        i++
                    }
                }
                // Standard double-quoted string
                c == '"' -> {
                    out.append(c)
                    i++
                    while (i < n) {
                        val sc = source[i]
                        out.append(sc)
                        i++
                        if (sc == '\\' && i < n) {
                            out.append(source[i])
                            i++
                        } else if (sc == '"') {
                            break
                        }
                    }
                }
                // Single-quoted char literal
                c == '\'' -> {
                    out.append(c)
                    i++
                    while (i < n) {
                        val sc = source[i]
                        out.append(sc)
                        i++
                        if (sc == '\\' && i < n) {
                            out.append(source[i])
                            i++
                        } else if (sc == '\'') {
                            break
                        }
                    }
                }
                // Single-line comment
                c == '/' && next == '/' -> {
                    i += 2
                    while (i < n && source[i] != '\n') i++
                }
                // Block comment (Kotlin allows nesting)
                c == '/' && next == '*' -> {
                    var depth = 1
                    i += 2
                    while (i < n && depth > 0) {
                        if (source[i] == '/' && i + 1 < n && source[i + 1] == '*') {
                            depth++
                            i += 2
                        } else if (source[i] == '*' && i + 1 < n && source[i + 1] == '/') {
                            depth--
                            i += 2
                        } else {
                            if (source[i] == '\n') out.append('\n')
                            i++
                        }
                    }
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    /**
     * Extracts all string literal bodies from comment-stripped Kotlin source for UI-chrome checks.
     */
    fun extractKotlinStringLiterals(source: String): List<String> {
        val code = stripKotlinComments(source)
        val literals = mutableListOf<String>()
        var i = 0
        val n = code.length
        while (i < n) {
            if (code[i] == '"') {
                if (i + 2 < n && code[i + 1] == '"' && code[i + 2] == '"') {
                    val start = i + 3
                    val end = code.indexOf("\"\"\"", start)
                    if (end == -1) break
                    literals.add(code.substring(start, end))
                    i = end + 3
                } else {
                    val sb = StringBuilder()
                    i++
                    while (i < n) {
                        val c = code[i]
                        if (c == '\\' && i + 1 < n) {
                            sb.append(c).append(code[i + 1])
                            i += 2
                        } else if (c == '"') {
                            i++
                            break
                        } else {
                            sb.append(c)
                            i++
                        }
                    }
                    literals.add(sb.toString())
                }
            } else {
                i++
            }
        }
        return literals
    }

    fun allMainKotlinFiles(root: File = mainJavaDir): List<File> {
        if (!root.isDirectory) return emptyList()
        return root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.path }
            .toList()
    }

    // -------------------------------------------------------------------------
    // Shared Release APK Binary Validators (reused by both negative parser tests
    // and live release APK binary gate assertions).
    // -------------------------------------------------------------------------

    fun validateReleaseBadging(badgingOutput: String): List<String> {
        val violations = mutableListOf<String>()
        if (!badgingOutput.contains("package: name='com.cista.app'")) {
            violations.add("Expected package name='com.cista.app'")
        }
        if (!badgingOutput.contains("versionCode='3'")) {
            violations.add("Expected versionCode='3'")
        }
        if (!badgingOutput.contains("versionName='1.2.0'")) {
            violations.add("Expected versionName='1.2.0'")
        }
        if (!badgingOutput.contains("minSdkVersion:'26'")) {
            violations.add("Expected minSdkVersion:'26'")
        }
        if (!badgingOutput.contains("targetSdkVersion:'35'")) {
            violations.add("Expected targetSdkVersion:'35'")
        }
        if (!badgingOutput.contains("application-label:'Cista.'")) {
            violations.add("Expected application-label:'Cista.'")
        }
        if (!badgingOutput.contains("launchable-activity: name='com.cista.app.MainActivity'")) {
            violations.add("Expected launchable-activity com.cista.app.MainActivity")
        }
        val hasDebuggableLine = badgingOutput.lineSequence().any { it.trim() == "application-debuggable" }
        if (hasDebuggableLine) {
            violations.add("Release APK must NOT declare application-debuggable")
        }
        return violations
    }

    fun validateReleaseManifestTree(xmlTreeOutput: String): List<String> {
        val violations = mutableListOf<String>()
        val debuggableTrue = Regex("""android:debuggable[^\n]*=\s*(true|0xffffffff|0x1)\b""", RegexOption.IGNORE_CASE)
        if (debuggableTrue.containsMatchIn(xmlTreeOutput)) {
            violations.add("Merged manifest must NOT have android:debuggable=true")
        }
        if (xmlTreeOutput.contains("com.google.mlkit.common.internal.MlKitInitProvider")) {
            violations.add("Merged manifest must NOT contain MlKitInitProvider")
        }
        if (xmlTreeOutput.contains("androidx.work.WorkManagerInitializer")) {
            violations.add("Merged manifest must NOT contain WorkManagerInitializer")
        }
        if (!xmlTreeOutput.contains("com.cista.app.fileprovider")) {
            violations.add("Merged manifest must declare com.cista.app.fileprovider")
        }
        val allowBackupDisabled = Regex(
            """android:allowBackup[^\n]*=\s*(false|\(type 0x12\)0x0|0x0)\b""",
            RegexOption.IGNORE_CASE
        )
        if (!allowBackupDisabled.containsMatchIn(xmlTreeOutput)) {
            violations.add("Merged manifest must disable android:allowBackup")
        }
        return violations
    }

    fun validateReleaseSignerOutput(exitCode: Int, signerOutput: String): List<String> {
        val violations = mutableListOf<String>()
        if (exitCode != 0) {
            violations.add("apksigner verify exited with code $exitCode")
        }
        if (!signerOutput.contains("Verifies")) {
            violations.add("apksigner verify output missing 'Verifies'")
        }
        if (!signerOutput.contains("Verified using v2 scheme (APK Signature Scheme v2): true")) {
            violations.add("APK Signature Scheme v2 must verify true")
        }
        if (signerOutput.contains("CN=Android Debug", ignoreCase = true)) {
            violations.add("Release APK must NOT be signed with CN=Android Debug")
        }
        return violations
    }

    fun validateReleaseApkZipEntries(entryNames: List<String>): List<String> {
        val violations = mutableListOf<String>()
        if (entryNames.none { it == "classes.dex" }) {
            violations.add("APK missing classes.dex")
        }
        if (entryNames.none { it == "AndroidManifest.xml" }) {
            violations.add("APK missing AndroidManifest.xml")
        }
        val bundledFonts = entryNames.count { it.startsWith("res/") && it.endsWith(".ttf") }
        if (bundledFonts < 2) {
            violations.add("APK bundles only $bundledFonts .ttf fonts under res/ (expected >= 2)")
        }
        val forbidden = entryNames.filter { entry ->
            val lower = entry.lowercase()
            lower.endsWith(".jks") ||
                lower.endsWith(".keystore") ||
                lower.endsWith("keystore.properties") ||
                lower == ".agents" ||
                lower.startsWith(".agents/") ||
                lower.contains("/.agents/")
        }
        if (forbidden.isNotEmpty()) {
            violations.add("APK contains forbidden secret/workspace entries: $forbidden")
        }
        return violations
    }

    fun verifyLiveReleaseApk(apkFile: File = releaseApkFile): List<String> {
        val violations = mutableListOf<String>()
        if (!apkFile.isFile) {
            return listOf("Release APK not found at ${apkFile.absolutePath}")
        }
        if (apkFile.length() <= 1024L * 1024L) {
            violations.add("Release APK size (${apkFile.length()} bytes) is <= 1 MiB")
        }
        val btDir = resolveBuildToolsDir()
            ?: return listOf("Android SDK build-tools with aapt2/apksigner not found")

        val aapt2 = File(btDir, "aapt2").absolutePath
        val apksigner = File(btDir, "apksigner").absolutePath
        val zipalign = File(btDir, "zipalign").absolutePath

        val signRes = runProcess(listOf(apksigner, "verify", "--verbose", "--print-certs", apkFile.absolutePath))
        violations.addAll(validateReleaseSignerOutput(signRes.exitCode, signRes.output))

        val badgingRes = runProcess(listOf(aapt2, "dump", "badging", apkFile.absolutePath))
        if (badgingRes.exitCode != 0) {
            violations.add("aapt2 dump badging failed (${badgingRes.exitCode}): ${badgingRes.output}")
        } else {
            violations.addAll(validateReleaseBadging(badgingRes.output))
        }

        val manifestRes = runProcess(
            listOf(aapt2, "dump", "xmltree", apkFile.absolutePath, "--file", "AndroidManifest.xml")
        )
        if (manifestRes.exitCode != 0) {
            violations.add("aapt2 dump xmltree failed (${manifestRes.exitCode}): ${manifestRes.output}")
        } else {
            violations.addAll(validateReleaseManifestTree(manifestRes.output))
        }

        if (File(zipalign).canExecute()) {
            val alignRes = runProcess(listOf(zipalign, "-c", "4", apkFile.absolutePath))
            if (alignRes.exitCode != 0) {
                violations.add("zipalign -c 4 failed (${alignRes.exitCode}): ${alignRes.output}")
            }
        }

        val zipEntries = ZipFile(apkFile).use { zip ->
            zip.entries().asSequence().map { it.name }.toList()
        }
        violations.addAll(validateReleaseApkZipEntries(zipEntries))
        return violations
    }
}
