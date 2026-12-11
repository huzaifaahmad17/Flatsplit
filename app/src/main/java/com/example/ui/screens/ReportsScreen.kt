package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.LedgerCalculator
import com.example.ui.components.FlatCard
import com.example.ui.components.formatShortDate
import com.example.ui.theme.LocalFlatSplitColors
import com.example.ui.theme.TabularAmountStyle
import com.example.util.ExportUtils
import com.example.viewmodel.FlatWorkspaceData
import java.util.Calendar

private enum class ReportRange(val label: String) {
    TODAY("Today"),
    WEEK("This Week"),
    MONTH("This Month"),
    ALL("All Time"),
    CUSTOM("Custom"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    data: FlatWorkspaceData,
    onExportMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val semantic = LocalFlatSplitColors.current
    var selectedRange by remember { mutableStateOf(ReportRange.MONTH) }
    var customStartMillis by remember { mutableLongStateOf(System.currentTimeMillis() - 30L * 86_400_000L) }
    var customEndMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showCustomPicker by remember { mutableStateOf(false) }

    val (rangeStart, rangeEnd) = remember(selectedRange, customStartMillis, customEndMillis) {
        val cal = Calendar.getInstance()
        val end = System.currentTimeMillis() + 86_400_000L
        when (selectedRange) {
            ReportRange.TODAY -> {
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.timeInMillis to end
            }
            ReportRange.WEEK -> (System.currentTimeMillis() - 7L * 86_400_000L) to end
            ReportRange.MONTH -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.timeInMillis to end
            }
            ReportRange.ALL -> 0L to end
            ReportRange.CUSTOM -> customStartMillis to (customEndMillis + 86_400_000L)
        }
    }

    val filteredExpenses = remember(data.expenses, rangeStart, rangeEnd) {
        data.expenses.filter { !it.deleted && it.expenseDateMillis in rangeStart..rangeEnd }
    }
    val filteredLedger = remember(data.members, data.sections, filteredExpenses, data.payments) {
        LedgerCalculator.computeFlatLedger(data.members, data.sections, filteredExpenses, data.payments)
    }

    val csvCreateLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    ExportUtils.writeCsv(out, data.activeFlat.name, filteredExpenses, data.members, filteredLedger)
                }
            }.onSuccess { onExportMessage("CSV report saved.") }
                .onFailure { onExportMessage("Failed to save CSV: ${it.localizedMessage}") }
        }
    }

    val pdfCreateLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    ExportUtils.writePdf(
                        out,
                        data.activeFlat.name,
                        selectedRange.label,
                        filteredExpenses,
                        data.payments,
                        data.members,
                        filteredLedger,
                    )
                }
            }.onSuccess { onExportMessage("PDF report saved.") }
                .onFailure { onExportMessage("Failed to save PDF: ${it.localizedMessage}") }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Date Range Filter Chips
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ReportRange.entries.forEach { range ->
                    FilterChip(
                        selected = selectedRange == range,
                        onClick = {
                            if (range == ReportRange.CUSTOM) showCustomPicker = true
                            else selectedRange = range
                        },
                        label = {
                            if (range == ReportRange.CUSTOM && selectedRange == ReportRange.CUSTOM) {
                                Text("${formatShortDate(customStartMillis)} – ${formatShortDate(customEndMillis)}")
                            } else {
                                Text(range.label)
                            }
                        },
                    )
                }
            }
        }

        // Export Actions
        item {
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("Period Spend (${selectedRange.label})", style = MaterialTheme.typography.labelMedium, color = semantic.mutedText)
                            Text(
                                text = LedgerCalculator.formatInr(filteredLedger.totalExpensesPaise),
                                style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.headlineMedium.fontSize),
                            )
                            Text(
                                text = "${filteredExpenses.size} bills in range",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.mutedText,
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { csvCreateLauncher.launch("FlatSplit_${data.activeFlat.name}_Report.csv") },
                            modifier = Modifier.weight(1f).testTag("export_csv_button"),
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save CSV")
                        }
                        Button(
                            onClick = { pdfCreateLauncher.launch("FlatSplit_${data.activeFlat.name}_Report.pdf") },
                            modifier = Modifier.weight(1f).testTag("export_pdf_button"),
                        ) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save PDF")
                        }
                        OutlinedButton(
                            onClick = {
                                ExportUtils.shareExportFile(
                                    context,
                                    "FlatSplit_Report.pdf",
                                    "application/pdf",
                                ) { out ->
                                    ExportUtils.writePdf(
                                        out,
                                        data.activeFlat.name,
                                        selectedRange.label,
                                        filteredExpenses,
                                        data.payments,
                                        data.members,
                                        filteredLedger,
                                    )
                                }
                            },
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = "Share PDF report", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // Section-wise Donut Chart
        item {
            val activeSections = filteredLedger.sectionSummaries.filter { it.totalSpentPaise > 0L }
                .sortedByDescending { it.totalSpentPaise }
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Section-Wise Spending", style = MaterialTheme.typography.titleMedium)
                    if (activeSections.isEmpty()) {
                        Text("No spending in this period.", style = MaterialTheme.typography.bodySmall, color = semantic.mutedText)
                    } else {
                        val total = activeSections.sumOf { it.totalSpentPaise }.toFloat().coerceAtLeast(1f)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Canvas(modifier = Modifier.size(130.dp).padding(8.dp)) {
                                var startAngle = -90f
                                val strokeWidth = 24.dp.toPx()
                                activeSections.forEach { sec ->
                                    val sweep = (sec.totalSpentPaise / total) * 360f
                                    drawArc(
                                        color = Color(sec.section.accentHex),
                                        startAngle = startAngle,
                                        sweepAngle = (sweep - 2f).coerceAtLeast(2f),
                                        useCenter = false,
                                        style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
                                    )
                                    startAngle += sweep
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                activeSections.take(6).forEach { sec ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(sec.section.accentHex))
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = sec.section.name,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                            )
                                        }
                                        Text(
                                            text = LedgerCalculator.formatInr(sec.totalSpentPaise),
                                            style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.labelMedium.fontSize),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Flatmate Paid vs Share Comparison Chart
        item {
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Flatmate Contributions vs Share", style = MaterialTheme.typography.titleMedium)
                    val maxVal = filteredLedger.memberSummaries
                        .maxOfOrNull { maxOf(it.totalPaidPaise, it.totalSharePaise) }
                        ?.coerceAtLeast(1L) ?: 1L
                    val primaryColor = MaterialTheme.colorScheme.primary
                    val tealColor = MaterialTheme.colorScheme.tertiary

                    filteredLedger.memberSummaries.forEach { m ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(m.member.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Paid ${LedgerCalculator.formatInr(m.totalPaidPaise)} / Share ${LedgerCalculator.formatInr(m.totalSharePaise)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.mutedText,
                                )
                            }
                            Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
                                val paidW = (m.totalPaidPaise.toFloat() / maxVal) * size.width
                                val shareW = (m.totalSharePaise.toFloat() / maxVal) * size.width
                                drawRect(
                                    color = primaryColor,
                                    topLeft = Offset.Zero,
                                    size = Size(paidW, 6.dp.toPx()),
                                )
                                drawRect(
                                    color = tealColor,
                                    topLeft = Offset(0f, 9.dp.toPx()),
                                    size = Size(shareW, 6.dp.toPx()),
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.primary))
                            Spacer(Modifier.width(4.dp))
                            Text("Paid", style = MaterialTheme.typography.labelSmall)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.tertiary))
                            Spacer(Modifier.width(4.dp))
                            Text("Share (Consumed)", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        // Category-wise breakdown
        item {
            val byCategory = filteredExpenses.groupBy { it.category.ifBlank { it.sectionName } }
                .mapValues { (_, list) -> list.sumOf { it.amountPaise } }
                .entries.sortedByDescending { it.value }
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Category-Wise Breakdown", style = MaterialTheme.typography.titleMedium)
                    if (byCategory.isEmpty()) {
                        Text("No categories in selected range.", style = MaterialTheme.typography.bodySmall, color = semantic.mutedText)
                    } else {
                        byCategory.forEach { (cat, totalPaise) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(cat, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = LedgerCalculator.formatInr(totalPaise),
                                    style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize),
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }

    if (showCustomPicker) {
        val state = rememberDateRangePickerState(
            initialSelectedStartDateMillis = customStartMillis,
            initialSelectedEndDateMillis = customEndMillis,
        )
        DatePickerDialog(
            onDismissRequest = { showCustomPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedStartDateMillis?.let { customStartMillis = it }
                        state.selectedEndDateMillis?.let { customEndMillis = it }
                        selectedRange = ReportRange.CUSTOM
                        showCustomPicker = false
                    }
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomPicker = false }) { Text("Cancel") }
            },
        ) {
            DateRangePicker(state = state)
        }
    }
}
