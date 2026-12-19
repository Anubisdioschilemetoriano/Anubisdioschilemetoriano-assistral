package org.anubisblack.assistral.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Cifra secretos (la API key) con una clave AES-256-GCM que vive en el AndroidKeyStore y nunca sale
 * del hardware/TEE. Antes la clave se guardaba en claro en SharedPreferences.
 *
 * Todo falla CERRADO y sin reventar la app: si el Keystore no responde, [seal] devuelve null y quien
 * llama NO persiste el secreto (mejor pedirlo otra vez que guardarlo en claro); [open] devuelve null.
 * Formato del texto sellado: `v1:` + Base64(iv[12] ‖ ciphertext+tag).
 */
object SecretBox {
    private const val PROVIDER = "AndroidKeyStore"
    private const val ALIAS = "assistral.secretbox.v1"
    private const val PREFIX = "v1:"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun seal(plain: String): String? = runCatching {
        if (plain.isEmpty()) return@runCatching ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val iv = cipher.iv
        check(iv.size == IV_BYTES) { "IV inesperado" }
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        PREFIX + Base64.getEncoder().encodeToString(iv + ct)
    }.getOrNull()

    fun open(sealed: String): String? = runCatching {
        if (sealed.isEmpty()) return@runCatching ""
        require(sealed.startsWith(PREFIX)) { "formato desconocido" }
        val raw = Base64.getDecoder().decode(sealed.removePrefix(PREFIX))
        require(raw.size > IV_BYTES) { "contenido truncado" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, raw, 0, IV_BYTES))
        }
        String(cipher.doFinal(raw, IV_BYTES, raw.size - IV_BYTES), Charsets.UTF_8)
    }.getOrNull()
}
