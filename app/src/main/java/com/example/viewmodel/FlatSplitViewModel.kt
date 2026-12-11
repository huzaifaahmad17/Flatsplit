package com.example.viewmodel

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ExtractedOrderResult
import com.example.ai.OrderScreenshotScanner
import com.example.data.FirestoreFlatRepository
import com.example.data.friendlyFirestoreMessage
import com.example.domain.FlatLedgerSnapshot
import com.example.domain.LedgerCalculator
import com.example.domain.MemberLedgerSummary
import com.example.model.ActivityLog
import com.example.model.Expense
import com.example.model.ExpenseParticipant
import com.example.model.ExpenseProductItem
import com.example.model.ExpenseSection
import com.example.model.Flat
import com.example.model.FlatMember
import com.example.model.MemberRole
import com.example.model.Payment
import com.example.model.RecurrenceType
import com.example.model.SplitMode
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface OrderScanUiState {
    data object Idle : OrderScanUiState
    data object Scanning : OrderScanUiState
    data class Success(
        val scanId: Long,
        val result: ExtractedOrderResult,
    ) : OrderScanUiState
    data class Error(val message: String) : OrderScanUiState
}

sealed interface FlatUiState {
    data object Loading : FlatUiState
    data class Ready(val data: FlatWorkspaceData) : FlatUiState
    data class Error(val message: String) : FlatUiState
}

data class FlatWorkspaceData(
    val userProfile: UserProfile?,
    val allFlats: List<Flat>,
    val activeFlat: Flat,
    val members: List<FlatMember>,
    val currentUserMember: FlatMember,
    val viewingMember: FlatMember,
    val isCurrentUserAdmin: Boolean,
    val sections: List<ExpenseSection>,
    val expenses: List<Expense>,
    val payments: List<Payment>,
    val activityLogs: List<ActivityLog>,
    val ledger: FlatLedgerSnapshot,
    val viewingMemberSummary: MemberLedgerSummary?,
)

@OptIn(ExperimentalCoroutinesApi::class)
class FlatSplitViewModel(
    private val repository: FirestoreFlatRepository,
    private val currentUserId: String,
) : ViewModel() {

    private val screenshotScanner = OrderScreenshotScanner()
    private val _orderScanState = MutableStateFlow<OrderScanUiState>(OrderScanUiState.Idle)
    val orderScanState: StateFlow<OrderScanUiState> = _orderScanState.asStateFlow()

    private val _demoPreviewMemberId = MutableStateFlow<String?>(null)
    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    private val _bootstrapped = MutableStateFlow(false)
    private val _bootstrapError = MutableStateFlow<String?>(null)
    private var lastSyncedMemberKey: String? = null

    init {
        retryInitialization()
    }

    fun retryInitialization() {
        val currentUser = Firebase.auth.currentUser
        if (currentUser != null && currentUser.uid == currentUserId) {
            _bootstrapped.value = false
            _bootstrapError.value = null
            viewModelScope.launch {
                val res = repository.ensureUserAndDefaultFlat(currentUser)
                res.onFailure { err ->
                    val msg = err.friendlyFirestoreMessage("Could not initialize your flat workspace.")
                    _bootstrapError.value = msg
                    _actionMessage.value = msg
                }
                _bootstrapped.value = true
            }
        } else {
            _bootstrapped.value = true
        }
    }

    val uiState: StateFlow<FlatUiState> = combine(
        _bootstrapped,
        _bootstrapError,
        repository.observeUserProfile(currentUserId),
        repository.observeUserFlats(currentUserId),
        _demoPreviewMemberId,
    ) { ready, bootError, profile, flats, previewMemberId ->
        Quint(ready, bootError, profile, flats, previewMemberId)
    }.flatMapLatest { (ready, bootError, profile, flats, previewMemberId) ->
        if (!ready) {
            flowOf<FlatUiState>(FlatUiState.Loading)
        } else {
            val activeFlat = flats.firstOrNull { it.id == profile?.activeFlatId } ?: flats.firstOrNull()
            if (activeFlat == null) {
                if (bootError != null) {
                    flowOf<FlatUiState>(FlatUiState.Error(bootError))
                } else {
                    flowOf<FlatUiState>(FlatUiState.Loading)
                }
            } else {
                // Keep subcollection memberUids synced when a new member joins via QR/OTP
                val syncKey = "${activeFlat.id}:${activeFlat.memberUids.sorted().joinToString(",")}"
                if (activeFlat.adminUids.contains(currentUserId) && lastSyncedMemberKey != syncKey) {
                    lastSyncedMemberKey = syncKey
                    viewModelScope.launch {
                        repository.syncMemberUidsAcrossFlat(activeFlat)
                    }
                }

                combine(
                    repository.observeMembers(activeFlat.id),
                    repository.observeSections(activeFlat.id),
                    repository.observeExpenses(activeFlat.id),
                    repository.observePayments(activeFlat.id),
                    repository.observeActivityLogs(activeFlat.id),
                ) { members, sections, expenses, payments, logs ->
                    val fallbackMember = FlatMember(
                        id = "mem_fallback",
                        name = profile?.displayName?.ifBlank { "Me" } ?: "Me",
                        linkedUid = currentUserId,
                        role = if (activeFlat.adminUids.contains(currentUserId)) MemberRole.ADMIN.name else MemberRole.MEMBER.name,
                        active = true,
                        memberUids = activeFlat.memberUids,
                    )
                    val selfMember = members.firstOrNull { it.linkedUid == currentUserId }
                        ?: members.firstOrNull()
                        ?: fallbackMember
                    val viewingMember = if (!previewMemberId.isNullOrBlank()) {
                        members.firstOrNull { it.id == previewMemberId } ?: selfMember
                    } else {
                        selfMember
                    }
                    val ledger = LedgerCalculator.computeFlatLedger(
                        members = members,
                        sections = sections,
                        expenses = expenses,
                        payments = payments,
                    )
                    val viewingSummary = ledger.memberSummaries.firstOrNull { it.member.id == viewingMember.id }
                    FlatUiState.Ready(
                        FlatWorkspaceData(
                            userProfile = profile,
                            allFlats = flats,
                            activeFlat = activeFlat,
                            members = members,
                            currentUserMember = selfMember,
                            viewingMember = viewingMember,
                            isCurrentUserAdmin = activeFlat.adminUids.contains(currentUserId),
                            sections = sections,
                            expenses = expenses,
                            payments = payments,
                            activityLogs = logs,
                            ledger = ledger,
                            viewingMemberSummary = viewingSummary,
                        )
                    ) as FlatUiState
                }
            }
        }
    }.catch { error ->
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        val rootError = fsError ?: error
        Log.w("FlatSplitVM", "Error observing workspace", rootError)
        emit(FlatUiState.Error(rootError.friendlyFirestoreMessage("Unable to sync flat data.")))
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = FlatUiState.Loading,
    )

    fun clearMessage() {
        _actionMessage.value = null
    }

    fun postMessage(msg: String) {
        _actionMessage.value = msg
    }

    fun selectDemoPreviewMember(memberId: String?) {
        _demoPreviewMemberId.value = memberId
    }

    fun resetOrderScanState() {
        _orderScanState.value = OrderScanUiState.Idle
    }

    fun scanOrderScreenshot(bitmap: Bitmap) {
        viewModelScope.launch {
            _orderScanState.value = OrderScanUiState.Scanning
            try {
                val result = screenshotScanner.extractProductsFromScreenshot(bitmap)
                _orderScanState.value = OrderScanUiState.Success(
                    scanId = System.currentTimeMillis(),
                    result = result,
                )
            } catch (e: TimeoutCancellationException) {
                Log.e("FlatSplitVM", "Order screenshot scan timed out", e)
                _orderScanState.value = OrderScanUiState.Error(
                    "Screenshot scan timed out. Please check your connection and try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("FlatSplitVM", "Order screenshot scan failed", e)
                _orderScanState.value = OrderScanUiState.Error(
                    e.localizedMessage ?: "Failed to extract products from screenshot."
                )
            }
        }
    }

    fun saveExpense(
        data: FlatWorkspaceData,
        existing: Expense?,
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
        onSuccess: () -> Unit,
    ) {
        launchMutation(
            successMsg = if (existing == null) "Expense added and synced." else "Expense updated and logged.",
            onSuccess = onSuccess,
        ) {
            repository.saveExpense(
                flat = data.activeFlat,
                actor = data.viewingMember,
                members = data.members,
                existing = existing,
                title = title,
                amountPaise = amountPaise,
                paidByMemberId = paidByMemberId,
                section = section,
                category = category,
                notes = notes,
                expenseDateMillis = expenseDateMillis,
                splitMode = splitMode,
                participants = participants,
                productItems = productItems,
                foodOrder = foodOrder,
                deliveryPlatform = deliveryPlatform,
                orderId = orderId,
                itemDetails = itemDetails,
                receiptBase64 = receiptBase64,
            )
        }
    }

    fun softDeleteExpense(data: FlatWorkspaceData, expense: Expense, reason: String) {
        launchMutation("Expense marked deleted in Activity audit log.") {
            repository.softDeleteExpense(data.activeFlat, data.viewingMember, expense, reason)
        }
    }

    fun saveSection(
        data: FlatWorkspaceData,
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
        onSuccess: () -> Unit,
    ) {
        launchMutation(
            successMsg = if (existing == null) "Section '$name' created." else "Section '$name' updated.",
            onSuccess = onSuccess,
        ) {
            repository.saveSection(
                flat = data.activeFlat,
                actor = data.viewingMember,
                existing = existing,
                name = name,
                iconKey = iconKey,
                accentHex = accentHex,
                description = description,
                defaultParticipantIds = defaultParticipantIds,
                dueDayOfMonth = dueDayOfMonth,
                nextDueDateMillis = nextDueDateMillis,
                recurrence = recurrence,
                archived = archived,
            )
        }
    }

    fun recordPayment(
        data: FlatWorkspaceData,
        fromMember: FlatMember,
        toMember: FlatMember,
        amountPaise: Long,
        notes: String?,
        receiptBase64: String?,
        onSuccess: () -> Unit,
    ) {
        launchMutation("Payment recorded as Pending until ${toMember.name} confirms.", onSuccess) {
            repository.recordPayment(
                flat = data.activeFlat,
                actor = data.viewingMember,
                fromMember = fromMember,
                toMember = toMember,
                amountPaise = amountPaise,
                notes = notes,
                receiptBase64 = receiptBase64,
            )
        }
    }

    fun confirmOrRejectPayment(
        data: FlatWorkspaceData,
        payment: Payment,
        confirm: Boolean,
        note: String? = null,
    ) {
        val memberMap = data.members.associateBy { it.id }
        val fromName = memberMap[payment.fromMemberId]?.name ?: "Flatmate"
        val toName = memberMap[payment.toMemberId]?.name ?: "Flatmate"
        launchMutation(if (confirm) "Payment confirmed and balances updated." else "Payment marked disputed.") {
            repository.confirmOrRejectPayment(
                flat = data.activeFlat,
                actor = data.viewingMember,
                payment = payment,
                fromName = fromName,
                toName = toName,
                confirm = confirm,
                note = note,
            )
        }
    }

    fun addMember(
        data: FlatWorkspaceData,
        name: String,
        email: String?,
        role: MemberRole,
        onSuccess: () -> Unit,
    ) {
        launchMutation("Added $name to ${data.activeFlat.name}.", onSuccess) {
            repository.addFlatMember(
                flat = data.activeFlat,
                actor = data.viewingMember,
                memberName = name,
                memberEmail = email,
                role = role,
                existingCount = data.members.size,
            )
        }
    }

    fun setMemberActive(data: FlatWorkspaceData, target: FlatMember, active: Boolean) {
        launchMutation(if (active) "${target.name} restored." else "${target.name} deactivated.") {
            repository.setMemberActiveStatus(data.activeFlat, data.viewingMember, target, active)
        }
    }

    fun renameFlat(data: FlatWorkspaceData, newName: String) {
        launchMutation("Flat renamed to $newName.") {
            repository.updateFlatName(data.activeFlat, data.viewingMember, newName)
        }
    }

    fun refreshInviteOtp(data: FlatWorkspaceData) {
        launchMutation("Generated a fresh 6-digit OTP and QR invite.") {
            repository.refreshInviteOtp(data.activeFlat, data.viewingMember).map { }
        }
    }

    fun joinFlatByCode(data: FlatWorkspaceData, code: String, onSuccess: () -> Unit) {
        val name = data.userProfile?.displayName ?: Firebase.auth.currentUser?.displayName ?: "Roommate"
        val email = data.userProfile?.email ?: Firebase.auth.currentUser?.email
        launchMutation("Joined flat successfully!", onSuccess) {
            repository.joinFlatByInviteCode(code, name, email).map { }
        }
    }

    fun createNewFlat(
        data: FlatWorkspaceData,
        flatName: String,
        roommateNames: List<String>,
        onSuccess: () -> Unit,
    ) {
        val name = data.userProfile?.displayName ?: Firebase.auth.currentUser?.displayName ?: "Admin"
        val email = data.userProfile?.email ?: Firebase.auth.currentUser?.email
        _demoPreviewMemberId.value = null
        launchMutation("Created $flatName!", onSuccess) {
            repository.createNewFlat(flatName, roommateNames, name, email).map { }
        }
    }

    fun switchActiveFlat(flatId: String) {
        _demoPreviewMemberId.value = null
        launchMutation("Switched flat.") {
            repository.switchActiveFlat(flatId)
        }
    }

    fun clearDemoData(data: FlatWorkspaceData) {
        _demoPreviewMemberId.value = null
        launchMutation("Demo records cleared. Flat is ready for live tracking!") {
            repository.clearDemoData(data.activeFlat, data.currentUserMember)
        }
    }

    fun toggleReminders(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateRemindersPreference(enabled)
        }
    }

    private fun launchMutation(
        successMsg: String,
        onSuccess: () -> Unit = {},
        block: suspend () -> Result<Unit>,
    ) {
        viewModelScope.launch {
            _isSubmitting.value = true
            val res = block()
            _isSubmitting.value = false
            res.onSuccess {
                _actionMessage.value = successMsg
                onSuccess()
            }.onFailure { err ->
                _actionMessage.value = err.friendlyFirestoreMessage("Action failed. Please try again.")
            }
        }
    }
}

private data class Quint<A, B, C, D, E>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
    val fifth: E,
)
