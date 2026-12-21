# VoltRoute EV — Native Kotlin EV Trip Planner & Android Auto Companion

VoltRoute EV is a pure native Android application built with **Kotlin 2.5**, **Jetpack Compose (BOM 2026.12.00)**, **Material 3 (Material You dynamic color)**, **Room + Preferences DataStore**, **Ktor + Kotlinx Serialization**, and the **Android for Cars App Library 1.7.0**.

Both the adaptive Phone / Tablet / Googlebook Compose UI and the Android Auto dashboard templates share one live **Room + `StateFlow`** data layer.

---

## Core Capabilities

1. **Vehicle Selector & Realistic DCFC Charge Curves**
   - Pre-seeded with **2023 Chevrolet Bolt EUV** (default: 66 kWh LG NMC pack, ~65 kWh usable, 355V, CCS1, 55 kW peak tapering steeply above 55–60%, ~40.5 kW average / ~67 min 10–80% adding ~45.5 kWh), **2024 Hyundai Ioniq 5 AWD**, **2024 Tesla Model Y Long Range**, **2024 Ford Mustang Mach-E ER**, **2025 Kia EV6**, plus an in-app **Custom EV Profile Editor**.
   - **Has NACS-to-CCS Adapter** toggle dynamically filters compatible stations (enabling compatible Tesla Supercharger V3/V4 sites for CCS1 vehicles).

2. **Route, Live Weather & Range Derating Engine**
   - Abstracted behind `RoutingRepository` with **OSRM + OpenStreetMap Nominatim + Open-Meteo** weather/wind/elevation by default (zero paid API keys required), plus a drop-in slot for **Google Routes API v2**.
   - Quick condition overrides: Starting SoC %, Minimum Arrival Buffer % (default 15%), Highway Speed (55–80 mph), HVAC mode (Off / A/C / Heat / Winter Heat), Ambient Temp, Headwind/Tailwind, and Roof/Cargo Load.
   - Displays both **Baseline EPA Range** and **Condition-Adjusted Miles Per Charge**.

3. **Charging Stop Scheduler & Charger Desert Warnings**
   - Abstracted behind `ChargerRepository`, wired to the **NLR Alternative Fuel Stations API v1** (`/nearby-route`) with a curated real-world US interstate corridor fallback catalog when offline or when no API key is configured.
   - Automatically schedules DCFC stops before SoC drops below the safety buffer, calculating stop times by integrating each EV's segmented charge curve.
   - **Charger Desert Warning**: Flags any leg where distance to the next compatible DCFC exceeds **65 miles** or leaves projected arrival SoC below **15%**, recommending an increased departure charge target before leaving the prior stop.

4. **Cost & Pre-Charge (Pre-Authorization Hold) Engine**
   - Editable Room rules table seeded with **Electrify America** (Guest \$50 hold vs. Pass/Pass+ \$20 start hold + \$10 incremental holds past \$18/\$28, ~25% off, \$0.40/min idle fee after 10 min), **EVgo** (PAYG \$0.99 / \$2.99 card start vs. Plus / PlusMax), **Tesla Supercharger** (Non-Tesla Membership \$20 app hold vs. \$40 guest hold), and **ChargePoint / Custom**.
   - Displays side-by-side **With Plan** vs. **Without Plan** estimates, a **"Minimum Funds Required to Start"** badge per stop, and **Total Trip Peak Hold** & same-day cumulative hold estimates.

5. **Seamless Phone-to-Android-Auto Sync & Google Maps Handoff**
   - Toggling **Start / Sync to Car** persists the active trip to Room and immediately updates Android Auto via `StateFlow` + `Screen.invalidate()`.
   - Declares `EvTripCarAppService` under category `androidx.car.app.category.POI` (ensuring seamless Google Maps handoff):
     - **Screen 1 (`TripStopsScreen`)**: `PlaceListMapTemplate` with auto-rendered map pins, arrival/departure SoC, hold summary, Charger Desert indicators, and Refresh / Plan-vs-Guest toggle.
     - **Screen 2 (`StopDetailScreen`)**: `PaneTemplate` showing telemetry, With Plan vs. Without Plan holds/costs, active Charger Desert row, and **"Navigate in Google Maps"** via `CarContext.startCarApp(Intent(CarContext.ACTION_NAVIGATE, Uri.parse("geo:lat,lng")))` wrapped in `try/catch (HostException)`.
   - Includes `CarHardwareEnergyProvider` (`CarHardwareManager.carInfo` `addEnergyLevelListener`) with graceful degradation to manual SoC on unsupported head units.
   - Phone/Desktop Google Maps buttons support both per-stop `google.navigation:q=lat,lng` and full multi-stop `https://www.google.com/maps/dir/?api=1&...` deep links.

---

## Optional API Keys

VoltRoute EV runs immediately out of the box without any API keys using OSRM, Open-Meteo, and the built-in US corridor station catalog.

To enable live NLR `/nearby-route` DCFC lookups or Google Routes API v2:
1. Open the **Sync** tab in the app and paste your key(s) under **Live Data Providers (Optional Keys)** -> **Save & Refresh Data** (stored locally in Preferences DataStore):
   - **NLR Alternative Fuel Stations API Key**: Free key from `https://developer.nlr.gov/signup/` (docs: `https://developer.nlr.gov/docs/transportation/alt-fuel-stations-v1/`).
   - **Google Routes API Key** *(optional drop-in slot)*: Standard Google Cloud Routes API v2 key.
2. Alternatively, set `DEFAULT_NLR_API_KEY` or `DEFAULT_GOOGLE_ROUTES_API_KEY` in `app/build.gradle.kts` `defaultConfig` before building.

---

## Building & Testing via Gradle

### Build the Debug APK
```bash
./gradlew :app:assembleDebug
```
The compiled APK is output to:
```text
app/build/outputs/apk/debug/VoltRouteEV-debug.apk
```

### Run Unit, Room, Android Auto Car App & Adaptive UI Tests
```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
```

*(On low-memory Linux VMs or shared filesystems, append `--no-watch-fs --project-cache-dir="$HOME/.cache/voltroute-gradle"`.)*

---

## Testing with Android SDK Desktop Head Unit (DHU)

1. Install **Android Auto Desktop Head Unit Emulator** from Android Studio SDK Manager (`SDK Tools -> Android Auto Desktop Head Unit Emulator`).
2. Install the debug APK on your Android phone:
   ```bash
   adb install -r app/build/outputs/apk/debug/VoltRouteEV-debug.apk
   ```
3. On the phone, open **Android Auto** settings -> tap **Version** 10 times to enable **Developer Mode** -> tap the overflow menu (`⋮`) -> **Start head unit server**.
4. Forward TCP port 5277 from your computer to the phone over USB:
   ```bash
   adb forward tcp:5277 tcp:5277
   ```
5. Launch the DHU from your Android SDK directory:
   ```bash
   $ANDROID_HOME/extras/google/auto/desktop-head-unit
   ```
6. Plan a trip in **VoltRoute EV** on the phone, enable **Sync to Car**, and open **VoltRoute EV** on the DHU screen to test `PlaceListMapTemplate`, `PaneTemplate`, live trip updates, and Google Maps navigation handoff.

---

## Testing Sideloaded Builds on a Physical Phone & Vehicle

Android Auto hides sideloaded (non-Play Store) apps by default unless **Unknown Sources** is enabled in Android Auto Developer Settings:

1. On your phone, open **Settings -> Connected devices -> Connection preferences -> Android Auto** (or search **Android Auto** in Settings).
2. Scroll to the bottom and tap **Version and permission info** **10 times** until you see *"Allow development settings?"* -> tap **OK**.
3. Tap the three-dot menu (`⋮`) in the top-right corner -> **Developer settings**.
4. Check **Unknown sources** (and optionally set **Application Mode** to **Developer**).
5. Connect your phone to your vehicle (USB or wireless Android Auto). **VoltRoute EV** will appear in the Android Auto app launcher under POI / navigation companions.
