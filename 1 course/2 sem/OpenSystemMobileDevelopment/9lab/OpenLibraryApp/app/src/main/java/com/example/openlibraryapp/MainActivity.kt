package com.example.gutendexbooksapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.room.Room
import com.example.gutendexbooksapp.data.local.AppDatabase
import com.example.gutendexbooksapp.navigation.AppNavGraph
import com.example.gutendexbooksapp.network.ConnectivityObserver
import com.example.gutendexbooksapp.ui.theme.GutendexBooksAppTheme
import kotlinx.coroutines.flow.collectLatest

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val connectivityObserver = ConnectivityObserver(applicationContext)

        val database = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            "books_db"
        )
            .fallbackToDestructiveMigration()
            .build()

        setContent {
            GutendexBooksAppTheme {
                var isNetworkAvailable by remember { mutableStateOf(true) }

                LaunchedEffect(Unit) {
                    connectivityObserver.observe().collectLatest { available ->
                        isNetworkAvailable = available
                    }
                }

                AppNavGraph(
                    isNetworkAvailable = isNetworkAvailable,
                    database = database
                )
            }
        }
    }
}