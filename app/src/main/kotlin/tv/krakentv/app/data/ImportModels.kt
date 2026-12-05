package tv.krakentv.app.data

sealed interface ImportProgress {
    data class Downloading(val bytes: Long) : ImportProgress
    data class Importing(val channels: Int) : ImportProgress
}

/**
 * [skippedOtherKinds] counts movie and series entries found in the playlist. This first version
 * only imports live channels, and says so instead of dropping them silently.
 */
data class ImportResult(
    val sourceId: Long,
    val channels: Int,
    val categories: Int,
    val skippedOtherKinds: Int,
    val skippedLines: Int,
    val epgUrl: String?,
)

/**
 * Why an import failed. The message never contains the URL, so it is safe to show and to log.
 *
 * It extends RuntimeException on purpose: it is thrown inside a Room transaction (to roll it back),
 * and Room passes runtime exceptions through unchanged but wraps any other exception in a generic
 * "Exception in transaction" RuntimeException, which would hide the reason.
 */
class ImportFailure(
    val reason: Reason,
    val httpCode: Int? = null,
    cause: Throwable? = null,
) : RuntimeException(if (httpCode != null) "${reason.name} $httpCode" else reason.name, cause) {

    enum class Reason { InvalidUrl, Network, Http, Auth, EmptyPlaylist, TooBig, Storage, Unknown }
}
