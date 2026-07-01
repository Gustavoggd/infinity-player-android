package com.infinityplayer.data.local

import android.content.Context
import androidx.core.content.edit

/**
 * Configurações do app — equivalente às settings do app Kivy.
 * Armazenado via SharedPreferences.
 */
class SettingsManager(context: Context) {

    private val prefs = context.getSharedPreferences("infinity_settings", Context.MODE_PRIVATE)

    /** Retomar reprodução de onde parou (VOD) */
    var autoResume: Boolean
        get() = prefs.getBoolean("auto_resume", true)
        set(v) = prefs.edit { putBoolean("auto_resume", v) }

    /** Tamanho do buffer em segundos (padrão 15s) */
    var bufferSeconds: Int
        get() = prefs.getInt("buffer_seconds", 15)
        set(v) = prefs.edit { putInt("buffer_seconds", v) }

    /** Controle parental ativo */
    var parentalEnabled: Boolean
        get() = prefs.getBoolean("parental_enabled", false)
        set(v) = prefs.edit { putBoolean("parental_enabled", v) }

    /** PIN de controle parental (hash SHA-256 vazio = desativado) */
    var parentalPinHash: String
        get() = prefs.getString("parental_pin_hash", "") ?: ""
        set(v) = prefs.edit { putString("parental_pin_hash", v) }

    /** Classificação máxima permitida (0=Livre, 10, 12, 14, 16, 18) */
    var parentalMaxRating: Int
        get() = prefs.getInt("parental_max_rating", 0)
        set(v) = prefs.edit { putInt("parental_max_rating", v) }

    /** Download via Wi-Fi apenas */
    var downloadWifiOnly: Boolean
        get() = prefs.getBoolean("download_wifi_only", true)
        set(v) = prefs.edit { putBoolean("download_wifi_only", v) }

    /** Qualidade preferida: "auto", "720p", "480p", "360p" */
    var preferredQuality: String
        get() = prefs.getString("preferred_quality", "auto") ?: "auto"
        set(v) = prefs.edit { putString("preferred_quality", v) }

    /** Versão do app */
    var lastKnownVersion: String
        get() = prefs.getString("last_known_version", "") ?: ""
        set(v) = prefs.edit { putString("last_known_version", v) }

    /** Limpa todas as configurações */
    fun reset() = prefs.edit { clear() }

    // ── Conformidade legal ─────────────────────────────────────────────────

    /**
     * Versão dos ToS/Política de Privacidade aceita pelo usuário.
     * 0 = nunca aceitou. Incremente quando atualizar os termos para forçar
     * nova aceitação.
     */
    var acceptedTosVersion: Int
        get() = prefs.getInt("accepted_tos_version", 0)
        set(v) = prefs.edit { putInt("accepted_tos_version", v) }

    /** Versão atual dos ToS — incrementar ao alterar os termos */
    companion object {
        const val CURRENT_TOS_VERSION = 1
    }
}
