package com.infinityplayer.ui.settings

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.infinityplayer.BuildConfig
import com.infinityplayer.InfinityApp
import com.infinityplayer.R
import com.infinityplayer.databinding.ActivitySettingsBinding
import com.infinityplayer.ui.common.PrivacyPolicyActivity
import com.infinityplayer.ui.login.LoginActivity

/**
 * Tela de configurações — equivalente à SettingsScreen do Kivy.
 * Seções: Reprodução | Controle Parental | Perfil | Sobre
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private val app get() = application as InfinityApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val s = app.settingsManager

        // Auto-resume
        binding.switchAutoResume.isChecked = s.autoResume
        binding.switchAutoResume.setOnCheckedChangeListener { _, v -> s.autoResume = v }

        // Controle parental
        binding.switchParental.isChecked = s.parentalEnabled
        binding.switchParental.setOnCheckedChangeListener { _, v -> s.parentalEnabled = v }

        // Limpar cache
        binding.btnClearCache.setOnClickListener {
            cacheDir.deleteRecursively()
            Toast.makeText(this, "Cache limpo", Toast.LENGTH_SHORT).show()
        }

        // Perfil ativo
        setupProfileSection()

        // Voltar
        binding.btnBack.setOnClickListener { finish() }

        // Versão
        binding.tvVersion.text = getString(R.string.settings_version) + " " + getString(R.string.app_version)

        // Política de Privacidade
        binding.btnPrivacyPolicy.setOnClickListener {
            startActivity(Intent(this, PrivacyPolicyActivity::class.java))
        }
    }

    private fun setupProfileSection() {
        val profile = app.profileManager.activeProfile
        binding.tvActiveProfile.text = profile?.name ?: "—"
        binding.tvActiveProfileType.text = profile?.type?.name ?: ""

        binding.btnSwitchProfile.setOnClickListener {
            startActivity(
                Intent(this, LoginActivity::class.java)
                    .putExtra(LoginActivity.EXTRA_MANAGE_PROFILES, true)
            )
            finish()
        }

        binding.btnRemoveProfile.setOnClickListener {
            val name = profile?.name ?: getString(R.string.settings_active_profile)
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.settings_remove_profile_title))
                .setMessage(getString(R.string.settings_remove_profile_confirm, name))
                .setPositiveButton(getString(R.string.settings_remove_profile_btn)) { _, _ ->
                    app.profileManager.remove(app.profileManager.activeProfileId)
                    startActivity(
                        Intent(this, LoginActivity::class.java)
                            .putExtra(LoginActivity.EXTRA_MANAGE_PROFILES, true)
                    )
                    finish()
                }
                .setNegativeButton(getString(R.string.btn_cancel), null)
                .show()
        }
    }
}

