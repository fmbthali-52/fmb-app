package com.fmb.thali.sync

import com.fmb.thali.model.PaymentStatus
import com.fmb.thali.model.TiffinDailyLog
import com.fmb.thali.model.TiffinMember
import com.fmb.thali.model.TiffinMonthlyPayment
import com.fmb.thali.model.TiffinStatus
import com.fmb.thali.ui.main.FakeTiffinRepository
import com.fmb.thali.util.DateTimeUtils
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncFileHelperTest {

  @Test
  fun buildSuggestedFileName_formatsAllDataAndParticularDayWithFmbsyncExtension() {
    val utc = TimeZone.getTimeZone("UTC")
    val sampleMillis = 1796800000000L
    val expectedDate = DateTimeUtils.toDateKey(sampleMillis, utc)

    assertEquals(
      "FMB-Thali-All-$expectedDate.fmbsync",
      SyncFileHelper.buildSuggestedFileName(SyncScope.AllData, sampleMillis, utc),
    )
    assertEquals(
      "FMB-Thali-2026-12-09.fmbsync",
      SyncFileHelper.buildSuggestedFileName(SyncScope.ParticularDay("2026-12-09")),
    )
  }

  @Test
  fun writeAndReadPayload_roundTripsAcrossRepositoriesWithoutDuplicates() = runBlocking {
    val sourceRepo = FakeTiffinRepository(
      members = listOf(
        TiffinMember(1L, "uid-10", "Taher Bhai", "108", createdAtMillis = 100L, updatedAtMillis = 100L),
      ),
      logs = listOf(
        TiffinDailyLog(1L, 1L, "2026-12-09", TiffinStatus.SUBMITTED, 5_000L, updatedAtMillis = 5_000L),
      ),
      payments = listOf(
        TiffinMonthlyPayment(1L, 1L, "1448-06", PaymentStatus.RECEIVED, "1800", 5_000L, updatedAtMillis = 5_000L),
      ),
    )
    val targetRepo = FakeTiffinRepository(
      members = listOf(
        TiffinMember(1L, "uid-10", "Taher Bhai", "108", createdAtMillis = 100L, updatedAtMillis = 100L),
        TiffinMember(2L, "uid-20", "Sakina Ben", "209", createdAtMillis = 200L, updatedAtMillis = 200L),
      ),
    )

    val payload = sourceRepo.buildSyncPayload(
      scope = SyncScope.AllData,
      deviceName = "M2010J19SG",
      twoWay = false,
    )
    val bytesOut = ByteArrayOutputStream()
    SyncFileHelper.writePayload(bytesOut, payload)

    val decoded = SyncFileHelper.readPayload(ByteArrayInputStream(bytesOut.toByteArray())).getOrThrow()
    assertEquals("M2010J19SG", decoded.deviceName)
    assertEquals(SyncScopeType.ALL_DATA, decoded.scopeType)
    assertEquals(1, decoded.members.size)
    assertEquals(1, decoded.dailyLogs.size)
    assertEquals(1, decoded.monthlyPayments.size)

    val mergeResult = targetRepo.mergeSyncPayload(decoded)
    assertEquals(1, mergeResult.dailyLogsAdded)
    assertEquals(1, mergeResult.paymentsAdded)

    val snap = targetRepo.snapshot.first()
    assertEquals(2, snap.members.size)
    assertEquals(1, snap.logs.size)
    assertEquals(1, snap.payments.size)
  }

  @Test
  fun readPayload_rejectsEmptyMalformedUnsupportedAndOversizedInput() {
    assertTrue(SyncFileHelper.readPayload(ByteArrayInputStream(ByteArray(0))).isFailure)
    assertTrue(SyncFileHelper.readPayload(ByteArrayInputStream("not valid json".toByteArray())).isFailure)

    val unsupportedVersion = SyncPayload(
      protocolVersion = 0,
      deviceName = "Old Phone",
      scopeType = SyncScopeType.ALL_DATA,
      generatedAtMillis = 1_000L,
    )
    val encodedUnsupported = SyncCodec.encode(unsupportedVersion).toByteArray()
    assertTrue(SyncFileHelper.readPayload(ByteArrayInputStream(encodedUnsupported)).isFailure)

    val validPayload = SyncPayload(
      protocolVersion = 1,
      deviceName = "Phone A",
      scopeType = SyncScopeType.PARTICULAR_DAY,
      dateKey = "2026-12-09",
      generatedAtMillis = 1_000L,
    )
    val encodedValid = SyncCodec.encode(validPayload).toByteArray()
    assertTrue(SyncFileHelper.readPayload(ByteArrayInputStream(encodedValid), maxBytes = 10).isFailure)
  }

  @Test
  fun describePayload_formatsAllDataAndParticularDaySummaries() {
    val allDataDesc = SyncFileHelper.describePayload(
      SyncPayload(
        deviceName = "Redmi Note",
        scopeType = SyncScopeType.ALL_DATA,
        generatedAtMillis = 1_000L,
      )
    )
    assertTrue(allDataDesc.contains("From Redmi Note"))
    assertTrue(allDataDesc.contains("All Data"))

    val dayDesc = SyncFileHelper.describePayload(
      SyncPayload(
        deviceName = "",
        scopeType = SyncScopeType.PARTICULAR_DAY,
        dateKey = "2026-12-09",
        generatedAtMillis = 1_000L,
      )
    )
    assertTrue(dayDesc.contains("From Another Phone"))
    assertTrue(dayDesc.contains("1448"))
  }
}
