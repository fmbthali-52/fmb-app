package com.fmb.thali.cloud

import com.fmb.thali.sync.SyncPayload
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class CloudApiException(
  val statusCode: Int,
  override val message: String,
) : Exception(message) {
  val isUnauthorized: Boolean
    get() = statusCode == 401 || statusCode == 403
}

class CloudApiClient {

  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
  }

  suspend fun login(
    rawServerUrl: String,
    username: String,
    password: String,
    deviceName: String,
  ): Result<LoginResponse> {
    val baseUrl = CloudAuthStore.normalizeServerUrl(rawServerUrl)
    if (baseUrl.isBlank()) {
      return Result.failure(IllegalArgumentException("Enter your Cloudflare Worker Server URL."))
    }
    val reqBody = json.encodeToString(
      LoginRequest(
        username = username.trim(),
        password = password,
        deviceName = deviceName,
      )
    )
    return requestJson(
      baseUrl = baseUrl,
      path = "/auth/login",
      method = "POST",
      token = null,
      body = reqBody,
    ) { raw -> json.decodeFromString<LoginResponse>(raw) }
  }

  suspend fun logout(session: CloudSession): Result<Unit> {
    if (session.isOfflineAdmin || session.serverUrl.isBlank() || session.token.isBlank()) {
      return Result.success(Unit)
    }
    return requestJson(
      baseUrl = session.serverUrl,
      path = "/auth/logout",
      method = "POST",
      token = session.token,
      body = "{}",
    ) { Unit }
  }

  suspend fun fetchMe(session: CloudSession): Result<CloudUserDto> {
    return requestJson(
      baseUrl = session.serverUrl,
      path = "/auth/me",
      method = "GET",
      token = session.token,
    ) { raw -> json.decodeFromString<MeResponse>(raw).user }
  }

  suspend fun changeOwnPassword(
    session: CloudSession,
    currentPassword: String,
    newPassword: String,
  ): Result<Unit> {
    val body = json.encodeToString(ChangePasswordRequest(currentPassword, newPassword))
    return requestJson(
      baseUrl = session.serverUrl,
      path = "/auth/change-password",
      method = "POST",
      token = session.token,
      body = body,
    ) { Unit }
  }

  suspend fun syncAdmin(
    session: CloudSession,
    payload: SyncPayload,
  ): Result<AdminSyncResponse> {
    return requestJson(
      baseUrl = session.serverUrl,
      path = "/sync/admin",
      method = "POST",
      token = session.token,
      body = json.encodeToString(payload),
    ) { raw -> json.decodeFromString<AdminSyncResponse>(raw) }
  }

  suspend fun syncMember(session: CloudSession): Result<MemberSyncResponse> {
    return requestJson(
      baseUrl = session.serverUrl,
      path = "/sync/member",
      method = "GET",
      token = session.token,
    ) { raw -> json.decodeFromString<MemberSyncResponse>(raw) }
  }

  suspend fun listUsers(session: CloudSession): Result<List<CloudUserDto>> {
    return requestJson(
      baseUrl = session.serverUrl,
      path = "/admin/users",
      method = "GET",
      token = session.token,
    ) { raw -> json.decodeFromString<UsersListResponse>(raw).users }
  }

  suspend fun createUser(
    session: CloudSession,
    request: CreateUserRequest,
  ): Result<CloudUserDto> {
    return requestJson(
      baseUrl = session.serverUrl,
      path = "/admin/users",
      method = "POST",
      token = session.token,
      body = json.encodeToString(request),
    ) { raw -> json.decodeFromString<UserResponse>(raw).user }
  }

  suspend fun updateUser(
    session: CloudSession,
    userId: String,
    request: UpdateUserRequest,
  ): Result<CloudUserDto> {
    // Use POST because Android's legacy HttpURLConnection rejects PATCH on some API levels.
    return requestJson(
      baseUrl = session.serverUrl,
      path = "/admin/users/$userId",
      method = "POST",
      token = session.token,
      body = json.encodeToString(request),
    ) { raw -> json.decodeFromString<UserResponse>(raw).user }
  }

  suspend fun deleteUser(
    session: CloudSession,
    userId: String,
  ): Result<Unit> {
    return requestJson(
      baseUrl = session.serverUrl,
      path = "/admin/users/$userId",
      method = "DELETE",
      token = session.token,
    ) { Unit }
  }

  suspend fun revealUserPassword(
    session: CloudSession,
    userId: String,
  ): Result<String> {
    return requestJson(
      baseUrl = session.serverUrl,
      path = "/admin/users/$userId/reveal-password",
      method = "POST",
      token = session.token,
      body = "{}",
    ) { raw -> json.decodeFromString<RevealPasswordResponse>(raw).password }
  }

  suspend fun fetchAppVersion(
    rawServerUrl: String,
    appTarget: String = FlavorConfig.appTarget,
  ): Result<AppReleaseInfo> {
    val cleanTarget = if (appTarget == "admin") "admin" else "member"
    return requestJson(
      baseUrl = rawServerUrl,
      path = "/app/version?app=$cleanTarget",
      method = "GET",
      token = null,
    ) { raw -> json.decodeFromString<AppReleaseInfo>(raw) }
  }

  suspend fun publishAppUpdate(
    session: CloudSession,
    request: PublishAppReleaseRequest,
  ): Result<AppReleaseInfo> {
    return requestJson(
      baseUrl = session.serverUrl,
      path = "/admin/app-version",
      method = "POST",
      token = session.token,
      body = json.encodeToString(request),
    ) { raw -> json.decodeFromString<PublishAppReleaseResponse>(raw).release }
  }

  private suspend fun <T> requestJson(
    baseUrl: String,
    path: String,
    method: String,
    token: String?,
    body: String? = null,
    parse: (String) -> T,
  ): Result<T> = withContext(Dispatchers.IO) {
    runCatching {
      val cleanBase = CloudAuthStore.normalizeServerUrl(baseUrl)
      if (cleanBase.isBlank()) {
        throw IllegalArgumentException("Server URL is not set.")
      }
      val url = runCatching { URL("$cleanBase$path") }.getOrElse {
        throw IllegalArgumentException("Invalid server URL: $cleanBase")
      }
      val connection = (url.openConnection() as HttpURLConnection).apply {
        requestMethod = method
        connectTimeout = 12_000
        readTimeout = 20_000
        doInput = true
        setRequestProperty("Accept", "application/json")
        if (!token.isNullOrBlank()) {
          setRequestProperty("Authorization", "Bearer $token")
        }
        if (body != null) {
          doOutput = true
          setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
      }

      try {
        if (body != null) {
          connection.outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.write(body)
            writer.flush()
          }
        }

        val status = connection.responseCode
        val stream =
          if (status in 200..299) connection.inputStream
          else connection.errorStream ?: connection.inputStream
        val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

        if (status !in 200..299) {
          val parsedError =
            runCatching { json.decodeFromString<CloudErrorResponse>(responseText).error }
              .getOrNull()
              ?.takeIf { it.isNotBlank() }
              ?: "Server returned HTTP $status"
          throw CloudApiException(status, parsedError)
        }

        parse(responseText)
      } catch (e: IOException) {
        throw IOException("Cannot reach Cloud server ($cleanBase): ${e.message ?: "Network error"}", e)
      } finally {
        connection.disconnect()
      }
    }
  }
}
