package com.example.todolistapp

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val ScreenBackground = Color(0xFFF2F2F2)
private val HeaderBlue = Color(0xFF2E95E6)
private val DividerGray = Color(0xFFD9D9D9)

@Composable
fun TodoListScreen() {
    val todoItems = remember {
        mutableStateListOf(
            TodoItem(1, "Wash the dishes", true),
            TodoItem(2, "Clone this repo", false),
            TodoItem(3, "cd to the folder", false),
            TodoItem(4, "npm install", false),
            TodoItem(5, "npm run dev", false)
        )
    }

    val checkedCount = todoItems.count { it.isDone }
    val totalCount = todoItems.size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScreenBackground)
            .statusBarsPadding()      // сдвигает контент вниз от статус-бара
            .navigationBarsPadding()  // чтобы снизу не прилипало к системной панели
    ) {
        TopBar(
            totalCount = totalCount,
            checkedCount = checkedCount
        )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(ScreenBackground)
                .padding(horizontal = 8.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.Top
        ) {
            itemsIndexed(
                items = todoItems,
                key = { _, item -> item.id }
            ) { index, item ->
                TodoRow(
                    item = item,
                    onCheckedChange = { isChecked ->
                        val itemIndex = todoItems.indexOfFirst { it.id == item.id }
                        if (itemIndex != -1) {
                            todoItems[itemIndex] = todoItems[itemIndex].copy(isDone = isChecked)
                        }
                    }
                )

                if (index != todoItems.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 52.dp, end = 6.dp),
                        thickness = 0.7.dp,
                        color = Color.Transparent
                    )
                }
            }
        }

        AddButton()
    }
}

@Composable
private fun TopBar(
    totalCount: Int,
    checkedCount: Int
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
}

@Composable
private fun TodoRow(
    item: TodoItem,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = item.isDone,
            onCheckedChange = onCheckedChange,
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

        Icon(
            imageVector = Icons.Default.Delete,
            contentDescription = "Delete",
            tint = Color.Black,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun AddButton() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .border(1.dp, DividerGray)
            .background(Color(0xFFF8F8F8))
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "ADD",
            color = Color.Black,
            fontSize = 16.sp,
            fontWeight = FontWeight.Normal
        )
    }
}