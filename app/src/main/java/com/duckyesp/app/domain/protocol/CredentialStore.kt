package com.duckyesp.app.domain.protocol

class StoredCredentials(val salt: ByteArray, val key: ByteArray)

interface CredentialStore {
    suspend fun load(address: String): StoredCredentials?
    suspend fun save(address: String, credentials: StoredCredentials)
    suspend fun clear(address: String)
}
