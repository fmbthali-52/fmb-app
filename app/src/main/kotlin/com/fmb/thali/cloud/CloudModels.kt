package com.fmb.thali.cloud

import com.fmb.thali.sync.SyncPayload
import kotlinx.serialization.Serializable

@Serializable
data class CloudUserDto(
  val id: String,
  val username: String,
  val displayName: String = "",
  val role: String = ROLE_MEMBER,
  val memberSyncUid: String? = null,
  val memberName: String? = null,
  val memberTiffinNumber: String? = null,
  val hasRecoverablePassword: Boolean = false,
  val isActive: Boolean = true,
  val createdAtMillis: Long = 0L,
  val updatedAtMillis: Long = 0L,
) {
  val isAdmin: Boolean
    get() = role.equals(ROLE_ADMIN, ignoreCase = true)

  companion object {
    const val ROLE_ADMIN = "ADMIN"
    const val ROLE_MEMBER = "MEMBER"
  }
}

@Serializable
data class CloudSession(
  val serverUrl: String = "",
  val token: String = "",
  val expiresAtMillis: Long = 0L,
  val user: CloudUserDto,
  val isOfflineAdmin: Boolean = false,
  val lastSyncedMillis: Long = 0L,
) {
  val isCloudAdmin: Boolean
    get() = !isOfflineAdmin && user.isAdmin && token.isNotBlank() && serverUrl.isNotBlank()

  val isCloudMember: Boolean
    get() = !isOfflineAdmin && !user.isAdmin && token.isNotBlank() && serverUrl.isNotBlank()
}

@Serializable
data class LoginRequest(
  val username: String,
  val password: String,
  val deviceName: String = "",
)

@Serializable
data class LoginResponse(
  val token: String,
  val expiresAtMillis: Long,
  val user: CloudUserDto,
)

@Serializable
data class MeResponse(
  val user: CloudUserDto,
)

@Serializable
data class ChangePasswordRequest(
  val currentPassword: String,
  val newPassword: String,
)

@Serializable
data class UsersListResponse(
  val users: List<CloudUserDto> = emptyList(),
)

@Serializable
data class UserResponse(
  val user: CloudUserDto,
)

@Serializable
data class CreateUserRequest(
  val username: String,
  val password: String,
  val displayName: String = "",
  val role: String = CloudUserDto.ROLE_MEMBER,
  val memberSyncUid: String? = null,
  val memberName: String? = null,
  val memberTiffinNumber: String? = null,
)

@Serializable
data class UpdateUserRequest(
  val displayName: String? = null,
  val role: String? = null,
  val memberSyncUid: String? = null,
  val isActive: Boolean? = null,
  val newPassword: String? = null,
)

@Serializable
data class SyncStatsDto(
  val membersAdded: Int = 0,
  val membersUpdated: Int = 0,
  val membersDeleted: Int = 0,
  val dailyLogsAdded: Int = 0,
  val dailyLogsUpdated: Int = 0,
  val paymentsAdded: Int = 0,
  val paymentsUpdated: Int = 0,
)

@Serializable
data class AdminSyncResponse(
  val payload: SyncPayload,
  val stats: SyncStatsDto? = null,
)

@Serializable
data class MemberSyncResponse(
  val payload: SyncPayload,
)

@Serializable
data class CloudErrorResponse(
  val error: String = "",
)

@Serializable
data class OkResponse(
  val ok: Boolean = false,
)

@Serializable
data class RevealPasswordResponse(
  val password: String = "",
)

@Serializable
data class AppReleaseInfo(
  val appTarget: String = "member",
  val latestVersionCode: Long = 0L,
  val latestVersionName: String = "",
  val apkUrl: String = "",
  val releaseNotes: String = "",
  val isMandatory: Boolean = false,
  val updatedAtMillis: Long = 0L,
)

@Serializable
data class PublishAppReleaseRequest(
  val appTarget: String = "member",
  val latestVersionCode: Long,
  val latestVersionName: String,
  val apkUrl: String,
  val releaseNotes: String = "",
  val isMandatory: Boolean = false,
)

@Serializable
data class PublishAppReleaseResponse(
  val release: AppReleaseInfo,
)
