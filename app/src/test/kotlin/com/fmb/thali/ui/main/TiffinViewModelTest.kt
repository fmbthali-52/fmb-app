package com.fmb.thali.ui.main

import com.fmb.thali.data.DeletedMemberBackup
import com.fmb.thali.data.TiffinRepository
import com.fmb.thali.data.TiffinStoreSnapshot
import com.fmb.thali.model.AppSection
import com.fmb.thali.model.DateFilterMode
import com.fmb.thali.model.PaymentFilter
import com.fmb.thali.model.PaymentStatus
import com.fmb.thali.model.SortOption
import com.fmb.thali.model.StatusFilter
import com.fmb.thali.model.TiffinDailyLog
import com.fmb.thali.model.TiffinMember
import com.fmb.thali.model.TiffinMonthlyPayment
import com.fmb.thali.model.TiffinStatus
import com.fmb.thali.sync.SyncDailyLogDto
import com.fmb.thali.sync.SyncMemberDeletionDto
import com.fmb.thali.sync.SyncMemberDto
import com.fmb.thali.sync.SyncMergeResult
import com.fmb.thali.sync.SyncMonthlyPaymentDto
import com.fmb.thali.sync.SyncPayload
import com.fmb.thali.sync.SyncScope
import com.fmb.thali.sync.SyncScopeType
import com.fmb.thali.util.HijriMonthYear
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
  val testDispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {
  override fun starting(description: Description) {
    Dispatchers.setMain(testDispatcher)
  }

  override fun finished(description: Description) {
    Dispatchers.resetMain()
  }
}

@OptIn(ExperimentalCoroutinesApi::class)
class TiffinViewModelTest {

  @get:Rule
  val mainDispatcherRule = MainDispatcherRule()

  private val utc = TimeZone.getTimeZone("UTC")

  // 3 Dec 2026 == 24 Jumada al-Ukhra 1448 H ("1448-06")
  private var currentNowMillis: Long = Calendar.getInstance(utc).apply {
    clear()
    set(2026, Calendar.DECEMBER, 3, 14, 30, 0)
  }.timeInMillis

  // 9 Dec 2026 == 1 Rajab al-Asab 1448 H ("1448-07")
  private val nextHijriMonthMillis: Long = Calendar.getInstance(utc).apply {
    clear()
    set(2026, Calendar.DECEMBER, 9, 10, 0, 0)
  }.timeInMillis

  @Test
  fun memberPersistsAcrossDays_startingNotSubmittedEachNewDay() = runTest {
    val repo = FakeTiffinRepository()
    val vm = TiffinViewModel(
      repository = repo,
      nowProvider = { currentNowMillis },
      timeZoneProvider = { utc },
    )
    val collectJob = backgroundScope.launch { vm.uiState.collect {} }

    vm.saveEntry(
      editingEntry = null,
      name = "  Hussain Bhai  ",
      tiffinNumber = " 104 ",
      status = TiffinStatus.SUBMITTED,
      dateTimeMillis = currentNowMillis,
      note = "Lunch",
    )

    val day1State = vm.uiState.first { !it.isLoading }
    assertEquals("2026-12-03", day1State.activeDateKey)
    assertEquals("1448-06", day1State.activeHijriMonthKey)
    assertEquals(1, day1State.summary.total)
    assertEquals(1, day1State.summary.submitted)

    // Move to next day: member persists automatically as Not Submitted
    vm.onShiftDate(1)
    val day2State = vm.uiState.value
    assertEquals("2026-12-04", day2State.activeDateKey)
    assertEquals(1, day2State.entries.size)
    assertEquals(TiffinStatus.NOT_SUBMITTED, day2State.entries.single().status)
    assertNull(day2State.entries.single().dateTimeMillis)
    assertFalse(day2State.entries.single().isLoggedForDate)

    // Back to Dec 3: original record intact
    vm.onShiftDate(-1)
    assertEquals(TiffinStatus.SUBMITTED, vm.uiState.value.entries.single().status)

    collectJob.cancel()
  }

  @Test
  fun monthlyPayment_tracksByHijriMonthAndResetsToNotReceivedInNewHijriMonth() = runTest {
    val repo = FakeTiffinRepository(
      members = listOf(
        TiffinMember(id = 1L, syncUid = "u1", name = "Farazdaq", tiffinNumber = "C-14"),
        TiffinMember(id = 2L, syncUid = "u2", name = "Fatema", tiffinNumber = "205"),
      )
    )
    val vm = TiffinViewModel(
      repository = repo,
      nowProvider = { currentNowMillis },
      timeZoneProvider = { utc },
    )
    val collectJob = backgroundScope.launch { vm.uiState.collect {} }

    val initial = vm.uiState.first { !it.isLoading }
    assertEquals(HijriMonthYear(1448, 6), initial.selectedHijriMonth)
    assertEquals(0, initial.paymentSummary.received)
    assertEquals(2, initial.paymentSummary.notReceived)

    // Mark Farazdaq Received 1500 in Jumada II 1448 H
    vm.onSectionChange(AppSection.MONTHLY_PAYMENT)
    vm.saveMonthlyPaymentDetails(
      memberId = 1L,
      memberName = "Farazdaq",
      tiffinNumber = "C-14",
      hijriMonthKey = "1448-06",
      status = PaymentStatus.RECEIVED,
      amount = "1500",
      paidAtMillis = currentNowMillis,
      note = "UPI",
    )

    val afterPay = vm.uiState.value
    assertEquals(1, afterPay.paymentSummary.received)
    assertEquals(1, afterPay.paymentSummary.notReceived)
    assertEquals(1500.0, afterPay.paymentSummary.collectedTotal, 0.01)

    // Switch to next Hijri month (Rajab 1448 H): resets automatically to Not Received!
    vm.onShiftHijriMonth(1)
    val nextMonthState = vm.uiState.value
    assertEquals(HijriMonthYear(1448, 7), nextMonthState.selectedHijriMonth)
    assertEquals(0, nextMonthState.paymentSummary.received)
    assertEquals(2, nextMonthState.paymentSummary.notReceived)
    assertTrue(nextMonthState.paymentEntries.all { it.status == PaymentStatus.NOT_RECEIVED })

    // Verify new ViewModel initialized on 9 Dec 2026 (1 Rajab 1448 H) defaults to Rajab Not Received!
    val vmOnRajab = TiffinViewModel(
      repository = repo,
      nowProvider = { nextHijriMonthMillis },
      timeZoneProvider = { utc },
    )
    val rajabJob = backgroundScope.launch { vmOnRajab.uiState.collect {} }
    val rajabInitial = vmOnRajab.uiState.first { !it.isLoading }
    assertEquals(HijriMonthYear(1448, 7), rajabInitial.selectedHijriMonth)
    assertEquals(0, rajabInitial.paymentSummary.received)
    assertEquals(2, rajabInitial.paymentSummary.notReceived)

    // Previous month (1448-06) still preserved!
    vmOnRajab.onShiftHijriMonth(-1)
    assertEquals(1, vmOnRajab.uiState.value.paymentSummary.received)

    rajabJob.cancel()
    collectJob.cancel()
  }

  @Test
  fun toggleStatusAndPaymentAndUndo_revertCleanly() = runTest {
    val repo = FakeTiffinRepository(
      members = listOf(TiffinMember(id = 1L, syncUid = "u1", name = "Fatema Ben", tiffinNumber = "205")),
    )
    val vm = TiffinViewModel(repo, nowProvider = { currentNowMillis }, timeZoneProvider = { utc })
    val collectJob = backgroundScope.launch { vm.uiState.collect {} }

    val initial = vm.uiState.first { !it.isLoading }.entries.single()
    vm.toggleEntryStatus(initial)
    assertEquals(TiffinStatus.SUBMITTED, vm.uiState.value.entries.single().status)

    vm.undoLastAction()
    assertEquals(TiffinStatus.NOT_SUBMITTED, vm.uiState.value.entries.single().status)

    // Toggle monthly payment + undo
    vm.togglePaymentForMonth(1L, "Fatema Ben", "205", "1448-06", PaymentStatus.NOT_RECEIVED, "1200")
    assertEquals(PaymentStatus.RECEIVED, vm.uiState.value.entries.single().paymentStatus)

    vm.undoLastAction()
    assertEquals(PaymentStatus.NOT_RECEIVED, vm.uiState.value.entries.single().paymentStatus)

    collectJob.cancel()
  }

  @Test
  fun filtersSearchHistoryAndSorting_workTogether() = runTest {
    val repo = FakeTiffinRepository(
      members = listOf(
        TiffinMember(1L, "u1", "Zainab", "104"),
        TiffinMember(2L, "u2", "Ali", "2"),
        TiffinMember(3L, "u3", "Burhan", "10"),
      ),
      logs = listOf(
        TiffinDailyLog(100L, 1L, "2026-12-03", TiffinStatus.SUBMITTED, currentNowMillis),
        TiffinDailyLog(101L, 2L, "2026-12-09", TiffinStatus.SUBMITTED, nextHijriMonthMillis),
      ),
    )
    val vm = TiffinViewModel(repo, nowProvider = { currentNowMillis }, timeZoneProvider = { utc })
    val collectJob = backgroundScope.launch { vm.uiState.collect {} }

    val today = vm.uiState.first { !it.isLoading }
    assertEquals(listOf("2", "10", "104"), today.entries.map { it.tiffinNumber })
    assertEquals(3, today.summary.total)
    assertEquals(1, today.summary.submitted)
    assertEquals(2, today.summary.notSubmitted)

    vm.onStatusFilterChange(StatusFilter.NOT_SUBMITTED)
    assertEquals(listOf("2", "10"), vm.uiState.value.entries.map { it.tiffinNumber })

    vm.onStatusFilterChange(StatusFilter.ALL)
    vm.onSelectHistory()
    vm.onSortOptionChange(SortOption.NEWEST_FIRST)
    assertEquals(DateFilterMode.ALL_HISTORY, vm.uiState.value.dateFilterMode)
    assertEquals(listOf(101L, 100L), vm.uiState.value.entries.map { it.logId })

    vm.onPaymentFilterChange(PaymentFilter.NOT_RECEIVED)
    vm.onSearchQueryChange("104")
    assertEquals(listOf("Zainab"), vm.uiState.value.entries.map { it.name })

    collectJob.cancel()
  }
}

class FakeTiffinRepository(
  members: List<TiffinMember> = emptyList(),
  logs: List<TiffinDailyLog> = emptyList(),
  payments: List<TiffinMonthlyPayment> = emptyList(),
) : TiffinRepository {

  private var nextMemberId = (members.maxOfOrNull { it.id } ?: 0L) + 1L
  private var nextLogId = (logs.maxOfOrNull { it.id } ?: 0L) + 1L
  private var nextPaymentId = (payments.maxOfOrNull { it.id } ?: 0L) + 1L
  private val deletedTombstones = LinkedHashMap<String, Long>()
  private val state = MutableStateFlow(
    TiffinStoreSnapshot(members = members, logs = logs, payments = payments)
  )

  override val snapshot: Flow<TiffinStoreSnapshot> = state.asStateFlow()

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
  ): Pair<TiffinMember, TiffinDailyLog> {
    val member = TiffinMember(
      id = nextMemberId++,
      syncUid = UUID.randomUUID().toString(),
      name = name.trim(),
      tiffinNumber = tiffinNumber.trim(),
      defaultAmount = paymentAmount.trim(),
      createdAtMillis = dateTimeMillis,
      updatedAtMillis = dateTimeMillis,
    )
    val log = TiffinDailyLog(
      id = nextLogId++,
      memberId = member.id,
      dateKey = dateKey,
      status = status,
      dateTimeMillis = dateTimeMillis,
      note = note.trim(),
      updatedAtMillis = dateTimeMillis,
    )
    val updatedPayments =
      if (hijriMonthKey != null &&
        (paymentStatus == PaymentStatus.RECEIVED || paymentAmount.isNotBlank())
      ) {
        state.value.payments + TiffinMonthlyPayment(
          id = nextPaymentId++,
          memberId = member.id,
          hijriMonthKey = hijriMonthKey,
          status = paymentStatus,
          amount = paymentAmount.trim(),
          paidAtMillis = dateTimeMillis,
          updatedAtMillis = dateTimeMillis,
        )
      } else {
        state.value.payments
      }
    state.value = TiffinStoreSnapshot(
      members = state.value.members + member,
      logs = state.value.logs + log,
      payments = updatedPayments,
    )
    return member to log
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
  ): TiffinDailyLog {
    val updatedMembers = state.value.members.map {
      if (it.id == memberId) it.copy(name = name.trim(), tiffinNumber = tiffinNumber.trim()) else it
    }
    var logs = state.value.logs
    if (hadExistingLog && originalDateKey != newDateKey) {
      logs = logs.filterNot { it.memberId == memberId && it.dateKey == originalDateKey }
    }
    val existing = logs.firstOrNull { it.memberId == memberId && it.dateKey == newDateKey }
    val savedLog = if (existing == null) {
      TiffinDailyLog(nextLogId++, memberId, newDateKey, status, dateTimeMillis, note.trim())
    } else {
      existing.copy(status = status, dateTimeMillis = dateTimeMillis, note = note.trim())
    }
    logs = if (existing == null) logs + savedLog else logs.map {
      if (it.id == existing.id) savedLog else it
    }
    state.value = state.value.copy(members = updatedMembers, logs = logs)
    return savedLog
  }

  override suspend fun setStatusForDate(
    memberId: Long,
    dateKey: String,
    status: TiffinStatus,
    dateTimeMillis: Long,
    note: String,
  ): Pair<TiffinDailyLog?, TiffinDailyLog> {
    val existing = state.value.logs.firstOrNull { it.memberId == memberId && it.dateKey == dateKey }
    val saved = if (existing == null) {
      TiffinDailyLog(nextLogId++, memberId, dateKey, status, dateTimeMillis, note.trim())
    } else {
      existing.copy(status = status, dateTimeMillis = dateTimeMillis)
    }
    val updatedLogs = if (existing == null) {
      state.value.logs + saved
    } else {
      state.value.logs.map { if (it.id == existing.id) saved else it }
    }
    state.value = state.value.copy(logs = updatedLogs)
    return existing to saved
  }

  override suspend fun restoreDailyLogState(
    memberId: Long,
    dateKey: String,
    previousLog: TiffinDailyLog?,
  ) {
    val without = state.value.logs.filterNot { it.memberId == memberId && it.dateKey == dateKey }
    state.value = state.value.copy(
      logs = if (previousLog != null) without + previousLog else without
    )
  }

  override suspend fun setPaymentForHijriMonth(
    memberId: Long,
    hijriMonthKey: String,
    status: PaymentStatus,
    amount: String,
    paidAtMillis: Long,
    note: String,
  ): Pair<TiffinMonthlyPayment?, TiffinMonthlyPayment> {
    val existing = state.value.payments.firstOrNull {
      it.memberId == memberId && it.hijriMonthKey == hijriMonthKey
    }
    val saved = if (existing == null) {
      TiffinMonthlyPayment(
        id = nextPaymentId++,
        memberId = memberId,
        hijriMonthKey = hijriMonthKey,
        status = status,
        amount = amount.trim(),
        paidAtMillis = paidAtMillis,
        note = note.trim(),
        updatedAtMillis = paidAtMillis,
      )
    } else {
      existing.copy(
        status = status,
        amount = amount.trim(),
        paidAtMillis = paidAtMillis,
        note = note.trim(),
        updatedAtMillis = paidAtMillis,
      )
    }
    val updated = if (existing == null) {
      state.value.payments + saved
    } else {
      state.value.payments.map { if (it.id == existing.id) saved else it }
    }
    state.value = state.value.copy(payments = updated)
    return existing to saved
  }

  override suspend fun restoreMonthlyPaymentState(
    memberId: Long,
    hijriMonthKey: String,
    previousPayment: TiffinMonthlyPayment?,
  ) {
    val without = state.value.payments.filterNot {
      it.memberId == memberId && it.hijriMonthKey == hijriMonthKey
    }
    state.value = state.value.copy(
      payments = if (previousPayment != null) without + previousPayment else without
    )
  }

  override suspend fun deleteMember(memberId: Long): DeletedMemberBackup? {
    val member = state.value.members.firstOrNull { it.id == memberId } ?: return null
    val logs = state.value.logs.filter { it.memberId == memberId }
    val payments = state.value.payments.filter { it.memberId == memberId }
    deletedTombstones[member.syncUid] = System.currentTimeMillis()
    state.value = TiffinStoreSnapshot(
      members = state.value.members.filterNot { it.id == memberId },
      logs = state.value.logs.filterNot { it.memberId == memberId },
      payments = state.value.payments.filterNot { it.memberId == memberId },
    )
    return DeletedMemberBackup(member, logs, payments)
  }

  override suspend fun restoreMember(backup: DeletedMemberBackup) {
    deletedTombstones.remove(backup.member.syncUid)
    val refreshed = backup.member.copy(
      updatedAtMillis = maxOf(backup.member.updatedAtMillis, System.currentTimeMillis()),
    )
    state.value = TiffinStoreSnapshot(
      members = state.value.members + refreshed,
      logs = state.value.logs + backup.logs,
      payments = state.value.payments + backup.payments,
    )
  }

  override suspend fun resetDateLogs(dateKey: String): List<TiffinDailyLog> {
    val removed = state.value.logs.filter { it.dateKey == dateKey }
    state.value = state.value.copy(logs = state.value.logs.filterNot { it.dateKey == dateKey })
    return removed
  }

  override suspend fun restoreDateLogs(logs: List<TiffinDailyLog>) {
    state.value = state.value.copy(logs = state.value.logs + logs)
  }

  override suspend fun resetMonthPayments(hijriMonthKey: String): List<TiffinMonthlyPayment> {
    val removed = state.value.payments.filter { it.hijriMonthKey == hijriMonthKey }
    state.value = state.value.copy(
      payments = state.value.payments.filterNot { it.hijriMonthKey == hijriMonthKey }
    )
    return removed
  }

  override suspend fun restoreMonthPayments(payments: List<TiffinMonthlyPayment>) {
    state.value = state.value.copy(payments = state.value.payments + payments)
  }

  override suspend fun buildSyncPayload(
    scope: SyncScope,
    deviceName: String,
    twoWay: Boolean,
  ): SyncPayload {
    val cur = state.value
    val byId = cur.members.associateBy { it.id }
    val logs = when (scope) {
      SyncScope.AllData -> cur.logs
      is SyncScope.ParticularDay -> cur.logs.filter { it.dateKey == scope.dateKey }
    }
    val payments = when (scope) {
      SyncScope.AllData -> cur.payments
      is SyncScope.ParticularDay -> emptyList()
    }
    return SyncPayload(
      deviceName = deviceName,
      scopeType = if (scope is SyncScope.AllData) SyncScopeType.ALL_DATA else SyncScopeType.PARTICULAR_DAY,
      dateKey = (scope as? SyncScope.ParticularDay)?.dateKey,
      twoWay = twoWay,
      generatedAtMillis = System.currentTimeMillis(),
      members = cur.members.map {
        SyncMemberDto(
          syncUid = it.syncUid,
          name = it.name,
          tiffinNumber = it.tiffinNumber,
          defaultNote = it.defaultNote,
          defaultAmount = it.defaultAmount,
          createdAtMillis = it.createdAtMillis,
          updatedAtMillis = it.updatedAtMillis,
        )
      },
      dailyLogs = logs.mapNotNull { l ->
        val m = byId[l.memberId] ?: return@mapNotNull null
        SyncDailyLogDto(m.syncUid, l.dateKey, l.status.storageValue, l.dateTimeMillis, l.note, l.updatedAtMillis)
      },
      monthlyPayments = payments.mapNotNull { p ->
        val m = byId[p.memberId] ?: return@mapNotNull null
        SyncMonthlyPaymentDto(m.syncUid, p.hijriMonthKey, p.status.storageValue, p.amount, p.paidAtMillis, p.note, p.updatedAtMillis)
      },
      deletedMembers = when (scope) {
        SyncScope.AllData -> deletedTombstones.entries.map { SyncMemberDeletionDto(it.key, it.value) }
        is SyncScope.ParticularDay -> emptyList()
      },
    )
  }

  override suspend fun mergeSyncPayload(payload: SyncPayload): SyncMergeResult {
    val cur = state.value
    val members = cur.members.toMutableList()
    val logs = cur.logs.toMutableList()
    val payments = cur.payments.toMutableList()
    val resolvedIds = HashMap<String, Long>()

    var mAdd = 0
    var mUpd = 0
    var mDel = 0
    var lAdd = 0
    var lUpd = 0
    var pAdd = 0
    var pUpd = 0

    for (del in payload.deletedMembers) {
      val idx = members.indexOfFirst { it.syncUid == del.syncUid }
      if (idx >= 0 && members[idx].updatedAtMillis > del.deletedAtMillis) continue
      val prev = deletedTombstones[del.syncUid] ?: 0L
      deletedTombstones[del.syncUid] = maxOf(prev, del.deletedAtMillis)
      if (idx >= 0) {
        val removed = members.removeAt(idx)
        logs.removeAll { it.memberId == removed.id }
        payments.removeAll { it.memberId == removed.id }
        mDel++
      }
    }

    for (rm in payload.members) {
      val tombAt = deletedTombstones[rm.syncUid]
      if (tombAt != null) {
        if (rm.updatedAtMillis <= tombAt) continue
        deletedTombstones.remove(rm.syncUid)
      }
      val idx = members.indexOfFirst {
        it.syncUid == rm.syncUid ||
          (it.tiffinNumber.equals(rm.tiffinNumber, true) && it.name.equals(rm.name, true))
      }
      if (idx < 0) {
        val created = TiffinMember(
          id = nextMemberId++,
          syncUid = rm.syncUid,
          name = rm.name,
          tiffinNumber = rm.tiffinNumber,
          defaultNote = rm.defaultNote,
          defaultAmount = rm.defaultAmount,
          createdAtMillis = rm.createdAtMillis,
          updatedAtMillis = rm.updatedAtMillis,
        )
        members.add(created)
        resolvedIds[rm.syncUid] = created.id
        mAdd++
      } else {
        var ex = members[idx]
        if (ex.syncUid != rm.syncUid && members.none { it.syncUid == rm.syncUid }) {
          ex = ex.copy(syncUid = rm.syncUid)
          members[idx] = ex
        }
        resolvedIds[rm.syncUid] = ex.id
        if (rm.updatedAtMillis > ex.updatedAtMillis) {
          members[idx] = ex.copy(
            name = rm.name,
            tiffinNumber = rm.tiffinNumber,
            defaultAmount = rm.defaultAmount,
            updatedAtMillis = rm.updatedAtMillis,
          )
          mUpd++
        }
      }
    }

    for (rl in payload.dailyLogs) {
      val mid = resolvedIds[rl.memberSyncUid] ?: continue
      val idx = logs.indexOfFirst { it.memberId == mid && it.dateKey == rl.dateKey }
      if (idx < 0) {
        logs.add(
          TiffinDailyLog(
            id = nextLogId++,
            memberId = mid,
            dateKey = rl.dateKey,
            status = TiffinStatus.fromStorageValue(rl.status),
            dateTimeMillis = rl.dateTimeMillis,
            note = rl.note,
            updatedAtMillis = rl.updatedAtMillis,
          )
        )
        lAdd++
      } else if (rl.updatedAtMillis > logs[idx].updatedAtMillis) {
        logs[idx] = logs[idx].copy(
          status = TiffinStatus.fromStorageValue(rl.status),
          dateTimeMillis = rl.dateTimeMillis,
          note = rl.note,
          updatedAtMillis = rl.updatedAtMillis,
        )
        lUpd++
      }
    }

    for (rp in payload.monthlyPayments) {
      val mid = resolvedIds[rp.memberSyncUid] ?: continue
      val idx = payments.indexOfFirst { it.memberId == mid && it.hijriMonthKey == rp.hijriMonthKey }
      if (idx < 0) {
        payments.add(
          TiffinMonthlyPayment(
            id = nextPaymentId++,
            memberId = mid,
            hijriMonthKey = rp.hijriMonthKey,
            status = PaymentStatus.fromStorageValue(rp.status),
            amount = rp.amount,
            paidAtMillis = rp.paidAtMillis,
            note = rp.note,
            updatedAtMillis = rp.updatedAtMillis,
          )
        )
        pAdd++
      } else if (rp.updatedAtMillis > payments[idx].updatedAtMillis) {
        payments[idx] = payments[idx].copy(
          status = PaymentStatus.fromStorageValue(rp.status),
          amount = rp.amount,
          paidAtMillis = rp.paidAtMillis,
          note = rp.note,
          updatedAtMillis = rp.updatedAtMillis,
        )
        pUpd++
      }
    }

    state.value = TiffinStoreSnapshot(members, logs, payments)
    return SyncMergeResult(mAdd, mUpd, mDel, lAdd, lUpd, pAdd, pUpd)
  }
}
