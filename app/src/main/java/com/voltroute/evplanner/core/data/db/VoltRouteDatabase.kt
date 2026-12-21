package com.voltroute.evplanner.core.data.db

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.voltroute.evplanner.core.model.EvVehicle
import com.voltroute.evplanner.core.model.NetworkPricingRule
import com.voltroute.evplanner.core.model.PlannedTrip
import com.voltroute.evplanner.core.model.VerifiedLocation
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val dbJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Entity(tableName = "vehicles")
data class VehicleEntity(
    @PrimaryKey val id: String,
    val year: Int,
    val make: String,
    val model: String,
    val isCustom: Boolean,
    val payloadJson: String
) {
    fun toModel(): EvVehicle = dbJson.decodeFromString(payloadJson)

    companion object {
        fun fromModel(vehicle: EvVehicle): VehicleEntity = VehicleEntity(
            id = vehicle.id,
            year = vehicle.year,
            make = vehicle.make,
            model = vehicle.model,
            isCustom = vehicle.isCustom,
            payloadJson = dbJson.encodeToString(vehicle)
        )
    }
}

@Entity(tableName = "network_pricing_rules")
data class NetworkRuleEntity(
    @PrimaryKey val networkId: String,
    val networkName: String,
    val payloadJson: String
) {
    fun toModel(): NetworkPricingRule = dbJson.decodeFromString(payloadJson)

    companion object {
        fun fromModel(rule: NetworkPricingRule): NetworkRuleEntity = NetworkRuleEntity(
            networkId = rule.networkId,
            networkName = rule.networkName,
            payloadJson = dbJson.encodeToString(rule)
        )
    }
}

@Entity(tableName = "active_trips")
data class ActiveTripEntity(
    @PrimaryKey val id: String = "active_trip",
    val isSyncedToCar: Boolean,
    val updatedAtEpochMs: Long,
    val payloadJson: String
) {
    fun toModel(): PlannedTrip = dbJson.decodeFromString<PlannedTrip>(payloadJson).copy(
        isSyncedToCar = isSyncedToCar,
        updatedAtEpochMs = updatedAtEpochMs
    )

    companion object {
        fun fromModel(trip: PlannedTrip): ActiveTripEntity = ActiveTripEntity(
            id = "active_trip",
            isSyncedToCar = trip.isSyncedToCar,
            updatedAtEpochMs = trip.updatedAtEpochMs,
            payloadJson = dbJson.encodeToString(trip)
        )
    }
}

@Entity(tableName = "verified_locations")
data class VerifiedLocationEntity(
    @PrimaryKey val providerPlaceId: String,
    val displayName: String,
    val formattedAddress: String,
    val verifiedAtEpochMs: Long,
    val payloadJson: String
) {
    fun toModel(): VerifiedLocation = dbJson.decodeFromString(payloadJson)

    companion object {
        fun fromModel(location: VerifiedLocation): VerifiedLocationEntity = VerifiedLocationEntity(
            providerPlaceId = location.providerPlaceId.ifBlank { "${location.lat}_${location.lng}" },
            displayName = location.displayName,
            formattedAddress = location.formattedAddress,
            verifiedAtEpochMs = location.verifiedAtEpochMs,
            payloadJson = dbJson.encodeToString(location)
        )
    }
}

@Entity(tableName = "saved_trips")
data class SavedTripEntity(
    @PrimaryKey val id: String,
    val originName: String,
    val destinationName: String,
    val vehicleId: String,
    val notes: String,
    val isPinned: Boolean,
    val isDeleted: Boolean,
    val isActiveInCar: Boolean,
    val syncStatus: String,
    val updatedAtEpochMs: Long,
    val lastSyncedFromDevice: String,
    val appVersionCode: Int,
    val payloadJson: String
)

@Dao
interface VehicleDao {
    @Query("SELECT * FROM vehicles ORDER BY isCustom ASC, year ASC, make ASC, model ASC")
    fun observeAll(): Flow<List<VehicleEntity>>

    @Query("SELECT COUNT(*) FROM vehicles")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<VehicleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: VehicleEntity)

    @Query("DELETE FROM vehicles WHERE id = :id AND isCustom = 1")
    suspend fun deleteCustom(id: String)
}

@Dao
interface NetworkRuleDao {
    @Query("SELECT * FROM network_pricing_rules ORDER BY networkName ASC")
    fun observeAll(): Flow<List<NetworkRuleEntity>>

    @Query("SELECT COUNT(*) FROM network_pricing_rules")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<NetworkRuleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: NetworkRuleEntity)
}

@Dao
interface ActiveTripDao {
    @Query("SELECT * FROM active_trips WHERE id = 'active_trip' LIMIT 1")
    fun observeActiveTrip(): Flow<ActiveTripEntity?>

    @Query("SELECT * FROM active_trips WHERE id = 'active_trip' LIMIT 1")
    suspend fun getActiveTrip(): ActiveTripEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ActiveTripEntity)

    @Query("UPDATE active_trips SET isSyncedToCar = :synced, updatedAtEpochMs = :updatedAt WHERE id = 'active_trip'")
    suspend fun setSyncStatus(synced: Boolean, updatedAt: Long)

    @Query("DELETE FROM active_trips")
    suspend fun clear()
}

@Dao
interface VerifiedLocationDao {
    @Query("SELECT * FROM verified_locations ORDER BY verifiedAtEpochMs DESC LIMIT 20")
    fun observeRecent(): Flow<List<VerifiedLocationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: VerifiedLocationEntity)
}

@Dao
interface SavedTripDao {
    @Query("SELECT * FROM saved_trips WHERE isDeleted = 0 ORDER BY isPinned DESC, updatedAtEpochMs DESC")
    fun observeVisibleTrips(): Flow<List<SavedTripEntity>>

    @Query("SELECT * FROM saved_trips ORDER BY updatedAtEpochMs DESC")
    suspend fun getAllIncludingDeleted(): List<SavedTripEntity>

    @Query("SELECT * FROM saved_trips WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SavedTripEntity?

    @Query("SELECT * FROM saved_trips WHERE syncStatus = 'PENDING_UPLOAD' ORDER BY updatedAtEpochMs ASC")
    suspend fun getPendingUpload(): List<SavedTripEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SavedTripEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<SavedTripEntity>)

    @Query("UPDATE saved_trips SET isPinned = :pinned, updatedAtEpochMs = :updatedAt, syncStatus = :syncStatus, lastSyncedFromDevice = :device, appVersionCode = :versionCode WHERE id = :id")
    suspend fun updatePinned(id: String, pinned: Boolean, updatedAt: Long, syncStatus: String, device: String, versionCode: Int)

    @Query("UPDATE saved_trips SET isDeleted = 1, isActiveInCar = 0, updatedAtEpochMs = :updatedAt, syncStatus = :syncStatus, lastSyncedFromDevice = :device, appVersionCode = :versionCode WHERE id = :id")
    suspend fun softDelete(id: String, updatedAt: Long, syncStatus: String, device: String, versionCode: Int)

    @Query("UPDATE saved_trips SET isActiveInCar = 0")
    suspend fun clearAllActiveInCar()

    @Query("UPDATE saved_trips SET isActiveInCar = :active, updatedAtEpochMs = :updatedAt WHERE id = :id")
    suspend fun setActiveInCar(id: String, active: Boolean, updatedAt: Long)

    @Query("UPDATE saved_trips SET syncStatus = :syncStatus WHERE id = :id")
    suspend fun updateSyncStatus(id: String, syncStatus: String)
}

@Database(
    entities = [
        VehicleEntity::class,
        NetworkRuleEntity::class,
        ActiveTripEntity::class,
        VerifiedLocationEntity::class,
        SavedTripEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class VoltRouteDatabase : RoomDatabase() {
    abstract fun vehicleDao(): VehicleDao
    abstract fun networkRuleDao(): NetworkRuleDao
    abstract fun activeTripDao(): ActiveTripDao
    abstract fun verifiedLocationDao(): VerifiedLocationDao
    abstract fun savedTripDao(): SavedTripDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `verified_locations` (
                        `providerPlaceId` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `formattedAddress` TEXT NOT NULL,
                        `verifiedAtEpochMs` INTEGER NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        PRIMARY KEY(`providerPlaceId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_trips` (
                        `id` TEXT NOT NULL,
                        `originName` TEXT NOT NULL,
                        `destinationName` TEXT NOT NULL,
                        `vehicleId` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `isPinned` INTEGER NOT NULL,
                        `isDeleted` INTEGER NOT NULL,
                        `isActiveInCar` INTEGER NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        `lastSyncedFromDevice` TEXT NOT NULL,
                        `appVersionCode` INTEGER NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun build(context: Context): VoltRouteDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                VoltRouteDatabase::class.java,
                "voltroute_ev_planner.db"
            )
                .addMigrations(MIGRATION_1_2)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
        }
    }
}
