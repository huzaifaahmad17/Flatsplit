package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOutUser
import com.example.data.FirestoreFlatRepository
import com.example.model.Expense
import com.example.ui.components.FlatCard
import com.example.ui.components.MemberAvatar
import com.example.ui.components.ReceiptViewerDialog
import com.example.ui.screens.ActivityScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ExpenseEditorDialog
import com.example.ui.screens.ExpensesScreen
import com.example.ui.screens.PaymentsScreen
import com.example.ui.screens.ProfileAndQrScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SectionsScreen
import com.example.ui.theme.FlatSplitTheme
import com.example.ui.theme.LocalFlatSplitColors
import com.example.util.ReminderNotificationHelper
import com.example.util.configureAppCheck
import com.example.viewmodel.FlatSplitViewModel
import com.example.viewmodel.FlatUiState
import com.example.viewmodel.FlatWorkspaceData
import com.example.viewmodel.OrderScanUiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class AppRoute(
    val routeId: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val isPrimaryNav: Boolean,
) {
    DASHBOARD("dashboard", "Home", Icons.Filled.Dashboard, Icons.Outlined.Dashboard, true),
    EXPENSES("expenses", "Expenses", Icons.AutoMirrored.Filled.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong, true),
    SECTIONS("sections", "Sections", Icons.Filled.Category, Icons.Outlined.Category, true),
    PAYMENTS("payments", "Payments", Icons.Filled.Payments, Icons.Outlined.Payments, true),
    ACTIVITY("activity", "Activity", Icons.Filled.History, Icons.Outlined.History, true),
    REPORTS("reports", "Reports", Icons.Filled.BarChart, Icons.Outlined.BarChart, false),
    PROFILE("profile", "Profile & QR", Icons.Filled.Person, Icons.Outlined.Person, false),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        ReminderNotificationHelper.ensureChannel(this)
        setContent {
            FlatSplitTheme {
                FlatSplitRoot()
            }
        }
    }
}

private fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        trySend(firebaseAuth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

@Composable
private fun FlatSplitRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val authFlow = remember { Firebase.auth.authStateFlow() }
    val currentUser by authFlow.collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    if (currentUser == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        val uid = currentUser!!.uid
        key(uid) {
            val viewModel: FlatSplitViewModel = viewModel(
                key = "flatsplit_$uid",
                factory = viewModelFactory {
                    initializer {
                        FlatSplitViewModel(
                            repository = FirestoreFlatRepository(context.applicationContext),
                            currentUserId = uid,
                        )
                    }
                },
            )
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
            val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()
            val orderScanState by viewModel.orderScanState.collectAsStateWithLifecycle()

            when (val state = uiState) {
                is FlatUiState.Loading -> WorkspaceLoadingScreen()
                is FlatUiState.Error -> WorkspaceErrorScreen(
                    message = state.message,
                    onRetry = viewModel::retryInitialization,
                    onSignOut = { signOutUser(credentialManager, scope) },
                )
                is FlatUiState.Ready -> FlatSplitShell(
                    data = state.data,
                    actionMessage = actionMessage,
                    isSubmitting = isSubmitting,
                    orderScanState = orderScanState,
                    viewModel = viewModel,
                    onSignOut = { signOutUser(credentialManager, scope) },
                )
            }
        }
    }
}

@Composable
private fun WorkspaceLoadingScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            Text(
                text = "Syncing your flat ledger...",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}

@Composable
private fun WorkspaceErrorScreen(
    message: String,
    onRetry: () -> Unit,
    onSignOut: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        FlatCard(modifier = Modifier.widthIn(max = 460.dp)) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Unable to sync workspace", style = MaterialTheme.typography.titleMedium)
                Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
                    Text("Retry Sync")
                }
                OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) {
                    Text("Sign Out")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FlatSplitShell(
    data: FlatWorkspaceData,
    actionMessage: String?,
    isSubmitting: Boolean,
    orderScanState: OrderScanUiState,
    viewModel: FlatSplitViewModel,
    onSignOut: () -> Unit,
) {
    var currentRoute by rememberSaveable { mutableStateOf(AppRoute.DASHBOARD) }
    var selectedSectionId by rememberSaveable { mutableStateOf<String?>(null) }
    var showExpenseEditor by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<Expense?>(null) }
    var editorPreselectedSectionId by remember { mutableStateOf<String?>(null) }
    var receiptPreview by remember { mutableStateOf<Pair<String, String>?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val semantic = LocalFlatSplitColors.current

    LaunchedEffect(actionMessage) {
        if (!actionMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(actionMessage)
            viewModel.clearMessage()
        }
    }

    if (currentRoute != AppRoute.DASHBOARD && !(currentRoute == AppRoute.SECTIONS && selectedSectionId != null)) {
        BackHandler {
            currentRoute = AppRoute.DASHBOARD
        }
    }

    val openNewExpense: (String?) -> Unit = { sectionId ->
        viewModel.resetOrderScanState()
        editingExpense = null
        editorPreselectedSectionId = sectionId
        showExpenseEditor = true
    }

    val openEditExpense: (Expense) -> Unit = { exp ->
        viewModel.resetOrderScanState()
        editingExpense = exp
        editorPreselectedSectionId = exp.sectionId
        showExpenseEditor = true
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val useRail = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxHeight(),
                ) {
                    Spacer(Modifier.height(12.dp))
                    AppRoute.entries.forEach { route ->
                        val selected = currentRoute == route
                        NavigationRailItem(
                            selected = selected,
                            onClick = {
                                if (route != AppRoute.SECTIONS) selectedSectionId = null
                                currentRoute = route
                            },
                            icon = {
                                Icon(
                                    imageVector = if (selected) route.selectedIcon else route.unselectedIcon,
                                    contentDescription = route.label,
                                )
                            },
                            label = { Text(route.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                        title = {
                            Column {
                                Text(
                                    text = if (currentRoute == AppRoute.DASHBOARD) data.activeFlat.name else currentRoute.label,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${data.activeFlat.name} • ${data.members.count { it.active }} flatmates",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.mutedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { currentRoute = AppRoute.REPORTS },
                                modifier = Modifier.testTag("nav_reports_button"),
                            ) {
                                Icon(
                                    imageVector = if (currentRoute == AppRoute.REPORTS) Icons.Filled.BarChart else Icons.Outlined.BarChart,
                                    contentDescription = "Reports & Analytics",
                                    tint = if (currentRoute == AppRoute.REPORTS) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .padding(end = 10.dp)
                                    .clickable { currentRoute = AppRoute.PROFILE }
                                    .padding(4.dp)
                                    .testTag("nav_profile_button"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MemberAvatar(
                                    name = data.viewingMember.name,
                                    colorHex = data.viewingMember.avatarColorHex,
                                    photoUrl = if (data.viewingMember.id == data.currentUserMember.id) data.userProfile?.photoUrl else null,
                                    size = 34.dp,
                                )
                            }
                        },
                    )
                },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            AppRoute.entries.filter { it.isPrimaryNav }.forEach { route ->
                                val selected = currentRoute == route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        if (route != AppRoute.SECTIONS) selectedSectionId = null
                                        currentRoute = route
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) route.selectedIcon else route.unselectedIcon,
                                            contentDescription = route.label,
                                        )
                                    },
                                    label = { Text(route.label, maxLines = 1) },
                                )
                            }
                        }
                    }
                },
                floatingActionButton = {
                    if (currentRoute == AppRoute.DASHBOARD || currentRoute == AppRoute.EXPENSES || currentRoute == AppRoute.SECTIONS) {
                        FloatingActionButton(
                            onClick = { openNewExpense(selectedSectionId) },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.testTag("fab_add_expense"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Add flat expense")
                        }
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 860.dp)
                            .fillMaxSize()
                            .align(Alignment.TopCenter),
                    ) {
                        when (currentRoute) {
                            AppRoute.DASHBOARD -> DashboardScreen(
                                data = data,
                                onAddExpense = { openNewExpense(null) },
                                onOpenExpenses = { currentRoute = AppRoute.EXPENSES },
                                onOpenSection = { sec ->
                                    selectedSectionId = sec.section.id
                                    currentRoute = AppRoute.SECTIONS
                                },
                                onOpenAllSections = {
                                    selectedSectionId = null
                                    currentRoute = AppRoute.SECTIONS
                                },
                                onOpenPayments = { currentRoute = AppRoute.PAYMENTS },
                                onOpenExpenseEditor = openEditExpense,
                                onViewReceipt = { title, base64 -> receiptPreview = title to base64 },
                                onSelectDemoMember = viewModel::selectDemoPreviewMember,
                                onClearDemoData = { viewModel.clearDemoData(data) },
                            )
                            AppRoute.EXPENSES -> ExpensesScreen(
                                data = data,
                                onEditExpense = openEditExpense,
                                onSoftDeleteExpense = { exp, reason ->
                                    viewModel.softDeleteExpense(data, exp, reason)
                                },
                                onViewReceipt = { title, base64 -> receiptPreview = title to base64 },
                            )
                            AppRoute.SECTIONS -> SectionsScreen(
                                data = data,
                                selectedSectionId = selectedSectionId,
                                onSelectSectionId = { selectedSectionId = it },
                                onAddExpenseInSection = { sec -> openNewExpense(sec.id) },
                                onEditExpense = openEditExpense,
                                onSaveSection = { existing, name, iconKey, accentHex, desc, defIds, dueDay, nextDue, rec, archived, onDone ->
                                    viewModel.saveSection(
                                        data = data,
                                        existing = existing,
                                        name = name,
                                        iconKey = iconKey,
                                        accentHex = accentHex,
                                        description = desc,
                                        defaultParticipantIds = defIds,
                                        dueDayOfMonth = dueDay,
                                        nextDueDateMillis = nextDue,
                                        recurrence = rec,
                                        archived = archived,
                                        onSuccess = onDone,
                                    )
                                },
                            )
                            AppRoute.PAYMENTS -> PaymentsScreen(
                                data = data,
                                isSubmitting = isSubmitting,
                                onRecordPayment = { from, to, paise, notes, receipt, onDone ->
                                    viewModel.recordPayment(data, from, to, paise, notes, receipt, onDone)
                                },
                                onConfirmOrReject = { payment, confirm ->
                                    viewModel.confirmOrRejectPayment(data, payment, confirm)
                                },
                                onViewReceipt = { title, base64 -> receiptPreview = title to base64 },
                            )
                            AppRoute.ACTIVITY -> ActivityScreen(data = data)
                            AppRoute.REPORTS -> ReportsScreen(
                                data = data,
                                onExportMessage = viewModel::postMessage,
                            )
                            AppRoute.PROFILE -> ProfileAndQrScreen(
                                data = data,
                                isSubmitting = isSubmitting,
                                onSwitchFlat = viewModel::switchActiveFlat,
                                onCreateNewFlat = { name, roommates, onDone ->
                                    viewModel.createNewFlat(data, name, roommates, onDone)
                                },
                                onRenameFlat = { newName -> viewModel.renameFlat(data, newName) },
                                onClearDemoData = { viewModel.clearDemoData(data) },
                                onRefreshOtp = { viewModel.refreshInviteOtp(data) },
                                onJoinFlatByCode = { code, onDone ->
                                    viewModel.joinFlatByCode(data, code, onDone)
                                },
                                onAddMember = { name, email, role, onDone ->
                                    viewModel.addMember(data, name, email, role, onDone)
                                },
                                onToggleMemberActive = { target, active ->
                                    viewModel.setMemberActive(data, target, active)
                                },
                                onToggleReminders = viewModel::toggleReminders,
                                onPostMessage = viewModel::postMessage,
                                onSignOut = onSignOut,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showExpenseEditor && data.sections.isNotEmpty() && data.members.isNotEmpty()) {
        ExpenseEditorDialog(
            data = data,
            existing = editingExpense,
            preselectedSectionId = editorPreselectedSectionId,
            isSubmitting = isSubmitting,
            orderScanState = orderScanState,
            onScanOrderScreenshot = viewModel::scanOrderScreenshot,
            onResetOrderScanState = viewModel::resetOrderScanState,
            onDismiss = {
                viewModel.resetOrderScanState()
                showExpenseEditor = false
                editingExpense = null
            },
            onSave = { title, amountPaise, paidById, section, category, notes, dateMillis, splitMode, participants, productItems, foodOrder, platform, orderId, itemDetails, receipt ->
                viewModel.saveExpense(
                    data = data,
                    existing = editingExpense,
                    title = title,
                    amountPaise = amountPaise,
                    paidByMemberId = paidById,
                    section = section,
                    category = category,
                    notes = notes,
                    expenseDateMillis = dateMillis,
                    splitMode = splitMode,
                    participants = participants,
                    productItems = productItems,
                    foodOrder = foodOrder,
                    deliveryPlatform = platform,
                    orderId = orderId,
                    itemDetails = itemDetails,
                    receiptBase64 = receipt,
                    onSuccess = {
                        viewModel.resetOrderScanState()
                        showExpenseEditor = false
                        editingExpense = null
                    },
                )
            },
        )
    }

    receiptPreview?.let { (title, base64) ->
        ReceiptViewerDialog(
            title = title,
            receiptBase64 = base64,
            onDismiss = { receiptPreview = null },
        )
    }
}
