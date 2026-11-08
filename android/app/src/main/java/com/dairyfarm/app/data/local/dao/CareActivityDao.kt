package com.dairyfarm.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.dairyfarm.app.data.local.entity.CareActivityEntity
import com.dairyfarm.app.data.local.entity.CareActivityLineEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CareActivityDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CareActivityEntity)

    @Query("SELECT * FROM care_activities WHERE id = :id LIMIT 1")
    suspend fun get(id: String): CareActivityEntity?

    @Query(
        """
        SELECT * FROM care_activities
        WHERE farmId = :farmId AND deleted = 0
          AND (:fromDate = '' OR businessDate >= :fromDate)
          AND (:toDate = '' OR businessDate <= :toDate)
        ORDER BY businessDate DESC, updatedAtMillis DESC
        LIMIT :limit
        """,
    )
    fun observeRecent(
        farmId: String,
        fromDate: String = "",
        toDate: String = "",
        limit: Int = 50,
    ): Flow<List<CareActivityEntity>>

    @Query(
        """
        SELECT * FROM care_activities
        WHERE farmId = :farmId AND deleted = 0
          AND (:cattleId = '' OR id IN (
            SELECT activityId FROM care_activity_lines
            WHERE farmId = :farmId AND cattleId = :cattleId AND deleted = 0
          ))
          AND (:fromDate = '' OR businessDate >= :fromDate)
          AND (:toDate = '' OR businessDate <= :toDate)
        ORDER BY businessDate DESC, updatedAtMillis DESC
        """,
    )
    fun observeFiltered(
        farmId: String,
        cattleId: String = "",
        fromDate: String = "",
        toDate: String = "",
    ): Flow<List<CareActivityEntity>>

    @Query(
        """
        SELECT * FROM care_activities
        WHERE farmId = :farmId AND deleted = 0
        ORDER BY businessDate DESC, updatedAtMillis DESC
        """,
    )
    suspend fun listAll(farmId: String): List<CareActivityEntity>
}

@Dao
interface CareActivityLineDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CareActivityLineEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<CareActivityLineEntity>)

    @Query("SELECT * FROM care_activity_lines WHERE activityId = :activityId AND deleted = 0")
    suspend fun listForActivity(activityId: String): List<CareActivityLineEntity>

    @Query("SELECT * FROM care_activity_lines WHERE activityId = :activityId AND deleted = 0")
    fun observeForActivity(activityId: String): Flow<List<CareActivityLineEntity>>

    @Query(
        """
        DELETE FROM care_activity_lines
        WHERE activityId = :activityId AND farmId = :farmId
        """,
    )
    suspend fun deleteForActivity(farmId: String, activityId: String)

    @Query(
        """
        SELECT * FROM care_activity_lines
        WHERE farmId = :farmId AND deleted = 0
        """,
    )
    suspend fun listAllForFarm(farmId: String): List<CareActivityLineEntity>
}
