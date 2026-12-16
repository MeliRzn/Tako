package com.tako.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [CommunityDraftEntity::class], version = 1, exportSchema = false)
abstract class TakoDatabase : RoomDatabase() {
    abstract fun communityDraftDao(): CommunityDraftDao

    companion object {
        @Volatile
        private var instance: TakoDatabase? = null

        fun getInstance(context: Context): TakoDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                TakoDatabase::class.java,
                "tako-local.db"
            ).build().also { instance = it }
        }
    }
}
