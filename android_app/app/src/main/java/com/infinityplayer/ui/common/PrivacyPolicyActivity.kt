package com.infinityplayer.ui.common

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.infinityplayer.BuildConfig
import com.infinityplayer.R

/**
 * Exibe a Política de Privacidade do app de forma offline (sem necessidade de internet).
 * Conforme exigência do Google Play para apps que coletam qualquer tipo de dado.
 * Também oferece link para a versão online hospedada.
 */
class PrivacyPolicyActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF121212.toInt())
        }

        // Botão "Ver versão online"
        val tvOnline = TextView(this).apply {
            setPadding(48, 32, 48, 8)
            textSize = 13f
            setTextColor(0xFF4FC3F7.toInt())
            text = buildOnlineSpan()
            movementMethod = LinkMovementMethod.getInstance()
            highlightColor = 0x224FC3F7
        }
        root.addView(tvOnline)

        // Texto completo offline
        val tvPolicy = TextView(this).apply {
            setPadding(48, 8, 48, 48)
            textSize = 14f
            setTextColor(0xFFEEEEEE.toInt())
            text = getString(R.string.privacy_policy_full_text)
        }
        val scroll = ScrollView(this)
        scroll.addView(root)
        root.addView(tvPolicy)

        setContentView(scroll)
        title = getString(R.string.privacy_policy_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
    }

    private fun buildOnlineSpan(): SpannableString {
        val label = "Abrir versão online ↗"
        val span = SpannableString(label)
        span.setSpan(object : ClickableSpan() {
            override fun onClick(widget: View) {
                val url = BuildConfig.PRIVACY_POLICY_URL
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }
        }, 0, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return span
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
