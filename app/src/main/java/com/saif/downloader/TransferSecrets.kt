package com.saif.downloader

import android.app.DownloadManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val ALIAS = "velox.transfer.request.v1"
private const val ENVELOPE = "protectedRequestV1"
private val requestFields = listOf("url", "audioTrack", "referer", "userAgent", "dashKey", "validator")
private const val IV_BYTES = 12

private fun loadTransferKey(): SecretKey {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
    check(!store.containsAlias(ALIAS)) { "Download key unavailable" }
    val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setKeySize(256)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .build()
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        .apply { init(spec) }.generateKey()
}

// All calls are serialized by StreamStore.lock. Keep mutable progress outside the
// envelope so a progress write does not require another Keystore operation.
internal class TransferSecrets(keyProvider: () -> SecretKey = ::loadTransferKey) {
    private val key by lazy(keyProvider)
    private data class Cached(val plaintext: String, val envelope: String)
    private val recent = object : LinkedHashMap<Long, Cached>(16, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Cached>?) = size > 32
    }

    private fun associatedData(id: Long) = "velox/stream_jobs/v1/$id".toByteArray()
    fun forget(id: Long) { recent.remove(id) }
    fun legacy(record: JSONObject) = !record.has(ENVELOPE) && requestFields.any { record.has(it) }

    fun hideRequest(record: JSONObject) {
        requestFields.forEach { record.remove(it) }
        record.remove(ENVELOPE)
        record.put("sourceLocked", true)
    }

    fun forImport(id: Long, saved: JSONObject): JSONObject {
        if (!saved.has(ENVELOPE)) return JSONObject(encode(id, saved))
        // Preserve the existing ID-bound ciphertext even when Keystore is locked.
        // Never pass a sealed row through encode() as if it were decrypted.
        require(saved.getString(ENVELOPE).isNotBlank() && requestFields.none { saved.has(it) })
        if (saved.optBoolean("private")) {
            saved.remove("site")
            saved.remove("icon")
            if (saved.optInt("status") == DownloadManager.STATUS_SUCCESSFUL) saved.remove(ENVELOPE)
        }
        return saved
    }

    private fun seal(id: Long, text: String): String {
        recent[id]?.takeIf { it.plaintext == text }?.let { return it.envelope }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(associatedData(id))
        val iv = cipher.iv
        check(iv.size == IV_BYTES)
        val encoded = Base64.getEncoder().encodeToString(iv + cipher.doFinal(text.toByteArray()))
        recent[id] = Cached(text, encoded)
        return encoded
    }

    private fun open(id: Long, encoded: String): String {
        recent[id]?.takeIf { it.envelope == encoded }?.let { return it.plaintext }
        val bytes = Base64.getDecoder().decode(encoded)
        require(bytes.size >= IV_BYTES + 16)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, IV_BYTES))
        cipher.updateAAD(associatedData(id))
        return String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
            .also { recent[id] = Cached(it, encoded) }
    }

    fun encode(id: Long, record: JSONObject): String {
        val saved = JSONObject()
        val complete = record.optInt("status") == DownloadManager.STATUS_SUCCESSFUL
        val privateMode = record.optBoolean("private")
        for (field in record.keys()) {
            if (field in requestFields || field == ENVELOPE) continue
            if (privateMode && (field == "site" || field == "icon")) continue
            if (complete && field in listOf("Video", "Audio", "trackSet")) continue
            val value = record.get(field)
            if (field == "detail" && value is String && value.contains("://")) {
                saved.put(field, "Transfer failed. Check the source and try again.")
            } else saved.put(field, value)
        }
        val payload = JSONObject()
        for (field in requestFields) {
            if (complete && (privateMode || field != "url")) continue
            if (!record.isNull(field)) payload.put(field, record.getString(field))
        }
        if (payload.length() != 0) saved.put(ENVELOPE, seal(id, payload.toString()))
        else forget(id)
        return saved.toString()
    }

    fun decode(id: Long, saved: JSONObject): JSONObject {
        if (!saved.has(ENVELOPE)) return saved
        val payload = JSONObject(open(id, saved.getString(ENVELOPE)))
        saved.remove(ENVELOPE)
        for (field in requestFields) {
            saved.remove(field)
            if (payload.has(field)) saved.put(field, payload.getString(field))
        }
        return saved
    }
}
