package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "cached_media",
    indices = [
        Index(value = ["sourceId"]),
        Index(value = ["mediaType", "category"]),
        Index(value = ["title"])
    ]
)
data class CachedMediaEntity(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0L,
    val sourceId: String,
    val title: String,
    val streamUrl: String,
    val category: String,
    val mediaType: String,
    val logoUrl: String? = null,
    val tvgId: String? = null,
    val catchupDays: Int = 0
)

@Entity(
    tableName = "cached_epg",
    indices = [
        Index(value = ["channelId", "startEpochMs"]),
        Index(value = ["sourceId"])
    ]
)
data class CachedEpgEntity(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0L,
    val sourceId: String,
    val channelId: String,
    val title: String,
    val description: String,
    val startEpochMs: Long,
    val stopEpochMs: Long
)

@Dao
interface MediaDao {
    @Query(
        """
        SELECT * FROM cached_media
        WHERE mediaType = :mediaType
          AND (:category = '' OR category = :category)
          AND (:search = '' OR title LIKE '%' || :search || '%' OR category LIKE '%' || :search || '%')
        ORDER BY title ASC
        LIMIT :limit
        """
    )
    fun observeMedia(
        mediaType: String,
        category: String,
        search: String,
        limit: Int = 250
    ): Flow<List<CachedMediaEntity>>

    @Query("SELECT DISTINCT category FROM cached_media WHERE mediaType = :mediaType ORDER BY category ASC")
    fun observeCategories(mediaType: String): Flow<List<String>>

    @Query("SELECT COUNT(*) FROM cached_media WHERE sourceId = :sourceId")
    suspend fun countForSource(sourceId: String): Int

    @Query("SELECT COUNT(*) FROM cached_media")
    fun observeTotalCount(): Flow<Int>

    @Query("SELECT title FROM cached_media ORDER BY localId DESC LIMIT :limit")
    suspend fun getSampleTitles(limit: Int = 40): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatch(items: List<CachedMediaEntity>)

    @Query("DELETE FROM cached_media WHERE sourceId = :sourceId")
    suspend fun deleteForSource(sourceId: String)
}

@Dao
interface EpgDao {
    @Query(
        """
        SELECT * FROM cached_epg
        WHERE stopEpochMs >= :nowMs
        ORDER BY startEpochMs ASC
        LIMIT :limit
        """
    )
    fun observeUpcoming(nowMs: Long, limit: Int = 200): Flow<List<CachedEpgEntity>>

    @Query(
        """
        SELECT * FROM cached_epg
        WHERE channelId = :channelId AND startEpochMs <= :nowMs AND stopEpochMs >= :nowMs
        LIMIT 1
        """
    )
    suspend fun getCurrentProgram(channelId: String, nowMs: Long): CachedEpgEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBatch(items: List<CachedEpgEntity>)

    @Query("DELETE FROM cached_epg WHERE sourceId = :sourceId")
    suspend fun deleteForSource(sourceId: String)
}

@Database(
    entities = [CachedMediaEntity::class, CachedEpgEntity::class],
    version = 1,
    exportSchema = false
)
abstract class NdLocalDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun epgDao(): EpgDao

    companion object {
        @Volatile
        private var instance: NdLocalDatabase? = null

        fun getInstance(context: Context): NdLocalDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NdLocalDatabase::class.java,
                    "nd_stream_cache.db"
                ).fallbackToDestructiveMigration(true)
                    .build()
                    .also { instance = it }
            }
    }
}
