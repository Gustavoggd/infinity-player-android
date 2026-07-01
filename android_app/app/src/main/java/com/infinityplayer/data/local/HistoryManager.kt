package com.infinityplayer.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.infinityplayer.data.model.HistoryEntry
import java.io.File

/**
 * Gerenciador de histórico de reprodução — equivalente ao history_manager.py.
 * Persiste em history.json. Máximo de 200 itens por perfil (FIFO).
 */
class HistoryManager(context: Context) {

    private val gson = Gson()
    private val file = File(context.filesDir, "history.json")
    private val maxItems = 200
    // profileId -> lista ordenada (mais recente primeiro)
    private val history: MutableMap<String, MutableList<HistoryEntry>> = loadAll()

    /** Adiciona ou atualiza entrada no histórico */
    fun record(profileId: String, entry: HistoryEntry) {
        val list = history.getOrPut(profileId) { mutableListOf() }
        // Remove entrada anterior do mesmo conteúdo (evita duplicatas)
        list.removeAll { it.contentId == entry.contentId }
        // Insere no início (mais recente)
        list.add(0, entry)
        // Limita tamanho
        while (list.size > maxItems) list.removeAt(list.lastIndex)
        persist()
    }

    /** Atualiza posição de reprodução sem mover o item no topo */
    fun updatePosition(profileId: String, contentId: String, positionMs: Long) {
        val list = history[profileId] ?: return
        val idx = list.indexOfFirst { it.contentId == contentId }
        if (idx >= 0) {
            list[idx] = list[idx].copy(positionMs = positionMs)
            persist()
        }
    }

    /** Retorna histórico completo de um perfil */
    fun getAll(profileId: String): List<HistoryEntry> =
        history[profileId] ?: emptyList()

    /** Retorna posição salva de um item específico (para auto-resume) */
    fun getSavedPosition(profileId: String, contentId: String): Long =
        history[profileId]?.firstOrNull { it.contentId == contentId }?.positionMs ?: 0L

    /** Limpa todo o histórico de um perfil */
    fun clear(profileId: String) {
        history.remove(profileId)
        persist()
    }

    /** Remove item específico */
    fun remove(profileId: String, contentId: String) {
        history[profileId]?.removeAll { it.contentId == contentId }
        persist()
    }

    private fun loadAll(): MutableMap<String, MutableList<HistoryEntry>> {
        if (!file.exists()) return mutableMapOf()
        return runCatching {
            val type = object : TypeToken<Map<String, List<HistoryEntry>>>() {}.type
            val raw: Map<String, List<HistoryEntry>> = gson.fromJson(file.readText(), type)
            raw.mapValues { it.value.toMutableList() }.toMutableMap()
        }.getOrDefault(mutableMapOf())
    }

    private fun persist() {
        runCatching { file.writeText(gson.toJson(history)) }
    }
}
