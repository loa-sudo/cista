package com.cista.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        MediaItemEntity::class,
        TelegramChunkEntity::class,
        VirtualAlbumEntity::class,
        AlbumMediaCrossRef::class,
        BatchJobEntity::class,
        BatchJobItemEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(CistaTypeConverters::class)
abstract class CistaDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun chunkDao(): ChunkDao
    abstract fun albumDao(): AlbumDao
    abstract fun batchDao(): BatchDao

    companion object {
        fun build(context: Context): CistaDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                CistaDatabase::class.java,
                "cista_gallery.db"
            ).fallbackToDestructiveMigration().build()
        }
    }
}
