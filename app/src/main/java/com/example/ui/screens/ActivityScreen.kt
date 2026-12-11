package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.LedgerCalculator
import com.example.ui.components.FlatCard
import com.example.ui.components.MemberAvatar
import com.example.ui.components.StatusPill
import com.example.ui.components.formatShortDateTime
import com.example.ui.theme.LocalFlatSplitColors
import com.example.ui.theme.TabularAmountStyle
import com.example.viewmodel.FlatWorkspaceData

private enum class ActivityFilter(val label: String) {
    ALL("All Actions"),
    EXPENSES("Expenses"),
    PAYMENTS("Payments"),
    SECTIONS("Sections & Flat"),
}

@Composable
fun ActivityScreen(
    data: FlatWorkspaceData,
) {
    val semantic = LocalFlatSplitColors.current
    val memberMap = remember(data.members) { data.members.associateBy { it.id } }
    var filter by remember { mutableStateOf(ActivityFilter.ALL) }

    val logs = remember(data.activityLogs, filter) {
        data.activityLogs.filter { log ->
            when (filter) {
                ActivityFilter.ALL -> true
                ActivityFilter.EXPENSES -> log.actionType.contains("EXPENSE") ||
                    log.actionType.contains("SPLIT") ||
                    log.actionType.contains("PRODUCT")
                ActivityFilter.PAYMENTS -> log.actionType.contains("PAYMENT")
                ActivityFilter.SECTIONS -> log.actionType.contains("SECTION") ||
                    log.actionType.contains("DUE_DATE") ||
                    log.actionType.contains("PARTICIPANT") ||
                    log.actionType.contains("MEMBER") ||
                    log.actionType.contains("FLAT") ||
                    log.actionType.contains("INVITE")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = "Immutable audit trail",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Complete Transparency: Audit logs cannot be edited or erased.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ActivityFilter.entries.forEach { item ->
                    FilterChip(
                        selected = filter == item,
                        onClick = { filter = item },
                        label = { Text(item.label) },
                    )
                }
            }
        }

        if (logs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.History, contentDescription = null, tint = semantic.mutedText, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.height(6.dp))
                    Text("No activity logged yet", style = MaterialTheme.typography.titleMedium)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(logs, key = { it.id }) { log ->
                    val member = memberMap[log.actorMemberId]
                    val isDeletion = log.actionType.contains("DELETED") || log.actionType.contains("REMOVED") || log.actionType.contains("DISPUTED")
                    FlatCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MemberAvatar(
                                    name = log.actorName,
                                    colorHex = member?.avatarColorHex ?: 0xFF4F46E5L,
                                    size = 34.dp,
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = log.summary,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    )
                                    Text(
                                        text = formatShortDateTime(log.createdAt?.toDate()?.time ?: 0L),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = semantic.mutedText,
                                    )
                                }
                                if (log.amountPaise > 0L) {
                                    Text(
                                        text = LedgerCalculator.formatInr(log.amountPaise),
                                        style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize),
                                        color = if (isDeletion) semantic.negative else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                StatusPill(
                                    text = log.actionType.replace("_", " "),
                                    containerColor = if (isDeletion) semantic.negativeContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (isDeletion) semantic.onNegativeContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (!log.sectionName.isNullOrBlank()) {
                                    StatusPill(
                                        text = log.sectionName,
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }

                            if (!log.previousValue.isNullOrBlank() || !log.newValue.isNullOrBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "Before: ${log.previousValue ?: "—"}  →  After: ${log.newValue ?: "—"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(8.dp),
                                    )
                                }
                            }

                            if (!log.reason.isNullOrBlank()) {
                                Text(
                                    text = "Details: ${log.reason}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.mutedText,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
