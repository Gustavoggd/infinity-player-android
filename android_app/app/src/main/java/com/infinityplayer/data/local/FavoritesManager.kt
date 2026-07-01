package com.infinityplayer.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.infinityplayer.data.model.FavoriteEntry
import com.infinityplayer.data.model.StreamType
import java.io.File

/**
 * Gerenciador de favoritos — equivalente ao favorites_manager.py.
 * Persiste em favorites.json no diretório privado do app.
 * Formato JSON compatível com o app Kivy anterior.
 */
class FavoritesManager(context: Context) {

    private val gson = Gson()
    private val file = File(context.filesDir, "favorites.json")
    // profileId -> Map<contentId, FavoriteEntry>
    private val favorites: MutableMap<String, MutableMap<String, FavoriteEntry>> = loadAll()

    /** Verifica se um item é favorito */
    fun isFavorite(profileId: String, contentId: String): Boolean =
        favorites[profileId]?.containsKey(contentId) == true

    /** Adiciona favorito — retorna true se adicionado (false se já existia) */
    fun add(profileId: String, entry: FavoriteEntry): Boolean {
        val map = favorites.getOrPut(profileId) { mutableMapOf() }
        if (map.containsKey(entry.contentId)) return false
        map[entry.contentId] = entry
        persist()
        return true
    }

    /** Remove favorito — retorna true se removido */
    fun remove(profileId: String, contentId: String): Boolean {
        val removed = favorites[profileId]?.remove(contentId) != null
        if (removed) persist()
        return removed
    }

    /** Toggle: adiciona se não é favorito, remove se é. Retorna novo estado (true = favorito) */
    fun toggle(profileId: String, entry: FavoriteEntry): Boolean {
        return if (isFavorite(profileId, entry.contentId)) {
            remove(profileId, entry.contentId)
            false
        } else {
            add(profileId, entry)
            true
        }
    }

    /** Retorna todos os favoritos de um perfil ordenados por data de adição */
    fun getAll(profileId: String): List<FavoriteEntry> =
        favorites[profileId]?.values?.sortedByDescending { it.addedAt } ?: emptyList()

    /** Incrementa contador de reprodução */
    fun incrementWatchCount(profileId: String, contentId: String) {
        val entry = favorites[profileId]?.get(contentId) ?: return
        favorites[profileId]!![contentId] = entry.copy(watchCount = entry.watchCount + 1)
        persist()
    }

    private fun loadAll(): MutableMap<String, MutableMap<String, FavoriteEntry>> {
        if (!file.exists()) return mutableMapOf()
        return runCatching {
            val type = object : TypeToken<Map<String, Map<String, FavoriteEntry>>>() {}.type
            val raw: Map<String, Map<String, FavoriteEntry>> = gson.fromJson(file.readText(), type)
            raw.mapValues { it.value.toMutableMap() }.toMutableMap()
        }.getOrDefault(mutableMapOf())
    }

    private fun persist() {
        runCatching { file.writeText(gson.toJson(favorites)) }
    }
}
