package com.cista.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MediaItemEntity::class,
        TelegramChunkEntity::class,
        VirtualAlbumEntity::class,
        AlbumMediaCrossRef::class,
        BatchJobEntity::class,
        BatchJobItemEntity::class,
        BatchSessionEntity::class
    ],
    version = 3,
    exportSchema = true
)
@TypeConverters(CistaTypeConverters::class)
abstract class CistaDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun chunkDao(): ChunkDao
    abstract fun albumDao(): AlbumDao
    abstract fun batchDao(): BatchDao
    abstract fun batchSessionDao(): BatchSessionDao

    companion object {
        /**
         * Preserves all v1.0.0 user backups, albums, and batches when upgrading to v1.1.0.
         * Automatically migrates existing favorites to Nintendo DSi HEART mark.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media_items ADD COLUMN dsiMark TEXT NOT NULL DEFAULT 'NONE'")
                db.execSQL("ALTER TABLE media_items ADD COLUMN dominantColor TEXT")
                db.execSQL("ALTER TABLE media_items ADD COLUMN aiLabelsCsv TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE media_items ADD COLUMN analyzedAt INTEGER")
                db.execSQL("UPDATE media_items SET dsiMark = 'HEART' WHERE isFavorite = 1")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_items_dsiMark ON media_items(dsiMark)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_items_dominantColor ON media_items(dominantColor)")

                db.execSQL("ALTER TABLE batch_jobs ADD COLUMN isAutoScheduled INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * Preserves all v1.1.0 media, albums, chunks, and batches when upgrading to v1.2.0.
         * Adds local HD WebP preview paths, composite gallery/album indices, multi-batch session
         * linkage on batch_jobs, and the batch_sessions aggregate table.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. media_items: HD local WebP preview path + composite indices for active gallery & album covers
                db.execSQL("ALTER TABLE `media_items` ADD COLUMN `localHdPreviewPath` TEXT")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_media_items_isTrashed_dateTaken` " +
                        "ON `media_items` (`isTrashed`, `dateTaken`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_media_items_isTrashed_bucketName_dateTaken` " +
                        "ON `media_items` (`isTrashed`, `bucketName`, `dateTaken`)"
                )

                // 2. batch_jobs: multi-batch session linkage & charging constraint
                db.execSQL("ALTER TABLE `batch_jobs` ADD COLUMN `sessionId` TEXT")
                db.execSQL("ALTER TABLE `batch_jobs` ADD COLUMN `batchIndex` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `batch_jobs` ADD COLUMN `totalBatchesInSession` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `batch_jobs` ADD COLUMN `chargingOnly` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_batch_jobs_sessionId_batchIndex` " +
                        "ON `batch_jobs` (`sessionId`, `batchIndex`)"
                )

                // 3. batch_sessions: aggregate full-album multi-batch upload/download session tracking
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `batch_sessions` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `direction` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `totalBatches` INTEGER NOT NULL,
                        `completedBatches` INTEGER NOT NULL,
                        `totalItems` INTEGER NOT NULL,
                        `completedItems` INTEGER NOT NULL,
                        `failedItems` INTEGER NOT NULL,
                        `totalBytes` INTEGER NOT NULL,
                        `transferredBytes` INTEGER NOT NULL,
                        `wifiOnly` INTEGER NOT NULL,
                        `chargingOnly` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_batch_sessions_status_updatedAt` " +
                        "ON `batch_sessions` (`status`, `updatedAt`)"
                )
            }
        }

        fun build(context: Context): CistaDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                CistaDatabase::class.java,
                "cista_gallery.db"
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
        }
    }
}
