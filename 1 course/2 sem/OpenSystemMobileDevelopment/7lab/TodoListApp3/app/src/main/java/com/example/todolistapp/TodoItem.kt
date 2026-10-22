package com.example.todolistapp

import androidx.room.Entity
import androidx.room.PrimaryKey
// Entity Room. Она описывает таблицу todo_items.
@Entity(tableName = "todo_items")
data class TodoItem(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val title: String,
    val description: String,
    val isDone: Boolean = false
)