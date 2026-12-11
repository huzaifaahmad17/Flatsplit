package com.example.domain

import com.example.model.Expense
import com.example.model.ExpenseParticipant
import com.example.model.ExpenseProductItem
import com.example.model.ExpenseSection
import com.example.model.FlatMember
import com.example.model.Payment
import com.example.model.PaymentStatus
import com.example.model.SplitMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

enum class DeadlineStatus(val label: String) {
    OVERDUE("Overdue"),
    DUE_SOON("Due Soon"),
    UPCOMING("Upcoming"),
    PAID("Paid"),
    NO_DEADLINE("No Due Date"),
}

data class MemberLedgerSummary(
    val member: FlatMember,
    val totalPaidPaise: Long,
    val totalSharePaise: Long,
    val confirmedPaidOutPaise: Long,
    val confirmedReceivedPaise: Long,
    val pendingOutgoingPaise: Long,
    val pendingIncomingPaise: Long,
    val netBalancePaise: Long, // Positive = receives money, Negative = owes money
)

data class DebtSuggestion(
    val fromMember: FlatMember,
    val toMember: FlatMember,
    val amountPaise: Long,
)

data class SectionLedgerSummary(
    val section: ExpenseSection,
    val totalSpentPaise: Long,
    val expenseCount: Int,
    val lastExpenseMillis: Long,
    val memberSummaries: List<MemberLedgerSummary>,
    val sectionDebts: List<DebtSuggestion>,
    val deadlineStatus: DeadlineStatus,
)

data class ProductInvolvementEntry(
    val expenseId: String,
    val expenseTitle: String,
    val sectionName: String,
    val expenseDateMillis: Long,
    val paidByMemberId: String,
    val productName: String,
    val productAmountPaise: Long,
    val involvedMemberIds: List<String>,
    val isInvolved: Boolean,
    val memberSharePaise: Long,
)

data class ProductSplitSummary(
    val totalAmountPaise: Long,
    val resolvedProducts: List<ExpenseProductItem>,
    val aggregatedParticipants: List<ExpenseParticipant>,
)

data class FlatLedgerSnapshot(
    val totalExpensesPaise: Long = 0L,
    val activeExpenseCount: Int = 0,
    val totalPendingSettlementPaise: Long = 0L,
    val totalOutstandingDebtPaise: Long = 0L,
    val memberSummaries: List<MemberLedgerSummary> = emptyList(),
    val simplifiedDebts: List<DebtSuggestion> = emptyList(),
    val sectionSummaries: List<SectionLedgerSummary> = emptyList(),
)

object LedgerCalculator {

    fun calculateSplits(
        amountPaise: Long,
        splitMode: SplitMode,
        selectedMemberIds: List<String>,
        exactPaiseByMember: Map<String, Long> = emptyMap(),
        percentageBpsByMember: Map<String, Long> = emptyMap(),
        shareUnitsByMember: Map<String, Long> = emptyMap(),
    ): Result<List<ExpenseParticipant>> {
        if (amountPaise <= 0L) {
            return Result.failure(IllegalArgumentException("Amount must be greater than ₹0."))
        }
        val uniqueMembers = selectedMemberIds.distinct()
        if (uniqueMembers.isEmpty()) {
            return Result.failure(IllegalArgumentException("Select at least one participant."))
        }

        return when (splitMode) {
            SplitMode.ALL_EQUAL, SplitMode.SELECTED_EQUAL -> {
                val count = uniqueMembers.size.toLong()
                val baseShare = amountPaise / count
                val remainder = (amountPaise % count).toInt()
                val participants = uniqueMembers.mapIndexed { index, memberId ->
                    val share = baseShare + if (index < remainder) 1L else 0L
                    ExpenseParticipant(
                        memberId = memberId,
                        sharePaise = share,
                        percentageBps = ((share * 10000L) / amountPaise),
                        shareUnits = 1L,
                    )
                }
                Result.success(participants)
            }

            SplitMode.EXACT -> {
                val shares = uniqueMembers.map { memberId ->
                    val share = exactPaiseByMember[memberId] ?: 0L
                    if (share < 0L) {
                        return Result.failure(IllegalArgumentException("Participant amounts cannot be negative."))
                    }
                    memberId to share
                }.filter { it.second > 0L }
                if (shares.isEmpty()) {
                    return Result.failure(IllegalArgumentException("Enter a positive amount for at least one participant."))
                }
                val sum = shares.sumOf { it.second }
                if (sum != amountPaise) {
                    return Result.failure(
                        IllegalArgumentException(
                            "Split total (${formatInr(sum)}) must equal bill total (${formatInr(amountPaise)})."
                        )
                    )
                }
                Result.success(
                    shares.map { (memberId, share) ->
                        ExpenseParticipant(
                            memberId = memberId,
                            sharePaise = share,
                            percentageBps = ((share * 10000L) / amountPaise),
                            shareUnits = 1L,
                        )
                    }
                )
            }

            SplitMode.PERCENTAGE -> {
                val entries = uniqueMembers.map { memberId ->
                    val bps = percentageBpsByMember[memberId] ?: 0L
                    if (bps < 0L) {
                        return Result.failure(IllegalArgumentException("Percentages cannot be negative."))
                    }
                    memberId to bps
                }.filter { it.second > 0L }
                if (entries.isEmpty()) {
                    return Result.failure(IllegalArgumentException("Assign percentages totaling 100%."))
                }
                val totalBps = entries.sumOf { it.second }
                if (totalBps != 10000L) {
                    val pctText = String.format(Locale.US, "%.1f%%", totalBps / 100.0)
                    return Result.failure(IllegalArgumentException("Percentages total $pctText; must equal 100%."))
                }
                val rawShares = entries.map { (memberId, bps) ->
                    memberId to (amountPaise * bps) / 10000L
                }.toMutableList()
                val allocated = rawShares.sumOf { it.second }
                var diff = amountPaise - allocated
                var idx = 0
                while (diff > 0L && rawShares.isNotEmpty()) {
                    val cur = rawShares[idx % rawShares.size]
                    rawShares[idx % rawShares.size] = cur.first to (cur.second + 1L)
                    diff--
                    idx++
                }
                Result.success(
                    entries.mapIndexed { i, (memberId, bps) ->
                        ExpenseParticipant(
                            memberId = memberId,
                            sharePaise = rawShares[i].second,
                            percentageBps = bps,
                            shareUnits = 1L,
                        )
                    }
                )
            }

            SplitMode.SHARES -> {
                val entries = uniqueMembers.map { memberId ->
                    val units = shareUnitsByMember[memberId] ?: 0L
                    if (units < 0L) {
                        return Result.failure(IllegalArgumentException("Share weights cannot be negative."))
                    }
                    memberId to units
                }.filter { it.second > 0L }
                if (entries.isEmpty()) {
                    return Result.failure(IllegalArgumentException("Assign at least 1 share unit to a participant."))
                }
                val totalUnits = entries.sumOf { it.second }
                val rawShares = entries.map { (memberId, units) ->
                    memberId to (amountPaise * units) / totalUnits
                }.toMutableList()
                val allocated = rawShares.sumOf { it.second }
                var diff = amountPaise - allocated
                var idx = 0
                while (diff > 0L && rawShares.isNotEmpty()) {
                    val cur = rawShares[idx % rawShares.size]
                    rawShares[idx % rawShares.size] = cur.first to (cur.second + 1L)
                    diff--
                    idx++
                }
                Result.success(
                    entries.mapIndexed { i, (memberId, units) ->
                        val share = rawShares[i].second
                        ExpenseParticipant(
                            memberId = memberId,
                            sharePaise = share,
                            percentageBps = ((share * 10000L) / amountPaise),
                            shareUnits = units,
                        )
                    }
                )
            }
            SplitMode.ITEMS -> {
                val count = uniqueMembers.size.toLong()
                val baseShare = amountPaise / count
                val remainder = (amountPaise % count).toInt()
                Result.success(
                    uniqueMembers.mapIndexed { index, memberId ->
                        val share = baseShare + if (index < remainder) 1L else 0L
                        ExpenseParticipant(
                            memberId = memberId,
                            sharePaise = share,
                            percentageBps = ((share * 10000L) / amountPaise),
                            shareUnits = 1L,
                        )
                    }
                )
            }
        }
    }

    fun calculateProductItemSplits(
        rawProducts: List<ExpenseProductItem>,
    ): Result<ProductSplitSummary> {
        if (rawProducts.isEmpty()) {
            return Result.failure(IllegalArgumentException("Add at least one product item."))
        }
        val resolved = mutableListOf<ExpenseProductItem>()
        val memberTotals = linkedMapOf<String, Long>()
        var grandTotal = 0L

        rawProducts.forEachIndexed { idx, prod ->
            val cleanName = prod.name.trim()
            if (cleanName.isEmpty()) {
                return Result.failure(IllegalArgumentException("Enter a name for product #${idx + 1}."))
            }
            if (prod.amountPaise <= 0L) {
                return Result.failure(IllegalArgumentException("Enter a positive ₹ price for '$cleanName'."))
            }
            val uniqueParticipants = prod.participantIds.distinct()
            if (uniqueParticipants.isEmpty()) {
                return Result.failure(IllegalArgumentException("Select at least one flatmate for '$cleanName'."))
            }
            val itemShares = calculateSplits(
                amountPaise = prod.amountPaise,
                splitMode = SplitMode.SELECTED_EQUAL,
                selectedMemberIds = uniqueParticipants,
            ).getOrElse { return Result.failure(it) }

            itemShares.forEach { share ->
                memberTotals[share.memberId] = (memberTotals[share.memberId] ?: 0L) + share.sharePaise
            }
            grandTotal += prod.amountPaise
            resolved += ExpenseProductItem(
                id = prod.id.ifBlank { "prod_${idx + 1}" },
                name = cleanName.take(80),
                amountPaise = prod.amountPaise,
                participantIds = uniqueParticipants,
                shares = itemShares,
            )
        }

        if (grandTotal <= 0L) {
            return Result.failure(IllegalArgumentException("Total product amount must be greater than ₹0."))
        }

        val aggregated = memberTotals.map { (memberId, sharePaise) ->
            ExpenseParticipant(
                memberId = memberId,
                sharePaise = sharePaise,
                percentageBps = (sharePaise * 10000L) / grandTotal,
                shareUnits = 1L,
            )
        }
        return Result.success(
            ProductSplitSummary(
                totalAmountPaise = grandTotal,
                resolvedProducts = resolved,
                aggregatedParticipants = aggregated,
            )
        )
    }

    fun computeMemberProductInvolvement(
        expenses: List<Expense>,
        memberId: String,
    ): List<ProductInvolvementEntry> {
        val entries = mutableListOf<ProductInvolvementEntry>()
        for (exp in expenses) {
            if (exp.deleted) continue
            if (exp.productItems.isNotEmpty()) {
                for (prod in exp.productItems) {
                    val memberShare = prod.shares.firstOrNull { it.memberId == memberId }?.sharePaise
                        ?: if (memberId in prod.participantIds && prod.participantIds.isNotEmpty()) {
                            prod.amountPaise / prod.participantIds.size
                        } else 0L
                    val isInvolved = memberId in prod.participantIds || memberShare > 0L
                    entries += ProductInvolvementEntry(
                        expenseId = exp.id,
                        expenseTitle = exp.title,
                        sectionName = exp.sectionName,
                        expenseDateMillis = exp.expenseDateMillis,
                        paidByMemberId = exp.paidByMemberId,
                        productName = prod.name,
                        productAmountPaise = prod.amountPaise,
                        involvedMemberIds = prod.participantIds,
                        isInvolved = isInvolved,
                        memberSharePaise = memberShare,
                    )
                }
            }
        }
        return entries.sortedByDescending { it.expenseDateMillis }
    }

    fun computeFlatLedger(
        members: List<FlatMember>,
        sections: List<ExpenseSection>,
        expenses: List<Expense>,
        payments: List<Payment>,
        nowMillis: Long = System.currentTimeMillis(),
    ): FlatLedgerSnapshot {
        val activeExpenses = expenses.filter { !it.deleted }
        val activeMembers = members.filter { it.active }
        val memberMap = members.associateBy { it.id }

        val paidByMember = mutableMapOf<String, Long>()
        val shareByMember = mutableMapOf<String, Long>()
        for (expense in activeExpenses) {
            paidByMember[expense.paidByMemberId] =
                (paidByMember[expense.paidByMemberId] ?: 0L) + expense.amountPaise
            for (p in expense.participants) {
                shareByMember[p.memberId] = (shareByMember[p.memberId] ?: 0L) + p.sharePaise
            }
        }

        val confirmedOut = mutableMapOf<String, Long>()
        val confirmedIn = mutableMapOf<String, Long>()
        val pendingOut = mutableMapOf<String, Long>()
        val pendingIn = mutableMapOf<String, Long>()

        for (payment in payments) {
            when (payment.statusEnum) {
                PaymentStatus.CONFIRMED -> {
                    confirmedOut[payment.fromMemberId] =
                        (confirmedOut[payment.fromMemberId] ?: 0L) + payment.amountPaise
                    confirmedIn[payment.toMemberId] =
                        (confirmedIn[payment.toMemberId] ?: 0L) + payment.amountPaise
                }
                PaymentStatus.PENDING -> {
                    pendingOut[payment.fromMemberId] =
                        (pendingOut[payment.fromMemberId] ?: 0L) + payment.amountPaise
                    pendingIn[payment.toMemberId] =
                        (pendingIn[payment.toMemberId] ?: 0L) + payment.amountPaise
                }
                PaymentStatus.REJECTED -> Unit
            }
        }

        // Include any inactive members only if they appear in historical transactions
        val relevantMembers = members.filter { m ->
            m.active ||
                (paidByMember[m.id] ?: 0L) > 0L ||
                (shareByMember[m.id] ?: 0L) > 0L ||
                (confirmedOut[m.id] ?: 0L) > 0L ||
                (confirmedIn[m.id] ?: 0L) > 0L
        }.ifEmpty { activeMembers }

        val memberSummaries = relevantMembers.map { member ->
            val paid = paidByMember[member.id] ?: 0L
            val share = shareByMember[member.id] ?: 0L
            val sent = confirmedOut[member.id] ?: 0L
            val received = confirmedIn[member.id] ?: 0L
            val net = paid - share + sent - received
            MemberLedgerSummary(
                member = member,
                totalPaidPaise = paid,
                totalSharePaise = share,
                confirmedPaidOutPaise = sent,
                confirmedReceivedPaise = received,
                pendingOutgoingPaise = pendingOut[member.id] ?: 0L,
                pendingIncomingPaise = pendingIn[member.id] ?: 0L,
                netBalancePaise = net,
            )
        }

        val simplifiedDebts = simplifyDebts(memberSummaries)
        val totalExpensesPaise = activeExpenses.sumOf { it.amountPaise }
        val totalPendingSettlementPaise = payments
            .filter { it.statusEnum == PaymentStatus.PENDING }
            .sumOf { it.amountPaise }
        val totalOutstandingDebtPaise = memberSummaries
            .filter { it.netBalancePaise > 0L }
            .sumOf { it.netBalancePaise }

        val expensesBySection = activeExpenses.groupBy { it.sectionId }
        val sectionSummaries = sections.map { section ->
            val secExpenses = expensesBySection[section.id].orEmpty()
            val secPaid = mutableMapOf<String, Long>()
            val secShare = mutableMapOf<String, Long>()
            for (exp in secExpenses) {
                secPaid[exp.paidByMemberId] = (secPaid[exp.paidByMemberId] ?: 0L) + exp.amountPaise
                for (p in exp.participants) {
                    secShare[p.memberId] = (secShare[p.memberId] ?: 0L) + p.sharePaise
                }
            }
            val secMembers = relevantMembers.map { m ->
                val p = secPaid[m.id] ?: 0L
                val s = secShare[m.id] ?: 0L
                MemberLedgerSummary(
                    member = m,
                    totalPaidPaise = p,
                    totalSharePaise = s,
                    confirmedPaidOutPaise = 0L,
                    confirmedReceivedPaise = 0L,
                    pendingOutgoingPaise = 0L,
                    pendingIncomingPaise = 0L,
                    netBalancePaise = p - s,
                )
            }
            val lastExpenseMs = secExpenses.maxOfOrNull { it.expenseDateMillis } ?: section.lastPaymentAtMillis
            val deadlineStatus = computeDeadlineStatus(section, lastExpenseMs, nowMillis)
            SectionLedgerSummary(
                section = section,
                totalSpentPaise = secExpenses.sumOf { it.amountPaise },
                expenseCount = secExpenses.size,
                lastExpenseMillis = lastExpenseMs,
                memberSummaries = secMembers,
                sectionDebts = simplifyDebts(secMembers),
                deadlineStatus = deadlineStatus,
            )
        }

        return FlatLedgerSnapshot(
            totalExpensesPaise = totalExpensesPaise,
            activeExpenseCount = activeExpenses.size,
            totalPendingSettlementPaise = totalPendingSettlementPaise,
            totalOutstandingDebtPaise = totalOutstandingDebtPaise,
            memberSummaries = memberSummaries,
            simplifiedDebts = simplifiedDebts,
            sectionSummaries = sectionSummaries,
        )
    }

    fun computeDeadlineStatus(
        section: ExpenseSection,
        lastExpenseMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
    ): DeadlineStatus {
        val due = section.nextDueDateMillis
        if (due <= 0L) return DeadlineStatus.NO_DEADLINE
        val threeDaysMillis = 3L * 24L * 60L * 60L * 1000L
        val twentyDaysMillis = 20L * 24L * 60L * 60L * 1000L
        if (section.lastPaymentAtMillis > 0L && section.lastPaymentAtMillis >= due - twentyDaysMillis && nowMillis <= due) {
            return DeadlineStatus.PAID
        }
        if (lastExpenseMillis >= due - twentyDaysMillis && nowMillis <= due && section.lastPaymentAtMillis > 0L) {
            return DeadlineStatus.PAID
        }
        return when {
            nowMillis > due -> DeadlineStatus.OVERDUE
            due - nowMillis <= threeDaysMillis -> DeadlineStatus.DUE_SOON
            else -> DeadlineStatus.UPCOMING
        }
    }

    private fun simplifyDebts(summaries: List<MemberLedgerSummary>): List<DebtSuggestion> {
        val creditors = summaries
            .filter { it.netBalancePaise > 0L }
            .map { it.member to it.netBalancePaise }
            .sortedByDescending { it.second }
            .toMutableList()
        val debtors = summaries
            .filter { it.netBalancePaise < 0L }
            .map { it.member to abs(it.netBalancePaise) }
            .sortedByDescending { it.second }
            .toMutableList()

        val result = mutableListOf<DebtSuggestion>()
        var cIdx = 0
        var dIdx = 0
        while (cIdx < creditors.size && dIdx < debtors.size) {
            val (creditor, credAmt) = creditors[cIdx]
            val (debtor, debtAmt) = debtors[dIdx]
            val settleAmt = minOf(credAmt, debtAmt)
            if (settleAmt > 0L) {
                result += DebtSuggestion(
                    fromMember = debtor,
                    toMember = creditor,
                    amountPaise = settleAmt,
                )
            }
            val remCred = credAmt - settleAmt
            val remDebt = debtAmt - settleAmt
            if (remCred == 0L) cIdx++ else creditors[cIdx] = creditor to remCred
            if (remDebt == 0L) dIdx++ else debtors[dIdx] = debtor to remDebt
        }
        return result
    }

    fun formatInr(paise: Long, includeSign: Boolean = false): String {
        val negative = paise < 0L
        val absPaise = abs(paise)
        val rupees = absPaise / 100L
        val remPaise = absPaise % 100L
        val formatter = NumberFormat.getIntegerInstance(Locale.forLanguageTag("en-IN"))
        val wholeStr = formatter.format(rupees)
        val amountStr = if (remPaise == 0L) {
            "₹$wholeStr"
        } else {
            val dec = remPaise.toString().padStart(2, '0')
            "₹$wholeStr.$dec"
        }
        return when {
            negative -> "-$amountStr"
            includeSign && paise > 0L -> "+$amountStr"
            else -> amountStr
        }
    }

    fun rupeesInputToPaise(input: String): Long? {
        val cleaned = input.trim().replace(",", "").replace("₹", "")
        if (cleaned.isEmpty()) return null
        val bd = cleaned.toBigDecimalOrNull() ?: return null
        if (bd < java.math.BigDecimal.ZERO) return null
        return bd.multiply(java.math.BigDecimal(100)).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
    }
}
