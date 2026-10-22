package mmcs.assignment3_calculator.viewmodel

import androidx.databinding.BaseObservable
import androidx.databinding.ObservableField
import java.text.DecimalFormat
import kotlin.math.abs

class CalculatorViewModel: BaseObservable(), Calculator {
    override var display = ObservableField<String>()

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
            if (currentInput == "0") {
                dig.toString()
            } else {
                currentInput + dig.toString()
            }
        }

        isNewInput = false
        updateDisplay(currentInput)
    }

    override fun addPoint() {
        if (isErrorState) {
            reset()
        }

        if (isNewInput) {
            currentInput = "0."
            isNewInput = false
            updateDisplay(currentInput)
            return
        }

        if (currentInput.contains('.')) {
            setError("Error: point already exists")
            return
        }

        currentInput += "."
        updateDisplay(currentInput)
    }

    override fun addOperation(op: Operation) {
        if (isErrorState) return

        when (op) {
            Operation.NEG -> {
                applyNegation()
            }

            Operation.PERC -> {
                applyPercent()
            }

            Operation.ADD, Operation.SUB, Operation.MUL, Operation.DIV -> {
                applyBinaryOperation(op)
            }
        }
    }

    override fun compute() {
        if (isErrorState) return

        val op = pendingOperation
        val left = storedValue

        if (op == null || left == null) {
            // показываем текущее значение
            updateDisplay(normalize(currentInput.toDoubleOrNull() ?: 0.0))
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

        val result = performOperation(left, right, op) ?: return

        storedValue = null
        pendingOperation = null
        currentInput = normalize(result)
        isNewInput = true

        updateDisplay(currentInput)
    }

    override fun clear() {
        if (isErrorState) {
            reset()
            return
        }

        currentInput = "0"
        isNewInput = true
        updateDisplay(currentInput)
    }

    override fun reset() {
        currentInput = "0"
        storedValue = null
        pendingOperation = null
        isNewInput = true
        isErrorState = false
        updateDisplay(currentInput)
    }

    // новые функции
    private fun applyNegation() {
        val value = currentInput.toDoubleOrNull()
        if (value == null) {
            setError("Error: invalid number")
            return
        }

        val negated = -value
        currentInput = normalize(negated)
        updateDisplay(currentInput)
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
        updateDisplay(currentInput)
    }

    private fun applyBinaryOperation(op: Operation) {
        val currentValue = currentInput.toDoubleOrNull()
        if (currentValue == null) {
            setError("Error: invalid number")
            return
        }

        if (storedValue == null) {
            storedValue = currentValue
        } else {
            if (!isNewInput) {
                val result = performOperation(storedValue!!, currentValue, pendingOperation!!) ?: return
                storedValue = result
                updateDisplay(normalize(result))
            }
        }

        pendingOperation = op
        isNewInput = true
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

    private fun normalize(value: Double): String {
        if (!value.isFinite()) {
            return "Error"
        }

        val safeValue = if (abs(value) == 0.0) 0.0 else value
        return formatter.format(safeValue)
    }

    private fun updateDisplay(text: String) {
        display.set(text)
    }

    private fun setError(message: String) {
        isErrorState = true
        display.set(message)
    }
}