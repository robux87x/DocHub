package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [DocEntity::class], version = 1, exportSchema = false)
abstract class DocDatabase : RoomDatabase() {
    abstract fun docDao(): DocDao

    companion object {
        @Volatile
        private var INSTANCE: DocDatabase? = null

        fun getInstance(context: Context): DocDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DocDatabase::class.java,
                    "dochub_library.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
