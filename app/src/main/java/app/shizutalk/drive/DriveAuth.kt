package app.shizutalk.drive

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

object DriveAuth {
    const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    private const val GOOGLE = "com.google"

    sealed interface Result {
        data class Granted(val token: String, val email: String?) : Result {
            override fun toString(): String = "Granted(token=<redacted>, email=$email)"
        }
        data class NeedsConsent(val intent: PendingIntent) : Result
        data class Failed(val code: Int, val message: String?) : Result {
            val transient: Boolean get() = code == CommonStatusCodes.NETWORK_ERROR || code == CommonStatusCodes.TIMEOUT ||
                code == CommonStatusCodes.INTERNAL_ERROR || code == CommonStatusCodes.INTERRUPTED
            val canceled: Boolean get() = code == CommonStatusCodes.CANCELED
        }
    }

    private fun request(account: String?): AuthorizationRequest {
        val builder = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE)))
        if (!account.isNullOrBlank()) builder.setAccount(Account(account, GOOGLE))
        return builder.build()
    }

    private fun read(r: AuthorizationResult): Result {
        val intent = r.pendingIntent
        val token = r.accessToken
        return when {
            r.hasResolution() && intent != null -> Result.NeedsConsent(intent)
            token != null -> Result.Granted(token, runCatching { r.toGoogleSignInAccount()?.email }.getOrNull())
            else -> Result.Failed(CommonStatusCodes.ERROR, null)
        }
    }

    private fun failed(e: Throwable): Result.Failed {
        val cause = (e as? ExecutionException)?.cause ?: e
        return when (cause) {
            is ApiException -> Result.Failed(cause.statusCode, cause.message)
            is TimeoutException -> Result.Failed(CommonStatusCodes.TIMEOUT, cause.message)
            else -> Result.Failed(CommonStatusCodes.ERROR, cause.message ?: cause.javaClass.simpleName)
        }
    }

    suspend fun authorize(context: Context, account: String?): Result = try {
        read(Identity.getAuthorizationClient(context).authorize(request(account)).await())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        failed(e)
    }

    fun authorizeBlocking(context: Context, account: String?): Result = try {
        read(Tasks.await(Identity.getAuthorizationClient(context).authorize(request(account)), 30, TimeUnit.SECONDS))
    } catch (e: Exception) {
        failed(e)
    }

    fun fromIntent(context: Context, data: Intent?): Result = try {
        read(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))
    } catch (e: Exception) {
        failed(e)
    }

    fun clearBlocking(context: Context, token: String) {
        runCatching {
            Tasks.await(Identity.getAuthorizationClient(context).clearToken(ClearTokenRequest.builder().setToken(token).build()), 15, TimeUnit.SECONDS)
        }
    }

    suspend fun revoke(context: Context, account: String?): Boolean {
        if (account.isNullOrBlank()) return false
        return try {
            val request = RevokeAccessRequest.builder().setAccount(Account(account, GOOGLE)).setScopes(listOf(Scope(SCOPE))).build()
            Identity.getAuthorizationClient(context).revokeAccess(request).await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }
}

class GoogleTokens(private val context: Context, private val account: String?, first: String? = null) : TokenSource {
    @Volatile private var current: String? = first

    override fun token(): String = current ?: fetch()

    override fun refresh(stale: String): String {
        DriveAuth.clearBlocking(context, stale)
        current = null
        return fetch()
    }

    private fun fetch(): String = when (val r = DriveAuth.authorizeBlocking(context, account)) {
        is DriveAuth.Result.Granted -> r.token.also { current = it }
        is DriveAuth.Result.NeedsConsent -> throw DriveError(DriveError.Kind.AUTH, "consent needed")
        is DriveAuth.Result.Failed -> throw DriveError(
            if (r.transient) DriveError.Kind.TRANSIENT else DriveError.Kind.AUTH,
            r.message ?: "authorization failed (${r.code})",
            r.code,
        )
    }
}
