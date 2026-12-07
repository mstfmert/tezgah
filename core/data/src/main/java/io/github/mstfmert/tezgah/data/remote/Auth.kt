package io.github.mstfmert.tezgah.data.remote

import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.Route
import retrofit2.Invocation
import java.io.IOException
import java.lang.reflect.Method

private const val AUTHORIZATION = "Authorization"
private const val BEARER = "Bearer "
private const val HTTP_UNAUTHORIZED = 401

private val Request.apiMethod: Method? get() = tag(Invocation::class.java)?.method()
private val Request.isPublic get() = apiMethod?.isAnnotationPresent(Public::class.java) ?: true
private val Request.isOptionalAuth get() = apiMethod?.isAnnotationPresent(OptionalAuth::class.java) ?: false

/**
 * Adds the access token to API calls. Requests that don't come from [TezgahService] (images,
 * the chat WebSocket) and [Public] calls go out untouched. A call that needs a session while
 * signed out is answered with a 401 here, without reaching the network.
 */
class AuthInterceptor(private val tokens: () -> TokenManager) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.isPublic) return chain.proceed(request)
        val token = blockingTokenCall { tokens().accessToken() }
        return when {
            token != null -> chain.proceed(request.newBuilder().header(AUTHORIZATION, BEARER + token).build())
            request.isOptionalAuth -> chain.proceed(request)
            else -> notSignedIn(request)
        }
    }

    private fun notSignedIn(request: Request): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(HTTP_UNAUTHORIZED)
        .message("Not signed in")
        .body("""{"code":"unauthorized","message":"Not signed in"}""".toResponseBody("application/json".toMediaType()))
        .build()
}

/**
 * Called by OkHttp when the server answers 401: refreshes the token once and retries with the
 * new one. When the session can't be refreshed, an optional-auth call is retried signed out and
 * any other call gives up, so the caller sees the 401.
 */
class TokenAuthenticator(private val tokens: () -> TokenManager) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        val request = response.request
        val failed = request.header(AUTHORIZATION)?.removePrefix(BEARER) ?: return null
        // Only one retry: a second 401 means the new token was rejected too.
        if (response.priorResponse != null) return null
        val fresh = blockingTokenCall { tokens().refresh(failed) }
        return when {
            fresh != null -> request.newBuilder().header(AUTHORIZATION, BEARER + fresh).build()
            request.isOptionalAuth -> request.newBuilder().removeHeader(AUTHORIZATION).build()
            else -> null
        }
    }
}

/**
 * OkHttp calls interceptors and authenticators on its own threads and only expects IOExceptions
 * from them, so a failed refresh (an [ApiError] other than 401) is reported as one.
 */
@Suppress("TooGenericExceptionCaught") // Anything else would crash OkHttp's dispatcher thread.
private fun <T> blockingTokenCall(block: suspend () -> T): T = try {
    runBlocking { block() }
} catch (e: IOException) {
    throw e
} catch (e: Exception) {
    throw IOException("Could not refresh the session", e)
}
