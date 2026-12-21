package com.voltroute.evplanner.core.data.sync

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.PersistentCacheSettings
import com.voltroute.evplanner.BuildConfig
import com.voltroute.evplanner.core.data.db.ActiveTripDao
import com.voltroute.evplanner.core.data.db.ActiveTripEntity
import com.voltroute.evplanner.core.data.db.SavedTripDao
import com.voltroute.evplanner.core.data.db.SavedTripEntity
import com.voltroute.evplanner.core.model.PlannedTrip
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
enum class TripSyncStatus(val label: String) {
    SYNCED("Synced"),
    PENDING_UPLOAD("Pending Upload"),
    OFFLINE("Offline"),
    LOCAL_ONLY("Local Only")
}

@Serializable
data class SavedTripItem(
    val id: String,
    val trip: PlannedTrip,
    val notes: String = "",
    val isPinned: Boolean = false,
    val isDeleted: Boolean = false,
    val isActiveInCar: Boolean = false,
    val syncStatus: TripSyncStatus = TripSyncStatus.LOCAL_ONLY,
    val updatedAtEpochMs: Long = 0L,
    val lastSyncedFromDevice: String = "",
    val appVersionCode: Int = BuildConfig.VERSION_CODE
)

data class SyncAccountState(
    val isFirebaseConfigured: Boolean = false,
    val isSignedIn: Boolean = false,
    val uid: String? = null,
    val displayName: String? = null,
    val email: String? = null
) {
    val statusBadgeLabel: String
        get() = when {
            !isFirebaseConfigured -> "Local Only — Sign in to Sync"
            !isSignedIn -> "Local Only — Sign in to Sync"
            else -> "Cloud Sync: ${displayName ?: email ?: "Signed In"}"
        }
}

data class SyncOutcome(
    val uploadedCount: Int = 0,
    val pulledCount: Int = 0,
    val statusMessage: String = ""
)

@Serializable
private data class TripHistoryBackupBundle(
    val exportedAtEpochMs: Long,
    val appVersionName: String,
    val appVersionCode: Int,
    val trips: List<SavedTripItem>
)

/**
 * Offline-first cross-device trip history & sync abstraction.
 * Room is always the immediate source of truth; Firestore (/users/{uid}/trips/{tripId})
 * reconciles changes via last-write-wins (updatedAtEpochMs), soft-delete tombstones,
 * foreground snapshot listener, and WorkManager background sync.
 */
interface TripSyncRepository {
    val accountState: StateFlow<SyncAccountState>
    val visibleTrips: Flow<List<SavedTripItem>>

    suspend fun recordTripSearch(trip: PlannedTrip, notes: String = ""): SavedTripItem
    suspend fun updateTripNotes(tripId: String, notes: String)
    suspend fun togglePin(tripId: String)
    suspend fun softDeleteTrip(tripId: String)
    suspend fun activateTripInCar(tripId: String): PlannedTrip?
    suspend fun syncNow(): SyncOutcome
    fun startForegroundListener()
    fun stopForegroundListener()
    suspend fun signInWithGoogleIdToken(idToken: String): Result<SyncAccountState>
    suspend fun signOut()
    suspend fun exportTripHistoryJson(): String
    suspend fun importTripHistoryJson(rawJson: String): Int
}

class OfflineFirstTripSyncRepository(
    private val context: Context,
    private val savedTripDao: SavedTripDao,
    private val activeTripDao: ActiveTripDao,
    private val appScope: CoroutineScope,
    private val deviceNameProvider: () -> String = { currentDeviceLabel() },
    private val versionCodeProvider: () -> Int = { BuildConfig.VERSION_CODE }
) : TripSyncRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val _accountState = MutableStateFlow(readAccountState())
    override val accountState: StateFlow<SyncAccountState> = _accountState.asStateFlow()

    private var snapshotListener: ListenerRegistration? = null
    private var firestoreConfigured = false

    override val visibleTrips: Flow<List<SavedTripItem>> = savedTripDao.observeVisibleTrips().map { list ->
        list.mapNotNull { entity -> entity.toSavedTripItemOrNull() }
    }

    override suspend fun recordTripSearch(trip: PlannedTrip, notes: String): SavedTripItem {
        val now = System.currentTimeMillis()
        val device = deviceNameProvider()
        val versionCode = versionCodeProvider()
        val stableId = if (trip.id.isNotBlank() && trip.id != "active_trip") {
            trip.id
        } else {
            "trip_${UUID.randomUUID().toString().take(12)}"
        }
        val stampedTrip = trip.copy(id = stableId, updatedAtEpochMs = now)
        val syncStatus = initialSyncStatusForCurrentAccount()

        val entity = SavedTripEntity(
            id = stableId,
            originName = stampedTrip.route.originName.take(200),
            destinationName = stampedTrip.route.destinationName.take(200),
            vehicleId = stampedTrip.vehicle.id.take(128),
            notes = notes.trim(),
            isPinned = false,
            isDeleted = false,
            isActiveInCar = stampedTrip.isSyncedToCar,
            syncStatus = syncStatus.name,
            updatedAtEpochMs = now,
            lastSyncedFromDevice = device,
            appVersionCode = versionCode,
            payloadJson = json.encodeToString(stampedTrip)
        )
        savedTripDao.upsert(entity)
        scheduleBackgroundSyncIfSignedIn()
        return entity.toSavedTripItemOrNull()!!
    }

    override suspend fun updateTripNotes(tripId: String, notes: String) {
        val existing = savedTripDao.getById(tripId) ?: return
        val now = maxOf(System.currentTimeMillis(), existing.updatedAtEpochMs + 1)
        savedTripDao.upsert(
            existing.copy(
                notes = notes.trim(),
                updatedAtEpochMs = now,
                syncStatus = initialSyncStatusForCurrentAccount().name,
                lastSyncedFromDevice = deviceNameProvider(),
                appVersionCode = versionCodeProvider()
            )
        )
        scheduleBackgroundSyncIfSignedIn()
    }

    override suspend fun togglePin(tripId: String) {
        val existing = savedTripDao.getById(tripId) ?: return
        val now = maxOf(System.currentTimeMillis(), existing.updatedAtEpochMs + 1)
        savedTripDao.updatePinned(
            id = tripId,
            pinned = !existing.isPinned,
            updatedAt = now,
            syncStatus = initialSyncStatusForCurrentAccount().name,
            device = deviceNameProvider(),
            versionCode = versionCodeProvider()
        )
        scheduleBackgroundSyncIfSignedIn()
    }

    override suspend fun softDeleteTrip(tripId: String) {
        val existing = savedTripDao.getById(tripId) ?: return
        val now = maxOf(System.currentTimeMillis(), existing.updatedAtEpochMs + 1)
        savedTripDao.softDelete(
            id = tripId,
            updatedAt = now,
            syncStatus = initialSyncStatusForCurrentAccount().name,
            device = deviceNameProvider(),
            versionCode = versionCodeProvider()
        )
        scheduleBackgroundSyncIfSignedIn()
    }

    override suspend fun activateTripInCar(tripId: String): PlannedTrip? {
        val entity = savedTripDao.getById(tripId) ?: return null
        val item = entity.toSavedTripItemOrNull() ?: return null
        val now = System.currentTimeMillis()
        val syncedTrip = item.trip.copy(isSyncedToCar = true, updatedAtEpochMs = now)

        savedTripDao.clearAllActiveInCar()
        savedTripDao.setActiveInCar(id = tripId, active = true, updatedAt = now)
        activeTripDao.upsert(ActiveTripEntity.fromModel(syncedTrip))
        return syncedTrip
    }

    override suspend fun syncNow(): SyncOutcome {
        val account = readAccountState().also { _accountState.value = it }
        val uid = account.uid
        if (!account.isFirebaseConfigured || !account.isSignedIn || uid.isNullOrBlank()) {
            return SyncOutcome(statusMessage = "Local Only — Sign in to Sync")
        }

        val firestore = getFirestoreOrNull() ?: return SyncOutcome(statusMessage = "Firestore unavailable")
        val collection = firestore.collection("users").document(uid).collection("trips")

        var uploaded = 0
        var pulled = 0

        // 1. Push pending local edits & soft-delete tombstones
        val pending = savedTripDao.getPendingUpload()
        for (entity in pending) {
            runCatching {
                val docMap = buildFirestoreDocument(entity)
                collection.document(entity.id).set(docMap).await()
                savedTripDao.updateSyncStatus(entity.id, TripSyncStatus.SYNCED.name)
                uploaded++
            }.onFailure {
                savedTripDao.updateSyncStatus(entity.id, TripSyncStatus.OFFLINE.name)
            }
        }

        // 2. Pull remote trips and reconcile with last-write-wins (updatedAtEpochMs)
        runCatching {
            val snapshot = collection.get().await()
            val localMap = savedTripDao.getAllIncludingDeleted().associateBy { it.id }
            for (doc in snapshot.documents) {
                val remoteEntity = parseFirestoreDocument(doc.id, doc.data) ?: continue
                val local = localMap[remoteEntity.id]
                if (local == null || remoteEntity.updatedAtEpochMs > local.updatedAtEpochMs) {
                    savedTripDao.upsert(
                        remoteEntity.copy(
                            isActiveInCar = local?.isActiveInCar == true && !remoteEntity.isDeleted
                        )
                    )
                    pulled++
                }
            }
        }

        return SyncOutcome(
            uploadedCount = uploaded,
            pulledCount = pulled,
            statusMessage = "Synced ($uploaded up, $pulled down)"
        )
    }

    override fun startForegroundListener() {
        stopForegroundListener()
        val account = readAccountState().also { _accountState.value = it }
        val uid = account.uid ?: return
        if (!account.isFirebaseConfigured || !account.isSignedIn) return

        val firestore = getFirestoreOrNull() ?: return
        snapshotListener = firestore.collection("users")
            .document(uid)
            .collection("trips")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                appScope.launch(Dispatchers.IO) {
                    val localMap = savedTripDao.getAllIncludingDeleted().associateBy { it.id }
                    snapshot.documents.forEach { doc ->
                        val remote = parseFirestoreDocument(doc.id, doc.data) ?: return@forEach
                        val local = localMap[remote.id]
                        if (local == null || remote.updatedAtEpochMs > local.updatedAtEpochMs) {
                            savedTripDao.upsert(
                                remote.copy(
                                    isActiveInCar = local?.isActiveInCar == true && !remote.isDeleted
                                )
                            )
                        }
                    }
                }
            }
    }

    override fun stopForegroundListener() {
        snapshotListener?.remove()
        snapshotListener = null
    }

    override suspend fun signInWithGoogleIdToken(idToken: String): Result<SyncAccountState> {
        if (!isFirebaseInitialized()) {
            return Result.failure(IllegalStateException("Add app/google-services.json to enable Firebase Sign-In"))
        }
        return runCatching {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            FirebaseAuth.getInstance().signInWithCredential(credential).await()
            val updated = readAccountState()
            _accountState.value = updated
            startForegroundListener()
            syncNow()
            updated
        }
    }

    override suspend fun signOut() {
        stopForegroundListener()
        if (isFirebaseInitialized()) {
            runCatching { FirebaseAuth.getInstance().signOut() }
        }
        _accountState.value = readAccountState()
    }

    override suspend fun exportTripHistoryJson(): String {
        val visible = savedTripDao.getAllIncludingDeleted()
            .filter { !it.isDeleted }
            .mapNotNull { it.toSavedTripItemOrNull() }
        val bundle = TripHistoryBackupBundle(
            exportedAtEpochMs = System.currentTimeMillis(),
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = versionCodeProvider(),
            trips = visible
        )
        return json.encodeToString(bundle)
    }

    override suspend fun importTripHistoryJson(rawJson: String): Int {
        // Accept either a TripHistoryBackupBundle or a single PlannedTrip snapshot
        val importedItems: List<SavedTripItem> = runCatching {
            json.decodeFromString<TripHistoryBackupBundle>(rawJson).trips
        }.getOrElse {
            val single = json.decodeFromString<PlannedTrip>(rawJson)
            listOf(
                SavedTripItem(
                    id = single.id.takeIf { it.isNotBlank() && it != "active_trip" }
                        ?: "trip_${UUID.randomUUID().toString().take(10)}",
                    trip = single,
                    updatedAtEpochMs = single.updatedAtEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    lastSyncedFromDevice = deviceNameProvider(),
                    appVersionCode = versionCodeProvider()
                )
            )
        }

        val localMap = savedTripDao.getAllIncludingDeleted().associateBy { it.id }
        var mergedCount = 0
        for (item in importedItems) {
            val existing = localMap[item.id]
            val incomingUpdated = item.updatedAtEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis()
            if (existing == null || incomingUpdated >= existing.updatedAtEpochMs) {
                savedTripDao.upsert(
                    SavedTripEntity(
                        id = item.id,
                        originName = item.trip.route.originName.take(200),
                        destinationName = item.trip.route.destinationName.take(200),
                        vehicleId = item.trip.vehicle.id.take(128),
                        notes = item.notes,
                        isPinned = item.isPinned,
                        isDeleted = item.isDeleted,
                        isActiveInCar = false,
                        syncStatus = initialSyncStatusForCurrentAccount().name,
                        updatedAtEpochMs = incomingUpdated,
                        lastSyncedFromDevice = item.lastSyncedFromDevice.ifBlank { deviceNameProvider() },
                        appVersionCode = item.appVersionCode.coerceAtLeast(1),
                        payloadJson = json.encodeToString(item.trip)
                    )
                )
                mergedCount++
            }
        }
        if (mergedCount > 0) scheduleBackgroundSyncIfSignedIn()
        return mergedCount
    }

    private fun initialSyncStatusForCurrentAccount(): TripSyncStatus {
        val acc = _accountState.value
        return if (acc.isFirebaseConfigured && acc.isSignedIn) {
            TripSyncStatus.PENDING_UPLOAD
        } else {
            TripSyncStatus.LOCAL_ONLY
        }
    }

    private fun scheduleBackgroundSyncIfSignedIn() {
        val acc = _accountState.value
        if (!acc.isFirebaseConfigured || !acc.isSignedIn) return
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val work = OneTimeWorkRequestBuilder<TripSyncWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                TripSyncWorker.UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                work
            )
        }
    }

    private fun isFirebaseInitialized(): Boolean {
        return runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
    }

    private fun readAccountState(): SyncAccountState {
        if (!isFirebaseInitialized()) {
            return SyncAccountState(isFirebaseConfigured = false, isSignedIn = false)
        }
        return runCatching {
            val user = FirebaseAuth.getInstance().currentUser
            SyncAccountState(
                isFirebaseConfigured = true,
                isSignedIn = user != null,
                uid = user?.uid,
                displayName = user?.displayName,
                email = user?.email
            )
        }.getOrDefault(SyncAccountState(isFirebaseConfigured = false, isSignedIn = false))
    }

    private fun getFirestoreOrNull(): FirebaseFirestore? {
        if (!isFirebaseInitialized()) return null
        return runCatching {
            val db = FirebaseFirestore.getInstance()
            if (!firestoreConfigured) {
                runCatching {
                    db.firestoreSettings = FirebaseFirestoreSettings.Builder()
                        .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                        .build()
                }
                firestoreConfigured = true
            }
            db
        }.getOrNull()
    }

    private fun buildFirestoreDocument(entity: SavedTripEntity): Map<String, Any> = mapOf(
        "id" to entity.id.take(128),
        "originName" to entity.originName.ifBlank { "Origin" }.take(200),
        "destinationName" to entity.destinationName.ifBlank { "Destination" }.take(200),
        "vehicleId" to entity.vehicleId.ifBlank { "unknown" }.take(128),
        "payloadJson" to entity.payloadJson,
        "isPinned" to entity.isPinned,
        "isDeleted" to entity.isDeleted,
        "updatedAtEpochMs" to entity.updatedAtEpochMs.coerceAtLeast(1L),
        "lastSyncedFromDevice" to entity.lastSyncedFromDevice.ifBlank { currentDeviceLabel() }.take(120),
        "appVersionCode" to entity.appVersionCode.coerceAtLeast(1)
    )

    private fun parseFirestoreDocument(docId: String, data: Map<String, Any>?): SavedTripEntity? {
        if (data == null) return null
        val payloadJson = data["payloadJson"] as? String ?: return null
        val updatedAt = (data["updatedAtEpochMs"] as? Number)?.toLong() ?: return null
        val originName = (data["originName"] as? String).orEmpty()
        val destinationName = (data["destinationName"] as? String).orEmpty()
        val vehicleId = (data["vehicleId"] as? String).orEmpty()
        val isPinned = (data["isPinned"] as? Boolean) ?: false
        val isDeleted = (data["isDeleted"] as? Boolean) ?: false
        val device = (data["lastSyncedFromDevice"] as? String).orEmpty()
        val versionCode = (data["appVersionCode"] as? Number)?.toInt() ?: 1

        return SavedTripEntity(
            id = docId,
            originName = originName,
            destinationName = destinationName,
            vehicleId = vehicleId,
            notes = "",
            isPinned = isPinned,
            isDeleted = isDeleted,
            isActiveInCar = false,
            syncStatus = TripSyncStatus.SYNCED.name,
            updatedAtEpochMs = updatedAt,
            lastSyncedFromDevice = device,
            appVersionCode = versionCode,
            payloadJson = payloadJson
        )
    }

    private fun SavedTripEntity.toSavedTripItemOrNull(): SavedTripItem? {
        val parsedTrip = runCatching { json.decodeFromString<PlannedTrip>(payloadJson) }.getOrNull()
            ?: return null
        val status = runCatching { TripSyncStatus.valueOf(syncStatus) }.getOrDefault(TripSyncStatus.LOCAL_ONLY)
        return SavedTripItem(
            id = id,
            trip = parsedTrip,
            notes = notes,
            isPinned = isPinned,
            isDeleted = isDeleted,
            isActiveInCar = isActiveInCar,
            syncStatus = status,
            updatedAtEpochMs = updatedAtEpochMs,
            lastSyncedFromDevice = lastSyncedFromDevice,
            appVersionCode = appVersionCode
        )
    }

    companion object {
        fun currentDeviceLabel(): String {
            val mfg = Build.MANUFACTURER.orEmpty().trim()
            val model = Build.MODEL.orEmpty().trim()
            return when {
                model.isBlank() -> "Android Device"
                model.startsWith(mfg, ignoreCase = true) -> model
                else -> "$mfg $model".trim()
            }.take(120)
        }
    }
}
