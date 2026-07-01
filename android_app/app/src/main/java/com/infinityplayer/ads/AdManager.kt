package com.infinityplayer.ads

import android.app.Activity
import android.content.Context
import android.widget.FrameLayout
import com.infinityplayer.BuildConfig

/**
 * Gerenciador de anúncios Google AdMob.
 * Anúncios ativos apenas na versão gratuita (BuildConfig.IS_FREE = true).
 *
 * ══════════════════════════════════════════════════════════════════════════
 * ⚠️  AÇÃO OBRIGATÓRIA ANTES DE PUBLICAR NO GOOGLE PLAY  ⚠️
 * ══════════════════════════════════════════════════════════════════════════
 * Substitua os três IDs abaixo pelos IDs REAIS do seu painel AdMob:
 *   1. BANNER_ID       → https://apps.admob.com → Anúncios → Banner
 *   2. INTERSTITIAL_ID → https://apps.admob.com → Anúncios → Intersticial
 *   3. AndroidManifest.xml → meta-data APPLICATION_ID (App ID do AdMob)
 *
 * Os IDs atuais (ca-app-pub-3940256099942544/...) são IDs OFICIAIS DE TESTE
 * do Google e serão REJEITADOS em produção pelo Google Play.
 * ══════════════════════════════════════════════════════════════════════════
 */
object AdManager {

    // IDs lidos de local.properties via build.gradle → BuildConfig (não são commitados no git)
    // Para trocar: edite local.properties → admob.bannerId e admob.interstitialId
    private val BANNER_ID: String       get() = BuildConfig.ADMOB_BANNER_ID
    private val INTERSTITIAL_ID: String get() = BuildConfig.ADMOB_INTERSTITIAL_ID

    // Mostra intersticial a cada N aberturas do player
    private const val INTERSTITIAL_EVERY = 3
    private var playerOpenCount = 0

    private var interstitialAd: Any? = null

    /**
     * Inicializa o SDK AdMob.
     * DEVE ser chamado SOMENTE após consentimento UMP confirmado
     * (via InfinityApp.initAdsIfAllowed). Nunca chame diretamente.
     */
    fun init(context: Context) {
        if (!BuildConfig.IS_FREE) return
        runCatching {
            val mobileAds = Class.forName("com.google.android.gms.ads.MobileAds")
            mobileAds.getMethod("initialize", Context::class.java).invoke(null, context)
            preloadInterstitial(context)
        }
    }

    /**
     * Carrega e exibe um banner AdMob no container fornecido.
     * Não faz nada na versão paga.
     */
    fun attachBanner(container: FrameLayout) {
        if (!BuildConfig.IS_FREE) return
        runCatching {
            val adViewClass  = Class.forName("com.google.android.gms.ads.AdView")
            val adSizeClass  = Class.forName("com.google.android.gms.ads.AdSize")
            val adReqClass   = Class.forName("com.google.android.gms.ads.AdRequest")
            val adReqBuilder = Class.forName("com.google.android.gms.ads.AdRequest\$Builder")

            val adView = adViewClass.getConstructor(Context::class.java)
                .newInstance(container.context)
            val bannerSize = adSizeClass.getField("BANNER").get(null)
            adViewClass.getMethod("setAdSize", adSizeClass).invoke(adView, bannerSize)
            adViewClass.getMethod("setAdUnitId", String::class.java).invoke(adView, BANNER_ID)

            val builder  = adReqBuilder.newInstance()
            val adRequest = adReqBuilder.getMethod("build").invoke(builder)
            adViewClass.getMethod("loadAd", adReqClass).invoke(adView, adRequest)

            container.addView(adView as android.view.View)
        }
    }

    /**
     * Contabiliza abertura do player e exibe intersticial quando atingir o limite.
     * Não faz nada na versão paga.
     */
    fun onPlayerOpened(activity: Activity) {
        if (!BuildConfig.IS_FREE) return
        playerOpenCount++
        if (playerOpenCount % INTERSTITIAL_EVERY == 0) {
            showInterstitial(activity)
        }
    }

    // ── Privado ───────────────────────────────────────────────────────────────

    private fun preloadInterstitial(context: Context) {
        runCatching {
            val adReqBuilder  = Class.forName("com.google.android.gms.ads.AdRequest\$Builder")
            val adReqClass    = Class.forName("com.google.android.gms.ads.AdRequest")
            val interClass    = Class.forName("com.google.android.gms.ads.interstitial.InterstitialAd")
            val callbackClass = Class.forName("com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback")

            val builder   = adReqBuilder.newInstance()
            val adRequest = adReqBuilder.getMethod("build").invoke(builder)

            val callback = java.lang.reflect.Proxy.newProxyInstance(
                callbackClass.classLoader,
                arrayOf(callbackClass)
            ) { _, method, args ->
                if (method.name == "onAdLoaded" && args != null) interstitialAd = args[0]
                null
            }
            interClass.getMethod("load", Context::class.java, String::class.java, adReqClass, callbackClass)
                .invoke(null, context, INTERSTITIAL_ID, adRequest, callback)
        }
    }

    private fun showInterstitial(activity: Activity) {
        runCatching {
            val ad = interstitialAd ?: return
            ad.javaClass.getMethod("show", Activity::class.java).invoke(ad, activity)
            interstitialAd = null
            preloadInterstitial(activity)
        }
    }
}
