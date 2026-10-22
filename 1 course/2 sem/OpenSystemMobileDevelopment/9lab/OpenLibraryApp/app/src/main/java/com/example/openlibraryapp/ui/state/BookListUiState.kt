package com.example.gutendexbooksapp.ui.state

import com.example.gutendexbooksapp.data.model.BookDto

data class BookListUiState(
    val isLoading: Boolean = false,
    val books: List<BookDto> = emptyList(),
    val error: String? = null,
    val dataSource: String = ""
)