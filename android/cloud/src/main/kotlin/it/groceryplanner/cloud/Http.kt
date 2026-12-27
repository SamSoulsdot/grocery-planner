package it.groceryplanner.cloud

import it.groceryplanner.core.model.AppJson
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.coroutines.executeAsync

/** Indirizzi pubblici del server. Vuoti: l'app lavora solo sul telefono. */
data class CloudConfig(val apiUrl: String, val authUrl: String, val publishableKey: String) {
    val apiEnabled: Boolean get() = apiUrl.toHttpUrlOrNull() != null
    val authEnabled: Boolean get() = apiEnabled && authUrl.toHttpUrlOrNull() != null && publishableKey.isNotBlank()
}

/** Errori con un messaggio già adatto all'utente. */
sealed class CloudException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class NotConfigured : CloudException("Il servizio online non è configurato in questa versione dell'app")
    class Offline(cause: Throwable) : CloudException("Connessione assente. I dati sul telefono restano disponibili", cause)
    class SignedOut(cause: Throwable? = null) : CloudException("Sessione scaduta. Accedi di nuovo per sincronizzare", cause)
    class Unavailable(val code: Int) : CloudException("Servizio temporaneamente non disponibile")
    class Rejected(message: String) : CloudException(message)
    class Unreadable(cause: Throwable) : CloudException("Risposta del server non riconosciuta", cause)

    /** Riprovare più tardi ha senso. */
    val temporary: Boolean get() = this is Offline || this is Unavailable
}

internal val JSON_TYPE = "application/json".toMediaType()

internal fun jsonBody(value: JsonElement): RequestBody = value.toString().toRequestBody(JSON_TYPE)

internal fun url(base: String, path: String): HttpUrl.Builder =
    (base.trimEnd('/') + path).toHttpUrlOrNull()?.newBuilder() ?: throw CloudException.NotConfigured()

/** Senza rete si arrende in 10 secondi; attende di più la risposta, perché un server gratuito può doversi risvegliare. */
fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(75, TimeUnit.SECONDS)
    .callTimeout(90, TimeUnit.SECONDS)
    .build()

internal class Answer(val code: Int, val headers: okhttp3.Headers, val body: String) {
    val ok: Boolean get() = code in 200..299

    inline fun <reified T> decode(): T = try {
        AppJson.decodeFromString<T>(body)
    } catch (error: SerializationException) {
        throw CloudException.Unreadable(error)
    } catch (error: IllegalArgumentException) {
        throw CloudException.Unreadable(error)
    }
}

internal suspend fun OkHttpClient.send(request: Request): Answer = try {
    newCall(request).executeAsync().use { response: Response ->
        withContext(Dispatchers.IO) { Answer(response.code, response.headers, response.body.string()) }
    }
} catch (error: IOException) {
    throw CloudException.Offline(error)
}
