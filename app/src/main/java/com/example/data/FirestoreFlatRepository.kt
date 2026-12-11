package com.example.data

import android.content.Context
import com.example.R
import com.example.domain.LedgerCalculator
import com.example.model.ActivityLog
import com.example.model.Expense
import com.example.model.ExpenseParticipant
import com.example.model.ExpenseProductItem
import com.example.model.ExpenseSection
import com.example.model.Flat
import com.example.model.FlatInvite
import com.example.model.FlatMember
import com.example.model.MemberRole
import com.example.model.Payment
import com.example.model.PaymentStatus
import com.example.model.RecurrenceType
import com.example.model.SplitMode
import com.example.model.UserProfile
import com.example.ui.theme.MemberAvatarPalette
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.util.UUID

class FirestoreFlatRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val secureRandom = SecureRandom()

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun <T> observeListFlow(
        path: String,
        buildQuery: (String) -> Flow<List<T>>,
    ): Flow<List<T>> = flow {
        val uid = requireUserId()
        emitAll(
            buildQuery(uid).catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val ex = fsError ?: (error as? Exception)
                if (ex != null && auth.currentUser?.uid == uid) {
                    handleFirestoreError(ex, OperationType.LIST, path)
                }
                throw error
            }
        )
    }

    fun observeUserProfile(uid: String): Flow<UserProfile?> =
        db.collection("users").document(uid)
            .snapshots()
            .map { snap ->
                if (snap.exists()) snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                else null
            }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(fsError ?: error, OperationType.GET, "users/$uid")
                }
                throw error
            }

    fun observeUserFlats(uid: String): Flow<List<Flat>> =
        observeListFlow("flats") { authUid ->
            db.collection("flats")
                .whereArrayContains("memberUids", authUid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Flat::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
        }

    fun observeMembers(flatId: String): Flow<List<FlatMember>> =
        observeListFlow("flats/$flatId/members") { authUid ->
            db.collection("flats").document(flatId).collection("members")
                .whereArrayContains("memberUids", authUid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(FlatMember::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.seconds ?: Long.MAX_VALUE }
                }
        }

    fun observeSections(flatId: String): Flow<List<ExpenseSection>> =
        observeListFlow("flats/$flatId/sections") { authUid ->
            db.collection("flats").document(flatId).collection("sections")
                .whereArrayContains("memberUids", authUid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ExpenseSection::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.seconds ?: Long.MAX_VALUE }
                }
        }

    fun observeExpenses(flatId: String): Flow<List<Expense>> =
        observeListFlow("flats/$flatId/expenses") { authUid ->
            db.collection("flats").document(flatId).collection("expenses")
                .whereArrayContains("memberUids", authUid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Expense::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.expenseDateMillis }
                }
        }

    fun observePayments(flatId: String): Flow<List<Payment>> =
        observeListFlow("flats/$flatId/payments") { authUid ->
            db.collection("flats").document(flatId).collection("payments")
                .whereArrayContains("memberUids", authUid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Payment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
        }

    fun observeActivityLogs(flatId: String): Flow<List<ActivityLog>> =
        observeListFlow("flats/$flatId/activityLogs") { authUid ->
            db.collection("flats").document(flatId).collection("activityLogs")
                .whereArrayContains("memberUids", authUid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ActivityLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: (System.currentTimeMillis() / 1000L) }
                }
        }

    suspend fun ensureUserAndDefaultFlat(user: FirebaseUser): Result<String> {
        val uid = user.uid
        val userDocRef = db.collection("users").document(uid)
        return try {
            val existingUserSnap = userDocRef.get().await()
            val displayName = user.displayName?.takeIf { it.isNotBlank() } ?: "Huzaifa"
            val email = user.email
            val photoUrl = user.photoUrl?.toString()

            if (!existingUserSnap.exists()) {
                val profile = UserProfile(
                    uid = uid,
                    displayName = displayName,
                    email = email,
                    photoUrl = photoUrl,
                    remindersEnabled = true,
                )
                userDocRef.set(profile.toCreateMap()).await()
            } else {
                val updates = buildMap<String, Any> {
                    put("displayName", displayName.take(80))
                    if (!email.isNullOrBlank()) put("email", email.take(120))
                    if (!photoUrl.isNullOrBlank()) put("photoUrl", photoUrl.take(500))
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                userDocRef.update(updates).await()
            }

            val flatsQuery = db.collection("flats")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()

            val activeFlatId = existingUserSnap.getString("activeFlatId")
            val matchingFlat = flatsQuery.documents.firstOrNull { it.id == activeFlatId }
                ?: flatsQuery.documents.firstOrNull()

            if (matchingFlat != null) {
                if (activeFlatId != matchingFlat.id) {
                    userDocRef.update(
                        mapOf("activeFlatId" to matchingFlat.id, "updatedAt" to FieldValue.serverTimestamp())
                    ).await()
                }
                return Result.success(matchingFlat.id)
            }

            // First-time user: create a realistic 5-member demo flat (with easy Clear Demo option)
            val createdFlatId = createDemoFiveMemberFlat(uid, displayName, email).getOrThrow()
            Result.success(createdFlatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    private suspend fun generateUniqueOtpCode(flatId: String): String {
        repeat(8) {
            val code = (100000 + secureRandom.nextInt(900000)).toString()
            val snap = db.collection("flatInvites").document(code).get().await()
            if (!snap.exists() || snap.getString("flatId") == flatId) {
                return code
            }
        }
        return (100000 + secureRandom.nextInt(900000)).toString()
    }

    private suspend fun commitChunkedSets(
        writes: List<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>,
        chunkSize: Int = 6,
    ) {
        for (chunk in writes.chunked(chunkSize)) {
            val batch = db.batch()
            chunk.forEach { (ref, data) -> batch.set(ref, data) }
            batch.commit().await()
        }
    }

    private suspend fun createDemoFiveMemberFlat(
        uid: String,
        ownerName: String,
        ownerEmail: String?,
    ): Result<String> {
        val flatId = "flat_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        return try {
            val otp = generateUniqueOtpCode(flatId)
            val now = System.currentTimeMillis()
            val dayMs = 24L * 60L * 60L * 1000L
            val memberUids = listOf(uid)
            val flatRef = db.collection("flats").document(flatId)

            val firstDisplayName = ownerName.substringBefore(" ").take(24).ifBlank { "Huzaifa" }
            val memberIds = listOf("mem_1", "mem_2", "mem_3", "mem_4", "mem_5")
            val memberDefs = listOf(
                Triple(memberIds[0], firstDisplayName, MemberRole.ADMIN.name),
                Triple(memberIds[1], "Rahul", MemberRole.MEMBER.name),
                Triple(memberIds[2], "Aman", MemberRole.MEMBER.name),
                Triple(memberIds[3], "Ali", MemberRole.MEMBER.name),
                Triple(memberIds[4], "Ahmed", MemberRole.MEMBER.name),
            )

            // Step 1: Core flat, invite, owner member, and user activeFlatId (minimal batch)
            val coreBatch = db.batch()
            coreBatch.set(
                flatRef,
                mapOf(
                    "name" to "Skyline 402",
                    "currencySymbol" to "₹",
                    "createdByUid" to uid,
                    "adminUids" to listOf(uid),
                    "memberUids" to memberUids,
                    "demoFlat" to true,
                    "activeInviteCode" to otp,
                    "activeOtpCode" to otp,
                    "inviteExpiresAtMillis" to (now + 7 * dayMs),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            coreBatch.set(
                db.collection("flatInvites").document(otp),
                mapOf(
                    "flatId" to flatId,
                    "flatName" to "Skyline 402",
                    "otpCode" to otp,
                    "createdByUid" to uid,
                    "expiresAtMillis" to (now + 7 * dayMs),
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            coreBatch.set(
                flatRef.collection("members").document(memberIds[0]),
                buildMap {
                    put("name", firstDisplayName)
                    if (!ownerEmail.isNullOrBlank()) put("email", ownerEmail.take(120))
                    put("linkedUid", uid)
                    put("role", MemberRole.ADMIN.name)
                    put("avatarColorHex", MemberAvatarPalette[0])
                    put("active", true)
                    put("memberUids", memberUids)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
            )
            coreBatch.update(
                db.collection("users").document(uid),
                mapOf("activeFlatId" to flatId, "updatedAt" to FieldValue.serverTimestamp())
            )
            coreBatch.commit().await()

            // Step 2: Remaining roommates + sections + sample expenses + payments + logs in safe <=6-write batches
            val queuedSets = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()

            memberDefs.drop(1).forEachIndexed { offsetIdx, (memId, memName, role) ->
                val idx = offsetIdx + 1
                queuedSets += flatRef.collection("members").document(memId) to mapOf(
                    "name" to memName,
                    "role" to role,
                    "avatarColorHex" to MemberAvatarPalette[idx % MemberAvatarPalette.size],
                    "active" to true,
                    "memberUids" to memberUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            }

            data class SectionSeed(
                val id: String,
                val name: String,
                val icon: String,
                val hex: Long,
                val desc: String,
                val dueDay: Long,
                val nextDue: Long,
                val rec: RecurrenceType,
                val lastPay: Long,
            )

            val sectionSeeds = listOf(
                SectionSeed("sec_ration", "Home Ration / Groceries", "shopping_basket", 0xFF10B981L, "Monthly pantry, staples, vegetables & dairy", 30L, now + 19 * dayMs, RecurrenceType.MONTHLY, now - 3 * dayMs),
                SectionSeed("sec_elec", "Electricity Bill", "bolt", 0xFFF59E0BL, "Monthly meter bill & AC charges", 15L, now + 4 * dayMs, RecurrenceType.MONTHLY, 0L),
                SectionSeed("sec_water", "Water Bill", "water_drop", 0xFF0EA5E9L, "Drinking water jars & municipal supply", 20L, now + 9 * dayMs, RecurrenceType.MONTHLY, now - 10 * dayMs),
                SectionSeed("sec_gas", "Gas Cylinder", "local_fire_department", 0xFFF97316L, "LPG refill & stove maintenance", 13L, now + 2 * dayMs, RecurrenceType.NONE, 0L),
                SectionSeed("sec_rent", "House Rent", "home", 0xFF4F46E5L, "Apartment monthly lease", 1L, now + 21 * dayMs, RecurrenceType.MONTHLY, now - 10 * dayMs),
                SectionSeed("sec_food", "Food Orders", "restaurant", 0xFFEC4899L, "Shared online meals & snacks", 0L, 0L, RecurrenceType.NONE, 0L),
                SectionSeed("sec_clean", "Cleaning & Household", "cleaning_services", 0xFF14B8A6L, "Maid, detergent & supplies", 5L, now + 24 * dayMs, RecurrenceType.MONTHLY, now - 6 * dayMs),
                SectionSeed("sec_other", "Other Expenses", "receipt", 0xFF64748BL, "Miscellaneous flat purchases", 0L, 0L, RecurrenceType.NONE, 0L),
                SectionSeed("sec_swiggy", "Swiggy Orders", "delivery_dining", 0xFFFC8019L, "Swiggy group dinner & late-night orders", 0L, 0L, RecurrenceType.NONE, 0L),
                SectionSeed("sec_wifi", "Internet Bill", "wifi", 0xFF8B5CF6L, "ACT Fibernet 300 Mbps plan", 10L, now - 1 * dayMs, RecurrenceType.MONTHLY, 0L),
            )

            sectionSeeds.forEach { sec ->
                queuedSets += flatRef.collection("sections").document(sec.id) to mapOf(
                    "name" to sec.name,
                    "iconKey" to sec.icon,
                    "accentHex" to sec.hex,
                    "description" to sec.desc,
                    "defaultParticipantIds" to memberIds,
                    "dueDayOfMonth" to sec.dueDay,
                    "nextDueDateMillis" to sec.nextDue,
                    "recurrence" to sec.rec.name,
                    "archived" to false,
                    "lastPaymentAtMillis" to sec.lastPay,
                    "createdByMemberId" to memberIds[0],
                    "memberUids" to memberUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            }

            val exp1Participants = memberIds.map { id ->
                ExpenseParticipant(id, 500000L, 2000L, 1L).toMap()
            }
            queuedSets += flatRef.collection("expenses").document("exp_rent_1") to mapOf(
                "title" to "December House Rent",
                "amountPaise" to 2500000L,
                "paidByMemberId" to memberIds[0],
                "sectionId" to "sec_rent",
                "sectionName" to "House Rent",
                "category" to "Rent",
                "notes" to "Paid landlord via UPI for December",
                "expenseDateMillis" to (now - 10 * dayMs),
                "splitMode" to SplitMode.ALL_EQUAL.name,
                "participants" to exp1Participants,
                "participantIds" to memberIds,
                "foodOrder" to false,
                "deleted" to false,
                "createdByUid" to uid,
                "memberUids" to memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            val riceProduct = ExpenseProductItem(
                id = "prod_rice",
                name = "5kg Basmati Rice",
                amountPaise = 45000L,
                participantIds = listOf(memberIds[0], memberIds[1], memberIds[2]),
                shares = listOf(
                    ExpenseParticipant(memberIds[0], 15000L, 3333L, 1L),
                    ExpenseParticipant(memberIds[1], 15000L, 3333L, 1L),
                    ExpenseParticipant(memberIds[2], 15000L, 3334L, 1L),
                ),
            )
            val eggProduct = ExpenseProductItem(
                id = "prod_eggs",
                name = "Egg Tray (30 pcs)",
                amountPaise = 20000L,
                participantIds = listOf(memberIds[0], memberIds[1]),
                shares = listOf(
                    ExpenseParticipant(memberIds[0], 10000L, 5000L, 1L),
                    ExpenseParticipant(memberIds[1], 10000L, 5000L, 1L),
                ),
            )
            val dairyProduct = ExpenseProductItem(
                id = "prod_dairy",
                name = "Milk, Bread & Oil",
                amountPaise = 35000L,
                participantIds = listOf(memberIds[3], memberIds[4]),
                shares = listOf(
                    ExpenseParticipant(memberIds[3], 17500L, 5000L, 1L),
                    ExpenseParticipant(memberIds[4], 17500L, 5000L, 1L),
                ),
            )
            val exp2Participants = listOf(
                ExpenseParticipant(memberIds[0], 25000L, 2500L, 1L),
                ExpenseParticipant(memberIds[1], 25000L, 2500L, 1L),
                ExpenseParticipant(memberIds[2], 15000L, 1500L, 1L),
                ExpenseParticipant(memberIds[3], 17500L, 1750L, 1L),
                ExpenseParticipant(memberIds[4], 17500L, 1750L, 1L),
            )
            queuedSets += flatRef.collection("expenses").document("exp_groceries_2") to mapOf(
                "title" to "Weekly Ration & Groceries",
                "amountPaise" to 100000L,
                "paidByMemberId" to memberIds[0],
                "sectionId" to "sec_ration",
                "sectionName" to "Home Ration / Groceries",
                "category" to "Groceries",
                "notes" to "Product-wise split: rice, eggs & daily dairy",
                "expenseDateMillis" to (now - 3 * dayMs),
                "splitMode" to SplitMode.ITEMS.name,
                "participants" to exp2Participants.map { it.toMap() },
                "participantIds" to memberIds,
                "productItems" to listOf(riceProduct.toMap(), eggProduct.toMap(), dairyProduct.toMap()),
                "foodOrder" to false,
                "deleted" to false,
                "createdByUid" to uid,
                "memberUids" to memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            val swiggyParticipants = listOf(
                ExpenseParticipant(memberIds[0], 25000L, 2941L, 1L),
                ExpenseParticipant(memberIds[1], 20000L, 2353L, 1L),
                ExpenseParticipant(memberIds[2], 15000L, 1765L, 1L),
                ExpenseParticipant(memberIds[3], 25000L, 2941L, 1L),
            )
            queuedSets += flatRef.collection("expenses").document("exp_swiggy_3") to mapOf(
                "title" to "Swiggy Dinner — Biryani & Bowls",
                "amountPaise" to 85000L,
                "paidByMemberId" to memberIds[0],
                "sectionId" to "sec_swiggy",
                "sectionName" to "Swiggy Orders",
                "category" to "Food Delivery",
                "notes" to "Ahmed was out of flat",
                "expenseDateMillis" to (now - 1 * dayMs),
                "splitMode" to SplitMode.EXACT.name,
                "participants" to swiggyParticipants.map { it.toMap() },
                "participantIds" to listOf(memberIds[0], memberIds[1], memberIds[2], memberIds[3]),
                "foodOrder" to true,
                "deliveryPlatform" to "Swiggy",
                "orderId" to "SWG-849201",
                "itemDetails" to "$firstDisplayName: Chicken Biryani ₹250 | Rahul: Paneer Bowl ₹200 | Aman: Roll ₹150 | Ali: Mutton Biryani ₹250",
                "deleted" to false,
                "createdByUid" to uid,
                "memberUids" to memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            val elecParticipants = memberIds.map { ExpenseParticipant(it, 48000L, 2000L, 1L).toMap() }
            queuedSets += flatRef.collection("expenses").document("exp_elec_4") to mapOf(
                "title" to "November Electricity Meter",
                "amountPaise" to 240000L,
                "paidByMemberId" to memberIds[1],
                "sectionId" to "sec_elec",
                "sectionName" to "Electricity Bill",
                "category" to "Utilities",
                "notes" to "Split equally across all 5 flatmates",
                "expenseDateMillis" to (now - 6 * dayMs),
                "splitMode" to SplitMode.ALL_EQUAL.name,
                "participants" to elecParticipants,
                "participantIds" to memberIds,
                "foodOrder" to false,
                "deleted" to false,
                "createdByUid" to uid,
                "memberUids" to memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            val zeptoIds = listOf(memberIds[1], memberIds[2], memberIds[3])
            val zeptoParticipants = listOf(
                ExpenseParticipant(memberIds[1], 15400L, 3333L, 1L),
                ExpenseParticipant(memberIds[2], 15300L, 3333L, 1L),
                ExpenseParticipant(memberIds[3], 15300L, 3334L, 1L),
            )
            queuedSets += flatRef.collection("expenses").document("exp_zepto_5") to mapOf(
                "title" to "Zepto Midnight Snacks",
                "amountPaise" to 46000L,
                "paidByMemberId" to memberIds[3],
                "sectionId" to "sec_food",
                "sectionName" to "Food Orders",
                "category" to "Food Delivery",
                "notes" to "Cold coffee & chips",
                "expenseDateMillis" to (now - 4 * 60 * 60 * 1000L),
                "splitMode" to SplitMode.SELECTED_EQUAL.name,
                "participants" to zeptoParticipants.map { it.toMap() },
                "participantIds" to zeptoIds,
                "foodOrder" to true,
                "deliveryPlatform" to "Zepto",
                "orderId" to "ZPT-2241",
                "itemDetails" to "Shared equally among Rahul, Aman & Ali",
                "deleted" to false,
                "createdByUid" to uid,
                "memberUids" to memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            // Both payments must start as PENDING per zero-trust Firestore create rules
            queuedSets += flatRef.collection("payments").document("pay_pending_1") to mapOf(
                "fromMemberId" to memberIds[1],
                "toMemberId" to memberIds[0],
                "amountPaise" to 50000L,
                "status" to PaymentStatus.PENDING.name,
                "notes" to "GPay transfer for Swiggy & ration",
                "createdByUid" to uid,
                "memberUids" to memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            val confirmedPaymentRef = flatRef.collection("payments").document("pay_confirmed_2")
            queuedSets += confirmedPaymentRef to mapOf(
                "fromMemberId" to memberIds[2],
                "toMemberId" to memberIds[0],
                "amountPaise" to 250000L,
                "status" to PaymentStatus.PENDING.name,
                "notes" to "Partial rent transfer",
                "createdByUid" to uid,
                "memberUids" to memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            val sampleLogs = listOf(
                mapOf(
                    "actorMemberId" to memberIds[0],
                    "actorName" to firstDisplayName,
                    "actionType" to "EXPENSE_ADDED",
                    "summary" to "$firstDisplayName added ₹850 Swiggy Dinner — Biryani & Bowls",
                    "amountPaise" to 85000L,
                    "sectionId" to "sec_swiggy",
                    "sectionName" to "Swiggy Orders",
                    "createdByUid" to uid,
                    "memberUids" to memberUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
                mapOf(
                    "actorMemberId" to memberIds[1],
                    "actorName" to "Rahul",
                    "actionType" to "PAYMENT_RECORDED",
                    "summary" to "Rahul recorded ₹500 payment to $firstDisplayName (Pending confirmation)",
                    "amountPaise" to 50000L,
                    "createdByUid" to uid,
                    "memberUids" to memberUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
                mapOf(
                    "actorMemberId" to memberIds[3],
                    "actorName" to "Ali",
                    "actionType" to "EXPENSE_ADDED",
                    "summary" to "Ali added ₹460 Zepto Midnight Snacks",
                    "amountPaise" to 46000L,
                    "sectionId" to "sec_food",
                    "sectionName" to "Food Orders",
                    "createdByUid" to uid,
                    "memberUids" to memberUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
                mapOf(
                    "actorMemberId" to memberIds[2],
                    "actorName" to "Aman",
                    "actionType" to "PAYMENT_CONFIRMED",
                    "summary" to "$firstDisplayName confirmed ₹2,500 settlement from Aman",
                    "amountPaise" to 250000L,
                    "createdByUid" to uid,
                    "memberUids" to memberUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            sampleLogs.forEachIndexed { idx, logMap ->
                queuedSets += flatRef.collection("activityLogs").document("log_seed_${idx + 1}") to logMap
            }

            commitChunkedSets(queuedSets, chunkSize = 6)

            // Transition pay_confirmed_2 PENDING -> CONFIRMED per two-step payment rules
            confirmedPaymentRef.update(
                mapOf(
                    "status" to PaymentStatus.CONFIRMED.name,
                    "confirmedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            Result.success(flatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "flats/$flatId")
            Result.failure(e)
        }
    }

    suspend fun clearDemoData(flat: Flat, actor: FlatMember): Result<Unit> {
        val flatId = flat.id
        return try {
            val uid = requireUserId()
            require(flat.demoFlat) { "Only demo flats can clear sample records." }
            val flatRef = db.collection("flats").document(flatId)

            val expSnap = flatRef.collection("expenses").whereArrayContains("memberUids", uid).get().await()
            val paySnap = flatRef.collection("payments").whereArrayContains("memberUids", uid).get().await()
            val logSnap = flatRef.collection("activityLogs").whereArrayContains("memberUids", uid).get().await()
            val secSnap = flatRef.collection("sections").whereArrayContains("memberUids", uid).get().await()

            val deletes = expSnap.documents.map { it.reference } +
                paySnap.documents.map { it.reference } +
                logSnap.documents.map { it.reference }

            for (chunk in deletes.chunked(5)) {
                val batch = db.batch()
                chunk.forEach { batch.delete(it) }
                batch.commit().await()
            }

            for (chunk in secSnap.documents.chunked(5)) {
                val batch = db.batch()
                chunk.forEach {
                    batch.update(
                        it.reference,
                        mapOf("lastPaymentAtMillis" to 0L, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
                batch.commit().await()
            }

            val finalBatch = db.batch()
            finalBatch.update(
                flatRef,
                mapOf("demoFlat" to false, "updatedAt" to FieldValue.serverTimestamp())
            )
            val newLogRef = flatRef.collection("activityLogs").document("log_${UUID.randomUUID().toString().take(12)}")
            finalBatch.set(
                newLogRef,
                mapOf(
                    "actorMemberId" to actor.id,
                    "actorName" to actor.name,
                    "actionType" to "DEMO_CLEARED",
                    "summary" to "${actor.name} cleared sample demo data and started a fresh ledger",
                    "amountPaise" to 0L,
                    "createdByUid" to uid,
                    "memberUids" to flat.memberUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            finalBatch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "flats/$flatId")
            Result.failure(e)
        }
    }

    suspend fun createNewFlat(
        flatName: String,
        roommateNames: List<String>,
        ownerName: String,
        ownerEmail: String?,
    ): Result<String> {
        val cleanFlatName = flatName.trim().take(80)
        if (cleanFlatName.isEmpty()) return Result.failure(IllegalArgumentException("Enter a flat name."))
        val flatId = "flat_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        return try {
            val uid = requireUserId()
            val otp = generateUniqueOtpCode(flatId)
            val now = System.currentTimeMillis()
            val dayMs = 24L * 60L * 60L * 1000L
            val memberUids = listOf(uid)
            val flatRef = db.collection("flats").document(flatId)
            val coreBatch = db.batch()
            coreBatch.set(
                flatRef,
                mapOf(
                    "name" to cleanFlatName,
                    "currencySymbol" to "₹",
                    "createdByUid" to uid,
                    "adminUids" to listOf(uid),
                    "memberUids" to memberUids,
                    "demoFlat" to false,
                    "activeInviteCode" to otp,
                    "activeOtpCode" to otp,
                    "inviteExpiresAtMillis" to (now + 7 * dayMs),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            coreBatch.set(
                db.collection("flatInvites").document(otp),
                mapOf(
                    "flatId" to flatId,
                    "flatName" to cleanFlatName,
                    "otpCode" to otp,
                    "createdByUid" to uid,
                    "expiresAtMillis" to (now + 7 * dayMs),
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )

            val ownerMemId = "mem_owner_${uid.take(8)}"
            val createdMemberIds = mutableListOf(ownerMemId)
            coreBatch.set(
                flatRef.collection("members").document(ownerMemId),
                buildMap {
                    put("name", ownerName.trim().ifBlank { "Me" }.take(60))
                    if (!ownerEmail.isNullOrBlank()) put("email", ownerEmail.take(120))
                    put("linkedUid", uid)
                    put("role", MemberRole.ADMIN.name)
                    put("avatarColorHex", MemberAvatarPalette[0])
                    put("active", true)
                    put("memberUids", memberUids)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
            )
            coreBatch.update(
                db.collection("users").document(uid),
                mapOf("activeFlatId" to flatId, "updatedAt" to FieldValue.serverTimestamp())
            )
            coreBatch.commit().await()

            val queuedSets = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()
            roommateNames.map { it.trim() }.filter { it.isNotBlank() }.distinct().forEachIndexed { idx, name ->
                val memId = "mem_${UUID.randomUUID().toString().take(8)}"
                createdMemberIds += memId
                queuedSets += flatRef.collection("members").document(memId) to mapOf(
                    "name" to name.take(60),
                    "role" to MemberRole.MEMBER.name,
                    "avatarColorHex" to MemberAvatarPalette[(idx + 1) % MemberAvatarPalette.size],
                    "active" to true,
                    "memberUids" to memberUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            }

            val defaultSections = listOf(
                Triple("Home Ration / Groceries", "shopping_basket", 0xFF10B981L),
                Triple("Electricity Bill", "bolt", 0xFFF59E0BL),
                Triple("Water Bill", "water_drop", 0xFF0EA5E9L),
                Triple("Gas Cylinder", "local_fire_department", 0xFFF97316L),
                Triple("House Rent", "home", 0xFF4F46E5L),
                Triple("Food Orders", "restaurant", 0xFFEC4899L),
                Triple("Cleaning & Household", "cleaning_services", 0xFF14B8A6L),
                Triple("Other Expenses", "receipt", 0xFF64748BL),
            )
            defaultSections.forEachIndexed { idx, (secName, iconKey, hex) ->
                val secId = "sec_def_${idx + 1}"
                queuedSets += flatRef.collection("sections").document(secId) to mapOf(
                    "name" to secName,
                    "iconKey" to iconKey,
                    "accentHex" to hex,
                    "defaultParticipantIds" to createdMemberIds,
                    "dueDayOfMonth" to 0L,
                    "nextDueDateMillis" to 0L,
                    "recurrence" to RecurrenceType.NONE.name,
                    "archived" to false,
                    "lastPaymentAtMillis" to 0L,
                    "createdByMemberId" to ownerMemId,
                    "memberUids" to memberUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            }

            queuedSets += flatRef.collection("activityLogs").document("log_created") to mapOf(
                "actorMemberId" to ownerMemId,
                "actorName" to ownerName.trim().ifBlank { "Admin" }.take(60),
                "actionType" to "FLAT_CREATED",
                "summary" to "Created flat $cleanFlatName with ${createdMemberIds.size} member(s)",
                "amountPaise" to 0L,
                "createdByUid" to uid,
                "memberUids" to memberUids,
                "createdAt" to FieldValue.serverTimestamp(),
            )
            commitChunkedSets(queuedSets, chunkSize = 6)
            Result.success(flatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "flats/$flatId")
            Result.failure(e)
        }
    }

    suspend fun switchActiveFlat(flatId: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            db.collection("users").document(uid)
                .update(mapOf("activeFlatId" to flatId, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
            Result.failure(e)
        }
    }

    suspend fun refreshInviteOtp(flat: Flat, actor: FlatMember): Result<String> {
        return try {
            val uid = requireUserId()
            val otp = generateUniqueOtpCode(flat.id)
            val expiresAt = System.currentTimeMillis() + 24L * 60L * 60L * 1000L
            val flatRef = db.collection("flats").document(flat.id)
            val batch = db.batch()

            // Deactivate previous invite if present
            flat.activeInviteCode?.takeIf { it.isNotBlank() && it != otp }?.let { oldCode ->
                val oldRef = db.collection("flatInvites").document(oldCode)
                batch.update(oldRef, mapOf("active" to false, "updatedAt" to FieldValue.serverTimestamp()))
            }

            batch.set(
                db.collection("flatInvites").document(otp),
                mapOf(
                    "flatId" to flat.id,
                    "flatName" to flat.name,
                    "otpCode" to otp,
                    "createdByUid" to uid,
                    "expiresAtMillis" to expiresAt,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.update(
                flatRef,
                mapOf(
                    "activeInviteCode" to otp,
                    "activeOtpCode" to otp,
                    "inviteExpiresAtMillis" to expiresAt,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.set(
                flatRef.collection("activityLogs").document("log_${UUID.randomUUID().toString().take(12)}"),
                mapOf(
                    "actorMemberId" to actor.id,
                    "actorName" to actor.name,
                    "actionType" to "INVITE_GENERATED",
                    "summary" to "${actor.name} generated a new 6-digit invite OTP & QR code",
                    "amountPaise" to 0L,
                    "createdByUid" to uid,
                    "memberUids" to flat.memberUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(otp)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "flats/${flat.id}")
            Result.failure(e)
        }
    }

    suspend fun joinFlatByInviteCode(
        codeInput: String,
        displayName: String,
        email: String?,
    ): Result<String> {
        val cleanCode = codeInput.trim()
        if (cleanCode.length < 6) {
            return Result.failure(IllegalArgumentException("Enter a valid 6-digit OTP or invite code."))
        }
        return try {
            val uid = requireUserId()
            val inviteSnap = db.collection("flatInvites").document(cleanCode).get().await()
            if (!inviteSnap.exists()) {
                return Result.failure(IllegalArgumentException("Invite code not found. Check the 6-digit OTP or QR."))
            }
            val invite = inviteSnap.toObject(FlatInvite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalArgumentException("Invalid invite payload."))
            if (!invite.active) {
                return Result.failure(IllegalArgumentException("This invite code is no longer active."))
            }
            if (invite.expiresAtMillis > 0L && System.currentTimeMillis() > invite.expiresAtMillis) {
                return Result.failure(IllegalArgumentException("This invite OTP has expired. Ask your flat admin to refresh it."))
            }

            val flatId = invite.flatId
            val flatRef = db.collection("flats").document(flatId)
            val alreadyJoinedFlats = db.collection("flats").whereArrayContains("memberUids", uid).get().await()
            val alreadyInFlat = alreadyJoinedFlats.documents.any { it.id == flatId }

            if (alreadyInFlat) {
                db.collection("users").document(uid)
                    .update(mapOf("activeFlatId" to flatId, "updatedAt" to FieldValue.serverTimestamp()))
                    .await()
                return Result.success(flatId)
            }

            val batch = db.batch()
            // Action 2 in firestore.rules: append ONLY uid to flat.memberUids
            batch.update(
                flatRef,
                mapOf(
                    "memberUids" to FieldValue.arrayUnion(uid),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            val newMemberId = "mem_${uid.take(10)}"
            val memberName = displayName.trim().ifBlank { "Roommate" }.take(60)
            batch.set(
                flatRef.collection("members").document(newMemberId),
                buildMap {
                    put("name", memberName)
                    if (!email.isNullOrBlank()) put("email", email.take(120))
                    put("linkedUid", uid)
                    put("role", MemberRole.MEMBER.name)
                    put("avatarColorHex", MemberAvatarPalette[secureRandom.nextInt(MemberAvatarPalette.size)])
                    put("active", true)
                    put("memberUids", listOf(uid, invite.createdByUid).distinct())
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
            )
            batch.set(
                flatRef.collection("activityLogs").document("log_${UUID.randomUUID().toString().take(12)}"),
                mapOf(
                    "actorMemberId" to newMemberId,
                    "actorName" to memberName,
                    "actionType" to "MEMBER_JOINED",
                    "summary" to "$memberName joined ${invite.flatName} using invite code",
                    "amountPaise" to 0L,
                    "createdByUid" to uid,
                    "memberUids" to listOf(uid, invite.createdByUid).distinct(),
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.update(
                db.collection("users").document(uid),
                mapOf("activeFlatId" to flatId, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.commit().await()
            Result.success(flatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "flatInvites/$cleanCode")
            Result.failure(e)
        }
    }

    suspend fun syncMemberUidsAcrossFlat(flat: Flat): Result<Unit> {
        return try {
            val uid = requireUserId()
            if (!flat.adminUids.contains(uid)) return Result.success(Unit)
            val flatRef = db.collection("flats").document(flat.id)
            val targetSet = flat.memberUids.toSet()
            val subCollections = listOf("members", "sections", "expenses", "payments", "activityLogs")
            val pendingUpdates = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()

            for (sub in subCollections) {
                val snap = flatRef.collection(sub).whereArrayContains("memberUids", uid).get().await()
                for (doc in snap.documents) {
                    val current = (doc.get("memberUids") as? List<*>)?.filterIsInstance<String>()?.toSet() ?: emptySet()
                    if (current != targetSet) {
                        val map = if (sub == "activityLogs") {
                            mapOf("memberUids" to flat.memberUids)
                        } else {
                            mapOf("memberUids" to flat.memberUids, "updatedAt" to FieldValue.serverTimestamp())
                        }
                        pendingUpdates += doc.reference to map
                    }
                }
            }
            for (chunk in pendingUpdates.chunked(6)) {
                val batch = db.batch()
                chunk.forEach { (ref, map) -> batch.update(ref, map) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "flats/${flat.id}")
            Result.failure(e)
        }
    }

    suspend fun addFlatMember(
        flat: Flat,
        actor: FlatMember,
        memberName: String,
        memberEmail: String?,
        role: MemberRole = MemberRole.MEMBER,
        existingCount: Int,
    ): Result<Unit> {
        val cleanName = memberName.trim().take(60)
        if (cleanName.isEmpty()) return Result.failure(IllegalArgumentException("Enter the flatmate's name."))
        return try {
            val uid = requireUserId()
            if (!flat.adminUids.contains(uid)) {
                return Result.failure(IllegalStateException("Only flat admins can add members."))
            }
            val flatRef = db.collection("flats").document(flat.id)
            val memId = "mem_${UUID.randomUUID().toString().replace("-", "").take(10)}"
            val batch = db.batch()
            batch.set(
                flatRef.collection("members").document(memId),
                buildMap {
                    put("name", cleanName)
                    if (!memberEmail.isNullOrBlank()) put("email", memberEmail.trim().take(120))
                    put("role", role.name)
                    put("avatarColorHex", MemberAvatarPalette[existingCount % MemberAvatarPalette.size])
                    put("active", true)
                    put("memberUids", flat.memberUids)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
            )
            batch.set(
                flatRef.collection("activityLogs").document("log_${UUID.randomUUID().toString().take(12)}"),
                mapOf(
                    "actorMemberId" to actor.id,
                    "actorName" to actor.name,
                    "actionType" to "PARTICIPANT_ADDED",
                    "summary" to "${actor.name} added $cleanName to ${flat.name}",
                    "amountPaise" to 0L,
                    "createdByUid" to uid,
                    "memberUids" to flat.memberUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "flats/${flat.id}/members")
            Result.failure(e)
        }
    }

    suspend fun setMemberActiveStatus(
        flat: Flat,
        actor: FlatMember,
        target: FlatMember,
        active: Boolean,
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            if (!flat.adminUids.contains(uid)) {
                return Result.failure(IllegalStateException("Only flat admins can manage members."))
            }
            val flatRef = db.collection("flats").document(flat.id)
            val batch = db.batch()
            batch.update(
                flatRef.collection("members").document(target.id),
                mapOf("active" to active, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.set(
                flatRef.collection("activityLogs").document("log_${UUID.randomUUID().toString().take(12)}"),
                mapOf(
                    "actorMemberId" to actor.id,
                    "actorName" to actor.name,
                    "actionType" to if (active) "PARTICIPANT_RESTORED" else "PARTICIPANT_REMOVED",
                    "summary" to if (active) "${actor.name} reactivated ${target.name}" else "${actor.name} removed ${target.name} from active flatmates",
                    "amountPaise" to 0L,
                    "createdByUid" to uid,
                    "memberUids" to flat.memberUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "flats/${flat.id}/members/${target.id}")
            Result.failure(e)
        }
    }

    suspend fun updateFlatName(flat: Flat, actor: FlatMember, newName: String): Result<Unit> {
        val clean = newName.trim().take(80)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Flat name cannot be empty."))
        return try {
            val uid = requireUserId()
            if (!flat.adminUids.contains(uid)) {
                return Result.failure(IllegalStateException("Only flat admins can update group settings."))
            }
            val flatRef = db.collection("flats").document(flat.id)
            val batch = db.batch()
            batch.update(flatRef, mapOf("name" to clean, "updatedAt" to FieldValue.serverTimestamp()))
            batch.set(
                flatRef.collection("activityLogs").document("log_${UUID.randomUUID().toString().take(12)}"),
                mapOf(
                    "actorMemberId" to actor.id,
                    "actorName" to actor.name,
                    "actionType" to "FLAT_UPDATED",
                    "summary" to "${actor.name} renamed flat to $clean",
                    "amountPaise" to 0L,
                    "previousValue" to flat.name,
                    "newValue" to clean,
                    "createdByUid" to uid,
                    "memberUids" to flat.memberUids,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "flats/${flat.id}")
            Result.failure(e)
        }
    }

    suspend fun saveSection(
        flat: Flat,
        actor: FlatMember,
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
    ): Result<Unit> {
        val cleanName = name.trim().take(60)
        if (cleanName.isEmpty()) return Result.failure(IllegalArgumentException("Section name is required."))
        return try {
            val uid = requireUserId()
            val flatRef = db.collection("flats").document(flat.id)
            val batch = db.batch()
            val sectionId = existing?.id?.takeIf { it.isNotBlank() }
                ?: "sec_${UUID.randomUUID().toString().replace("-", "").take(10)}"
            val secRef = flatRef.collection("sections").document(sectionId)

            if (existing == null) {
                batch.set(
                    secRef,
                    buildMap {
                        put("name", cleanName)
                        put("iconKey", iconKey.take(40))
                        put("accentHex", accentHex)
                        description?.trim()?.takeIf { it.isNotBlank() }?.let { put("description", it.take(300)) }
                        put("defaultParticipantIds", defaultParticipantIds.take(30))
                        put("dueDayOfMonth", dueDayOfMonth.coerceIn(0L, 31L))
                        put("nextDueDateMillis", nextDueDateMillis.coerceAtLeast(0L))
                        put("recurrence", recurrence.name)
                        put("archived", archived)
                        put("lastPaymentAtMillis", 0L)
                        put("createdByMemberId", actor.id)
                        put("memberUids", flat.memberUids)
                        put("createdAt", FieldValue.serverTimestamp())
                        put("updatedAt", FieldValue.serverTimestamp())
                    }
                )
                batch.set(
                    flatRef.collection("activityLogs").document("log_${UUID.randomUUID().toString().take(12)}"),
                    buildMap {
                        put("actorMemberId", actor.id)
                        put("actorName", actor.name)
                        put("actionType", "SECTION_CREATED")
                        put("summary", "${actor.name} created section $cleanName")
                        put("amountPaise", 0L)
                        put("sectionId", sectionId)
                        put("sectionName", cleanName)
                        put("createdByUid", uid)
                        put("memberUids", flat.memberUids)
                        put("createdAt", FieldValue.serverTimestamp())
                    }
                )
            } else {
                batch.update(
                    secRef,
                    buildMap {
                        put("name", cleanName)
                        put("iconKey", iconKey.take(40))
                        put("accentHex", accentHex)
                        put("description", description?.trim()?.take(300) ?: "")
                        put("defaultParticipantIds", defaultParticipantIds.take(30))
                        put("dueDayOfMonth", dueDayOfMonth.coerceIn(0L, 31L))
                        put("nextDueDateMillis", nextDueDateMillis.coerceAtLeast(0L))
                        put("recurrence", recurrence.name)
                        put("archived", archived)
                        put("updatedAt", FieldValue.serverTimestamp())
                    }
                )
                val changeDesc = buildList {
                    if (existing.name != cleanName) add("renamed '${existing.name}' → '$cleanName'")
                    if (existing.nextDueDateMillis != nextDueDateMillis) add("updated due date")
                    if (existing.archived != archived) add(if (archived) "archived section" else "reactivated section")
                    if (existing.defaultParticipantIds != defaultParticipantIds) add("updated participants")
                    if (isEmpty()) add("updated settings for $cleanName")
                }.joinToString(", ")

                batch.set(
                    flatRef.collection("activityLogs").document("log_${UUID.randomUUID().toString().take(12)}"),
                    buildMap {
                        put("actorMemberId", actor.id)
                        put("actorName", actor.name)
                        put("actionType", if (existing.nextDueDateMillis != nextDueDateMillis) "DUE_DATE_CHANGED" else "SECTION_UPDATED")
                        put("summary", "${actor.name} $changeDesc")
                        put("amountPaise", 0L)
                        put("sectionId", sectionId)
                        put("sectionName", cleanName)
                        if (existing.name != cleanName) {
                            put("previousValue", existing.name)
                            put("newValue", cleanName)
                        }
                        put("createdByUid", uid)
                        put("memberUids", flat.memberUids)
                        put("createdAt", FieldValue.serverTimestamp())
                    }
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "flats/${flat.id}/sections")
            Result.failure(e)
        }
    }

    private fun formatProductAuditSummary(
        products: List<ExpenseProductItem>,
        memberMap: Map<String, FlatMember>,
    ): String {
        if (products.isEmpty()) return ""
        return products.joinToString(" • ") { prod ->
            val names = prod.participantIds.mapNotNull { memberMap[it]?.name }.joinToString(", ")
            "${prod.name} ${LedgerCalculator.formatInr(prod.amountPaise)} ($names)"
        }.take(290)
    }

    suspend fun saveExpense(
        flat: Flat,
        actor: FlatMember,
        members: List<FlatMember>,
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
        productItems: List<ExpenseProductItem> = emptyList(),
        foodOrder: Boolean,
        deliveryPlatform: String?,
        orderId: String?,
        itemDetails: String?,
        receiptBase64: String?,
    ): Result<Unit> {
        val cleanTitle = title.trim().take(120)
        if (cleanTitle.isEmpty()) return Result.failure(IllegalArgumentException("Expense title is required."))
        if (amountPaise <= 0L) return Result.failure(IllegalArgumentException("Amount must be greater than ₹0."))
        if (participants.isEmpty()) return Result.failure(IllegalArgumentException("Select at least one participant."))
        return try {
            val uid = requireUserId()
            val flatRef = db.collection("flats").document(flat.id)
            val batch = db.batch()
            val expenseId = existing?.id?.takeIf { it.isNotBlank() }
                ?: "exp_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            val expRef = flatRef.collection("expenses").document(expenseId)
            val participantIds = participants.map { it.memberId }.distinct()
            val participantMaps = participants.map { it.toMap() }
            val cleanProducts = productItems.take(40)
            val productMaps = cleanProducts.map { it.toMap() }
            val cleanReceipt = receiptBase64?.takeIf { it.isNotBlank() && it.length <= 249_000 }
            val memberMap = members.associateBy { it.id }
            val productAudit = formatProductAuditSummary(cleanProducts, memberMap)

            if (existing == null) {
                batch.set(
                    expRef,
                    buildMap {
                        put("title", cleanTitle)
                        put("amountPaise", amountPaise)
                        put("paidByMemberId", paidByMemberId)
                        put("sectionId", section.id)
                        put("sectionName", section.name.take(60))
                        put("category", category.trim().ifBlank { section.name }.take(60))
                        notes?.trim()?.takeIf { it.isNotBlank() }?.let { put("notes", it.take(600)) }
                        put("expenseDateMillis", expenseDateMillis)
                        put("splitMode", splitMode.name)
                        put("participants", participantMaps)
                        put("participantIds", participantIds)
                        if (productMaps.isNotEmpty()) put("productItems", productMaps)
                        put("foodOrder", foodOrder)
                        if (foodOrder) {
                            deliveryPlatform?.trim()?.takeIf { it.isNotBlank() }?.let { put("deliveryPlatform", it.take(40)) }
                            orderId?.trim()?.takeIf { it.isNotBlank() }?.let { put("orderId", it.take(80)) }
                            itemDetails?.trim()?.takeIf { it.isNotBlank() }?.let { put("itemDetails", it.take(600)) }
                        }
                        if (cleanReceipt != null) put("receiptBase64", cleanReceipt)
                        put("deleted", false)
                        put("createdByUid", uid)
                        put("memberUids", flat.memberUids)
                        put("createdAt", FieldValue.serverTimestamp())
                        put("updatedAt", FieldValue.serverTimestamp())
                    }
                )
                batch.update(
                    flatRef.collection("sections").document(section.id),
                    mapOf("lastPaymentAtMillis" to expenseDateMillis, "updatedAt" to FieldValue.serverTimestamp())
                )
                val platformPrefix = if (foodOrder && !deliveryPlatform.isNullOrBlank()) "$deliveryPlatform " else ""
                val prodSuffix = if (cleanProducts.isNotEmpty()) " • ${cleanProducts.size} product(s)" else ""
                val reasonDetail = buildString {
                    if (productAudit.isNotBlank()) append("Products: $productAudit")
                    if (!notes.isNullOrBlank()) {
                        if (isNotEmpty()) append(" | ")
                        append(notes.trim())
                    }
                }.take(300)
                batch.set(
                    flatRef.collection("activityLogs").document("log_${UUID.randomUUID().toString().take(12)}"),
                    buildMap {
                        put("actorMemberId", actor.id)
                        put("actorName", actor.name)
                        put(
                            "actionType",
                            when {
                                cleanProducts.isNotEmpty() -> "PRODUCT_EXPENSE_ADDED"
                                cleanReceipt != null -> "EXPENSE_AND_BILL_ADDED"
                                else -> "EXPENSE_ADDED"
                            }
                        )
                        put("summary", "${actor.name} added ${LedgerCalculator.formatInr(amountPaise)} $platformPrefix$cleanTitle$prodSuffix".take(240))
                        put("amountPaise", amountPaise)
                        put("sectionId", section.id)
                        put("sectionName", section.name.take(60))
                        if (reasonDetail.isNotBlank()) put("reason", reasonDetail)
                        put("createdByUid", uid)
                        put("memberUids", flat.memberUids)
                        put("createdAt", FieldValue.serverTimestamp())
                    }
                )
            } else {
                batch.update(
                    expRef,
                    buildMap {
                        put("title", cleanTitle)
                        put("amountPaise", amountPaise)
                        put("paidByMemberId", paidByMemberId)
                        put("sectionId", section.id)
                        put("sectionName", section.name.take(60))
                        put("category", category.trim().ifBlank { section.name }.take(60))
                        put("notes", notes?.trim()?.take(600) ?: "")
                        put("expenseDateMillis", expenseDateMillis)
                        put("splitMode", splitMode.name)
                        put("participants", participantMaps)
                        put("participantIds", participantIds)
                        put("productItems", productMaps)
                        put("foodOrder", foodOrder)
                        put("deliveryPlatform", if (foodOrder) deliveryPlatform?.trim()?.take(40) ?: "" else "")
                        put("orderId", if (foodOrder) orderId?.trim()?.take(80) ?: "" else "")
                        put("itemDetails", if (foodOrder) itemDetails?.trim()?.take(600) ?: "" else "")
                        if (cleanReceipt != null) put("receiptBase64", cleanReceipt)
                        put("updatedAt", FieldValue.serverTimestamp())
                    }
                )
                val oldProdAudit = formatProductAuditSummary(existing.productItems, memberMap)
                val prevSummary = if (oldProdAudit.isNotBlank()) oldProdAudit
                else "${existing.title} (${LedgerCalculator.formatInr(existing.amountPaise)}, ${existing.splitModeEnum.label})"
                val newSummary = if (productAudit.isNotBlank()) productAudit
                else "$cleanTitle (${LedgerCalculator.formatInr(amountPaise)}, ${splitMode.label})"
                val actionType = when {
                    existing.productItems != cleanProducts -> "PRODUCT_SPLIT_UPDATED"
                    existing.participants != participants -> "SPLIT_MODIFIED"
                    else -> "EXPENSE_EDITED"
                }
                batch.set(
                    flatRef.collection("activityLogs").document("log_${UUID.randomUUID().toString().take(12)}"),
                    buildMap {
                        put("actorMemberId", actor.id)
                        put("actorName", actor.name)
                        put("actionType", actionType)
                        put(
                            "summary",
                            "${actor.name} updated $cleanTitle (${LedgerCalculator.formatInr(existing.amountPaise)} → ${LedgerCalculator.formatInr(amountPaise)})".take(240)
                        )
                        put("amountPaise", amountPaise)
                        put("sectionId", section.id)
                        put("sectionName", section.name.take(60))
                        put("previousValue", prevSummary.take(300))
                        put("newValue", newSummary.take(300))
                        if (productAudit.isNotBlank()) put("reason", "Products: $productAudit".take(300))
                        put("createdByUid", uid)
                        put("memberUids", flat.memberUids)
                        put("createdAt", FieldValue.serverTimestamp())
                    }
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "flats/${flat.id}/expenses")
            Result.failure(e)
        }
    }

    suspend fun softDeleteExpense(
        flat: Flat,
        actor: FlatMember,
        expense: Expense,
        reason: String,
    ): Result<Unit> {
        val cleanReason = reason.trim().ifBlank { "Removed by flatmate" }.take(200)
        return try {
            val uid = requireUserId()
            val flatRef = db.collection("flats").document(flat.id)
            val batch = db.batch()
            batch.update(
                flatRef.collection("expenses").document(expense.id),
                mapOf(
                    "deleted" to true,
                    "deletedReason" to cleanReason,
                    "deletedByMemberId" to actor.id,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.set(
                flatRef.collection("activityLogs").document("log_${UUID.randomUUID().toString().take(12)}"),
                buildMap {
                    put("actorMemberId", actor.id)
                    put("actorName", actor.name)
                    put("actionType", "EXPENSE_DELETED")
                    put("summary", "${actor.name} soft-deleted ${expense.title} (${LedgerCalculator.formatInr(expense.amountPaise)})")
                    put("amountPaise", expense.amountPaise)
                    put("sectionId", expense.sectionId)
                    put("sectionName", expense.sectionName)
                    put("previousValue", "${expense.title} — ${LedgerCalculator.formatInr(expense.amountPaise)}")
                    put("newValue", "Deleted")
                    put("reason", cleanReason)
                    put("createdByUid", uid)
                    put("memberUids", flat.memberUids)
                    put("createdAt", FieldValue.serverTimestamp())
                }
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "flats/${flat.id}/expenses/${expense.id}")
            Result.failure(e)
        }
    }

    suspend fun recordPayment(
        flat: Flat,
        actor: FlatMember,
        fromMember: FlatMember,
        toMember: FlatMember,
        amountPaise: Long,
        notes: String?,
        receiptBase64: String?,
    ): Result<Unit> {
        if (fromMember.id == toMember.id) {
            return Result.failure(IllegalArgumentException("Payer and receiver must be different flatmates."))
        }
        if (amountPaise <= 0L) {
            return Result.failure(IllegalArgumentException("Payment amount must be greater than ₹0."))
        }
        return try {
            val uid = requireUserId()
            val flatRef = db.collection("flats").document(flat.id)
            val payId = "pay_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            val cleanReceipt = receiptBase64?.takeIf { it.isNotBlank() && it.length <= 249_000 }
            val batch = db.batch()
            batch.set(
                flatRef.collection("payments").document(payId),
                buildMap {
                    put("fromMemberId", fromMember.id)
                    put("toMemberId", toMember.id)
                    put("amountPaise", amountPaise)
                    put("status", PaymentStatus.PENDING.name)
                    notes?.trim()?.takeIf { it.isNotBlank() }?.let { put("notes", it.take(300)) }
                    if (cleanReceipt != null) put("receiptBase64", cleanReceipt)
                    put("createdByUid", uid)
                    put("memberUids", flat.memberUids)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
            )
            batch.set(
                flatRef.collection("activityLogs").document("log_${UUID.randomUUID().toString().take(12)}"),
                buildMap {
                    put("actorMemberId", actor.id)
                    put("actorName", actor.name)
                    put("actionType", "PAYMENT_RECORDED")
                    put("summary", "${fromMember.name} recorded ${LedgerCalculator.formatInr(amountPaise)} payment to ${toMember.name} (Pending)")
                    put("amountPaise", amountPaise)
                    if (!notes.isNullOrBlank()) put("reason", notes.trim().take(300))
                    put("createdByUid", uid)
                    put("memberUids", flat.memberUids)
                    put("createdAt", FieldValue.serverTimestamp())
                }
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "flats/${flat.id}/payments")
            Result.failure(e)
        }
    }

    suspend fun confirmOrRejectPayment(
        flat: Flat,
        actor: FlatMember,
        payment: Payment,
        fromName: String,
        toName: String,
        confirm: Boolean,
        note: String? = null,
    ): Result<Unit> {
        if (payment.statusEnum != PaymentStatus.PENDING) {
            return Result.failure(IllegalStateException("This payment has already been finalized."))
        }
        return try {
            val uid = requireUserId()
            val newStatus = if (confirm) PaymentStatus.CONFIRMED else PaymentStatus.REJECTED
            val flatRef = db.collection("flats").document(flat.id)
            val batch = db.batch()
            batch.update(
                flatRef.collection("payments").document(payment.id),
                buildMap {
                    put("status", newStatus.name)
                    put("confirmedByUid", uid)
                    if (!note.isNullOrBlank()) put("notes", note.trim().take(300))
                    put("updatedAt", FieldValue.serverTimestamp())
                }
            )
            batch.set(
                flatRef.collection("activityLogs").document("log_${UUID.randomUUID().toString().take(12)}"),
                buildMap {
                    put("actorMemberId", actor.id)
                    put("actorName", actor.name)
                    put("actionType", if (confirm) "PAYMENT_CONFIRMED" else "PAYMENT_DISPUTED")
                    put(
                        "summary",
                        if (confirm) "${actor.name} confirmed ${LedgerCalculator.formatInr(payment.amountPaise)} received by $toName from $fromName"
                        else "${actor.name} disputed ${LedgerCalculator.formatInr(payment.amountPaise)} payment from $fromName to $toName"
                    )
                    put("amountPaise", payment.amountPaise)
                    put("previousValue", PaymentStatus.PENDING.label)
                    put("newValue", newStatus.label)
                    if (!note.isNullOrBlank()) put("reason", note.trim().take(300))
                    put("createdByUid", uid)
                    put("memberUids", flat.memberUids)
                    put("createdAt", FieldValue.serverTimestamp())
                }
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "flats/${flat.id}/payments/${payment.id}")
            Result.failure(e)
        }
    }

    suspend fun updateRemindersPreference(enabled: Boolean): Result<Unit> {
        return try {
            val uid = requireUserId()
            db.collection("users").document(uid)
                .update(mapOf("remindersEnabled" to enabled, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
            Result.failure(e)
        }
    }
}
