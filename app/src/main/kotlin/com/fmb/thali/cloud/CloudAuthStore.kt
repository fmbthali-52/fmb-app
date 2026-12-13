package com.fmb.thali.cloud

import android.content.Context
import com.fmb.thali.sync.SyncCodec
import com.fmb.thali.sync.SyncPayload
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Stores the current Cloud / Offline login session and Member-only cached snapshot separately
 * from Admin's local SQLite database so switching to a Non-Admin account never leaks Admin records.
 */
class CloudAuthStore(context: Context) {

  private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
  }

  private val _session = MutableStateFlow(loadSession())
  val session: StateFlow<CloudSession?> = _session.asStateFlow()

  private val _memberPayload = MutableStateFlow(loadMemberPayload())
  val memberPayload: StateFlow<SyncPayload?> = _memberPayload.asStateFlow()

  private val _lastServerUrl = MutableStateFlow(
    CloudConfig.bakedServerUrl().ifBlank { prefs.getString(KEY_LAST_SERVER_URL, "") ?: "" },
  )
  val lastServerUrl: StateFlow<String> = _lastServerUrl.asStateFlow()

  fun effectiveServerUrl(): String =
    _session.value?.serverUrl?.takeIf { it.isNotBlank() }
      ?: CloudConfig.bakedServerUrl().ifBlank { _lastServerUrl.value }

  private fun loadSession(): CloudSession? {
    val raw = prefs.getString(KEY_SESSION_JSON, null)?.takeIf { it.isNotBlank() } ?: return null
    return runCatching { json.decodeFromString<CloudSession>(raw) }.getOrNull()
  }

  private fun loadMemberPayload(): SyncPayload? {
    val raw = prefs.getString(KEY_MEMBER_PAYLOAD_JSON, null)?.takeIf { it.isNotBlank() } ?: return null
    return runCatching { SyncCodec.decode(raw) }.getOrNull()
  }

  fun saveCloudSession(session: CloudSession) {
    val normalized = session.copy(serverUrl = normalizeServerUrl(session.serverUrl))
    prefs.edit()
      .putString(KEY_SESSION_JSON, json.encodeToString(normalized))
      .apply {
        if (normalized.serverUrl.isNotBlank()) {
          putString(KEY_LAST_SERVER_URL, normalized.serverUrl)
        }
      }
      .apply()
    if (normalized.serverUrl.isNotBlank()) {
      _lastServerUrl.value = normalized.serverUrl
    }
    _session.value = normalized
  }

  fun enterOfflineAdmin(optionalServerUrl: String = _lastServerUrl.value) {
    val cleanUrl = normalizeServerUrl(optionalServerUrl)
    val offline = CloudSession(
      serverUrl = cleanUrl,
      token = "",
      expiresAtMillis = 0L,
      user = CloudUserDto(
        id = "local-offline-admin",
        username = "admin",
        displayName = "Offline Admin",
        role = CloudUserDto.ROLE_ADMIN,
        isActive = true,
      ),
      isOfflineAdmin = true,
    )
    prefs.edit()
      .putString(KEY_SESSION_JSON, json.encodeToString(offline))
      .remove(KEY_MEMBER_PAYLOAD_JSON)
      .apply {
        if (cleanUrl.isNotBlank()) {
          putString(KEY_LAST_SERVER_URL, cleanUrl)
        }
      }
      .apply()
    if (cleanUrl.isNotBlank()) {
      _lastServerUrl.value = cleanUrl
    }
    _memberPayload.value = null
    _session.value = offline
  }

  fun saveMemberPayload(payload: SyncPayload) {
    prefs.edit()
      .putString(KEY_MEMBER_PAYLOAD_JSON, SyncCodec.encode(payload))
      .apply()
    _memberPayload.value = payload
    updateLastSyncedMillis(System.currentTimeMillis())
  }

  fun updateLastSyncedMillis(millis: Long) {
    val current = _session.value ?: return
    val updated = current.copy(lastSyncedMillis = millis)
    prefs.edit().putString(KEY_SESSION_JSON, json.encodeToString(updated)).apply()
    _session.value = updated
  }

  fun updateSessionUser(user: CloudUserDto) {
    val current = _session.value ?: return
    val updated = current.copy(user = user)
    prefs.edit().putString(KEY_SESSION_JSON, json.encodeToString(updated)).apply()
    _session.value = updated
  }

  fun logout() {
    prefs.edit()
      .remove(KEY_SESSION_JSON)
      .remove(KEY_MEMBER_PAYLOAD_JSON)
      .apply()
    _memberPayload.value = null
    _session.value = null
  }

  companion object {
    private const val PREFS_NAME = "fmb_cloud_auth"
    private const val KEY_SESSION_JSON = "session_json"
    private const val KEY_LAST_SERVER_URL = "last_server_url"
    private const val KEY_MEMBER_PAYLOAD_JSON = "member_payload_json"

    fun normalizeServerUrl(raw: String): String {
      val trimmed = raw.trim().trimEnd('/')
      if (trimmed.isEmpty()) return ""
      return if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
      ) {
        trimmed
      } else {
        "https://$trimmed"
      }
    }
  }
}
