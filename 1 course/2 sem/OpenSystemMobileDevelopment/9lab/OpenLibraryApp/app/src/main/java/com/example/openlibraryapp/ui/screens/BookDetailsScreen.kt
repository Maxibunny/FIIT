package com.example.gutendexbooksapp.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.gutendexbooksapp.data.repository.BooksRepository
import com.example.gutendexbooksapp.viewmodel.BookDetailsViewModel
import com.example.gutendexbooksapp.viewmodel.BookDetailsViewModelFactory

@Composable
fun BookDetailsScreen(
    workId: String,
    isNetworkAvailable: Boolean,
    onBackClick: () -> Unit,
    repository: BooksRepository
) {
    val viewModel: BookDetailsViewModel = viewModel(
        factory = BookDetailsViewModelFactory(repository)
    )

    val uiState by viewModel.uiState.collectAsState()

    LaunchedEffect(workId) {
        if (workId.isNotBlank()) {
            viewModel.loadBook(workId)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Button(
            onClick = onBackClick,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Back")
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (!isNetworkAvailable) {
            Text(
                text = "No internet connection",
                color = MaterialTheme.colorScheme.error
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (uiState.dataSource.isNotBlank()) {
            AssistChip(
                onClick = {},
                label = { Text("Source: ${uiState.dataSource}") },
                colors = AssistChipDefaults.assistChipColors()
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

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

            uiState.book != null -> {
                val book = uiState.book!!

                val descriptionText = when (val desc = book.description) {
                    is String -> desc
                    is Map<*, *> -> desc["value"]?.toString()
                    else -> null
                } ?: "Description is unavailable."

                Text(
                    text = book.title,
                    style = MaterialTheme.typography.headlineSmall
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Work ID: $workId",
                    style = MaterialTheme.typography.bodyMedium
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Description",
                    style = MaterialTheme.typography.titleMedium
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = descriptionText,
                    style = MaterialTheme.typography.bodyLarge
                )

                if (uiState.dataSource == "Local database") {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "This book was loaded from local storage.",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}