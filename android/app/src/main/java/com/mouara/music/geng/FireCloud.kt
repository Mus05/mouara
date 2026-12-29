package com.mouara.music.geng

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.MutableData
import com.google.firebase.database.Query
import com.google.firebase.database.Transaction
import com.google.firebase.database.ValueEventListener
import com.mouara.music.BuildConfig
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonElement
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** [Cloud] on Firebase's Realtime Database. Who somebody is comes from com.mouara.music.account.Identity. */
class FireCloud private constructor(app: FirebaseApp, emulator: Pair<String, Int>? = null) : Cloud {
    private val auth = FirebaseAuth.getInstance(app)
    private val db = FirebaseDatabase.getInstance(app).also { d -> emulator?.let { (host, port) -> d.useEmulator(host, port) } }
    private val root = db.reference

    override val uid = MutableStateFlow(auth.currentUser?.uid)
    override val online = MutableStateFlow(false)
    override val skew = MutableStateFlow(0L)

    init {
        // Closed until Line opens it; the emulator's phones are always on.
        if (emulator == null) db.goOffline()
        auth.addAuthStateListener { uid.value = it.currentUser?.uid }
        db.getReference(".info/connected").addValueEventListener(listen { online.value = it.getValue(Boolean::class.java) == true })
        db.getReference(".info/serverTimeOffset").addValueEventListener(listen { skew.value = (it.value as? Number)?.toLong() ?: 0L })
    }

    override fun line(open: Boolean) = if (open) db.goOnline() else db.goOffline()

    override fun watch(path: String): Flow<JsonElement?> = follow(root.child(path)) { s -> if (s.exists()) s.value.toJson() else null }

    override fun tail(path: String, count: Int): Flow<List<Entry>> = follow(root.child(path).orderByKey().limitToLast(count), ::entries)

    override suspend fun before(path: String, key: String, count: Int): List<Entry> =
        entries(root.child(path).orderByKey().endBefore(key).limitToLast(count).get().done())

    override suspend fun get(path: String): JsonElement? = root.child(path).get().done().let { if (it.exists()) it.value.toJson() else null }

    override suspend fun put(values: Map<String, JsonElement?>) { root.updateChildren(values.mapValues { it.value.toPlain() }).done() }

    override suspend fun change(path: String, block: (JsonElement?) -> JsonElement?): Boolean = suspendCancellableCoroutine { go ->
        root.child(path).runTransaction(object : Transaction.Handler {
            private var gaveUp = false
            override fun doTransaction(now: MutableData): Transaction.Result {
                val next = block(now.value?.toJson())
                gaveUp = next == null
                // Asked first with what this phone has at hand, which may be nothing although the server knows better.
                // Agreeing to "nothing" makes the server compare, and ask again with what is really there.
                if (next == null) return if (now.value == null) Transaction.success(now) else Transaction.abort()
                now.value = next.toPlain()
                return Transaction.success(now)
            }

            override fun onComplete(e: DatabaseError?, committed: Boolean, s: DataSnapshot?) {
                if (!go.isActive) return
                if (e != null) go.resumeWithException(e.toCloud()) else go.resume(committed && !gaveUp)
            }
        }, false)
    }

    override fun newKey(): String = root.push().key!!

    override fun whenGone(values: Map<String, JsonElement?>) = values.forEach { (p, v) -> root.child(p).onDisconnect().setValue(v.toPlain()) }
    override fun forgetWhenGone(paths: Collection<String>) = paths.forEach { root.child(it).onDisconnect().cancel() }

    private fun entries(s: DataSnapshot) = s.children.mapNotNull { c -> c.key?.let { Entry(it, c.value.toJson()) } }

    /** Only the newest state matters to whoever looks, so a slow screen skips what it missed. */
    private fun <T> follow(q: Query, read: (DataSnapshot) -> T): Flow<T> = callbackFlow {
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) { trySendBlocking(read(s)) }
            override fun onCancelled(e: DatabaseError) { close(e.toCloud()) }
        }
        q.addValueEventListener(l)
        awaitClose { q.removeEventListener(l) }
    }.conflate()

    private fun listen(block: (DataSnapshot) -> Unit) = object : ValueEventListener {
        override fun onDataChange(s: DataSnapshot) = block(s)
        override fun onCancelled(e: DatabaseError) = Unit
    }

    companion object {
        /** False while this build has no Firebase project (firebase.properties). */
        val ready: Boolean get() = BuildConfig.FIRE_KEY.isNotBlank() && BuildConfig.FIRE_APP.isNotBlank() && BuildConfig.FIRE_DB.isNotBlank()

        /** The emulator on this PC, for tests: a made-up project that exists nowhere. */
        internal fun local(ctx: Context, host: String, port: Int, ns: String, name: String): FireCloud = FireCloud(
            FirebaseApp.initializeApp(ctx, FirebaseOptions.Builder().setApiKey("none").setApplicationId("1:1:android:1").setProjectId(ns).setDatabaseUrl("https://$ns.firebaseio.com").build(), name + ns), host to port,
        )

        fun app(ctx: Context): FirebaseApp? {
            if (!ready) return null
            return FirebaseApp.getApps(ctx).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME } ?: FirebaseApp.initializeApp(
                ctx,
                FirebaseOptions.Builder().setApiKey(BuildConfig.FIRE_KEY).setApplicationId(BuildConfig.FIRE_APP)
                    .setProjectId(BuildConfig.FIRE_PROJECT.ifBlank { null }).setDatabaseUrl(BuildConfig.FIRE_DB).build(),
            )
        }

        fun open(app: FirebaseApp): FireCloud = FireCloud(app)
    }
}

private fun DatabaseError.toCloud() = CloudError(
    when (code) {
        DatabaseError.PERMISSION_DENIED -> CloudError.Kind.Denied
        DatabaseError.DISCONNECTED, DatabaseError.NETWORK_ERROR, DatabaseError.UNAVAILABLE -> CloudError.Kind.Offline
        else -> CloudError.Kind.Other
    },
    toException(),
)

private fun Throwable.toCloud(): CloudError = when (this) {
    is CloudError -> this
    is FirebaseNetworkException -> CloudError(CloudError.Kind.Offline, this)
    // Reading once fails with a bare exception that has nothing but its words to go by.
    else -> CloudError(message.orEmpty().let { m -> if (m.contains("permission", true)) CloudError.Kind.Denied else if (m.contains("offline", true)) CloudError.Kind.Offline else CloudError.Kind.Other }, this)
}

private suspend fun <T> Task<T>.done(): T = suspendCancellableCoroutine { go ->
    addOnCompleteListener { t ->
        if (!go.isActive) return@addOnCompleteListener
        val e = t.exception
        if (e != null) go.resumeWithException(e.toCloud()) else if (t.isCanceled) go.cancel() else go.resume(t.result)
    }
}
