package com.example.todolistapp

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
// экран списка задач, данные приходят уже из Room через ViewModel.
private val ScreenBackground = Color(0xFFF2F2F2)
private val HeaderBlue = Color(0xFF2E95E6)

@Composable
fun TodoListScreen(
    items: List<TodoItem>,
    onToggleChecked: (TodoItem) -> Unit,
    onDeleteClick: (TodoItem) -> Unit,
    onItemClick: (TodoItem) -> Unit,
    onAddClick: () -> Unit
) {
    val checkedCount = items.count { it.isDone }
    val totalCount = items.size

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScreenBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(HeaderBlue)
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "To do list",
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "Total: $totalCount  -  Checked: $checkedCount",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 14.dp)
            ) {
                items(
                    items = items,
                    key = { it.id }
                ) { item ->
                    TodoRow(
                        item = item,
                        onToggleChecked = { onToggleChecked(item) },
                        onDeleteClick = { onDeleteClick(item) },
                        onClick = { onItemClick(item) }
                    )
                }
            }
        }

        FloatingActionButton(
            onClick = onAddClick,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp),
            containerColor = HeaderBlue,
            contentColor = Color.White
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = "Add item"
            )
        }
    }
}

@Composable
private fun TodoRow(
    item: TodoItem,
    onToggleChecked: () -> Unit,
    onDeleteClick: () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = item.isDone,
            onCheckedChange = { onToggleChecked() },
            modifier = Modifier.size(24.dp),
            colors = CheckboxDefaults.colors(
                checkedColor = HeaderBlue,
                uncheckedColor = Color.Black,
                checkmarkColor = Color.White
            )
        )

        Text(
            text = item.title,
            modifier = Modifier
                .weight(1f)
                .clickable { onClick() }
                .padding(start = 18.dp, end = 12.dp),
            style = if (item.isDone) {
                TextStyle(
                    fontSize = 17.sp,
                    color = Color.Black,
                    textDecoration = TextDecoration.LineThrough
                )
            } else {
                TextStyle(
                    fontSize = 17.sp,
                    color = Color.Black
                )
            }
        )

        IconButton(onClick = onDeleteClick) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = "Delete item",
                tint = Color.Black,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}