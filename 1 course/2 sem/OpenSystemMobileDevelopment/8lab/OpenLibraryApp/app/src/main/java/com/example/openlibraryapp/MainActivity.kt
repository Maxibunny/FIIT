package com.example.gutendexbooksapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import com.example.gutendexbooksapp.navigation.AppNavGraph
import com.example.gutendexbooksapp.network.ConnectivityObserver
import com.example.gutendexbooksapp.ui.theme.GutendexBooksAppTheme
import kotlinx.coroutines.flow.collectLatest

// Хранится состояние

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val connectivityObserver = ConnectivityObserver(applicationContext)

        setContent {
            GutendexBooksAppTheme {
                var isNetworkAvailable by remember { mutableStateOf(true) }

                LaunchedEffect(Unit) {
                    connectivityObserver.observe().collectLatest { available ->
                        isNetworkAvailable = available
                    }
                }

                AppNavGraph(isNetworkAvailable = isNetworkAvailable)
            }
        }
    }
}