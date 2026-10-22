package com.example.gutendexbooksapp.data.repository

import com.example.gutendexbooksapp.data.remote.RetrofitInstance

class BooksRepository {

    suspend fun searchBooks(query: String) =
        RetrofitInstance.api.searchBooks(query)

    suspend fun getBookDetails(id: String) =
        RetrofitInstance.api.getBookDetails(id)
}