package com.example.gutendexbooksapp.ui.state

import com.example.gutendexbooksapp.data.model.BookDetailsDto

data class BookDetailsUiState(
    val isLoading: Boolean = false,
    val book: BookDetailsDto? = null,
    val error: String? = null,
    val dataSource: String = ""
)