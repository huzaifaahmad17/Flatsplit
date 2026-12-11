package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.domain.LedgerCalculator
import com.example.model.FlatMember
import com.example.model.Payment
import com.example.model.PaymentStatus
import com.example.ui.components.FlatCard
import com.example.ui.components.MemberAvatar
import com.example.ui.components.StatusPill
import com.example.ui.components.formatShortDateTime
import com.example.ui.theme.LocalFlatSplitColors
import com.example.ui.theme.TabularAmountStyle
import com.example.util.ReceiptImageUtils
import com.example.viewmodel.FlatWorkspaceData

@Composable
fun PaymentsScreen(
    data: FlatWorkspaceData,
    isSubmitting: Boolean,
    onRecordPayment: (
        from: FlatMember,
        to: FlatMember,
        amountPaise: Long,
        notes: String?,
        receiptBase64: String?,
        onDone: () -> Unit,
    ) -> Unit,
    onConfirmOrReject: (Payment, Boolean) -> Unit,
    onViewReceipt: (String, String) -> Unit,
) {
    val semantic = LocalFlatSplitColors.current
    val memberMap = remember(data.members) { data.members.associateBy { it.id } }
    val activeMembers = remember(data.members) { data.members.filter { it.active }.ifEmpty { data.members } }
    val pendingPayments = remember(data.payments) { data.payments.filter { it.statusEnum == PaymentStatus.PENDING } }
    val finalizedPayments = remember(data.payments) { data.payments.filter { it.statusEnum != PaymentStatus.PENDING } }

    var showRecordDialog by remember { mutableStateOf(false) }
    var prefillFrom by remember { mutableStateOf<FlatMember?>(null) }
    var prefillTo by remember { mutableStateOf<FlatMember?>(null) }
    var prefillAmountPaise by remember { mutableStateOf(0L) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FlatCard(modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Total Outstanding", style = MaterialTheme.typography.labelMedium, color = semantic.mutedText)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = LedgerCalculator.formatInr(data.ledger.totalOutstandingDebtPaise),
                            style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.headlineSmall.fontSize),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                FlatCard(modifier = Modifier.weight(1f), containerColor = semantic.pendingContainer.copy(alpha = 0.7f)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Awaiting Confirm", style = MaterialTheme.typography.labelMedium, color = semantic.onPendingContainer)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = LedgerCalculator.formatInr(data.ledger.totalPendingSettlementPaise),
                            style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.headlineSmall.fontSize),
                            color = semantic.onPendingContainer,
                        )
                    }
                }
            }
        }

        item {
            Button(
                onClick = {
                    prefillFrom = data.viewingMember
                    prefillTo = activeMembers.firstOrNull { it.id != data.viewingMember.id }
                    prefillAmountPaise = 0L
                    showRecordDialog = true
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("record_payment_button"),
            ) {
                Icon(Icons.Filled.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Record Manual / Partial Payment")
            }
        }

        // Pending Confirmations
        if (pendingPayments.isNotEmpty()) {
            item {
                Text(
                    text = "Pending Confirmations (${pendingPayments.size})",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            items(pendingPayments, key = { it.id }) { pay ->
                val fromM = memberMap[pay.fromMemberId]
                val toM = memberMap[pay.toMemberId]
                val canConfirm = pay.toMemberId == data.viewingMember.id || data.isCurrentUserAdmin
                FlatCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = semantic.pendingContainer.copy(alpha = 0.45f),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${fromM?.name ?: "Flatmate"} → ${toM?.name ?: "Flatmate"}",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = formatShortDateTime(pay.createdAt?.toDate()?.time ?: System.currentTimeMillis()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.mutedText,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = LedgerCalculator.formatInr(pay.amountPaise),
                                    style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize),
                                )
                                StatusPill(
                                    text = "Pending Receipt",
                                    containerColor = semantic.pendingContainer,
                                    contentColor = semantic.onPendingContainer,
                                )
                            }
                        }

                        if (!pay.notes.isNullOrBlank()) {
                            Text("Note: ${pay.notes}", style = MaterialTheme.typography.bodySmall)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!pay.receiptBase64.isNullOrBlank()) {
                                OutlinedButton(onClick = { onViewReceipt("Payment Proof", pay.receiptBase64) }) {
                                    Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Proof")
                                }
                            }
                            if (canConfirm) {
                                OutlinedButton(
                                    onClick = { onConfirmOrReject(pay, false) },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.negative),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Dispute")
                                }
                                Button(
                                    onClick = { onConfirmOrReject(pay, true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = semantic.positive),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("confirm_payment_${pay.id}"),
                                ) {
                                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Confirm")
                                }
                            } else {
                                Text(
                                    text = "Waiting for ${toM?.name ?: "recipient"} to confirm receipt.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.mutedText,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Who Owes Whom (Simplified Settlement Plan)
        item {
            Text("Who Owes Whom", style = MaterialTheme.typography.titleMedium)
        }
        if (data.ledger.simplifiedDebts.isEmpty()) {
            item {
                FlatCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = semantic.positive)
                        Spacer(Modifier.height(6.dp))
                        Text("Everyone is completely settled!", style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        } else {
            items(data.ledger.simplifiedDebts, key = { "${it.fromMember.id}_${it.toMember.id}" }) { debt ->
                FlatCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MemberAvatar(debt.fromMember.name, debt.fromMember.avatarColorHex, size = 34.dp)
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "owes",
                            tint = semantic.mutedText,
                            modifier = Modifier.padding(horizontal = 8.dp).size(16.dp),
                        )
                        MemberAvatar(debt.toMember.name, debt.toMember.avatarColorHex, size = 34.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${debt.fromMember.name} owes ${debt.toMember.name}",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = LedgerCalculator.formatInr(debt.amountPaise),
                                style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize),
                                color = semantic.negative,
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                prefillFrom = debt.fromMember
                                prefillTo = debt.toMember
                                prefillAmountPaise = debt.amountPaise
                                showRecordDialog = true
                            },
                        ) {
                            Text("Settle")
                        }
                    }
                }
            }
        }

        // Settlement History
        item {
            Text("Settlement History (${finalizedPayments.size})", style = MaterialTheme.typography.titleMedium)
        }
        items(finalizedPayments, key = { it.id }) { pay ->
            val fromName = memberMap[pay.fromMemberId]?.name ?: "Flatmate"
            val toName = memberMap[pay.toMemberId]?.name ?: "Flatmate"
            val confirmed = pay.statusEnum == PaymentStatus.CONFIRMED
            FlatCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("$fromName → $toName", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = formatShortDateTime(pay.updatedAt?.toDate()?.time ?: pay.createdAt?.toDate()?.time ?: 0L),
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.mutedText,
                        )
                        if (!pay.notes.isNullOrBlank()) {
                            Text(pay.notes, style = MaterialTheme.typography.bodySmall, color = semantic.mutedText)
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = LedgerCalculator.formatInr(pay.amountPaise),
                            style = TabularAmountStyle.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize),
                        )
                        Spacer(Modifier.height(4.dp))
                        StatusPill(
                            text = pay.statusEnum.label,
                            containerColor = if (confirmed) semantic.positiveContainer else semantic.negativeContainer,
                            contentColor = if (confirmed) semantic.onPositiveContainer else semantic.onNegativeContainer,
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }

    if (showRecordDialog && activeMembers.size >= 2) {
        RecordPaymentDialog(
            members = activeMembers,
            initialFrom = prefillFrom ?: data.viewingMember,
            initialTo = prefillTo ?: activeMembers.first { it.id != data.viewingMember.id },
            initialAmountPaise = prefillAmountPaise,
            isSubmitting = isSubmitting,
            onDismiss = { showRecordDialog = false },
            onSubmit = { from, to, paise, notes, receipt ->
                onRecordPayment(from, to, paise, notes, receipt) {
                    showRecordDialog = false
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecordPaymentDialog(
    members: List<FlatMember>,
    initialFrom: FlatMember,
    initialTo: FlatMember,
    initialAmountPaise: Long,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (FlatMember, FlatMember, Long, String?, String?) -> Unit,
) {
    val context = LocalContext.current
    var fromMember by remember { mutableStateOf(initialFrom) }
    var toMember by remember {
        mutableStateOf(
            if (initialTo.id != initialFrom.id) initialTo
            else members.first { it.id != initialFrom.id }
        )
    }
    var amountInput by remember {
        mutableStateOf(
            if (initialAmountPaise > 0L) {
                if (initialAmountPaise % 100L == 0L) (initialAmountPaise / 100L).toString()
                else String.format(java.util.Locale.US, "%.2f", initialAmountPaise / 100.0)
            } else ""
        )
    }
    var notes by remember { mutableStateOf("") }
    var receiptBase64 by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var fromExpanded by remember { mutableStateOf(false) }
    var toExpanded by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) {
            receiptBase64 = ReceiptImageUtils.encodeReceiptUriToBase64(context, uri)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Payment") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Supports partial or full payments. Balances update only after the receiver confirms.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (errorMsg != null) {
                    Text(errorMsg ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                ExposedDropdownMenuBox(expanded = fromExpanded, onExpandedChange = { fromExpanded = it }) {
                    OutlinedTextField(
                        value = fromMember.name,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("From (Payer)") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(fromExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = fromExpanded, onDismissRequest = { fromExpanded = false }) {
                        members.forEach { m ->
                            DropdownMenuItem(
                                text = { Text(m.name) },
                                onClick = {
                                    fromMember = m
                                    fromExpanded = false
                                },
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(expanded = toExpanded, onExpandedChange = { toExpanded = it }) {
                    OutlinedTextField(
                        value = toMember.name,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("To (Receiver)") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(toExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = toExpanded, onDismissRequest = { toExpanded = false }) {
                        members.forEach { m ->
                            DropdownMenuItem(
                                text = { Text(m.name) },
                                onClick = {
                                    toMember = m
                                    toExpanded = false
                                },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { amountInput = it },
                    label = { Text("Amount (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Reference / UPI Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (receiptBase64 == null) "Attach Payment Screenshot" else "Screenshot Attached ✓")
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                onClick = {
                    val paise = LedgerCalculator.rupeesInputToPaise(amountInput) ?: 0L
                    if (fromMember.id == toMember.id) {
                        errorMsg = "Select two different flatmates."
                        return@Button
                    }
                    if (paise <= 0L) {
                        errorMsg = "Enter a positive ₹ amount."
                        return@Button
                    }
                    errorMsg = null
                    onSubmit(fromMember, toMember, paise, notes.ifBlank { null }, receiptBase64)
                },
            ) {
                Text(if (isSubmitting) "Saving..." else "Submit Pending")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
