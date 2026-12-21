package com.voltroute.evplanner.core.data.repo

import com.voltroute.evplanner.core.data.SeedCatalog
import com.voltroute.evplanner.core.data.db.ActiveTripDao
import com.voltroute.evplanner.core.data.db.ActiveTripEntity
import com.voltroute.evplanner.core.data.db.NetworkRuleDao
import com.voltroute.evplanner.core.data.db.NetworkRuleEntity
import com.voltroute.evplanner.core.data.db.VehicleDao
import com.voltroute.evplanner.core.data.db.VehicleEntity
import com.voltroute.evplanner.core.model.EvVehicle
import com.voltroute.evplanner.core.model.NetworkPricingRule
import com.voltroute.evplanner.core.model.PlannedTrip
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class VehicleRepository(private val dao: VehicleDao) {
    val vehicles: Flow<List<EvVehicle>> = dao.observeAll().map { list ->
        if (list.isEmpty()) SeedCatalog.defaultVehicles else list.map { it.toModel() }
    }

    suspend fun ensureSeeded() {
        if (dao.count() == 0) {
            dao.upsertAll(SeedCatalog.defaultVehicles.map { VehicleEntity.fromModel(it) })
        }
    }

    suspend fun saveVehicle(vehicle: EvVehicle) {
        dao.upsert(VehicleEntity.fromModel(vehicle))
    }

    suspend fun deleteCustomVehicle(vehicleId: String) {
        dao.deleteCustom(vehicleId)
    }
}

class NetworkRuleRepository(private val dao: NetworkRuleDao) {
    val rules: Flow<List<NetworkPricingRule>> = dao.observeAll().map { list ->
        if (list.isEmpty()) SeedCatalog.defaultNetworkRules else list.map { it.toModel() }
    }

    suspend fun ensureSeeded() {
        if (dao.count() == 0) {
            dao.upsertAll(SeedCatalog.defaultNetworkRules.map { NetworkRuleEntity.fromModel(it) })
        }
    }

    suspend fun saveRule(rule: NetworkPricingRule) {
        dao.upsert(NetworkRuleEntity.fromModel(rule))
    }

    suspend fun resetDefaults() {
        dao.upsertAll(SeedCatalog.defaultNetworkRules.map { NetworkRuleEntity.fromModel(it) })
    }
}

/**
 * Shared live trip persistence repository observed simultaneously by the Phone/Googlebook
 * Compose UI and the Android Auto CarAppService.
 */
class TripRepository(private val dao: ActiveTripDao) {
    val activeTrip: Flow<PlannedTrip?> = dao.observeActiveTrip().map { it?.toModel() }

    suspend fun getActiveTripSnapshot(): PlannedTrip? = dao.getActiveTrip()?.toModel()

    suspend fun saveActiveTrip(trip: PlannedTrip) {
        dao.upsert(ActiveTripEntity.fromModel(trip))
    }

    suspend fun setSyncToCar(synced: Boolean) {
        dao.setSyncStatus(synced = synced, updatedAt = System.currentTimeMillis())
    }

    suspend fun clearActiveTrip() {
        dao.clear()
    }
}
