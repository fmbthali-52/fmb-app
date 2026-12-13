package com.fmb.thali.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InitialFmbRosterTest {

  @Test
  fun starterRoster_contains34UniqueMembersWithDeterministicIds() {
    assertEquals(34, InitialFmbRoster.items.size)
    assertEquals((1..34).toList(), InitialFmbRoster.items.map { it.serialNo })

    val payload = InitialFmbRoster.buildSeedPayload()
    assertEquals(34, payload.members.size)
    assertTrue(payload.members.all { it.name.isNotBlank() && it.tiffinNumber.isNotBlank() })
    assertTrue(payload.members.all { it.updatedAtMillis == 1L })
    assertTrue(payload.members.all { it.defaultNote.startsWith("Family: ") })

    val uidSet = payload.members.map { it.syncUid }.toSet()
    assertEquals(34, uidSet.size)

    // Same normalized identity yields the exact same deterministic UID
    assertEquals(
      InitialFmbRoster.deterministicSyncUid("D-G09", "Mohammad Bhai Shopurwala"),
      InitialFmbRoster.deterministicSyncUid("d-g09", "  MOHAMMAD BHAI SHOPURWALA "),
    )
  }
}
