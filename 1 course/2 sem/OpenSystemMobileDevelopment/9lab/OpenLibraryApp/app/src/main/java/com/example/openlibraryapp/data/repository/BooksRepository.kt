package com.example.gutendexbooksapp.data.repository

import com.example.gutendexbooksapp.data.local.BookDao
import com.example.gutendexbooksapp.data.local.BookEntity
import com.example.gutendexbooksapp.data.model.BookDetailsDto
import com.example.gutendexbooksapp.data.model.BookDto
import com.example.gutendexbooksapp.data.remote.RetrofitInstance

// Отвечает за:
// получение данных из API
// получение данных из Room
// выбор источника:
//      интернет → API
//      нет интернета → Room

class BooksRepository(
    private val bookDao: BookDao
) {

    suspend fun getSavedBooks(): Pair<List<BookDto>, String> {
        val books = bookDao.getAllBooks().map {
            BookDto(
                key = it.key,
                title = it.title,
                author_name = if (it.authors.isBlank()) emptyList() else listOf(it.authors),
                cover_i = it.coverId,
                isSavedLocally = it.isSavedLocally
            )
        }
        return books to "Local database"
    }

    suspend fun searchBooks(query: String): Pair<List<BookDto>, String> {
        return try {
            val remoteBooks = RetrofitInstance.api.searchBooks(query).docs

            bookDao.clearBooks()

            val entities = remoteBooks.map {
                BookEntity(
                    key = it.key,
                    title = it.title,
                    authors = it.author_name?.joinToString(", ") ?: "",
                    coverId = it.cover_i,
                    description = null,
                    isSavedLocally = true
                )
            }

            bookDao.insertBooks(entities)

            val books = remoteBooks.map {
                it.copy(isSavedLocally = true)
            }

            books to "API"
        } catch (e: Exception) {
            getSavedBooks()
        }
    }

    suspend fun getBookDetails(id: String): Pair<BookDetailsDto, String> {
        return try {
            val remoteBook = RetrofitInstance.api.getBookDetails(id)

            val key = "/works/$id"
            val localBook = bookDao.getBookByKey(key)

            val descriptionText = when (val desc = remoteBook.description) {
                is String -> desc
                is Map<*, *> -> desc["value"]?.toString()
                else -> null
            }

            val entity = BookEntity(
                key = key,
                title = remoteBook.title,
                authors = localBook?.authors ?: "",
                coverId = localBook?.coverId,
                description = descriptionText,
                isSavedLocally = true
            )

            bookDao.insertBook(entity)

            remoteBook to "API"
        } catch (e: Exception) {
            val key = "/works/$id"
            val localBook = bookDao.getBookByKey(key)

            if (localBook != null) {
                val description = if (localBook.description.isNullOrBlank()) {
                    "This book was loaded from local storage. Description is unavailable offline."
                } else {
                    localBook.description
                }

                BookDetailsDto(
                    title = localBook.title,
                    description = description
                ) to "Local database"
            } else {
                throw e
            }
        }
    }
}