package com.fmb.thali.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object DateTimeUtils {

  private val utcTimeZone: TimeZone = TimeZone.getTimeZone("UTC")

  fun toDateKey(
    localMillis: Long,
    timeZone: TimeZone = TimeZone.getDefault(),
  ): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US)
      .apply { this.timeZone = timeZone }
      .format(Date(localMillis))

  fun dateKeyToLocalMiddayMillis(
    dateKey: String,
    timeZone: TimeZone = TimeZone.getDefault(),
  ): Long {
    val parsed = parseDateKey(dateKey) ?: return System.currentTimeMillis()
    return Calendar.getInstance(timeZone).apply {
      clear()
      set(parsed.first, parsed.second, parsed.third, 12, 0, 0)
      set(Calendar.MILLISECOND, 0)
    }.timeInMillis
  }

  fun combineDateKeyAndTime(
    dateKey: String,
    hourOfDay: Int,
    minute: Int,
    timeZone: TimeZone = TimeZone.getDefault(),
  ): Long {
    val parsed = parseDateKey(dateKey) ?: return System.currentTimeMillis()
    return Calendar.getInstance(timeZone).apply {
      clear()
      set(parsed.first, parsed.second, parsed.third, hourOfDay, minute, 0)
      set(Calendar.MILLISECOND, 0)
    }.timeInMillis
  }

  fun shiftDateKey(
    dateKey: String,
    deltaDays: Int,
    timeZone: TimeZone = TimeZone.getDefault(),
  ): String {
    val midday = dateKeyToLocalMiddayMillis(dateKey, timeZone)
    val shifted = Calendar.getInstance(timeZone).apply {
      timeInMillis = midday
      add(Calendar.DAY_OF_MONTH, deltaDays)
    }.timeInMillis
    return toDateKey(shifted, timeZone)
  }

  fun formatDateKey(
    dateKey: String,
    timeZone: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.getDefault(),
  ): String = formatDate(dateKeyToLocalMiddayMillis(dateKey, timeZone), timeZone, locale)

  fun formatDateKeyFriendly(
    dateKey: String,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.getDefault(),
  ): String {
    val midday = dateKeyToLocalMiddayMillis(dateKey, timeZone)
    return formatFriendlyDate(midday, nowMillis, timeZone, locale)
  }

  private fun parseDateKey(dateKey: String): Triple<Int, Int, Int>? {
    val parts = dateKey.split('-')
    if (parts.size != 3) return null
    val year = parts[0].toIntOrNull() ?: return null
    val monthOneBased = parts[1].toIntOrNull() ?: return null
    val day = parts[2].toIntOrNull() ?: return null
    return Triple(year, monthOneBased - 1, day)
  }

  fun formatDate(
    millis: Long,
    timeZone: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.getDefault(),
  ): String =
    SimpleDateFormat("dd MMM yyyy", locale)
      .apply { this.timeZone = timeZone }
      .format(Date(millis))

  fun formatDayNavLabel(
    dateKey: String,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.getDefault(),
  ): String {
    val todayKey = toDateKey(nowMillis, timeZone)
    if (dateKey == todayKey) return "Today"
    val yesterdayKey = shiftDateKey(todayKey, -1, timeZone)
    if (dateKey == yesterdayKey) return "Yesterday"
    val midday = dateKeyToLocalMiddayMillis(dateKey, timeZone)
    return SimpleDateFormat("dd MMM", locale)
      .apply { this.timeZone = timeZone }
      .format(Date(midday))
  }

  fun formatTime(
    millis: Long,
    timeZone: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.getDefault(),
  ): String =
    SimpleDateFormat("hh:mm a", locale)
      .apply { this.timeZone = timeZone }
      .format(Date(millis))

  fun formatDateTime(
    millis: Long,
    timeZone: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.getDefault(),
  ): String = "${formatDate(millis, timeZone, locale)} • ${formatTime(millis, timeZone, locale)}"

  fun formatFriendlyDate(
    millis: Long,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.getDefault(),
  ): String {
    val (todayStart, todayEnd) = dayBoundsMillis(nowMillis, timeZone)
    if (millis in todayStart until todayEnd) {
      return "Today"
    }
    val yesterdayCal = Calendar.getInstance(timeZone).apply {
      timeInMillis = todayStart
      add(Calendar.DAY_OF_MONTH, -1)
    }
    val (yesterdayStart, yesterdayEnd) = dayBoundsMillis(yesterdayCal.timeInMillis, timeZone)
    if (millis in yesterdayStart until yesterdayEnd) {
      return "Yesterday"
    }
    return formatDate(millis, timeZone, locale)
  }

  fun formatFriendlyDateTime(
    millis: Long,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.getDefault(),
  ): String =
    "${formatFriendlyDate(millis, nowMillis, timeZone, locale)} • ${formatTime(millis, timeZone, locale)}"

  fun formatCsvDate(
    millis: Long,
    timeZone: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.US,
  ): String =
    SimpleDateFormat("yyyy-MM-dd", locale)
      .apply { this.timeZone = timeZone }
      .format(Date(millis))

  fun formatCsvTime(
    millis: Long,
    timeZone: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.US,
  ): String =
    SimpleDateFormat("HH:mm", locale)
      .apply { this.timeZone = timeZone }
      .format(Date(millis))

  fun localMillisToUtcDatePickerMillis(
    localMillis: Long,
    localTimeZone: TimeZone = TimeZone.getDefault(),
  ): Long {
    val localCal = Calendar.getInstance(localTimeZone).apply { timeInMillis = localMillis }
    val utcCal = Calendar.getInstance(utcTimeZone).apply {
      clear()
      set(
        localCal.get(Calendar.YEAR),
        localCal.get(Calendar.MONTH),
        localCal.get(Calendar.DAY_OF_MONTH),
        0,
        0,
        0,
      )
      set(Calendar.MILLISECOND, 0)
    }
    return utcCal.timeInMillis
  }

  fun combineUtcDateAndLocalTime(
    utcDateMillis: Long,
    hourOfDay: Int,
    minute: Int,
    localTimeZone: TimeZone = TimeZone.getDefault(),
  ): Long {
    val utcCal = Calendar.getInstance(utcTimeZone).apply { timeInMillis = utcDateMillis }
    val localCal = Calendar.getInstance(localTimeZone).apply {
      clear()
      set(
        utcCal.get(Calendar.YEAR),
        utcCal.get(Calendar.MONTH),
        utcCal.get(Calendar.DAY_OF_MONTH),
        hourOfDay,
        minute,
        0,
      )
      set(Calendar.MILLISECOND, 0)
    }
    return localCal.timeInMillis
  }

  fun extractHourAndMinute(
    localMillis: Long,
    localTimeZone: TimeZone = TimeZone.getDefault(),
  ): Pair<Int, Int> {
    val cal = Calendar.getInstance(localTimeZone).apply { timeInMillis = localMillis }
    return cal.get(Calendar.HOUR_OF_DAY) to cal.get(Calendar.MINUTE)
  }

  fun dayBoundsMillis(
    localDayMillis: Long,
    localTimeZone: TimeZone = TimeZone.getDefault(),
  ): Pair<Long, Long> {
    val startCal = Calendar.getInstance(localTimeZone).apply {
      timeInMillis = localDayMillis
      set(Calendar.HOUR_OF_DAY, 0)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }
    val endCal = (startCal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
    return startCal.timeInMillis to endCal.timeInMillis
  }

  val naturalTiffinNumberComparator: Comparator<String> = Comparator { a, b ->
    compareNatural(a.trim(), b.trim())
  }

  private fun compareNatural(a: String, b: String): Int {
    var ia = 0
    var ib = 0
    while (ia < a.length && ib < b.length) {
      val ca = a[ia]
      val cb = b[ib]
      val isDigitA = ca.isDigit()
      val isDigitB = cb.isDigit()
      if (isDigitA && isDigitB) {
        var endA = ia
        while (endA < a.length && a[endA].isDigit()) endA++
        var endB = ib
        while (endB < b.length && b[endB].isDigit()) endB++
        val numA = a.substring(ia, endA).trimStart('0')
        val numB = b.substring(ib, endB).trimStart('0')
        if (numA.length != numB.length) {
          return numA.length.compareTo(numB.length)
        }
        val cmp = numA.compareTo(numB)
        if (cmp != 0) return cmp
        val lenCmp = (endA - ia).compareTo(endB - ib)
        if (lenCmp != 0) return lenCmp
        ia = endA
        ib = endB
      } else {
        val cmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
        if (cmp != 0) return cmp
        ia++
        ib++
      }
    }
    return (a.length - ia).compareTo(b.length - ib)
  }
}
