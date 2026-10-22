package com.example.todolistapp

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
// метод доступа к БД: получить список, получить одну запись, вставить, обновить, удалить
@Dao
interface TodoDao {

    @Query("SELECT * FROM todo_items ORDER BY id ASC")
    fun getAllFlow(): Flow<List<TodoItem>>

    @Query("SELECT * FROM todo_items WHERE id = :id LIMIT 1")
    fun getByIdFlow(id: Int): Flow<TodoItem?>

    @Query("SELECT COUNT(*) FROM todo_items")
    suspend fun count(): Int

    @Insert
    suspend fun insert(item: TodoItem)

    @Insert
    suspend fun insertAll(items: List<TodoItem>)

    @Update
    suspend fun update(item: TodoItem)

    @Delete
    suspend fun delete(item: TodoItem)
}