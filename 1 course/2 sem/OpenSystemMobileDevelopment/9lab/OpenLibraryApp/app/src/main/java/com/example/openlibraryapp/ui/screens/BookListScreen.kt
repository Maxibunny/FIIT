package com.example.gutendexbooksapp.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.gutendexbooksapp.data.model.BookDto
import com.example.gutendexbooksapp.data.repository.BooksRepository
import com.example.gutendexbooksapp.viewmodel.BookListViewModel
import com.example.gutendexbooksapp.viewmodel.BookListViewModelFactory

@Composable
fun BookListScreen(
    onBookClick: (String) -> Unit,
    isNetworkAvailable: Boolean,
    repository: BooksRepository
) {
    val viewModel: BookListViewModel = viewModel(
        factory = BookListViewModelFactory(repository)
    )

    val uiState by viewModel.uiState.collectAsState()
    var searchText by remember { mutableStateOf("harry potter") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        if (!isNetworkAvailable) {
            Text(
                text = "No internet connection",
                color = MaterialTheme.colorScheme.error
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        Text(
            text = "Previously saved books",
            style = MaterialTheme.typography.titleMedium
        )

        Spacer(modifier = Modifier.height(8.dp))

        if (uiState.dataSource.isNotBlank()) {
            AssistChip(
                onClick = {},
                label = { Text("Source: ${uiState.dataSource}") },
                colors = AssistChipDefaults.assistChipColors()
            )

            Spacer(modifier = Modifier.height(8.dp))
        }

        OutlinedTextField(
            value = searchText,
            onValueChange = { searchText = it },
            label = { Text("Search books") },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = { viewModel.searchBooks(searchText) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Search")
        }

        Spacer(modifier = Modifier.height(12.dp))

        when {
            uiState.isLoading -> {
                CircularProgressIndicator()
            }

            uiState.error != null -> {
                Text(
                    text = uiState.error ?: "Error",
                    color = MaterialTheme.colorScheme.error
                )
            }

            uiState.books.isEmpty() -> {
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "No saved books yet",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Search for books to save them locally.")
                    }
                }
            }

            else -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(uiState.books) { book ->
                        BookItem(
                            book = book,
                            onClick = {
                                val workId = book.key.substringAfterLast("/")
                                onBookClick(workId)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookItem(
    book: BookDto,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = book.title,
                style = MaterialTheme.typography.titleMedium
            )

            Spacer(modifier = Modifier.height(6.dp))

            val authors = book.author_name?.joinToString().orEmpty()

            Text(
                text = if (authors.isBlank()) {
                    "Author: Unknown"
                } else {
                    "Author: $authors"
                }
            )

            Text(text = "Key: ${book.key}")

            if (book.isSavedLocally) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Saved locally",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}