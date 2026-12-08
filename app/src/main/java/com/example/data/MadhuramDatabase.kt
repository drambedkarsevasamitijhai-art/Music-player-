package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [SongEntity::class, PlaylistEntity::class, PlaylistSongCrossRef::class],
    version = 1,
    exportSchema = false
)
abstract class MadhuramDatabase : RoomDatabase() {
    abstract fun dao(): MadhuramDao

    companion object {
        @Volatile
        private var INSTANCE: MadhuramDatabase? = null

        fun getInstance(context: Context): MadhuramDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MadhuramDatabase::class.java,
                    "madhuram_music.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
