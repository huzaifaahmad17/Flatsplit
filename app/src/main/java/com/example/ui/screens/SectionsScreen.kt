package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.DeadlineStatus
import com.example.domain.LedgerCalculator
import com.example.domain.SectionLedgerSummary
import com.example.model.Expense
import com.example.model.ExpenseSection
import com.example.model.RecurrenceType
import com.example.ui.components.DeadlinePill
import com.example.ui.components.FlatCard
import com.example.ui.components.SectionAccentOptions
import com.example.ui.components.SectionIconOptions
import com.example.ui.components.formatShortDate
import com.example.ui.components.formatShortDateTime
import com.example.ui.components.sectionIconForKey
import com.example.ui.theme.LocalFlatSplitColors
import com.example.ui.theme.TabularAmountStyle
import com.example.viewmodel.FlatWorkspaceData

private enum class SectionTab(val label: String) {
    ACTIVE("Active"),
    DEADLINES("Bill Deadlines"),
    ARCHIVED("Archived"),
}

@Composable
fun SectionsScreen(
    data: FlatWorkspaceData,
    selectedSectionId: String?,
    onSelectSectionId: (String?) -> Unit,
    onAddExpenseInSection: (ExpenseSection) -> Unit,
    onEditExpense: (Expense) -> Unit,
    onSaveSection: (
        existing: ExpenseSection?,
        name: String,
        iconKey: String,
        accentHex: Long,
        description: String?,
        defaultParticipantIds: List<String>,
        dueDayOfMonth: Long,
        nextDueDateMillis: Long,
        recurrence: RecurrenceType,
        archived: Boolean,
        onDone: () -> Unit,
    ) -> Unit,
) {
    val selectedSummary = data.ledger.sectionSummaries.firstOrNull { it.section.id == selectedSectionId }
    var editingSection by remember { mutableStateOf<ExpenseSection?>(null) }
    var showCreateSection by remember { mutableStateOf(false) }

    if (selectedSummary != null) {
        BackHandler { onSelectSectionId(null) }
        SectionDetailView(
            data = data,
            summary = selectedSummary,
            onBack = { onSelectSectionId(null) },
            onEditSection = { editingSection = selectedSummary.section },
            onAddExpense = { onAddExpenseInSection(selectedSummary.section) },
            onEditExpense = onEditExpense,
        )
    } else {
        var tab by remember { mutableStateOf(SectionTab.ACTIVE) }
        val filtered = remember(data.ledger.sectionSummaries, tab) {
            when (tab) {
                SectionTab.ACTIVE -> data.ledger.sectionSummaries.filter { !it.section.archived }
                SectionTab.DEADLINES -> data.ledger.sectionSummaries
                    .filter { !it.section.archived && it.section.nextDueDateMillis > 0L }
                    .sortedBy { it.section.nextDueDateMillis }
                SectionTab.ARCHIVED -> data.ledger.sectionSummaries.filter { it.section.archived }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SectionTab.entries.forEach { item ->
                        FilterChip(
                            selected = tab == item,
                            onClick = { tab = item },
                            label = { Text(item.label) },
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { showCreateSection = true },
                    modifier = Modifier.testTag("create_section_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New")
                }
            }

            if (tab == SectionTab.DEADLINES) {
                val overdue = filtered.count { it.deadlineStatus == DeadlineStatus.OVERDUE }
                val dueSoon = filtered.count { it.deadlineStatus == DeadlineStatus.DUE_SOON }
                val upcoming = filtered.count { it.deadlineStatus == DeadlineStatus.UPCOMING }
                val paid = filtered.count { it.deadlineStatus == DeadlineStatus.PAID }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DeadlineCountCard("Overdue", overdue, Modifier.weight(1f))
                    DeadlineCountCard("Due Soon", dueSoon, Modifier.weight(1f))
                    DeadlineCountCard("Upcoming", upcoming, Modifier.weight(1f))
                    DeadlineCountCard("Paid", paid, Modifier.weight(1f))
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(filtered, key = { it.section.id }) { secSummary ->
                    val accent = Color(secSummary.section.accentHex)
                    FlatCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onSelectSectionId(secSummary.section.id) },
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
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(accent.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = sectionIconForKey(secSummary.section.iconKey),
                                        contentDescription = secSummary.section.name,
                                        tint = accent,
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = secSummary.section.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = secSummary.section.description?.ifBlank { null }
                                            ?: "${secSummary.expenseCount} bills • ${secSummary.section.recurrenceType.label}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = LedgerCalculator.formatInr(secSummary.totalSpentPaise),
                                    style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize),
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                DeadlinePill(secSummary.deadlineStatus, secSummary.section.nextDueDateMillis)
                                Text(
                                    text = "${secSummary.expenseCount} expenses",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(72.dp)) }
            }
        }
    }

    if (showCreateSection || editingSection != null) {
        SectionEditorDialog(
            data = data,
            existing = editingSection,
            onDismiss = {
                showCreateSection = false
                editingSection = null
            },
            onSave = { name, iconKey, accentHex, description, defaultIds, dueDay, nextDue, recurrence, archived ->
                onSaveSection(
                    editingSection,
                    name,
                    iconKey,
                    accentHex,
                    description,
                    defaultIds,
                    dueDay,
                    nextDue,
                    recurrence,
                    archived,
                ) {
                    showCreateSection = false
                    editingSection = null
                }
            },
        )
    }
}

@Composable
private fun DeadlineCountCard(label: String, count: Int, modifier: Modifier = Modifier) {
    FlatCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(count.toString(), style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SectionDetailView(
    data: FlatWorkspaceData,
    summary: SectionLedgerSummary,
    onBack: () -> Unit,
    onEditSection: () -> Unit,
    onAddExpense: () -> Unit,
    onEditExpense: (Expense) -> Unit,
) {
    val semantic = LocalFlatSplitColors.current
    val memberMap = remember(data.members) { data.members.associateBy { it.id } }
    val sectionExpenses = remember(data.expenses, summary.section.id) {
        data.expenses.filter { it.sectionId == summary.section.id }
    }
    val accent = Color(summary.section.accentHex)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to all sections")
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(sectionIconForKey(summary.section.iconKey), contentDescription = null, tint = accent)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = summary.section.name,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onEditSection) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit section settings")
                }
            }
        }

        item {
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("Total Section Spend", style = MaterialTheme.typography.labelMedium, color = semantic.mutedText)
                            Text(
                                text = LedgerCalculator.formatInr(summary.totalSpentPaise),
                                style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.headlineMedium.fontSize),
                            )
                        }
                        DeadlinePill(summary.deadlineStatus, summary.section.nextDueDateMillis)
                    }
                    if (!summary.section.description.isNullOrBlank()) {
                        Text(summary.section.description, style = MaterialTheme.typography.bodySmall, color = semantic.mutedText)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Last bill: ${formatShortDate(summary.lastExpenseMillis)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.mutedText,
                        )
                        Text(
                            text = "Created: ${formatShortDate(summary.section.createdAt?.toDate()?.time ?: 0L)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.mutedText,
                        )
                    }
                    Button(onClick = onAddExpense, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Expense to ${summary.section.name}")
                    }
                }
            }
        }

        item {
            Text("Contributions & Shares", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    summary.memberSummaries.forEach { m ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(m.member.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Paid ${LedgerCalculator.formatInr(m.totalPaidPaise)} • Share ${LedgerCalculator.formatInr(m.totalSharePaise)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.mutedText,
                                )
                            }
                            Text(
                                text = LedgerCalculator.formatInr(m.netBalancePaise, includeSign = true),
                                style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize),
                                color = when {
                                    m.netBalancePaise > 0L -> semantic.positive
                                    m.netBalancePaise < 0L -> semantic.negative
                                    else -> semantic.mutedText
                                },
                            )
                        }
                    }
                }
            }
        }

        if (summary.sectionDebts.isNotEmpty()) {
            item {
                Text("Who Owes Whom in This Section", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                FlatCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        summary.sectionDebts.forEach { debt ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "${debt.fromMember.name} owes ${debt.toMember.name}",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = LedgerCalculator.formatInr(debt.amountPaise),
                                    style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize),
                                    color = semantic.negative,
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Text("Section Expense History (${sectionExpenses.size})", style = MaterialTheme.typography.titleMedium)
        }

        items(sectionExpenses, key = { it.id }) { exp ->
            val payer = memberMap[exp.paidByMemberId]?.name ?: "Flatmate"
            FlatCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = { if (!exp.deleted) onEditExpense(exp) },
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (exp.deleted) "${exp.title} [Deleted]" else exp.title,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Paid by $payer • ${formatShortDateTime(exp.expenseDateMillis)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.mutedText,
                        )
                        if (exp.productItems.isNotEmpty()) {
                            val prodPreview = exp.productItems.joinToString(" • ") { prod ->
                                val viewerShare = prod.shares.firstOrNull { it.memberId == data.viewingMember.id }?.sharePaise ?: 0L
                                if (data.viewingMember.id in prod.participantIds || viewerShare > 0L) {
                                    "${prod.name} (${LedgerCalculator.formatInr(viewerShare)})"
                                } else {
                                    "${prod.name} (Not involved)"
                                }
                            }
                            Text(
                                text = prodPreview,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        text = LedgerCalculator.formatInr(exp.amountPaise),
                        style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize),
                    )
                }
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SectionEditorDialog(
    data: FlatWorkspaceData,
    existing: ExpenseSection?,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        iconKey: String,
        accentHex: Long,
        description: String?,
        defaultParticipantIds: List<String>,
        dueDayOfMonth: Long,
        nextDueDateMillis: Long,
        recurrence: RecurrenceType,
        archived: Boolean,
    ) -> Unit,
) {
    val activeMembers = remember(data.members) { data.members.filter { it.active }.ifEmpty { data.members } }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var description by remember { mutableStateOf(existing?.description ?: "") }
    var iconKey by remember { mutableStateOf(existing?.iconKey ?: "receipt") }
    var accentHex by remember { mutableLongStateOf(existing?.accentHex ?: SectionAccentOptions.first()) }
    var recurrence by remember { mutableStateOf(existing?.recurrenceType ?: RecurrenceType.NONE) }
    var nextDueDateMillis by remember { mutableLongStateOf(existing?.nextDueDateMillis ?: 0L) }
    var archived by remember { mutableStateOf(existing?.archived ?: false) }
    var showDuePicker by remember { mutableStateOf(false) }

    val selectedDefaults = remember {
        mutableStateMapOf<String, Boolean>().apply {
            val initIds = existing?.defaultParticipantIds?.takeIf { it.isNotEmpty() }
                ?: activeMembers.map { it.id }
            activeMembers.forEach { put(it.id, it.id in initIds) }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(if (existing == null) "Create Section" else "Edit Section") },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close")
                        }
                    },
                    actions = {
                        Button(
                            onClick = {
                                if (name.isNotBlank()) {
                                    val dueDay = if (nextDueDateMillis > 0L) {
                                        java.util.Calendar.getInstance().apply { timeInMillis = nextDueDateMillis }
                                            .get(java.util.Calendar.DAY_OF_MONTH).toLong()
                                    } else 0L
                                    onSave(
                                        name,
                                        iconKey,
                                        accentHex,
                                        description.ifBlank { null },
                                        activeMembers.filter { selectedDefaults[it.id] == true }.map { it.id },
                                        dueDay,
                                        nextDueDateMillis,
                                        recurrence,
                                        archived,
                                    )
                                }
                            },
                            modifier = Modifier.padding(end = 8.dp).testTag("save_section_button"),
                        ) {
                            Text("Save")
                        }
                    },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Section Name") },
                    placeholder = { Text("e.g., Zomato Orders, Internet Bill, Weekend Party") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("section_name_input"),
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (optional)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("Icon", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SectionIconOptions.forEach { (key, label) ->
                        FilterChip(
                            selected = iconKey == key,
                            onClick = { iconKey = key },
                            leadingIcon = { Icon(sectionIconForKey(key), contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text(label) },
                        )
                    }
                }

                Text("Accent Color", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionAccentOptions.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .clickable { accentHex = hex },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (accentHex == hex) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                            }
                        }
                    }
                }

                Text("Recurrence & Bill Due Date", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecurrenceType.entries.forEach { rec ->
                        FilterChip(
                            selected = recurrence == rec,
                            onClick = { recurrence = rec },
                            label = { Text(rec.label) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { showDuePicker = true }) {
                        Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (nextDueDateMillis > 0L) "Due: ${formatShortDate(nextDueDateMillis)}" else "Set Due Date")
                    }
                    if (nextDueDateMillis > 0L) {
                        TextButton(onClick = { nextDueDateMillis = 0L }) { Text("Clear") }
                    }
                }

                Text("Default Participants", style = MaterialTheme.typography.labelLarge)
                activeMembers.forEach { member ->
                    val checked = selectedDefaults[member.id] == true
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedDefaults[member.id] = !checked },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = { selectedDefaults[member.id] = it })
                        Text(member.name, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                if (existing != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("Archive Section", style = MaterialTheme.typography.titleSmall)
                            Text("Hide from active dashboard without losing history.", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = archived, onCheckedChange = { archived = it })
                    }
                }
            }
        }
    }

    if (showDuePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = if (nextDueDateMillis > 0L) nextDueDateMillis else System.currentTimeMillis()
        )
        DatePickerDialog(
            onDismissRequest = { showDuePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { nextDueDateMillis = it }
                        showDuePicker = false
                    }
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDuePicker = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}
