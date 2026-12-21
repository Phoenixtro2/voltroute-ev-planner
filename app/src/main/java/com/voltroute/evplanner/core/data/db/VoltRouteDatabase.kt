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
import com.voltroute.evplanner.core.model.EvVehicle
import com.voltroute.evplanner.core.model.NetworkPricingRule
import com.voltroute.evplanner.core.model.PlannedTrip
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
            id = trip.id,
            isSyncedToCar = trip.isSyncedToCar,
            updatedAtEpochMs = trip.updatedAtEpochMs,
            payloadJson = dbJson.encodeToString(trip)
        )
    }
}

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

@Database(
    entities = [VehicleEntity::class, NetworkRuleEntity::class, ActiveTripEntity::class],
    version = 1,
    exportSchema = true
)
abstract class VoltRouteDatabase : RoomDatabase() {
    abstract fun vehicleDao(): VehicleDao
    abstract fun networkRuleDao(): NetworkRuleDao
    abstract fun activeTripDao(): ActiveTripDao

    companion object {
        fun build(context: Context): VoltRouteDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                VoltRouteDatabase::class.java,
                "voltroute_ev_planner.db"
            ).fallbackToDestructiveMigration(dropAllTables = true).build()
        }
    }
}
