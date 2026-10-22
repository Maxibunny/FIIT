package com.example.todolistapp

data class TodoItem(
    val id: Int,
    val title: String,
    val description: String,
    val isDone: Boolean
)