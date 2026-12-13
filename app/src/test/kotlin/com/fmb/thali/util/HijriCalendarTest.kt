package com.fmb.thali.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HijriCalendarTest {

  @Test
  fun year1448_allTwelveMonthsMatchScreenshotsExactly() {
    assertTrue(DawoodiBohraHijriCalendar.isKabisaYear(1448))
    assertEquals(355, DawoodiBohraHijriCalendar.yearLength(1448))

    val expectedStarts = listOf(
      // (Hijri Month, Length, 1st Day Gregorian (Year, Month, Day))
      Triple(1, 30, Triple(2026, 6, 15)),   // Moharram: 15 Jun 2026 - 14 Jul 2026
      Triple(2, 29, Triple(2026, 7, 15)),   // Safar: 15 Jul 2026 - 12 Aug 2026
      Triple(3, 30, Triple(2026, 8, 13)),   // Rabi I: 13 Aug 2026 - 11 Sep 2026
      Triple(4, 29, Triple(2026, 9, 12)),   // Rabi II: 12 Sep 2026 - 10 Oct 2026
      Triple(5, 30, Triple(2026, 10, 11)),  // Jumada I: 11 Oct 2026 - 9 Nov 2026
      Triple(6, 29, Triple(2026, 11, 10)),  // Jumada II: 10 Nov 2026 - 8 Dec 2026
      Triple(7, 30, Triple(2026, 12, 9)),   // Rajab: 9 Dec 2026 - 7 Jan 2027
      Triple(8, 29, Triple(2027, 1, 8)),    // Sha'ban: 8 Jan 2027 - 5 Feb 2027
      Triple(9, 30, Triple(2027, 2, 6)),    // Ramadan: 6 Feb 2027 - 7 Mar 2027
      Triple(10, 29, Triple(2027, 3, 8)),   // Shawwal: 8 Mar 2027 - 5 Apr 2027
      Triple(11, 30, Triple(2027, 4, 6)),   // Zilqadah: 6 Apr 2027 - 5 May 2027
      Triple(12, 30, Triple(2027, 5, 6)),   // Zilhaj (Kabisa): 6 May 2027 - 4 Jun 2027
    )

    for ((month, expectedLen, expectedGregorian) in expectedStarts) {
      assertEquals(expectedLen, DawoodiBohraHijriCalendar.monthLength(1448, month))
      val actualGregorian = DawoodiBohraHijriCalendar.toGregorian(HijriDate(1448, month, 1))
      assertEquals("Mismatch on 1st of month $month", expectedGregorian, actualGregorian)

      val roundTrip = DawoodiBohraHijriCalendar.fromGregorian(
        expectedGregorian.first,
        expectedGregorian.second,
        expectedGregorian.third,
      )
      assertEquals(HijriDate(1448, month, 1), roundTrip)
    }

    // Highlighted today in screenshot 12: 3 Dec 2026 == 24 Jumada al-Ukhra 1448 H
    assertEquals(HijriDate(1448, 6, 24), DawoodiBohraHijriCalendar.fromGregorian(2026, 12, 3))
  }

  @Test
  fun futureYearsAndMonthTransitions_generateAccuratelyForGenerations() {
    // Next year 1449 H starts 5 June 2027 (non-Kabisa)
    assertFalse(DawoodiBohraHijriCalendar.isKabisaYear(1449))
    assertEquals(354, DawoodiBohraHijriCalendar.yearLength(1449))
    assertEquals(Triple(2027, 6, 5), DawoodiBohraHijriCalendar.toGregorian(HijriDate(1449, 1, 1)))
    assertEquals(HijriDate(1449, 1, 1), DawoodiBohraHijriCalendar.fromGregorian(2027, 6, 5))

    // Day before 1 Rajab 1448 H is 29 Jumada al-Ukhra 1448 H (8 Dec 2026 -> 9 Dec 2026)
    assertEquals(HijriDate(1448, 6, 29), DawoodiBohraHijriCalendar.fromGregorian(2026, 12, 8))
    assertEquals(HijriDate(1448, 7, 1), DawoodiBohraHijriCalendar.fromGregorian(2026, 12, 9))

    // 1450 H is Kabisa (1450 % 30 == 10)
    assertTrue(DawoodiBohraHijriCalendar.isKabisaYear(1450))
    assertEquals(30, DawoodiBohraHijriCalendar.monthLength(1450, 12))

    // Round-trip consistency over 100+ years into the future (~1560 H)
    val startJdn = DawoodiBohraHijriCalendar.hijriToJdn(1448, 1, 1)
    for (offset in 0..40_000 step 97) {
      val jdn = startJdn + offset
      val hijri = DawoodiBohraHijriCalendar.jdnToHijri(jdn)
      assertEquals(jdn, DawoodiBohraHijriCalendar.hijriToJdn(hijri.year, hijri.month, hijri.day))
      val greg = DawoodiBohraHijriCalendar.jdnToGregorian(jdn)
      assertEquals(jdn, DawoodiBohraHijriCalendar.gregorianToJdn(greg.first, greg.second, greg.third))
    }
  }
}
