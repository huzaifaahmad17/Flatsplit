package com.example.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.DeadlineStatus
import com.example.domain.LedgerCalculator
import com.example.domain.SectionLedgerSummary
import com.example.model.Expense
import com.example.model.PaymentStatus
import com.example.ui.components.DeadlinePill
import com.example.ui.components.FlatCard
import com.example.ui.components.MemberAvatar
import com.example.ui.components.SectionHeaderRow
import com.example.ui.components.StatusPill
import com.example.ui.components.formatShortDateTime
import com.example.ui.components.sectionIconForKey
import com.example.ui.theme.IndigoPrimary
import com.example.ui.theme.IndigoPrimaryDark
import com.example.ui.theme.LocalFlatSplitColors
import com.example.ui.theme.TabularAmountStyle
import com.example.viewmodel.FlatWorkspaceData
import kotlin.math.abs

@Composable
fun DashboardScreen(
    data: FlatWorkspaceData,
    onAddExpense: () -> Unit,
    onOpenExpenses: () -> Unit,
    onOpenSection: (SectionLedgerSummary) -> Unit,
    onOpenAllSections: () -> Unit,
    onOpenPayments: () -> Unit,
    onOpenExpenseEditor: (Expense) -> Unit,
    onViewReceipt: (String, String) -> Unit,
    onSelectDemoMember: (String?) -> Unit,
    onClearDemoData: () -> Unit,
) {
    val semantic = LocalFlatSplitColors.current
    val memberMap = remember(data.members) { data.members.associateBy { it.id } }
    val summary = data.viewingMemberSummary
    val activeExpenses = remember(data.expenses) { data.expenses.filter { !it.deleted } }
    val urgentSections = remember(data.ledger.sectionSummaries) {
        data.ledger.sectionSummaries.filter {
            !it.section.archived &&
                (it.deadlineStatus == DeadlineStatus.OVERDUE || it.deadlineStatus == DeadlineStatus.DUE_SOON)
        }
    }
    val pendingPayments = remember(data.payments) {
        data.payments.filter { it.statusEnum == PaymentStatus.PENDING }
    }
    var showInvolvedProductsOnly by remember { mutableStateOf(false) }
    val productInvolvements = remember(data.expenses, data.viewingMember.id) {
        LedgerCalculator.computeMemberProductInvolvement(data.expenses, data.viewingMember.id)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Demo Flat Banner + Member Perspective Switcher (or People Dashboard Switcher on live flats)
        if (data.activeFlat.demoFlat) {
            item {
                DemoModeBanner(
                    data = data,
                    onSelectMember = onSelectDemoMember,
                    onClearDemo = onClearDemoData,
                )
            }
        } else if (data.viewingMember.id != data.currentUserMember.id) {
            item {
                FlatCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onSelectDemoMember(null) },
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Viewing ${data.viewingMember.name}'s Dashboard",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = "Return to You",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        // 2. Hero Individual Dashboard Card
        item {
            val net = summary?.netBalancePaise ?: 0L
            val netLabel = when {
                net > 0L -> "You will receive"
                net < 0L -> "You owe"
                else -> "All settled up"
            }
            val netAmount = LedgerCalculator.formatInr(abs(net))
            val netPillColor = when {
                net > 0L -> Color(0xFF10B981)
                net < 0L -> Color(0xFFFB7185)
                else -> Color.White.copy(alpha = 0.2f)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(IndigoPrimary, IndigoPrimaryDark)
                        )
                    )
                    .padding(20.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "${data.viewingMember.name}'s Net Balance",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(alpha = 0.85f),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (net == 0L) "₹0" else netAmount,
                                style = TabularAmountStyle.copy(
                                    fontSize = MaterialTheme.typography.displaySmall.fontSize,
                                ),
                                color = Color.White,
                            )
                        }
                        Surface(
                            color = netPillColor,
                            shape = RoundedCornerShape(999.dp),
                        ) {
                            Text(
                                text = netLabel,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HeroMetricBox(
                            label = "You Paid",
                            value = LedgerCalculator.formatInr(summary?.totalPaidPaise ?: 0L),
                            modifier = Modifier.weight(1f),
                        )
                        HeroMetricBox(
                            label = "Your Share",
                            value = LedgerCalculator.formatInr(summary?.totalSharePaise ?: 0L),
                            modifier = Modifier.weight(1f),
                        )
                        HeroMetricBox(
                            label = "Total Flat",
                            value = LedgerCalculator.formatInr(data.ledger.totalExpensesPaise),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // 3. Urgent Deadlines & Pending Settlements Alerts
        if (urgentSections.isNotEmpty() || pendingPayments.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (urgentSections.isNotEmpty()) {
                        FlatCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onOpenSection(urgentSections.first()) },
                            containerColor = semantic.pendingContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.NotificationsActive,
                                    contentDescription = "Upcoming bill deadline",
                                    tint = semantic.onPendingContainer,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${urgentSections.size} Bill Deadline${if (urgentSections.size > 1) "s" else ""} Need Attention",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = semantic.onPendingContainer,
                                    )
                                    Text(
                                        text = urgentSections.joinToString(" • ") {
                                            "${it.section.name} (${it.deadlineStatus.label})"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = semantic.onPendingContainer.copy(alpha = 0.85f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    if (pendingPayments.isNotEmpty()) {
                        FlatCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dashboard_pending_payments_card"),
                            onClick = onOpenPayments,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Payments,
                                    contentDescription = "Pending payment confirmation",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${pendingPayments.size} Pending Settlement${if (pendingPayments.size > 1) "s" else ""} (${LedgerCalculator.formatInr(data.ledger.totalPendingSettlementPaise)})",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                    Text(
                                        text = "Tap to review and confirm receipt before updating balances.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Flatmates Summary (Flexible N-member breakdown — tap any person to inspect their dashboard)
        item {
            SectionHeaderRow(
                title = "${data.ledger.memberSummaries.size}-Member Flat Summary",
                actionLabel = "Settle",
                onActionClick = onOpenPayments,
            )
            Text(
                text = "Tap any roommate below to view their dashboard & product involvement.",
                style = MaterialTheme.typography.labelSmall,
                color = semantic.mutedText,
            )
            Spacer(Modifier.height(8.dp))
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    data.ledger.memberSummaries.forEachIndexed { index, mSummary ->
                        val isViewing = mSummary.member.id == data.viewingMember.id
                        val isSelf = mSummary.member.id == data.currentUserMember.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onSelectDemoMember(if (isSelf) null else mSummary.member.id)
                                }
                                .padding(vertical = 4.dp, horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MemberAvatar(
                                name = mSummary.member.name,
                                colorHex = mSummary.member.avatarColorHex,
                                photoUrl = if (mSummary.member.linkedUid == data.userProfile?.uid) data.userProfile?.photoUrl else null,
                                size = 38.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = mSummary.member.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (isViewing) {
                                        Spacer(Modifier.width(6.dp))
                                        StatusPill(
                                            text = if (isSelf) "You" else "Viewing",
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                Text(
                                    text = "Paid ${LedgerCalculator.formatInr(mSummary.totalPaidPaise)} • Share ${LedgerCalculator.formatInr(mSummary.totalSharePaise)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.mutedText,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                val net = mSummary.netBalancePaise
                                val color = when {
                                    net > 0L -> semantic.positive
                                    net < 0L -> semantic.negative
                                    else -> semantic.mutedText
                                }
                                Text(
                                    text = LedgerCalculator.formatInr(net, includeSign = true),
                                    style = TabularAmountStyle.copy(
                                        fontSize = MaterialTheme.typography.titleSmall.fontSize,
                                    ),
                                    color = color,
                                )
                                Text(
                                    text = when {
                                        net > 0L -> "receives"
                                        net < 0L -> "owes"
                                        else -> "settled"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.mutedText,
                                )
                            }
                        }
                        if (index < data.ledger.memberSummaries.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant)
                            )
                        }
                    }
                }
            }
        }

        // 4b. Product Involvement Breakdown for Viewing Person
        if (productInvolvements.isNotEmpty()) {
            item {
                val visibleProducts = if (showInvolvedProductsOnly) {
                    productInvolvements.filter { it.isInvolved }
                } else {
                    productInvolvements
                }
                SectionHeaderRow(
                    title = "${data.viewingMember.name}'s Product Involvement",
                    actionLabel = "All Bills",
                    onActionClick = onOpenExpenses,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !showInvolvedProductsOnly,
                        onClick = { showInvolvedProductsOnly = false },
                        label = { Text("All Products (${productInvolvements.size})") },
                    )
                    FilterChip(
                        selected = showInvolvedProductsOnly,
                        onClick = { showInvolvedProductsOnly = true },
                        label = { Text("Involved (${productInvolvements.count { it.isInvolved }})") },
                    )
                }
                Spacer(Modifier.height(8.dp))
                FlatCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (visibleProducts.isEmpty()) {
                            Text(
                                text = "${data.viewingMember.name} is not involved in any itemized products yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.mutedText,
                            )
                        } else {
                            visibleProducts.take(10).forEachIndexed { idx, entry ->
                                val involvedNames = entry.involvedMemberIds
                                    .mapNotNull { id -> memberMap[id]?.name }
                                    .joinToString(", ")
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${entry.productName} (${LedgerCalculator.formatInr(entry.productAmountPaise)})",
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${entry.expenseTitle} • Involved: $involvedNames",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = semantic.mutedText,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    StatusPill(
                                        text = if (entry.isInvolved) {
                                            "Share ${LedgerCalculator.formatInr(entry.memberSharePaise)}"
                                        } else {
                                            "Not involved"
                                        },
                                        containerColor = if (entry.isInvolved) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                        contentColor = if (entry.isInvolved) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            semantic.mutedText
                                        },
                                    )
                                }
                                if (idx < minOf(visibleProducts.lastIndex, 9)) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(1.dp)
                                            .background(MaterialTheme.colorScheme.outlineVariant)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Active Expense Sections
        item {
            val activeSections = data.ledger.sectionSummaries.filter { !it.section.archived }
            SectionHeaderRow(
                title = "Active Expense Sections (${activeSections.size})",
                actionLabel = "All Sections",
                onActionClick = onOpenAllSections,
            )
            Spacer(Modifier.height(8.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(activeSections, key = { it.section.id }) { secSummary ->
                    val accent = Color(secSummary.section.accentHex)
                    FlatCard(
                        modifier = Modifier.width(196.dp),
                        onClick = { onOpenSection(secSummary) },
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(accent.copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = sectionIconForKey(secSummary.section.iconKey),
                                        contentDescription = secSummary.section.name,
                                        tint = accent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Text(
                                    text = "${secSummary.expenseCount} bills",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.mutedText,
                                )
                            }
                            Text(
                                text = secSummary.section.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = LedgerCalculator.formatInr(secSummary.totalSpentPaise),
                                style = TabularAmountStyle.copy(
                                    fontSize = MaterialTheme.typography.titleMedium.fontSize,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (secSummary.section.nextDueDateMillis > 0L) {
                                DeadlinePill(secSummary.deadlineStatus, secSummary.section.nextDueDateMillis)
                            }
                        }
                    }
                }
            }
        }

        // 6. Recent Transactions
        item {
            SectionHeaderRow(
                title = "Recent Transactions",
                actionLabel = "View All",
                onActionClick = onOpenExpenses,
            )
        }

        if (activeExpenses.isEmpty()) {
            item {
                FlatCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Image(
                            painter = painterResource(R.drawable.img_empty_ledger),
                            contentDescription = "Empty flat ledger illustration",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp)
                                .clip(MaterialTheme.shapes.medium),
                            contentScale = ContentScale.Crop,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text("No expenses recorded yet", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Tap + Add Expense to log your first flat bill or food order.",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.mutedText,
                        )
                        OutlinedButton(onClick = onAddExpense) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add First Expense")
                        }
                    }
                }
            }
        } else {
            items(activeExpenses.take(6), key = { it.id }) { expense ->
                val payer = memberMap[expense.paidByMemberId]?.name ?: "Flatmate"
                val myShare = expense.participants.firstOrNull { it.memberId == data.viewingMember.id }?.sharePaise ?: 0L
                FlatCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onOpenExpenseEditor(expense) },
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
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
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Paid by $payer • ${expense.sectionName} • ${expense.participants.size} in split",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (expense.productItems.isNotEmpty()) {
                                val prodPreview = expense.productItems.joinToString(" • ") { prod ->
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
                            Text(
                                text = formatShortDateTime(expense.expenseDateMillis),
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.mutedText,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = LedgerCalculator.formatInr(expense.amountPaise),
                                style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (myShare > 0L) {
                                Text(
                                    text = "Your share ${LedgerCalculator.formatInr(myShare)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                Text(
                                    text = "Not included",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.mutedText,
                                )
                            }
                            if (!expense.receiptBase64.isNullOrBlank()) {
                                Text(
                                    text = "View Receipt",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = semantic.positive,
                                    modifier = Modifier
                                        .clickable { onViewReceipt(expense.title, expense.receiptBase64) }
                                        .padding(top = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }
}

@Composable
private fun HeroMetricBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = Color.White.copy(alpha = 0.14f),
        shape = MaterialTheme.shapes.small,
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.8f),
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DemoModeBanner(
    data: FlatWorkspaceData,
    onSelectMember: (String?) -> Unit,
    onClearDemo: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    FlatCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Sample Demo Flat • Preview any roommate",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                TextButton(
                    onClick = onClearDemo,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("clear_demo_data_button"),
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Clear Demo")
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.clickable { expanded = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Viewing as: ${data.viewingMember.name}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Icon(
                                Icons.Filled.ArrowDropDown,
                                contentDescription = "Switch roommate preview",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        data.members.filter { it.active }.forEach { member ->
                            DropdownMenuItem(
                                text = { Text(member.name) },
                                onClick = {
                                    onSelectMember(member.id)
                                    expanded = false
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
