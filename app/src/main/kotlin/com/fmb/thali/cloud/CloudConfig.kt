package com.fmb.thali.cloud

/**
 * Set [DEFAULT_CLOUD_SERVER_URL] to your deployed Cloudflare Worker URL
 * (for example "https://fmb-thali-sync.yourname.workers.dev") before distributing APKs
 * so Admin and Member users do not need to type the Server URL manually.
 */
object CloudConfig {
  const val DEFAULT_CLOUD_SERVER_URL = "https://fmb-thali-sync.fmb-thali-worker.workers.dev"
  const val ADMIN_AUTO_SYNC_INTERVAL_MS: Long = 5 * 60_000L
  const val MEMBER_AUTO_SYNC_INTERVAL_MS: Long = 2 * 60_000L

  fun bakedServerUrl(): String = CloudAuthStore.normalizeServerUrl(DEFAULT_CLOUD_SERVER_URL)

  val isServerUrlBaked: Boolean
    get() = bakedServerUrl().isNotBlank()
}
