package com.infinityplayer.ui.login

import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.infinityplayer.InfinityApp
import com.infinityplayer.R
import com.infinityplayer.data.local.ProfileManager
import com.infinityplayer.data.local.SettingsManager
import com.infinityplayer.data.model.Profile
import com.infinityplayer.data.model.ProfileType
import com.infinityplayer.data.repository.M3UParser
import com.infinityplayer.data.repository.StalkerRepository
import com.infinityplayer.data.repository.XtreamRepository
import com.infinityplayer.databinding.ActivityLoginBinding
import com.infinityplayer.ui.common.ConsentHelper
import com.infinityplayer.ui.common.PrivacyPolicyActivity
import com.infinityplayer.ui.main.MainActivity
import kotlinx.coroutines.launch

/**
 * Tela de login/adição de perfil — equivalente à LoginModernScreen do Kivy.
 * Tabs: M3U | Xtream | Stalker
 */
class LoginActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_MANAGE_PROFILES = "manage_profiles"
    }

    private lateinit var binding: ActivityLoginBinding
    private val app get() = application as InfinityApp
    private var currentTab = ProfileType.M3U

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Se já há um perfil ativo E não veio da tela de configurações, vai direto para a tela principal
        val manageProfiles = intent.getBooleanExtra(EXTRA_MANAGE_PROFILES, false)
        if (!manageProfiles && app.profileManager.activeProfileId.isNotEmpty()) {
            // Solicita consentimento UMP antes de ir para o player (pode mostrar form de ads)
            ConsentHelper.requestConsent(
                activity = this,
                onReadyToInitAds = { app.initAdsIfAllowed(this) }
            )
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Exibe ToS/Privacidade na primeira abertura (ou quando os termos forem atualizados)
        if (app.settingsManager.acceptedTosVersion < SettingsManager.CURRENT_TOS_VERSION) {
            showTosDialog()
        }

        setupTabs()
        setupProfiles()
        binding.btnConnect.setOnClickListener { onConnectClicked() }
    }

    // ── Diálogo de Termos de Uso / Política de Privacidade ──────────────────

    private fun showTosDialog() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.tos_dialog_title))
            .setMessage(getString(R.string.tos_dialog_message))
            .setCancelable(false)
            .setPositiveButton(getString(R.string.tos_dialog_accept)) { _, _ ->
                app.settingsManager.acceptedTosVersion = SettingsManager.CURRENT_TOS_VERSION
                // Solicita consentimento UMP após aceite dos ToS
                ConsentHelper.requestConsent(
                    activity = this,
                    onReadyToInitAds = { app.initAdsIfAllowed(this) }
                )
            }
            .setNegativeButton(getString(R.string.tos_dialog_decline)) { _, _ ->
                // Sem aceite, o app não pode ser usado — encerra
                finish()
            }
            .setNeutralButton(getString(R.string.privacy_policy_link)) { _, _ ->
                startActivity(Intent(this, PrivacyPolicyActivity::class.java))
                // Re-exibe o diálogo após leitura (usuário ainda precisa aceitar)
                showTosDialog()
            }
            .show()
    }

    // ── Tabs M3U / Xtream / Stalker ─────────────────────────────────────────

    private fun setupTabs() {
        binding.tabM3u.setOnClickListener { selectTab(ProfileType.M3U) }
        binding.tabXtream.setOnClickListener { selectTab(ProfileType.XTREAM) }
        binding.tabStalker.setOnClickListener { selectTab(ProfileType.STALKER) }
        selectTab(ProfileType.M3U)
    }

    private fun selectTab(type: ProfileType) {
        currentTab = type
        val selected = ContextCompat.getDrawable(this, R.drawable.bg_tab_selected)
        val unselected: Drawable? = null
        val selectedColor = ContextCompat.getColor(this, R.color.tab_selected_text)
        val unselectedColor = ContextCompat.getColor(this, R.color.tab_unselected_text)

        listOf(
            binding.tabM3u to ProfileType.M3U,
            binding.tabXtream to ProfileType.XTREAM,
            binding.tabStalker to ProfileType.STALKER
        ).forEach { (tab, tabType) ->
            val active = tabType == type
            tab.background = if (active) selected else unselected
            tab.setTextColor(if (active) selectedColor else unselectedColor)
        }

        binding.tabContent.displayedChild = when (type) {
            ProfileType.M3U -> 0
            ProfileType.XTREAM -> 1
            ProfileType.STALKER -> 2
        }
    }

    // ── Lista de perfis existentes ──────────────────────────────────────────

    private fun setupProfiles() {
        val profiles = app.profileManager.getAll()
        binding.rvProfiles.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.rvProfiles.adapter = ProfileAdapter(profiles) { profile ->
            openProfile(profile)
        }
    }

    private fun openProfile(profile: Profile) {
        app.profileManager.activeProfileId = profile.id
        startMain()
    }

    // ── Conectar / criar perfil ─────────────────────────────────────────────

    private fun onConnectClicked() {
        binding.btnConnect.isEnabled = false
        binding.btnConnect.text = getString(R.string.loading)

        lifecycleScope.launch {
            runCatching { connectWithCurrentTab() }
                .onSuccess { profile ->
                    app.profileManager.activeProfileId = profile.id
                    startMain()
                }
                .onFailure { err ->
                    Toast.makeText(this@LoginActivity, err.message ?: getString(R.string.error_connection), Toast.LENGTH_LONG).show()
                    binding.btnConnect.isEnabled = true
                    binding.btnConnect.text = getString(R.string.btn_connect)
                }
        }
    }

    private suspend fun connectWithCurrentTab(): Profile {
        return when (currentTab) {
            ProfileType.M3U -> {
                val name = binding.m3uProfileName.text?.toString()?.trim() ?: ""
                val url = binding.m3uUrl.text?.toString()?.trim() ?: ""
                if (url.isEmpty()) throw Exception(getString(R.string.error_invalid_url))
                M3UParser().parseUrl(url).getOrElse { throw Exception(getString(R.string.error_load_playlist)) }
                app.profileManager.createM3u(name.ifEmpty { "M3U" }, url)
            }

            ProfileType.XTREAM -> {
                val name = binding.xtreamProfileName.text?.toString()?.trim() ?: ""
                val server = binding.xtreamServer.text?.toString()?.trim() ?: ""
                val user = binding.xtreamUser.text?.toString()?.trim() ?: ""
                val pass = binding.xtreamPass.text?.toString()?.trim() ?: ""
                if (server.isEmpty() || user.isEmpty()) throw Exception(getString(R.string.error_invalid_url))
                XtreamRepository(server, user, pass).authenticate()
                    .getOrElse { throw Exception(getString(R.string.error_auth)) }
                app.profileManager.createXtream(name.ifEmpty { "Xtream" }, server, user, pass)
            }

            ProfileType.STALKER -> {
                val name = binding.stalkerProfileName.text?.toString()?.trim() ?: ""
                val portal = binding.stalkerPortal.text?.toString()?.trim() ?: ""
                val mac = binding.stalkerMac.text?.toString()?.trim() ?: ""
                if (portal.isEmpty() || mac.isEmpty()) throw Exception(getString(R.string.error_invalid_url))
                StalkerRepository(portal, mac).authenticate()
                    .getOrElse { throw Exception("Portal inválido ou MAC não autorizado") }
                app.profileManager.createStalker(name.ifEmpty { "Stalker" }, portal, mac)
            }
        }
    }

    private fun startMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}

/**
 * Tela de login/adição de perfil — equivalente à LoginModernScreen do Kivy.
 * Tabs: M3U | Xtream | Stalker
 */
class LoginActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_MANAGE_PROFILES = "manage_profiles"
    }

    private lateinit var binding: ActivityLoginBinding
    private val app get() = application as InfinityApp
    private var currentTab = ProfileType.M3U

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Se já há um perfil ativo E não veio da tela de configurações, vai direto para a tela principal
        val manageProfiles = intent.getBooleanExtra(EXTRA_MANAGE_PROFILES, false)
        if (!manageProfiles && (application as InfinityApp).profileManager.activeProfileId.isNotEmpty()) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupTabs()
        setupProfiles()
        binding.btnConnect.setOnClickListener { onConnectClicked() }
    }

    // ── Tabs M3U / Xtream / Stalker ─────────────────────────────────────────

    private fun setupTabs() {
        binding.tabM3u.setOnClickListener { selectTab(ProfileType.M3U) }
        binding.tabXtream.setOnClickListener { selectTab(ProfileType.XTREAM) }
        binding.tabStalker.setOnClickListener { selectTab(ProfileType.STALKER) }
        selectTab(ProfileType.M3U)
    }

    private fun selectTab(type: ProfileType) {
        currentTab = type
        // Visual: pill branco = selecionado, transparente = não selecionado
        val selected = ContextCompat.getDrawable(this, R.drawable.bg_tab_selected)
        val unselected: Drawable? = null
        val selectedColor = ContextCompat.getColor(this, R.color.tab_selected_text)
        val unselectedColor = ContextCompat.getColor(this, R.color.tab_unselected_text)

        listOf(
            binding.tabM3u to ProfileType.M3U,
            binding.tabXtream to ProfileType.XTREAM,
            binding.tabStalker to ProfileType.STALKER
        ).forEach { (tab, tabType) ->
            val active = tabType == type
            tab.background = if (active) selected else unselected
            tab.setTextColor(if (active) selectedColor else unselectedColor)
        }

        // Mostra painel correto no ViewFlipper
        binding.tabContent.displayedChild = when (type) {
            ProfileType.M3U -> 0
            ProfileType.XTREAM -> 1
            ProfileType.STALKER -> 2
        }
    }

    // ── Lista de perfis existentes ──────────────────────────────────────────

    private fun setupProfiles() {
        val profiles = app.profileManager.getAll()
        binding.rvProfiles.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.rvProfiles.adapter = ProfileAdapter(profiles) { profile ->
            openProfile(profile)
        }
    }

    private fun openProfile(profile: Profile) {
        app.profileManager.activeProfileId = profile.id
        startMain()
    }

    // ── Conectar / criar perfil ─────────────────────────────────────────────

    private fun onConnectClicked() {
        binding.btnConnect.isEnabled = false
        binding.btnConnect.text = getString(R.string.loading)

        lifecycleScope.launch {
            runCatching { connectWithCurrentTab() }
                .onSuccess { profile ->
                    app.profileManager.activeProfileId = profile.id
                    startMain()
                }
                .onFailure { err ->
                    Toast.makeText(this@LoginActivity, err.message ?: getString(R.string.error_connection), Toast.LENGTH_LONG).show()
                    binding.btnConnect.isEnabled = true
                    binding.btnConnect.text = getString(R.string.btn_connect)
                }
        }
    }

    private suspend fun connectWithCurrentTab(): Profile {
        return when (currentTab) {
            ProfileType.M3U -> {
                val name = binding.m3uProfileName.text?.toString()?.trim() ?: ""
                val url = binding.m3uUrl.text?.toString()?.trim() ?: ""
                if (url.isEmpty()) throw Exception(getString(R.string.error_invalid_url))
                // Valida URL tentando parse
                M3UParser().parseUrl(url).getOrElse { throw Exception(getString(R.string.error_load_playlist)) }
                app.profileManager.createM3u(name.ifEmpty { "M3U" }, url)
            }

            ProfileType.XTREAM -> {
                val name = binding.xtreamProfileName.text?.toString()?.trim() ?: ""
                val server = binding.xtreamServer.text?.toString()?.trim() ?: ""
                val user = binding.xtreamUser.text?.toString()?.trim() ?: ""
                val pass = binding.xtreamPass.text?.toString()?.trim() ?: ""
                if (server.isEmpty() || user.isEmpty()) throw Exception(getString(R.string.error_invalid_url))
                // Testa autenticação
                XtreamRepository(server, user, pass).authenticate()
                    .getOrElse { throw Exception(getString(R.string.error_auth)) }
                app.profileManager.createXtream(name.ifEmpty { "Xtream" }, server, user, pass)
            }

            ProfileType.STALKER -> {
                val name = binding.stalkerProfileName.text?.toString()?.trim() ?: ""
                val portal = binding.stalkerPortal.text?.toString()?.trim() ?: ""
                val mac = binding.stalkerMac.text?.toString()?.trim() ?: ""
                if (portal.isEmpty() || mac.isEmpty()) throw Exception(getString(R.string.error_invalid_url))
                StalkerRepository(portal, mac).authenticate()
                    .getOrElse { throw Exception("Portal inválido ou MAC não autorizado") }
                app.profileManager.createStalker(name.ifEmpty { "Stalker" }, portal, mac)
            }
        }
    }

    private fun startMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
