package mmcs.assignment4_compose

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mmcs.assignment4_compose.ui.theme.Assignment4_composeTheme
import mmcs.assignment4_compose.viewmodel.Calculator
import mmcs.assignment4_compose.viewmodel.CalculatorViewModel
import mmcs.assignment4_compose.viewmodel.Operation

class MainActivity : ComponentActivity() {
    private val viewModel: CalculatorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Assignment4_composeTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    CalculatorScreen(viewModel)
                }
            }
        }
    }
}

@Composable
fun CalculatorScreen(viewModel: Calculator) {
    val expression by viewModel.expression.collectAsState()
    val display by viewModel.display.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.BottomEnd
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.Bottom
            ) {
                Text(
                    text = expression,
                    fontSize = 20.sp,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = display,
                    fontSize = 38.sp,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(2f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CalculatorRow(
                buttons = listOf(
                    CalcButtonData("AC") { viewModel.reset() },
                    CalcButtonData("C") { viewModel.clear() },
                    CalcButtonData("+/-") { viewModel.addOperation(Operation.NEG) },
                    CalcButtonData("%") { viewModel.addOperation(Operation.PERC) }
                )
            )

            CalculatorRow(
                buttons = listOf(
                    CalcButtonData("7") { viewModel.addDigit(7) },
                    CalcButtonData("8") { viewModel.addDigit(8) },
                    CalcButtonData("9") { viewModel.addDigit(9) },
                    CalcButtonData("/") { viewModel.addOperation(Operation.DIV) }
                )
            )

            CalculatorRow(
                buttons = listOf(
                    CalcButtonData("4") { viewModel.addDigit(4) },
                    CalcButtonData("5") { viewModel.addDigit(5) },
                    CalcButtonData("6") { viewModel.addDigit(6) },
                    CalcButtonData("*") { viewModel.addOperation(Operation.MUL) }
                )
            )

            CalculatorRow(
                buttons = listOf(
                    CalcButtonData("1") { viewModel.addDigit(1) },
                    CalcButtonData("2") { viewModel.addDigit(2) },
                    CalcButtonData("3") { viewModel.addDigit(3) },
                    CalcButtonData("-") { viewModel.addOperation(Operation.SUB) }
                )
            )

            CalculatorRow(
                buttons = listOf(
                    CalcButtonData("0") { viewModel.addDigit(0) },
                    CalcButtonData(".") { viewModel.addPoint() },
                    CalcButtonData("=") { viewModel.compute() },
                    CalcButtonData("+") { viewModel.addOperation(Operation.ADD) }
                )
            )
        }
    }
}

data class CalcButtonData(
    val text: String,
    val onClick: () -> Unit
)

@Composable
fun CalculatorRow(buttons: List<CalcButtonData>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        buttons.forEach { button ->
            CalculatorButton(
                text = button.text,
                onClick = button.onClick,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun CalculatorButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        modifier = modifier.aspectRatio(1f),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary
        )
    ) {
        Text(
            text = text,
            fontSize = 22.sp
        )
    }
}

@Preview(showBackground = true)
@Composable
fun CalculatorScreenPreview() {
    Assignment4_composeTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            CalculatorScreen(CalculatorViewModel())
        }
    }
}