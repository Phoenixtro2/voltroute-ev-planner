# VoltRoute EV — Native Kotlin EV Trip Planner & Android Auto Companion

VoltRoute EV is a pure native Android application built with **Kotlin 2.5**, **Jetpack Compose (BOM 2026.12.00)**, **Material 3 (Material You dynamic color)**, **Room v2 + Preferences DataStore**, **Ktor + Kotlinx Serialization**, **Firebase BoM 35.3.0 (offline-first Firestore + Auth)**, **WorkManager**, and the **Android for Cars App Library 1.7.0**.

Phone, Tablet, Googlebook, and Android Auto screens share one live **Room + `StateFlow`** data layer.

---

## Core Capabilities

1. **Strict Address Verification & Disambiguation (`Search -> Verify -> Confirm`)**
   - Uses **Photon (`https://photon.komoot.io/api`)** by default with a 400 ms debounce, `limit=6`, location bias, and custom `User-Agent`, plus a drop-in **Google Places API (New)** adapter using UUID session tokens.
   - **Never silently auto-selects result #1**: tapping any suggestion or pressing Search/Enter opens the mandatory **`AddressVerificationSheet`** displaying structured components (Place/POI, Street, City, County, State, ZIP, Country), color-coded **Precision Badge** (Green Rooftop / Amber Street Level / Red City Center), distance & compass bearing, interactive **Nudge Pin** preview map, multi-city ambiguity disambiguation chips, and a red ZIP/state mismatch confirmation checkbox guardrail.
   - Persists `VerifiedLocation` in Room and passes verified exact `lat,lng` directly to OSRM/Google Routes and all Google Maps handoff intents (`geo:lat,lng`, `google.navigation:q=lat,lng`, and multi-stop URLs) so locations never drift.

2. **Vehicle Selector & Realistic DCFC Charge Curves**
   - Pre-seeded with **2023 Chevrolet Bolt EUV** (default: 66 kWh LG NMC / 65 kWh usable, 355V, CCS1, 55 kW peak tapering steeply above 55–60%, ~40.5 kW avg / ~67 min 10–80% adding ~45.5 kWh), **2024 Hyundai Ioniq 5 AWD**, **2024 Tesla Model Y Long Range**, **2024 Ford Mustang Mach-E ER**, **2025 Kia EV6**, plus an in-app **Custom EV Editor**.
   - **Has NACS-to-CCS Adapter** toggle dynamically includes compatible Tesla Supercharger V3/V4 partner stations.

3. **Route, Live Weather, Range Derating & Charger Desert Warnings**
   - OSRM + Open-Meteo weather/wind/elevation by default (zero paid API keys required), plus a drop-in **Google Routes API v2** slot and **NLR Alternative Fuel Stations API v1** (`/nearby-route`) with curated US interstate corridor fallback.
   - Flags any leg where distance to the next compatible DCFC exceeds **65 miles** or projected arrival SoC drops below **15%** with a high-contrast amber/red **Charger Desert Warning** recommending a higher departure charge target.

4. **Pre-Charge (Pre-Authorization Hold) & Cost Engine**
   - Editable Room table seeded with **Electrify America** (Guest \$50 hold vs. Pass/Pass+ \$20 start hold + \$10 incremental holds past \$18/\$28, ~25% off, \$0.40/min idle fee after 10 min), **EVgo** (PAYG \$0.99 / \$2.99 card start vs. Plus / PlusMax), **Tesla Supercharger** (\$20 app hold vs. \$40 guest hold), and **ChargePoint / Custom**.
   - Side-by-side **With Plan** vs. **Without Plan** estimates, per-stop **"Minimum Funds Required to Start"** badges, and full trip peak & cumulative hold summaries.

5. **Offline-First Cross-Device Sync, Trip History & Android Auto Companion**
   - **Trips** tab (`SavedTripsScreen`) with filter pills (**Recent Searches**, **Saved / Pinned**, **Active in Car**), destination/city/state/notes search bar, Sync Status chips (`Synced`, `Pending Upload`, `Offline`, `Local Only`), version-mismatch indicator (`appVersionCode`), and full **Trip Review** view (**Send to Android Auto**, **Re-run with Live Weather**, **Pin/Unpin**, **Delete** via soft-delete tombstone).
   - Android Auto `EvTripCarAppService` (`androidx.car.app.category.POI`) with `TripStopsScreen` (`PlaceListMapTemplate`), `StopDetailScreen` (`PaneTemplate` + Google Maps handoff), and **`SavedTripsCarScreen`** (`ListTemplate` listing top 5 pinned/recent synced trips for one-tap loading onto the dash).

6. **Built-In Version Tracking & GitHub Update Checker**
   - Displays `vX.Y.Z · build N · Device ABI` in **Sync -> About & Updates**.
   - Checks `https://api.github.com/repos/<OWNER>/<REPO>/releases/latest` at most once per 24h on launch + manual **Check for Updates**, with an encrypted DataStore token slot for private repos, a dismissible **Update Available** banner, **Open in Obtainium / GitHub**, and in-app **Download APK** (`DownloadManager` + `FileProvider` + `REQUEST_INSTALL_PACKAGES`).

---

## Setup Guide

### 1. Generate & Store a Persistent Signing Keystore in GitHub Secrets

Using one persistent `.jks` keystore ensures every release APK updates cleanly in place on both Pixel 11 Pro and HP Googlebook 14 without `INSTALL_FAILED_UPDATE_INCOMPATIBLE`:

```bash
keytool -genkeypair -v \
  -keystore voltroute-release.jks \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -alias voltroute

# Encode as single-line Base64 for GitHub Secrets
base64 -w 0 voltroute-release.jks > keystore.b64
```

In your GitHub repository (**Settings -> Secrets and variables -> Actions -> New repository secret**), add:
- `KEYSTORE_BASE64`: full contents of `keystore.b64`
- `KEYSTORE_PASSWORD`: your keystore password
- `KEY_ALIAS`: `voltroute`
- `KEY_PASSWORD`: your key password
- *(Optional)* `GOOGLE_SERVICES_JSON_BASE64`: base64-encoded `app/google-services.json` if building Firebase-enabled releases in CI.

Trigger a universal signed release anytime by pushing a SemVer tag (or running **Actions -> Build & Release Universal Signed APK -> Run workflow**):
```bash
git tag v1.1.0
git push origin v1.1.0
```
GitHub Actions builds a universal 64-bit APK (`arm64-v8a` + `x86_64`), attaches it alongside `version.json` and `SHA256SUMS.txt` to GitHub Releases.

---

### 2. Firebase Cross-Device Sync Setup (`google-services.json` + Firestore Rules)

VoltRoute EV works 100% locally out of the box without Firebase (displaying **"Local Only — Sign in to Sync"**). To enable automatic cross-device sync across your Pixel 11 Pro and HP Googlebook 14:

1. Create a Firebase project at https://console.firebase.google.com and add an Android app with package name **`com.voltroute.evplanner`**.
2. Register the **SHA-1** and **SHA-256** fingerprints of your release (and debug) keystore under **Project Settings -> General -> Your apps**:
   ```bash
   keytool -list -v -keystore voltroute-release.jks -alias voltroute
   ```
3. Download **`google-services.json`** and place it at **`app/google-services.json`** (ignored by `.gitignore`; Gradle applies the `com.google.gms.google-services` plugin automatically when present).
4. Enable **Authentication -> Sign-in method -> Google** and copy your **Web client ID** into `DEFAULT_GOOGLE_WEB_CLIENT_ID` in `app/build.gradle.kts`.
5. Enable **Cloud Firestore** and deploy the included user-scoped security rules ([firestore.rules](firestore.rules)), which strictly isolate all trip data under `/users/{uid}/trips/{tripId}` with owner-only auth and schema validation:
   ```bash
   firebase deploy --only firestore:rules
   ```

---

### 3. Obtainium Setup (Pixel 11 Pro & HP Googlebook 14) & Android Auto Unknown Sources

#### Obtainium Auto-Updates
1. Install **Obtainium** on both your **Pixel 11 Pro** and **HP Googlebook 14**.
2. Tap **Add App** and enter:
   ```text
   https://github.com/Phoenixtro2/voltroute-ev-planner
   ```
3. Obtainium automatically detects the universal APK (`VoltRouteEV-v*-universal.apk`) attached to each GitHub Release.
4. *(Private repo or higher API rate limit)* Create a GitHub **Fine-Grained Personal Access Token** scoped to **Contents: Read-only** for `voltroute-ev-planner`, then paste it into:
   - **Obtainium -> Settings -> GitHub Personal Access Token**, and/or
   - **VoltRoute EV -> Sync -> About & Updates -> GitHub Token** (encrypted via AndroidKeyStore AES-GCM in Preferences DataStore).

#### Android Auto (Sideloaded / GitHub Release Builds)
1. On your Pixel, open **Settings -> Connected devices -> Connection preferences -> Android Auto**.
2. Scroll to the bottom and tap **Version and permission info** **10 times** -> tap **OK** to enable Developer Settings.
3. Tap the overflow menu (`⋮`) -> **Developer settings** -> check **Unknown sources**.
4. Plan or pin a trip on your **HP Googlebook 14** or **Pixel**, then open **VoltRoute EV** on your Bolt EUV's Android Auto screen -> tap **Saved Trips** to load any of your top 5 pinned/recent synced trips with one tap!

---

## Local Build & Desktop Head Unit (DHU) Testing

```bash
# Run all unit, Room, Ktor, Photon, Sync, Update Checker, Car App & Adaptive UI tests
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug

# Build debug APK (or signed universal release APK with signing env vars)
./gradlew :app:assembleDebug
```

To test Android Auto on a computer with the **Desktop Head Unit (DHU)**:
```bash
adb install -r app/build/outputs/apk/debug/VoltRouteEV-debug.apk
adb forward tcp:5277 tcp:5277
$ANDROID_HOME/extras/google/auto/desktop-head-unit
```
