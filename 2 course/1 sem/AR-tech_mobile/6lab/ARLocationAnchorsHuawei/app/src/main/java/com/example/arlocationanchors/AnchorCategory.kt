package com.example.arlocationanchors

/** Категории маркеров: ключ в SQLite постоянный, имя для интерфейса можно менять. */
enum class AnchorCategory(val key: String, val label: String, val color: Int, val symbol: String) {
    PLACE("place", "Место", 0xFF62D7CF.toInt(), "●"),
    OBJECT("object", "Объект", 0xFFAE97F8.toInt(), "◆"),
    GOAL("goal", "Цель", 0xFFFFBD69.toInt(), "▲"),
    WARNING("warning", "Внимание", 0xFFFF7D86.toInt(), "!"),
    NOTE("note", "Заметка", 0xFF79B7FF.toInt(), "✎");

    companion object {
        fun of(key: String?): AnchorCategory = entries.firstOrNull { it.key == key } ?: PLACE
    }
}
