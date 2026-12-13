package com.fmb.thali.util

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DateTimeUtilsTest {

  @Test
  fun utcRoundTrip_preservesCalendarDayAndTime_inPositiveAndNegativeTimeZones() {
    val timeZones = listOf(
      TimeZone.getTimeZone("Asia/Kolkata"),
      TimeZone.getTimeZone("America/New_York"),
      TimeZone.getTimeZone("UTC"),
    )

    for (tz in timeZones) {
      val localCal = Calendar.getInstance(tz).apply {
        clear()
        set(2026, Calendar.DECEMBER, 2, 18, 45, 0)
        set(Calendar.MILLISECOND, 0)
      }
      val utcDate = DateTimeUtils.localMillisToUtcDatePickerMillis(localCal.timeInMillis, tz)
      val (hour, minute) = DateTimeUtils.extractHourAndMinute(localCal.timeInMillis, tz)
      val reconstructed = DateTimeUtils.combineUtcDateAndLocalTime(utcDate, hour, minute, tz)

      assertEquals("Failed round-trip for ${tz.id}", localCal.timeInMillis, reconstructed)
    }
  }

  @Test
  fun dayBoundsMillis_coversExact24HourCalendarDay() {
    val tz = TimeZone.getTimeZone("Asia/Kolkata")
    val midday = Calendar.getInstance(tz).apply {
      clear()
      set(2026, Calendar.DECEMBER, 2, 14, 30, 0)
      set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    val (start, end) = DateTimeUtils.dayBoundsMillis(midday, tz)
    val startCal = Calendar.getInstance(tz).apply { timeInMillis = start }
    val endCal = Calendar.getInstance(tz).apply { timeInMillis = end }

    assertEquals(2026, startCal.get(Calendar.YEAR))
    assertEquals(Calendar.DECEMBER, startCal.get(Calendar.MONTH))
    assertEquals(2, startCal.get(Calendar.DAY_OF_MONTH))
    assertEquals(0, startCal.get(Calendar.HOUR_OF_DAY))
    assertEquals(0, startCal.get(Calendar.MINUTE))

    assertEquals(3, endCal.get(Calendar.DAY_OF_MONTH))
    assertEquals(0, endCal.get(Calendar.HOUR_OF_DAY))
    assertTrue(midday in start until end)
  }

  @Test
  fun dateKeyHelpers_shiftAndCombineAccurately() {
    val tz = TimeZone.getTimeZone("Asia/Kolkata")
    assertEquals("2026-12-03", DateTimeUtils.shiftDateKey("2026-12-02", 1, tz))
    assertEquals("2026-11-30", DateTimeUtils.shiftDateKey("2026-12-01", -1, tz))

    val stamped = DateTimeUtils.combineDateKeyAndTime("2026-12-02", 15, 25, tz)
    assertEquals("2026-12-02", DateTimeUtils.toDateKey(stamped, tz))
    assertEquals(15 to 25, DateTimeUtils.extractHourAndMinute(stamped, tz))
  }

  @Test
  fun naturalTiffinNumberComparator_ordersNumbersNumerically() {
    val input = listOf("104", "2", "10", "A-10", "A-2", "1")
    val sorted = input.sortedWith(DateTimeUtils.naturalTiffinNumberComparator)
    assertEquals(listOf("1", "2", "10", "104", "A-2", "A-10"), sorted)
  }

  @Test
  fun formatDayNavLabel_switchesTodayYesterdayAndShortDateMonth() {
    val tz = TimeZone.getTimeZone("Asia/Kolkata")
    val now = Calendar.getInstance(tz).apply {
      clear()
      set(2026, Calendar.DECEMBER, 12, 10, 0, 0)
    }.timeInMillis

    assertEquals("Today", DateTimeUtils.formatDayNavLabel("2026-12-12", now, tz, java.util.Locale.US))
    assertEquals("Yesterday", DateTimeUtils.formatDayNavLabel("2026-12-11", now, tz, java.util.Locale.US))
    assertEquals("10 Dec", DateTimeUtils.formatDayNavLabel("2026-12-10", now, tz, java.util.Locale.US))
    assertEquals("30 Nov", DateTimeUtils.formatDayNavLabel("2026-11-30", now, tz, java.util.Locale.US))
  }
}
