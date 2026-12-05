package tv.krakentv.app.data

import android.database.sqlite.SQLiteFullException
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import tv.krakentv.core.EntryKind
import tv.krakentv.core.ItemKeyAllocator
import tv.krakentv.core.M3uParser
import tv.krakentv.core.SearchText
import tv.krakentv.core.Xtream
import tv.krakentv.core.XtreamCategory
import java.io.File
import java.io.IOException

/**
 * Adds playlists and reads them back.
 *
 * Importing is done in two steps so the database is never locked while the network is slow:
 *   1. download the playlist to a temporary file (no database involved),
 *   2. read that file line by line and write it in ONE transaction.
 * If anything fails in step 2 the transaction rolls back: a failed refresh leaves the old
 * channels exactly as they were, and a failed first import leaves nothing behind.
 */
class SourceRepository(
    private val db: AppDatabase,
    private val secretBox: SecretBox,
    private val http: OkHttpClient,
    private val cacheDir: File,
) {
    private val sourceDao = db.sources()
    private val catalogDao = db.catalog()

    val sources: Flow<List<SourceEntity>> = sourceDao.observeAll()

    suspend fun firstSourceId(): Long? = sourceDao.firstId()

    fun liveCategories(sourceId: Long): Flow<List<CategoryEntity>> = catalogDao.observeLiveCategories(sourceId)

    fun channels(
        sourceId: Long,
        categoryId: Long?,
        favoritesOnly: Boolean,
        search: String,
    ): Flow<PagingData<ChannelWithFavorite>> {
        val text = SearchText.clean(search)
        val pattern = if (text.isEmpty()) "" else "%" + SearchText.escapeLike(text) + "%"
        return Pager(PagingConfig(pageSize = 60, prefetchDistance = 60, enablePlaceholders = false)) {
            catalogDao.paging(sourceId, categoryId, if (favoritesOnly) 1 else 0, pattern)
        }.flow
    }

    suspend fun setFavorite(channel: ChannelEntity, favorite: Boolean) {
        if (favorite) {
            catalogDao.addFavorite(FavoriteEntity(channel.sourceId, channel.itemKey, nowSeconds()))
        } else {
            catalogDao.removeFavorite(channel.sourceId, channel.itemKey)
        }
    }

    /** [url] must already have passed UrlInput.check(). */
    suspend fun addM3uSource(name: String, url: String, onProgress: (ImportProgress) -> Unit): ImportResult {
        val now = nowSeconds()
        val id = sourceDao.insert(
            SourceEntity(
                type = "m3u",
                name = name.trim().ifEmpty { "Playlist" }.take(MAX_NAME),
                urlCipher = secretBox.encrypt(url),
                syncStatus = "running",
                createdAt = now,
                updatedAt = now,
            ),
        )
        try {
            return importM3u(id, url, onProgress)
        } catch (e: Throwable) {
            // A source whose first import failed is not worth keeping.
            withContext(NonCancellable) { sourceDao.delete(id) }
            throw e
        }
    }

    private suspend fun importM3u(sourceId: Long, url: String, onProgress: (ImportProgress) -> Unit): ImportResult =
        runImport(sourceId) {
            withTempFile("m3u") { tmp ->
                download(url, tmp, onProgress)
                parseIntoDatabase(sourceId, tmp, onProgress)
            }
        }

    /**
     * Shared error handling for every kind of import: a failed import is recorded on the source
     * (never with the URL in the message) and rethrown as an [ImportFailure].
     */
    private suspend fun runImport(sourceId: Long, body: suspend () -> ImportResult): ImportResult {
        try {
            val result = body()
            sourceDao.markSynced(sourceId, nowSeconds(), result.epgUrl)
            return result
        } catch (e: CancellationException) {
            throw e
        } catch (e: ImportFailure) {
            withContext(NonCancellable) { sourceDao.markFailed(sourceId, nowSeconds(), e.message ?: "unknown") }
            throw e
        } catch (e: SQLiteFullException) {
            withContext(NonCancellable) { sourceDao.markFailed(sourceId, nowSeconds(), "Storage") }
            throw ImportFailure(ImportFailure.Reason.Storage, cause = e)
        } catch (e: Exception) {
            withContext(NonCancellable) { sourceDao.markFailed(sourceId, nowSeconds(), "unknown") }
            throw ImportFailure(ImportFailure.Reason.Unknown, cause = e)
        }
    }

    private suspend fun <T> withTempFile(suffix: String, block: suspend (File) -> T): T {
        val tmp = withContext(Dispatchers.IO) { File.createTempFile("krakentv", ".$suffix", cacheDir) }
        try {
            return block(tmp)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { tmp.delete() }
        }
    }

    private suspend fun download(url: String, dest: File, onProgress: (ImportProgress) -> Unit) =
        withContext(Dispatchers.IO) {
            val request = try {
                Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
            } catch (e: IllegalArgumentException) {
                throw ImportFailure(ImportFailure.Reason.InvalidUrl, cause = e)
            }
            val call = http.newCall(request)
            // Cancelling the coroutine must also abort a read that is blocked on the network.
            val handle = coroutineContext[kotlinx.coroutines.Job]?.invokeOnCompletion { cause ->
                if (cause != null) call.cancel()
            }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw ImportFailure(ImportFailure.Reason.Http, response.code)
                    val body = response.body ?: throw ImportFailure(ImportFailure.Reason.Network)
                    body.byteStream().use { input ->
                        dest.outputStream().buffered().use { out ->
                            val buffer = ByteArray(64 * 1024)
                            var total = 0L
                            var reported = 0L
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                try {
                                    out.write(buffer, 0, n)
                                } catch (e: IOException) {
                                    throw ImportFailure(ImportFailure.Reason.Storage, cause = e)
                                }
                                total += n
                                if (total > MAX_PLAYLIST_BYTES) throw ImportFailure(ImportFailure.Reason.TooBig)
                                if (total - reported >= 256 * 1024) {
                                    reported = total
                                    ensureActive()
                                    onProgress(ImportProgress.Downloading(total))
                                }
                            }
                            onProgress(ImportProgress.Downloading(total))
                        }
                    }
                }
            } catch (e: IOException) {
                ensureActive() // if the coroutine was cancelled, report cancellation, not a network error
                throw ImportFailure(ImportFailure.Reason.Network, cause = e)
            } finally {
                handle?.dispose()
            }
        }

    private suspend fun parseIntoDatabase(
        sourceId: Long,
        file: File,
        onProgress: (ImportProgress) -> Unit,
    ): ImportResult {
        val job = currentCoroutineContext().job
        return withContext(Dispatchers.IO) {
            db.runInTransaction<ImportResult> {
                catalogDao.deleteChannels(sourceId)
                catalogDao.deleteCategories(sourceId)

                val categoryIds = HashMap<String, Long>()
                val keys = ItemKeyAllocator()
                val batch = ArrayList<ChannelEntity>(BATCH)
                var position = 0
                var imported = 0
                var otherKinds = 0
                var epgUrl: String? = null

                val stats = file.reader(Charsets.UTF_8).use { reader ->
                    M3uParser.parse(reader, onHeader = { epgUrl = it.epgUrls.firstOrNull() }) { entry ->
                        if (entry.kind != EntryKind.LIVE) {
                            otherKinds++
                        } else {
                            val categoryId = entry.group?.let { group ->
                                categoryIds.getOrPut(group) {
                                    catalogDao.insertCategory(
                                        CategoryEntity(
                                            sourceId = sourceId,
                                            kind = KIND_LIVE,
                                            remoteId = group,
                                            name = group,
                                            position = categoryIds.size,
                                        ),
                                    )
                                }
                            }
                            batch.add(
                                ChannelEntity(
                                    sourceId = sourceId,
                                    categoryId = categoryId,
                                    itemKey = keys.next(entry),
                                    number = entry.number,
                                    name = entry.name,
                                    logoUrl = entry.logoUrl,
                                    streamRef = entry.url,
                                    epgChannelId = entry.tvgId,
                                    catchupDays = entry.catchupDays,
                                    position = position++,
                                ),
                            )
                            imported++
                            if (batch.size >= BATCH) {
                                catalogDao.insertChannels(batch)
                                batch.clear()
                                job.ensureActive() // cancelled: throws, and the transaction rolls back
                                onProgress(ImportProgress.Importing(imported))
                            }
                        }
                    }
                }
                if (batch.isNotEmpty()) catalogDao.insertChannels(batch)
                onProgress(ImportProgress.Importing(imported))

                // Thrown inside the transaction on purpose: it rolls back, so an empty or wrong
                // playlist never wipes the channels that were already there.
                if (imported == 0) throw ImportFailure(ImportFailure.Reason.EmptyPlaylist)

                ImportResult(
                    sourceId = sourceId,
                    channels = imported,
                    categories = categoryIds.size,
                    skippedOtherKinds = otherKinds,
                    skippedLines = stats.skipped,
                    epgUrl = epgUrl,
                )
            }
        }
    }

    /** Inputs must already have passed Xtream.checkInput(). The password is stored encrypted. */
    suspend fun addXtreamSource(
        name: String,
        server: String,
        username: String,
        password: String,
        onProgress: (ImportProgress) -> Unit,
    ): ImportResult {
        val now = nowSeconds()
        val id = sourceDao.insert(
            SourceEntity(
                type = "xtream",
                name = name.trim().ifEmpty { "Xtream" }.take(MAX_NAME),
                server = server,
                username = username,
                secretCipher = secretBox.encrypt(password),
                syncStatus = "running",
                createdAt = now,
                updatedAt = now,
            ),
        )
        try {
            return importXtream(id, server, username, password, onProgress)
        } catch (e: Throwable) {
            withContext(NonCancellable) { sourceDao.delete(id) }
            throw e
        }
    }

    private suspend fun importXtream(
        sourceId: Long,
        server: String,
        user: String,
        password: String,
        onProgress: (ImportProgress) -> Unit,
    ): ImportResult = runImport(sourceId) {
        withTempFile("cats") { catsFile ->
            withTempFile("live") { liveFile ->
                download(Xtream.apiUrl(server, user, password, "get_live_categories"), catsFile, onProgress)
                val categories = catsFile.reader(Charsets.UTF_8).use { Xtream.parseCategories(it) }
                // Servers answer a wrong user name or password with 200 and no categories.
                if (categories.isEmpty()) throw ImportFailure(ImportFailure.Reason.Auth)
                download(Xtream.apiUrl(server, user, password, "get_live_streams"), liveFile, onProgress)
                // No epg_url is stored for Xtream: that address contains the password, and the
                // source row keeps it only in encrypted form. The guide step will build it on demand.
                xtreamIntoDatabase(sourceId, categories, liveFile, onProgress)
            }
        }
    }

    private suspend fun xtreamIntoDatabase(
        sourceId: Long,
        categories: List<XtreamCategory>,
        file: File,
        onProgress: (ImportProgress) -> Unit,
    ): ImportResult {
        val job = currentCoroutineContext().job
        return withContext(Dispatchers.IO) {
            db.runInTransaction<ImportResult> {
                catalogDao.deleteChannels(sourceId)
                catalogDao.deleteCategories(sourceId)
                val categoryIds = HashMap<String, Long>()
                categories.forEachIndexed { index, c ->
                    categoryIds[c.id] = catalogDao.insertCategory(
                        CategoryEntity(sourceId = sourceId, kind = KIND_LIVE, remoteId = c.id, name = c.name, position = index),
                    )
                }
                val batch = ArrayList<ChannelEntity>(BATCH)
                var position = 0
                var imported = 0
                val seen = HashSet<String>()
                val seenObjects = file.reader(Charsets.UTF_8).use { reader ->
                    Xtream.parseLiveStreams(reader) { c ->
                        if (!seen.add(c.streamId)) return@parseLiveStreams // duplicate id from a sloppy server
                        batch.add(
                            ChannelEntity(
                                sourceId = sourceId,
                                categoryId = c.categoryId?.let { categoryIds[it] },
                                itemKey = "x:" + c.streamId,
                                number = c.number,
                                name = c.name,
                                logoUrl = c.logoUrl,
                                streamRef = c.streamId,
                                epgChannelId = c.epgChannelId,
                                catchupDays = c.catchupDays,
                                position = position++,
                            ),
                        )
                        imported++
                        if (batch.size >= BATCH) {
                            catalogDao.insertChannels(batch)
                            batch.clear()
                            job.ensureActive()
                            onProgress(ImportProgress.Importing(imported))
                        }
                    }
                }
                if (batch.isNotEmpty()) catalogDao.insertChannels(batch)
                onProgress(ImportProgress.Importing(imported))
                if (imported == 0) throw ImportFailure(ImportFailure.Reason.EmptyPlaylist)
                ImportResult(
                    sourceId = sourceId,
                    channels = imported,
                    categories = categories.size,
                    skippedOtherKinds = 0,
                    skippedLines = seenObjects - imported,
                    epgUrl = null,
                )
            }
        }
    }

    /**
     * The address to play. M3U channels already carry it. For Xtream the credentials are not
     * stored in the channel row: the address is built here, from the encrypted source record.
     */
    suspend fun resolveStreamUrl(channel: ChannelEntity): String? {
        val source = sourceDao.get(channel.sourceId) ?: return null
        if (source.type != "xtream") return channel.streamRef
        val server = source.server ?: return null
        val user = source.username ?: return null
        val password = source.secretCipher?.let { secretBox.decrypt(it) } ?: return null
        return Xtream.liveStreamUrl(server, user, password, channel.streamRef)
    }

    private fun nowSeconds(): Long = System.currentTimeMillis() / 1000

    private companion object {
        const val MAX_NAME = 80
        const val BATCH = 1000
        const val MAX_PLAYLIST_BYTES = 300L * 1024 * 1024
        const val USER_AGENT = "KrakenTV/0.1 (Android)"
    }
}
