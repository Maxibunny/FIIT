package com.example.gutendexbooksapp.data.remote

import com.example.gutendexbooksapp.data.model.BookDetailsDto
import com.example.gutendexbooksapp.data.model.BookSearchResponseDto
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface OpenLibraryApi {

    @GET("search.json")
    suspend fun searchBooks(
        @Query("q") query: String
    ): BookSearchResponseDto

    @GET("works/{id}.json")
    suspend fun getBookDetails(
        @Path("id") id: String
    ): BookDetailsDto
}