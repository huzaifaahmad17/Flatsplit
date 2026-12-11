package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.LedgerCalculator
import com.example.model.Expense
import com.example.ui.components.FlatCard
import com.example.ui.components.StatusPill
import com.example.ui.components.formatShortDateTime
import com.example.ui.theme.LocalFlatSplitColors
import com.example.ui.theme.TabularAmountStyle
import com.example.viewmodel.FlatWorkspaceData

private enum class ExpenseFilter(val label: String) {
    ALL("All Active"),
    FOOD("Food Orders"),
    WITH_RECEIPT("With Receipt"),
    DELETED("Deleted"),
}

@Composable
fun ExpensesScreen(
    data: FlatWorkspaceData,
    onEditExpense: (Expense) -> Unit,
    onSoftDeleteExpense: (Expense, String) -> Unit,
    onViewReceipt: (String, String) -> Unit,
) {
    val semantic = LocalFlatSplitColors.current
    val memberMap = remember(data.members) { data.members.associateBy { it.id } }
    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(ExpenseFilter.ALL) }
    var selectedSectionId by remember { mutableStateOf<String?>(null) }
    var deleteTarget by remember { mutableStateOf<Expense?>(null) }
    var deleteReason by remember { mutableStateOf("") }

    val filteredExpenses = remember(data.expenses, searchQuery, filter, selectedSectionId) {
        data.expenses.filter { exp ->
            val matchesFilter = when (filter) {
                ExpenseFilter.ALL -> !exp.deleted
                ExpenseFilter.FOOD -> !exp.deleted && exp.foodOrder
                ExpenseFilter.WITH_RECEIPT -> !exp.deleted && !exp.receiptBase64.isNullOrBlank()
                ExpenseFilter.DELETED -> exp.deleted
            }
            val matchesSection = selectedSectionId == null || exp.sectionId == selectedSectionId
            val q = searchQuery.trim()
            val matchesQuery = q.isEmpty() ||
                exp.title.contains(q, ignoreCase = true) ||
                exp.sectionName.contains(q, ignoreCase = true) ||
                exp.productItems.any { it.name.contains(q, ignoreCase = true) } ||
                (exp.deliveryPlatform?.contains(q, ignoreCase = true) == true) ||
                (exp.notes?.contains(q, ignoreCase = true) == true)
            matchesFilter && matchesSection && matchesQuery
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search bills, Swiggy, Zepto, notes...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("expense_search_input"),
            )

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExpenseFilter.entries.forEach { item ->
                    FilterChip(
                        selected = filter == item,
                        onClick = { filter = item },
                        label = { Text(item.label) },
                    )
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = selectedSectionId == null,
                    onClick = { selectedSectionId = null },
                    label = { Text("All Sections") },
                )
                data.sections.filter { !it.archived }.forEach { sec ->
                    FilterChip(
                        selected = selectedSectionId == sec.id,
                        onClick = {
                            selectedSectionId = if (selectedSectionId == sec.id) null else sec.id
                        },
                        label = { Text(sec.name) },
                    )
                }
            }
        }

        if (filteredExpenses.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Receipt,
                        contentDescription = null,
                        tint = semantic.mutedText,
                        modifier = Modifier.size(36.dp),
                    )
                    Text("No matching expenses", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Try another filter or add a new bill or food order.",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.mutedText,
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(filteredExpenses, key = { it.id }) { expense ->
                    val payerName = memberMap[expense.paidByMemberId]?.name ?: "Flatmate"
                    FlatCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = if (expense.deleted) semantic.negativeContainer.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.surface,
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (expense.foodOrder) Color(0xFFFDF2F8)
                                            else MaterialTheme.colorScheme.primaryContainer
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (expense.foodOrder) Icons.Filled.Restaurant else Icons.Filled.Receipt,
                                        contentDescription = null,
                                        tint = if (expense.foodOrder) Color(0xFFDB2777) else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = expense.title,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            textDecoration = if (expense.deleted) TextDecoration.LineThrough else TextDecoration.None,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "Paid by $payerName • ${expense.sectionName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = semantic.mutedText,
                                    )
                                }
                                Text(
                                    text = LedgerCalculator.formatInr(expense.amountPaise),
                                    style = TabularAmountStyle.copy(
                                        fontSize = MaterialTheme.typography.titleMedium.fontSize,
                                        textDecoration = if (expense.deleted) TextDecoration.LineThrough else TextDecoration.None,
                                    ),
                                    color = if (expense.deleted) semantic.negative else MaterialTheme.colorScheme.onSurface,
                                )
                            }

                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                StatusPill(
                                    text = expense.splitModeEnum.label,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (expense.foodOrder && !expense.deliveryPlatform.isNullOrBlank()) {
                                    val ord = if (!expense.orderId.isNullOrBlank()) " • #${expense.orderId}" else ""
                                    StatusPill(
                                        text = "${expense.deliveryPlatform}$ord",
                                        containerColor = Color(0xFFFDF2F8),
                                        contentColor = Color(0xFFBE185D),
                                    )
                                }
                                if (expense.deleted) {
                                    StatusPill(
                                        text = "DELETED",
                                        containerColor = semantic.negativeContainer,
                                        contentColor = semantic.onNegativeContainer,
                                    )
                                }
                                Text(
                                    text = formatShortDateTime(expense.expenseDateMillis),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.mutedText,
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                )
                            }

                            // Participant split chips
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                expense.participants.forEach { p ->
                                    val mName = memberMap[p.memberId]?.name ?: "Member"
                                    Surface(
                                        color = MaterialTheme.colorScheme.background,
                                        shape = RoundedCornerShape(8.dp),
                                    ) {
                                        Text(
                                            text = "$mName: ${LedgerCalculator.formatInr(p.sharePaise)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }

                            // Product-level breakdown (when bill is split By Products)
                            if (expense.productItems.isNotEmpty()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.background,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "Products & Who's Involved (${expense.productItems.size})",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        expense.productItems.forEach { prod ->
                                            val involvedNames = prod.participantIds
                                                .mapNotNull { id -> memberMap[id]?.name }
                                                .joinToString(", ")
                                            val viewerShare = prod.shares.firstOrNull {
                                                it.memberId == data.viewingMember.id
                                            }?.sharePaise ?: 0L
                                            val isViewerInvolved = data.viewingMember.id in prod.participantIds || viewerShare > 0L
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "${prod.name} • ${LedgerCalculator.formatInr(prod.amountPaise)}",
                                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                                    )
                                                    Text(
                                                        text = "Involved: $involvedNames",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = semantic.mutedText,
                                                    )
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                StatusPill(
                                                    text = if (isViewerInvolved) {
                                                        "Your share ${LedgerCalculator.formatInr(viewerShare)}"
                                                    } else {
                                                        "Not involved"
                                                    },
                                                    containerColor = if (isViewerInvolved) {
                                                        MaterialTheme.colorScheme.primaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceVariant
                                                    },
                                                    contentColor = if (isViewerInvolved) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        semantic.mutedText
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (!expense.itemDetails.isNullOrBlank()) {
                                Text(
                                    text = expense.itemDetails,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!expense.notes.isNullOrBlank()) {
                                Text(
                                    text = "Note: ${expense.notes}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.mutedText,
                                )
                            }
                            if (expense.deleted && !expense.deletedReason.isNullOrBlank()) {
                                Text(
                                    text = "Delete reason: ${expense.deletedReason}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = semantic.onNegativeContainer,
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (!expense.receiptBase64.isNullOrBlank()) {
                                    TextButton(
                                        onClick = { onViewReceipt(expense.title, expense.receiptBase64) },
                                    ) {
                                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Receipt")
                                    }
                                }
                                if (!expense.deleted) {
                                    IconButton(onClick = { onEditExpense(expense) }) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Edit expense")
                                    }
                                    IconButton(
                                        onClick = {
                                            deleteTarget = expense
                                            deleteReason = ""
                                        },
                                    ) {
                                        Icon(
                                            Icons.Filled.DeleteOutline,
                                            contentDescription = "Soft delete expense",
                                            tint = semantic.negative,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Soft Delete Expense") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Financial records are never erased silently. '${target.title}' (${LedgerCalculator.formatInr(target.amountPaise)}) will stay visible in Activity with your reason.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = deleteReason,
                        onValueChange = { deleteReason = it },
                        label = { Text("Reason for removal") },
                        placeholder = { Text("e.g., Duplicate entry or cancelled order") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSoftDeleteExpense(target, deleteReason)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = semantic.negative),
                ) {
                    Text("Mark Deleted")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}
