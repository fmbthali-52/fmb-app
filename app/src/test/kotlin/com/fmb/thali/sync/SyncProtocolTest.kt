package com.fmb.thali.sync

import com.fmb.thali.model.PaymentStatus
import com.fmb.thali.model.TiffinDailyLog
import com.fmb.thali.model.TiffinMember
import com.fmb.thali.model.TiffinMonthlyPayment
import com.fmb.thali.model.TiffinStatus
import com.fmb.thali.ui.main.FakeTiffinRepository
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncProtocolTest {

  @Test
  fun twoWayAllDataSync_overSocketMergesBothPhonesWithoutDuplicates() = runBlocking {
    withTimeout(10_000) {
    val phoneA = FakeTiffinRepository(
      members = listOf(
        TiffinMember(1L, "uid-1", "Hussain Bhai", "104", createdAtMillis = 100L, updatedAtMillis = 100L)
      ),
      logs = listOf(
        TiffinDailyLog(1L, 1L, "2026-12-03", TiffinStatus.SUBMITTED, 1_000L, updatedAtMillis = 1_000L)
      ),
      payments = listOf(
        TiffinMonthlyPayment(1L, 1L, "1448-06", PaymentStatus.RECEIVED, "1500", 1_000L, updatedAtMillis = 1_000L)
      ),
    )

    val phoneB = FakeTiffinRepository(
      members = listOf(
        TiffinMember(1L, "uid-2", "Fatema Ben", "205", createdAtMillis = 200L, updatedAtMillis = 200L)
      ),
      logs = listOf(
        TiffinDailyLog(1L, 1L, "2026-12-03", TiffinStatus.NOT_SUBMITTED, 2_000L, updatedAtMillis = 2_000L)
      ),
    )

    val serverSocket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    try {
      val serverDeferred = async(Dispatchers.IO) {
        serverSocket.accept().use { accepted ->
          SyncProtocol.executeServerExchange(
            input = accepted.getInputStream(),
            output = accepted.getOutputStream(),
            repository = phoneB,
            localDeviceName = "Phone B",
          )
        }
      }

      val clientReport = Socket(InetAddress.getLoopbackAddress(), serverSocket.localPort).use { client ->
        SyncProtocol.executeClientExchange(
          input = client.getInputStream(),
          output = client.getOutputStream(),
          repository = phoneA,
          scope = SyncScope.AllData,
          twoWay = true,
          localDeviceName = "Phone A",
        )
      }

      val serverReport = serverDeferred.await()

      assertEquals("Phone B", clientReport.peerDeviceName)
      assertEquals("Phone A", serverReport.peerDeviceName)

      val snapA = phoneA.snapshot.first()
      val snapB = phoneB.snapshot.first()

      assertEquals(2, snapA.members.size)
      assertEquals(2, snapB.members.size)
      assertEquals(2, snapA.logs.size)
      assertEquals(2, snapB.logs.size)
      assertEquals(1, snapA.payments.size)
      assertEquals(1, snapB.payments.size)
    } finally {
      serverSocket.close()
    }
    }
  }

  @Test
  fun particularDaySync_transfersOnlySelectedDayLogsAndNotOtherDaysOrMonthlyPayments() = runBlocking {
    withTimeout(10_000) {
    val phoneA = FakeTiffinRepository(
      members = listOf(
        TiffinMember(1L, "uid-1", "Hussain Bhai", "104", createdAtMillis = 100L, updatedAtMillis = 100L)
      ),
      logs = listOf(
        TiffinDailyLog(1L, 1L, "2026-12-03", TiffinStatus.SUBMITTED, 1_000L, updatedAtMillis = 1_000L),
        TiffinDailyLog(2L, 1L, "2026-12-02", TiffinStatus.NOT_SUBMITTED, 500L, updatedAtMillis = 500L),
      ),
      payments = listOf(
        TiffinMonthlyPayment(1L, 1L, "1448-06", PaymentStatus.RECEIVED, "1500", 1_000L, updatedAtMillis = 1_000L)
      ),
    )
    val phoneB = FakeTiffinRepository()

    val serverSocket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    try {
      val serverDeferred = async(Dispatchers.IO) {
        serverSocket.accept().use { accepted ->
          SyncProtocol.executeServerExchange(
            input = accepted.getInputStream(),
            output = accepted.getOutputStream(),
            repository = phoneB,
            localDeviceName = "Phone B",
          )
        }
      }

      Socket(InetAddress.getLoopbackAddress(), serverSocket.localPort).use { client ->
        SyncProtocol.executeClientExchange(
          input = client.getInputStream(),
          output = client.getOutputStream(),
          repository = phoneA,
          scope = SyncScope.ParticularDay("2026-12-03"),
          twoWay = false,
          localDeviceName = "Phone A",
        )
      }

      serverDeferred.await()

      val snapB = phoneB.snapshot.first()
      assertEquals(1, snapB.members.size)
      assertEquals(1, snapB.logs.size)
      assertEquals("2026-12-03", snapB.logs.single().dateKey)
      assertTrue(snapB.payments.isEmpty())
    } finally {
      serverSocket.close()
    }
    }
  }

  @Test
  fun twoWayAllDataSync_propagatesMemberDeletionsWithoutResurrection() = runBlocking {
    withTimeout(10_000) {
    val phoneA = FakeTiffinRepository(
      members = listOf(
        TiffinMember(1L, "uid-1", "Hussain Bhai", "104", createdAtMillis = 100L, updatedAtMillis = 100L),
        TiffinMember(2L, "uid-2", "Fatema Ben", "205", createdAtMillis = 200L, updatedAtMillis = 200L),
      ),
    )
    val phoneB = FakeTiffinRepository(
      members = listOf(
        TiffinMember(1L, "uid-1", "Hussain Bhai", "104", createdAtMillis = 100L, updatedAtMillis = 100L),
        TiffinMember(2L, "uid-2", "Fatema Ben", "205", createdAtMillis = 200L, updatedAtMillis = 200L),
      ),
    )

    phoneA.deleteMember(2L)

    val serverSocket = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    try {
      val serverDeferred = async(Dispatchers.IO) {
        serverSocket.accept().use { accepted ->
          SyncProtocol.executeServerExchange(
            input = accepted.getInputStream(),
            output = accepted.getOutputStream(),
            repository = phoneB,
            localDeviceName = "Phone B",
          )
        }
      }

      Socket(InetAddress.getLoopbackAddress(), serverSocket.localPort).use { client ->
        SyncProtocol.executeClientExchange(
          input = client.getInputStream(),
          output = client.getOutputStream(),
          repository = phoneA,
          scope = SyncScope.AllData,
          twoWay = true,
          localDeviceName = "Phone A",
        )
      }

      serverDeferred.await()

      assertEquals(listOf("uid-1"), phoneA.snapshot.first().members.map { it.syncUid })
      assertEquals(listOf("uid-1"), phoneB.snapshot.first().members.map { it.syncUid })
    } finally {
      serverSocket.close()
    }
    }
  }
}
