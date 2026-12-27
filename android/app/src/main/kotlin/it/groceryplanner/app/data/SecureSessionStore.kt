package it.groceryplanner.app.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import it.groceryplanner.cloud.Session
import it.groceryplanner.cloud.SessionStore
import it.groceryplanner.core.model.AppJson
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Cifra e decifra testo. */
interface TextCipher {
    fun encrypt(text: String): String

    /** null se il testo non è decifrabile, per esempio perché la chiave non esiste più. */
    fun decrypt(text: String): String?
}

/** AES-256-GCM con chiave non esportabile dell'Android Keystore. */
class KeystoreCipher : TextCipher {
    private fun key(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
            init(spec)
            generateKey()
        }
    }

    override fun encrypt(text: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.encodeToByteArray()), Base64.NO_WRAP)
    }

    override fun decrypt(text: String): String? = try {
        val bytes = Base64.decode(text, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
        cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "grocery-session"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}

class SecureSessionStore(private val settings: SettingDao, private val cipher: TextCipher) : SessionStore {
    val session: Flow<Session?> = settings.observe(KEY).distinctUntilChanged().map { it?.let(::decode) }.flowOn(Dispatchers.IO)

    override suspend fun read(): Session? = withContext(Dispatchers.IO) { settings.get(KEY)?.let(::decode) }

    override suspend fun write(session: Session?) = withContext(Dispatchers.IO) {
        if (session == null) settings.remove(KEY)
        else settings.put(SettingRow(KEY, cipher.encrypt(AppJson.encodeToString(Session.serializer(), session))))
    }

    private fun decode(value: String): Session? = try {
        cipher.decrypt(value)?.let { AppJson.decodeFromString(Session.serializer(), it) }
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        const val KEY = "session"
    }
}
