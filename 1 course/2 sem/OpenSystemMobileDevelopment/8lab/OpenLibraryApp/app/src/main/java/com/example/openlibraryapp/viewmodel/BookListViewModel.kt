package com.example.gutendexbooksapp.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gutendexbooksapp.data.repository.BooksRepository
import com.example.gutendexbooksapp.ui.state.BookListUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BookListViewModel : ViewModel() {

    private val repository = BooksRepository()

    private val _uiState = MutableStateFlow(BookListUiState())
    val uiState: StateFlow<BookListUiState> = _uiState.asStateFlow()

    fun searchBooks(query: String) {
        if (query.isBlank()) {
            _uiState.value = BookListUiState(
                error = "Enter a search query"
            )
            return
        }

        viewModelScope.launch {
            _uiState.value = BookListUiState(isLoading = true)
            try {
                val response = repository.searchBooks(query)
                _uiState.value = BookListUiState(books = response.docs)
            } catch (e: Exception) {
                e.printStackTrace()
                _uiState.value = BookListUiState(error = e.toString())
            }
        }
    }
}