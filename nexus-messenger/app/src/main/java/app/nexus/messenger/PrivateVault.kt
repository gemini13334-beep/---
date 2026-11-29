package app.nexus.messenger

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class PrivateVault(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "nexus-vault.bin"))
    private val alias = "nexus_private_notes_v2"
    private val legacyAlias = "nexus_private_notes_v1"
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(300, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
                .build())
        }.generateKey()
    }
    @Synchronized fun save(note: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(note.toByteArray(Charsets.UTF_8))
        val stream = file.startWrite()
        try {
            stream.write(byteArrayOf(2, cipher.iv.size.toByte()))
            stream.write(cipher.iv)
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (e: Exception) { file.failWrite(stream); throw e }
    }
    @Synchronized fun read(): String {
        val data = try { file.readFully() } catch (_: java.io.FileNotFoundException) { return "" }
        val legacy = data.firstOrNull()?.toInt() == 12
        val offset = if (legacy) 1 else 2
        require(data.size >= offset + 28 && (legacy || (data[0].toInt() == 2 && data[1].toInt() == 12)))
        val decryptKey = if (legacy) {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            store.getKey(legacyAlias, null) as? SecretKey ?: error("Legacy key unavailable")
        } else key()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, decryptKey, GCMParameterSpec(128, data.copyOfRange(offset,offset+12)))
        val note = cipher.doFinal(data.copyOfRange(offset+12,data.size)).toString(Charsets.UTF_8)
        if (legacy) {
            save(note)
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(legacyAlias) }
        }
        return note
    }
}
