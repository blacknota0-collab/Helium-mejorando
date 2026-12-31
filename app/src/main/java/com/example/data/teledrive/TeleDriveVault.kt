package com.example.data.teledrive

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.data.ai.cloud.CloudAiProvider
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class TeleDriveVaultSnapshot(
    val hasTelegramApiId: Boolean = false,
    val apiIdMasked: String = "",
    val hasTelegramApiHash: Boolean = false,
    val apiHashMasked: String = "",
    val hasTdLibDbKey: Boolean = false,
    val tdLibDbKeyFingerprint: String = "",
    val biometricLockEnabled: Boolean = false,
    val screenShieldEnabled: Boolean = true,
    val configuredProviders: Set<CloudAiProvider> = emptySet(),
    val providerKeyPreviews: Map<CloudAiProvider, String> = emptyMap(),
    val providerEnabled: Map<CloudAiProvider, Boolean> = emptyMap(),
    val providerModels: Map<CloudAiProvider, String> = emptyMap(),
    val providerOrder: List<CloudAiProvider> = CloudAiProvider.entries,
)

/**
 * Zero-dependency hardware-backed AES-256-GCM vault storing TeleDrive credentials,
 * the random 32-byte TDLib database encryption key, and optional Cloud AI provider API keys.
 *
 * Security guarantees:
 * - Master key lives strictly inside Android Keystore (never exported, never written to BuildConfig).
 * - Encrypted file stored inside `noBackupFilesDir` (excluded from cloud backup & device transfer).
 * - Zero plaintext fallback: if decryption fails, callers get an empty state instead of crashing or leaking.
 */
class TeleDriveVault(private val context: Context) {

    private val vaultFile: File
        get() = File(context.applicationContext.noBackupFilesDir, VAULT_FILE_NAME)

    @Synchronized
    fun loadSnapshot(): TeleDriveVaultSnapshot {
        val json = readVaultJson()
        val apiId = json.optString(KEY_API_ID)
        val apiHash = json.optString(KEY_API_HASH)
        val dbKey = json.optString(KEY_TDLIB_DB_KEY)
        val keysObj = json.optJSONObject(KEY_AI_KEYS) ?: JSONObject()
        val enabledObj = json.optJSONObject(KEY_AI_ENABLED) ?: JSONObject()
        val modelsObj = json.optJSONObject(KEY_AI_MODELS) ?: JSONObject()

        val configured = mutableSetOf<CloudAiProvider>()
        val previews = mutableMapOf<CloudAiProvider, String>()
        val enabledMap = mutableMapOf<CloudAiProvider, Boolean>()
        val modelMap = mutableMapOf<CloudAiProvider, String>()

        for (provider in CloudAiProvider.entries) {
            val rawKey = keysObj.optString(provider.id)
            if (rawKey.isNotBlank()) {
                configured += provider
                previews[provider] = maskSecret(rawKey)
            }
            enabledMap[provider] = enabledObj.optBoolean(provider.id, true)
            val customModel = modelsObj.optString(provider.id).trim()
            modelMap[provider] = customModel.ifBlank { provider.defaultModel }
        }

        return TeleDriveVaultSnapshot(
            hasTelegramApiId = apiId.isNotBlank(),
            apiIdMasked = maskSecret(apiId),
            hasTelegramApiHash = apiHash.isNotBlank(),
            apiHashMasked = maskSecret(apiHash),
            hasTdLibDbKey = dbKey.isNotBlank(),
            tdLibDbKeyFingerprint = dbKey.takeLast(6).takeIf { it.isNotBlank() }.orEmpty(),
            biometricLockEnabled = json.optBoolean(KEY_BIOMETRIC_LOCK, false),
            screenShieldEnabled = json.optBoolean(KEY_SCREEN_SHIELD, true),
            configuredProviders = configured,
            providerKeyPreviews = previews,
            providerEnabled = enabledMap,
            providerModels = modelMap,
            providerOrder = readProviderOrder(json),
        )
    }

    @Synchronized
    fun ensureTdLibDbKeyExists(): String {
        val json = readVaultJson()
        val existing = json.optString(KEY_TDLIB_DB_KEY)
        if (existing.isNotBlank()) return existing
        val randomBytes = ByteArray(32)
        SecureRandom().nextBytes(randomBytes)
        val newKey = Base64.encodeToString(randomBytes, Base64.NO_WRAP)
        json.put(KEY_TDLIB_DB_KEY, newKey)
        writeVaultJson(json)
        return newKey
    }

    @Synchronized
    fun rotateTdLibDbKey(): String {
        val json = readVaultJson()
        val randomBytes = ByteArray(32)
        SecureRandom().nextBytes(randomBytes)
        val newKey = Base64.encodeToString(randomBytes, Base64.NO_WRAP)
        json.put(KEY_TDLIB_DB_KEY, newKey)
        writeVaultJson(json)
        return newKey
    }

    @Synchronized
    fun saveTelegramCredentials(apiId: Int, apiHash: String) {
        require(apiId in 10_000..999_999_999) { "El api_id debe ser un número válido de my.telegram.org." }
        val cleanHash = apiHash.trim().lowercase()
        require(TeleDriveValidators.isValidApiHash(cleanHash)) {
            "El api_hash debe tener exactamente 32 caracteres hexadecimales."
        }
        val json = readVaultJson()
        json.put(KEY_API_ID, apiId.toString())
        json.put(KEY_API_HASH, cleanHash)
        if (json.optString(KEY_TDLIB_DB_KEY).isBlank()) {
            val randomBytes = ByteArray(32)
            SecureRandom().nextBytes(randomBytes)
            json.put(KEY_TDLIB_DB_KEY, Base64.encodeToString(randomBytes, Base64.NO_WRAP))
        }
        writeVaultJson(json)
    }

    @Synchronized
    fun getTelegramCredentials(): Pair<Int, String>? {
        val json = readVaultJson()
        val id = json.optString(KEY_API_ID).toIntOrNull() ?: return null
        val hash = json.optString(KEY_API_HASH).takeIf { TeleDriveValidators.isValidApiHash(it) } ?: return null
        return id to hash
    }

    @Synchronized
    fun setBiometricLockEnabled(enabled: Boolean) {
        val json = readVaultJson()
        json.put(KEY_BIOMETRIC_LOCK, enabled)
        writeVaultJson(json)
    }

    @Synchronized
    fun setScreenShieldEnabled(enabled: Boolean) {
        val json = readVaultJson()
        json.put(KEY_SCREEN_SHIELD, enabled)
        writeVaultJson(json)
    }

    @Synchronized
    fun saveProviderKey(provider: CloudAiProvider, rawApiKey: String) {
        val clean = rawApiKey.trim()
        require(clean.length in 10..512 && clean.none { it.isWhitespace() || it.code < 0x20 }) {
            "La clave API no tiene un formato válido."
        }
        val json = readVaultJson()
        val keysObj = json.optJSONObject(KEY_AI_KEYS) ?: JSONObject()
        keysObj.put(provider.id, clean)
        json.put(KEY_AI_KEYS, keysObj)
        writeVaultJson(json)
    }

    @Synchronized
    fun getProviderKey(provider: CloudAiProvider): String? {
        val json = readVaultJson()
        return json.optJSONObject(KEY_AI_KEYS)?.optString(provider.id)?.takeIf { it.isNotBlank() }
    }

    @Synchronized
    fun removeProviderKey(provider: CloudAiProvider) {
        val json = readVaultJson()
        json.optJSONObject(KEY_AI_KEYS)?.remove(provider.id)
        writeVaultJson(json)
    }

    @Synchronized
    fun setProviderEnabled(provider: CloudAiProvider, enabled: Boolean) {
        val json = readVaultJson()
        val enabledObj = json.optJSONObject(KEY_AI_ENABLED) ?: JSONObject()
        enabledObj.put(provider.id, enabled)
        json.put(KEY_AI_ENABLED, enabledObj)
        writeVaultJson(json)
    }

    @Synchronized
    fun setProviderModel(provider: CloudAiProvider, rawModel: String) {
        val clean = rawModel.trim().take(120)
        require(clean.isNotEmpty() && clean.none { it.isWhitespace() || it.code < 0x20 }) {
            "Nombre de modelo inválido."
        }
        val json = readVaultJson()
        val modelsObj = json.optJSONObject(KEY_AI_MODELS) ?: JSONObject()
        modelsObj.put(provider.id, clean)
        json.put(KEY_AI_MODELS, modelsObj)
        writeVaultJson(json)
    }

    @Synchronized
    fun clearAllSecrets() {
        runCatching {
            if (vaultFile.exists()) vaultFile.delete()
        }
    }

    private fun readProviderOrder(json: JSONObject): List<CloudAiProvider> {
        val arr = json.optJSONArray(KEY_AI_ORDER) ?: return CloudAiProvider.entries
        val parsed = buildList {
            for (i in 0 until arr.length()) {
                val id = arr.optString(i)
                CloudAiProvider.entries.firstOrNull { it.id == id }?.let { add(it) }
            }
        }
        val missing = CloudAiProvider.entries.filterNot { it in parsed }
        return (parsed + missing).distinct()
    }

    private fun readVaultJson(): JSONObject {
        val file = vaultFile
        if (!file.exists()) return JSONObject()
        return runCatching {
            val raw = file.readBytes()
            if (raw.size <= GCM_IV_BYTES + 16) return JSONObject()
            val iv = raw.copyOfRange(0, GCM_IV_BYTES)
            val cipherText = raw.copyOfRange(GCM_IV_BYTES, raw.size)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            val plain = cipher.doFinal(cipherText).toString(Charsets.UTF_8)
            JSONObject(plain)
        }.getOrElse {
            JSONObject()
        }
    }

    private fun writeVaultJson(json: JSONObject) {
        val file = vaultFile
        file.parentFile?.mkdirs()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        val tmp = File(file.parentFile, "${VAULT_FILE_NAME}.tmp")
        tmp.outputStream().use { out ->
            out.write(iv)
            out.write(encrypted)
            out.flush()
            runCatching { out.fd.sync() }
        }
        if (!tmp.renameTo(file)) {
            file.writeBytes(iv + encrypted)
            tmp.delete()
        }
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        // Prefer dedicated tamper-resistant StrongBox hardware (Galaxy S24 Ultra Knox Vault) when available.
        val hasStrongBox = runCatching {
            context.applicationContext.packageManager.hasSystemFeature(
                android.content.pm.PackageManager.FEATURE_STRONGBOX_KEYSTORE,
            )
        }.getOrDefault(false)
        if (hasStrongBox) {
            runCatching { return generateAesMasterKey(strongBox = true) }
        }
        return generateAesMasterKey(strongBox = false)
    }

    private fun generateAesMasterKey(strongBox: Boolean): SecretKey {
        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val specBuilder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
        if (strongBox) {
            specBuilder.setIsStrongBoxBacked(true)
        }
        keyGen.init(specBuilder.build())
        return keyGen.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "chatlocal_teledrive_master_key"
        private const val VAULT_FILE_NAME = "teledrive_vault.enc"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128

        private const val KEY_API_ID = "tg_api_id"
        private const val KEY_API_HASH = "tg_api_hash"
        private const val KEY_TDLIB_DB_KEY = "tdlib_db_key"
        private const val KEY_BIOMETRIC_LOCK = "biometric_lock"
        private const val KEY_SCREEN_SHIELD = "screen_shield"
        private const val KEY_AI_KEYS = "ai_keys"
        private const val KEY_AI_ENABLED = "ai_enabled"
        private const val KEY_AI_MODELS = "ai_models"
        private const val KEY_AI_ORDER = "ai_order"

        fun maskSecret(value: String): String {
            val clean = value.trim()
            if (clean.isEmpty()) return ""
            return if (clean.length <= 4) "••••" else "••••${clean.takeLast(4)}"
        }
    }
}
