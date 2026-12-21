package com.voltroute.evplanner.core.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.voltroute.evplanner.core.data.db.VoltRouteDatabase
import com.voltroute.evplanner.core.data.network.EvNetworkClient
import com.voltroute.evplanner.core.data.repo.PhotonGeocodingRepository
import com.voltroute.evplanner.core.data.sync.OfflineFirstTripSyncRepository
import com.voltroute.evplanner.core.data.update.GitHubUpdateCheckerRepository
import com.voltroute.evplanner.core.engine.StopSchedulerEngine
import com.voltroute.evplanner.core.model.AddressCandidate
import com.voltroute.evplanner.core.model.AddressGuardrails
import com.voltroute.evplanner.core.model.AddressPrecisionLevel
import com.voltroute.evplanner.core.model.LatLngPoint
import com.voltroute.evplanner.core.model.RouteSummary
import com.voltroute.evplanner.core.model.TripConditions
import com.voltroute.evplanner.core.model.VerifiedLocation
import com.voltroute.evplanner.ui.handoff.MapsHandoffHelper
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class AddressAndUpdateTest {

    private lateinit var db: VoltRouteDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        db = Room.inMemoryDatabaseBuilder(context, VoltRouteDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun photonGeocoding_sendsBiasLimitAndUserAgentAndClassifiesPrecision() = runTest {
        var capturedUrl = ""
        var capturedUserAgent = ""
        val mockEngine = MockEngine { request ->
            capturedUrl = request.url.toString()
            capturedUserAgent = request.headers[HttpHeaders.UserAgent].orEmpty()
            respond(
                content = """
                    {
                      "features": [
                        {
                          "geometry": {"coordinates": [-87.6244, 41.8827]},
                          "properties": {"osm_id": 101, "osm_type": "N", "type": "house", "name": "Millennium Park", "housenumber": "201", "street": "E Randolph St", "city": "Chicago", "county": "Cook County", "state": "Illinois", "postcode": "60602", "country": "United States"}
                        },
                        {
                          "geometry": {"coordinates": [-89.4012, 43.0731]},
                          "properties": {"osm_id": 102, "osm_type": "W", "type": "street", "street": "E Randolph St", "city": "Madison", "state": "Wisconsin", "postcode": "53703", "country": "United States"}
                        },
                        {
                          "geometry": {"coordinates": [-93.2650, 44.9778]},
                          "properties": {"osm_id": 103, "osm_type": "R", "type": "city", "name": "Minneapolis", "city": "Minneapolis", "state": "Minnesota", "country": "United States"}
                        }
                      ]
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }

        val repo = PhotonGeocodingRepository(EvNetworkClient.create(mockEngine))
        val results = repo.searchCandidates(
            query = "201 E Randolph St",
            biasLocation = LatLngPoint(41.88, -87.63),
            limit = 6
        )

        assertTrue(capturedUrl.contains("photon.komoot.io/api"))
        assertTrue(capturedUrl.contains("limit=6"))
        assertTrue(capturedUrl.contains("lat=41.88"))
        assertTrue(capturedUserAgent.contains("VoltRouteEV"))

        assertEquals(3, results.size)
        assertEquals(AddressPrecisionLevel.EXACT_ROOFTOP, results[0].precisionLevel)
        assertEquals(AddressPrecisionLevel.STREET_LEVEL, results[1].precisionLevel)
        assertEquals(AddressPrecisionLevel.CITY_REGION_ONLY, results[2].precisionLevel)

        // Ambiguity check: E Randolph St exists in both Chicago, IL and Madison, WI
        val analysis = AddressGuardrails.analyze("201 E Randolph St, IL 60602", results[0], results)
        assertFalse(analysis.hasHardMismatch)
        assertTrue(analysis.hasAmbiguity)
        assertEquals(1, analysis.ambiguousPeers.size)

        // Mismatch check: typed WI 53703 against Chicago IL 60602 result
        val mismatch = AddressGuardrails.analyze("201 E Randolph St, WI 53703", results[0], results)
        assertTrue(mismatch.zipMismatch)
        assertTrue(mismatch.stateMismatch)
        assertTrue(mismatch.hasHardMismatch)
    }

    @Test
    fun mapsHandoff_usesVerifiedExactCoordinates() {
        val verifiedOrigin = VerifiedLocation(
            displayName = "Origin Rooftop",
            formattedAddress = "201 E Randolph St, Chicago, IL 60602",
            lat = 41.88271,
            lng = -87.62441,
            precisionLevel = AddressPrecisionLevel.EXACT_ROOFTOP
        )
        val verifiedDest = VerifiedLocation(
            displayName = "Dest Rooftop",
            formattedAddress = "100 Main St, Minneapolis, MN 55401",
            lat = 44.98123,
            lng = -93.26111,
            precisionLevel = AddressPrecisionLevel.EXACT_ROOFTOP
        )
        val route = RouteSummary(
            originName = "Chicago, IL",
            destinationName = "Minneapolis, MN",
            origin = LatLngPoint(41.0, -87.0), // Deliberately coarse fallback
            destination = LatLngPoint(44.0, -93.0),
            totalDistanceMiles = 410.0,
            baseDriveDurationMinutes = 370,
            polyline = listOf(verifiedOrigin.toLatLng(), verifiedDest.toLatLng()),
            elevationGainFeet = 800.0,
            providerName = "OSRM",
            verifiedOrigin = verifiedOrigin,
            verifiedDestination = verifiedDest
        )
        val trip = StopSchedulerEngine().planTrip(
            vehicle = SeedCatalog.defaultVehicles.first(),
            conditions = TripConditions(),
            route = route,
            candidateStations = emptyList(),
            networkRules = SeedCatalog.defaultNetworkRules
        )
        val uri = MapsHandoffHelper.buildMultiStopRouteUri(trip).toString()
        assertTrue("Expected exact verified origin coords in $uri", uri.contains("origin=41.88271,-87.62441"))
        assertTrue("Expected exact verified dest coords in $uri", uri.contains("destination=44.98123,-93.26111"))
    }

    @Test
    fun updateChecker_detectsNewerVersionFromGitHubReleaseAndVersionJson() = runTest {
        var authHeaderReceived = ""
        val mockEngine = MockEngine { request ->
            val url = request.url.toString()
            if ("api.github.com" in url) {
                authHeaderReceived = request.headers[HttpHeaders.Authorization].orEmpty()
                respond(
                    content = """
                        {
                          "tag_name": "v2.0.0",
                          "name": "VoltRoute EV v2.0.0",
                          "body": "Major upgrade with Photon address verification & Firestore sync.",
                          "html_url": "https://github.com/Phoenixtro2/voltroute-ev-planner/releases/tag/v2.0.0",
                          "assets": [
                            {"name": "VoltRouteEV-v2.0.0-universal.apk", "browser_download_url": "https://example.test/VoltRouteEV-v2.0.0-universal.apk"},
                            {"name": "version.json", "browser_download_url": "https://example.test/version.json"}
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json")
                )
            } else {
                respond(
                    content = """{"versionName":"2.0.0","versionCode":105,"apkName":"VoltRouteEV-v2.0.0-universal.apk","notes":"Universal release"}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json")
                )
            }
        }

        val checker = GitHubUpdateCheckerRepository(EvNetworkClient.create(mockEngine))
        val result = checker.checkForUpdate(
            repoSlug = "Phoenixtro2/voltroute-ev-planner",
            githubToken = "ghp_testtoken123",
            currentVersionName = "1.1.0",
            currentVersionCode = 2
        )

        assertTrue(result.isSuccess)
        val info = result.getOrThrow()
        assertEquals("Bearer ghp_testtoken123", authHeaderReceived)
        assertTrue(info.isUpdateAvailable)
        assertEquals("2.0.0", info.latestVersionName)
        assertEquals(105, info.latestVersionCode)
        assertEquals("VoltRouteEV-v2.0.0-universal.apk", info.apkFileName)
    }

    @Test
    fun offlineFirstTripSync_recordsPinsSoftDeletesActivatesInCarAndExportsHistory() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val syncRepo = OfflineFirstTripSyncRepository(
            context = context,
            savedTripDao = db.savedTripDao(),
            activeTripDao = db.activeTripDao(),
            appScope = TestScope(),
            deviceNameProvider = { "HP Googlebook 14" },
            versionCodeProvider = { 2 }
        )

        assertEquals("Local Only — Sign in to Sync", syncRepo.accountState.value.statusBadgeLabel)

        val route = RouteSummary(
            originName = "Chicago, IL",
            destinationName = "Minneapolis, MN",
            origin = LatLngPoint(41.8781, -87.6298),
            destination = LatLngPoint(44.9778, -93.2650),
            totalDistanceMiles = 410.0,
            baseDriveDurationMinutes = 370,
            polyline = listOf(LatLngPoint(41.8781, -87.6298), LatLngPoint(44.9778, -93.2650)),
            elevationGainFeet = 800.0,
            providerName = "OSRM"
        )
        val planned = StopSchedulerEngine().planTrip(
            vehicle = SeedCatalog.defaultVehicles.first(),
            conditions = TripConditions(),
            route = route,
            candidateStations = emptyList(),
            networkRules = SeedCatalog.defaultNetworkRules
        )

        val saved = syncRepo.recordTripSearch(planned, notes = "Holiday drive")
        assertEquals(1, syncRepo.visibleTrips.first().size)
        assertEquals("HP Googlebook 14", saved.lastSyncedFromDevice)
        assertEquals(2, saved.appVersionCode)

        // Pin & activate in Android Auto
        syncRepo.togglePin(saved.id)
        syncRepo.activateTripInCar(saved.id)
        val updated = syncRepo.visibleTrips.first().first()
        assertTrue(updated.isPinned)
        assertTrue(updated.isActiveInCar)
        assertTrue(db.activeTripDao().getActiveTrip()?.isSyncedToCar == true)

        // Export & re-import Trip History JSON backup
        val backupJson = syncRepo.exportTripHistoryJson()
        assertTrue(backupJson.contains("Chicago, IL"))

        // Soft-delete propagates tombstone & hides from visible list
        syncRepo.softDeleteTrip(saved.id)
        assertTrue(syncRepo.visibleTrips.first().isEmpty())
        assertTrue(db.savedTripDao().getById(saved.id)?.isDeleted == true)

        // Re-import restores history cleanly
        val imported = syncRepo.importTripHistoryJson(backupJson)
        assertEquals(0, imported) // Tombstone has newer timestamp -> last-write-wins!
    }
}
