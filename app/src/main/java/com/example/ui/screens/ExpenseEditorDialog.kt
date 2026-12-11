package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.LedgerCalculator
import com.example.model.Expense
import com.example.model.ExpenseParticipant
import com.example.model.ExpenseProductItem
import com.example.model.ExpenseSection
import com.example.model.SplitMode
import com.example.ui.components.FlatCard
import com.example.ui.components.formatShortDate
import com.example.ui.theme.LocalFlatSplitColors
import com.example.util.ReceiptImageUtils
import com.example.viewmodel.FlatWorkspaceData
import com.example.viewmodel.OrderScanUiState

private data class EditableProductRow(
    val id: String,
    val name: String,
    val amountInput: String,
    val selectedIds: Set<String>,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExpenseEditorDialog(
    data: FlatWorkspaceData,
    existing: Expense?,
    preselectedSectionId: String? = null,
    isSubmitting: Boolean,
    orderScanState: OrderScanUiState,
    onScanOrderScreenshot: (Bitmap) -> Unit,
    onResetOrderScanState: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        amountPaise: Long,
        paidByMemberId: String,
        section: ExpenseSection,
        category: String,
        notes: String?,
        expenseDateMillis: Long,
        splitMode: SplitMode,
        participants: List<ExpenseParticipant>,
        productItems: List<ExpenseProductItem>,
        foodOrder: Boolean,
        deliveryPlatform: String?,
        orderId: String?,
        itemDetails: String?,
        receiptBase64: String?,
    ) -> Unit,
) {
    val context = LocalContext.current
    val semantic = LocalFlatSplitColors.current
    val activeMembers = remember(data.members) { data.members.filter { it.active }.ifEmpty { data.members } }
    val activeSections = remember(data.sections) { data.sections.filter { !it.archived }.ifEmpty { data.sections } }

    val initialSection = remember(existing, preselectedSectionId, activeSections) {
        activeSections.firstOrNull { it.id == (existing?.sectionId ?: preselectedSectionId) }
            ?: activeSections.first()
    }

    var title by remember { mutableStateOf(existing?.title ?: "") }
    var amountInput by remember {
        mutableStateOf(
            if (existing != null) {
                if (existing.amountPaise % 100L == 0L) (existing.amountPaise / 100L).toString()
                else String.format(java.util.Locale.US, "%.2f", existing.amountPaise / 100.0)
            } else ""
        )
    }
    var paidByMemberId by remember { mutableStateOf(existing?.paidByMemberId ?: data.viewingMember.id) }
    var selectedSection by remember { mutableStateOf(initialSection) }
    var category by remember { mutableStateOf(existing?.category ?: initialSection.name) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var expenseDateMillis by remember { mutableLongStateOf(existing?.expenseDateMillis ?: System.currentTimeMillis()) }
    var showDatePicker by remember { mutableStateOf(false) }

    var foodOrder by remember { mutableStateOf(existing?.foodOrder ?: false) }
    var deliveryPlatform by remember { mutableStateOf(existing?.deliveryPlatform ?: "Swiggy") }
    var orderId by remember { mutableStateOf(existing?.orderId ?: "") }
    var itemDetails by remember { mutableStateOf(existing?.itemDetails ?: "") }
    var receiptBase64 by remember { mutableStateOf(existing?.receiptBase64) }

    var splitMode by remember { mutableStateOf(existing?.splitModeEnum ?: SplitMode.SELECTED_EQUAL) }
    val selectedMemberIds = remember {
        mutableStateMapOf<String, Boolean>().apply {
            val defaultIds = existing?.participantIds
                ?: initialSection.defaultParticipantIds.takeIf { it.isNotEmpty() }
                ?: activeMembers.map { it.id }
            activeMembers.forEach { m -> put(m.id, m.id in defaultIds) }
        }
    }
    val exactInputs = remember {
        mutableStateMapOf<String, String>().apply {
            existing?.participants?.forEach { p ->
                put(p.memberId, (p.sharePaise / 100.0).let { if (p.sharePaise % 100L == 0L) (p.sharePaise / 100L).toString() else it.toString() })
            }
        }
    }
    val percentInputs = remember {
        mutableStateMapOf<String, String>().apply {
            existing?.participants?.forEach { p ->
                if (p.percentageBps > 0L) put(p.memberId, (p.percentageBps / 100.0).toString())
            }
        }
    }
    val shareUnitInputs = remember {
        mutableStateMapOf<String, Long>().apply {
            activeMembers.forEach { m ->
                val exUnits = existing?.participants?.firstOrNull { it.memberId == m.id }?.shareUnits ?: 1L
                put(m.id, exUnits.coerceAtLeast(1L))
            }
        }
    }

    val productRows = remember {
        mutableStateListOf<EditableProductRow>().apply {
            if (existing != null && existing.productItems.isNotEmpty()) {
                existing.productItems.forEachIndexed { idx, prod ->
                    val priceStr = if (prod.amountPaise % 100L == 0L) (prod.amountPaise / 100L).toString()
                    else String.format(java.util.Locale.US, "%.2f", prod.amountPaise / 100.0)
                    add(
                        EditableProductRow(
                            id = prod.id.ifBlank { "prod_${idx + 1}" },
                            name = prod.name,
                            amountInput = priceStr,
                            selectedIds = prod.participantIds.toSet(),
                        )
                    )
                }
            } else {
                val defaultIds = (existing?.participantIds
                    ?: initialSection.defaultParticipantIds.takeIf { it.isNotEmpty() }
                    ?: activeMembers.map { it.id }).toSet()
                add(
                    EditableProductRow(
                        id = "prod_1",
                        name = "",
                        amountInput = "",
                        selectedIds = defaultIds,
                    )
                )
            }
        }
    }

    var validationError by remember { mutableStateOf<String?>(null) }
    var sectionMenuExpanded by remember { mutableStateOf(false) }
    var payerMenuExpanded by remember { mutableStateOf(false) }
    var lastConsumedScanId by remember { mutableLongStateOf(0L) }
    var lastScanBannerCount by remember { mutableStateOf<Int?>(null) }

    val receiptPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            receiptBase64 = ReceiptImageUtils.encodeReceiptUriToBase64(context, uri)
        }
    }

    val orderScreenshotScannerPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val aiBitmap = ReceiptImageUtils.decodeUriToAiBitmap(context, uri)
            if (aiBitmap != null) {
                receiptBase64 = ReceiptImageUtils.encodeBitmapToBase64(aiBitmap)
                splitMode = SplitMode.ITEMS
                onScanOrderScreenshot(aiBitmap)
            } else {
                validationError = "Could not open the selected screenshot image."
            }
        }
    }

    LaunchedEffect(orderScanState) {
        if (orderScanState is OrderScanUiState.Success && orderScanState.scanId != lastConsumedScanId) {
            lastConsumedScanId = orderScanState.scanId
            val extracted = orderScanState.result
            splitMode = SplitMode.ITEMS
            if (title.isBlank()) {
                title = extracted.orderTitle
            }
            val knownPlatforms = listOf("Swiggy", "Zomato", "Zepto", "Blinkit", "Instamart")
            val matchedPlatform = extracted.platform?.let { raw ->
                knownPlatforms.firstOrNull { it.equals(raw, ignoreCase = true) }
            }
            if (matchedPlatform != null) {
                foodOrder = true
                deliveryPlatform = matchedPlatform
            }
            if (!extracted.orderId.isNullOrBlank() && orderId.isBlank()) {
                orderId = extracted.orderId
            }
            val onlyBlankStarter = productRows.size == 1 &&
                productRows[0].name.isBlank() &&
                productRows[0].amountInput.isBlank()
            if (onlyBlankStarter) {
                productRows.clear()
            }
            val baseSize = productRows.size
            extracted.products.forEachIndexed { idx, prod ->
                val priceStr = if (prod.pricePaise % 100L == 0L) (prod.pricePaise / 100L).toString()
                else String.format(java.util.Locale.US, "%.2f", prod.pricePaise / 100.0)
                productRows.add(
                    EditableProductRow(
                        id = "scan_${orderScanState.scanId}_${baseSize + idx}",
                        name = prod.name,
                        amountInput = priceStr,
                        selectedIds = emptySet(),
                    )
                )
            }
            lastScanBannerCount = extracted.products.size
            validationError = null
        }
    }

    val productSplitResult = remember(productRows.toList()) {
        val raw = productRows.mapIndexed { idx, row ->
            ExpenseProductItem(
                id = row.id.ifBlank { "prod_${idx + 1}" },
                name = row.name,
                amountPaise = LedgerCalculator.rupeesInputToPaise(row.amountInput) ?: 0L,
                participantIds = row.selectedIds.toList(),
            )
        }
        LedgerCalculator.calculateProductItemSplits(raw)
    }

    val parsedAmountPaise = if (splitMode == SplitMode.ITEMS) {
        productSplitResult.getOrNull()?.totalAmountPaise ?: 0L
    } else {
        LedgerCalculator.rupeesInputToPaise(amountInput) ?: 0L
    }
    val effectiveParticipants = if (splitMode == SplitMode.ALL_EQUAL) {
        activeMembers.map { it.id }
    } else {
        activeMembers.filter { selectedMemberIds[it.id] == true }.map { it.id }
    }

    val splitPreviewResult = remember(
        parsedAmountPaise,
        splitMode,
        effectiveParticipants,
        exactInputs.toMap(),
        percentInputs.toMap(),
        shareUnitInputs.toMap(),
    ) {
        if (splitMode == SplitMode.ITEMS) {
            Result.success(emptyList())
        } else if (parsedAmountPaise <= 0L) {
            Result.failure(IllegalArgumentException("Enter total ₹ amount to preview split."))
        } else {
            val exactMap = effectiveParticipants.associateWith { id ->
                LedgerCalculator.rupeesInputToPaise(exactInputs[id] ?: "") ?: 0L
            }
            val pctMap = effectiveParticipants.associateWith { id ->
                val v = percentInputs[id]?.trim()?.toDoubleOrNull() ?: 0.0
                (v * 100.0).toLong()
            }
            val unitMap = effectiveParticipants.associateWith { id ->
                shareUnitInputs[id] ?: 1L
            }
            LedgerCalculator.calculateSplits(
                amountPaise = parsedAmountPaise,
                splitMode = splitMode,
                selectedMemberIds = effectiveParticipants,
                exactPaiseByMember = exactMap,
                percentageBpsByMember = pctMap,
                shareUnitsByMember = unitMap,
            )
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            topBar = {
                TopAppBar(
                    title = { Text(if (existing == null) "Add Flat Expense" else "Edit Expense") },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, contentDescription = "Close editor")
                        }
                    },
                    actions = {
                        Button(
                            onClick = {
                                if (title.isBlank()) {
                                    validationError = "Please enter an expense title."
                                    return@Button
                                }
                                if (splitMode == SplitMode.ITEMS) {
                                    val productSummary = productSplitResult.getOrElse { err ->
                                        validationError = err.message ?: "Check product names, prices, and flatmates."
                                        return@Button
                                    }
                                    validationError = null
                                    onSave(
                                        title,
                                        productSummary.totalAmountPaise,
                                        paidByMemberId,
                                        selectedSection,
                                        category,
                                        notes.ifBlank { null },
                                        expenseDateMillis,
                                        splitMode,
                                        productSummary.aggregatedParticipants,
                                        productSummary.resolvedProducts,
                                        foodOrder,
                                        if (foodOrder) deliveryPlatform else null,
                                        if (foodOrder) orderId.ifBlank { null } else null,
                                        if (foodOrder) itemDetails.ifBlank { null } else null,
                                        receiptBase64,
                                    )
                                } else {
                                    if (parsedAmountPaise <= 0L) {
                                        validationError = "Please enter a valid positive ₹ amount."
                                        return@Button
                                    }
                                    val participants = splitPreviewResult.getOrElse { err ->
                                        validationError = err.message ?: "Invalid split distribution."
                                        return@Button
                                    }
                                    validationError = null
                                    onSave(
                                        title,
                                        parsedAmountPaise,
                                        paidByMemberId,
                                        selectedSection,
                                        category,
                                        notes.ifBlank { null },
                                        expenseDateMillis,
                                        splitMode,
                                        participants,
                                        emptyList(),
                                        foodOrder,
                                        if (foodOrder) deliveryPlatform else null,
                                        if (foodOrder) orderId.ifBlank { null } else null,
                                        if (foodOrder) itemDetails.ifBlank { null } else null,
                                        receiptBase64,
                                    )
                                }
                            },
                            enabled = !isSubmitting,
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .testTag("save_expense_button"),
                        ) {
                            Text(if (isSubmitting) "Saving..." else "Save")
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
                if (validationError != null) {
                    Surface(
                        color = semantic.negativeContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = validationError ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.onNegativeContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                // Food / Delivery Order Switch Card
                FlatCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Restaurant, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("Online Food / Grocery Order", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Swiggy, Zomato, Zepto, Blinkit, Instamart",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.mutedText,
                                )
                            }
                        }
                        Switch(
                            checked = foodOrder,
                            onCheckedChange = { foodOrder = it },
                            modifier = Modifier.testTag("food_order_switch"),
                        )
                    }
                }

                if (foodOrder) {
                    FlatCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Delivery Platform", style = MaterialTheme.typography.labelLarge)
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf("Swiggy", "Zomato", "Zepto", "Blinkit", "Instamart", "Other").forEach { plat ->
                                    FilterChip(
                                        selected = deliveryPlatform == plat,
                                        onClick = { deliveryPlatform = plat },
                                        label = { Text(plat) },
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = orderId,
                                onValueChange = { orderId = it },
                                label = { Text("Order ID (optional)") },
                                placeholder = { Text("e.g., SWG-49201") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = itemDetails,
                                onValueChange = { itemDetails = it },
                                label = { Text("Itemized breakdown (optional)") },
                                placeholder = { Text("e.g., Rahul: Paneer Bowl ₹200, Aman: Roll ₹150") },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Expense Title") },
                    placeholder = { Text(if (foodOrder) "e.g., Swiggy Dinner" else "e.g., Weekly Groceries") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("expense_title_input"),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val displayedAmount = if (splitMode == SplitMode.ITEMS) {
                        val totalP = productRows.sumOf { LedgerCalculator.rupeesInputToPaise(it.amountInput) ?: 0L }
                        if (totalP == 0L) "0"
                        else if (totalP % 100L == 0L) (totalP / 100L).toString()
                        else String.format(java.util.Locale.US, "%.2f", totalP / 100.0)
                    } else {
                        amountInput
                    }
                    OutlinedTextField(
                        value = displayedAmount,
                        onValueChange = { if (splitMode != SplitMode.ITEMS) amountInput = it },
                        readOnly = splitMode == SplitMode.ITEMS,
                        label = {
                            Text(if (splitMode == SplitMode.ITEMS) "Total from Products (₹)" else "Amount (₹)")
                        },
                        placeholder = { Text("1000") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("expense_amount_input"),
                    )

                    OutlinedButton(
                        onClick = { showDatePicker = true },
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp),
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(formatShortDate(expenseDateMillis), maxLines = 1)
                    }
                }

                // Paid By & Section Selectors
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ExposedDropdownMenuBox(
                        expanded = payerMenuExpanded,
                        onExpandedChange = { payerMenuExpanded = it },
                        modifier = Modifier.weight(1f),
                    ) {
                        val payerName = activeMembers.firstOrNull { it.id == paidByMemberId }?.name ?: "Select"
                        OutlinedTextField(
                            value = payerName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Paid By") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = payerMenuExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenu(
                            expanded = payerMenuExpanded,
                            onDismissRequest = { payerMenuExpanded = false },
                        ) {
                            activeMembers.forEach { member ->
                                DropdownMenuItem(
                                    text = { Text(member.name) },
                                    onClick = {
                                        paidByMemberId = member.id
                                        payerMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }

                    ExposedDropdownMenuBox(
                        expanded = sectionMenuExpanded,
                        onExpandedChange = { sectionMenuExpanded = it },
                        modifier = Modifier.weight(1f),
                    ) {
                        OutlinedTextField(
                            value = selectedSection.name,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Section") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = sectionMenuExpanded) },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenu(
                            expanded = sectionMenuExpanded,
                            onDismissRequest = { sectionMenuExpanded = false },
                        ) {
                            activeSections.forEach { sec ->
                                DropdownMenuItem(
                                    text = { Text(sec.name) },
                                    onClick = {
                                        selectedSection = sec
                                        category = sec.name
                                        sectionMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Category") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Flexible Split Section
                FlatCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Split Method & Participants", style = MaterialTheme.typography.titleSmall)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SplitMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = splitMode == mode,
                                    onClick = { splitMode = mode },
                                    label = { Text(mode.label) },
                                    modifier = Modifier.testTag("split_mode_${mode.name.lowercase()}"),
                                )
                            }
                        }

                        if (splitMode == SplitMode.ITEMS) {
                            Text(
                                text = "Assign each product (e.g. 5kg Rice, Egg Tray) to only the flatmates involved in it.",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.mutedText,
                            )
                        }

                        // Upload Order Screenshot right inside the split section to auto-add all products
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Add Products from Order Screenshot",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                                Text(
                                    text = "Upload your Swiggy, Zomato, Zepto, Blinkit or bill screenshot. Every product in the order will be added automatically so you can choose who is involved in each one.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Button(
                                        onClick = {
                                            orderScreenshotScannerPicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        enabled = orderScanState !is OrderScanUiState.Scanning,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("scan_order_screenshot_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DocumentScanner,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (orderScanState is OrderScanUiState.Scanning) "Scanning..." else "Upload Order Screenshot",
                                            maxLines = 1,
                                        )
                                    }
                                    if (!receiptBase64.isNullOrBlank() && orderScanState !is OrderScanUiState.Scanning) {
                                        OutlinedButton(
                                            onClick = {
                                                val bmp = ReceiptImageUtils.decodeBase64ToBitmap(receiptBase64)
                                                if (bmp != null) {
                                                    splitMode = SplitMode.ITEMS
                                                    onScanOrderScreenshot(bmp)
                                                }
                                            },
                                            modifier = Modifier.testTag("rescan_attached_screenshot_button"),
                                        ) {
                                            Text("Scan Attached", maxLines = 1)
                                        }
                                    }
                                }

                                if (orderScanState is OrderScanUiState.Scanning) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    Text(
                                        text = "Detecting every product & price inside your order...",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }

                                if (orderScanState is OrderScanUiState.Error) {
                                    Surface(
                                        color = semantic.negativeContainer,
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = orderScanState.message,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = semantic.onNegativeContainer,
                                                modifier = Modifier.weight(1f),
                                            )
                                            TextButton(onClick = onResetOrderScanState) {
                                                Text("Dismiss")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (splitMode == SplitMode.ITEMS) {
                            if (lastScanBannerCount != null) {
                                Surface(
                                    color = semantic.positiveContainer,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "Added $lastScanBannerCount products from screenshot! Please tap who is involved in each product below.",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = semantic.onPositiveContainer,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(
                                            onClick = { lastScanBannerCount = null },
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Dismiss scan notice",
                                                tint = semantic.onPositiveContainer,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            productRows.forEachIndexed { index, row ->
                                Surface(
                                    color = MaterialTheme.colorScheme.background,
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = Icons.Filled.ShoppingBag,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "Product #${index + 1}",
                                                    style = MaterialTheme.typography.labelLarge,
                                                )
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                TextButton(
                                                    onClick = {
                                                        val allSelected = row.selectedIds.size == activeMembers.size
                                                        productRows[index] = row.copy(
                                                            selectedIds = if (allSelected) {
                                                                setOf(paidByMemberId)
                                                            } else {
                                                                activeMembers.map { it.id }.toSet()
                                                            }
                                                        )
                                                    },
                                                ) {
                                                    Text(
                                                        if (row.selectedIds.size == activeMembers.size) "Only Payer" else "All"
                                                    )
                                                }
                                                if (productRows.size > 1) {
                                                    IconButton(
                                                        onClick = { productRows.removeAt(index) },
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Delete,
                                                            contentDescription = "Remove product",
                                                            tint = semantic.negative,
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(
                                                value = row.name,
                                                onValueChange = { productRows[index] = row.copy(name = it) },
                                                label = { Text("Product Name") },
                                                placeholder = { Text("e.g., 5kg Rice / Egg Tray") },
                                                singleLine = true,
                                                modifier = Modifier
                                                    .weight(1.4f)
                                                    .testTag("product_name_input_$index"),
                                            )
                                            OutlinedTextField(
                                                value = row.amountInput,
                                                onValueChange = { productRows[index] = row.copy(amountInput = it) },
                                                label = { Text("Price (₹)") },
                                                placeholder = { Text("450") },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                singleLine = true,
                                                modifier = Modifier
                                                    .weight(0.9f)
                                                    .testTag("product_amount_input_$index"),
                                            )
                                        }

                                        val needsSelection = row.selectedIds.isEmpty()
                                        Text(
                                            text = if (needsSelection) {
                                                "Who is involved in '${row.name.ifBlank { "this product" }}'? Tap flatmates below:"
                                            } else {
                                                "Involved flatmates:"
                                            },
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (needsSelection) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            color = if (needsSelection) MaterialTheme.colorScheme.primary else semantic.mutedText,
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            activeMembers.forEach { member ->
                                                val isIn = member.id in row.selectedIds
                                                FilterChip(
                                                    selected = isIn,
                                                    onClick = {
                                                        val updated = row.selectedIds.toMutableSet()
                                                        if (isIn) updated.remove(member.id) else updated.add(member.id)
                                                        productRows[index] = row.copy(selectedIds = updated)
                                                    },
                                                    leadingIcon = if (isIn) {
                                                        {
                                                            Icon(
                                                                imageVector = Icons.Filled.Check,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(14.dp),
                                                            )
                                                        }
                                                    } else null,
                                                    label = { Text(member.name) },
                                                    modifier = Modifier.testTag("product_${index}_member_${member.id}"),
                                                )
                                            }
                                        }

                                        val rowPaise = LedgerCalculator.rupeesInputToPaise(row.amountInput) ?: 0L
                                        if (rowPaise > 0L && row.selectedIds.isNotEmpty()) {
                                            val eachPaise = rowPaise / row.selectedIds.size
                                            val names = activeMembers
                                                .filter { it.id in row.selectedIds }
                                                .joinToString(", ") { it.name }
                                            Text(
                                                text = "Involved: $names • ~${LedgerCalculator.formatInr(eachPaise)} each",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        } else if (needsSelection) {
                                            Text(
                                                text = "Tap at least one flatmate (or tap 'All' above).",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = semantic.negative,
                                            )
                                        }
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    productRows.add(
                                        EditableProductRow(
                                            id = "prod_${System.currentTimeMillis()}_${productRows.size + 1}",
                                            name = "",
                                            amountInput = "",
                                            selectedIds = activeMembers.map { it.id }.toSet(),
                                        )
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("add_product_row_button"),
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add Product")
                            }

                            val productSummary = productSplitResult.getOrNull()
                            if (productSummary != null) {
                                val byMember = productSummary.aggregatedParticipants.associateBy { it.memberId }
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = "Member Involvement Summary (${LedgerCalculator.formatInr(productSummary.totalAmountPaise)})",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                        activeMembers.forEach { member ->
                                            val share = byMember[member.id]?.sharePaise ?: 0L
                                            val prodNames = productSummary.resolvedProducts
                                                .filter { member.id in it.participantIds }
                                                .joinToString(", ") { it.name }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    text = if (share > 0L) "${member.name} ($prodNames)" else member.name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Text(
                                                    text = if (share > 0L) LedgerCalculator.formatInr(share) else "Not involved",
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = if (share > 0L) MaterialTheme.colorScheme.primary else semantic.mutedText,
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                productSplitResult.exceptionOrNull()?.let { err ->
                                    Text(
                                        text = err.message ?: "",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = semantic.negative,
                                    )
                                }
                            }
                        } else {
                            val previewShares = splitPreviewResult.getOrNull()?.associateBy { it.memberId } ?: emptyMap()
                            activeMembers.forEach { member ->
                                val isSelected = if (splitMode == SplitMode.ALL_EQUAL) true else (selectedMemberIds[member.id] == true)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = splitMode != SplitMode.ALL_EQUAL) {
                                            selectedMemberIds[member.id] = !isSelected
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = isSelected,
                                        enabled = splitMode != SplitMode.ALL_EQUAL,
                                        onCheckedChange = { checked -> selectedMemberIds[member.id] = checked },
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(member.name, style = MaterialTheme.typography.bodyMedium)
                                        val shareVal = previewShares[member.id]?.sharePaise
                                        if (isSelected && shareVal != null) {
                                            Text(
                                                text = "Share: ${LedgerCalculator.formatInr(shareVal)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                    if (isSelected) {
                                        when (splitMode) {
                                            SplitMode.EXACT -> {
                                                OutlinedTextField(
                                                    value = exactInputs[member.id] ?: "",
                                                    onValueChange = { exactInputs[member.id] = it },
                                                    label = { Text("₹") },
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    singleLine = true,
                                                    modifier = Modifier.width(105.dp),
                                                )
                                            }
                                            SplitMode.PERCENTAGE -> {
                                                OutlinedTextField(
                                                    value = percentInputs[member.id] ?: "",
                                                    onValueChange = { percentInputs[member.id] = it },
                                                    label = { Text("%") },
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    singleLine = true,
                                                    modifier = Modifier.width(90.dp),
                                                )
                                            }
                                            SplitMode.SHARES -> {
                                                val units = shareUnitInputs[member.id] ?: 1L
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    TextButton(
                                                        onClick = {
                                                            if (units > 1L) shareUnitInputs[member.id] = units - 1L
                                                        },
                                                    ) { Text("-") }
                                                    Text("${units}x", style = MaterialTheme.typography.titleSmall)
                                                    TextButton(
                                                        onClick = { shareUnitInputs[member.id] = units + 1L },
                                                    ) { Text("+") }
                                                }
                                            }
                                            else -> Unit
                                        }
                                    }
                                }
                            }

                            splitPreviewResult.exceptionOrNull()?.let { err ->
                                Text(
                                    text = err.message ?: "",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = semantic.negative,
                                )
                            }
                        }
                    }
                }

                // Notes & Receipt Attachment
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes / Description") },
                    placeholder = { Text("Add bill details or remarks...") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )

                FlatCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Receipt / Order Screenshot", style = MaterialTheme.typography.titleSmall)
                            Row {
                                if (receiptBase64 != null) {
                                    IconButton(onClick = { receiptBase64 = null }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Remove receipt", tint = semantic.negative)
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        receiptPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                ) {
                                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (receiptBase64 == null) "Attach Photo" else "Replace")
                                }
                            }
                        }
                        val previewBitmap = remember(receiptBase64) {
                            ReceiptImageUtils.decodeBase64ToImageBitmap(receiptBase64)
                        }
                        if (previewBitmap != null) {
                            Image(
                                bitmap = previewBitmap,
                                contentDescription = "Attached bill receipt preview",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = expenseDateMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { expenseDateMillis = it }
                        showDatePicker = false
                    }
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}
