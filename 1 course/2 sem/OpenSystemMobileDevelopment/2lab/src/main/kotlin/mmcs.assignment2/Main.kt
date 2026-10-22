package mmcs.assignment2

fun main() {
    println("=== Тестирование матричных операций ===\n")

    // Тест transpose
    val matrix1 = createMatrix(2, 3, 1)  // Проверяет корректность размеров и создает экземпляр MatrixImpl
    matrix1[0, 0] = 1
    matrix1[0, 1] = 2
    matrix1[0, 2] = 3
    matrix1[1, 0] = 4
    matrix1[1, 1] = 5
    matrix1[1, 2] = 6

    println("Исходная матрица (2x3):")
    println(matrix1)

    println("\nТранспонированная матрица (3x2):")
    println(transpose(matrix1))  // Меняет местами строки и столбцы

    // Тест rotate
    val matrix2 = createMatrix(3, 3, 0)
    matrix2[0, 0] = 1
    matrix2[0, 1] = 2
    matrix2[0, 2] = 3
    matrix2[1, 0] = 4
    matrix2[1, 1] = 5
    matrix2[1, 2] = 6
    matrix2[2, 0] = 7
    matrix2[2, 1] = 8
    matrix2[2, 2] = 9

    println("\nИсходная матрица 3x3:")
    println(matrix2)

    println("\nПовернутая на 90° матрица:")
    println(rotate(matrix2))  // Поворачивает матрицу на 90 градусов по часовой стрелке

    // Тест сложения
    val matrix3 = createMatrix(2, 2, 1)
    matrix3[0, 0] = 1
    matrix3[0, 1] = 2
    matrix3[1, 0] = 3
    matrix3[1, 1] = 4

    val matrix4 = createMatrix(2, 2, 1)
    matrix4[0, 0] = 5
    matrix4[0, 1] = 6
    matrix4[1, 0] = 7
    matrix4[1, 1] = 8

    println("\nМатрица A:")
    println(matrix3)

    println("\nМатрица B:")
    println(matrix4)

    println("\nA + B:")
    println(matrix3 + matrix4)  // Поэлементное сложение матриц

    // Тест унарного минуса
    println("\nОтрицание матрицы A:")
    println(-matrix3)  // Инвертирование знака всех элементов

    // Тест умножения
    val matrix5 = createMatrix(2, 3, 0)
    matrix5[0, 0] = 1
    matrix5[0, 1] = 2
    matrix5[0, 2] = 3
    matrix5[1, 0] = 4
    matrix5[1, 1] = 5
    matrix5[1, 2] = 6

    val matrix6 = createMatrix(3, 2, 0)
    matrix6[0, 0] = 7
    matrix6[0, 1] = 8
    matrix6[1, 0] = 9
    matrix6[1, 1] = 10
    matrix6[2, 0] = 11
    matrix6[2, 1] = 12

    println("\nМатрица C (2x3):")
    println(matrix5)

    println("\nМатрица D (3x2):")
    println(matrix6)

    println("\nC × D:")
    println(matrix5 * matrix6)  // Умножение матриц по правилу "строка на столбец"

    // Тест findHoles
    val matrix7 = createMatrix(5, 4, 1)
    matrix7[0, 0] = 1; matrix7[0, 1] = 0; matrix7[0, 2] = 1; matrix7[0, 3] = 0
    matrix7[1, 0] = 0; matrix7[1, 1] = 0; matrix7[1, 2] = 1; matrix7[1, 3] = 0
    matrix7[2, 0] = 1; matrix7[2, 1] = 0; matrix7[2, 2] = 0; matrix7[2, 3] = 0
    matrix7[3, 0] = 0; matrix7[3, 1] = 0; matrix7[3, 2] = 1; matrix7[3, 3] = 0
    matrix7[4, 0] = 0; matrix7[4, 1] = 0; matrix7[4, 2] = 0; matrix7[4, 3] = 0

    println("\nМатрица с дырками:")
    println(matrix7)

    println("\nДырки: ${findHoles(matrix7)}") // Поиск строк и столбцов, полностью состоящих из нулей

    // Тест canOpenLock
    val key = createMatrix(2, 2, 0)
    key[0, 0] = 1
    key[0, 1] = 0
    key[1, 0] = 0
    key[1, 1] = 1

    val lock = createMatrix(3, 3, 1)
    lock[0, 0] = 1; lock[0, 1] = 0; lock[0, 2] = 1
    lock[1, 0] = 0; lock[1, 1] = 1; lock[1, 2] = 0
    lock[2, 0] = 1; lock[2, 1] = 1; lock[2, 2] = 1

    println("\nКлюч:")
    println(key)

    println("\nЗамок:")
    println(lock)

    val (canOpen, shiftRow, shiftCol) = canOpenLock(key, lock)  // Проверка возможности открыть замок ключом путем сдвига
    println("\nКлюч подходит: $canOpen")
    if (canOpen) {
        println("Сдвиг по высоте: $shiftRow, по ширине: $shiftCol")
    }
}