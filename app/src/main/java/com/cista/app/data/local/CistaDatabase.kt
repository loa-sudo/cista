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
        BatchJobItemEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(CistaTypeConverters::class)
abstract class CistaDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun chunkDao(): ChunkDao
    abstract fun albumDao(): AlbumDao
    abstract fun batchDao(): BatchDao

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

        fun build(context: Context): CistaDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                CistaDatabase::class.java,
                "cista_gallery.db"
            )
                .addMigrations(MIGRATION_1_2)
                .build()
        }
    }
}
