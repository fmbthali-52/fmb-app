# FMB Thali (`FMB Admin` & `FMB Thali`)

Android dual-edition app suite for Faiz-ul-Mawaid il-Burhaniyah (FMB) Thaali tracking, Hijri monthly contributions, and Cloudflare Workers + D1 Cloud Sync.

## Editions (`productFlavors`)

- **`admin` (`FMB Admin`, `com.fmb.thali`)**: Full admin edition with daily Thaali submission tracking, Hijri calendar, monthly Money Received tracking (resetting per Hijri month), User Admin & recoverable PIN vault, Wi-Fi / Bluetooth / `.fmbsync` export-import, and automatic 5-minute two-way Cloud push/pull sync.
- **`member` (`FMB Thali`, `com.fmb.thali.member`)**: Lightweight member edition with Username + Password/PIN login, read-only daily Thaali & monthly payment status, and automatic 2-minute Cloud sync.

## Building APKs Locally

```bash
./gradlew assembleAdminDebug assembleMemberDebug
```

- Admin APK: `app/build/outputs/apk/admin/debug/app-admin-debug.apk`
- Member APK: `app/build/outputs/apk/member/debug/app-member-debug.apk`

## Publishing Separate App Updates

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts` and build both APKs.
2. Create a GitHub Release on this repository and attach `FMB-Admin-vX.X.apk` and `FMB-Thali-Member-vX.X.apk`.
3. In **FMB Admin** -> Account & User Admin -> **Publish Update**:
   - Select **`FMB Admin`** and publish the Admin `.apk` direct HTTPS link for Admin phones.
   - Select **`FMB Thali`** and publish the Member `.apk` direct HTTPS link for Member phones.
