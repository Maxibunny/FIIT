package com.example.gutendexbooksapp.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gutendexbooksapp.data.repository.BooksRepository
import com.example.gutendexbooksapp.ui.state.BookDetailsUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BookDetailsViewModel(
    private val repository: BooksRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookDetailsUiState())
    val uiState: StateFlow<BookDetailsUiState> = _uiState.asStateFlow()

    fun loadBook(id: String) {
        viewModelScope.launch {
            _uiState.value = BookDetailsUiState(isLoading = true)
            try {
                val (book, source) = repository.getBookDetails(id)
                _uiState.value = BookDetailsUiState(
                    book = book,
                    dataSource = source
                )
            } catch (e: Exception) {
                _uiState.value = BookDetailsUiState(error = e.toString())
            }
        }
    }
}