package com.fmb.thali.data

import com.fmb.thali.model.PaymentStatus
import com.fmb.thali.model.TiffinDailyLog
import com.fmb.thali.model.TiffinMember
import com.fmb.thali.model.TiffinMonthlyPayment
import com.fmb.thali.model.TiffinStatus
import com.fmb.thali.sync.SyncDailyLogDto
import com.fmb.thali.sync.SyncMemberDto
import com.fmb.thali.sync.SyncMergeResult
import com.fmb.thali.sync.SyncMonthlyPaymentDto
import com.fmb.thali.sync.SyncPayload
import com.fmb.thali.sync.SyncScope
import com.fmb.thali.sync.SyncScopeType
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class TiffinStoreSnapshot(
  val members: List<TiffinMember> = emptyList(),
  val logs: List<TiffinDailyLog> = emptyList(),
  val payments: List<TiffinMonthlyPayment> = emptyList(),
)

data class DeletedMemberBackup(
  val member: TiffinMember,
  val logs: List<TiffinDailyLog>,
  val payments: List<TiffinMonthlyPayment>,
)

interface TiffinRepository {
  val snapshot: Flow<TiffinStoreSnapshot>

  suspend fun addMemberAndLog(
    name: String,
    tiffinNumber: String,
    status: TiffinStatus,
    dateKey: String,
    dateTimeMillis: Long,
    note: String = "",
    hijriMonthKey: String? = null,
    paymentStatus: PaymentStatus = PaymentStatus.NOT_RECEIVED,
    paymentAmount: String = "",
  ): Pair<TiffinMember, TiffinDailyLog>

  suspend fun updateMemberAndLog(
    memberId: Long,
    name: String,
    tiffinNumber: String,
    originalDateKey: String,
    newDateKey: String,
    hadExistingLog: Boolean,
    status: TiffinStatus,
    dateTimeMillis: Long,
    note: String = "",
  ): TiffinDailyLog

  suspend fun setStatusForDate(
    memberId: Long,
    dateKey: String,
    status: TiffinStatus,
    dateTimeMillis: Long,
    note: String = "",
  ): Pair<TiffinDailyLog?, TiffinDailyLog>

  suspend fun restoreDailyLogState(
    memberId: Long,
    dateKey: String,
    previousLog: TiffinDailyLog?,
  )

  suspend fun setPaymentForHijriMonth(
    memberId: Long,
    hijriMonthKey: String,
    status: PaymentStatus,
    amount: String,
    paidAtMillis: Long,
    note: String = "",
  ): Pair<TiffinMonthlyPayment?, TiffinMonthlyPayment>

  suspend fun restoreMonthlyPaymentState(
    memberId: Long,
    hijriMonthKey: String,
    previousPayment: TiffinMonthlyPayment?,
  )

  suspend fun deleteMember(memberId: Long): DeletedMemberBackup?

  suspend fun restoreMember(backup: DeletedMemberBackup)

  suspend fun resetDateLogs(dateKey: String): List<TiffinDailyLog>

  suspend fun restoreDateLogs(logs: List<TiffinDailyLog>)

  suspend fun resetMonthPayments(hijriMonthKey: String): List<TiffinMonthlyPayment>

  suspend fun restoreMonthPayments(payments: List<TiffinMonthlyPayment>)

  suspend fun buildSyncPayload(
    scope: SyncScope,
    deviceName: String,
    twoWay: Boolean,
  ): SyncPayload

  suspend fun mergeSyncPayload(payload: SyncPayload): SyncMergeResult
}

class SqliteTiffinRepository(
  private val dbHelper: TiffinDatabaseHelper,
  private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : TiffinRepository {

  private val mutex = Mutex()
  private val _snapshot = MutableStateFlow<TiffinStoreSnapshot?>(null)

  override val snapshot: Flow<TiffinStoreSnapshot> = flow {
    ensureLoaded()
    emitAll(_snapshot.filterNotNull())
  }

  private suspend fun ensureLoaded() {
    if (_snapshot.value != null) return
    mutex.withLock {
      if (_snapshot.value == null) {
        _snapshot.value = withContext(ioDispatcher) { readSnapshot() }
      }
    }
  }

  private fun readSnapshot(): TiffinStoreSnapshot =
    TiffinStoreSnapshot(
      members = dbHelper.getAllMembers(),
      logs = dbHelper.getAllDailyLogs(),
      payments = dbHelper.getAllMonthlyPayments(),
    )

  override suspend fun addMemberAndLog(
    name: String,
    tiffinNumber: String,
    status: TiffinStatus,
    dateKey: String,
    dateTimeMillis: Long,
    note: String,
    hijriMonthKey: String?,
    paymentStatus: PaymentStatus,
    paymentAmount: String,
  ): Pair<TiffinMember, TiffinDailyLog> =
    mutex.withLock {
      val now = System.currentTimeMillis()
      val cleanName = name.trim()
      val cleanNumber = tiffinNumber.trim()
      val cleanNote = note.trim()
      val cleanAmount = paymentAmount.trim()

      withContext(ioDispatcher) {
        val memberDraft = TiffinMember(
          syncUid = UUID.randomUUID().toString(),
          name = cleanName,
          tiffinNumber = cleanNumber,
          defaultNote = "",
          defaultAmount = cleanAmount,
          createdAtMillis = now,
          updatedAtMillis = now,
        )
        val memberId = dbHelper.insertMember(memberDraft)
        val savedMember = memberDraft.copy(id = memberId)
        val savedLog = dbHelper.upsertDailyLog(
          TiffinDailyLog(
            memberId = memberId,
            dateKey = dateKey,
            status = status,
            dateTimeMillis = dateTimeMillis,
            note = cleanNote,
            updatedAtMillis = now,
          )
        )
        if (hijriMonthKey != null &&
          (paymentStatus == PaymentStatus.RECEIVED || cleanAmount.isNotEmpty())
        ) {
          dbHelper.upsertMonthlyPayment(
            TiffinMonthlyPayment(
              memberId = memberId,
              hijriMonthKey = hijriMonthKey,
              status = paymentStatus,
              amount = cleanAmount,
              paidAtMillis = dateTimeMillis,
              note = "",
              updatedAtMillis = now,
            )
          )
        }
        _snapshot.value = readSnapshot()
        savedMember to savedLog
      }
    }

  override suspend fun updateMemberAndLog(
    memberId: Long,
    name: String,
    tiffinNumber: String,
    originalDateKey: String,
    newDateKey: String,
    hadExistingLog: Boolean,
    status: TiffinStatus,
    dateTimeMillis: Long,
    note: String,
  ): TiffinDailyLog =
    mutex.withLock {
      val now = System.currentTimeMillis()
      val cleanName = name.trim()
      val cleanNumber = tiffinNumber.trim()
      val cleanNote = note.trim()

      withContext(ioDispatcher) {
        val existingMember = dbHelper.getMemberById(memberId)
        if (existingMember != null) {
          dbHelper.updateMember(
            existingMember.copy(
              name = cleanName,
              tiffinNumber = cleanNumber,
              updatedAtMillis = now,
            )
          )
        }
        if (hadExistingLog && originalDateKey != newDateKey) {
          dbHelper.deleteDailyLog(memberId, originalDateKey)
        }
        val savedLog = dbHelper.upsertDailyLog(
          TiffinDailyLog(
            memberId = memberId,
            dateKey = newDateKey,
            status = status,
            dateTimeMillis = dateTimeMillis,
            note = cleanNote,
            updatedAtMillis = now,
          )
        )
        _snapshot.value = readSnapshot()
        savedLog
      }
    }

  override suspend fun setStatusForDate(
    memberId: Long,
    dateKey: String,
    status: TiffinStatus,
    dateTimeMillis: Long,
    note: String,
  ): Pair<TiffinDailyLog?, TiffinDailyLog> =
    mutex.withLock {
      val now = System.currentTimeMillis()
      withContext(ioDispatcher) {
        val previous = dbHelper.getDailyLog(memberId, dateKey)
        val saved = dbHelper.upsertDailyLog(
          TiffinDailyLog(
            id = previous?.id ?: 0L,
            memberId = memberId,
            dateKey = dateKey,
            status = status,
            dateTimeMillis = dateTimeMillis,
            note = previous?.note ?: note.trim(),
            updatedAtMillis = now,
          )
        )
        _snapshot.value = readSnapshot()
        previous to saved
      }
    }

  override suspend fun restoreDailyLogState(
    memberId: Long,
    dateKey: String,
    previousLog: TiffinDailyLog?,
  ) {
    mutex.withLock {
      withContext(ioDispatcher) {
        if (previousLog == null) {
          dbHelper.deleteDailyLog(memberId, dateKey)
        } else {
          dbHelper.upsertDailyLog(previousLog)
        }
        _snapshot.value = readSnapshot()
      }
    }
  }

  override suspend fun setPaymentForHijriMonth(
    memberId: Long,
    hijriMonthKey: String,
    status: PaymentStatus,
    amount: String,
    paidAtMillis: Long,
    note: String,
  ): Pair<TiffinMonthlyPayment?, TiffinMonthlyPayment> =
    mutex.withLock {
      val now = System.currentTimeMillis()
      val cleanAmount = amount.trim()
      val cleanNote = note.trim()
      withContext(ioDispatcher) {
        val member = dbHelper.getMemberById(memberId)
        if (member != null && cleanAmount.isNotEmpty() && member.defaultAmount != cleanAmount) {
          dbHelper.updateMember(member.copy(defaultAmount = cleanAmount, updatedAtMillis = now))
        }
        val previous = dbHelper.getMonthlyPayment(memberId, hijriMonthKey)
        val resolvedAmount = cleanAmount.ifEmpty { previous?.amount ?: member?.defaultAmount ?: "" }
        val resolvedNote = cleanNote.ifEmpty { previous?.note ?: "" }
        val saved = dbHelper.upsertMonthlyPayment(
          TiffinMonthlyPayment(
            id = previous?.id ?: 0L,
            memberId = memberId,
            hijriMonthKey = hijriMonthKey,
            status = status,
            amount = resolvedAmount,
            paidAtMillis = paidAtMillis,
            note = resolvedNote,
            updatedAtMillis = now,
          )
        )
        _snapshot.value = readSnapshot()
        previous to saved
      }
    }

  override suspend fun restoreMonthlyPaymentState(
    memberId: Long,
    hijriMonthKey: String,
    previousPayment: TiffinMonthlyPayment?,
  ) {
    mutex.withLock {
      withContext(ioDispatcher) {
        if (previousPayment == null) {
          dbHelper.deleteMonthlyPayment(memberId, hijriMonthKey)
        } else {
          dbHelper.upsertMonthlyPayment(previousPayment)
        }
        _snapshot.value = readSnapshot()
      }
    }
  }

  override suspend fun deleteMember(memberId: Long): DeletedMemberBackup? =
    mutex.withLock {
      withContext(ioDispatcher) {
        val member = dbHelper.getMemberById(memberId) ?: return@withContext null
        val logs = dbHelper.getLogsForMember(memberId)
        val payments = dbHelper.getPaymentsForMember(memberId)
        dbHelper.deleteMember(memberId)
        _snapshot.value = readSnapshot()
        DeletedMemberBackup(member, logs, payments)
      }
    }

  override suspend fun restoreMember(backup: DeletedMemberBackup) {
    mutex.withLock {
      withContext(ioDispatcher) {
        val refreshedMember = backup.member.copy(
          updatedAtMillis = maxOf(backup.member.updatedAtMillis, System.currentTimeMillis()),
        )
        dbHelper.restoreMemberWithHistory(refreshedMember, backup.logs, backup.payments)
        _snapshot.value = readSnapshot()
      }
    }
  }

  override suspend fun resetDateLogs(dateKey: String): List<TiffinDailyLog> =
    mutex.withLock {
      withContext(ioDispatcher) {
        val existing = dbHelper.getLogsForDate(dateKey)
        if (existing.isNotEmpty()) {
          dbHelper.deleteLogsForDate(dateKey)
          _snapshot.value = readSnapshot()
        }
        existing
      }
    }

  override suspend fun restoreDateLogs(logs: List<TiffinDailyLog>) {
    if (logs.isEmpty()) return
    mutex.withLock {
      withContext(ioDispatcher) {
        dbHelper.restoreLogs(logs)
        _snapshot.value = readSnapshot()
      }
    }
  }

  override suspend fun resetMonthPayments(hijriMonthKey: String): List<TiffinMonthlyPayment> =
    mutex.withLock {
      withContext(ioDispatcher) {
        val existing = dbHelper.getPaymentsForMonth(hijriMonthKey)
        if (existing.isNotEmpty()) {
          dbHelper.deletePaymentsForMonth(hijriMonthKey)
          _snapshot.value = readSnapshot()
        }
        existing
      }
    }

  override suspend fun restoreMonthPayments(payments: List<TiffinMonthlyPayment>) {
    if (payments.isEmpty()) return
    mutex.withLock {
      withContext(ioDispatcher) {
        dbHelper.restorePayments(payments)
        _snapshot.value = readSnapshot()
      }
    }
  }

  override suspend fun buildSyncPayload(
    scope: SyncScope,
    deviceName: String,
    twoWay: Boolean,
  ): SyncPayload =
    mutex.withLock {
      withContext(ioDispatcher) {
        val members = dbHelper.getAllMembers()
        val membersById = members.associateBy { it.id }

        val memberDtos = members.map { m ->
          SyncMemberDto(
            syncUid = m.syncUid,
            name = m.name,
            tiffinNumber = m.tiffinNumber,
            defaultNote = m.defaultNote,
            defaultAmount = m.defaultAmount,
            createdAtMillis = m.createdAtMillis,
            updatedAtMillis = m.updatedAtMillis,
          )
        }

        val logs =
          when (scope) {
            SyncScope.AllData -> dbHelper.getAllDailyLogs()
            is SyncScope.ParticularDay -> dbHelper.getLogsForDate(scope.dateKey)
          }
        val logDtos = logs.mapNotNull { log ->
          val member = membersById[log.memberId] ?: return@mapNotNull null
          SyncDailyLogDto(
            memberSyncUid = member.syncUid,
            dateKey = log.dateKey,
            status = log.status.storageValue,
            dateTimeMillis = log.dateTimeMillis,
            note = log.note,
            updatedAtMillis = log.updatedAtMillis,
          )
        }

        val paymentDtos =
          when (scope) {
            SyncScope.AllData ->
              dbHelper.getAllMonthlyPayments().mapNotNull { pay ->
                val member = membersById[pay.memberId] ?: return@mapNotNull null
                SyncMonthlyPaymentDto(
                  memberSyncUid = member.syncUid,
                  hijriMonthKey = pay.hijriMonthKey,
                  status = pay.status.storageValue,
                  amount = pay.amount,
                  paidAtMillis = pay.paidAtMillis,
                  note = pay.note,
                  updatedAtMillis = pay.updatedAtMillis,
                )
              }
            is SyncScope.ParticularDay -> emptyList()
          }

        val deletedMembers =
          when (scope) {
            SyncScope.AllData -> dbHelper.getAllMemberTombstones()
            is SyncScope.ParticularDay -> emptyList()
          }

        SyncPayload(
          deviceName = deviceName,
          scopeType = when (scope) {
            SyncScope.AllData -> SyncScopeType.ALL_DATA
            is SyncScope.ParticularDay -> SyncScopeType.PARTICULAR_DAY
          },
          dateKey = (scope as? SyncScope.ParticularDay)?.dateKey,
          twoWay = twoWay,
          generatedAtMillis = System.currentTimeMillis(),
          members = memberDtos,
          dailyLogs = logDtos,
          monthlyPayments = paymentDtos,
          deletedMembers = deletedMembers,
        )
      }
    }

  override suspend fun mergeSyncPayload(payload: SyncPayload): SyncMergeResult =
    mutex.withLock {
      withContext(ioDispatcher) {
        val result = dbHelper.mergeSyncPayload(payload)
        _snapshot.value = readSnapshot()
        result
      }
    }
}
