package com.aurora.irc.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [MessageEntity::class, MessageFts::class, FavoriteChannel::class],
    version = 4,
    exportSchema = false,
)
abstract class AuroraDb : RoomDatabase() {

    abstract fun messages(): MessageDao
    abstract fun favorites(): FavoriteDao

    companion object {
        @Volatile private var instance: AuroraDb? = null

        fun get(context: Context): AuroraDb =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AuroraDb::class.java,
                    "aurora.db",
                )
                    // Pre-1.0: schema changes rebuild the DB (history is a cache).
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
