package com.fmb.thali.sync

import com.fmb.thali.data.TiffinRepository
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

data class SyncExchangeReport(
  val peerDeviceName: String,
  val scope: SyncScope,
  val twoWay: Boolean,
  val sentMembers: Int,
  val sentDailyLogs: Int,
  val sentMonthlyPayments: Int,
  val receivedMerge: SyncMergeResult,
)

object SyncProtocol {

  private const val MAX_FRAME_BYTES = 16 * 1024 * 1024 // 16 MB safety guard

  fun writeFrame(output: OutputStream, json: String) {
    val bytes = json.toByteArray(Charsets.UTF_8)
    val dos = DataOutputStream(output)
    dos.writeInt(bytes.size)
    dos.write(bytes)
    dos.flush()
  }

  fun readFrame(input: InputStream): String {
    val dis = DataInputStream(input)
    val length = dis.readInt()
    if (length < 0 || length > MAX_FRAME_BYTES) {
      throw IOException("Invalid sync frame size: $length bytes")
    }
    val buffer = ByteArray(length)
    dis.readFully(buffer)
    return String(buffer, Charsets.UTF_8)
  }

  suspend fun executeClientExchange(
    input: InputStream,
    output: OutputStream,
    repository: TiffinRepository,
    scope: SyncScope,
    twoWay: Boolean,
    localDeviceName: String,
  ): SyncExchangeReport {
    val outgoing = repository.buildSyncPayload(
      scope = scope,
      deviceName = localDeviceName,
      twoWay = twoWay,
    )
    writeFrame(output, SyncCodec.encode(outgoing))

    val responseJson = readFrame(input)
    val responsePayload = SyncCodec.decode(responseJson)
    val mergeResult =
      if (twoWay) {
        repository.mergeSyncPayload(responsePayload)
      } else {
        SyncMergeResult()
      }

    return SyncExchangeReport(
      peerDeviceName = responsePayload.deviceName.ifBlank { "Peer device" },
      scope = scope,
      twoWay = twoWay,
      sentMembers = outgoing.members.size,
      sentDailyLogs = outgoing.dailyLogs.size,
      sentMonthlyPayments = outgoing.monthlyPayments.size,
      receivedMerge = mergeResult,
    )
  }

  suspend fun executeServerExchange(
    input: InputStream,
    output: OutputStream,
    repository: TiffinRepository,
    localDeviceName: String,
  ): SyncExchangeReport {
    val incomingJson = readFrame(input)
    val incoming = SyncCodec.decode(incomingJson)
    val incomingScope =
      if (incoming.scopeType == SyncScopeType.PARTICULAR_DAY && !incoming.dateKey.isNullOrBlank()) {
        SyncScope.ParticularDay(incoming.dateKey)
      } else {
        SyncScope.AllData
      }

    val mergeResult = repository.mergeSyncPayload(incoming)

    val replyPayload =
      if (incoming.twoWay) {
        repository.buildSyncPayload(
          scope = incomingScope,
          deviceName = localDeviceName,
          twoWay = true,
        )
      } else {
        SyncPayload(
          deviceName = localDeviceName,
          scopeType = incoming.scopeType,
          dateKey = incoming.dateKey,
          twoWay = false,
          generatedAtMillis = System.currentTimeMillis(),
        )
      }
    writeFrame(output, SyncCodec.encode(replyPayload))

    return SyncExchangeReport(
      peerDeviceName = incoming.deviceName.ifBlank { "Peer device" },
      scope = incomingScope,
      twoWay = incoming.twoWay,
      sentMembers = replyPayload.members.size,
      sentDailyLogs = replyPayload.dailyLogs.size,
      sentMonthlyPayments = replyPayload.monthlyPayments.size,
      receivedMerge = mergeResult,
    )
  }
}
