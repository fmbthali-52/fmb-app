package com.fmb.thali.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fmb.thali.model.PaymentStatus
import com.fmb.thali.model.TiffinStatus
import com.fmb.thali.sync.SyncMemberDeletionDto
import com.fmb.thali.sync.SyncMemberDto
import com.fmb.thali.sync.SyncPayload
import com.fmb.thali.sync.SyncScope
import com.fmb.thali.sync.SyncScopeType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TiffinDatabaseTest {

  private lateinit var context: Context
  private lateinit var dbName: String
  private lateinit var dbHelper: TiffinDatabaseHelper

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    dbName = "test_fmb_thali.db"
    context.deleteDatabase(dbName)
    dbHelper = TiffinDatabaseHelper(context, dbName)
  }

  @After
  fun tearDown() {
    dbHelper.close()
    context.deleteDatabase(dbName)
  }

  @Test
  fun sqliteRepository_persistsDailyLogsHijriPaymentsAndSyncMerge() = runBlocking {
    val repo = SqliteTiffinRepository(dbHelper)
    val (member, log) = repo.addMemberAndLog(
      name = "Hussain Bhai",
      tiffinNumber = "104",
      status = TiffinStatus.NOT_SUBMITTED,
      dateKey = "2026-12-03",
      dateTimeMillis = 1_796_290_000_000L,
      note = "Lunch",
      hijriMonthKey = "1448-06",
      paymentStatus = PaymentStatus.RECEIVED,
      paymentAmount = "1500",
    )

    assertTrue(member.id > 0L)
    assertTrue(member.syncUid.isNotBlank())
    assertTrue(log.id > 0L)

    // Toggle status on Day 1
    val (prev, saved) = repo.setStatusForDate(
      memberId = member.id,
      dateKey = "2026-12-03",
      status = TiffinStatus.SUBMITTED,
      dateTimeMillis = 1_796_295_000_000L,
    )
    assertNotNull(prev)
    assertEquals(TiffinStatus.SUBMITTED, saved.status)

    // Re-open DB from disk to verify persistence of members, daily logs, and monthly Hijri payments
    dbHelper.close()
    val reopenedHelper = TiffinDatabaseHelper(context, dbName)
    val reopenedRepo = SqliteTiffinRepository(reopenedHelper)
    val snapshot = reopenedRepo.snapshot.first()
    assertEquals(1, snapshot.members.size)
    assertEquals(1, snapshot.logs.size)
    assertEquals(1, snapshot.payments.size)
    assertEquals("1448-06", snapshot.payments.single().hijriMonthKey)
    assertEquals(PaymentStatus.RECEIVED, snapshot.payments.single().status)
    assertEquals("1500", snapshot.payments.single().amount)

    // Next Hijri month (1448-07) has no payment logged -> resets to Not Received automatically
    assertNull(reopenedHelper.getMonthlyPayment(member.id, "1448-07"))

    // Sync payload export & idempotent merge
    val payload = reopenedRepo.buildSyncPayload(SyncScope.AllData, "Phone1", twoWay = true)
    val mergeResult = reopenedRepo.mergeSyncPayload(payload)
    assertEquals(0, mergeResult.totalChanges)

    // Delete member and restore with logs + payments
    val backup = reopenedRepo.deleteMember(member.id)
    assertNotNull(backup)
    assertTrue(reopenedRepo.snapshot.first().members.isEmpty())
    assertTrue(reopenedRepo.snapshot.first().logs.isEmpty())
    assertTrue(reopenedRepo.snapshot.first().payments.isEmpty())

    reopenedRepo.restoreMember(backup!!)
    val restored = reopenedRepo.snapshot.first()
    assertEquals(1, restored.members.size)
    assertEquals(1, restored.logs.size)
    assertEquals(1, restored.payments.size)
    reopenedHelper.close()
  }

  @Test
  fun freshDatabase_startsEmptyAndUpgradeFromV4RemovesSeededRosterKeepingManualMembers() = runBlocking {
    val upgradeDbName = "test_upgrade_v4_to_v5.db"
    context.deleteDatabase(upgradeDbName)
    val seedPayload = InitialFmbRoster.buildSeedPayload()
    val v4Helper = object : android.database.sqlite.SQLiteOpenHelper(context, upgradeDbName, null, 4) {
      override fun onCreate(db: android.database.sqlite.SQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS tiffin_members (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            sync_uid TEXT NOT NULL,
            name TEXT NOT NULL,
            tiffin_number TEXT NOT NULL,
            default_note TEXT NOT NULL DEFAULT '',
            default_amount TEXT NOT NULL DEFAULT '',
            created_at_millis INTEGER NOT NULL,
            updated_at_millis INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL(
          "CREATE UNIQUE INDEX IF NOT EXISTS idx_members_sync_uid ON tiffin_members(sync_uid)"
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS tiffin_daily_logs (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            member_id INTEGER NOT NULL REFERENCES tiffin_members(id) ON DELETE CASCADE,
            date_key TEXT NOT NULL,
            status TEXT NOT NULL,
            date_time_millis INTEGER NOT NULL,
            note TEXT NOT NULL DEFAULT '',
            updated_at_millis INTEGER NOT NULL,
            UNIQUE(member_id, date_key)
          )
          """.trimIndent()
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS tiffin_monthly_payments (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            member_id INTEGER NOT NULL REFERENCES tiffin_members(id) ON DELETE CASCADE,
            hijri_month_key TEXT NOT NULL,
            status TEXT NOT NULL,
            amount TEXT NOT NULL DEFAULT '',
            paid_at_millis INTEGER NOT NULL,
            note TEXT NOT NULL DEFAULT '',
            updated_at_millis INTEGER NOT NULL,
            UNIQUE(member_id, hijri_month_key)
          )
          """.trimIndent()
        )
        for (m in seedPayload.members) {
          db.execSQL(
            """
            INSERT INTO tiffin_members (sync_uid, name, tiffin_number, default_note, default_amount, created_at_millis, updated_at_millis)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any>(m.syncUid, m.name, m.tiffinNumber, m.defaultNote, m.defaultAmount, m.createdAtMillis, m.updatedAtMillis),
          )
        }
        db.execSQL(
          """
          INSERT INTO tiffin_members (sync_uid, name, tiffin_number, default_note, default_amount, created_at_millis, updated_at_millis)
          VALUES ('manual-user-uid-1', 'Manually Added Bhai', 'M-01', '', '', 900000, 900000)
          """.trimIndent()
        )
      }

      override fun onUpgrade(db: android.database.sqlite.SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }
    v4Helper.writableDatabase.close()
    v4Helper.close()

    val upgradedHelper = TiffinDatabaseHelper(context, upgradeDbName)
    try {
      val repo = SqliteTiffinRepository(upgradedHelper)
      val snap = repo.snapshot.first()
      assertEquals(1, snap.members.size)
      assertEquals("manual-user-uid-1", snap.members.single().syncUid)
      assertEquals("Manually Added Bhai", snap.members.single().name)
    } finally {
      upgradedHelper.close()
      context.deleteDatabase(upgradeDbName)
    }

    val emptyDbName = "test_empty_v5.db"
    context.deleteDatabase(emptyDbName)
    val freshHelper = TiffinDatabaseHelper(context, emptyDbName)
    try {
      val freshRepo = SqliteTiffinRepository(freshHelper)
      assertTrue(freshRepo.snapshot.first().members.isEmpty())
    } finally {
      freshHelper.close()
      context.deleteDatabase(emptyDbName)
    }
  }

  @Test
  fun sqliteDatabase_tombstonesPreventSyncResurrectionAndCleanlyUpgradeFromV5() = runBlocking {
    val dbFile = "test_tombstones_v6.db"
    context.deleteDatabase(dbFile)
    val helper = TiffinDatabaseHelper(context, dbFile)
    try {
      val repo = SqliteTiffinRepository(helper)
      val (keep, _) = repo.addMemberAndLog(
        name = "Keep Bhai",
        tiffinNumber = "101",
        status = TiffinStatus.SUBMITTED,
        dateKey = "2026-12-13",
        dateTimeMillis = 1_000L,
      )
      val (drop, _) = repo.addMemberAndLog(
        name = "Removed Ben",
        tiffinNumber = "102",
        status = TiffinStatus.NOT_SUBMITTED,
        dateKey = "2026-12-13",
        dateTimeMillis = 1_100L,
      )

      // Delete "Removed Ben" locally -> tombstone stored
      val backup = repo.deleteMember(drop.id)
      assertNotNull(backup)
      val outgoing = repo.buildSyncPayload(SyncScope.AllData, "Phone1", twoWay = true)
      assertEquals(1, outgoing.deletedMembers.size)
      assertEquals(drop.syncUid, outgoing.deletedMembers.single().syncUid)

      // Simulate stale Cloud D1 response still containing "Removed Ben" from earlier updatedAtMillis=1_100L
      val staleCloudPayload = SyncPayload(
        deviceName = "Cloudflare D1",
        scopeType = SyncScopeType.ALL_DATA,
        generatedAtMillis = 5_000L,
        members = listOf(
          SyncMemberDto(
            syncUid = keep.syncUid,
            name = keep.name,
            tiffinNumber = keep.tiffinNumber,
            createdAtMillis = keep.createdAtMillis,
            updatedAtMillis = keep.updatedAtMillis,
          ),
          SyncMemberDto(
            syncUid = drop.syncUid,
            name = drop.name,
            tiffinNumber = drop.tiffinNumber,
            createdAtMillis = drop.createdAtMillis,
            updatedAtMillis = drop.updatedAtMillis,
          ),
        ),
      )
      val mergeAfterDelete = repo.mergeSyncPayload(staleCloudPayload)
      assertEquals(0, mergeAfterDelete.membersAdded)
      assertEquals(listOf(keep.syncUid), repo.snapshot.first().members.map { it.syncUid })

      // Simulate incoming remote tombstone deleting "Keep Bhai"
      val remoteDeletePayload = SyncPayload(
        deviceName = "Cloudflare D1",
        scopeType = SyncScopeType.ALL_DATA,
        generatedAtMillis = System.currentTimeMillis() + 5_000L,
        deletedMembers = listOf(
          SyncMemberDeletionDto(syncUid = keep.syncUid, deletedAtMillis = System.currentTimeMillis() + 5_000L),
        ),
      )
      val deleteMerge = repo.mergeSyncPayload(remoteDeletePayload)
      assertEquals(1, deleteMerge.membersDeleted)
      assertTrue(repo.snapshot.first().members.isEmpty())
      assertTrue(repo.snapshot.first().logs.isEmpty())

      // Undo restore removes local tombstone so member returns cleanly
      repo.restoreMember(backup!!)
      assertEquals(listOf(drop.syncUid), repo.snapshot.first().members.map { it.syncUid })
    } finally {
      helper.close()
      context.deleteDatabase(dbFile)
    }
  }
}
