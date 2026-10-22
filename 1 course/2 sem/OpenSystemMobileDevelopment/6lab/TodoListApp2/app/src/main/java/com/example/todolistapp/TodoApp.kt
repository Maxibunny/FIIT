package com.example.todolistapp

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

@Composable
fun TodoApp() {
    val navController = rememberNavController()

    val todoItems = remember {
        mutableStateListOf(
            TodoItem(
                id = 1,
                title = "Wash the dishes",
                description = "Wash all dishes after dinner and clean the sink.",
                isDone = true
            ),
            TodoItem(
                id = 2,
                title = "Clone this repo",
                description = "Clone the project repository from GitHub to your computer.",
                isDone = false
            ),
            TodoItem(
                id = 3,
                title = "cd to the folder",
                description = "Open terminal and navigate to the project folder.",
                isDone = false
            ),
            TodoItem(
                id = 4,
                title = "npm install",
                description = "Install all project dependencies using npm.",
                isDone = false
            ),
            TodoItem(
                id = 5,
                title = "npm run dev",
                description = "Run the development server and check that the app starts.",
                isDone = false
            )
        )
    }

    NavHost(
        navController = navController,
        startDestination = NavRoutes.LIST
    ) {
        composable(NavRoutes.LIST) {
            TodoListScreen(
                items = todoItems,
                onToggleChecked = { item ->
                    val index = todoItems.indexOfFirst { it.id == item.id }
                    if (index != -1) {
                        todoItems[index] = todoItems[index].copy(isDone = !todoItems[index].isDone)
                    }
                },
                onDeleteClick = { item ->
                    todoItems.remove(item)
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
                    val nextId = if (todoItems.isEmpty()) 1 else (todoItems.maxOf { it.id } + 1)
                    todoItems.add(
                        TodoItem(
                            id = nextId,
                            title = title,
                            description = description,
                            isDone = false
                        )
                    )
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
            val itemId = backStackEntry.arguments?.getInt("itemId")
            val item = todoItems.find { it.id == itemId }

            if (item != null) {
                TodoDetailScreen(
                    item = item,
                    onBackClick = {
                        navController.popBackStack()
                    }
                )
            }
        }
    }
}