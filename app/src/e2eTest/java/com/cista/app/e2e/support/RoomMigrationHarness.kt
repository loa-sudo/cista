package com.cista.app.e2e.support

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.cista.app.data.local.MediaDao
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy

/**
 * Captures every SQL DDL/DML statement executed by a Room [Migration] without Robolectric or
 * `room-testing`, then replays them on a real SQLite 3.x engine (via python3 stdlib `sqlite3`)
 * and cross-checks the resulting schema against Room's exported `3.json`.
 */
object RoomMigrationHarness {

    private val json = Json { ignoreUnknownKeys = true }

    data class SqliteColumnInfo(
        val name: String,
        val type: String,
        val notNull: Boolean,
        val defaultValue: String?,
        val primaryKeyOrder: Int
    )

    data class SqliteIndexInfo(
        val name: String,
        val unique: Boolean,
        val columns: List<String>
    )

    data class SqliteReplayReport(
        val tables: Map<String, List<SqliteColumnInfo>>,
        val indices: Map<String, List<SqliteIndexInfo>>,
        val rowCounts: Map<String, Int>,
        val sampleChecks: Map<String, String>
    )

    data class Schema3Column(
        val columnName: String,
        val affinity: String,
        val notNull: Boolean
    )

    data class Schema3Index(
        val name: String,
        val unique: Boolean,
        val columnNames: List<String>
    )

    data class Schema3Table(
        val tableName: String,
        val columns: List<Schema3Column>,
        val primaryKeyColumns: List<String>,
        val indices: List<Schema3Index>
    )

    data class Schema3Document(
        val version: Int,
        val tables: Map<String, Schema3Table>
    )

    data class DaoChunkCall(
        val methodName: String,
        val ids: List<String>
    )

    class RecordingSupportSQLiteDatabase {
        private val statements = mutableListOf<String>()

        val recordedSql: List<String>
            get() = statements.toList()

        val proxy: SupportSQLiteDatabase = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            when (method.name) {
                "execSQL" -> {
                    val sql = args?.firstOrNull() as? String
                    if (!sql.isNullOrBlank()) {
                        statements.add(sql.trim())
                    }
                    null
                }
                "isOpen" -> true
                "inTransaction" -> false
                "getVersion" -> 2
                "toString" -> "RecordingSupportSQLiteDatabase(${statements.size} statements)"
                "hashCode" -> System.identityHashCode(this)
                "equals" -> false
                else -> defaultReturnValue(method.returnType)
            }
        } as SupportSQLiteDatabase
    }

    fun captureMigrationSql(migration: Migration): List<String> {
        val recorder = RecordingSupportSQLiteDatabase()
        migration.migrate(recorder.proxy)
        return recorder.recordedSql
    }

    /**
     * Seeds a real SQLite v2 database matching Cista v1.1.0 Room schema, replays [migrationSql],
     * verifies row preservation and inserts a full `batch_sessions` row, and inspects all tables
     * and indices via `PRAGMA table_info` / `PRAGMA index_list` / `PRAGMA index_info`.
     */
    fun replayV2ToV3OnSqlite(workDir: File, migrationSql: List<String>): SqliteReplayReport {
        workDir.mkdirs()
        val sqlJsonFile = File(workDir, "migration_2_3.json")
        val dbFile = File(workDir, "cista_v2_to_v3.db")
        if (dbFile.exists()) dbFile.delete()

        val serializedSql = JsonArray(migrationSql.map { JsonPrimitive(it) }).toString()
        sqlJsonFile.writeText(serializedSql, Charsets.UTF_8)

        val script = """
import json, sqlite3, sys

db_path, sql_path = sys.argv[1], sys.argv[2]
with open(sql_path, "r", encoding="utf-8") as fh:
    migration_sql = json.load(fh)

conn = sqlite3.connect(db_path)
cur = conn.cursor()

# Exact v1.1.0 (Room v2) schema
cur.executescript('''
CREATE TABLE media_items (
    id TEXT NOT NULL PRIMARY KEY,
    localUri TEXT,
    mediaStoreId INTEGER,
    fileName TEXT NOT NULL,
    mimeType TEXT NOT NULL,
    mediaType TEXT NOT NULL,
    sizeBytes INTEGER NOT NULL,
    width INTEGER NOT NULL,
    height INTEGER NOT NULL,
    durationMs INTEGER NOT NULL,
    dateTaken INTEGER NOT NULL,
    dateAdded INTEGER NOT NULL,
    bucketName TEXT NOT NULL,
    sha256 TEXT,
    syncState TEXT NOT NULL,
    telegramMessageId INTEGER,
    telegramFileId TEXT,
    telegramThumbFileId TEXT,
    telegramTopicId INTEGER,
    isChunked INTEGER NOT NULL,
    chunkCount INTEGER NOT NULL,
    localThumbPath TEXT,
    cachedCloudPath TEXT,
    isFavorite INTEGER NOT NULL,
    dsiMark TEXT NOT NULL,
    dominantColor TEXT,
    aiLabelsCsv TEXT NOT NULL,
    analyzedAt INTEGER,
    isTrashed INTEGER NOT NULL,
    trashedAt INTEGER,
    tagsCsv TEXT NOT NULL,
    metadataJson TEXT,
    lastError TEXT,
    verifiedAt INTEGER
);
CREATE INDEX index_media_items_sha256 ON media_items(sha256);
CREATE INDEX index_media_items_localUri ON media_items(localUri);
CREATE INDEX index_media_items_syncState ON media_items(syncState);
CREATE INDEX index_media_items_bucketName ON media_items(bucketName);
CREATE INDEX index_media_items_dateTaken ON media_items(dateTaken);
CREATE INDEX index_media_items_isTrashed ON media_items(isTrashed);
CREATE INDEX index_media_items_dsiMark ON media_items(dsiMark);
CREATE INDEX index_media_items_dominantColor ON media_items(dominantColor);

CREATE TABLE telegram_chunks (
    mediaId TEXT NOT NULL,
    partIndex INTEGER NOT NULL,
    totalParts INTEGER NOT NULL,
    fileId TEXT NOT NULL,
    messageId INTEGER NOT NULL,
    sizeBytes INTEGER NOT NULL,
    partSha256 TEXT NOT NULL,
    PRIMARY KEY(mediaId, partIndex)
);
CREATE INDEX index_telegram_chunks_mediaId ON telegram_chunks(mediaId);

CREATE TABLE virtual_albums (
    id TEXT NOT NULL PRIMARY KEY,
    name TEXT NOT NULL,
    createdAt INTEGER NOT NULL
);

CREATE TABLE album_media_cross_ref (
    albumId TEXT NOT NULL,
    mediaId TEXT NOT NULL,
    PRIMARY KEY(albumId, mediaId)
);
CREATE INDEX index_album_media_cross_ref_mediaId ON album_media_cross_ref(mediaId);

CREATE TABLE batch_jobs (
    id TEXT NOT NULL PRIMARY KEY,
    title TEXT NOT NULL,
    direction TEXT NOT NULL,
    status TEXT NOT NULL,
    sortOrder TEXT NOT NULL,
    wifiOnly INTEGER NOT NULL,
    maxFiles INTEGER NOT NULL,
    maxTotalBytes INTEGER NOT NULL,
    totalItems INTEGER NOT NULL,
    completedItems INTEGER NOT NULL,
    failedItems INTEGER NOT NULL,
    totalBytes INTEGER NOT NULL,
    transferredBytes INTEGER NOT NULL,
    currentFileName TEXT,
    currentFileProgress REAL NOT NULL,
    statusMessage TEXT,
    isAutoScheduled INTEGER NOT NULL,
    createdAt INTEGER NOT NULL,
    updatedAt INTEGER NOT NULL
);

CREATE TABLE batch_job_items (
    jobId TEXT NOT NULL,
    mediaId TEXT NOT NULL,
    orderIndex INTEGER NOT NULL,
    state TEXT NOT NULL,
    errorMessage TEXT,
    PRIMARY KEY(jobId, mediaId)
);
CREATE INDEX index_batch_job_items_jobId_orderIndex ON batch_job_items(jobId, orderIndex);
''')

# Seed representative v2 user data
cur.execute('''
INSERT INTO media_items (
    id, localUri, mediaStoreId, fileName, mimeType, mediaType, sizeBytes,
    width, height, durationMs, dateTaken, dateAdded, bucketName, sha256,
    syncState, telegramMessageId, telegramFileId, telegramThumbFileId, telegramTopicId,
    isChunked, chunkCount, localThumbPath, cachedCloudPath, isFavorite, dsiMark,
    dominantColor, aiLabelsCsv, analyzedAt, isTrashed, trashedAt, tagsCsv,
    metadataJson, lastError, verifiedAt
) VALUES (
    'v2-cloud-1', NULL, NULL, 'IMG_CLOUD.jpg', 'image/jpeg', 'PHOTO', 4200000,
    4032, 3024, 0, 1756200000000, 1756200005000, 'Vacaciones', 'abc123',
    'CLOUD_ONLY', 9001, 'file_9001', 'thumb_9001', NULL,
    0, 1, '/no_backup/cista_thumbs/v2-cloud-1.jpg', NULL, 1, 'HEART',
    'BLUE', 'playa,mar', 1756200010000, 0, NULL, 'verano',
    NULL, NULL, 1756200006000
)
''')
cur.execute('''
INSERT INTO media_items (
    id, localUri, mediaStoreId, fileName, mimeType, mediaType, sizeBytes,
    width, height, durationMs, dateTaken, dateAdded, bucketName, sha256,
    syncState, telegramMessageId, telegramFileId, telegramThumbFileId, telegramTopicId,
    isChunked, chunkCount, localThumbPath, cachedCloudPath, isFavorite, dsiMark,
    dominantColor, aiLabelsCsv, analyzedAt, isTrashed, trashedAt, tagsCsv,
    metadataJson, lastError, verifiedAt
) VALUES (
    'v2-local-2', 'content://media/2', 2, 'IMG_LOCAL.jpg', 'image/jpeg', 'PHOTO', 2100000,
    3024, 4032, 0, 1756210000000, 1756210005000, 'Cámara', NULL,
    'LOCAL_ONLY', NULL, NULL, NULL, NULL,
    0, 1, NULL, NULL, 0, 'CLOVER',
    'GREEN', 'bosque', 1756210010000, 0, NULL, '',
    NULL, NULL, NULL
)
''')
cur.execute('''
INSERT INTO virtual_albums (id, name, createdAt) VALUES ('alb-1', 'Favoritas 2025', 1756200000000)
''')
cur.execute('''
INSERT INTO album_media_cross_ref (albumId, mediaId) VALUES ('alb-1', 'v2-cloud-1')
''')
cur.execute('''
INSERT INTO batch_jobs (
    id, title, direction, status, sortOrder, wifiOnly, maxFiles, maxTotalBytes,
    totalItems, completedItems, failedItems, totalBytes, transferredBytes,
    currentFileName, currentFileProgress, statusMessage, isAutoScheduled, createdAt, updatedAt
) VALUES (
    'job-v2', 'Lote previo', 'UPLOAD', 'PAUSED', 'NEWEST_FIRST', 1, 100, 1073741824,
    25, 10, 0, 50000000, 20000000, 'IMG_10.jpg', 0.5, 'Pausado', 0, 1756200000000, 1756200050000
)
''')
conn.commit()

# Replay captured MIGRATION_2_3 SQL statements
for stmt in migration_sql:
    cur.execute(stmt)
conn.commit()

# Exercise inserting into new batch_sessions table
cur.execute('''
INSERT INTO batch_sessions (
    id, title, direction, status, totalBatches, completedBatches, totalItems,
    completedItems, failedItems, totalBytes, transferredBytes, wifiOnly,
    chargingOnly, createdAt, updatedAt
) VALUES (
    'sess-1', 'Vacaciones Completo', 'UPLOAD', 'RUNNING', 6, 1, 540,
    100, 0, 1500000000, 250000000, 1, 0, 1756250000000, 1756251000000
)
''')
conn.commit()

tables = {}
indices = {}
row_counts = {}
cur.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name")
for (tbl,) in cur.fetchall():
    cur.execute(f"PRAGMA table_info('{tbl}')")
    tables[tbl] = [
        {"name": r[1], "type": r[2], "notNull": bool(r[3]), "defaultValue": r[4], "pk": int(r[5])}
        for r in cur.fetchall()
    ]
    cur.execute(f"PRAGMA index_list('{tbl}')")
    idx_list = []
    for idx_row in cur.fetchall():
        idx_name = idx_row[1]
        is_unique = bool(idx_row[2])
        cur.execute(f"PRAGMA index_info('{idx_name}')")
        cols = [c[2] for c in sorted(cur.fetchall(), key=lambda x: x[0])]
        idx_list.append({"name": idx_name, "unique": is_unique, "columns": cols})
    indices[tbl] = idx_list
    cur.execute(f"SELECT COUNT(*) FROM '{tbl}'")
    row_counts[tbl] = int(cur.fetchone()[0])

cur.execute("SELECT dsiMark, syncState, localHdPreviewPath FROM media_items WHERE id='v2-cloud-1'")
m_row = cur.fetchone()
cur.execute("SELECT sessionId, batchIndex, totalBatchesInSession, chargingOnly FROM batch_jobs WHERE id='job-v2'")
j_row = cur.fetchone()

report = {
    "tables": tables,
    "indices": indices,
    "rowCounts": row_counts,
    "sampleChecks": {
        "v2_cloud_dsiMark": str(m_row[0]),
        "v2_cloud_syncState": str(m_row[1]),
        "v2_cloud_localHdPreviewPath": "NULL" if m_row[2] is None else str(m_row[2]),
        "v2_job_sessionId": "NULL" if j_row[0] is None else str(j_row[0]),
        "v2_job_batchIndex": str(j_row[1]),
        "v2_job_totalBatchesInSession": str(j_row[2]),
        "v2_job_chargingOnly": str(j_row[3])
    }
}
print(json.dumps(report))
conn.close()
""".trimIndent()

        val result = RepoPaths.runProcess(
            command = listOf("python3", "-c", script, dbFile.absolutePath, sqlJsonFile.absolutePath),
            workDir = workDir
        )
        require(result.exitCode == 0) {
            "SQLite MIGRATION_2_3 replay failed (exit=${result.exitCode}):\n${result.output}"
        }
        val root = json.parseToJsonElement(result.output.trim()).jsonObject
        val tablesObj = root["tables"]!!.jsonObject
        val parsedTables = tablesObj.mapValues { (_, arr) ->
            arr.jsonArray.map { colEl ->
                val obj = colEl.jsonObject
                SqliteColumnInfo(
                    name = obj["name"]!!.jsonPrimitive.content,
                    type = obj["type"]!!.jsonPrimitive.content,
                    notNull = obj["notNull"]!!.jsonPrimitive.boolean,
                    defaultValue = obj["defaultValue"]?.takeUnless { it.toString() == "null" }?.jsonPrimitive?.content,
                    primaryKeyOrder = obj["pk"]!!.jsonPrimitive.int
                )
            }
        }
        val indicesObj = root["indices"]!!.jsonObject
        val parsedIndices = indicesObj.mapValues { (_, arr) ->
            arr.jsonArray.map { idxEl ->
                val obj = idxEl.jsonObject
                SqliteIndexInfo(
                    name = obj["name"]!!.jsonPrimitive.content,
                    unique = obj["unique"]!!.jsonPrimitive.boolean,
                    columns = obj["columns"]!!.jsonArray.map { it.jsonPrimitive.content }
                )
            }
        }
        val countsObj = root["rowCounts"]!!.jsonObject
        val parsedCounts = countsObj.mapValues { (_, v) -> v.jsonPrimitive.int }
        val sampleObj = root["sampleChecks"]!!.jsonObject
        val parsedSamples = sampleObj.mapValues { (_, v) -> v.jsonPrimitive.content }

        return SqliteReplayReport(
            tables = parsedTables,
            indices = parsedIndices,
            rowCounts = parsedCounts,
            sampleChecks = parsedSamples
        )
    }

    /**
     * Parses Room's exported `3.json` schema file using cached `kotlinx-serialization-json`.
     */
    fun parseSchema3(schemaFile: File = RepoPaths.schema3Json): Schema3Document {
        require(schemaFile.isFile) { "Room exported schema not found: ${schemaFile.absolutePath}" }
        val root = json.parseToJsonElement(schemaFile.readText(Charsets.UTF_8)).jsonObject
        val database = root["database"]!!.jsonObject
        val version = database["version"]!!.jsonPrimitive.int
        val entities = database["entities"]!!.jsonArray

        val tables = linkedMapOf<String, Schema3Table>()
        for (entityEl in entities) {
            val entityObj = entityEl.jsonObject
            val tableName = entityObj["tableName"]!!.jsonPrimitive.content
            val fields = entityObj["fields"]!!.jsonArray.map { fEl ->
                val f = fEl.jsonObject
                Schema3Column(
                    columnName = f["columnName"]!!.jsonPrimitive.content,
                    affinity = f["affinity"]!!.jsonPrimitive.content,
                    notNull = f["notNull"]!!.jsonPrimitive.boolean
                )
            }
            val pkCols = entityObj["primaryKey"]!!.jsonObject["columnNames"]!!.jsonArray
                .map { it.jsonPrimitive.content }
            val indices = (entityObj["indices"] as? JsonArray)?.map { idxEl ->
                val idx = idxEl.jsonObject
                Schema3Index(
                    name = idx["name"]!!.jsonPrimitive.content,
                    unique = idx["unique"]!!.jsonPrimitive.boolean,
                    columnNames = idx["columnNames"]!!.jsonArray.map { it.jsonPrimitive.content }
                )
            }.orEmpty()
            tables[tableName] = Schema3Table(tableName, fields, pkCols, indices)
        }
        return Schema3Document(version = version, tables = tables)
    }

    /**
     * Cross-checks every table, column (name, affinity, notNull), and index declared in Room's
     * exported `3.json` against the actual migrated SQLite database.
     */
    fun crossCheckMigratedSqliteAgainstSchema3(
        schema3: Schema3Document,
        replay: SqliteReplayReport
    ): List<String> {
        val mismatches = mutableListOf<String>()
        for ((tableName, expectedTable) in schema3.tables) {
            val actualCols = replay.tables[tableName]
            if (actualCols == null) {
                mismatches.add("Missing migrated table '$tableName'")
                continue
            }
            val actualByName = actualCols.associateBy { it.name }
            for (expectedCol in expectedTable.columns) {
                val actual = actualByName[expectedCol.columnName]
                if (actual == null) {
                    mismatches.add("Table '$tableName' missing column '${expectedCol.columnName}'")
                    continue
                }
                if (!actual.type.equals(expectedCol.affinity, ignoreCase = true)) {
                    mismatches.add(
                        "Table '$tableName'.'${expectedCol.columnName}' affinity mismatch: " +
                            "expected=${expectedCol.affinity}, actual=${actual.type}"
                    )
                }
                if (actual.notNull != expectedCol.notNull) {
                    mismatches.add(
                        "Table '$tableName'.'${expectedCol.columnName}' notNull mismatch: " +
                            "expected=${expectedCol.notNull}, actual=${actual.notNull}"
                    )
                }
            }
            val actualIndices = replay.indices[tableName].orEmpty()
            for (expectedIdx in expectedTable.indices) {
                val found = actualIndices.any { actualIdx ->
                    actualIdx.columns == expectedIdx.columnNames && actualIdx.unique == expectedIdx.unique
                }
                if (!found) {
                    mismatches.add(
                        "Table '$tableName' missing expected index ${expectedIdx.name}(${expectedIdx.columnNames})"
                    )
                }
            }
        }
        return mismatches
    }

    /**
     * Creates a dynamic JDK [Proxy] implementing [MediaDao] that forwards default `@Transaction`
     * chunking methods (`updateSyncStateBatch`, `markLocalFreedBatch`, `setDsiMarkBatch`) to their
     * compiled Kotlin default implementations (`invokeDefault` / `MediaDao$DefaultImpls`) while
     * recording every underlying chunk `List<String>` passed to `@Query` methods.
     */
    class ChunkedMediaDaoRecorder {
        private val batchEntryPoints = setOf(
            "updateSyncStateBatch",
            "markLocalFreedBatch",
            "setDsiMarkBatch"
        )
        private val recorded = mutableListOf<DaoChunkCall>()

        val calls: List<DaoChunkCall>
            get() = recorded.toList()

        fun clear() = recorded.clear()

        val dao: MediaDao = Proxy.newProxyInstance(
            MediaDao::class.java.classLoader,
            arrayOf(MediaDao::class.java)
        ) { proxy, method, args ->
            when (method.name) {
                "toString" -> "ChunkedMediaDaoProxy(calls=${recorded.size})"
                "hashCode" -> System.identityHashCode(this)
                "equals" -> proxy === args?.firstOrNull()
                in batchEntryPoints -> invokeDefaultDaoMethod(proxy, method, args)
                else -> {
                    val listArg = args?.firstOrNull { it is List<*> } as? List<*>
                    if (listArg != null) {
                        recorded.add(
                            DaoChunkCall(
                                methodName = method.name,
                                ids = listArg.map { it.toString() }
                            )
                        )
                    }
                    // For Kotlin suspend Unit methods, returning Unit signals immediate completion
                    if (method.returnType == Any::class.java) Unit else defaultReturnValue(method.returnType)
                }
            }
        } as MediaDao

        private fun invokeDefaultDaoMethod(
            proxy: Any,
            method: java.lang.reflect.Method,
            args: Array<Any?>?
        ): Any? {
            val safeArgs = args ?: emptyArray()
            if (method.isDefault) {
                return try {
                    val invokeDefaultMethod = InvocationHandler::class.java.getMethod(
                        "invokeDefault",
                        Any::class.java,
                        java.lang.reflect.Method::class.java,
                        Array<Any?>::class.java
                    )
                    invokeDefaultMethod.invoke(null, proxy, method, safeArgs)
                } catch (e: InvocationTargetException) {
                    throw e.targetException
                }
            }
            val defaultImpls = Class.forName("com.cista.app.data.local.MediaDao\$DefaultImpls")
            val target = defaultImpls.declaredMethods.firstOrNull { candidate ->
                candidate.name == method.name && candidate.parameterCount == safeArgs.size + 1
            } ?: error("No default implementation found on MediaDao\$DefaultImpls for ${method.name}")
            target.isAccessible = true
            val invokeArgs = arrayOfNulls<Any?>(safeArgs.size + 1)
            invokeArgs[0] = proxy
            System.arraycopy(safeArgs, 0, invokeArgs, 1, safeArgs.size)
            return try {
                target.invoke(null, *invokeArgs)
            } catch (e: InvocationTargetException) {
                throw e.targetException
            }
        }
    }

    private fun defaultReturnValue(returnType: Class<*>): Any? = when (returnType) {
        Boolean::class.javaPrimitiveType -> false
        Byte::class.javaPrimitiveType -> 0.toByte()
        Short::class.javaPrimitiveType -> 0.toShort()
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        Float::class.javaPrimitiveType -> 0f
        Double::class.javaPrimitiveType -> 0.0
        Char::class.javaPrimitiveType -> '\u0000'
        else -> null
    }
}
