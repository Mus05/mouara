package com.mouara.music.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ok<T>(val value: T) : Load<T>
    data class Err(val error: Throwable) : Load<Nothing>
}

/** Pages already fetched this session, so going back is instant. */
object PageCache {
    private val map = object : LinkedHashMap<String, Any>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Any>?) = size > 60
    }
    @Suppress("UNCHECKED_CAST")
    fun <T> get(k: String): T? = synchronized(map) { map[k] as? T }
    fun put(k: String, v: Any) = synchronized(map) { map[k] = v }
    fun drop(k: String) = synchronized(map) { map.remove(k) }
    fun clear() = synchronized(map) { map.clear() }
}

class LoadHandle<T : Any>(private val key: String, private val state: androidx.compose.runtime.MutableState<Load<T>>, private val bump: () -> Unit, private val again: suspend () -> T) {
    val value: Load<T> get() = state.value
    fun reload() = bump()
    /** Fetches it anew while the old page stays on screen; if that fails the old page simply stays. */
    suspend fun refresh() { runCatching { again() }.onSuccess { set(it) } }
    /** Also remembered, so a list that grew while scrolling is just as long when you come back to it. */
    fun set(v: T) { PageCache.put(key, v); state.value = Load.Ok(v) }
}

@Composable
fun <T : Any> rememberLoad(key: String, loader: suspend () -> T): LoadHandle<T> {
    val cached = remember(key) { PageCache.get<T>(key) }
    val state = remember(key) { mutableStateOf<Load<T>>(cached?.let { Load.Ok(it) } ?: Load.Loading) }
    var tick by remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(key, tick) {
        if (tick == 0 && cached != null) return@LaunchedEffect
        if (state.value !is Load.Ok) state.value = Load.Loading
        state.value = runCatching { loader() }.fold(
            { PageCache.put(key, it); Load.Ok(it) },
            { if (state.value is Load.Ok) state.value else Load.Err(it) },
        )
    }
    val work = androidx.compose.runtime.rememberUpdatedState(loader)
    return remember(key) { LoadHandle(key, state, { tick++ }) { work.value() } }
}
