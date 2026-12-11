package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.domain.FlatLedgerSnapshot
import com.example.domain.LedgerCalculator
import com.example.model.Expense
import com.example.model.FlatMember
import com.example.model.Payment
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ExportUtils {

    private val dateTimeFormat = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())

    fun writeCsv(
        outputStream: OutputStream,
        flatName: String,
        expenses: List<Expense>,
        members: List<FlatMember>,
        ledger: FlatLedgerSnapshot,
    ) {
        val memberMap = members.associateBy { it.id }
        val sb = StringBuilder()
        sb.appendLine("FlatSplit Expense Report - ${csvEscape(flatName)}")
        sb.appendLine("Generated,${csvEscape(dateTimeFormat.format(Date()))}")
        sb.appendLine()
        sb.appendLine("Member Summary")
        sb.appendLine("Member,Paid (INR),Share (INR),Net Balance (INR),Status")
        ledger.memberSummaries.forEach { m ->
            val status = when {
                m.netBalancePaise > 0L -> "Will Receive"
                m.netBalancePaise < 0L -> "Owes"
                else -> "Settled"
            }
            sb.appendLine(
                listOf(
                    csvEscape(m.member.name),
                    csvEscape(LedgerCalculator.formatInr(m.totalPaidPaise)),
                    csvEscape(LedgerCalculator.formatInr(m.totalSharePaise)),
                    csvEscape(LedgerCalculator.formatInr(m.netBalancePaise, includeSign = true)),
                    status,
                ).joinToString(",")
            )
        }
        sb.appendLine()
        sb.appendLine("Expenses")
        sb.appendLine("Date,Title,Section,Category,Paid By,Amount (INR),Split Mode,Participants,Food Platform,Order ID,Notes,Status")
        expenses.sortedByDescending { it.expenseDateMillis }.forEach { exp ->
            val payer = memberMap[exp.paidByMemberId]?.name ?: "Unknown"
            val parts = exp.participants.joinToString(" | ") { p ->
                val name = memberMap[p.memberId]?.name ?: "Member"
                "$name: ${LedgerCalculator.formatInr(p.sharePaise)}"
            }
            sb.appendLine(
                listOf(
                    csvEscape(dateTimeFormat.format(Date(exp.expenseDateMillis))),
                    csvEscape(exp.title),
                    csvEscape(exp.sectionName),
                    csvEscape(exp.category),
                    csvEscape(payer),
                    csvEscape(LedgerCalculator.formatInr(exp.amountPaise)),
                    csvEscape(exp.splitModeEnum.label),
                    csvEscape(parts),
                    csvEscape(exp.deliveryPlatform.orEmpty()),
                    csvEscape(exp.orderId.orEmpty()),
                    csvEscape(exp.notes.orEmpty()),
                    if (exp.deleted) "Deleted (${exp.deletedReason.orEmpty()})" else "Active",
                ).joinToString(",")
            )
        }
        outputStream.bufferedWriter().use { it.write(sb.toString()) }
    }

    fun writePdf(
        outputStream: OutputStream,
        flatName: String,
        periodLabel: String,
        expenses: List<Expense>,
        payments: List<Payment>,
        members: List<FlatMember>,
        ledger: FlatLedgerSnapshot,
    ) {
        val memberMap = members.associateBy { it.id }
        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        var pageNumber = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas = page.canvas

        val titlePaint = Paint().apply {
            color = Color.parseColor("#0F172A")
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerPaint = Paint().apply {
            color = Color.parseColor("#4F46E5")
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint().apply {
            color = Color.parseColor("#1E293B")
            textSize = 10.5f
        }
        val mutedPaint = Paint().apply {
            color = Color.parseColor("#64748B")
            textSize = 9.5f
        }
        val linePaint = Paint().apply {
            color = Color.parseColor("#E2E8F0")
            strokeWidth = 1f
        }

        var y = 48f
        fun ensureSpace(needed: Float) {
            if (y + needed > pageHeight - 40f) {
                doc.finishPage(page)
                pageNumber++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page.canvas
                y = 44f
            }
        }

        canvas.drawText("FlatSplit Report — $flatName", 36f, y, titlePaint)
        y += 18f
        canvas.drawText("Period: $periodLabel  •  Generated ${dateTimeFormat.format(Date())}", 36f, y, mutedPaint)
        y += 14f
        canvas.drawLine(36f, y, pageWidth - 36f, y, linePaint)
        y += 22f

        canvas.drawText(
            "Total Flat Spend: ${LedgerCalculator.formatInr(ledger.totalExpensesPaise)}   |   Active Bills: ${ledger.activeExpenseCount}   |   Pending Settlements: ${LedgerCalculator.formatInr(ledger.totalPendingSettlementPaise)}",
            36f,
            y,
            bodyPaint,
        )
        y += 24f

        canvas.drawText("Flatmate Balances", 36f, y, headerPaint)
        y += 16f
        ledger.memberSummaries.forEach { summary ->
            ensureSpace(18f)
            val status = when {
                summary.netBalancePaise > 0L -> "Receives ${LedgerCalculator.formatInr(summary.netBalancePaise)}"
                summary.netBalancePaise < 0L -> "Owes ${LedgerCalculator.formatInr(-summary.netBalancePaise)}"
                else -> "Settled"
            }
            canvas.drawText(
                "${summary.member.name}: Paid ${LedgerCalculator.formatInr(summary.totalPaidPaise)}  |  Share ${LedgerCalculator.formatInr(summary.totalSharePaise)}  |  $status",
                36f,
                y,
                bodyPaint,
            )
            y += 15f
        }

        y += 14f
        ensureSpace(32f)
        canvas.drawText("Section Breakdown", 36f, y, headerPaint)
        y += 16f
        ledger.sectionSummaries.filter { it.totalSpentPaise > 0L }.forEach { sec ->
            ensureSpace(18f)
            canvas.drawText(
                "${sec.section.name}: ${LedgerCalculator.formatInr(sec.totalSpentPaise)} (${sec.expenseCount} bills)",
                36f,
                y,
                bodyPaint,
            )
            y += 15f
        }

        y += 14f
        ensureSpace(32f)
        canvas.drawText("Expense Ledger (${expenses.size} items)", 36f, y, headerPaint)
        y += 16f
        expenses.sortedByDescending { it.expenseDateMillis }.forEach { exp ->
            ensureSpace(28f)
            val payer = memberMap[exp.paidByMemberId]?.name ?: "Member"
            val tag = if (exp.deleted) " [DELETED]" else ""
            canvas.drawText(
                "${exp.title}$tag — ${LedgerCalculator.formatInr(exp.amountPaise)} (Paid by $payer)",
                36f,
                y,
                bodyPaint,
            )
            y += 13f
            canvas.drawText(
                "${exp.sectionName} • ${dateTimeFormat.format(Date(exp.expenseDateMillis))} • ${exp.splitModeEnum.label}",
                44f,
                y,
                mutedPaint,
            )
            y += 15f
        }

        if (payments.isNotEmpty()) {
            y += 12f
            ensureSpace(32f)
            canvas.drawText("Payments & Settlements", 36f, y, headerPaint)
            y += 16f
            payments.forEach { pay ->
                ensureSpace(18f)
                val from = memberMap[pay.fromMemberId]?.name ?: "Member"
                val to = memberMap[pay.toMemberId]?.name ?: "Member"
                canvas.drawText(
                    "$from → $to: ${LedgerCalculator.formatInr(pay.amountPaise)} (${pay.statusEnum.label})",
                    36f,
                    y,
                    bodyPaint,
                )
                y += 15f
            }
        }

        doc.finishPage(page)
        doc.writeTo(outputStream)
        doc.close()
    }

    fun shareExportFile(
        context: Context,
        fileName: String,
        mimeType: String,
        writer: (OutputStream) -> Unit,
    ) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)
        file.outputStream().use(writer)
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share FlatSplit Report"))
    }

    private fun csvEscape(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
