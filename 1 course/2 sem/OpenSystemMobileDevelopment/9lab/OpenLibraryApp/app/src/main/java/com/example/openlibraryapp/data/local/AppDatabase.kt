package com.example.gutendexbooksapp.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

// БД

@Database(
    entities = [BookEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
}