package com.budgetwidget.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardReturn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.budgetwidget.app.data.CycleSummaryEntity
import com.budgetwidget.app.data.DashboardState
import com.budgetwidget.app.data.PacingCalculator
import com.budgetwidget.app.data.PacingStatus
import com.budgetwidget.app.data.TransactionEntity
import com.budgetwidget.app.data.TransactionSource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionLogScreen(
    state: DashboardState,
    onOpenSettings: () -> Unit,
    onOpenNumpad: () -> Unit,
    onOpenVoice: () -> Unit,
    onUpdateTransaction: (TransactionEntity) -> Unit,
    onDeleteTransaction: (TransactionEntity) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingTx by remember { mutableStateOf<TransactionEntity?>(null) }

    val symbol = state.settings.currencySymbol
    val snapshot = state.snapshot

    val statusColor = when (snapshot.status) {
        PacingStatus.ON_TRACK -> Color(0xFF22C55E)
        PacingStatus.CAUTION -> Color(0xFFF59E0B)
        PacingStatus.DANGER -> Color(0xFFEF4444)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Budget Tracker",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                actions = {
                    IconButton(onClick = onOpenVoice) {
                        Icon(Icons.Rounded.Mic, contentDescription = "Dictate Spend")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onOpenNumpad,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Log Spend")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            // Compact Cycle Pot Summary Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text(
                                text = PacingCalculator.formatMoney(snapshot.remainingCents, symbol),
                                fontSize = 32.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "left of ${PacingCalculator.formatMoney(snapshot.totalAvailablePotCents, symbol, compactWhole = true)} pot",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "${PacingCalculator.formatMoney(snapshot.dailySafeCents, symbol)} / day",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = statusColor
                            )
                            Text(
                                text = "${snapshot.status.label} • Day ${snapshot.daysElapsed}/${snapshot.totalDaysInCycle}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Pacing Progress Bar with Pace Marker Tick
                    val trackColor = MaterialTheme.colorScheme.surfaceVariant
                    val tickColor = MaterialTheme.colorScheme.onSurface
                    androidx.compose.foundation.Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(16.dp)
                    ) {
                        val barH = 8.dp.toPx()
                        val barTop = (size.height - barH) / 2f
                        val radius = androidx.compose.ui.geometry.CornerRadius(barH / 2f, barH / 2f)
                        drawRoundRect(
                            color = trackColor,
                            topLeft = androidx.compose.ui.geometry.Offset(0f, barTop),
                            size = androidx.compose.ui.geometry.Size(size.width, barH),
                            cornerRadius = radius
                        )
                        val fillW = (size.width * snapshot.spendFraction.coerceIn(0f, 1f))
                        if (fillW > 0f) {
                            drawRoundRect(
                                color = statusColor,
                                topLeft = androidx.compose.ui.geometry.Offset(0f, barTop),
                                size = androidx.compose.ui.geometry.Size(fillW.coerceAtLeast(barH), barH),
                                cornerRadius = radius
                            )
                        }
                        val tickX = size.width * snapshot.paceFraction.coerceIn(0.02f, 0.98f)
                        val tickW = 2.5.dp.toPx()
                        drawRoundRect(
                            color = tickColor,
                            topLeft = androidx.compose.ui.geometry.Offset(tickX - tickW / 2f, 1.dp.toPx()),
                            size = androidx.compose.ui.geometry.Size(tickW, size.height - 2.dp.toPx()),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(tickW / 2f, tickW / 2f)
                        )
                    }

                    Text(
                        text = "${snapshot.daysLeft} days until payday (${snapshot.nextPaydayFormatted})",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Toggle Current Cycle vs Archived Cycles + Total Saved
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                ) {
                    Text("Current Cycle (${state.transactions.size})")
                }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                ) {
                    Text("Past Cycles (${state.archivedCycles.size})")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (selectedTab == 0) {
                if (state.transactions.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No entries in this cycle yet.\nTap + or use the home screen widget to log a spend.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        items(state.transactions, key = { it.id }) { tx ->
                            TransactionRow(
                                tx = tx,
                                symbol = symbol,
                                onEdit = { editingTx = tx },
                                onDelete = { onDeleteTransaction(tx) }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 84.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Row(
                                modifier = Modifier
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Savings,
                                        contentDescription = null,
                                        tint = Color(0xFF22C55E)
                                    )
                                    Column {
                                        Text("Total Saved Pot", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        Text(
                                            "Cumulative swept leftovers",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(
                                    text = PacingCalculator.formatMoney(state.settings.totalSavedCents, symbol),
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF22C55E)
                                )
                            }
                        }
                    }

                    if (state.archivedCycles.isEmpty()) {
                        item {
                            Text(
                                text = "Completed payday cycles will appear here automatically after your first rollover.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 12.dp)
                            )
                        }
                    } else {
                        items(state.archivedCycles, key = { it.cycleKey }) { cycle ->
                            ArchivedCycleCard(cycle = cycle, symbol = symbol)
                        }
                    }
                }
            }
        }
    }

    editingTx?.let { tx ->
        EditTransactionDialog(
            tx = tx,
            symbol = symbol,
            onDismiss = { editingTx = null },
            onSave = { updated ->
                onUpdateTransaction(updated)
                editingTx = null
            }
        )
    }
}

@Composable
private fun TransactionRow(
    tx: TransactionEntity,
    symbol: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val timeFormatter = remember {
        DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.UK).withZone(ZoneId.systemDefault())
    }
    val formattedTime = remember(tx.timestampMillis) {
        timeFormatter.format(Instant.ofEpochMilli(tx.timestampMillis))
    }
    val isRefund = tx.amountCents > 0

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = sourceIcon(tx.source),
                contentDescription = tx.source.label,
                tint = if (isRefund) Color(0xFF22C55E) else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tx.note,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "$formattedTime · ${tx.source.label}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Text(
            text = PacingCalculator.formatMoney(tx.amountCents, symbol, showPlus = true),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = if (isRefund) Color(0xFF22C55E) else MaterialTheme.colorScheme.onSurface
        )

        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = "Delete",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ArchivedCycleCard(cycle: CycleSummaryEntity, symbol: String) {
    val formatter = remember { DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK) }
    val start = LocalDate.ofEpochDay(cycle.startDateEpochDay).format(formatter)
    val end = LocalDate.ofEpochDay(cycle.endDateEpochDay).format(formatter)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("$start – $end", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    text = PacingCalculator.formatMoney(cycle.endingBalanceCents, symbol, showPlus = true),
                    fontWeight = FontWeight.Bold,
                    color = if (cycle.endingBalanceCents >= 0) Color(0xFF22C55E) else Color(0xFFEF4444)
                )
            }
            Text(
                text = "Spent ${PacingCalculator.formatMoney(cycle.totalSpentCents, symbol)} of ${PacingCalculator.formatMoney(cycle.budgetCapCents + cycle.rolloverInCents, symbol)} · ${cycle.rolloverModeApplied}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EditTransactionDialog(
    tx: TransactionEntity,
    symbol: String,
    onDismiss: () -> Unit,
    onSave: (TransactionEntity) -> Unit
) {
    var note by remember(tx) { mutableStateOf(tx.note) }
    var amountStr by remember(tx) {
        mutableStateOf(String.format(Locale.UK, "%.2f", abs(tx.amountCents) / 100.0))
    }
    var isRefund by remember(tx) { mutableStateOf(tx.amountCents > 0) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Entry") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it },
                    label = { Text("Amount ($symbol)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(40) },
                    label = { Text("Note") },
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { isRefund = false }) {
                        Text(
                            "− Spend",
                            fontWeight = if (!isRefund) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                    TextButton(onClick = { isRefund = true }) {
                        Text(
                            "+ Refund",
                            fontWeight = if (isRefund) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cents = ((amountStr.toDoubleOrNull() ?: 0.0) * 100.0).roundToLong()
                if (cents > 0L) {
                    onSave(
                        tx.copy(
                            amountCents = if (isRefund) cents else -cents,
                            note = note.trim().ifBlank { tx.note },
                            source = if (isRefund) TransactionSource.REFUND else tx.source
                        )
                    )
                }
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun sourceIcon(source: TransactionSource): ImageVector {
    return when (source) {
        TransactionSource.MANUAL -> Icons.Rounded.Edit
        TransactionSource.QUICK_ADD -> Icons.Rounded.Bolt
        TransactionSource.VOICE -> Icons.Rounded.Mic
        TransactionSource.NOTIFICATION -> Icons.Rounded.NotificationsActive
        TransactionSource.REFUND -> Icons.Rounded.KeyboardReturn
    }
}
