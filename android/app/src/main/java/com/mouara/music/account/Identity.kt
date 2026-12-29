package com.mouara.music.account

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.gms.tasks.Task
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.GoogleAuthProvider
import com.mouara.music.BuildConfig
import com.mouara.music.core.Lang
import com.mouara.music.geng.CloudError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Who somebody is. The app talks to this and never to Firebase itself, so that tests can make people up. Failures are [CloudError]s. */
interface Identity {
    val uid: StateFlow<String?>
    val mail: StateFlow<String>
    /** False for accounts that only ever came in with Google. */
    val hasSecret: Boolean

    suspend fun signUp(mail: String, secret: String)
    suspend fun signIn(mail: String, secret: String)
    suspend fun google(idToken: String)
    /** Sends the letter with a link to choose a new password. Never tells whether the address is known. */
    suspend fun forgot(mail: String)

    /** Once more, right before something that cannot be undone. */
    suspend fun confirm(secret: String)
    suspend fun confirmGoogle(idToken: String)
    suspend fun changeSecret(new: String)
    suspend fun delete()
    fun signOut()

    /** What the database wants to see with every request. Null when nobody is signed in. */
    suspend fun token(fresh: Boolean = false): String?
}

class FireIdentity(app: FirebaseApp) : Identity {
    private val auth = FirebaseAuth.getInstance(app).apply { setLanguageCode(if (Lang.ms) "ms" else "en") }
    override val uid = MutableStateFlow(auth.currentUser?.uid)
    override val mail = MutableStateFlow(auth.currentUser?.email.orEmpty())
    override val hasSecret get() = auth.currentUser?.providerData?.any { it.providerId == EmailAuthProvider.PROVIDER_ID } == true

    init { auth.addAuthStateListener { read() } }
    private fun read() { mail.value = auth.currentUser?.email.orEmpty(); uid.value = auth.currentUser?.uid }
    private val user get() = auth.currentUser ?: throw CloudError(CloudError.Kind.Setup)

    override suspend fun signUp(mail: String, secret: String) { auth.createUserWithEmailAndPassword(mail, secret).done(); read() }
    override suspend fun signIn(mail: String, secret: String) { auth.signInWithEmailAndPassword(mail, secret).done(); read() }
    override suspend fun google(idToken: String) { auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).done(); read() }
    override suspend fun forgot(mail: String) {
        // An unknown address is not told apart: otherwise anybody could find out who has an account.
        try { auth.sendPasswordResetEmail(mail).done() } catch (e: CloudError) { if (e.kind != CloudError.Kind.WrongLogin) throw e }
    }
    override suspend fun confirm(secret: String) { user.reauthenticate(EmailAuthProvider.getCredential(mail.value, secret)).done() }
    override suspend fun confirmGoogle(idToken: String) { user.reauthenticate(GoogleAuthProvider.getCredential(idToken, null)).done() }
    override suspend fun changeSecret(new: String) { user.updatePassword(new).done() }
    override suspend fun delete() { user.delete().done(); read() }
    override fun signOut() { auth.signOut(); read() }
    override suspend fun token(fresh: Boolean): String? = auth.currentUser?.getIdToken(fresh)?.done()?.token
}

/** Android's own sheet with the Google accounts of this phone. */
object GoogleSheet {
    val offered: Boolean get() = BuildConfig.FIRE_WEB.isNotBlank()

    /** Null when it was closed without choosing. */
    suspend fun token(on: Activity): String? {
        val ask = GetCredentialRequest.Builder().addCredentialOption(GetSignInWithGoogleOption.Builder(BuildConfig.FIRE_WEB).build()).build()
        val c = try { CredentialManager.create(on).getCredential(on, ask).credential } catch (e: GetCredentialCancellationException) { return null } catch (e: GetCredentialException) { throw CloudError(CloudError.Kind.NoGoogle, e) }
        if (c !is CustomCredential || c.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) throw CloudError(CloudError.Kind.NoGoogle)
        return runCatching { GoogleIdTokenCredential.createFrom(c.data).idToken }.getOrElse { throw CloudError(CloudError.Kind.NoGoogle, it) }
    }

    /** The activity a composable is drawn in. */
    fun activity(ctx: Context): Activity? = generateSequence(ctx) { (it as? android.content.ContextWrapper)?.baseContext }.firstNotNullOfOrNull { it as? Activity }
}

private fun Throwable.toCloud(): CloudError = when (this) {
    is CloudError -> this
    is FirebaseNetworkException -> CloudError(CloudError.Kind.Offline, this)
    is FirebaseTooManyRequestsException -> CloudError(CloudError.Kind.TooOften, this)
    is FirebaseAuthRecentLoginRequiredException -> CloudError(CloudError.Kind.Stale, this)
    is FirebaseAuthWeakPasswordException -> CloudError(CloudError.Kind.Weak, this) // before the next: it is one of those
    is FirebaseAuthUserCollisionException -> CloudError(CloudError.Kind.Taken, this)
    is FirebaseAuthInvalidCredentialsException -> CloudError(if (errorCode == "ERROR_INVALID_EMAIL") CloudError.Kind.BadMail else CloudError.Kind.WrongLogin, this)
    is FirebaseAuthInvalidUserException -> CloudError(CloudError.Kind.WrongLogin, this)
    is FirebaseAuthException -> CloudError(if (errorCode == "ERROR_OPERATION_NOT_ALLOWED") CloudError.Kind.Setup else CloudError.Kind.Other, this)
    else -> CloudError(CloudError.Kind.Other, this)
}

private suspend fun <T> Task<T>.done(): T = suspendCancellableCoroutine { go ->
    addOnCompleteListener { t ->
        if (!go.isActive) return@addOnCompleteListener
        val e = t.exception
        if (e != null) go.resumeWithException(e.toCloud()) else if (t.isCanceled) go.cancel() else go.resume(t.result)
    }
}
