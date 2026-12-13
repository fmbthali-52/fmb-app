package com.fmb.thali.cloud

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudModelsTest {

  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
  }

  @Test
  fun normalizeServerUrl_trimsSlashesAndAddsHttpsDefault() {
    assertEquals("", CloudAuthStore.normalizeServerUrl("   "))
    assertEquals(
      "https://fmb-thali-sync.example.workers.dev",
      CloudAuthStore.normalizeServerUrl("fmb-thali-sync.example.workers.dev/"),
    )
    assertEquals(
      "http://192.168.1.10:8787",
      CloudAuthStore.normalizeServerUrl(" http://192.168.1.10:8787/// "),
    )
    assertTrue(CloudConfig.isServerUrlBaked)
    assertEquals(
      "https://fmb-thali-sync.fmb-thali-worker.workers.dev",
      CloudConfig.bakedServerUrl(),
    )
  }

  @Test
  fun sessionRoleFlags_distinguishCloudAdminCloudMemberAndOfflineAdmin() {
    val adminSession = CloudSession(
      serverUrl = "https://fmb.workers.dev",
      token = "tok-123",
      user = CloudUserDto(id = "u1", username = "admin", role = "ADMIN"),
      isOfflineAdmin = false,
    )
    assertTrue(adminSession.isCloudAdmin)
    assertFalse(adminSession.isCloudMember)

    val memberSession = CloudSession(
      serverUrl = "https://fmb.workers.dev",
      token = "tok-456",
      user = CloudUserDto(
        id = "u2",
        username = "dg09",
        role = "MEMBER",
        memberSyncUid = "uid-1",
      ),
      isOfflineAdmin = false,
    )
    assertFalse(memberSession.isCloudAdmin)
    assertTrue(memberSession.isCloudMember)

    val offlineAdmin = CloudSession(
      user = CloudUserDto(id = "local", username = "admin", role = "ADMIN"),
      isOfflineAdmin = true,
    )
    assertFalse(offlineAdmin.isCloudAdmin)
    assertFalse(offlineAdmin.isCloudMember)
  }

  @Test
  fun apiResponses_decodeWorkerJsonCleanly() {
    val loginRaw = """
      {
        "token": "abc",
        "expiresAtMillis": 99999,
        "user": {
          "id": "u-1",
          "username": "dg09",
          "displayName": "Mohammad Bhai Shopurwala",
          "role": "MEMBER",
          "memberSyncUid": "seed-1",
          "memberName": "Mohammad Bhai Shopurwala",
          "memberTiffinNumber": "D-G09",
          "isActive": true
        }
      }
    """.trimIndent()
    val decoded = json.decodeFromString<LoginResponse>(loginRaw)
    assertEquals("abc", decoded.token)
    assertFalse(decoded.user.isAdmin)
    assertEquals("D-G09", decoded.user.memberTiffinNumber)

    val memberSyncRaw = """
      {
        "payload": {
          "protocolVersion": 1,
          "deviceName": "Cloudflare D1",
          "scopeType": "ALL_DATA",
          "generatedAtMillis": 1000,
          "members": [{
            "syncUid": "seed-1",
            "name": "Mohammad Bhai Shopurwala",
            "tiffinNumber": "D-G09"
          }],
          "dailyLogs": [],
          "monthlyPayments": []
        }
      }
    """.trimIndent()
    val pull = json.decodeFromString<MemberSyncResponse>(memberSyncRaw)
    assertEquals(1, pull.payload.members.size)
    assertEquals("D-G09", pull.payload.members.single().tiffinNumber)

    val reveal = json.decodeFromString<RevealPasswordResponse>("""{"password":"pin-4821"}""")
    assertEquals("pin-4821", reveal.password)

    val release = json.decodeFromString<AppReleaseInfo>(
      """{"latestVersionCode":8,"latestVersionName":"1.2","apkUrl":"https://example.com/app.apk","isMandatory":true}""",
    )
    assertEquals(8L, release.latestVersionCode)
    assertEquals("1.2", release.latestVersionName)
    assertTrue(release.isMandatory)
  }

  @Test
  fun autoSyncIntervalsAndFlavorConfig_matchRequirements() {
    assertEquals(5 * 60_000L, CloudConfig.ADMIN_AUTO_SYNC_INTERVAL_MS)
    assertEquals(2 * 60_000L, CloudConfig.MEMBER_AUTO_SYNC_INTERVAL_MS)
    if (FlavorConfig.isMemberOnly) {
      assertEquals("member", FlavorConfig.appTarget)
      assertEquals("FMB Thali", FlavorConfig.appDisplayName)
    } else {
      assertEquals("admin", FlavorConfig.appTarget)
      assertEquals("FMB Admin", FlavorConfig.appDisplayName)
    }
  }
}
