package com.example.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Per-app access profile chosen in Ajustes. Written only from the UI, never from the model. */
@Entity(tableName = "app_grants")
data class AppGrantEntity(
    @PrimaryKey val packageName: String,
    val level: String,
    val updatedAt: Long,
    val confirmSensitive: Boolean
)

@Dao
interface AppGrantDao {
    @Query("SELECT * FROM app_grants ORDER BY packageName ASC")
    fun observeAll(): Flow<List<AppGrantEntity>>

    @Query("SELECT * FROM app_grants WHERE packageName = :packageName LIMIT 1")
    suspend fun getByPackage(packageName: String): AppGrantEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(grant: AppGrantEntity)

    @Query("DELETE FROM app_grants")
    suspend fun deleteAll()
}
