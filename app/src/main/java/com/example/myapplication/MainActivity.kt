package com.example.myapplication

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

// --- VIEWMODEL ---

class CalculatorViewModel(private val prefs: SharedPreferences) : ViewModel() {
    private val TAG = "Calculator"
    private val maxInputLength = 30
    private val operators = listOf('+', '-', '×', '÷')

    var expression by mutableStateOf(prefs.getString("last_expr", "0") ?: "0")
        private set

    // Используем SnapshotStateList для реактивности в Compose
    var history = mutableStateListOf<String>().apply {
        val saved = prefs.getStringSet("history", emptySet()) ?: emptySet()
        // SharedPreferences не гарантирует порядок, поэтому просто загружаем что есть
        addAll(saved.toList())
    }

    private fun saveToPrefs() {
        prefs.edit().apply {
            putString("last_expr", expression)
            putStringSet("history", history.toSet())
            apply()
        }
    }

    fun onHistoryItemClick(item: String) {
        val parts = item.split("=")
        if (parts.isNotEmpty()) {
            expression = parts[0].trim()
            saveToPrefs()
        }
    }

    fun onSymbolClick(symbol: String, onResult: () -> Unit) {
        when (symbol) {
            "AC" -> {
                expression = "0"
                history.clear()
            }
            "⌫" -> {
                expression = if (expression.length > 1 && !isMessageOnScreen()) {
                    expression.dropLast(1)
                } else "0"
            }
            "." -> {
                val lastPart = expression.split('+', '-', '×', '÷', '(', ')').last()
                if (isMessageOnScreen()) {
                    expression = "0."
                } else if (!lastPart.contains(".") && expression.length < maxInputLength) {
                    expression += "."
                }
            }
            "=" -> evaluate(onResult)
            else -> appendSymbol(symbol)
        }
        saveToPrefs()
    }

    private fun appendSymbol(symbol: String) {
        val lastChar = expression.lastOrNull()
        val isNewOp = symbol[0] in operators
        val isLastOp = lastChar != null && lastChar in operators

        if (expression == "0" || isMessageOnScreen()) {
            expression = if (isNewOp) "0$symbol" else symbol
        } else if (isNewOp && isLastOp) {
            expression = expression.dropLast(1) + symbol
        } else if (expression.length < maxInputLength) {
            expression += symbol
        }
    }

    private fun evaluate(onResult: () -> Unit) {
        if (expression == "0" || expression.isBlank() || isMessageOnScreen()) {
            expression = "Введите выражение"
            return
        }

        try {
            val cleanExpr = expression.replace("×", "*").replace("÷", "/")
            val result = simpleEval(cleanExpr)

            val resStr = when {
                result.isInfinite() -> "Infinity"
                result.isNaN() -> "Ошибка"
                result % 1 == 0.0 -> result.toLong().toString()
                else -> result.toString()
            }

            if (expression != resStr) {
                history.add(0, "$expression = $resStr")
                // ИСПРАВЛЕНИЕ: Используем removeAt вместо removeLast для совместимости с API < 35
                if (history.size > 20) {
                    history.removeAt(history.lastIndex)
                }
                expression = resStr
                onResult()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Math error: $expression", e)
            expression = "Некорректное выражение"
        }
    }

    fun isMessageOnScreen() =
        expression == "Некорректное выражение" ||
                expression == "Введите выражение" ||
                expression == "Infinity" ||
                expression == "Ошибка"
}

// --- VIEW ---

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("calc_prefs", Context.MODE_PRIVATE)
        setContent {
            val isDarkTheme = isSystemInDarkTheme()
            val viewModel: CalculatorViewModel = viewModel(
                factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                        @Suppress("UNCHECKED_CAST")
                        return CalculatorViewModel(prefs) as T
                    }
                }
            )
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = if (isDarkTheme) Color.Black else Color(0xFFF1F3F4)
                ) {
                    CalculatorScreen(viewModel, isDarkTheme)
                }
            }
        }
    }
}

@Composable
fun CalculatorScreen(viewModel: CalculatorViewModel, isDarkTheme: Boolean) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val mainTextColor = if (isDarkTheme) Color.White else Color.Black
    val secondaryTextColor = if (isDarkTheme) Color.Gray else Color.DarkGray

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(top = 20.dp)
        ) {
            items(viewModel.history) { item ->
                Text(
                    text = item,
                    color = secondaryTextColor,
                    fontSize = 16.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { viewModel.onHistoryItemClick(item) }
                        .padding(8.dp),
                    textAlign = TextAlign.End
                )
            }
        }

        Text(
            text = viewModel.expression,
            color = mainTextColor,
            fontSize = if (viewModel.expression.length > 12) 32.sp else 48.sp,
            fontWeight = FontWeight.Light,
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
            textAlign = TextAlign.End,
            lineHeight = 50.sp
        )

        val buttons = listOf(
            listOf("AC", "(", ")", "÷"),
            listOf("7", "8", "9", "×"),
            listOf("4", "5", "6", "-"),
            listOf("1", "2", "3", "+"),
            listOf("0", ".", "⌫", "=")
        )

        buttons.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { symbol ->
                    CalculatorButton(
                        symbol = symbol,
                        isDarkTheme = isDarkTheme,
                        modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                        onClick = {
                            viewModel.onSymbolClick(symbol) {
                                scope.launch { listState.animateScrollToItem(0) }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun CalculatorButton(symbol: String, isDarkTheme: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(targetValue = if (isPressed) 0.9f else 1f, animationSpec = spring(0.6f), label = "")

    val baseColor = when {
        symbol == "=" || symbol in listOf("+", "-", "×", "÷") -> Color(0xFFFF9F0A)
        symbol in listOf("AC", "(", ")", "⌫") -> if (isDarkTheme) Color(0xFF636366) else Color(0xFFD2D2D7)
        else -> if (isDarkTheme) Color(0xFF333333) else Color.White
    }

    val animatedColor by animateColorAsState(targetValue = if (isPressed) baseColor.copy(alpha = 0.7f) else baseColor, label = "")
    val txtColor = if (symbol in listOf("AC", "(", ")", "⌫")) {
        if (isDarkTheme) Color.White else Color.Black
    } else if (isDarkTheme || symbol in listOf("=", "+", "-", "×", "÷")) {
        Color.White
    } else {
        Color.Black
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .scale(scale)
            .aspectRatio(1f)
            .background(animatedColor, CircleShape)
            .clip(CircleShape)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
    ) {
        Text(text = symbol, fontSize = 24.sp, fontWeight = FontWeight.Medium, color = txtColor)
    }
}

fun simpleEval(expr: String): Double {
    return object : Any() {
        var pos = -1; var ch = 0
        fun nextChar() { ch = if (++pos < expr.length) expr[pos].code else -1 }
        fun eat(charToEat: Int): Boolean {
            while (ch == ' '.code) nextChar()
            if (ch == charToEat) { nextChar(); return true }
            return false
        }
        fun parse(): Double {
            nextChar()
            val x = parseExpression()
            if (pos < expr.length) throw RuntimeException("Unexpected: " + ch.toChar())
            return x
        }
        fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                if (eat('+'.code)) x += parseTerm()
                else if (eat('-'.code)) x -= parseTerm()
                else return x
            }
        }
        fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                if (eat('*'.code)) x *= parseFactor()
                else if (eat('/'.code)) x /= parseFactor()
                else return x
            }
        }
        fun parseFactor(): Double {
            if (eat('+'.code)) return parseFactor()
            if (eat('-'.code)) return -parseFactor()
            var x: Double
            val startPos = pos
            if (eat('('.code)) { x = parseExpression(); eat(')'.code) }
            else if (ch >= '0'.code && ch <= '9'.code || ch == '.'.code) {
                while (ch >= '0'.code && ch <= '9'.code || ch == '.'.code) nextChar()
                val sub = expr.substring(startPos, pos)
                // Если введено только ".", считаем это как 0.0
                x = if (sub == ".") 0.0 else sub.toDouble()
            } else throw RuntimeException("Unknown character: " + ch.toChar())
            return x
        }
    }.parse()
}
