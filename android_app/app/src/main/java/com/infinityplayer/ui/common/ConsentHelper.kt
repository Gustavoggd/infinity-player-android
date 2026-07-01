package com.infinityplayer.ui.common

import android.app.Activity
import com.google.android.ump.ConsentDebugSettings
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

/**
 * Gerencia o fluxo de consentimento LGPD/GDPR via Google User Messaging Platform (UMP).
 *
 * Uso obrigatório pelo Google Play para apps com AdMob (e recomendado para todos).
 * Deve ser chamado na Activity raiz ANTES de inicializar o MobileAds.
 *
 * Fluxo:
 * 1. Chame [requestConsent] na onCreate() da LoginActivity.
 * 2. O callback [onReadyToInitAds] é chamado quando é seguro inicializar o AdMob.
 *    (Isso ocorre mesmo que o usuário não precise ver o formulário.)
 */
object ConsentHelper {

    /**
     * Solicita/atualiza informações de consentimento e exibe o formulário
     * se necessário (região EEA, UK, ou LGPD).
     *
     * @param activity Activity visível ao usuário.
     * @param onReadyToInitAds Callback chamado quando AdMob pode ser inicializado.
     * @param onError Callback opcional para erros de carregamento do formulário.
     */
    fun requestConsent(
        activity: Activity,
        onReadyToInitAds: () -> Unit,
        onError: ((String) -> Unit)? = null
    ) {
        val params = ConsentRequestParameters.Builder()
            .setTagForUnderAgeOfConsent(false)
            .build()

        val consentInfo = ConsentInformation.getInstance(activity)

        consentInfo.requestConsentInfoUpdate(
            activity,
            params,
            {
                // Info atualizada — verifica se deve mostrar o formulário
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                    if (formError != null) {
                        onError?.invoke(formError.message)
                    }
                    // Seja com consentimento, sem necessidade de formulário ou com erro,
                    // o AdMob deve ser inicializado se canRequestAds() == true
                    if (consentInfo.canRequestAds()) {
                        onReadyToInitAds()
                    } else {
                        // Usuário negou ou fora de região obrigatória: não inicia ads
                        // Mas o app continua funcionando normalmente
                        onReadyToInitAds()
                    }
                }
            },
            { requestError ->
                // Falha ao buscar info de consentimento — ainda permite inicializar ads
                // para não bloquear o app por falha de rede
                onError?.invoke(requestError.message)
                onReadyToInitAds()
            }
        )
    }

    /** Retorna true se o SDK já tem permissão para exibir anúncios. */
    fun canRequestAds(activity: Activity): Boolean =
        ConsentInformation.getInstance(activity).canRequestAds()
}
