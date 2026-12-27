package it.groceryplanner.cloud

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class Session(
    val userId: String,
    val email: String,
    val accessToken: String,
    val refreshToken: String,
    /** Secondi dall'epoca. */
    val expiresAt: Long,
) {
    override fun toString(): String = "Session(userId=$userId)" // i token non devono finire nei log
}

/** Conservazione della sessione; nell'app è cifrata con una chiave dell'Android Keystore. */
interface SessionStore {
    suspend fun read(): Session?
    suspend fun write(session: Session?)
}

sealed interface SignUpResult {
    data class SignedIn(val session: Session) : SignUpResult
    data object ConfirmEmail : SignUpResult
}

/** Client minimo delle API REST di Supabase Auth. */
class AuthClient(
    private val config: CloudConfig,
    private val http: OkHttpClient,
    private val store: SessionStore,
    private val now: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    private val refreshing = Mutex()

    suspend fun signUp(email: String, password: String): SignUpResult {
        val answer = post("/auth/v1/signup", credentials(email, password))
        val body = answer.decode<TokenResponse>()
        if (body.accessToken == null) return SignUpResult.ConfirmEmail
        return SignUpResult.SignedIn(save(body))
    }

    suspend fun signIn(email: String, password: String): Session =
        save(post("/auth/v1/token?grant_type=password", credentials(email, password)).decode())

    suspend fun resetPassword(email: String) {
        post("/auth/v1/recover", buildJsonObject { put("email", email.trim()) })
    }

    /** La sessione locale termina sempre, anche senza rete. */
    suspend fun signOut() {
        val session = store.read()
        store.write(null)
        if (session != null) {
            try {
                post("/auth/v1/logout?scope=local", JsonObject(emptyMap()), session.accessToken)
            } catch (_: CloudException) {
                // Il token residuo scade da solo.
            }
        }
    }

    /** Token valido, rinnovato se sta per scadere. Le chiamate concorrenti condividono un solo rinnovo. */
    suspend fun accessToken(forceRefresh: Boolean = false, rejected: String? = null): String = refreshing.withLock {
        val session = store.read() ?: throw CloudException.SignedOut()
        val stillGood = session.expiresAt - now() > REFRESH_MARGIN_SECONDS
        if (stillGood && !(forceRefresh && session.accessToken == rejected)) return session.accessToken
        try {
            val answer = post("/auth/v1/token?grant_type=refresh_token", buildJsonObject { put("refresh_token", session.refreshToken) })
            save(answer.decode(), session.email).accessToken
        } catch (error: CloudException.Rejected) {
            store.write(null)
            throw CloudException.SignedOut(error)
        }
    }

    private fun credentials(email: String, password: String) = buildJsonObject {
        put("email", email.trim())
        put("password", password)
    }

    private suspend fun save(body: TokenResponse, knownEmail: String = ""): Session {
        val session = try {
            Session(
                userId = body.user!!.id, email = body.user.email ?: knownEmail, accessToken = body.accessToken!!,
                refreshToken = body.refreshToken!!, expiresAt = body.expiresAt ?: (now() + body.expiresIn!!),
            )
        } catch (error: NullPointerException) {
            throw CloudException.Unreadable(error)
        }
        store.write(session)
        return session
    }

    private suspend fun post(path: String, body: JsonObject, token: String? = null): Answer {
        if (!config.authEnabled) throw CloudException.NotConfigured()
        val request = Request.Builder().url(url(config.authUrl, path).build())
            .header("apikey", config.publishableKey)
            .apply { token?.let { header("Authorization", "Bearer $it") } }
            .post(jsonBody(body)).build()
        val answer = http.send(request)
        if (answer.ok) return answer
        if (answer.code >= 500) throw CloudException.Unavailable(answer.code)
        val error = try {
            answer.decode<ErrorResponse>()
        } catch (_: CloudException.Unreadable) {
            ErrorResponse()
        }
        throw CloudException.Rejected(message(answer.code, error.errorCode ?: error.error))
    }

    private fun message(status: Int, code: String?): String = when (code) {
        "invalid_credentials", "invalid_grant" -> "Email o password non corretti"
        "email_not_confirmed" -> "Conferma prima l'indirizzo con il link ricevuto per email"
        "user_already_exists", "email_exists" -> "Esiste già un account con questa email"
        "weak_password" -> "Password troppo debole: usa almeno 8 caratteri con lettere e numeri"
        "email_address_invalid", "validation_failed" -> "Controlla l'indirizzo email"
        "signup_disabled" -> "Le nuove registrazioni non sono attive"
        "over_email_send_rate_limit", "over_request_rate_limit" -> "Troppi tentativi. Riprova fra qualche minuto"
        else -> if (status == 429) "Troppi tentativi. Riprova fra qualche minuto" else "Accesso non riuscito. Riprova"
    }

    @Serializable
    private data class TokenResponse(
        @SerialName("access_token") val accessToken: String? = null,
        @SerialName("refresh_token") val refreshToken: String? = null,
        @SerialName("expires_in") val expiresIn: Long? = null,
        @SerialName("expires_at") val expiresAt: Long? = null,
        val user: User? = null,
    )

    @Serializable
    private data class User(val id: String, val email: String? = null)

    @Serializable
    private data class ErrorResponse(@SerialName("error_code") val errorCode: String? = null, val error: String? = null)

    private companion object {
        const val REFRESH_MARGIN_SECONDS = 60
    }
}
