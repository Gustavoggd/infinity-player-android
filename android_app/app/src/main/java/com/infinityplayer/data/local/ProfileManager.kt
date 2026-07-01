package com.infinityplayer.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.infinityplayer.data.model.Profile
import com.infinityplayer.data.model.ProfileType
import java.io.File
import java.util.UUID

/**
 * Gerenciador de perfis — equivalente ao profile_manager.py.
 * Persiste em profiles.json no diretório privado do app.
 */
class ProfileManager(context: Context) {

    private val gson = Gson()
    private val file = File(context.filesDir, "profiles.json")
    private val prefs = context.getSharedPreferences("infinity_prefs", Context.MODE_PRIVATE)
    private val profiles: MutableList<Profile> = loadAll()

    /** Retorna todos os perfis */
    fun getAll(): List<Profile> = profiles.toList()

    /** Retorna perfil pelo ID */
    fun getById(id: String): Profile? = profiles.firstOrNull { it.id == id }

    /** ID do perfil ativo (salvo em SharedPreferences) */
    var activeProfileId: String
        get() = prefs.getString("active_profile_id", "") ?: ""
        set(value) = prefs.edit().putString("active_profile_id", value).apply()

    val activeProfile: Profile? get() = getById(activeProfileId)

    /** Adiciona novo perfil (valida antes de salvar) */
    fun add(profile: Profile): Profile {
        val withId = if (profile.id.isEmpty()) profile.copy(id = UUID.randomUUID().toString())
        else profile
        profiles.add(withId)
        persist()
        return withId
    }

    /** Atualiza perfil existente */
    fun update(profile: Profile): Boolean {
        val idx = profiles.indexOfFirst { it.id == profile.id }
        if (idx < 0) return false
        profiles[idx] = profile
        persist()
        return true
    }

    /** Remove perfil pelo ID */
    fun remove(id: String): Boolean {
        val removed = profiles.removeAll { it.id == id }
        if (removed && activeProfileId == id) activeProfileId = ""
        if (removed) persist()
        return removed
    }

    /** Cria perfil M3U rapidamente */
    fun createM3u(name: String, url: String): Profile = add(
        Profile(id = "", name = name, type = ProfileType.M3U, m3uUrl = url)
    )

    /** Cria perfil Xtream rapidamente */
    fun createXtream(name: String, server: String, user: String, pass: String): Profile = add(
        Profile(
            id = "", name = name, type = ProfileType.XTREAM,
            xtreamServer = server, xtreamUser = user, xtreamPass = pass
        )
    )

    /** Cria perfil Stalker rapidamente */
    fun createStalker(name: String, portal: String, mac: String): Profile = add(
        Profile(id = "", name = name, type = ProfileType.STALKER,
            stalkerPortal = portal, stalkerMac = mac)
    )

    private fun loadAll(): MutableList<Profile> {
        if (!file.exists()) return mutableListOf()
        return runCatching {
            val type = object : TypeToken<List<Profile>>() {}.type
            gson.fromJson<List<Profile>>(file.readText(), type).toMutableList()
        }.getOrDefault(mutableListOf())
    }

    private fun persist() {
        runCatching { file.writeText(gson.toJson(profiles)) }
    }
}
