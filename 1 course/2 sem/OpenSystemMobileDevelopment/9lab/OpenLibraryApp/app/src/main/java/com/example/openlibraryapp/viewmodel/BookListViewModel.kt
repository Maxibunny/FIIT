package com.example.gutendexbooksapp.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.gutendexbooksapp.data.repository.BooksRepository
import com.example.gutendexbooksapp.ui.state.BookListUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BookListViewModel(
    private val repository: BooksRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookListUiState())
    val uiState: StateFlow<BookListUiState> = _uiState.asStateFlow()

    init {
        loadSavedBooks()
    }

    fun loadSavedBooks() {
        viewModelScope.launch {
            _uiState.value = BookListUiState(isLoading = true)
            try {
                val (books, source) = repository.getSavedBooks()
                _uiState.value = BookListUiState(
                    books = books,
                    dataSource = source
                )
            } catch (e: Exception) {
                _uiState.value = BookListUiState(error = e.toString())
            }
        }
    }

    fun searchBooks(query: String) {
        if (query.isBlank()) {
            _uiState.value = BookListUiState(
                error = "Enter a search query",
                dataSource = _uiState.value.dataSource
            )
            return
        }

        viewModelScope.launch {
            _uiState.value = BookListUiState(isLoading = true)
            try {
                val (books, source) = repository.searchBooks(query)
                _uiState.value = BookListUiState(
                    books = books,
                    dataSource = source
                )
            } catch (e: Exception) {
                _uiState.value = BookListUiState(error = e.toString())
            }
        }
    }
}