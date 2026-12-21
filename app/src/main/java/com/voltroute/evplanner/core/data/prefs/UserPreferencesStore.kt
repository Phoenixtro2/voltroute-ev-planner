package com.voltroute.evplanner.core.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.voltroute.evplanner.BuildConfig
import com.voltroute.evplanner.core.data.SeedCatalog
import com.voltroute.evplanner.core.model.CargoLoad
import com.voltroute.evplanner.core.model.HvacMode
import com.voltroute.evplanner.core.model.LatLngPoint
import com.voltroute.evplanner.core.model.TripConditions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.voltRouteDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "voltroute_user_prefs"
)

data class UserPreferences(
    val selectedVehicleId: String = SeedCatalog.DEFAULT_VEHICLE_ID,
    val originQuery: String = "Chicago, IL",
    val destinationQuery: String = "Minneapolis, MN",
    val conditions: TripConditions = TripConditions(),
    val nlrApiKey: String = BuildConfig.DEFAULT_NLR_API_KEY,
    val googleRoutesApiKey: String = BuildConfig.DEFAULT_GOOGLE_ROUTES_API_KEY,
    val googlePlacesApiKey: String = BuildConfig.DEFAULT_GOOGLE_PLACES_API_KEY,
    val githubRepoSlug: String = BuildConfig.DEFAULT_GITHUB_REPO,
    val githubToken: String = "",
    val lastUpdateCheckEpochMs: Long = 0L,
    val dismissedUpdateTag: String = "",
    val lastKnownBiasLocation: LatLngPoint? = null,
    val preferPlanPricing: Boolean = true,
    val paneSplitFraction: Float = 0.44f
)

interface UserPreferencesRepository {
    val preferences: Flow<UserPreferences>
    suspend fun updateSelectedVehicle(vehicleId: String)
    suspend fun updateRouteEndpoints(origin: String, destination: String)
    suspend fun updateConditions(conditions: TripConditions)
    suspend fun updateApiKeys(nlrApiKey: String, googleRoutesApiKey: String, googlePlacesApiKey: String = "")
    suspend fun updateGitHubUpdateConfig(repoSlug: String, tokenPlaintext: String)
    suspend fun recordUpdateCheck(epochMs: Long)
    suspend fun dismissUpdateTag(tag: String)
    suspend fun updateBiasLocation(point: LatLngPoint)
    suspend fun updatePreferPlanPricing(preferPlan: Boolean)
    suspend fun updatePaneSplitFraction(fraction: Float)
}

class DataStoreUserPreferencesRepository(
    private val dataStore: DataStore<Preferences>
) : UserPreferencesRepository {

    constructor(context: Context) : this(context.voltRouteDataStore)

    private object Keys {
        val SELECTED_VEHICLE_ID = stringPreferencesKey("selected_vehicle_id")
        val ORIGIN_QUERY = stringPreferencesKey("origin_query")
        val DESTINATION_QUERY = stringPreferencesKey("destination_query")
        val START_SOC = intPreferencesKey("start_soc_percent")
        val MIN_BUFFER = intPreferencesKey("min_arrival_buffer_percent")
        val HIGHWAY_SPEED = intPreferencesKey("highway_speed_mph")
        val HVAC_MODE = stringPreferencesKey("hvac_mode")
        val CARGO_LOAD = stringPreferencesKey("cargo_load")
        val AMBIENT_TEMP_F = floatPreferencesKey("ambient_temp_f")
        val HEADWIND_MPH = floatPreferencesKey("headwind_mph")
        val USE_LIVE_WEATHER = booleanPreferencesKey("use_live_weather")
        val HAS_NACS_ADAPTER = booleanPreferencesKey("has_nacs_adapter")
        val NLR_API_KEY = stringPreferencesKey("nlr_api_key")
        val GOOGLE_ROUTES_API_KEY = stringPreferencesKey("google_routes_api_key")
        val GOOGLE_PLACES_API_KEY = stringPreferencesKey("google_places_api_key")
        val GITHUB_REPO_SLUG = stringPreferencesKey("github_repo_slug")
        val GITHUB_TOKEN_ENC = stringPreferencesKey("github_token_encrypted")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val DISMISSED_UPDATE_TAG = stringPreferencesKey("dismissed_update_tag")
        val BIAS_LAT = doublePreferencesKey("bias_lat")
        val BIAS_LNG = doublePreferencesKey("bias_lng")
        val PREFER_PLAN_PRICING = booleanPreferencesKey("prefer_plan_pricing")
        val PANE_SPLIT_FRACTION = floatPreferencesKey("pane_split_fraction")
    }

    override val preferences: Flow<UserPreferences> = dataStore.data.map { prefs ->
        val hvac = runCatching {
            HvacMode.valueOf(prefs[Keys.HVAC_MODE] ?: HvacMode.OFF.name)
        }.getOrDefault(HvacMode.OFF)
        val cargo = runCatching {
            CargoLoad.valueOf(prefs[Keys.CARGO_LOAD] ?: CargoLoad.NONE.name)
        }.getOrDefault(CargoLoad.NONE)
        val biasLat = prefs[Keys.BIAS_LAT]
        val biasLng = prefs[Keys.BIAS_LNG]

        UserPreferences(
            selectedVehicleId = prefs[Keys.SELECTED_VEHICLE_ID] ?: SeedCatalog.DEFAULT_VEHICLE_ID,
            originQuery = prefs[Keys.ORIGIN_QUERY] ?: "Chicago, IL",
            destinationQuery = prefs[Keys.DESTINATION_QUERY] ?: "Minneapolis, MN",
            conditions = TripConditions(
                startSocPercent = prefs[Keys.START_SOC] ?: 90,
                minArrivalBufferPercent = prefs[Keys.MIN_BUFFER] ?: 15,
                highwaySpeedMph = prefs[Keys.HIGHWAY_SPEED] ?: 70,
                hvacMode = hvac,
                ambientTempF = (prefs[Keys.AMBIENT_TEMP_F] ?: 68f).toDouble(),
                headwindMph = (prefs[Keys.HEADWIND_MPH] ?: 0f).toDouble(),
                cargoLoad = cargo,
                useLiveWeather = prefs[Keys.USE_LIVE_WEATHER] ?: true,
                hasNacsAdapter = prefs[Keys.HAS_NACS_ADAPTER] ?: false
            ),
            nlrApiKey = prefs[Keys.NLR_API_KEY] ?: BuildConfig.DEFAULT_NLR_API_KEY,
            googleRoutesApiKey = prefs[Keys.GOOGLE_ROUTES_API_KEY] ?: BuildConfig.DEFAULT_GOOGLE_ROUTES_API_KEY,
            googlePlacesApiKey = prefs[Keys.GOOGLE_PLACES_API_KEY] ?: BuildConfig.DEFAULT_GOOGLE_PLACES_API_KEY,
            githubRepoSlug = prefs[Keys.GITHUB_REPO_SLUG]?.ifBlank { BuildConfig.DEFAULT_GITHUB_REPO }
                ?: BuildConfig.DEFAULT_GITHUB_REPO,
            githubToken = EncryptedSecretStore.decrypt(prefs[Keys.GITHUB_TOKEN_ENC].orEmpty()),
            lastUpdateCheckEpochMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L,
            dismissedUpdateTag = prefs[Keys.DISMISSED_UPDATE_TAG].orEmpty(),
            lastKnownBiasLocation = if (biasLat != null && biasLng != null) LatLngPoint(biasLat, biasLng) else null,
            preferPlanPricing = prefs[Keys.PREFER_PLAN_PRICING] ?: true,
            paneSplitFraction = (prefs[Keys.PANE_SPLIT_FRACTION] ?: 0.44f).coerceIn(0.30f, 0.65f)
        )
    }

    override suspend fun updateSelectedVehicle(vehicleId: String) {
        dataStore.edit { it[Keys.SELECTED_VEHICLE_ID] = vehicleId }
    }

    override suspend fun updateRouteEndpoints(origin: String, destination: String) {
        dataStore.edit {
            it[Keys.ORIGIN_QUERY] = origin
            it[Keys.DESTINATION_QUERY] = destination
        }
    }

    override suspend fun updateConditions(conditions: TripConditions) {
        dataStore.edit {
            it[Keys.START_SOC] = conditions.startSocPercent
            it[Keys.MIN_BUFFER] = conditions.minArrivalBufferPercent
            it[Keys.HIGHWAY_SPEED] = conditions.highwaySpeedMph
            it[Keys.HVAC_MODE] = conditions.hvacMode.name
            it[Keys.CARGO_LOAD] = conditions.cargoLoad.name
            it[Keys.AMBIENT_TEMP_F] = conditions.ambientTempF.toFloat()
            it[Keys.HEADWIND_MPH] = conditions.headwindMph.toFloat()
            it[Keys.USE_LIVE_WEATHER] = conditions.useLiveWeather
            it[Keys.HAS_NACS_ADAPTER] = conditions.hasNacsAdapter
        }
    }

    override suspend fun updateApiKeys(nlrApiKey: String, googleRoutesApiKey: String, googlePlacesApiKey: String) {
        dataStore.edit {
            it[Keys.NLR_API_KEY] = nlrApiKey.trim()
            it[Keys.GOOGLE_ROUTES_API_KEY] = googleRoutesApiKey.trim()
            it[Keys.GOOGLE_PLACES_API_KEY] = googlePlacesApiKey.trim()
        }
    }

    override suspend fun updateGitHubUpdateConfig(repoSlug: String, tokenPlaintext: String) {
        dataStore.edit {
            it[Keys.GITHUB_REPO_SLUG] = repoSlug.trim().ifBlank { BuildConfig.DEFAULT_GITHUB_REPO }
            it[Keys.GITHUB_TOKEN_ENC] = EncryptedSecretStore.encrypt(tokenPlaintext.trim())
        }
    }

    override suspend fun recordUpdateCheck(epochMs: Long) {
        dataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = epochMs }
    }

    override suspend fun dismissUpdateTag(tag: String) {
        dataStore.edit { it[Keys.DISMISSED_UPDATE_TAG] = tag }
    }

    override suspend fun updateBiasLocation(point: LatLngPoint) {
        dataStore.edit {
            it[Keys.BIAS_LAT] = point.lat
            it[Keys.BIAS_LNG] = point.lng
        }
    }

    override suspend fun updatePreferPlanPricing(preferPlan: Boolean) {
        dataStore.edit { it[Keys.PREFER_PLAN_PRICING] = preferPlan }
    }

    override suspend fun updatePaneSplitFraction(fraction: Float) {
        dataStore.edit { it[Keys.PANE_SPLIT_FRACTION] = fraction.coerceIn(0.30f, 0.65f) }
    }
}
