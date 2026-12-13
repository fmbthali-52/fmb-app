package com.fmb.thali.util

import com.fmb.thali.model.MonthlyPaymentEntry
import com.fmb.thali.model.PaymentStatus
import com.fmb.thali.model.TiffinEntry
import com.fmb.thali.model.TiffinStatus
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportFormatterTest {

  private val utc = TimeZone.getTimeZone("UTC")

  @Test
  fun formatShareSummary_groupsNotSubmittedAndSubmittedWithCounts() {
    val ts = Calendar.getInstance(utc).apply {
      clear()
      set(2026, Calendar.DECEMBER, 3, 13, 15, 0)
    }.timeInMillis

    val entries = listOf(
      TiffinEntry(
        memberId = 1L,
        logId = 10L,
        dateKey = "2026-12-03",
        name = "Hussain Bhai",
        tiffinNumber = "104",
        status = TiffinStatus.SUBMITTED,
        dateTimeMillis = ts,
        hijriMonthKey = "1448-06",
        paymentStatus = PaymentStatus.RECEIVED,
        paymentAmount = "1500",
      ),
      TiffinEntry(
        memberId = 2L,
        logId = null,
        dateKey = "2026-12-03",
        name = "Fatema Ben",
        tiffinNumber = "205",
        status = TiffinStatus.NOT_SUBMITTED,
        dateTimeMillis = null,
        note = "Call before pickup",
        hijriMonthKey = "1448-06",
      ),
    )

    val report = ExportFormatter.formatShareSummary(
      entries = entries,
      scopeLabel = "Today",
      timeZone = utc,
      locale = Locale.US,
    )

    assertTrue(report.contains("FMB Thali Report (Today)"))
    assertTrue(report.contains("Total: 2 | Submitted: 1 | Not Submitted: 1"))
    assertTrue(report.contains("Not Submitted (1):"))
    assertTrue(report.contains("#205 - Fatema Ben"))
    assertTrue(report.contains("24 Jumada II 1448 H • Pending"))
    assertTrue(report.contains("Call before pickup"))
    assertTrue(report.contains("Submitted (1):"))
    assertTrue(report.contains("#104 - Hussain Bhai"))
  }

  @Test
  fun formatCsv_andMonthlySummary_includeHijriAndMoneyDetails() {
    val ts = Calendar.getInstance(utc).apply {
      clear()
      set(2026, Calendar.DECEMBER, 3, 9, 5, 0)
    }.timeInMillis

    val entries = listOf(
      TiffinEntry(
        memberId = 7L,
        logId = 1L,
        dateKey = "2026-12-03",
        name = "Ali, Abbas",
        tiffinNumber = "12",
        status = TiffinStatus.NOT_SUBMITTED,
        dateTimeMillis = ts,
        note = "Say \"Hello\"",
        hijriMonthKey = "1448-06",
        paymentStatus = PaymentStatus.RECEIVED,
        paymentAmount = "1500",
      )
    )

    val csv = ExportFormatter.formatCsv(entries, timeZone = utc)
    assertTrue(csv.startsWith("Member ID,Name,Tiffin Number,Tiffin Status"))
    assertTrue(
      csv.contains(
        "7,\"Ali, Abbas\",12,Not Submitted,2026-12-03,09:05,24 Jumada II 1448 H,Received,1500,\"Say \"\"Hello\"\"\""
      )
    )

    val monthlyReport = ExportFormatter.formatMonthlyPaymentSummary(
      entries = listOf(
        MonthlyPaymentEntry(
          memberId = 7L,
          paymentId = 1L,
          hijriMonthKey = "1448-06",
          name = "Ali Abbas",
          tiffinNumber = "12",
          status = PaymentStatus.RECEIVED,
          amount = "1500",
          paidAtMillis = ts,
        ),
        MonthlyPaymentEntry(
          memberId = 8L,
          paymentId = null,
          hijriMonthKey = "1448-06",
          name = "Fatema",
          tiffinNumber = "15",
          status = PaymentStatus.NOT_RECEIVED,
        ),
      ),
      hijriMonthLabel = "Jumada al-Ukhra 1448 H",
      timeZone = utc,
      locale = Locale.US,
    )
    assertTrue(monthlyReport.contains("FMB Thali Monthly Money (Jumada al-Ukhra 1448 H)"))
    assertTrue(monthlyReport.contains("Total: 2 | Received: 1 | Not Received: 1"))
    assertTrue(monthlyReport.contains("#15 - Fatema"))
    assertTrue(monthlyReport.contains("#12 - Ali Abbas • 1500"))
  }
}
