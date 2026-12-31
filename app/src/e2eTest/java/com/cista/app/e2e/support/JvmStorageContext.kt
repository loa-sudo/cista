package com.cista.app.e2e.support

import android.content.Context
import android.content.ContextWrapper
import java.io.File

/**
 * Pure-JVM Android Context stub backed by isolated temp directories (`noBackupFilesDir`,
 * `cacheDir`, `filesDir`). Requires `testOptions.unitTests.isReturnDefaultValues = true`.
 */
class JvmStorageContext(rootDir: File) : ContextWrapper(null) {

    val noBackupDirRoot: File = File(rootDir, "no_backup").apply { mkdirs() }
    val cacheDirRoot: File = File(rootDir, "cache").apply { mkdirs() }
    val filesDirRoot: File = File(rootDir, "files").apply { mkdirs() }

    override fun getNoBackupFilesDir(): File = noBackupDirRoot

    override fun getCacheDir(): File = cacheDirRoot

    override fun getFilesDir(): File = filesDirRoot

    override fun getApplicationContext(): Context = this
}
