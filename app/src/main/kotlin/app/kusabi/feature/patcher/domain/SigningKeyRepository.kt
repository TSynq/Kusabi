package app.kusabi.feature.patcher.domain

interface SigningKeyRepository {
    suspend fun exists(): Boolean
    suspend fun backUp(uri: String)
    suspend fun restore(uri: String)
}

class InvalidSigningKeyBackup : Exception()
