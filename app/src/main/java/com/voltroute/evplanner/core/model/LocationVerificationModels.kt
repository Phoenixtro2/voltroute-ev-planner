package com.voltroute.evplanner.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AddressPrecisionLevel(val label: String) {
    EXACT_ROOFTOP("Exact Address / Rooftop"),
    STREET_LEVEL("Street Level — Missing House Number"),
    CITY_REGION_ONLY("City/Region Center Only")
}

@Serializable
data class VerifiedLocation(
    val displayName: String,
    val formattedAddress: String,
    val street: String = "",
    val city: String = "",
    val county: String = "",
    val state: String = "",
    val postalCode: String = "",
    val country: String = "",
    val lat: Double,
    val lng: Double,
    val precisionLevel: AddressPrecisionLevel,
    val providerPlaceId: String = "",
    val verifiedAtEpochMs: Long = 0L
) {
    fun toLatLng(): LatLngPoint = LatLngPoint(lat, lng)

    fun shortCityState(): String = when {
        city.isNotBlank() && state.isNotBlank() -> "$city, $state"
        displayName.isNotBlank() -> displayName
        else -> formattedAddress
    }
}

@Serializable
data class AddressCandidate(
    val id: String,
    val placeName: String = "",
    val houseNumber: String = "",
    val streetName: String = "",
    val city: String = "",
    val county: String = "",
    val state: String = "",
    val postalCode: String = "",
    val country: String = "",
    val lat: Double,
    val lng: Double,
    val precisionLevel: AddressPrecisionLevel,
    val provider: String = "Photon",
    val providerPlaceId: String = ""
) {
    val streetLine: String
        get() = listOf(houseNumber, streetName).filter { it.isNotBlank() }.joinToString(" ").trim()

    val primaryLabel: String
        get() = when {
            placeName.isNotBlank() -> placeName
            streetLine.isNotBlank() -> streetLine
            city.isNotBlank() -> listOf(city, state).filter { it.isNotBlank() }.joinToString(", ")
            else -> "${"%.4f".format(lat)}, ${"%.4f".format(lng)}"
        }

    val formattedAddress: String
        get() = listOf(
            placeName.takeIf { it.isNotBlank() && !it.equals(streetLine, ignoreCase = true) },
            streetLine.takeIf { it.isNotBlank() },
            city.takeIf { it.isNotBlank() },
            listOf(state, postalCode).filter { it.isNotBlank() }.joinToString(" ").takeIf { it.isNotBlank() },
            country.takeIf { it.isNotBlank() }
        ).filterNotNull().joinToString(", ")

    fun toVerifiedLocation(
        finalLat: Double = lat,
        finalLng: Double = lng,
        verifiedAtEpochMs: Long = System.currentTimeMillis()
    ): VerifiedLocation {
        return VerifiedLocation(
            displayName = primaryLabel,
            formattedAddress = formattedAddress.ifBlank { primaryLabel },
            street = streetLine,
            city = city,
            county = county,
            state = state,
            postalCode = postalCode,
            country = country,
            lat = finalLat,
            lng = finalLng,
            precisionLevel = precisionLevel,
            providerPlaceId = providerPlaceId.ifBlank { id },
            verifiedAtEpochMs = verifiedAtEpochMs
        )
    }
}

data class AddressMismatchAnalysis(
    val typedZip: String? = null,
    val resultZip: String? = null,
    val zipMismatch: Boolean = false,
    val typedStateCode: String? = null,
    val resultStateCode: String? = null,
    val stateMismatch: Boolean = false,
    val ambiguousPeers: List<AddressCandidate> = emptyList()
) {
    val hasHardMismatch: Boolean get() = zipMismatch || stateMismatch
    val hasAmbiguity: Boolean get() = ambiguousPeers.isNotEmpty()
}

object AddressGuardrails {

    private val usStateMap: Map<String, String> = mapOf(
        "AL" to "ALABAMA", "AK" to "ALASKA", "AZ" to "ARIZONA", "AR" to "ARKANSAS",
        "CA" to "CALIFORNIA", "CO" to "COLORADO", "CT" to "CONNECTICUT", "DE" to "DELAWARE",
        "FL" to "FLORIDA", "GA" to "GEORGIA", "HI" to "HAWAII", "ID" to "IDAHO",
        "IL" to "ILLINOIS", "IN" to "INDIANA", "IA" to "IOWA", "KS" to "KANSAS",
        "KY" to "KENTUCKY", "LA" to "LOUISIANA", "ME" to "MAINE", "MD" to "MARYLAND",
        "MA" to "MASSACHUSETTS", "MI" to "MICHIGAN", "MN" to "MINNESOTA", "MS" to "MISSISSIPPI",
        "MO" to "MISSOURI", "MT" to "MONTANA", "NE" to "NEBRASKA", "NV" to "NEVADA",
        "NH" to "NEW HAMPSHIRE", "NJ" to "NEW JERSEY", "NM" to "NEW MEXICO", "NY" to "NEW YORK",
        "NC" to "NORTH CAROLINA", "ND" to "NORTH DAKOTA", "OH" to "OHIO", "OK" to "OKLAHOMA",
        "OR" to "OREGON", "PA" to "PENNSYLVANIA", "RI" to "RHODE ISLAND", "SC" to "SOUTH CAROLINA",
        "SD" to "SOUTH DAKOTA", "TN" to "TENNESSEE", "TX" to "TEXAS", "UT" to "UTAH",
        "VT" to "VERMONT", "VA" to "VIRGINIA", "WA" to "WASHINGTON", "WV" to "WEST VIRGINIA",
        "WI" to "WISCONSIN", "WY" to "WYOMING", "DC" to "DISTRICT OF COLUMBIA"
    )
    private val fullNameToCode: Map<String, String> = usStateMap.entries.associate { (k, v) -> v to k }
    private val zipRegex = Regex("""\b(\d{5})(?:-\d{4})?\b""")
    // Match 2-letter state code after comma or whitespace at token boundary (avoiding common street suffixes like ST, DR, RD, LN, CT, NE)
    private val ambiguousStreetTokens = setOf("ST", "DR", "RD", "LN", "AV", "PL", "CT", "NE", "NW", "SE", "SW", "IN", "OR", "ME", "HI", "OK", "AL", "LA", "DE", "OH", "PA")
    private val stateAfterCommaRegex = Regex(""",\s*([A-Za-z]{2})\b""")
    private val trailingStateRegex = Regex("""\b([A-Z]{2})(?:\s+\d{5})?\s*$""")

    fun normalizeStateToCode(raw: String): String? {
        val trimmed = raw.trim().uppercase()
        if (trimmed.isEmpty()) return null
        if (usStateMap.containsKey(trimmed)) return trimmed
        return fullNameToCode[trimmed]
    }

    fun analyze(
        rawQuery: String,
        selected: AddressCandidate,
        allCandidates: List<AddressCandidate>
    ): AddressMismatchAnalysis {
        val trimmedQuery = rawQuery.trim()
        val typedZip = zipRegex.find(trimmedQuery)?.groupValues?.getOrNull(1)
        val resultZip5 = selected.postalCode.trim().take(5).takeIf { it.length == 5 && it.all(Char::isDigit) }
        val zipMismatch = typedZip != null && (resultZip5 == null || typedZip != resultZip5)

        val commaState = stateAfterCommaRegex.find(trimmedQuery)?.groupValues?.getOrNull(1)?.uppercase()
            ?.takeIf { usStateMap.containsKey(it) }
        val endState = trailingStateRegex.find(trimmedQuery)?.groupValues?.getOrNull(1)
            ?.takeIf { usStateMap.containsKey(it) && (commaState != null || it !in ambiguousStreetTokens || trimmedQuery.endsWith(" $it")) }
        val typedStateCode = commaState ?: endState
        val resultStateCode = normalizeStateToCode(selected.state)
        val stateMismatch = typedStateCode != null && (resultStateCode == null || typedStateCode != resultStateCode)

        // Flag ambiguity if other candidates share the same street or primary name in a different city/state
        val selectedKey = (selected.streetName.ifBlank { selected.placeName }).trim().lowercase()
        val ambiguousPeers = if (selectedKey.length >= 3) {
            allCandidates.filter { peer ->
                peer.id != selected.id &&
                    (peer.streetName.ifBlank { peer.placeName }).trim().lowercase() == selectedKey &&
                    (!peer.city.equals(selected.city, ignoreCase = true) ||
                        !peer.state.equals(selected.state, ignoreCase = true))
            }
        } else {
            emptyList()
        }

        return AddressMismatchAnalysis(
            typedZip = typedZip,
            resultZip = resultZip5 ?: selected.postalCode.ifBlank { null },
            zipMismatch = zipMismatch,
            typedStateCode = typedStateCode,
            resultStateCode = resultStateCode,
            stateMismatch = stateMismatch,
            ambiguousPeers = ambiguousPeers
        )
    }

    fun compassBearingLabel(degrees: Double): String {
        val dirs = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val idx = (((degrees % 360.0) + 360.0 + 22.5) / 45.0).toInt() % 8
        return dirs[idx]
    }
}
