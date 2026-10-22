package com.example.gutendexbooksapp.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.gutendexbooksapp.data.repository.BooksRepository

class BookDetailsViewModelFactory(
    private val repository: BooksRepository
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return BookDetailsViewModel(repository) as T
    }
}