package mmcs.assignment4_compose.viewmodel

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.DecimalFormat
import kotlin.math.abs

class CalculatorViewModel : ViewModel(), Calculator {

    private val _expression = MutableStateFlow("")
    override var expression: StateFlow<String> = _expression.asStateFlow()

    private val _display = MutableStateFlow("0")
    override var display: StateFlow<String> = _display.asStateFlow()

    private var currentInput: String = "0"
    private var storedValue: Double? = null
    private var pendingOperation: Operation? = null

    private var isNewInput: Boolean = true
    private var isErrorState: Boolean = false

    private val formatter = DecimalFormat("0.############")

    override fun addDigit(dig: Int) {
        if (dig !in 0..9) return

        if (isErrorState) {
            reset()
        }

        currentInput = if (isNewInput) {
            dig.toString()
        } else {
            if (currentInput == "0") dig.toString() else currentInput + dig.toString()
        }

        isNewInput = false
        updateUi()
    }

    override fun addPoint() {
        if (isErrorState) {
            reset()
        }

        if (isNewInput) {
            currentInput = "0."
            isNewInput = false
            updateUi()
            return
        }

        if (currentInput.contains('.')) {
            setError("Error: point already exists")
            return
        }

        currentInput += "."
        updateUi()
    }

    override fun addOperation(op: Operation) {
        if (isErrorState) return

        when (op) {
            Operation.NEG -> applyNegation()
            Operation.PERC -> applyPercent()
            Operation.ADD, Operation.SUB, Operation.MUL, Operation.DIV -> applyBinaryOperation(op)
        }
    }

    override fun compute() {
        if (isErrorState) return

        val op = pendingOperation
        val left = storedValue

        if (op == null || left == null) {
            val currentValue = currentInput.toDoubleOrNull()
            if (currentValue == null) {
                setError("Error: invalid number")
            } else {
                currentInput = normalize(currentValue)
                _expression.value = ""
                _display.value = currentInput
            }
            return
        }

        if (isNewInput) {
            setError("Error: second operand is missing")
            return
        }

        val right = currentInput.toDoubleOrNull()
        if (right == null) {
            setError("Error: invalid number")
            return
        }

        val expressionText = "${normalize(left)} ${operationToSymbol(op)} ${normalize(right)}"
        val result = performOperation(left, right, op) ?: return

        currentInput = normalize(result)
        storedValue = null
        pendingOperation = null
        isNewInput = true

        _expression.value = expressionText
        _display.value = currentInput
    }

    override fun clear() {
        if (isErrorState) {
            reset()
            return
        }

        currentInput = "0"
        isNewInput = true
        updateUi()
    }

    override fun reset() {
        currentInput = "0"
        storedValue = null
        pendingOperation = null
        isNewInput = true
        isErrorState = false
        _expression.value = ""
        _display.value = currentInput
    }

    private fun applyNegation() {
        val value = currentInput.toDoubleOrNull()
        if (value == null) {
            setError("Error: invalid number")
            return
        }

        currentInput = normalize(-value)
        updateUi()
    }

    private fun applyPercent() {
        val value = currentInput.toDoubleOrNull()
        if (value == null) {
            setError("Error: invalid number")
            return
        }

        val percentValue = value / 100.0
        if (!percentValue.isFinite()) {
            setError("Error: number overflow")
            return
        }

        currentInput = normalize(percentValue)
        updateUi()
    }

    private fun applyBinaryOperation(op: Operation) {
        val currentValue = currentInput.toDoubleOrNull()
        if (currentValue == null) {
            setError("Error: invalid number")
            return
        }

        if (storedValue == null) {
            storedValue = currentValue
        } else if (!isNewInput) {
            val result = performOperation(storedValue!!, currentValue, pendingOperation!!) ?: return
            storedValue = result
            currentInput = normalize(result)
        }

        pendingOperation = op
        isNewInput = true
        updateUi()
    }

    private fun performOperation(left: Double, right: Double, op: Operation): Double? {
        val result = when (op) {
            Operation.ADD -> left + right
            Operation.SUB -> left - right
            Operation.MUL -> left * right
            Operation.DIV -> {
                if (right == 0.0) {
                    setError("Error: division by zero")
                    return null
                }
                left / right
            }
            else -> {
                setError("Error: unsupported operation")
                return null
            }
        }

        if (!result.isFinite()) {
            setError("Error: number overflow")
            return null
        }

        return result
    }

    private fun operationToSymbol(op: Operation?): String {
        return when (op) {
            Operation.ADD -> "+"
            Operation.SUB -> "-"
            Operation.MUL -> "*"
            Operation.DIV -> "/"
            Operation.PERC -> "%"
            Operation.NEG -> "+/-"
            null -> ""
        }
    }

    private fun normalize(value: Double): String {
        if (!value.isFinite()) return "Error"
        val safeValue = if (abs(value) == 0.0) 0.0 else value
        return formatter.format(safeValue)
    }

    private fun updateUi() {
        _display.value = currentInput

        _expression.value = when {
            storedValue != null && pendingOperation != null && isNewInput -> {
                "${normalize(storedValue!!)} ${operationToSymbol(pendingOperation)}"
            }

            storedValue != null && pendingOperation != null && !isNewInput -> {
                "${normalize(storedValue!!)} ${operationToSymbol(pendingOperation)} $currentInput"
            }

            else -> ""
        }
    }

    private fun setError(message: String) {
        isErrorState = true
        _expression.value = ""
        _display.value = message
    }
}