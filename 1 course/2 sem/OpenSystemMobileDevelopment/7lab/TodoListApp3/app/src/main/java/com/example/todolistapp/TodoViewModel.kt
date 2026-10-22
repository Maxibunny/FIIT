package com.example.todolistapp

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
// логика ViewModel связывает UI и Room.
class TodoViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = TodoDatabase.getDatabase(application).todoDao()

    val items: StateFlow<List<TodoItem>> = dao.getAllFlow()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    init {
        seedInitialDataIfNeeded()
    }

    private fun seedInitialDataIfNeeded() {
        viewModelScope.launch {
            if (dao.count() == 0) {
                dao.insertAll(
                    listOf(
                        TodoItem(
                            title = "Wash the dishes",
                            description = "Wash all dishes after dinner and clean the sink.",
                            isDone = true
                        ),
                        TodoItem(
                            title = "Clone this repo",
                            description = "Clone the project repository from GitHub to your computer."
                        ),
                        TodoItem(
                            title = "cd to the folder",
                            description = "Open terminal and navigate to the project folder."
                        ),
                        TodoItem(
                            title = "npm install",
                            description = "Install all project dependencies using npm."
                        ),
                        TodoItem(
                            title = "npm run dev",
                            description = "Run the development server and check that the app starts."
                        )
                    )
                )
            }
        }
    }

    fun getItemById(id: Int): Flow<TodoItem?> {
        return dao.getByIdFlow(id)
    }

    fun addItem(title: String, description: String) {
        viewModelScope.launch {
            dao.insert(
                TodoItem(
                    title = title,
                    description = description,
                    isDone = false
                )
            )
        }
    }

    fun toggleItem(item: TodoItem) {
        viewModelScope.launch {
            dao.update(item.copy(isDone = !item.isDone))
        }
    }

    fun deleteItem(item: TodoItem) {
        viewModelScope.launch {
            dao.delete(item)
        }
    }
}

class TodoViewModelFactory(
    private val application: Application
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(TodoViewModel::class.java)) {
            return TodoViewModel(application) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}