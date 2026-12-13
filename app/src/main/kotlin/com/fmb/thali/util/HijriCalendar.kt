package com.fmb.thali.util

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class HijriDate(
  val year: Int,
  val month: Int,
  val day: Int,
) {
  val monthKey: String
    get() = String.format(Locale.US, "%04d-%02d", year, month)

  val dateKey: String
    get() = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

  val monthName: String
    get() = DawoodiBohraHijriCalendar.monthName(month)

  val shortMonthName: String
    get() = DawoodiBohraHijriCalendar.shortMonthName(month)

  val arabicMonthName: String
    get() = DawoodiBohraHijriCalendar.arabicMonthName(month)

  fun formattedShort(): String = "$day $shortMonthName $year H"

  fun formattedFull(): String = "$day $monthName $year H"

  fun formattedMonthYear(): String = "$monthName $year H"
}

data class HijriMonthYear(
  val year: Int,
  val month: Int,
) {
  val monthKey: String
    get() = String.format(Locale.US, "%04d-%02d", year, month)

  val monthName: String
    get() = DawoodiBohraHijriCalendar.monthName(month)

  val arabicMonthName: String
    get() = DawoodiBohraHijriCalendar.arabicMonthName(month)

  fun formattedTitle(): String = "$monthName $year H"

  fun shifted(deltaMonths: Int): HijriMonthYear {
    val zeroBased = (year - 1) * 12 + (month - 1) + deltaMonths
    val clamped = zeroBased.coerceAtLeast(0)
    return HijriMonthYear(
      year = clamped / 12 + 1,
      month = clamped % 12 + 1,
    )
  }

  companion object {
    fun parseMonthKey(monthKey: String): HijriMonthYear? {
      val parts = monthKey.split('-')
      if (parts.size != 2) return null
      val year = parts[0].toIntOrNull() ?: return null
      val month = parts[1].toIntOrNull() ?: return null
      if (year < 1 || month !in 1..12) return null
      return HijriMonthYear(year, month)
    }
  }
}

/**
 * Arithmetic Dawoodi Bohra (Fatemi / Misri) Hijri calendar.
 *
 * Uses the 30-year cycle with Kabisa leap years at remainders
 * {2, 5, 8, 10, 13, 16, 19, 21, 24, 27, 29}, anchored so that
 * 1 Moharram al-Haram 1448 AH = Monday, 15 June 2026 CE.
 */
object DawoodiBohraHijriCalendar {

  private val KABISA_REMAINDERS = intArrayOf(2, 5, 8, 10, 13, 16, 19, 21, 24, 27, 29)
  private const val DAYS_IN_30_YEAR_CYCLE = 10631L

  private val MONTH_NAMES = arrayOf(
    "Moharram al-Haram",
    "Safar al-Muzaffar",
    "Rabi al-Awwal",
    "Rabi al-Akhar",
    "Jumada al-Ula",
    "Jumada al-Ukhra",
    "Rajab al-Asab",
    "Sha'ban al-Karim",
    "Ramadan al-Moazzam",
    "Shawwal al-Mukarram",
    "Zilqadah al-Haram",
    "Zilhajjat al-Haram",
  )

  private val SHORT_MONTH_NAMES = arrayOf(
    "Moharram",
    "Safar",
    "Rabi I",
    "Rabi II",
    "Jumada I",
    "Jumada II",
    "Rajab",
    "Sha'ban",
    "Ramadan",
    "Shawwal",
    "Zilqadah",
    "Zilhaj",
  )

  private val ARABIC_MONTH_NAMES = arrayOf(
    "محرم الحرام",
    "صفر المظفر",
    "ربيع الاول",
    "ربيع الاخر",
    "جمادى الاولى",
    "جمادى الاخرى",
    "رجب الاصب",
    "شعبان الكريم",
    "شهر رمضان المعظم",
    "شوال المكرم",
    "ذي القعدة الحرام",
    "ذي الحجة الحرام",
  )

  // Verified anchor from 1448 AH screenshots: 1 Moharram 1448 H = 15 June 2026
  private val EPOCH_JDN: Long =
    gregorianToJdn(2026, 6, 15) - daysSinceHijriEpoch(1448, 1, 1)

  fun monthName(month: Int): String = MONTH_NAMES[(month - 1).coerceIn(0, 11)]

  fun shortMonthName(month: Int): String = SHORT_MONTH_NAMES[(month - 1).coerceIn(0, 11)]

  fun arabicMonthName(month: Int): String = ARABIC_MONTH_NAMES[(month - 1).coerceIn(0, 11)]

  fun isKabisaYear(hijriYear: Int): Boolean {
    val rem = ((hijriYear % 30) + 30) % 30
    return KABISA_REMAINDERS.contains(rem)
  }

  fun yearLength(hijriYear: Int): Int = if (isKabisaYear(hijriYear)) 355 else 354

  fun monthLength(hijriYear: Int, hijriMonth: Int): Int {
    return when {
      hijriMonth % 2 == 1 -> 30
      hijriMonth == 12 && isKabisaYear(hijriYear) -> 30
      else -> 29
    }
  }

  fun fromMillis(
    localMillis: Long,
    timeZone: TimeZone = TimeZone.getDefault(),
  ): HijriDate {
    val cal = Calendar.getInstance(timeZone).apply { timeInMillis = localMillis }
    return fromGregorian(
      year = cal.get(Calendar.YEAR),
      month = cal.get(Calendar.MONTH) + 1,
      day = cal.get(Calendar.DAY_OF_MONTH),
    )
  }

  fun fromDateKey(dateKey: String): HijriDate {
    val parts = dateKey.split('-')
    if (parts.size != 3) return fromMillis(System.currentTimeMillis())
    val y = parts[0].toIntOrNull() ?: return fromMillis(System.currentTimeMillis())
    val m = parts[1].toIntOrNull() ?: return fromMillis(System.currentTimeMillis())
    val d = parts[2].toIntOrNull() ?: return fromMillis(System.currentTimeMillis())
    return fromGregorian(y, m, d)
  }

  fun fromGregorian(year: Int, month: Int, day: Int): HijriDate =
    jdnToHijri(gregorianToJdn(year, month, day))

  fun toGregorian(hijriDate: HijriDate): Triple<Int, Int, Int> =
    jdnToGregorian(hijriToJdn(hijriDate.year, hijriDate.month, hijriDate.day))

  fun toGregorianDateKey(hijriDate: HijriDate): String {
    val (y, m, d) = toGregorian(hijriDate)
    return String.format(Locale.US, "%04d-%02d-%02d", y, m, d)
  }

  /** Returns Sunday = 0 .. Saturday = 6 for the 1st of the given Hijri month. */
  fun firstDayOfWeekInMonth(hijriYear: Int, hijriMonth: Int): Int {
    val jdn = hijriToJdn(hijriYear, hijriMonth, 1)
    // JDN 0 is Monday; (jdn + 1) % 7 yields Sunday=0, Monday=1, ..., Saturday=6.
    return (((jdn + 1L) % 7L + 7L) % 7L).toInt()
  }

  fun gregorianRangeLabelForHijriMonth(hijriYear: Int, hijriMonth: Int): String {
    val start = toGregorian(HijriDate(hijriYear, hijriMonth, 1))
    val end = toGregorian(HijriDate(hijriYear, hijriMonth, monthLength(hijriYear, hijriMonth)))
    val calStart = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
      clear()
      set(start.first, start.second - 1, start.third)
    }
    val calEnd = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
      clear()
      set(end.first, end.second - 1, end.third)
    }
    val monthFmt = java.text.SimpleDateFormat("MMMM", Locale.ENGLISH).apply {
      timeZone = TimeZone.getTimeZone("UTC")
    }
    val startMonth = monthFmt.format(calStart.time)
    val endMonth = monthFmt.format(calEnd.time)
    return when {
      start.first == end.first && start.second == end.second -> "$startMonth ${start.first}"
      start.first == end.first -> "$startMonth – $endMonth ${start.first}"
      else -> "$startMonth ${start.first} – $endMonth ${end.first}"
    }
  }

  fun hijriToJdn(hijriYear: Int, hijriMonth: Int, hijriDay: Int): Long =
    EPOCH_JDN + daysSinceHijriEpoch(hijriYear, hijriMonth, hijriDay)

  fun jdnToHijri(jdn: Long): HijriDate {
    var remDays = jdn - EPOCH_JDN
    if (remDays < 0L) {
      // Handle dates prior to 1 Moharram 1 H cleanly
      val cyclesBack = (-remDays + DAYS_IN_30_YEAR_CYCLE - 1L) / DAYS_IN_30_YEAR_CYCLE
      remDays += cyclesBack * DAYS_IN_30_YEAR_CYCLE
      val shifted = jdnToHijriFromOffset(remDays)
      return shifted.copy(year = shifted.year - (cyclesBack * 30L).toInt())
    }
    return jdnToHijriFromOffset(remDays)
  }

  private fun jdnToHijriFromOffset(offsetDays: Long): HijriDate {
    val cycles = offsetDays / DAYS_IN_30_YEAR_CYCLE
    var rem = offsetDays % DAYS_IN_30_YEAR_CYCLE
    var year = (cycles * 30L + 1L).toInt()
    while (true) {
      val len = yearLength(year).toLong()
      if (rem < len) break
      rem -= len
      year++
    }
    var month = 1
    while (month <= 12) {
      val mLen = monthLength(year, month).toLong()
      if (rem < mLen) break
      rem -= mLen
      month++
    }
    val day = (rem + 1L).toInt()
    return HijriDate(year = year, month = month, day = day)
  }

  private fun daysSinceHijriEpoch(hijriYear: Int, hijriMonth: Int, hijriDay: Int): Long {
    val completedYears = (hijriYear - 1).toLong()
    val cycles = completedYears / 30L
    val remYears = (completedYears % 30L).toInt()
    val kabisaInPartial = KABISA_REMAINDERS.count { it <= remYears }.toLong()
    val daysBeforeYear = completedYears * 354L + cycles * 11L + kabisaInPartial

    var daysBeforeMonth = 0L
    for (m in 1 until hijriMonth) {
      daysBeforeMonth += monthLength(hijriYear, m)
    }
    return daysBeforeYear + daysBeforeMonth + (hijriDay - 1)
  }

  fun gregorianToJdn(year: Int, month: Int, day: Int): Long {
    val a = (14L - month) / 12L
    val y = year + 4800L - a
    val m = month + 12L * a - 3L
    return day + (153L * m + 2L) / 5L + 365L * y + y / 4L - y / 100L + y / 400L - 32045L
  }

  fun jdnToGregorian(jdn: Long): Triple<Int, Int, Int> {
    val a = jdn + 32044L
    val b = (4L * a + 3L) / 146097L
    val c = a - (146097L * b) / 4L
    val d = (4L * c + 3L) / 1461L
    val e = c - (1461L * d) / 4L
    val m = (5L * e + 2L) / 153L
    val day = (e - (153L * m + 2L) / 5L + 1L).toInt()
    val month = (m + 3L - 12L * (m / 10L)).toInt()
    val year = (100L * b + d - 4800L + m / 10L).toInt()
    return Triple(year, month, day)
  }
}
