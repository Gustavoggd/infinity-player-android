package com.infinityplayer

import android.app.Activity
import android.app.Application
import com.infinityplayer.ads.AdManager
import com.infinityplayer.data.local.FavoritesManager
import com.infinityplayer.data.local.HistoryManager
import com.infinityplayer.data.local.ProfileManager
import com.infinityplayer.data.local.SettingsManager
import com.infinityplayer.data.model.Channel
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Application singleton — instancia managers uma vez só e os disponibiliza
 * para todas as Activities/Fragments sem necessidade de DI externa.
 *
 * O AdMob NÃO é inicializado aqui. A inicialização ocorre em [initAdsIfAllowed],
 * chamado SOMENTE após o consentimento UMP do usuário (exigência LGPD/GDPR e
 * política do Google Play — meta-data DELAY_APP_MEASUREMENT_INIT = true).
 */
class InfinityApp : Application() {

    lateinit var profileManager: ProfileManager
        private set
    lateinit var favoritesManager: FavoritesManager
        private set
    lateinit var historyManager: HistoryManager
        private set
    lateinit var settingsManager: SettingsManager
        private set

    /** Cache em memória da lista de canais para evitar TransactionTooLargeException no Intent */
    var channelListCache: List<Channel> = emptyList()

    /** Arquivo onde o último crash é salvo para diagnóstico */
    val crashLogFile: File get() = File(filesDir, "last_crash.txt")

    /** Controla se o AdMob já foi inicializado nesta sessão */
    private var adsInitialized = false

    override fun onCreate() {
        super.onCreate()
        installCrashHandler()
        profileManager = ProfileManager(this)
        favoritesManager = FavoritesManager(this)
        historyManager = HistoryManager(this)
        settingsManager = SettingsManager(this)
        instance = this
        // AdMob NÃO é inicializado aqui — aguarda consentimento UMP (ver initAdsIfAllowed)
    }

    /**
     * Inicializa o AdMob somente após consentimento UMP confirmado.
     * Deve ser chamado pela Activity após o fluxo de consentimento concluído.
     * Idempotente: chamadas repetidas são ignoradas.
     */
    fun initAdsIfAllowed(activity: Activity) {
        if (adsInitialized) return
        adsInitialized = true
        AdManager.init(activity)
    }

    private fun installCrashHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                crashLogFile.writeText("Thread: ${thread.name}\n$sw")
            } catch (_: Exception) { /* ignora erros ao salvar */ }
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        lateinit var instance: InfinityApp
            private set
    }
}

/** Extensão de conveniência para acessar os managers a partir de qualquer contexto */
val Application.app get() = this as InfinityApp
