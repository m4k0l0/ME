package tv.krakentv.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * These mirror the on-device tables in replica/schema.sql (names, columns, indexes, foreign keys).
 * Room creates the real tables from these classes, so the CHECK constraints of schema.sql are NOT
 * in the database; the same rules are applied in code (lengths in SourceRepository, kinds as enums).
 * Times are unix seconds in UTC.
 */

const val KIND_LIVE = "live"
const val KIND_MOVIE = "movie"
const val KIND_SERIES = "series"

@Entity(tableName = "source")
data class SourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String, // "m3u" or "xtream"
    val name: String,
    /** The playlist URL, encrypted with SecretBox: it often contains the user name and password. */
    @ColumnInfo(name = "url_cipher", typeAffinity = ColumnInfo.BLOB) val urlCipher: ByteArray? = null,
    @ColumnInfo(name = "file_uri") val fileUri: String? = null,
    val server: String? = null,
    val username: String? = null,
    @ColumnInfo(name = "secret_cipher", typeAffinity = ColumnInfo.BLOB) val secretCipher: ByteArray? = null,
    @ColumnInfo(name = "epg_url") val epgUrl: String? = null,
    @ColumnInfo(name = "last_sync_at") val lastSyncAt: Long? = null,
    @ColumnInfo(name = "sync_status") val syncStatus: String = "never", // never | running | ok | failed
    @ColumnInfo(name = "sync_error") val syncError: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/**
 * A favorite points at (source_id, item_key), not at the channel row id: a refresh deletes and
 * re-inserts channels with new ids, but the item key is stable, so favorites survive it.
 */
@Entity(
    tableName = "favorite",
    primaryKeys = ["source_id", "item_key"],
    foreignKeys = [
        ForeignKey(
            entity = SourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["source_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class FavoriteEntity(
    @ColumnInfo(name = "source_id") val sourceId: Long,
    @ColumnInfo(name = "item_key") val itemKey: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/** A channel row as shown in the list, with whether the user starred it. */
data class ChannelWithFavorite(
    @androidx.room.Embedded val channel: ChannelEntity,
    @ColumnInfo(name = "is_fav") val isFavorite: Boolean,
)

@Entity(
    tableName = "category",
    foreignKeys = [
        ForeignKey(
            entity = SourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["source_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["source_id", "kind", "remote_id"], unique = true),
        Index(value = ["source_id", "kind", "position"], name = "ix_category_list"),
    ],
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "source_id") val sourceId: Long,
    val kind: String,
    /** The provider's category id (Xtream) or the group-title text (M3U). */
    @ColumnInfo(name = "remote_id") val remoteId: String,
    val name: String,
    val position: Int = 0,
)

@Entity(
    tableName = "channel",
    foreignKeys = [
        ForeignKey(
            entity = SourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["source_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["category_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["source_id", "item_key"], unique = true),
        Index(value = ["category_id", "position"], name = "ix_channel_category"),
        Index(value = ["source_id", "epg_channel_id"], name = "ix_channel_epg"),
    ],
)
data class ChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "source_id") val sourceId: Long,
    @ColumnInfo(name = "category_id") val categoryId: Long?,
    /** Stable across re-imports. Favorites will point at this, not at [id]. See ItemKeyAllocator. */
    @ColumnInfo(name = "item_key") val itemKey: String,
    val number: Int?,
    val name: String,
    @ColumnInfo(name = "logo_url") val logoUrl: String?,
    /** M3U: the stream URL. Xtream: the stream id. */
    @ColumnInfo(name = "stream_ref") val streamRef: String,
    @ColumnInfo(name = "epg_channel_id") val epgChannelId: String?,
    @ColumnInfo(name = "catchup_days") val catchupDays: Int = 0,
    val position: Int = 0,
)
