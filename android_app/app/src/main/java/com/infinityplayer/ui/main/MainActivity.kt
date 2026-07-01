package com.infinityplayer.ui.main

import android.content.Intent
import android.os.Bundle
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.infinityplayer.InfinityApp
import com.infinityplayer.R
import com.infinityplayer.ads.AdManager
import com.infinityplayer.databinding.ActivityMainBinding
import com.infinityplayer.ui.login.LoginActivity
import com.infinityplayer.ui.settings.SettingsActivity

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val app get() = application as InfinityApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (app.profileManager.activeProfileId.isEmpty()) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        AdManager.init(this)
        AdManager.attachBanner(binding.adContainer)

        checkAndShowCrashLog()
        setupSidebar()

        if (savedInstanceState == null) {
            showFragment(ChannelsFragment(), 0)
        }
    }

    private fun checkAndShowCrashLog() {
        val file = app.crashLogFile
        if (!file.exists()) return
        val full = file.readText()
        file.delete()
        val log = full.substringAfter("Caused by:", full).take(3000)
        AlertDialog.Builder(this)
            .setTitle("Crash detectado")
            .setMessage(log)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun setupSidebar() {
        binding.navLive.setOnClickListener { showFragment(ChannelsFragment(), 0) }
        binding.navMovies.setOnClickListener { showFragment(MoviesFragment(), 1) }
        binding.navSeries.setOnClickListener { showFragment(SeriesFragment(), 2) }
        binding.navFavorites.setOnClickListener { showFragment(FavoritesFragment(), 3) }
        binding.navHistory.setOnClickListener { showFragment(HistoryFragment(), 4) }
        binding.navSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.navProfile.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
        }
    }

    private fun showFragment(fragment: Fragment, index: Int) {
        updateNavSelection(index)
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment)
            .commit()
    }

    private fun updateNavSelection(index: Int) {
        val gold = ContextCompat.getColor(this, R.color.accent_gold)
        val secondary = ContextCompat.getColor(this, R.color.text_secondary)

        val icons = listOf<ImageView>(
            binding.navLiveIcon, binding.navMoviesIcon, binding.navSeriesIcon,
            binding.navFavoritesIcon, binding.navHistoryIcon
        )
        val texts = listOf<TextView>(
            binding.navLiveText, binding.navMoviesText, binding.navSeriesText,
            binding.navFavoritesText, binding.navHistoryText
        )
        val containers = listOf(
            binding.navLive, binding.navMovies, binding.navSeries,
            binding.navFavorites, binding.navHistory
        )

        icons.forEachIndexed { i, icon ->
            icon.setColorFilter(if (i == index) gold else secondary)
        }
        texts.forEachIndexed { i, text ->
            text.setTextColor(if (i == index) gold else secondary)
        }
        containers.forEachIndexed { i, container ->
            container.setBackgroundResource(if (i == index) R.drawable.bg_nav_selected else 0)
        }
    }
}