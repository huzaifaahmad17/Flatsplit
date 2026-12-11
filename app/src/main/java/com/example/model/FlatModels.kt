package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class MemberRole {
    ADMIN,
    MEMBER;

    companion object {
        fun safeValueOf(raw: String?): MemberRole =
            entries.firstOrNull { it.name == raw } ?: MEMBER
    }
}

enum class SplitMode(val label: String) {
    ALL_EQUAL("Equal (All)"),
    SELECTED_EQUAL("Selected Equal"),
    EXACT("Custom ₹"),
    PERCENTAGE("Percentage %"),
    SHARES("Unequal Shares"),
    ITEMS("By Products");

    companion object {
        fun safeValueOf(raw: String?): SplitMode =
            entries.firstOrNull { it.name == raw } ?: SELECTED_EQUAL
    }
}

enum class RecurrenceType(val label: String) {
    NONE("One-time"),
    MONTHLY("Monthly"),
    WEEKLY("Weekly");

    companion object {
        fun safeValueOf(raw: String?): RecurrenceType =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class PaymentStatus(val label: String) {
    PENDING("Pending"),
    CONFIRMED("Confirmed"),
    REJECTED("Disputed");

    companion object {
        fun safeValueOf(raw: String?): PaymentStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val email: String? = null,
    val photoUrl: String? = null,
    val activeFlatId: String? = null,
    val remindersEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> = buildMap {
        put("uid", uid)
        put("displayName", displayName.ifBlank { "Flatmate" }.take(80))
        if (!email.isNullOrBlank()) put("email", email.take(120))
        if (!photoUrl.isNullOrBlank()) put("photoUrl", photoUrl.take(500))
        if (!activeFlatId.isNullOrBlank()) put("activeFlatId", activeFlatId.take(128))
        put("remindersEnabled", remindersEnabled)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

@Keep
@IgnoreExtraProperties
data class FlatInvite(
    @DocumentId val id: String = "",
    val flatId: String = "",
    val flatName: String = "",
    val otpCode: String = "",
    val targetMemberId: String? = null,
    val createdByUid: String = "",
    val expiresAtMillis: Long = 0L,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Flat(
    @DocumentId val id: String = "",
    val name: String = "",
    val currencySymbol: String = "₹",
    val createdByUid: String = "",
    val adminUids: List<String> = emptyList(),
    val memberUids: List<String> = emptyList(),
    val demoFlat: Boolean = false,
    val activeInviteCode: String? = null,
    val activeOtpCode: String? = null,
    val inviteExpiresAtMillis: Long? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class FlatMember(
    @DocumentId val id: String = "",
    val name: String = "",
    val email: String? = null,
    val linkedUid: String? = null,
    val role: String = MemberRole.MEMBER.name,
    val avatarColorHex: Long = 0xFF4F46E5L,
    val active: Boolean = true,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val memberRole: MemberRole get() = MemberRole.safeValueOf(role)
}

@Keep
@IgnoreExtraProperties
data class ExpenseSection(
    @DocumentId val id: String = "",
    val name: String = "",
    val iconKey: String = "receipt",
    val accentHex: Long = 0xFF4F46E5L,
    val description: String? = null,
    val defaultParticipantIds: List<String> = emptyList(),
    val dueDayOfMonth: Long = 0L,
    val nextDueDateMillis: Long = 0L,
    val recurrence: String = RecurrenceType.NONE.name,
    val archived: Boolean = false,
    val lastPaymentAtMillis: Long = 0L,
    val createdByMemberId: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val recurrenceType: RecurrenceType get() = RecurrenceType.safeValueOf(recurrence)
}

@Keep
@IgnoreExtraProperties
data class ExpenseParticipant(
    val memberId: String = "",
    val sharePaise: Long = 0L,
    val percentageBps: Long = 0L,
    val shareUnits: Long = 1L,
) {
    fun toMap(): Map<String, Any> = mapOf(
        "memberId" to memberId,
        "sharePaise" to sharePaise,
        "percentageBps" to percentageBps,
        "shareUnits" to shareUnits,
    )
}

@Keep
@IgnoreExtraProperties
data class ExpenseProductItem(
    val id: String = "",
    val name: String = "",
    val amountPaise: Long = 0L,
    val participantIds: List<String> = emptyList(),
    val shares: List<ExpenseParticipant> = emptyList(),
) {
    fun toMap(): Map<String, Any> = mapOf(
        "id" to id,
        "name" to name,
        "amountPaise" to amountPaise,
        "participantIds" to participantIds,
        "shares" to shares.map { it.toMap() },
    )
}

@Keep
@IgnoreExtraProperties
data class Expense(
    @DocumentId val id: String = "",
    val title: String = "",
    val amountPaise: Long = 0L,
    val paidByMemberId: String = "",
    val sectionId: String = "",
    val sectionName: String = "",
    val category: String = "",
    val notes: String? = null,
    val expenseDateMillis: Long = 0L,
    val splitMode: String = SplitMode.ALL_EQUAL.name,
    val participants: List<ExpenseParticipant> = emptyList(),
    val participantIds: List<String> = emptyList(),
    val productItems: List<ExpenseProductItem> = emptyList(),
    val foodOrder: Boolean = false,
    val deliveryPlatform: String? = null,
    val orderId: String? = null,
    val itemDetails: String? = null,
    val receiptBase64: String? = null,
    val deleted: Boolean = false,
    val deletedReason: String? = null,
    val deletedByMemberId: String? = null,
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val splitModeEnum: SplitMode get() = SplitMode.safeValueOf(splitMode)
}

@Keep
@IgnoreExtraProperties
data class Payment(
    @DocumentId val id: String = "",
    val fromMemberId: String = "",
    val toMemberId: String = "",
    val amountPaise: Long = 0L,
    val status: String = PaymentStatus.PENDING.name,
    val notes: String? = null,
    val receiptBase64: String? = null,
    val createdByUid: String = "",
    val confirmedByUid: String? = null,
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val statusEnum: PaymentStatus get() = PaymentStatus.safeValueOf(status)
}

@Keep
@IgnoreExtraProperties
data class ActivityLog(
    @DocumentId val id: String = "",
    val actorMemberId: String = "",
    val actorName: String = "",
    val actionType: String = "",
    val summary: String = "",
    val amountPaise: Long = 0L,
    val sectionId: String? = null,
    val sectionName: String? = null,
    val previousValue: String? = null,
    val newValue: String? = null,
    val reason: String? = null,
    val createdByUid: String = "",
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
)
