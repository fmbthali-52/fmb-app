package com.fmb.thali.util

import com.fmb.thali.model.MonthlyPaymentEntry
import com.fmb.thali.model.PaymentStatus
import com.fmb.thali.model.TiffinEntry
import com.fmb.thali.model.TiffinStatus
import java.util.Locale
import java.util.TimeZone

object ExportFormatter {

  fun formatShareSummary(
    entries: List<TiffinEntry>,
    scopeLabel: String,
    timeZone: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.getDefault(),
  ): String {
    val submitted = entries.filter { it.status == TiffinStatus.SUBMITTED }
    val notSubmitted = entries.filter { it.status == TiffinStatus.NOT_SUBMITTED }

    return buildString {
      appendLine("FMB Thali Report ($scopeLabel)")
      appendLine(
        "Total: ${entries.size} | Submitted: ${submitted.size} | Not Submitted: ${notSubmitted.size}"
      )

      if (notSubmitted.isNotEmpty()) {
        appendLine()
        appendLine("Not Submitted (${notSubmitted.size}):")
        notSubmitted.forEach { entry ->
          val dtText = formatEntryTimeLabel(entry, timeZone, locale)
          val noteSuffix = if (entry.note.isNotBlank()) " — ${entry.note}" else ""
          appendLine("• #${entry.tiffinNumber} - ${entry.name} ($dtText)$noteSuffix")
        }
      }

      if (submitted.isNotEmpty()) {
        appendLine()
        appendLine("Submitted (${submitted.size}):")
        submitted.forEach { entry ->
          val dtText = formatEntryTimeLabel(entry, timeZone, locale)
          val noteSuffix = if (entry.note.isNotBlank()) " — ${entry.note}" else ""
          appendLine("• #${entry.tiffinNumber} - ${entry.name} ($dtText)$noteSuffix")
        }
      }
    }.trimEnd()
  }

  fun formatMonthlyPaymentSummary(
    entries: List<MonthlyPaymentEntry>,
    hijriMonthLabel: String,
    timeZone: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.getDefault(),
  ): String {
    val received = entries.filter { it.status == PaymentStatus.RECEIVED }
    val notReceived = entries.filter { it.status == PaymentStatus.NOT_RECEIVED }

    return buildString {
      appendLine("FMB Thali Monthly Money ($hijriMonthLabel)")
      appendLine(
        "Total: ${entries.size} | Received: ${received.size} | Not Received: ${notReceived.size}"
      )

      if (notReceived.isNotEmpty()) {
        appendLine()
        appendLine("Not Received (${notReceived.size}):")
        notReceived.forEach { entry ->
          val amt = if (entry.amount.isNotBlank()) " [${entry.amount}]" else ""
          appendLine("• #${entry.tiffinNumber} - ${entry.name}$amt")
        }
      }

      if (received.isNotEmpty()) {
        appendLine()
        appendLine("Received (${received.size}):")
        received.forEach { entry ->
          val amt = if (entry.amount.isNotBlank()) " • ${entry.amount}" else ""
          val dt = entry.paidAtMillis?.let {
            val hijri = DawoodiBohraHijriCalendar.fromMillis(it, timeZone)
            " (${hijri.formattedShort()}, ${DateTimeUtils.formatTime(it, timeZone, locale)})"
          } ?: ""
          appendLine("• #${entry.tiffinNumber} - ${entry.name}$amt$dt")
        }
      }
    }.trimEnd()
  }

  fun formatCsv(
    entries: List<TiffinEntry>,
    timeZone: TimeZone = TimeZone.getDefault(),
  ): String {
    return buildString {
      appendLine(
        "Member ID,Name,Tiffin Number,Tiffin Status,Gregorian Date,Time,Hijri Date,Money Status,Amount,Note"
      )
      entries.forEach { entry ->
        val date = entry.dateTimeMillis?.let { DateTimeUtils.formatCsvDate(it, timeZone) } ?: entry.dateKey
        val time = entry.dateTimeMillis?.let { DateTimeUtils.formatCsvTime(it, timeZone) } ?: ""
        val hijri = DawoodiBohraHijriCalendar.fromDateKey(entry.dateKey).formattedShort()
        append(entry.memberId)
        append(',')
        append(escapeCsv(entry.name))
        append(',')
        append(escapeCsv(entry.tiffinNumber))
        append(',')
        append(escapeCsv(entry.status.label))
        append(',')
        append(escapeCsv(date))
        append(',')
        append(escapeCsv(time))
        append(',')
        append(escapeCsv(hijri))
        append(',')
        append(escapeCsv(entry.paymentStatus.label))
        append(',')
        append(escapeCsv(entry.paymentAmount))
        append(',')
        appendLine(escapeCsv(entry.note))
      }
    }
  }

  fun formatMonthlyPaymentCsv(
    entries: List<MonthlyPaymentEntry>,
    timeZone: TimeZone = TimeZone.getDefault(),
  ): String {
    return buildString {
      appendLine("Member ID,Name,Tiffin Number,Hijri Month,Status,Amount,Paid Date,Paid Time,Note")
      entries.forEach { entry ->
        val date = entry.paidAtMillis?.let { DateTimeUtils.formatCsvDate(it, timeZone) } ?: ""
        val time = entry.paidAtMillis?.let { DateTimeUtils.formatCsvTime(it, timeZone) } ?: ""
        append(entry.memberId)
        append(',')
        append(escapeCsv(entry.name))
        append(',')
        append(escapeCsv(entry.tiffinNumber))
        append(',')
        append(escapeCsv(entry.hijriMonthKey))
        append(',')
        append(escapeCsv(entry.status.label))
        append(',')
        append(escapeCsv(entry.amount))
        append(',')
        append(escapeCsv(date))
        append(',')
        append(escapeCsv(time))
        append(',')
        appendLine(escapeCsv(entry.note))
      }
    }
  }

  private fun formatEntryTimeLabel(
    entry: TiffinEntry,
    timeZone: TimeZone,
    locale: Locale,
  ): String {
    val millis = entry.dateTimeMillis
    val hijri = DawoodiBohraHijriCalendar.fromDateKey(entry.dateKey).formattedShort()
    return if (millis != null) {
      "$hijri • ${DateTimeUtils.formatDateTime(millis, timeZone, locale)}"
    } else {
      "$hijri • Pending"
    }
  }

  private fun escapeCsv(value: String): String {
    val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
    if (!needsQuotes) return value
    val escaped = value.replace("\"", "\"\"")
    return "\"$escaped\""
  }
}
