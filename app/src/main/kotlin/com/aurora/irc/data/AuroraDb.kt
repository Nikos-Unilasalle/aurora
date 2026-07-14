package com.aurora.irc.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [MessageEntity::class], version = 1, exportSchema = false)
abstract class AuroraDb : RoomDatabase() {

    abstract fun messages(): MessageDao

    companion object {
        @Volatile private var instance: AuroraDb? = null

        fun get(context: Context): AuroraDb =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AuroraDb::class.java,
                    "aurora.db",
                ).build().also { instance = it }
            }
    }
}
