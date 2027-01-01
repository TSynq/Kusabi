package app.kusabi.feature.patcher.domain

data class KeptOriginal(val version: String, val bytes: Long)

interface OriginalAppRepository {
    /** Whether to keep the original. Enabled until the user turns it off. */
    fun isKeeping(): Boolean

    suspend fun kept(): KeptOriginal?

    suspend fun setKeeping(keep: Boolean)
}
