package com.bookos.player.discord

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Only authenticated ciphertext is stored; the key never leaves Android Keystore. */
internal class BovedaDiscord(contexto: Context, aplicacion: String) {
    private val archivo = AtomicFile(File(contexto.noBackupFilesDir, "discord-$aplicacion.bin"))
    private val alias = "bookos.player.discord.$aplicacion"
    private val aad = "bookos.player.discord:$aplicacion:v1".toByteArray()

    private fun almacen() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun leer(): ByteArray? {
        val cifrado = try { archivo.openRead().use { entrada ->
            val bytes = ByteArray(8193)
            var total = 0
            while (total < bytes.size) {
                val n = entrada.read(bytes, total, bytes.size - total)
                if (n <= 0) break
                total += n
            }
            bytes.copyOf(total)
        } }
            catch (_: FileNotFoundException) {
                if (archivo.baseFile.exists()) throw IllegalStateException()
                return null
            }
        require(cifrado.size in 30..8192 && cifrado[0] == 1.toByte())
        val llave = almacen().getKey(alias, null) as? SecretKey ?: error("discord_key_unavailable")
        return Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, llave, GCMParameterSpec(128, cifrado, 1, 12))
            updateAAD(aad)
            doFinal(cifrado, 13, cifrado.size - 13).also { require(valida(it)) }
        }
    }

    fun guardar(secreto: ByteArray) {
        require(valida(secreto))
        val llave = almacen().getKey(alias, null) as? SecretKey ?:
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(KeyGenParameterSpec.Builder(alias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build())
                generateKey()
            }
        val cifrador = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, llave)
            updateAAD(aad)
        }
        check(cifrador.iv.size == 12)
        val datos = cifrador.doFinal(secreto)
        val salida = archivo.startWrite()
        try {
            salida.write(1)
            salida.write(cifrador.iv)
            salida.write(datos)
            archivo.finishWrite(salida)
        } catch (e: Exception) {
            archivo.failWrite(salida)
            throw e
        }
    }

    fun borrar() {
        archivo.delete()
        almacen().deleteEntry(alias)
        check(!archivo.baseFile.exists())
    }

    companion object {
        fun valida(bytes: ByteArray) = bytes.size in 1..4096 && bytes.all { it.toInt() in 33..126 }
    }
}
