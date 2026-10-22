package com.example.todolistapp

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
// NavController, NavHost и передача данных на экраны.
@Composable
fun TodoApp(viewModel: TodoViewModel) {
    val navController = rememberNavController()
    val todoItems by viewModel.items.collectAsState()

    NavHost(
        navController = navController,
        startDestination = NavRoutes.LIST
    ) {
        composable(NavRoutes.LIST) {
            TodoListScreen(
                items = todoItems,
                onToggleChecked = { item ->
                    viewModel.toggleItem(item)
                },
                onDeleteClick = { item ->
                    viewModel.deleteItem(item)
                },
                onItemClick = { item ->
                    navController.navigate("${NavRoutes.DETAIL}/${item.id}")
                },
                onAddClick = {
                    navController.navigate(NavRoutes.ADD)
                }
            )
        }

        composable(NavRoutes.ADD) {
            AddItemScreen(
                onBackClick = {
                    navController.popBackStack()
                },
                onSaveClick = { title, description ->
                    viewModel.addItem(title, description)
                    navController.popBackStack()
                }
            )
        }

        composable(
            route = NavRoutes.DETAIL_WITH_ARG,
            arguments = listOf(
                navArgument("itemId") { type = NavType.IntType }
            )
        ) { backStackEntry ->
            val itemId = backStackEntry.arguments?.getInt("itemId") ?: return@composable
            val item by viewModel.getItemById(itemId).collectAsState(initial = null)

            item?.let {
                TodoDetailScreen(
                    item = it,
                    onBackClick = {
                        navController.popBackStack()
                    }
                )
            }
        }
    }
}