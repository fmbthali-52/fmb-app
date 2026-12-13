package com.fmb.thali.data

import com.fmb.thali.sync.SyncMemberDto
import com.fmb.thali.sync.SyncPayload
import com.fmb.thali.sync.SyncScopeType
import java.util.UUID

data class SeedRosterItem(
  val serialNo: Int,
  val name: String,
  val thaaliNo: String,
  val familyMembers: Int,
)

/**
 * Default starter roster imported once per database (version 4).
 * Uses deterministic syncUids and timestamp 1L so any existing local edits stay untouched
 * and users can freely add, edit, or delete entries afterward without re-seeding.
 */
object InitialFmbRoster {

  val items: List<SeedRosterItem> = listOf(
    SeedRosterItem(1, "Mohammad Bhai Shopurwala", "D-G09", 5),
    SeedRosterItem(2, "Mohammad Bhai darukhanawala", "D-A08", 2),
    SeedRosterItem(3, "Mustafa Bhai Patanwala", "D-A04", 4),
    SeedRosterItem(4, "Sarifa bai Rangoonwala", "D-E01", 1),
    SeedRosterItem(5, "Juzar Bhai Barodawala", "D-D02", 3),
    SeedRosterItem(6, "Aliasgar Bhai Vana", "D-G01", 5),
    SeedRosterItem(7, "Shabbir bhai Marfatia", "D-G05", 3),
    SeedRosterItem(8, "Akhbar Bhai Raja", "D-D09", 2),
    SeedRosterItem(9, "Zakkiuddin Bhai Mandlaywala", "D-D10", 2),
    SeedRosterItem(10, "Ismail Bhai Bangdiwala", "D-E08", 4),
    SeedRosterItem(11, "Abbas Bhai Mulla", "D-C08", 6),
    SeedRosterItem(12, "Durriaya Bai Dodia", "D-G04", 4),
    SeedRosterItem(13, "Shabbir bhai Dodia", "D-F10", 2),
    SeedRosterItem(14, "Azhar bhai Dholkawala(Gulzar)", "D-B11", 1),
    SeedRosterItem(15, "Abdul Qadir bhai retiwala", "303", 5),
    SeedRosterItem(16, "Saifee Bhai Palitanawala", "D-C02", 4),
    SeedRosterItem(17, "Huzefa Bhai Palitanawala", "D-F01", 4),
    SeedRosterItem(18, "Sakina Ben Bootwala", "D-F12", 4),
    SeedRosterItem(19, "Ilyas Bhai Beawarwala", "D-F03", 3),
    SeedRosterItem(20, "Yusuf Bhai Beawarwala", "D-B02", 4),
    SeedRosterItem(21, "Sadiq Bhai Saeed", "D-E06", 3),
    SeedRosterItem(22, "Rashida Ben Sabuwala", "D-H09", 5),
    SeedRosterItem(23, "Shabbir bhai Jangbarwala", "D-H07", 4),
    SeedRosterItem(24, "Ishaq Bhai Gunderwala", "D-D14", 4),
    SeedRosterItem(25, "Murtaza Bhai Saifee", "D-D15", 3),
    SeedRosterItem(26, "Farazdak Bhai Saifee", "D-C14", 4),
    SeedRosterItem(27, "BATUL KAYAMKHANI", "D-16F", 1),
    SeedRosterItem(28, "Aliasgar Bhai Surmawala", "---", 5),
    SeedRosterItem(29, "Yusuf Bhai Tasira", "D-F09", 2),
    SeedRosterItem(30, "Yusuf Bhai Shakir", "D-B10", 4),
    SeedRosterItem(31, "Sugra bai Jabrot", "T40", 3),
    SeedRosterItem(32, "Murtaza Bhai Vadnagarwala", "D-D07", 4),
    SeedRosterItem(33, "Hatim Bhai Sakaria", "D-B12", 4),
    SeedRosterItem(34, "Mariya Hussain", "---", 7),
  )

  fun deterministicSyncUid(thaaliNo: String, name: String): String {
    val key = "fmb-thali-seed-v1|${thaaliNo.trim().lowercase()}|${name.trim().lowercase()}"
    return UUID.nameUUIDFromBytes(key.toByteArray(Charsets.UTF_8)).toString()
  }

  fun buildSeedPayload(): SyncPayload =
    SyncPayload(
      protocolVersion = 1,
      deviceName = "Starter List",
      scopeType = SyncScopeType.ALL_DATA,
      twoWay = false,
      generatedAtMillis = 1L,
      members = items.map { item ->
        SyncMemberDto(
          syncUid = deterministicSyncUid(item.thaaliNo, item.name),
          name = item.name,
          tiffinNumber = item.thaaliNo,
          defaultNote = "Family: ${item.familyMembers}",
          defaultAmount = "",
          createdAtMillis = 1L + item.serialNo,
          updatedAtMillis = 1L,
        )
      },
    )
}
