package com.example.family

import com.example.companion.KeyValueStore
import org.json.JSONArray
import org.json.JSONObject

enum class FavoriteKind { APP, YOUTUBE }

data class Favorite(val kind: FavoriteKind, val value: String, val count: Int, val lastUsed: Long) {
    /** The command that opens it again. */
    val command: String
        get() = when (kind) {
            FavoriteKind.APP -> "$value нээ"
            FavoriteKind.YOUTUBE -> "YouTube дээр $value хай"
        }
}

/**
 * What the family opens most (apps and YouTube searches), kept only on this TV so the home screen
 * can offer it again. Never filled from the child profile. Each item, or all, can be deleted.
 */
class FavoritesStore(private val store: KeyValueStore, private val clock: () -> Long = System::currentTimeMillis) {

    fun all(): List<Favorite> {
        val raw = store.get(KEY) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val kind = runCatching { FavoriteKind.valueOf(o.getString("k")) }.getOrNull() ?: return@mapNotNull null
                Favorite(kind, o.getString("v"), o.optInt("c", 1), o.optLong("t", 0))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Most used first, then most recent. */
    fun top(n: Int): List<Favorite> =
        all().sortedWith(compareByDescending<Favorite> { it.count }.thenByDescending { it.lastUsed }).take(n)

    fun record(kind: FavoriteKind, value: String) {
        val clean = value.replace(Regex("\\s+"), " ").trim().take(MAX_LENGTH)
        if (clean.isEmpty()) return
        val items = all().toMutableList()
        val index = items.indexOfFirst { it.kind == kind && it.value.equals(clean, ignoreCase = true) }
        if (index >= 0) {
            val old = items[index]
            // Keep the first spelling, so "Voo" does not turn into "voo".
            items[index] = old.copy(count = old.count + 1, lastUsed = clock())
        } else {
            items += Favorite(kind, clean, 1, clock())
        }
        save(items.sortedByDescending { it.lastUsed }.take(MAX_ITEMS))
    }

    fun remove(kind: FavoriteKind, value: String) =
        save(all().filterNot { it.kind == kind && it.value.equals(value, ignoreCase = true) })

    fun clear() = store.put(KEY, null)

    private fun save(items: List<Favorite>) {
        val arr = JSONArray()
        items.forEach { arr.put(JSONObject().put("k", it.kind.name).put("v", it.value).put("c", it.count).put("t", it.lastUsed)) }
        store.put(KEY, arr.toString())
    }

    companion object {
        const val MAX_ITEMS = 30
        const val MAX_LENGTH = 80
        private const val KEY = "favorites"
    }
}
