package com.voltroute.evplanner.core.data.repo

import com.voltroute.evplanner.core.model.AddressCandidate
import com.voltroute.evplanner.core.model.AddressPrecisionLevel
import com.voltroute.evplanner.core.model.LatLngPoint
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * Abstraction for strict address search & disambiguation.
 * Default provider uses Photon (https://photon.komoot.io/api) with location bias and User-Agent,
 * plus a clean drop-in adapter for Google Places API (New) Autocomplete + Place Details Essentials
 * using UUID session tokens when an optional API key is provided.
 */
interface GeocodingRepository {
    suspend fun searchCandidates(
        query: String,
        biasLocation: LatLngPoint? = null,
        limit: Int = 6,
        googlePlacesApiKey: String = "",
        sessionToken: String = UUID.randomUUID().toString()
    ): List<AddressCandidate>

    suspend fun resolveCandidateDetails(
        candidate: AddressCandidate,
        googlePlacesApiKey: String = "",
        sessionToken: String = ""
    ): AddressCandidate
}

@Serializable
private data class PhotonResponse(
    val features: List<PhotonFeature> = emptyList()
)

@Serializable
private data class PhotonFeature(
    val geometry: PhotonGeometry = PhotonGeometry(),
    val properties: PhotonProperties = PhotonProperties()
)

@Serializable
private data class PhotonGeometry(
    val coordinates: List<Double> = emptyList()
)

@Serializable
private data class PhotonProperties(
    @SerialName("osm_id") val osmId: Long = 0L,
    @SerialName("osm_type") val osmType: String? = null,
    @SerialName("osm_key") val osmKey: String? = null,
    @SerialName("osm_value") val osmValue: String? = null,
    val type: String? = null,
    val name: String? = null,
    val housenumber: String? = null,
    val street: String? = null,
    val city: String? = null,
    val locality: String? = null,
    val county: String? = null,
    val state: String? = null,
    val postcode: String? = null,
    val country: String? = null
)

// Google Places API (New) DTOs for drop-in session-token adapter
@Serializable
private data class GooglePlacesAutocompleteRequest(
    val input: String,
    val sessionToken: String,
    val locationBias: GoogleLocationBias? = null
)

@Serializable
private data class GoogleLocationBias(
    val circle: GoogleCircle
)

@Serializable
private data class GoogleCircle(
    val center: GoogleLatLngDto,
    val radius: Double = 50_000.0
)

@Serializable
private data class GoogleLatLngDto(
    val latitude: Double,
    val longitude: Double
)

@Serializable
private data class GoogleAutocompleteResponse(
    val suggestions: List<GoogleSuggestion> = emptyList()
)

@Serializable
private data class GoogleSuggestion(
    val placePrediction: GooglePlacePrediction? = null
)

@Serializable
private data class GooglePlacePrediction(
    val placeId: String = "",
    val text: GoogleTextValue? = null
)

@Serializable
private data class GoogleTextValue(
    val text: String = ""
)

@Serializable
private data class GooglePlaceDetailsResponse(
    val id: String = "",
    val displayName: GoogleTextValue? = null,
    val formattedAddress: String = "",
    val location: GoogleLatLngDto? = null,
    val addressComponents: List<GoogleAddressComponent> = emptyList()
)

@Serializable
private data class GoogleAddressComponent(
    val longText: String = "",
    val shortText: String = "",
    val types: List<String> = emptyList()
)

class PhotonGeocodingRepository(
    private val httpClient: HttpClient
) : GeocodingRepository {

    companion object {
        const val PHOTON_USER_AGENT = "VoltRouteEV/1.1 (Android EV Trip Planner; github.com/Phoenixtro2/voltroute-ev-planner)"
        private val rooftopOsmTypes = setOf("house", "building", "amenity", "shop", "tourism", "leisure", "office", "craft")
    }

    override suspend fun searchCandidates(
        query: String,
        biasLocation: LatLngPoint?,
        limit: Int,
        googlePlacesApiKey: String,
        sessionToken: String
    ): List<AddressCandidate> {
        val cleaned = query.trim()
        if (cleaned.length < 2) return emptyList()

        // Optional drop-in Google Places API (New) Autocomplete using session token
        if (googlePlacesApiKey.isNotBlank()) {
            val googleHits = runCatching {
                searchGooglePlacesNew(cleaned, biasLocation, googlePlacesApiKey, sessionToken, limit)
            }.getOrNull()
            if (!googleHits.isNullOrEmpty()) return googleHits
        }

        // Default free Photon provider (https://photon.komoot.io/api)
        val photonHits = runCatching {
            val resp: PhotonResponse = httpClient.get("https://photon.komoot.io/api") {
                parameter("q", cleaned)
                parameter("limit", limit.coerceIn(1, 10))
                if (biasLocation != null) {
                    parameter("lat", biasLocation.lat)
                    parameter("lon", biasLocation.lng)
                }
                header("User-Agent", PHOTON_USER_AGENT)
            }.body()

            resp.features.mapIndexedNotNull { idx, feature ->
                val coords = feature.geometry.coordinates
                if (coords.size < 2) return@mapIndexedNotNull null
                val props = feature.properties
                val house = props.housenumber.orEmpty().trim()
                val street = props.street.orEmpty().trim()
                val name = props.name.orEmpty().trim()
                val city = (props.city ?: props.locality).orEmpty().trim()
                val county = props.county.orEmpty().trim()
                val state = props.state.orEmpty().trim()
                val zip = props.postcode.orEmpty().trim()
                val country = props.country.orEmpty().trim()

                val precision = classifyPrecision(
                    houseNumber = house,
                    streetName = street,
                    placeName = name,
                    osmType = props.type,
                    osmKey = props.osmKey
                )

                val placeId = "photon_${props.osmType.orEmpty()}_${props.osmId}_$idx"
                AddressCandidate(
                    id = placeId,
                    placeName = name,
                    houseNumber = house,
                    streetName = street,
                    city = city,
                    county = county,
                    state = state,
                    postalCode = zip,
                    country = country,
                    lat = coords[1],
                    lng = coords[0],
                    precisionLevel = precision,
                    provider = "Photon",
                    providerPlaceId = placeId
                )
            }
        }.getOrNull()

        if (!photonHits.isNullOrEmpty()) return photonHits

        // Graceful offline catalog fallback so verification modal still functions without internet
        return offlineCatalogFallback(cleaned, limit)
    }

    override suspend fun resolveCandidateDetails(
        candidate: AddressCandidate,
        googlePlacesApiKey: String,
        sessionToken: String
    ): AddressCandidate {
        if (candidate.provider != "Google Places" || googlePlacesApiKey.isBlank() || candidate.providerPlaceId.isBlank()) {
            return candidate
        }
        return runCatching {
            val details: GooglePlaceDetailsResponse = httpClient.get(
                "https://places.googleapis.com/v1/places/${candidate.providerPlaceId}"
            ) {
                header("X-Goog-Api-Key", googlePlacesApiKey)
                header("X-Goog-FieldMask", "id,displayName,formattedAddress,location,addressComponents")
                if (sessionToken.isNotBlank()) {
                    parameter("sessionToken", sessionToken)
                }
            }.body()

            fun comp(type: String, short: Boolean = false): String =
                details.addressComponents.firstOrNull { type in it.types }
                    ?.let { if (short) it.shortText else it.longText }
                    .orEmpty()

            val house = comp("street_number")
            val street = comp("route")
            val city = comp("locality").ifBlank { comp("sublocality") }
            val county = comp("administrative_area_level_2")
            val state = comp("administrative_area_level_1", short = true)
            val zip = comp("postal_code")
            val country = comp("country")
            val loc = details.location

            val precision = when {
                house.isNotBlank() || details.displayName?.text?.isNotBlank() == true -> AddressPrecisionLevel.EXACT_ROOFTOP
                street.isNotBlank() -> AddressPrecisionLevel.STREET_LEVEL
                else -> AddressPrecisionLevel.CITY_REGION_ONLY
            }

            candidate.copy(
                placeName = details.displayName?.text.orEmpty(),
                houseNumber = house,
                streetName = street,
                city = city,
                county = county,
                state = state,
                postalCode = zip,
                country = country,
                lat = loc?.latitude ?: candidate.lat,
                lng = loc?.longitude ?: candidate.lng,
                precisionLevel = precision
            )
        }.getOrDefault(candidate)
    }

    private suspend fun searchGooglePlacesNew(
        query: String,
        biasLocation: LatLngPoint?,
        apiKey: String,
        sessionToken: String,
        limit: Int
    ): List<AddressCandidate> {
        val req = GooglePlacesAutocompleteRequest(
            input = query,
            sessionToken = sessionToken,
            locationBias = biasLocation?.let {
                GoogleLocationBias(GoogleCircle(GoogleLatLngDto(it.lat, it.lng)))
            }
        )
        val resp: GoogleAutocompleteResponse = httpClient.post(
            "https://places.googleapis.com/v1/places:autocomplete"
        ) {
            contentType(ContentType.Application.Json)
            header("X-Goog-Api-Key", apiKey)
            setBody(req)
        }.body()

        return resp.suggestions.mapNotNull { it.placePrediction }.take(limit).map { pred ->
            AddressCandidate(
                id = "gplaces_${pred.placeId}",
                placeName = pred.text?.text.orEmpty(),
                lat = biasLocation?.lat ?: 0.0,
                lng = biasLocation?.lng ?: 0.0,
                precisionLevel = AddressPrecisionLevel.STREET_LEVEL,
                provider = "Google Places",
                providerPlaceId = pred.placeId
            )
        }
    }

    private fun classifyPrecision(
        houseNumber: String,
        streetName: String,
        placeName: String,
        osmType: String?,
        osmKey: String?
    ): AddressPrecisionLevel {
        val typeLower = osmType.orEmpty().lowercase()
        val keyLower = osmKey.orEmpty().lowercase()
        return when {
            houseNumber.isNotBlank() -> AddressPrecisionLevel.EXACT_ROOFTOP
            typeLower in rooftopOsmTypes || keyLower in rooftopOsmTypes -> AddressPrecisionLevel.EXACT_ROOFTOP
            streetName.isNotBlank() -> AddressPrecisionLevel.STREET_LEVEL
            placeName.isNotBlank() && typeLower !in setOf("city", "town", "village", "state", "county", "country", "district") ->
                AddressPrecisionLevel.EXACT_ROOFTOP
            else -> AddressPrecisionLevel.CITY_REGION_ONLY
        }
    }

    private fun offlineCatalogFallback(query: String, limit: Int): List<AddressCandidate> {
        val q = query.lowercase()
        val matches = CorridorStationCatalog.knownCities.entries.filter { (key, value) ->
            key.contains(q) || value.first.lowercase().contains(q) || q.contains(key)
        }.take(limit)

        return matches.mapIndexed { idx, (_, pair) ->
            val parts = pair.first.split(",").map { it.trim() }
            val city = parts.getOrNull(0).orEmpty()
            val state = parts.getOrNull(1).orEmpty()
            AddressCandidate(
                id = "offline_city_${city.lowercase()}_$idx",
                placeName = pair.first,
                city = city,
                state = state,
                country = "United States",
                lat = pair.second.lat,
                lng = pair.second.lng,
                precisionLevel = AddressPrecisionLevel.CITY_REGION_ONLY,
                provider = "Offline Catalog",
                providerPlaceId = "offline_${city.lowercase()}"
            )
        }
    }
}
