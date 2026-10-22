package com.example.gutendexbooksapp.data.model

data class BookDto(
    val key: String,
    val title: String,
    val author_name: List<String>? = null,
    val cover_i: Int? = null,
    val isSavedLocally: Boolean = false
)