package com.example.gutendexbooksapp.navigation

import androidx.compose.runtime.Composable
import androidx.room.RoomDatabase
import com.example.gutendexbooksapp.data.local.AppDatabase
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.gutendexbooksapp.data.repository.BooksRepository
import com.example.gutendexbooksapp.ui.screens.BookDetailsScreen
import com.example.gutendexbooksapp.ui.screens.BookListScreen

@Composable
fun AppNavGraph(
    isNetworkAvailable: Boolean,
    database: AppDatabase
) {
    val navController = rememberNavController()
    val repository = BooksRepository(database.bookDao())

    NavHost(
        navController = navController,
        startDestination = "book_list"
    ) {
        composable("book_list") {
            BookListScreen(
                onBookClick = { workId ->
                    navController.navigate("book_details/$workId")
                },
                isNetworkAvailable = isNetworkAvailable,
                repository = repository
            )
        }

        composable(
            route = "book_details/{workId}",
            arguments = listOf(
                navArgument("workId") {
                    type = NavType.StringType
                }
            )
        ) { backStackEntry ->
            val workId = backStackEntry.arguments?.getString("workId").orEmpty()

            BookDetailsScreen(
                workId = workId,
                isNetworkAvailable = isNetworkAvailable,
                onBackClick = { navController.popBackStack() },
                repository = repository
            )
        }
    }
}