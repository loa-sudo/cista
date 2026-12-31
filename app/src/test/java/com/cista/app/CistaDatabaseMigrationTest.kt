package com.cista.app

import androidx.sqlite.db.SupportSQLiteDatabase
import com.cista.app.data.local.BatchDirection
import com.cista.app.data.local.BatchSessionStatus
import com.cista.app.data.local.BatchSortOrder
import com.cista.app.data.local.BatchStatus
import com.cista.app.data.local.CistaDatabase
import com.cista.app.data.local.CistaTypeConverters
import com.cista.app.data.local.DsiMark
import com.cista.app.data.local.MediaType
import com.cista.app.data.local.SyncState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager

/**
 * Pure-JVM real SQLite migration & schema verification suite using offline-cached sqlite-jdbc.
 * Validates MIGRATION_1_2, MIGRATION_2_3, full PRAGMA parity against KSP-exported Room 3.json,
 * composite index EXPLAIN QUERY PLANs, VirtualAlbumSummary LEFT JOIN edge cases, and converters.
 */
class CistaDatabaseMigrationTest {

    @Test
    fun migration2To3PreservesExistingDataAndPopulatesDefaults() {
        openInMemorySqlite().use { conn ->
            createV2Schema(conn)

            // Seed representative v2 data across all 6 tables
            conn.exec(
                """
                INSERT INTO media_items (
                    id, localUri, mediaStoreId, fileName, mimeType, mediaType, sizeBytes,
                    width, height, durationMs, dateTaken, dateAdded, bucketName, sha256,
                    syncState, telegramMessageId, telegramFileId, telegramThumbFileId, telegramTopicId,
                    isChunked, chunkCount, localThumbPath, cachedCloudPath, isFavorite, dsiMark,
                    dominantColor, aiLabelsCsv, analyzedAt, isTrashed, trashedAt, tagsCsv,
                    metadataJson, lastError, verifiedAt
                ) VALUES (
                    'm1', 'content://media/1', 101, 'IMG_001.jpg', 'image/jpeg', 'PHOTO', 4096,
                    1920, 1080, 0, 1700000000000, 1700000000000, 'Camera', 'abc123',
                    'BACKED_UP', 55, 'tg_file_1', 'tg_thumb_1', NULL,
                    0, 1, '/thumbs/m1.jpg', NULL, 1, 'HEART',
                    'BLUE', 'playa,mar', 1700000001000, 0, NULL, 'vacaciones',
                    NULL, NULL, 1700000002000
                )
                """.trimIndent()
            )
            conn.exec(
                """
                INSERT INTO telegram_chunks (mediaId, partIndex, totalParts, fileId, messageId, sizeBytes, partSha256)
                VALUES ('m1', 0, 1, 'tg_file_1', 55, 4096, 'abc123')
                """.trimIndent()
            )
            conn.exec("INSERT INTO virtual_albums (id, name, createdAt) VALUES ('va1', 'Verano', 1700000000000)")
            conn.exec("INSERT INTO album_media_cross_ref (albumId, mediaId) VALUES ('va1', 'm1')")
            conn.exec(
                """
                INSERT INTO batch_jobs (
                    id, title, direction, status, sortOrder, wifiOnly, maxFiles, maxTotalBytes,
                    totalItems, completedItems, failedItems, totalBytes, transferredBytes,
                    currentFileName, currentFileProgress, statusMessage, isAutoScheduled,
                    createdAt, updatedAt
                ) VALUES (
                    'job1', 'Respaldo Cámara', 'UPLOAD', 'COMPLETED', 'NEWEST_FIRST', 1, 100, 1073741824,
                    1, 1, 0, 4096, 4096, NULL, 1.0, 'Listo', 0, 1700000000000, 1700000005000
                )
                """.trimIndent()
            )
            conn.exec(
                "INSERT INTO batch_job_items (jobId, mediaId, orderIndex, state, errorMessage) VALUES ('job1', 'm1', 0, 'DONE', NULL)"
            )

            // Execute actual Room MIGRATION_2_3
            CistaDatabase.MIGRATION_2_3.migrate(conn.asSupportSQLiteDatabase())

            // Existing media_items row preserved + new nullable column defaults to NULL
            conn.createStatement().use { st ->
                st.executeQuery("SELECT fileName, dsiMark, localHdPreviewPath FROM media_items WHERE id = 'm1'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("IMG_001.jpg", rs.getString("fileName"))
                    assertEquals("HEART", rs.getString("dsiMark"))
                    assertNull(rs.getString("localHdPreviewPath"))
                }
            }

            // Existing batch_jobs row preserved + new v3 columns have exact defaults
            conn.createStatement().use { st ->
                st.executeQuery(
                    "SELECT title, sessionId, batchIndex, totalBatchesInSession, chargingOnly FROM batch_jobs WHERE id = 'job1'"
                ).use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Respaldo Cámara", rs.getString("title"))
                    assertNull(rs.getString("sessionId"))
                    assertEquals(1, rs.getInt("batchIndex"))
                    assertEquals(1, rs.getInt("totalBatchesInSession"))
                    assertEquals(0, rs.getInt("chargingOnly"))
                }
            }

            // Verify new batch_sessions table accepts and retrieves a full 15-column row
            conn.exec(
                """
                INSERT INTO batch_sessions (
                    id, title, direction, status, totalBatches, completedBatches,
                    totalItems, completedItems, failedItems, totalBytes, transferredBytes,
                    wifiOnly, chargingOnly, createdAt, updatedAt
                ) VALUES (
                    'sess1', 'Álbum Verano', 'UPLOAD', 'RUNNING', 3, 1,
                    250, 100, 0, 500000000, 200000000,
                    1, 1, 1700000010000, 1700000020000
                )
                """.trimIndent()
            )
            conn.createStatement().use { st ->
                st.executeQuery("SELECT title, status, totalBatches, chargingOnly FROM batch_sessions WHERE id = 'sess1'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Álbum Verano", rs.getString("title"))
                    assertEquals("RUNNING", rs.getString("status"))
                    assertEquals(3, rs.getInt("totalBatches"))
                    assertEquals(1, rs.getInt("chargingOnly"))
                }
            }
        }
    }

    @Test
    fun chainedMigration1To2To3PreservesFavoritesAsHeartAndMatchesV3Schema() {
        openInMemorySqlite().use { conn ->
            createV1Schema(conn)

            conn.exec(
                """
                INSERT INTO media_items (
                    id, localUri, mediaStoreId, fileName, mimeType, mediaType, sizeBytes,
                    width, height, durationMs, dateTaken, dateAdded, bucketName, sha256,
                    syncState, telegramMessageId, telegramFileId, telegramThumbFileId, telegramTopicId,
                    isChunked, chunkCount, localThumbPath, cachedCloudPath, isFavorite,
                    isTrashed, trashedAt, tagsCsv, metadataJson, lastError, verifiedAt
                ) VALUES (
                    'fav1', 'content://media/10', 10, 'FAV.jpg', 'image/jpeg', 'PHOTO', 2048,
                    800, 600, 0, 1690000000000, 1690000000000, 'Camera', NULL,
                    'LOCAL_ONLY', NULL, NULL, NULL, NULL,
                    0, 1, NULL, NULL, 1,
                    0, NULL, '', NULL, NULL, NULL
                ),
                (
                    'plain1', 'content://media/11', 11, 'PLAIN.jpg', 'image/jpeg', 'PHOTO', 1024,
                    800, 600, 0, 1690000001000, 1690000001000, 'Camera', NULL,
                    'LOCAL_ONLY', NULL, NULL, NULL, NULL,
                    0, 1, NULL, NULL, 0,
                    0, NULL, '', NULL, NULL, NULL
                )
                """.trimIndent()
            )

            val supportDb = conn.asSupportSQLiteDatabase()
            CistaDatabase.MIGRATION_1_2.migrate(supportDb)
            CistaDatabase.MIGRATION_2_3.migrate(supportDb)

            conn.createStatement().use { st ->
                st.executeQuery("SELECT id, dsiMark, localHdPreviewPath FROM media_items ORDER BY id ASC").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("fav1", rs.getString("id"))
                    assertEquals("HEART", rs.getString("dsiMark"))
                    assertNull(rs.getString("localHdPreviewPath"))

                    assertTrue(rs.next())
                    assertEquals("plain1", rs.getString("id"))
                    assertEquals("NONE", rs.getString("dsiMark"))
                    assertNull(rs.getString("localHdPreviewPath"))
                }
            }

            // Full Room TableInfo parity against exported 3.json also holds for v1 -> v2 -> v3!
            assertMatchesExportedRoomV3Schema(conn, loadExportedSchemaV3())
        }
    }

    @Test
    fun exportedRoomV3SchemaMatchesBothMigratedV2ToV3AndFreshV3Databases() {
        val schemaRoot = loadExportedSchemaV3()
        val databaseObj = schemaRoot["database"]!!.jsonObject
        assertEquals(3, databaseObj["version"]!!.jsonPrimitive.int)

        val entities = databaseObj["entities"]!!.jsonArray
        assertEquals(7, entities.size)

        // 1. Validate v2 -> v3 migrated database against 3.json using Room's exact TableInfo rules
        openInMemorySqlite().use { migratedConn ->
            createV2Schema(migratedConn)
            CistaDatabase.MIGRATION_2_3.migrate(migratedConn.asSupportSQLiteDatabase())
            assertMatchesExportedRoomV3Schema(migratedConn, schemaRoot)
        }

        // 2. Validate fresh v3 database built directly from 3.json DDL against 3.json
        openInMemorySqlite().use { freshConn ->
            entities.forEach { entityEl ->
                val entity = entityEl.jsonObject
                val tableName = entity["tableName"]!!.jsonPrimitive.content
                val createSql = entity["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", tableName)
                freshConn.exec(createSql)
                entity["indices"]!!.jsonArray.forEach { idxEl ->
                    val idxSql = idxEl.jsonObject["createSql"]!!.jsonPrimitive.content
                        .replace("\${TABLE_NAME}", tableName)
                    freshConn.exec(idxSql)
                }
            }
            assertMatchesExportedRoomV3Schema(freshConn, schemaRoot)
        }
    }

    @Test
    fun compositeIndicesAreUsedByHotGalleryAndDeviceAlbumQueries() {
        openInMemorySqlite().use { conn ->
            createV2Schema(conn)
            CistaDatabase.MIGRATION_2_3.migrate(conn.asSupportSQLiteDatabase())

            val activeGalleryPlan = conn.explainQueryPlan(
                "SELECT * FROM media_items WHERE isTrashed = 0 ORDER BY dateTaken DESC"
            )
            assertTrue(
                "Expected observeActiveMedia to use index_media_items_isTrashed_dateTaken, got:\n$activeGalleryPlan",
                activeGalleryPlan.contains("index_media_items_isTrashed_dateTaken")
            )
            assertFalse(
                "Expected observeActiveMedia to avoid TEMP B-TREE sort, got:\n$activeGalleryPlan",
                activeGalleryPlan.contains("USE TEMP B-TREE FOR ORDER BY")
            )

            val deviceAlbumsPlan = conn.explainQueryPlan(
                """
                SELECT bucketName,
                       COUNT(*) as itemCount,
                       SUM(CASE WHEN syncState IN ('BACKED_UP', 'CLOUD_ONLY') THEN 1 ELSE 0 END) as backedUpCount,
                       SUM(sizeBytes) as totalBytes,
                       (SELECT m2.id FROM media_items m2 WHERE m2.bucketName = media_items.bucketName AND m2.isTrashed = 0 ORDER BY m2.dateTaken DESC LIMIT 1) as coverMediaId
                FROM media_items
                WHERE isTrashed = 0
                GROUP BY bucketName
                ORDER BY itemCount DESC
                """.trimIndent()
            )
            assertTrue(
                "Expected observeDeviceAlbums to use index_media_items_isTrashed_bucketName_dateTaken, got:\n$deviceAlbumsPlan",
                deviceAlbumsPlan.contains("index_media_items_isTrashed_bucketName_dateTaken")
            )
        }
    }

    @Test
    fun virtualAlbumSummaryQueryHandlesEmptyTrashedDanglingAndMixedAlbums() {
        openInMemorySqlite().use { conn ->
            createV2Schema(conn)
            CistaDatabase.MIGRATION_2_3.migrate(conn.asSupportSQLiteDatabase())

            // Albums (ordered by createdAt DESC: a4, a3, a2, a1)
            conn.exec("INSERT INTO virtual_albums VALUES ('a1', 'Vacío', 1000)")
            conn.exec("INSERT INTO virtual_albums VALUES ('a2', 'Solo Papelera', 2000)")
            conn.exec("INSERT INTO virtual_albums VALUES ('a3', 'Referencias Huérfanas', 3000)")
            conn.exec("INSERT INTO virtual_albums VALUES ('a4', 'Mixto', 4000)")

            // Seed media items
            fun insertMedia(id: String, syncState: String, sizeBytes: Long, dateTaken: Long, isTrashed: Int) {
                conn.exec(
                    """
                    INSERT INTO media_items (
                        id, fileName, mimeType, mediaType, sizeBytes, width, height, durationMs,
                        dateTaken, dateAdded, bucketName, syncState, isChunked, chunkCount,
                        isFavorite, dsiMark, aiLabelsCsv, isTrashed, tagsCsv
                    ) VALUES (
                        '$id', '$id.jpg', 'image/jpeg', 'PHOTO', $sizeBytes, 100, 100, 0,
                        $dateTaken, $dateTaken, 'Camera', '$syncState', 0, 1,
                        0, 'NONE', '', $isTrashed, ''
                    )
                    """.trimIndent()
                )
            }

            insertMedia("m_trashed", "BACKED_UP", 9999, 9000, isTrashed = 1)
            insertMedia("m_local", "LOCAL_ONLY", 1000, 5000, isTrashed = 0)
            insertMedia("m_backed", "BACKED_UP", 2000, 7000, isTrashed = 0)
            insertMedia("m_cloud", "CLOUD_ONLY", 3000, 6000, isTrashed = 0)
            insertMedia("m_queued", "QUEUED", 4000, 6500, isTrashed = 0)

            // a2 -> only trashed item
            conn.exec("INSERT INTO album_media_cross_ref VALUES ('a2', 'm_trashed')")
            // a3 -> dangling deleted mediaId
            conn.exec("INSERT INTO album_media_cross_ref VALUES ('a3', 'm_deleted_missing')")
            // a4 -> 4 active items (2 backed up: m_backed + m_cloud) + 1 trashed item (newest dateTaken, MUST be excluded!)
            conn.exec("INSERT INTO album_media_cross_ref VALUES ('a4', 'm_local')")
            conn.exec("INSERT INTO album_media_cross_ref VALUES ('a4', 'm_backed')")
            conn.exec("INSERT INTO album_media_cross_ref VALUES ('a4', 'm_cloud')")
            conn.exec("INSERT INTO album_media_cross_ref VALUES ('a4', 'm_queued')")
            conn.exec("INSERT INTO album_media_cross_ref VALUES ('a4', 'm_trashed')")

            val sql = """
                SELECT va.id AS albumId,
                       va.name AS name,
                       va.createdAt AS createdAt,
                       COUNT(m.id) AS itemCount,
                       COALESCE(SUM(CASE WHEN m.syncState IN ('BACKED_UP', 'CLOUD_ONLY') THEN 1 ELSE 0 END), 0) AS backedUpCount,
                       COALESCE(SUM(m.sizeBytes), 0) AS totalBytes,
                       (
                           SELECT m2.id
                           FROM album_media_cross_ref ref2
                           INNER JOIN media_items m2 ON m2.id = ref2.mediaId
                           WHERE ref2.albumId = va.id AND m2.isTrashed = 0
                           ORDER BY m2.dateTaken DESC, m2.id DESC
                           LIMIT 1
                       ) AS coverMediaId
                FROM virtual_albums va
                LEFT JOIN album_media_cross_ref ref ON ref.albumId = va.id
                LEFT JOIN media_items m ON m.id = ref.mediaId AND m.isTrashed = 0
                GROUP BY va.id, va.name, va.createdAt
                ORDER BY va.createdAt DESC
            """.trimIndent()

            data class Row(
                val id: String,
                val name: String,
                val itemCount: Int,
                val backedUpCount: Int,
                val totalBytes: Long,
                val coverMediaId: String?
            )

            val rows = mutableListOf<Row>()
            conn.createStatement().use { st ->
                st.executeQuery(sql).use { rs ->
                    while (rs.next()) {
                        rows += Row(
                            id = rs.getString("albumId"),
                            name = rs.getString("name"),
                            itemCount = rs.getInt("itemCount"),
                            backedUpCount = rs.getInt("backedUpCount"),
                            totalBytes = rs.getLong("totalBytes"),
                            coverMediaId = rs.getString("coverMediaId")
                        )
                    }
                }
            }

            assertEquals(4, rows.size)
            // Ordered by createdAt DESC: a4, a3, a2, a1
            assertEquals(Row("a4", "Mixto", 4, 2, 10_000L, "m_backed"), rows[0])
            assertEquals(Row("a3", "Referencias Huérfanas", 0, 0, 0L, null), rows[1])
            assertEquals(Row("a2", "Solo Papelera", 0, 0, 0L, null), rows[2])
            assertEquals(Row("a1", "Vacío", 0, 0, 0L, null), rows[3])
        }
    }

    @Test
    fun typeConvertersRoundTripAllEnumsAndFallbackSafely() {
        val converters = CistaTypeConverters()

        MediaType.entries.forEach { assertEquals(it, converters.toMediaType(converters.fromMediaType(it))) }
        SyncState.entries.forEach { assertEquals(it, converters.toSyncState(converters.fromSyncState(it))) }
        DsiMark.entries.forEach { assertEquals(it, converters.toDsiMark(converters.fromDsiMark(it))) }
        BatchDirection.entries.forEach { assertEquals(it, converters.toBatchDirection(converters.fromBatchDirection(it))) }
        BatchSortOrder.entries.forEach { assertEquals(it, converters.toBatchSortOrder(converters.fromBatchSortOrder(it))) }
        BatchStatus.entries.forEach { assertEquals(it, converters.toBatchStatus(converters.fromBatchStatus(it))) }
        BatchSessionStatus.entries.forEach {
            assertEquals(it, converters.toBatchSessionStatus(converters.fromBatchSessionStatus(it)))
        }

        assertEquals(DsiMark.NONE, converters.toDsiMark("UNKNOWN_MARK"))
        assertEquals(BatchSessionStatus.PAUSED, converters.toBatchSessionStatus("UNKNOWN_SESSION_STATUS"))
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun openInMemorySqlite(): Connection = DriverManager.getConnection("jdbc:sqlite::memory:")

    private fun Connection.exec(sql: String) {
        createStatement().use { it.execute(sql) }
    }

    private fun Connection.explainQueryPlan(query: String): String {
        val sb = StringBuilder()
        createStatement().use { st ->
            st.executeQuery("EXPLAIN QUERY PLAN $query").use { rs ->
                while (rs.next()) {
                    sb.appendLine(rs.getString("detail"))
                }
            }
        }
        return sb.toString()
    }

    private fun Connection.asSupportSQLiteDatabase(): SupportSQLiteDatabase {
        val conn = this
        return Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            when (method.name) {
                "execSQL" -> {
                    val sql = args[0] as String
                    if (args.size == 1) {
                        conn.exec(sql)
                    } else {
                        val bindArgs = args[1] as Array<*>
                        conn.prepareStatement(sql).use { ps ->
                            bindArgs.forEachIndexed { idx, value -> ps.setObject(idx + 1, value) }
                            ps.executeUpdate()
                        }
                    }
                    null
                }
                "isOpen" -> !conn.isClosed
                "toString" -> "JdbcSupportSQLiteDatabase"
                else -> throw UnsupportedOperationException("Unexpected SupportSQLiteDatabase method: ${method.name}")
            }
        } as SupportSQLiteDatabase
    }

    private fun loadExportedSchemaV3(): JsonObject {
        val candidates = listOf(
            File("schemas/com.cista.app.data.local.CistaDatabase/3.json"),
            File("app/schemas/com.cista.app.data.local.CistaDatabase/3.json")
        )
        val schemaFile = candidates.firstOrNull { it.isFile }
        assertNotNull(
            "Expected KSP-exported Room schema 3.json in one of: ${candidates.map { it.absolutePath }}",
            schemaFile
        )
        return Json.parseToJsonElement(schemaFile!!.readText()).jsonObject
    }

    private data class SqliteColumnInfo(
        val name: String,
        val type: String,
        val notNull: Boolean,
        val defaultValue: String?,
        val primaryKeyPosition: Int
    )

    private data class SqliteIndexInfo(
        val name: String,
        val unique: Boolean,
        val columns: List<String>,
        val orders: List<String>
    )

    /**
     * Enforces Room 2.6.1's exact TableInfo.Column & TableInfo.Index validation contract
     * against live SQLite PRAGMA metadata for every entity exported in 3.json.
     */
    private fun assertMatchesExportedRoomV3Schema(conn: Connection, schemaRoot: JsonObject) {
        val entities: JsonArray = schemaRoot["database"]!!.jsonObject["entities"]!!.jsonArray
        for (entityEl in entities) {
            val entity = entityEl.jsonObject
            val tableName = entity["tableName"]!!.jsonPrimitive.content

            // 1. Validate columns via PRAGMA table_info
            val actualCols = linkedMapOf<String, SqliteColumnInfo>()
            conn.createStatement().use { st ->
                st.executeQuery("PRAGMA table_info(`$tableName`)").use { rs ->
                    while (rs.next()) {
                        val name = rs.getString("name")
                        actualCols[name] = SqliteColumnInfo(
                            name = name,
                            type = rs.getString("type").uppercase(),
                            notNull = rs.getInt("notnull") != 0,
                            defaultValue = rs.getString("dflt_value"),
                            primaryKeyPosition = rs.getInt("pk")
                        )
                    }
                }
            }

            val pkNames = entity["primaryKey"]!!.jsonObject["columnNames"]!!.jsonArray
                .map { it.jsonPrimitive.content }
            val expectedFields = entity["fields"]!!.jsonArray
            assertEquals("Column count mismatch on `$tableName`", expectedFields.size, actualCols.size)

            for (fieldEl in expectedFields) {
                val field = fieldEl.jsonObject
                val colName = field["columnName"]!!.jsonPrimitive.content
                val expectedAffinity = field["affinity"]!!.jsonPrimitive.content.uppercase()
                val expectedNotNull = field["notNull"]!!.jsonPrimitive.boolean
                val expectedDefault = field["defaultValue"]?.jsonPrimitive?.contentOrNull
                val expectedPkPos = pkNames.indexOf(colName).let { if (it >= 0) it + 1 else 0 }

                val actual = actualCols[colName]
                assertNotNull("Missing column `$tableName`.`$colName`", actual)
                assertEquals("Affinity mismatch on `$tableName`.`$colName`", expectedAffinity, actual!!.type)
                assertEquals("notNull mismatch on `$tableName`.`$colName`", expectedNotNull, actual.notNull)
                assertEquals("PK pos mismatch on `$tableName`.`$colName`", expectedPkPos, actual.primaryKeyPosition)

                // Room 2.6.1 TableInfo$Column.equals(CREATED_FROM_ENTITY vs CREATED_FROM_DATABASE):
                // skips default check when entity omits defaultValue; strictly enforces equality when specified.
                if (expectedDefault != null) {
                    assertTrue(
                        "Default mismatch on `$tableName`.`$colName`: expected='$expectedDefault', actual='${actual.defaultValue}'",
                        roomDefaultValueEquals(expectedDefault, actual.defaultValue)
                    )
                }
            }

            // 2. Validate indices via PRAGMA index_list + PRAGMA index_xinfo
            val actualIndices = mutableListOf<SqliteIndexInfo>()
            conn.createStatement().use { st ->
                st.executeQuery("PRAGMA index_list(`$tableName`)").use { rs ->
                    while (rs.next()) {
                        val origin = rs.getString("origin")
                        if (origin != "c") continue // skip SQLite autoindices for PK
                        val idxName = rs.getString("name")
                        val unique = rs.getInt("unique") == 1
                        val cols = mutableListOf<Pair<Int, Pair<String, String>>>()
                        conn.createStatement().use { st2 ->
                            st2.executeQuery("PRAGMA index_xinfo(`$idxName`)").use { xrs ->
                                while (xrs.next()) {
                                    val seqno = xrs.getInt("seqno")
                                    val col = xrs.getString("name") ?: continue
                                    val order = if (xrs.getInt("desc") == 1) "DESC" else "ASC"
                                    cols += seqno to (col to order)
                                }
                            }
                        }
                        val sorted = cols.sortedBy { it.first }
                        actualIndices += SqliteIndexInfo(
                            name = idxName,
                            unique = unique,
                            columns = sorted.map { it.second.first },
                            orders = sorted.map { it.second.second }
                        )
                    }
                }
            }

            val expectedIndices = entity["indices"]!!.jsonArray
            assertEquals("Index count mismatch on `$tableName`", expectedIndices.size, actualIndices.size)

            for (idxEl in expectedIndices) {
                val idx = idxEl.jsonObject
                val idxName = idx["name"]!!.jsonPrimitive.content
                val expectedUnique = idx["unique"]!!.jsonPrimitive.boolean
                val expectedCols = idx["columnNames"]!!.jsonArray.map { it.jsonPrimitive.content }
                val expectedOrders = idx["orders"]?.jsonArray?.map { it.jsonPrimitive.content }
                    ?.ifEmpty { expectedCols.map { "ASC" } }
                    ?: expectedCols.map { "ASC" }

                val actualIdx = actualIndices.firstOrNull { it.name == idxName }
                assertNotNull("Missing index `$idxName` on `$tableName` (found: ${actualIndices.map { it.name }})", actualIdx)
                assertEquals("Unique flag mismatch on `$idxName`", expectedUnique, actualIdx!!.unique)
                assertEquals("Index columns mismatch on `$idxName`", expectedCols, actualIdx.columns)
                assertEquals("Index orders mismatch on `$idxName`", expectedOrders, actualIdx.orders)
            }
        }
    }

    private fun roomDefaultValueEquals(current: String, other: String?): Boolean {
        if (other == null) return false
        if (current == other) return true
        fun stripParens(s: String): String {
            val trimmed = s.trim()
            return if (trimmed.startsWith("(") && trimmed.endsWith(")")) {
                trimmed.substring(1, trimmed.length - 1).trim()
            } else {
                trimmed
            }
        }
        return stripParens(current) == stripParens(other)
    }

    private fun createV1Schema(conn: Connection) {
        conn.exec(
            "CREATE TABLE IF NOT EXISTS `media_items` (`id` TEXT NOT NULL, `localUri` TEXT, `mediaStoreId` INTEGER, `fileName` TEXT NOT NULL, `mimeType` TEXT NOT NULL, `mediaType` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, `width` INTEGER NOT NULL, `height` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `dateTaken` INTEGER NOT NULL, `dateAdded` INTEGER NOT NULL, `bucketName` TEXT NOT NULL, `sha256` TEXT, `syncState` TEXT NOT NULL, `telegramMessageId` INTEGER, `telegramFileId` TEXT, `telegramThumbFileId` TEXT, `telegramTopicId` INTEGER, `isChunked` INTEGER NOT NULL, `chunkCount` INTEGER NOT NULL, `localThumbPath` TEXT, `cachedCloudPath` TEXT, `isFavorite` INTEGER NOT NULL, `isTrashed` INTEGER NOT NULL, `trashedAt` INTEGER, `tagsCsv` TEXT NOT NULL, `metadataJson` TEXT, `lastError` TEXT, `verifiedAt` INTEGER, PRIMARY KEY(`id`))"
        )
        conn.exec("CREATE INDEX IF NOT EXISTS `index_media_items_sha256` ON `media_items` (`sha256`)")
        conn.exec("CREATE INDEX IF NOT EXISTS `index_media_items_localUri` ON `media_items` (`localUri`)")
        conn.exec("CREATE INDEX IF NOT EXISTS `index_media_items_syncState` ON `media_items` (`syncState`)")
        conn.exec("CREATE INDEX IF NOT EXISTS `index_media_items_bucketName` ON `media_items` (`bucketName`)")
        conn.exec("CREATE INDEX IF NOT EXISTS `index_media_items_dateTaken` ON `media_items` (`dateTaken`)")
        conn.exec("CREATE INDEX IF NOT EXISTS `index_media_items_isTrashed` ON `media_items` (`isTrashed`)")
        conn.exec(
            "CREATE TABLE IF NOT EXISTS `telegram_chunks` (`mediaId` TEXT NOT NULL, `partIndex` INTEGER NOT NULL, `totalParts` INTEGER NOT NULL, `fileId` TEXT NOT NULL, `messageId` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `partSha256` TEXT NOT NULL, PRIMARY KEY(`mediaId`, `partIndex`))"
        )
        conn.exec("CREATE INDEX IF NOT EXISTS `index_telegram_chunks_mediaId` ON `telegram_chunks` (`mediaId`)")
        conn.exec("CREATE TABLE IF NOT EXISTS `virtual_albums` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        conn.exec("CREATE TABLE IF NOT EXISTS `album_media_cross_ref` (`albumId` TEXT NOT NULL, `mediaId` TEXT NOT NULL, PRIMARY KEY(`albumId`, `mediaId`))")
        conn.exec("CREATE INDEX IF NOT EXISTS `index_album_media_cross_ref_mediaId` ON `album_media_cross_ref` (`mediaId`)")
        conn.exec(
            "CREATE TABLE IF NOT EXISTS `batch_jobs` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `direction` TEXT NOT NULL, `status` TEXT NOT NULL, `sortOrder` TEXT NOT NULL, `wifiOnly` INTEGER NOT NULL, `maxFiles` INTEGER NOT NULL, `maxTotalBytes` INTEGER NOT NULL, `totalItems` INTEGER NOT NULL, `completedItems` INTEGER NOT NULL, `failedItems` INTEGER NOT NULL, `totalBytes` INTEGER NOT NULL, `transferredBytes` INTEGER NOT NULL, `currentFileName` TEXT, `currentFileProgress` REAL NOT NULL, `statusMessage` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
        )
        conn.exec(
            "CREATE TABLE IF NOT EXISTS `batch_job_items` (`jobId` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, `state` TEXT NOT NULL, `errorMessage` TEXT, PRIMARY KEY(`jobId`, `mediaId`))"
        )
        conn.exec("CREATE INDEX IF NOT EXISTS `index_batch_job_items_jobId_orderIndex` ON `batch_job_items` (`jobId`, `orderIndex`)")
    }

    private fun createV2Schema(conn: Connection) {
        // Exact v1.1.0 Room v2 DDL verbatim from CistaDatabase_Impl.createAllTables
        conn.exec(
            "CREATE TABLE IF NOT EXISTS `media_items` (`id` TEXT NOT NULL, `localUri` TEXT, `mediaStoreId` INTEGER, `fileName` TEXT NOT NULL, `mimeType` TEXT NOT NULL, `mediaType` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, `width` INTEGER NOT NULL, `height` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `dateTaken` INTEGER NOT NULL, `dateAdded` INTEGER NOT NULL, `bucketName` TEXT NOT NULL, `sha256` TEXT, `syncState` TEXT NOT NULL, `telegramMessageId` INTEGER, `telegramFileId` TEXT, `telegramThumbFileId` TEXT, `telegramTopicId` INTEGER, `isChunked` INTEGER NOT NULL, `chunkCount` INTEGER NOT NULL, `localThumbPath` TEXT, `cachedCloudPath` TEXT, `isFavorite` INTEGER NOT NULL, `dsiMark` TEXT NOT NULL, `dominantColor` TEXT, `aiLabelsCsv` TEXT NOT NULL, `analyzedAt` INTEGER, `isTrashed` INTEGER NOT NULL, `trashedAt` INTEGER, `tagsCsv` TEXT NOT NULL, `metadataJson` TEXT, `lastError` TEXT, `verifiedAt` INTEGER, PRIMARY KEY(`id`))"
        )
        conn.exec("CREATE INDEX IF NOT EXISTS `index_media_items_sha256` ON `media_items` (`sha256`)")
        conn.exec("CREATE INDEX IF NOT EXISTS `index_media_items_localUri` ON `media_items` (`localUri`)")
        conn.exec("CREATE INDEX IF NOT EXISTS `index_media_items_syncState` ON `media_items` (`syncState`)")
        conn.exec("CREATE INDEX IF NOT EXISTS `index_media_items_bucketName` ON `media_items` (`bucketName`)")
        conn.exec("CREATE INDEX IF NOT EXISTS `index_media_items_dateTaken` ON `media_items` (`dateTaken`)")
        conn.exec("CREATE INDEX IF NOT EXISTS `index_media_items_isTrashed` ON `media_items` (`isTrashed`)")
        conn.exec("CREATE INDEX IF NOT EXISTS `index_media_items_dsiMark` ON `media_items` (`dsiMark`)")
        conn.exec("CREATE INDEX IF NOT EXISTS `index_media_items_dominantColor` ON `media_items` (`dominantColor`)")
        conn.exec(
            "CREATE TABLE IF NOT EXISTS `telegram_chunks` (`mediaId` TEXT NOT NULL, `partIndex` INTEGER NOT NULL, `totalParts` INTEGER NOT NULL, `fileId` TEXT NOT NULL, `messageId` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `partSha256` TEXT NOT NULL, PRIMARY KEY(`mediaId`, `partIndex`))"
        )
        conn.exec("CREATE INDEX IF NOT EXISTS `index_telegram_chunks_mediaId` ON `telegram_chunks` (`mediaId`)")
        conn.exec("CREATE TABLE IF NOT EXISTS `virtual_albums` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        conn.exec("CREATE TABLE IF NOT EXISTS `album_media_cross_ref` (`albumId` TEXT NOT NULL, `mediaId` TEXT NOT NULL, PRIMARY KEY(`albumId`, `mediaId`))")
        conn.exec("CREATE INDEX IF NOT EXISTS `index_album_media_cross_ref_mediaId` ON `album_media_cross_ref` (`mediaId`)")
        conn.exec(
            "CREATE TABLE IF NOT EXISTS `batch_jobs` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `direction` TEXT NOT NULL, `status` TEXT NOT NULL, `sortOrder` TEXT NOT NULL, `wifiOnly` INTEGER NOT NULL, `maxFiles` INTEGER NOT NULL, `maxTotalBytes` INTEGER NOT NULL, `totalItems` INTEGER NOT NULL, `completedItems` INTEGER NOT NULL, `failedItems` INTEGER NOT NULL, `totalBytes` INTEGER NOT NULL, `transferredBytes` INTEGER NOT NULL, `currentFileName` TEXT, `currentFileProgress` REAL NOT NULL, `statusMessage` TEXT, `isAutoScheduled` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
        )
        conn.exec(
            "CREATE TABLE IF NOT EXISTS `batch_job_items` (`jobId` TEXT NOT NULL, `mediaId` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, `state` TEXT NOT NULL, `errorMessage` TEXT, PRIMARY KEY(`jobId`, `mediaId`))"
        )
        conn.exec("CREATE INDEX IF NOT EXISTS `index_batch_job_items_jobId_orderIndex` ON `batch_job_items` (`jobId`, `orderIndex`)")
    }
}
