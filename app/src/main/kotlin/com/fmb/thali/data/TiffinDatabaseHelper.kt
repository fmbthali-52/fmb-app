package com.fmb.thali.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.fmb.thali.model.PaymentStatus
import com.fmb.thali.model.TiffinDailyLog
import com.fmb.thali.model.TiffinMember
import com.fmb.thali.model.TiffinMonthlyPayment
import com.fmb.thali.model.TiffinStatus
import com.fmb.thali.sync.SyncMemberDeletionDto
import com.fmb.thali.sync.SyncMergeResult
import com.fmb.thali.sync.SyncPayload
import com.fmb.thali.util.DateTimeUtils
import java.util.UUID

class TiffinDatabaseHelper(
  context: Context,
  databaseName: String = DATABASE_NAME,
) : SQLiteOpenHelper(context, databaseName, null, DATABASE_VERSION) {

  override fun onConfigure(db: SQLiteDatabase) {
    super.onConfigure(db)
    db.setForeignKeyConstraintsEnabled(true)
  }

  override fun onCreate(db: SQLiteDatabase) {
    createV3Tables(db)
  }

  override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    db.beginTransaction()
    try {
      if (oldVersion < 2) {
        createV2BaseTables(db)
        migrateV1ToV2(db)
      }
      if (oldVersion < 3) {
        migrateV2ToV3(db)
      }
      if (oldVersion < 5) {
        clearStarterRosterInternal(db)
      }
      if (oldVersion < 6) {
        createMemberTombstonesTable(db)
      }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  private fun clearStarterRosterInternal(db: SQLiteDatabase) {
    val seedUids = InitialFmbRoster.items.map {
      InitialFmbRoster.deterministicSyncUid(it.thaaliNo, it.name)
    }
    if (seedUids.isEmpty()) return
    val placeholders = seedUids.joinToString(",") { "?" }
    db.delete(TABLE_MEMBERS, "$COL_SYNC_UID IN ($placeholders)", seedUids.toTypedArray())
  }

  private fun createV3Tables(db: SQLiteDatabase) {
    db.execSQL(
      """
      CREATE TABLE IF NOT EXISTS $TABLE_MEMBERS (
        $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
        $COL_SYNC_UID TEXT NOT NULL,
        $COL_NAME TEXT NOT NULL,
        $COL_TIFFIN_NUMBER TEXT NOT NULL,
        $COL_DEFAULT_NOTE TEXT NOT NULL DEFAULT '',
        $COL_DEFAULT_AMOUNT TEXT NOT NULL DEFAULT '',
        $COL_CREATED_AT_MILLIS INTEGER NOT NULL,
        $COL_UPDATED_AT_MILLIS INTEGER NOT NULL
      )
      """.trimIndent()
    )
    db.execSQL(
      "CREATE UNIQUE INDEX IF NOT EXISTS idx_members_sync_uid ON $TABLE_MEMBERS($COL_SYNC_UID)"
    )

    createDailyLogsTable(db)
    createMonthlyPaymentsTable(db)
    createMemberTombstonesTable(db)
  }

  private fun createMemberTombstonesTable(db: SQLiteDatabase) {
    db.execSQL(
      """
      CREATE TABLE IF NOT EXISTS $TABLE_MEMBER_TOMBSTONES (
        $COL_SYNC_UID TEXT PRIMARY KEY,
        $COL_DELETED_AT_MILLIS INTEGER NOT NULL
      )
      """.trimIndent()
    )
  }

  private fun createV2BaseTables(db: SQLiteDatabase) {
    db.execSQL(
      """
      CREATE TABLE IF NOT EXISTS $TABLE_MEMBERS (
        $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
        $COL_NAME TEXT NOT NULL,
        $COL_TIFFIN_NUMBER TEXT NOT NULL,
        $COL_DEFAULT_NOTE TEXT NOT NULL DEFAULT '',
        $COL_CREATED_AT_MILLIS INTEGER NOT NULL,
        $COL_UPDATED_AT_MILLIS INTEGER NOT NULL
      )
      """.trimIndent()
    )
    createDailyLogsTable(db)
  }

  private fun createDailyLogsTable(db: SQLiteDatabase) {
    db.execSQL(
      """
      CREATE TABLE IF NOT EXISTS $TABLE_DAILY_LOGS (
        $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
        $COL_MEMBER_ID INTEGER NOT NULL REFERENCES $TABLE_MEMBERS($COL_ID) ON DELETE CASCADE,
        $COL_DATE_KEY TEXT NOT NULL,
        $COL_STATUS TEXT NOT NULL,
        $COL_DATE_TIME_MILLIS INTEGER NOT NULL,
        $COL_NOTE TEXT NOT NULL DEFAULT '',
        $COL_UPDATED_AT_MILLIS INTEGER NOT NULL,
        UNIQUE($COL_MEMBER_ID, $COL_DATE_KEY)
      )
      """.trimIndent()
    )
    db.execSQL(
      "CREATE INDEX IF NOT EXISTS idx_daily_logs_date_key ON $TABLE_DAILY_LOGS($COL_DATE_KEY)"
    )
    db.execSQL(
      "CREATE INDEX IF NOT EXISTS idx_daily_logs_dt ON $TABLE_DAILY_LOGS($COL_DATE_TIME_MILLIS DESC)"
    )
  }

  private fun createMonthlyPaymentsTable(db: SQLiteDatabase) {
    db.execSQL(
      """
      CREATE TABLE IF NOT EXISTS $TABLE_MONTHLY_PAYMENTS (
        $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
        $COL_MEMBER_ID INTEGER NOT NULL REFERENCES $TABLE_MEMBERS($COL_ID) ON DELETE CASCADE,
        $COL_HIJRI_MONTH_KEY TEXT NOT NULL,
        $COL_STATUS TEXT NOT NULL,
        $COL_AMOUNT TEXT NOT NULL DEFAULT '',
        $COL_PAID_AT_MILLIS INTEGER NOT NULL,
        $COL_NOTE TEXT NOT NULL DEFAULT '',
        $COL_UPDATED_AT_MILLIS INTEGER NOT NULL,
        UNIQUE($COL_MEMBER_ID, $COL_HIJRI_MONTH_KEY)
      )
      """.trimIndent()
    )
    db.execSQL(
      "CREATE INDEX IF NOT EXISTS idx_monthly_payments_month ON $TABLE_MONTHLY_PAYMENTS($COL_HIJRI_MONTH_KEY)"
    )
  }

  private fun migrateV1ToV2(db: SQLiteDatabase) {
    val hasLegacyTable =
      db.rawQuery(
        "SELECT name FROM sqlite_master WHERE type='table' AND name=?",
        arrayOf(LEGACY_TABLE_ENTRIES),
      ).use { cursor -> cursor.moveToFirst() }
    if (!hasLegacyTable) return

    val memberIdsByKey = HashMap<String, Long>()
    db.rawQuery(
      """
      SELECT $COL_NAME, $COL_TIFFIN_NUMBER, $COL_STATUS, $COL_DATE_TIME_MILLIS, $COL_NOTE,
             $COL_CREATED_AT_MILLIS, $COL_UPDATED_AT_MILLIS
      FROM $LEGACY_TABLE_ENTRIES
      ORDER BY $COL_DATE_TIME_MILLIS ASC
      """.trimIndent(),
      null,
    ).use { cursor ->
      while (cursor.moveToNext()) {
        val name = cursor.getString(0)
        val tiffinNumber = cursor.getString(1)
        val status = cursor.getString(2)
        val dateTimeMillis = cursor.getLong(3)
        val note = cursor.getString(4)
        val createdAt = cursor.getLong(5)
        val updatedAt = cursor.getLong(6)

        val key = "${tiffinNumber.trim().lowercase()}|${name.trim().lowercase()}"
        val memberId =
          memberIdsByKey[key]
            ?: db.insertOrThrow(
              TABLE_MEMBERS,
              null,
              ContentValues().apply {
                put(COL_NAME, name.trim())
                put(COL_TIFFIN_NUMBER, tiffinNumber.trim())
                put(COL_DEFAULT_NOTE, "")
                put(COL_CREATED_AT_MILLIS, createdAt)
                put(COL_UPDATED_AT_MILLIS, updatedAt)
              },
            ).also { memberIdsByKey[key] = it }

        val dateKey = DateTimeUtils.toDateKey(dateTimeMillis)
        db.insertWithOnConflict(
          TABLE_DAILY_LOGS,
          null,
          ContentValues().apply {
            put(COL_MEMBER_ID, memberId)
            put(COL_DATE_KEY, dateKey)
            put(COL_STATUS, status)
            put(COL_DATE_TIME_MILLIS, dateTimeMillis)
            put(COL_NOTE, note)
            put(COL_UPDATED_AT_MILLIS, updatedAt)
          },
          SQLiteDatabase.CONFLICT_REPLACE,
        )
      }
    }

    db.execSQL("DROP TABLE IF EXISTS $LEGACY_TABLE_ENTRIES")
  }

  private fun migrateV2ToV3(db: SQLiteDatabase) {
    val existingCols = HashSet<String>()
    db.rawQuery("PRAGMA table_info($TABLE_MEMBERS)", null).use { cursor ->
      val nameIdx = cursor.getColumnIndex("name")
      while (cursor.moveToNext()) {
        if (nameIdx >= 0) existingCols.add(cursor.getString(nameIdx))
      }
    }

    if (!existingCols.contains(COL_SYNC_UID)) {
      db.execSQL("ALTER TABLE $TABLE_MEMBERS ADD COLUMN $COL_SYNC_UID TEXT NOT NULL DEFAULT ''")
    }
    if (!existingCols.contains(COL_DEFAULT_AMOUNT)) {
      db.execSQL("ALTER TABLE $TABLE_MEMBERS ADD COLUMN $COL_DEFAULT_AMOUNT TEXT NOT NULL DEFAULT ''")
    }

    // Backfill UUIDs for any v2 members without a syncUid
    val idsToUpdate = mutableListOf<Long>()
    db.rawQuery(
      "SELECT $COL_ID FROM $TABLE_MEMBERS WHERE $COL_SYNC_UID = ''",
      null,
    ).use { cursor ->
      while (cursor.moveToNext()) {
        idsToUpdate.add(cursor.getLong(0))
      }
    }
    for (id in idsToUpdate) {
      db.update(
        TABLE_MEMBERS,
        ContentValues().apply { put(COL_SYNC_UID, UUID.randomUUID().toString()) },
        "$COL_ID = ?",
        arrayOf(id.toString()),
      )
    }

    db.execSQL(
      "CREATE UNIQUE INDEX IF NOT EXISTS idx_members_sync_uid ON $TABLE_MEMBERS($COL_SYNC_UID)"
    )
    createMonthlyPaymentsTable(db)
  }

  fun getAllMembers(): List<TiffinMember> = getAllMembersInternal(readableDatabase)

  private fun getAllMembersInternal(db: SQLiteDatabase): List<TiffinMember> {
    val list = mutableListOf<TiffinMember>()
    db.query(
      TABLE_MEMBERS,
      MEMBER_COLUMNS,
      null,
      null,
      null,
      null,
      "$COL_CREATED_AT_MILLIS ASC, $COL_ID ASC",
    ).use { cursor ->
      while (cursor.moveToNext()) {
        list.add(cursor.toTiffinMember())
      }
    }
    return list
  }

  fun getMemberById(id: Long): TiffinMember? = getMemberByIdInternal(readableDatabase, id)

  private fun getMemberByIdInternal(db: SQLiteDatabase, id: Long): TiffinMember? {
    db.query(
      TABLE_MEMBERS,
      MEMBER_COLUMNS,
      "$COL_ID = ?",
      arrayOf(id.toString()),
      null,
      null,
      null,
    ).use { cursor ->
      return if (cursor.moveToFirst()) cursor.toTiffinMember() else null
    }
  }

  fun getAllDailyLogs(): List<TiffinDailyLog> {
    val db = readableDatabase
    val list = mutableListOf<TiffinDailyLog>()
    db.query(
      TABLE_DAILY_LOGS,
      LOG_COLUMNS,
      null,
      null,
      null,
      null,
      "$COL_DATE_TIME_MILLIS DESC, $COL_ID DESC",
    ).use { cursor ->
      while (cursor.moveToNext()) {
        list.add(cursor.toTiffinDailyLog())
      }
    }
    return list
  }

  fun getDailyLog(memberId: Long, dateKey: String): TiffinDailyLog? {
    val db = readableDatabase
    db.query(
      TABLE_DAILY_LOGS,
      LOG_COLUMNS,
      "$COL_MEMBER_ID = ? AND $COL_DATE_KEY = ?",
      arrayOf(memberId.toString(), dateKey),
      null,
      null,
      null,
    ).use { cursor ->
      return if (cursor.moveToFirst()) cursor.toTiffinDailyLog() else null
    }
  }

  fun getLogsForMember(memberId: Long): List<TiffinDailyLog> {
    val db = readableDatabase
    val list = mutableListOf<TiffinDailyLog>()
    db.query(
      TABLE_DAILY_LOGS,
      LOG_COLUMNS,
      "$COL_MEMBER_ID = ?",
      arrayOf(memberId.toString()),
      null,
      null,
      "$COL_DATE_TIME_MILLIS DESC",
    ).use { cursor ->
      while (cursor.moveToNext()) {
        list.add(cursor.toTiffinDailyLog())
      }
    }
    return list
  }

  fun getLogsForDate(dateKey: String): List<TiffinDailyLog> {
    val db = readableDatabase
    val list = mutableListOf<TiffinDailyLog>()
    db.query(
      TABLE_DAILY_LOGS,
      LOG_COLUMNS,
      "$COL_DATE_KEY = ?",
      arrayOf(dateKey),
      null,
      null,
      null,
    ).use { cursor ->
      while (cursor.moveToNext()) {
        list.add(cursor.toTiffinDailyLog())
      }
    }
    return list
  }

  fun getAllMonthlyPayments(): List<TiffinMonthlyPayment> {
    val db = readableDatabase
    val list = mutableListOf<TiffinMonthlyPayment>()
    db.query(
      TABLE_MONTHLY_PAYMENTS,
      PAYMENT_COLUMNS,
      null,
      null,
      null,
      null,
      "$COL_PAID_AT_MILLIS DESC, $COL_ID DESC",
    ).use { cursor ->
      while (cursor.moveToNext()) {
        list.add(cursor.toTiffinMonthlyPayment())
      }
    }
    return list
  }

  fun getMonthlyPayment(memberId: Long, hijriMonthKey: String): TiffinMonthlyPayment? {
    val db = readableDatabase
    db.query(
      TABLE_MONTHLY_PAYMENTS,
      PAYMENT_COLUMNS,
      "$COL_MEMBER_ID = ? AND $COL_HIJRI_MONTH_KEY = ?",
      arrayOf(memberId.toString(), hijriMonthKey),
      null,
      null,
      null,
    ).use { cursor ->
      return if (cursor.moveToFirst()) cursor.toTiffinMonthlyPayment() else null
    }
  }

  fun getPaymentsForMember(memberId: Long): List<TiffinMonthlyPayment> {
    val db = readableDatabase
    val list = mutableListOf<TiffinMonthlyPayment>()
    db.query(
      TABLE_MONTHLY_PAYMENTS,
      PAYMENT_COLUMNS,
      "$COL_MEMBER_ID = ?",
      arrayOf(memberId.toString()),
      null,
      null,
      "$COL_PAID_AT_MILLIS DESC",
    ).use { cursor ->
      while (cursor.moveToNext()) {
        list.add(cursor.toTiffinMonthlyPayment())
      }
    }
    return list
  }

  fun getPaymentsForMonth(hijriMonthKey: String): List<TiffinMonthlyPayment> {
    val db = readableDatabase
    val list = mutableListOf<TiffinMonthlyPayment>()
    db.query(
      TABLE_MONTHLY_PAYMENTS,
      PAYMENT_COLUMNS,
      "$COL_HIJRI_MONTH_KEY = ?",
      arrayOf(hijriMonthKey),
      null,
      null,
      null,
    ).use { cursor ->
      while (cursor.moveToNext()) {
        list.add(cursor.toTiffinMonthlyPayment())
      }
    }
    return list
  }

  fun insertMember(member: TiffinMember): Long {
    return insertMemberInternal(writableDatabase, member)
  }

  private fun insertMemberInternal(db: SQLiteDatabase, member: TiffinMember): Long {
    val uid = member.syncUid.ifBlank { UUID.randomUUID().toString() }
    db.delete(TABLE_MEMBER_TOMBSTONES, "$COL_SYNC_UID = ?", arrayOf(uid))
    val values = ContentValues().apply {
      if (member.id > 0L) {
        put(COL_ID, member.id)
      }
      put(COL_SYNC_UID, uid)
      put(COL_NAME, member.name)
      put(COL_TIFFIN_NUMBER, member.tiffinNumber)
      put(COL_DEFAULT_NOTE, member.defaultNote)
      put(COL_DEFAULT_AMOUNT, member.defaultAmount)
      put(COL_CREATED_AT_MILLIS, member.createdAtMillis)
      put(COL_UPDATED_AT_MILLIS, member.updatedAtMillis)
    }
    return db.insertOrThrow(TABLE_MEMBERS, null, values)
  }

  fun updateMember(member: TiffinMember): Int {
    val db = writableDatabase
    val values = ContentValues().apply {
      put(COL_NAME, member.name)
      put(COL_TIFFIN_NUMBER, member.tiffinNumber)
      put(COL_DEFAULT_NOTE, member.defaultNote)
      put(COL_DEFAULT_AMOUNT, member.defaultAmount)
      put(COL_UPDATED_AT_MILLIS, member.updatedAtMillis)
    }
    return db.update(TABLE_MEMBERS, values, "$COL_ID = ?", arrayOf(member.id.toString()))
  }

  fun deleteMember(memberId: Long, deletedAtMillis: Long = System.currentTimeMillis()): Int {
    val db = writableDatabase
    db.beginTransaction()
    try {
      val existing = getMemberByIdInternal(db, memberId)
      if (existing != null) {
        upsertTombstoneInternal(db, existing.syncUid, deletedAtMillis)
      }
      val deletedRows = db.delete(TABLE_MEMBERS, "$COL_ID = ?", arrayOf(memberId.toString()))
      db.setTransactionSuccessful()
      return deletedRows
    } finally {
      db.endTransaction()
    }
  }

  fun getAllMemberTombstones(): List<SyncMemberDeletionDto> {
    val db = readableDatabase
    return getAllMemberTombstonesMapInternal(db)
      .entries
      .map { (uid, deletedAt) -> SyncMemberDeletionDto(syncUid = uid, deletedAtMillis = deletedAt) }
  }

  private fun getAllMemberTombstonesMapInternal(db: SQLiteDatabase): MutableMap<String, Long> {
    val map = LinkedHashMap<String, Long>()
    db.query(
      TABLE_MEMBER_TOMBSTONES,
      arrayOf(COL_SYNC_UID, COL_DELETED_AT_MILLIS),
      null,
      null,
      null,
      null,
      "$COL_DELETED_AT_MILLIS DESC",
    ).use { cursor ->
      val uidIdx = cursor.getColumnIndexOrThrow(COL_SYNC_UID)
      val delIdx = cursor.getColumnIndexOrThrow(COL_DELETED_AT_MILLIS)
      while (cursor.moveToNext()) {
        map[cursor.getString(uidIdx)] = cursor.getLong(delIdx)
      }
    }
    return map
  }

  private fun upsertTombstoneInternal(
    db: SQLiteDatabase,
    syncUid: String,
    deletedAtMillis: Long,
  ) {
    if (syncUid.isBlank()) return
    val values = ContentValues().apply {
      put(COL_SYNC_UID, syncUid)
      put(COL_DELETED_AT_MILLIS, deletedAtMillis)
    }
    db.insertWithOnConflict(
      TABLE_MEMBER_TOMBSTONES,
      null,
      values,
      SQLiteDatabase.CONFLICT_REPLACE,
    )
  }

  fun upsertDailyLog(log: TiffinDailyLog): TiffinDailyLog {
    val db = writableDatabase
    return upsertDailyLogInternal(db, log)
  }

  private fun upsertDailyLogInternal(db: SQLiteDatabase, log: TiffinDailyLog): TiffinDailyLog {
    val existing = getDailyLogInternal(db, log.memberId, log.dateKey)
    val values = ContentValues().apply {
      put(COL_MEMBER_ID, log.memberId)
      put(COL_DATE_KEY, log.dateKey)
      put(COL_STATUS, log.status.storageValue)
      put(COL_DATE_TIME_MILLIS, log.dateTimeMillis)
      put(COL_NOTE, log.note)
      put(COL_UPDATED_AT_MILLIS, log.updatedAtMillis)
    }
    return if (existing == null) {
      if (log.id > 0L) {
        values.put(COL_ID, log.id)
      }
      val id = db.insertOrThrow(TABLE_DAILY_LOGS, null, values)
      log.copy(id = id)
    } else {
      db.update(TABLE_DAILY_LOGS, values, "$COL_ID = ?", arrayOf(existing.id.toString()))
      log.copy(id = existing.id)
    }
  }

  private fun getDailyLogInternal(
    db: SQLiteDatabase,
    memberId: Long,
    dateKey: String,
  ): TiffinDailyLog? {
    db.query(
      TABLE_DAILY_LOGS,
      LOG_COLUMNS,
      "$COL_MEMBER_ID = ? AND $COL_DATE_KEY = ?",
      arrayOf(memberId.toString(), dateKey),
      null,
      null,
      null,
    ).use { cursor ->
      return if (cursor.moveToFirst()) cursor.toTiffinDailyLog() else null
    }
  }

  fun upsertMonthlyPayment(payment: TiffinMonthlyPayment): TiffinMonthlyPayment {
    val db = writableDatabase
    return upsertMonthlyPaymentInternal(db, payment)
  }

  private fun upsertMonthlyPaymentInternal(
    db: SQLiteDatabase,
    payment: TiffinMonthlyPayment,
  ): TiffinMonthlyPayment {
    val existing = getMonthlyPaymentInternal(db, payment.memberId, payment.hijriMonthKey)
    val values = ContentValues().apply {
      put(COL_MEMBER_ID, payment.memberId)
      put(COL_HIJRI_MONTH_KEY, payment.hijriMonthKey)
      put(COL_STATUS, payment.status.storageValue)
      put(COL_AMOUNT, payment.amount)
      put(COL_PAID_AT_MILLIS, payment.paidAtMillis)
      put(COL_NOTE, payment.note)
      put(COL_UPDATED_AT_MILLIS, payment.updatedAtMillis)
    }
    return if (existing == null) {
      if (payment.id > 0L) {
        values.put(COL_ID, payment.id)
      }
      val id = db.insertOrThrow(TABLE_MONTHLY_PAYMENTS, null, values)
      payment.copy(id = id)
    } else {
      db.update(TABLE_MONTHLY_PAYMENTS, values, "$COL_ID = ?", arrayOf(existing.id.toString()))
      payment.copy(id = existing.id)
    }
  }

  private fun getMonthlyPaymentInternal(
    db: SQLiteDatabase,
    memberId: Long,
    hijriMonthKey: String,
  ): TiffinMonthlyPayment? {
    db.query(
      TABLE_MONTHLY_PAYMENTS,
      PAYMENT_COLUMNS,
      "$COL_MEMBER_ID = ? AND $COL_HIJRI_MONTH_KEY = ?",
      arrayOf(memberId.toString(), hijriMonthKey),
      null,
      null,
      null,
    ).use { cursor ->
      return if (cursor.moveToFirst()) cursor.toTiffinMonthlyPayment() else null
    }
  }

  fun deleteDailyLog(memberId: Long, dateKey: String): Int {
    val db = writableDatabase
    return db.delete(
      TABLE_DAILY_LOGS,
      "$COL_MEMBER_ID = ? AND $COL_DATE_KEY = ?",
      arrayOf(memberId.toString(), dateKey),
    )
  }

  fun deleteMonthlyPayment(memberId: Long, hijriMonthKey: String): Int {
    val db = writableDatabase
    return db.delete(
      TABLE_MONTHLY_PAYMENTS,
      "$COL_MEMBER_ID = ? AND $COL_HIJRI_MONTH_KEY = ?",
      arrayOf(memberId.toString(), hijriMonthKey),
    )
  }

  fun deleteLogsForDate(dateKey: String): Int {
    val db = writableDatabase
    return db.delete(TABLE_DAILY_LOGS, "$COL_DATE_KEY = ?", arrayOf(dateKey))
  }

  fun deletePaymentsForMonth(hijriMonthKey: String): Int {
    val db = writableDatabase
    return db.delete(TABLE_MONTHLY_PAYMENTS, "$COL_HIJRI_MONTH_KEY = ?", arrayOf(hijriMonthKey))
  }

  fun restoreMemberWithHistory(
    member: TiffinMember,
    logs: List<TiffinDailyLog>,
    payments: List<TiffinMonthlyPayment>,
  ) {
    val db = writableDatabase
    db.beginTransaction()
    try {
      insertMemberInternal(db, member)
      logs.forEach { upsertDailyLogInternal(db, it) }
      payments.forEach { upsertMonthlyPaymentInternal(db, it) }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  fun restoreLogs(logs: List<TiffinDailyLog>) {
    val db = writableDatabase
    db.beginTransaction()
    try {
      logs.forEach { upsertDailyLogInternal(db, it) }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  fun restorePayments(payments: List<TiffinMonthlyPayment>) {
    val db = writableDatabase
    db.beginTransaction()
    try {
      payments.forEach { upsertMonthlyPaymentInternal(db, it) }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  fun mergeSyncPayload(payload: SyncPayload): SyncMergeResult {
    val db = writableDatabase
    db.beginTransaction()
    try {
      val result = mergeSyncPayloadInternal(db, payload)
      db.setTransactionSuccessful()
      return result
    } finally {
      db.endTransaction()
    }
  }

  private fun mergeSyncPayloadInternal(
    db: SQLiteDatabase,
    payload: SyncPayload,
  ): SyncMergeResult {
    val localMembers = getAllMembersInternal(db)
    val byUid = localMembers.associateBy { it.syncUid }.toMutableMap()
    val byIdentity = localMembers.associateBy {
      normalizedIdentity(it.tiffinNumber, it.name)
    }.toMutableMap()
    val tombstonesByUid = getAllMemberTombstonesMapInternal(db)

    val resolvedMemberIds = HashMap<String, Long>()
    var membersAdded = 0
    var membersUpdated = 0
    var membersDeleted = 0
    var dailyLogsAdded = 0
    var dailyLogsUpdated = 0
    var paymentsAdded = 0
    var paymentsUpdated = 0

    for (del in payload.deletedMembers) {
      val delUid = del.syncUid.trim()
      val delAt = del.deletedAtMillis
      if (delUid.isEmpty() || delAt <= 0L) continue

      val existing = byUid[delUid]
      if (existing != null && existing.updatedAtMillis > delAt) {
        continue
      }

      val prevTombAt = tombstonesByUid[delUid] ?: 0L
      val effectiveDelAt = maxOf(prevTombAt, delAt)
      if (effectiveDelAt > prevTombAt) {
        upsertTombstoneInternal(db, delUid, effectiveDelAt)
        tombstonesByUid[delUid] = effectiveDelAt
      }

      if (existing != null) {
        db.delete(TABLE_MEMBERS, "$COL_ID = ?", arrayOf(existing.id.toString()))
        byUid.remove(delUid)
        val idKey = normalizedIdentity(existing.tiffinNumber, existing.name)
        if (byIdentity[idKey]?.id == existing.id) {
          byIdentity.remove(idKey)
        }
        membersDeleted++
      }
    }

    for (remote in payload.members) {
      val cleanName = remote.name.trim()
      val cleanNumber = remote.tiffinNumber.trim()
      val uid = remote.syncUid.ifBlank { UUID.randomUUID().toString() }
      val tombAt = tombstonesByUid[uid]
      if (tombAt != null) {
        if (remote.updatedAtMillis <= tombAt) {
          continue
        }
        db.delete(TABLE_MEMBER_TOMBSTONES, "$COL_SYNC_UID = ?", arrayOf(uid))
        tombstonesByUid.remove(uid)
      }

      var existing = byUid[uid] ?: byIdentity[normalizedIdentity(cleanNumber, cleanName)]

      if (existing == null) {
        val values = ContentValues().apply {
          put(COL_SYNC_UID, uid)
          put(COL_NAME, cleanName)
          put(COL_TIFFIN_NUMBER, cleanNumber)
          put(COL_DEFAULT_NOTE, remote.defaultNote)
          put(COL_DEFAULT_AMOUNT, remote.defaultAmount)
          put(COL_CREATED_AT_MILLIS, remote.createdAtMillis)
          put(COL_UPDATED_AT_MILLIS, remote.updatedAtMillis)
        }
        val insertedId = db.insertOrThrow(TABLE_MEMBERS, null, values)
        val created = TiffinMember(
          id = insertedId,
          syncUid = uid,
          name = cleanName,
          tiffinNumber = cleanNumber,
          defaultNote = remote.defaultNote,
          defaultAmount = remote.defaultAmount,
          createdAtMillis = remote.createdAtMillis,
          updatedAtMillis = remote.updatedAtMillis,
        )
        byUid[uid] = created
        byIdentity[normalizedIdentity(cleanNumber, cleanName)] = created
        resolvedMemberIds[uid] = insertedId
        membersAdded++
      } else {
        if (byUid[uid] == null && existing.syncUid != uid) {
          db.update(
            TABLE_MEMBERS,
            ContentValues().apply { put(COL_SYNC_UID, uid) },
            "$COL_ID = ?",
            arrayOf(existing.id.toString()),
          )
          byUid.remove(existing.syncUid)
          existing = existing.copy(syncUid = uid)
          byUid[uid] = existing
        }
        resolvedMemberIds[uid] = existing.id
        if (remote.updatedAtMillis > existing.updatedAtMillis) {
          val values = ContentValues().apply {
            put(COL_NAME, cleanName)
            put(COL_TIFFIN_NUMBER, cleanNumber)
            put(COL_DEFAULT_NOTE, remote.defaultNote)
            put(COL_DEFAULT_AMOUNT, remote.defaultAmount)
            put(COL_UPDATED_AT_MILLIS, remote.updatedAtMillis)
          }
          db.update(TABLE_MEMBERS, values, "$COL_ID = ?", arrayOf(existing.id.toString()))
          val oldKey = normalizedIdentity(existing.tiffinNumber, existing.name)
          val newKey = normalizedIdentity(cleanNumber, cleanName)
          val updatedMember = existing.copy(
            name = cleanName,
            tiffinNumber = cleanNumber,
            defaultNote = remote.defaultNote,
            defaultAmount = remote.defaultAmount,
            updatedAtMillis = remote.updatedAtMillis,
          )
          byUid[uid] = updatedMember
          if (byIdentity[oldKey]?.id == existing.id && oldKey != newKey) {
            byIdentity.remove(oldKey)
          }
          byIdentity[newKey] = updatedMember
          membersUpdated++
        }
      }
    }

    for (remoteLog in payload.dailyLogs) {
      val localMemberId = resolvedMemberIds[remoteLog.memberSyncUid]
        ?: byUid[remoteLog.memberSyncUid]?.id
        ?: continue
      val existingLog = getDailyLogInternal(db, localMemberId, remoteLog.dateKey)
      if (existingLog == null) {
        upsertDailyLogInternal(
          db,
          TiffinDailyLog(
            memberId = localMemberId,
            dateKey = remoteLog.dateKey,
            status = TiffinStatus.fromStorageValue(remoteLog.status),
            dateTimeMillis = remoteLog.dateTimeMillis,
            note = remoteLog.note,
            updatedAtMillis = remoteLog.updatedAtMillis,
          ),
        )
        dailyLogsAdded++
      } else if (remoteLog.updatedAtMillis > existingLog.updatedAtMillis) {
        upsertDailyLogInternal(
          db,
          existingLog.copy(
            status = TiffinStatus.fromStorageValue(remoteLog.status),
            dateTimeMillis = remoteLog.dateTimeMillis,
            note = remoteLog.note,
            updatedAtMillis = remoteLog.updatedAtMillis,
          ),
        )
        dailyLogsUpdated++
      }
    }

    for (remotePayment in payload.monthlyPayments) {
      val localMemberId = resolvedMemberIds[remotePayment.memberSyncUid]
        ?: byUid[remotePayment.memberSyncUid]?.id
        ?: continue
      val existingPay = getMonthlyPaymentInternal(db, localMemberId, remotePayment.hijriMonthKey)
      if (existingPay == null) {
        upsertMonthlyPaymentInternal(
          db,
          TiffinMonthlyPayment(
            memberId = localMemberId,
            hijriMonthKey = remotePayment.hijriMonthKey,
            status = PaymentStatus.fromStorageValue(remotePayment.status),
            amount = remotePayment.amount,
            paidAtMillis = remotePayment.paidAtMillis,
            note = remotePayment.note,
            updatedAtMillis = remotePayment.updatedAtMillis,
          ),
        )
        paymentsAdded++
      } else if (remotePayment.updatedAtMillis > existingPay.updatedAtMillis) {
        upsertMonthlyPaymentInternal(
          db,
          existingPay.copy(
            status = PaymentStatus.fromStorageValue(remotePayment.status),
            amount = remotePayment.amount,
            paidAtMillis = remotePayment.paidAtMillis,
            note = remotePayment.note,
            updatedAtMillis = remotePayment.updatedAtMillis,
          ),
        )
        paymentsUpdated++
      }
    }

    return SyncMergeResult(
      membersAdded = membersAdded,
      membersUpdated = membersUpdated,
      membersDeleted = membersDeleted,
      dailyLogsAdded = dailyLogsAdded,
      dailyLogsUpdated = dailyLogsUpdated,
      paymentsAdded = paymentsAdded,
      paymentsUpdated = paymentsUpdated,
    )
  }

  private fun normalizedIdentity(tiffinNumber: String, name: String): String =
    "${tiffinNumber.trim().lowercase()}|${name.trim().lowercase()}"

  private fun Cursor.toTiffinMember(): TiffinMember =
    TiffinMember(
      id = getLong(getColumnIndexOrThrow(COL_ID)),
      syncUid = getString(getColumnIndexOrThrow(COL_SYNC_UID)),
      name = getString(getColumnIndexOrThrow(COL_NAME)),
      tiffinNumber = getString(getColumnIndexOrThrow(COL_TIFFIN_NUMBER)),
      defaultNote = getString(getColumnIndexOrThrow(COL_DEFAULT_NOTE)),
      defaultAmount = getString(getColumnIndexOrThrow(COL_DEFAULT_AMOUNT)),
      createdAtMillis = getLong(getColumnIndexOrThrow(COL_CREATED_AT_MILLIS)),
      updatedAtMillis = getLong(getColumnIndexOrThrow(COL_UPDATED_AT_MILLIS)),
    )

  private fun Cursor.toTiffinDailyLog(): TiffinDailyLog =
    TiffinDailyLog(
      id = getLong(getColumnIndexOrThrow(COL_ID)),
      memberId = getLong(getColumnIndexOrThrow(COL_MEMBER_ID)),
      dateKey = getString(getColumnIndexOrThrow(COL_DATE_KEY)),
      status = TiffinStatus.fromStorageValue(getString(getColumnIndexOrThrow(COL_STATUS))),
      dateTimeMillis = getLong(getColumnIndexOrThrow(COL_DATE_TIME_MILLIS)),
      note = getString(getColumnIndexOrThrow(COL_NOTE)),
      updatedAtMillis = getLong(getColumnIndexOrThrow(COL_UPDATED_AT_MILLIS)),
    )

  private fun Cursor.toTiffinMonthlyPayment(): TiffinMonthlyPayment =
    TiffinMonthlyPayment(
      id = getLong(getColumnIndexOrThrow(COL_ID)),
      memberId = getLong(getColumnIndexOrThrow(COL_MEMBER_ID)),
      hijriMonthKey = getString(getColumnIndexOrThrow(COL_HIJRI_MONTH_KEY)),
      status = PaymentStatus.fromStorageValue(getString(getColumnIndexOrThrow(COL_STATUS))),
      amount = getString(getColumnIndexOrThrow(COL_AMOUNT)),
      paidAtMillis = getLong(getColumnIndexOrThrow(COL_PAID_AT_MILLIS)),
      note = getString(getColumnIndexOrThrow(COL_NOTE)),
      updatedAtMillis = getLong(getColumnIndexOrThrow(COL_UPDATED_AT_MILLIS)),
    )

  companion object {
    const val DATABASE_NAME = "fmb_thali.db"
    const val DATABASE_VERSION = 6

    const val LEGACY_TABLE_ENTRIES = "tiffin_entries"
    const val TABLE_MEMBERS = "tiffin_members"
    const val TABLE_DAILY_LOGS = "tiffin_daily_logs"
    const val TABLE_MONTHLY_PAYMENTS = "tiffin_monthly_payments"
    const val TABLE_MEMBER_TOMBSTONES = "tiffin_member_tombstones"

    const val COL_ID = "id"
    const val COL_SYNC_UID = "sync_uid"
    const val COL_MEMBER_ID = "member_id"
    const val COL_NAME = "name"
    const val COL_TIFFIN_NUMBER = "tiffin_number"
    const val COL_DEFAULT_NOTE = "default_note"
    const val COL_DEFAULT_AMOUNT = "default_amount"
    const val COL_DATE_KEY = "date_key"
    const val COL_HIJRI_MONTH_KEY = "hijri_month_key"
    const val COL_STATUS = "status"
    const val COL_AMOUNT = "amount"
    const val COL_DATE_TIME_MILLIS = "date_time_millis"
    const val COL_PAID_AT_MILLIS = "paid_at_millis"
    const val COL_NOTE = "note"
    const val COL_CREATED_AT_MILLIS = "created_at_millis"
    const val COL_UPDATED_AT_MILLIS = "updated_at_millis"
    const val COL_DELETED_AT_MILLIS = "deleted_at_millis"

    private val MEMBER_COLUMNS = arrayOf(
      COL_ID,
      COL_SYNC_UID,
      COL_NAME,
      COL_TIFFIN_NUMBER,
      COL_DEFAULT_NOTE,
      COL_DEFAULT_AMOUNT,
      COL_CREATED_AT_MILLIS,
      COL_UPDATED_AT_MILLIS,
    )

    private val LOG_COLUMNS = arrayOf(
      COL_ID,
      COL_MEMBER_ID,
      COL_DATE_KEY,
      COL_STATUS,
      COL_DATE_TIME_MILLIS,
      COL_NOTE,
      COL_UPDATED_AT_MILLIS,
    )

    private val PAYMENT_COLUMNS = arrayOf(
      COL_ID,
      COL_MEMBER_ID,
      COL_HIJRI_MONTH_KEY,
      COL_STATUS,
      COL_AMOUNT,
      COL_PAID_AT_MILLIS,
      COL_NOTE,
      COL_UPDATED_AT_MILLIS,
    )
  }
}
