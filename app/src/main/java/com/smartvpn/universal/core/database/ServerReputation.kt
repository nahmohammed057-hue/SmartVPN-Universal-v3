package com.smartvpn.universal.core.database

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
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "server_reputation")
data class ServerReputationEntity(
    @PrimaryKey val serverId: String,
    val avgLatencyMs: Int,
    val successRate: Float,
    val lastUpdatedTimestamp: Long
)

@Entity(tableName = "saved_servers")
data class SavedServerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val serverAddress: String,
    val port: Int,
    val protocolName: String,
    val publicKey: String?,
    val privateKey: String?,
    val clientIp: String?,
    val dnsCsv: String,
    val lastPingMs: Int,
    val rawConfigText: String,
    val createdAt: Long
)

@Dao
interface ServerReputationDao {
    @Query("SELECT * FROM server_reputation ORDER BY successRate DESC, avgLatencyMs ASC")
    fun getAllReputations(): Flow<List<ServerReputationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(entity: ServerReputationEntity)
}

@Dao
interface SavedServerDao {
    @Query("SELECT * FROM saved_servers ORDER BY createdAt DESC")
    fun getAllServers(): Flow<List<SavedServerEntity>>

    @Query("SELECT * FROM saved_servers WHERE id = :id LIMIT 1")
    suspend fun getServerById(id: String): SavedServerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertServer(entity: SavedServerEntity)

    @Query("DELETE FROM saved_servers WHERE id = :id")
    suspend fun deleteServer(id: String)
}

@Database(
    entities = [ServerReputationEntity::class, SavedServerEntity::class],
    version = 3,
    exportSchema = false
)
abstract class SmartVpnDatabase : RoomDatabase() {
    abstract fun serverReputationDao(): ServerReputationDao
    abstract fun savedServerDao(): SavedServerDao

    companion object {
        @Volatile
        private var INSTANCE: SmartVpnDatabase? = null

        fun getInstance(context: Context): SmartVpnDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    SmartVpnDatabase::class.java,
                    "smartvpn_universal.db"
                ).fallbackToDestructiveMigration(true).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
