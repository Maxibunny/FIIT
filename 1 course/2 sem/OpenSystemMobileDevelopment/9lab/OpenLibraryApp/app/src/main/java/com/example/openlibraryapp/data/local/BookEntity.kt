package com.example.gutendexbooksapp.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

// модель таблицы

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey
    val key: String,
    val title: String,
    val authors: String,
    val coverId: Int?,
    val description: String? = null,
    val isSavedLocally: Boolean = true
)