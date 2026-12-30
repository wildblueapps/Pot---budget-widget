package com.budgetwidget.app.overlay

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.budgetwidget.app.BudgetApplication
import com.budgetwidget.app.data.AppSettings
import com.budgetwidget.app.data.TransactionSource
import com.budgetwidget.app.ui.theme.BudgetWidgetTheme
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

class FloatingNumpadActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as BudgetApplication
        val startInRefund = intent.getBooleanExtra(EXTRA_REFUND_MODE, false)

        setContent {
            val settings by app.settingsDataStore.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
            BudgetWidgetTheme(
                themeMode = settings.themeMode,
                accentPreset = settings.accentPreset
            ) {
                FloatingNumpadOverlay(
                    currencySymbol = settings.currencySymbol,
                    initialRefundMode = startInRefund,
                    onDismiss = { finish() },
                    onCommit = { amountCents, note, isRefund ->
                        val signed = if (isRefund) amountCents else -amountCents
                        val source = if (isRefund) TransactionSource.REFUND else TransactionSource.MANUAL
                        app.repository.addTransaction(
                            amountCents = signed,
                            note = note,
                            source = source
                        )
                        finish()
                    }
                )
            }
        }
    }

    companion object {
        private const val EXTRA_REFUND_MODE = "extra_refund_mode"

        fun createIntent(context: Context, isRefundMode: Boolean): Intent {
            return Intent(context, FloatingNumpadActivity::class.java).apply {
                putExtra(EXTRA_REFUND_MODE, isRefundMode)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }
    }
}

@Composable
private fun FloatingNumpadOverlay(
    currencySymbol: String,
    initialRefundMode: Boolean,
    onDismiss: () -> Unit,
    onCommit: suspend (amountCents: Long, note: String, isRefund: Boolean) -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var isRefund by remember { mutableStateOf(initialRefundMode) }
    var isSaving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val parsedCents = remember(inputText) {
        val value = inputText.toDoubleOrNull() ?: 0.0
        (value * 100.0).roundToLong()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {}
                ),
            shape = RoundedCornerShape(28.dp),
            color = Color(0xF014141A),
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(28.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header: Spend / Refund toggle + Close
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x18FFFFFF))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ModeChip(
                            label = "− Spend",
                            selected = !isRefund,
                            activeColor = Color(0xFFEF4444),
                            onClick = { isRefund = false }
                        )
                        ModeChip(
                            label = "+ Refund",
                            selected = isRefund,
                            activeColor = Color(0xFF22C55E),
                            onClick = { isRefund = true }
                        )
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = Color(0xB3FFFFFF)
                        )
                    }
                }

                // Live amount display
                val sign = if (isRefund) "+" else "−"
                val displayValue = inputText.ifBlank { "0.00" }
                Text(
                    text = "$sign$currencySymbol$displayValue",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.End,
                    color = if (isRefund) Color(0xFF86EFAC) else Color.White,
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Bold
                )

                // Optional note field
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(40) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Optional note (e.g. Coffee, Tesco)", color = Color(0x80FFFFFF)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0x66FFFFFF),
                        unfocusedBorderColor = Color(0x26FFFFFF),
                        cursorColor = Color.White
                    )
                )

                // Keypad grid
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf(".", "0", "DEL")
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { key ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(54.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(Color(0x16FFFFFF))
                                        .clickable {
                                            when (key) {
                                                "DEL" -> if (inputText.isNotEmpty()) {
                                                    inputText = inputText.dropLast(1)
                                                }
                                                "." -> if (!inputText.contains(".")) {
                                                    inputText = if (inputText.isEmpty()) "0." else "$inputText."
                                                }
                                                else -> {
                                                    val dotIdx = inputText.indexOf('.')
                                                    val canAppend = if (dotIdx >= 0) {
                                                        inputText.length - dotIdx <= 2
                                                    } else {
                                                        inputText.length < 6
                                                    }
                                                    if (canAppend) {
                                                        inputText = if (inputText == "0") key else inputText + key
                                                    }
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (key == "DEL") {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                            contentDescription = "Backspace",
                                            tint = Color.White
                                        )
                                    } else {
                                        Text(
                                            text = key,
                                            color = Color.White,
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                // Commit Checkmark Button
                val canSave = parsedCents > 0L && !isSaving
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (canSave) {
                                if (isRefund) Color(0xFF22C55E) else MaterialTheme.colorScheme.primary
                            } else {
                                Color(0x26FFFFFF)
                            }
                        )
                        .clickable(enabled = canSave) {
                            isSaving = true
                            scope.launch {
                                onCommit(parsedCents, note, isRefund)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Save",
                            tint = if (canSave) Color.Black else Color(0x66FFFFFF),
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = if (isRefund) "Save Refund" else "Deduct from Pot",
                            color = if (canSave) Color.Black else Color(0x66FFFFFF),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeChip(
    label: String,
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) activeColor.copy(alpha = 0.25f) else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) activeColor.copy(alpha = 0.65f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else Color(0x99FFFFFF),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
