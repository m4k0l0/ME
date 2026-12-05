package tv.krakentv.app.data

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SourceDao {
    @Insert
    suspend fun insert(source: SourceEntity): Long

    @Query("SELECT * FROM source ORDER BY created_at, id")
    fun observeAll(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM source WHERE id = :id")
    suspend fun get(id: Long): SourceEntity?

    @Query("SELECT id FROM source ORDER BY created_at, id LIMIT 1")
    suspend fun firstId(): Long?

    @Query("DELETE FROM source WHERE id = :id")
    suspend fun delete(id: Long)

    @Query(
        "UPDATE source SET sync_status = 'ok', sync_error = NULL, last_sync_at = :now, " +
            "updated_at = :now, epg_url = :epgUrl WHERE id = :id",
    )
    suspend fun markSynced(id: Long, now: Long, epgUrl: String?)

    @Query("UPDATE source SET sync_status = 'failed', sync_error = :error, updated_at = :now WHERE id = :id")
    suspend fun markFailed(id: Long, now: Long, error: String)
}

@Dao
interface CatalogDao {
    // The write methods below are NOT suspend on purpose: the importer calls them from inside
    // db.runInTransaction on a background thread, while it reads the playlist line by line.

    @Query("DELETE FROM channel WHERE source_id = :sourceId")
    fun deleteChannels(sourceId: Long)

    @Query("DELETE FROM category WHERE source_id = :sourceId")
    fun deleteCategories(sourceId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertCategory(category: CategoryEntity): Long

    // IGNORE: a rare key collision drops that one entry instead of failing the whole import.
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertChannels(channels: List<ChannelEntity>)

    @Query("SELECT * FROM category WHERE source_id = :sourceId AND kind = 'live' ORDER BY position")
    fun observeLiveCategories(sourceId: Long): Flow<List<CategoryEntity>>

    /**
     * The channel list. [categoryId] null means all; [favoritesOnly] keeps starred channels;
     * [likePattern] is "" or an already escaped, %-wrapped LIKE pattern (see SearchText.escapeLike).
     */
    @Query(
        "SELECT c.*, (f.item_key IS NOT NULL) AS is_fav FROM channel c " +
            "LEFT JOIN favorite f ON f.source_id = c.source_id AND f.item_key = c.item_key " +
            "WHERE c.source_id = :sourceId " +
            "AND (:categoryId IS NULL OR c.category_id = :categoryId) " +
            "AND (:favoritesOnly = 0 OR f.item_key IS NOT NULL) " +
            "AND (:likePattern = '' OR c.name LIKE :likePattern ESCAPE '\\') " +
            "ORDER BY c.position",
    )
    fun paging(
        sourceId: Long,
        categoryId: Long?,
        favoritesOnly: Int,
        likePattern: String,
    ): PagingSource<Int, ChannelWithFavorite>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorite WHERE source_id = :sourceId AND item_key = :itemKey")
    suspend fun removeFavorite(sourceId: Long, itemKey: String)
}
