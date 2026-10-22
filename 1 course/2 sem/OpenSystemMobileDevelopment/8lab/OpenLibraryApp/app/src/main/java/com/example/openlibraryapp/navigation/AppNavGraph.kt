package com.example.gutendexbooksapp.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.gutendexbooksapp.ui.screens.BookDetailsScreen
import com.example.gutendexbooksapp.ui.screens.BookListScreen

// Из списка перехожу в детали по workId

@Composable
fun AppNavGraph(
    isNetworkAvailable: Boolean
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = "book_list"
    ) {
        composable("book_list") {
            BookListScreen(
                onBookClick = { workId ->
                    navController.navigate("book_details/$workId")
                },
                isNetworkAvailable = isNetworkAvailable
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
                onBackClick = {
                    navController.popBackStack()
                }
            )
        }
    }
}