package com.example

import com.example.domain.LedgerCalculator
import com.example.model.Expense
import com.example.model.ExpenseSection
import com.example.model.FlatMember
import com.example.model.Payment
import com.example.model.PaymentStatus
import com.example.model.SplitMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerCalculatorTest {

    private fun sampleMembers(count: Int = 5): List<FlatMember> =
        (1..count).map { idx -> FlatMember(id = "m$idx", name = "Member $idx", active = true) }

    @Test
    fun equalSplitDistributesRemainderPaiseExactly() {
        val result = LedgerCalculator.calculateSplits(
            amountPaise = 10000L, // ₹100.00 across 3 members
            splitMode = SplitMode.SELECTED_EQUAL,
            selectedMemberIds = listOf("m1", "m2", "m3"),
        ).getOrThrow()

        assertEquals(3, result.size)
        assertEquals(10000L, result.sumOf { it.sharePaise })
        assertEquals(3334L, result[0].sharePaise)
        assertEquals(3333L, result[1].sharePaise)
        assertEquals(3333L, result[2].sharePaise)
    }

    @Test
    fun exactCustomSplitSupportsUnequalGroceriesExample() {
        val result = LedgerCalculator.calculateSplits(
            amountPaise = 100000L, // ₹1,000
            splitMode = SplitMode.EXACT,
            selectedMemberIds = listOf("m1", "m2", "m3", "m4", "m5"),
            exactPaiseByMember = mapOf(
                "m1" to 30000L,
                "m2" to 20000L,
                "m3" to 20000L,
                "m4" to 15000L,
                "m5" to 15000L,
            ),
        ).getOrThrow()

        assertEquals(100000L, result.sumOf { it.sharePaise })
        assertEquals(30000L, result.first { it.memberId == "m1" }.sharePaise)
    }

    @Test
    fun percentageAndShareModesSumToExactAmount() {
        val pct = LedgerCalculator.calculateSplits(
            amountPaise = 85000L,
            splitMode = SplitMode.PERCENTAGE,
            selectedMemberIds = listOf("m1", "m2", "m3"),
            percentageBpsByMember = mapOf("m1" to 5000L, "m2" to 3000L, "m3" to 2000L),
        ).getOrThrow()
        assertEquals(85000L, pct.sumOf { it.sharePaise })

        val shares = LedgerCalculator.calculateSplits(
            amountPaise = 10000L,
            splitMode = SplitMode.SHARES,
            selectedMemberIds = listOf("m1", "m2"),
            shareUnitsByMember = mapOf("m1" to 2L, "m2" to 1L),
        ).getOrThrow()
        assertEquals(10000L, shares.sumOf { it.sharePaise })
        assertTrue(shares[0].sharePaise > shares[1].sharePaise)
    }

    @Test
    fun pendingPaymentsDoNotChangeNetBalanceUntilConfirmed() {
        val members = sampleMembers(3)
        val sections = listOf(ExpenseSection(id = "s1", name = "Groceries"))
        val participants = LedgerCalculator.calculateSplits(
            amountPaise = 90000L,
            splitMode = SplitMode.ALL_EQUAL,
            selectedMemberIds = members.map { it.id },
        ).getOrThrow()

        val expense = Expense(
            id = "e1",
            title = "Groceries",
            amountPaise = 90000L,
            paidByMemberId = "m1",
            sectionId = "s1",
            sectionName = "Groceries",
            participants = participants,
            participantIds = members.map { it.id },
        )

        val pendingPayment = Payment(
            id = "p1",
            fromMemberId = "m2",
            toMemberId = "m1",
            amountPaise = 30000L,
            status = PaymentStatus.PENDING.name,
        )
        val confirmedPayment = Payment(
            id = "p2",
            fromMemberId = "m3",
            toMemberId = "m1",
            amountPaise = 30000L,
            status = PaymentStatus.CONFIRMED.name,
        )

        val ledger = LedgerCalculator.computeFlatLedger(
            members = members,
            sections = sections,
            expenses = listOf(expense),
            payments = listOf(pendingPayment, confirmedPayment),
        )

        val m1 = ledger.memberSummaries.first { it.member.id == "m1" }
        val m2 = ledger.memberSummaries.first { it.member.id == "m2" }
        val m3 = ledger.memberSummaries.first { it.member.id == "m3" }

        // m1 paid 900, share 300, received 300 confirmed -> net +300 (30000 paise)
        assertEquals(30000L, m1.netBalancePaise)
        // m2 only has pending payment -> still owes 300 (-30000 paise)
        assertEquals(-30000L, m2.netBalancePaise)
        // m3 confirmed payment of 300 -> net 0
        assertEquals(0L, m3.netBalancePaise)
        assertEquals(1, ledger.simplifiedDebts.size)
        assertEquals("m2", ledger.simplifiedDebts.first().fromMember.id)
        assertEquals("m1", ledger.simplifiedDebts.first().toMember.id)
        assertEquals(30000L, ledger.simplifiedDebts.first().amountPaise)
    }

    @Test
    fun productItemSplitsCalculateExactMemberInvolvement() {
        val rice = com.example.model.ExpenseProductItem(
            id = "p_rice",
            name = "5kg Rice",
            amountPaise = 45000L, // ₹450 across Huzaifa(m1), Rahul(m2), Sakib(m3) -> ₹150 each
            participantIds = listOf("m1", "m2", "m3"),
        )
        val eggTray = com.example.model.ExpenseProductItem(
            id = "p_eggs",
            name = "Egg Tray",
            amountPaise = 20000L, // ₹200 across Huzaifa(m1), Rahul(m2) -> ₹100 each
            participantIds = listOf("m1", "m2"),
        )

        val splitSummary = LedgerCalculator.calculateProductItemSplits(listOf(rice, eggTray)).getOrThrow()
        assertEquals(65000L, splitSummary.totalAmountPaise)
        assertEquals(3, splitSummary.aggregatedParticipants.size)

        val shares = splitSummary.aggregatedParticipants.associateBy { it.memberId }
        assertEquals(25000L, shares["m1"]?.sharePaise) // ₹150 + ₹100
        assertEquals(25000L, shares["m2"]?.sharePaise) // ₹150 + ₹100
        assertEquals(15000L, shares["m3"]?.sharePaise) // ₹150 only

        val expense = Expense(
            id = "e_grocery",
            title = "Weekly Ration",
            amountPaise = splitSummary.totalAmountPaise,
            paidByMemberId = "m1",
            sectionId = "sec_ration",
            sectionName = "Home Ration / Groceries",
            splitMode = SplitMode.ITEMS.name,
            participants = splitSummary.aggregatedParticipants,
            participantIds = splitSummary.aggregatedParticipants.map { it.memberId },
            productItems = splitSummary.resolvedProducts,
        )

        val sakibInvolvement = LedgerCalculator.computeMemberProductInvolvement(listOf(expense), "m3")
        assertEquals(2, sakibInvolvement.size)
        val sakibRice = sakibInvolvement.first { it.productName == "5kg Rice" }
        val sakibEgg = sakibInvolvement.first { it.productName == "Egg Tray" }
        assertTrue(sakibRice.isInvolved)
        assertEquals(15000L, sakibRice.memberSharePaise)
        assertTrue(!sakibEgg.isInvolved)
        assertEquals(0L, sakibEgg.memberSharePaise)
    }
}
