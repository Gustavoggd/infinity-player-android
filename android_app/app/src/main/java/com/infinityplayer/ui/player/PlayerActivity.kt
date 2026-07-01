package com.infinityplayer.ui.player

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Rational
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.infinityplayer.InfinityApp
import com.infinityplayer.R
import com.infinityplayer.ads.AdManager
import com.infinityplayer.data.model.Channel
import com.infinityplayer.data.model.StreamType
import com.infinityplayer.databinding.ActivityPlayerBinding
import java.util.concurrent.TimeUnit

/**
 * PlayerActivity com ExoPlayer (Media3) — equivalente ao PlayerScreen do Kivy.
 *
 * Funcionalidades:
 * - Reprodução de live streams (HLS, MPEG-TS, RTSP)
 * - Navegação entre canais (anterior/próximo)
 * - Controles com auto-hide após 4s
 * - Favorito toggle
 * - Picture-in-Picture (Android 8+)
 * - Salva posição no histórico (para VOD)
 */
@UnstableApi
class PlayerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlayerBinding
    private val app get() = application as InfinityApp

    private var player: ExoPlayer? = null
    private var currentChannel: Channel? = null
    private var channelList: List<Channel> = emptyList()
    private var currentIndex = 0
    private var liveRetryCount = 0

    private val hideHandler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable { hideControls() }
    private val CONTROLS_TIMEOUT_MS = 4000L

    private val progressHandler = Handler(Looper.getMainLooper())
    private val progressUpdateRunnable = object : Runnable {
        override fun run() {
            updateSeekBar()
            progressHandler.postDelayed(this, 500)
        }
    }

    // Watchdog: detecta live stream preso em BUFFERING sem disparar onPlayerError
    private val liveWatchdogHandler = Handler(Looper.getMainLooper())
    private val LIVE_BUFFER_TIMEOUT_MS = 8_000L
    private val liveWatchdogRunnable: Runnable = Runnable {
        val ch = currentChannel ?: return@Runnable
        if (ch.type == StreamType.LIVE && player?.playbackState == Player.STATE_BUFFERING) {
            liveRetryCount++
            val altUrl = when {
                ch.url.endsWith(".ts", ignoreCase = true)  -> ch.url.dropLast(3) + ".m3u8"
                ch.url.endsWith(".m3u8", ignoreCase = true) -> ch.url.dropLast(5) + ".ts"
                else -> null
            }
            when {
                liveRetryCount == 1 && altUrl != null -> {
                    // 1ª tentativa: troca para o formato alternativo
                    // onPlaybackStateChanged(BUFFERING) irá reagendar o watchdog automaticamente
                    player?.run {
                        setMediaItem(liveMediaItem(altUrl))
                        prepare()
                        playWhenReady = true
                    }
                }
                liveRetryCount == 2 -> {
                    // 2ª tentativa: reconecta com a URL original
                    player?.run {
                        setMediaItem(liveMediaItem(ch.url))
                        prepare()
                        playWhenReady = true
                    }
                }
                else -> showError(getString(R.string.player_no_signal))
            }
        }
    }

    // ── Lifecycle ────────────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        enableFullscreen()

        @Suppress("DEPRECATION")
        currentChannel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            intent.getParcelableExtra(EXTRA_CHANNEL, Channel::class.java)
        else intent.getParcelableExtra(EXTRA_CHANNEL)

        // Lê lista do cache em memória para evitar TransactionTooLargeException
        channelList = app.channelListCache.ifEmpty {
            currentChannel?.let { listOf(it) } ?: emptyList()
        }

        currentIndex = channelList.indexOfFirst { it.id == currentChannel?.id }.coerceAtLeast(0)

        initPlayer()
        setupControls()
        playCurrentChannel()

        // Intersticial AdMob somente para VOD e apenas na versão free
        if (currentChannel?.type != StreamType.LIVE) AdManager.onPlayerOpened(this)
    }

    override fun onStart() {
        super.onStart()
        if (Build.VERSION.SDK_INT >= 24) player?.playWhenReady = true
    }

    override fun onResume() {
        super.onResume()
        if (Build.VERSION.SDK_INT < 24) player?.playWhenReady = true
    }

    override fun onPause() {
        super.onPause()
        if (Build.VERSION.SDK_INT < 24) player?.pause()
    }

    override fun onStop() {
        super.onStop()
        if (Build.VERSION.SDK_INT >= 24) {
            if (!isInPictureInPictureMode) player?.pause()
        }
    }

    override fun onDestroy() {
        progressHandler.removeCallbacks(progressUpdateRunnable)
        saveHistory()
        releasePlayer()
        super.onDestroy()
    }

    // ── Inicialização do player ──────────────────────────────────────────────

    private fun initPlayer() {
        val isLive = currentChannel?.type == StreamType.LIVE

        val loadControl = if (isLive) {
            // Live: buffers mínimos para iniciar rapidamente (<500ms)
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    3_000,   // minBuffer: mantém 3s
                    20_000,  // maxBuffer: até 20s
                    500,     // inicia playback com 500ms
                    1_500    // retoma após rebuffer com 1.5s
                )
                .build()
        } else {
            // VOD: usa configuração do usuário
            val bufferMs = TimeUnit.SECONDS.toMillis(
                app.settingsManager.bufferSeconds.toLong()
            ).toInt()
            val playbackMs = minOf(1_500, bufferMs)
            val rebufferMs = minOf(3_000, bufferMs)
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(bufferMs, bufferMs * 4, playbackMs, rebufferMs)
                .build()
        }

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setAllowCrossProtocolRedirects(true)

        player = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpDataSourceFactory))
            .build()
            .also { exo ->
                binding.playerView.player = exo
                exo.addListener(playerListener)
            }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            when (state) {
                Player.STATE_BUFFERING -> {
                    showLoading(getString(R.string.player_buffering))
                    if (currentChannel?.type == StreamType.LIVE) {
                        liveWatchdogHandler.removeCallbacks(liveWatchdogRunnable)
                        liveWatchdogHandler.postDelayed(liveWatchdogRunnable, LIVE_BUFFER_TIMEOUT_MS)
                    }
                }
                Player.STATE_READY -> {
                    hideLoading()
                    updateResolutionBadge()
                    liveWatchdogHandler.removeCallbacks(liveWatchdogRunnable)
                }
                Player.STATE_ENDED -> {
                    liveWatchdogHandler.removeCallbacks(liveWatchdogRunnable)
                    if (currentChannel?.type != StreamType.LIVE) showError(getString(R.string.player_no_signal))
                }
                Player.STATE_IDLE -> liveWatchdogHandler.removeCallbacks(liveWatchdogRunnable)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            // Cancela watchdog para evitar race condition entre os dois handlers
            liveWatchdogHandler.removeCallbacks(liveWatchdogRunnable)
            if (currentChannel?.type == StreamType.LIVE) {
                liveRetryCount++
                val ch = currentChannel ?: return
                showLoading(getString(R.string.player_buffering))
                val altUrl = when {
                    ch.url.endsWith(".ts", ignoreCase = true)  -> ch.url.dropLast(3) + ".m3u8"
                    ch.url.endsWith(".m3u8", ignoreCase = true) -> ch.url.dropLast(5) + ".ts"
                    else -> null
                }
                when {
                    liveRetryCount == 1 && altUrl != null -> {
                        // 1ª tentativa: tenta formato alternativo (.ts <-> .m3u8)
                        Handler(Looper.getMainLooper()).postDelayed({
                            player?.run {
                                setMediaItem(liveMediaItem(altUrl))
                                prepare()
                                playWhenReady = true
                            }
                        }, 1_500)
                    }
                    liveRetryCount == 2 -> {
                        // 2ª tentativa: reconecta com a URL original
                        Handler(Looper.getMainLooper()).postDelayed({
                            player?.run {
                                setMediaItem(liveMediaItem(ch.url))
                                prepare()
                                playWhenReady = true
                            }
                        }, 1_500)
                    }
                    else -> showError(getString(R.string.player_no_signal))
                }
            } else {
                showError(error.message ?: getString(R.string.player_error))
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            binding.btnPlayPause.setImageResource(
                if (isPlaying) android.R.drawable.ic_media_pause
                else android.R.drawable.ic_media_play
            )
        }
    }

    // ── Reprodução ───────────────────────────────────────────────────────────

    /** Cria MediaItem com MIME type explícito para streams ao vivo (melhora detecção do ExoPlayer). */
    private fun liveMediaItem(url: String): MediaItem {
        val mime = when {
            url.endsWith(".m3u8", ignoreCase = true) -> androidx.media3.common.MimeTypes.APPLICATION_M3U8
            url.endsWith(".ts",   ignoreCase = true) -> androidx.media3.common.MimeTypes.VIDEO_MP2T
            else -> null
        }
        return MediaItem.Builder().setUri(url).apply {
            if (mime != null) setMimeType(mime)
        }.build()
    }

    private fun playCurrentChannel() {
        // Reseta contadores para que retries e botão "Tentar novamente" funcionem corretamente
        liveRetryCount = 0
        liveWatchdogHandler.removeCallbacks(liveWatchdogRunnable)
        val ch = currentChannel ?: return
        showLoading(getString(R.string.player_loading))
        binding.playerTitle.text = ch.name
        updateFavoriteIcon()

        val isVod = ch.type != StreamType.LIVE
        binding.seekBar.visibility = if (isVod) View.VISIBLE else View.GONE
        binding.timeText.visibility = if (isVod) View.VISIBLE else View.GONE
        binding.btnSpeed.visibility = if (isVod) View.VISIBLE else View.GONE
        progressHandler.removeCallbacks(progressUpdateRunnable)
        if (isVod) progressHandler.postDelayed(progressUpdateRunnable, 500)

        // Auto-resume: restaura posição anterior para VOD
        val startPositionMs = if (isVod && app.settingsManager.autoResume) {
            val saved = app.historyManager.getSavedPosition(app.profileManager.activeProfileId, ch.id)
            val durMs = app.historyManager.getAll(app.profileManager.activeProfileId)
                .firstOrNull { it.contentId == ch.id }?.durationMs ?: 0L
            // Não retomar se estiver nos últimos 30s ou se não há posição salva
            if (saved > 0L && (durMs <= 0L || saved < durMs - 30_000L)) saved else 0L
        } else 0L

        val mediaItem = if (ch.type == StreamType.LIVE) liveMediaItem(ch.url) else MediaItem.fromUri(ch.url)
        player?.apply {
            setMediaItem(mediaItem, startPositionMs)
            playWhenReady = true
            prepare()
        }
        scheduleHideControls()
    }

    private fun playChannel(channel: Channel) {
        liveRetryCount = 0
        liveWatchdogHandler.removeCallbacks(liveWatchdogRunnable)
        currentChannel = channel
        currentIndex = channelList.indexOf(channel).coerceAtLeast(0)
        playCurrentChannel()
    }

    // ── Controles ────────────────────────────────────────────────────────────

    private fun setupControls() {
        // Toque na tela — mostrar/ocultar controles
        binding.playerView.setOnClickListener { toggleControls() }
        binding.centerTouchArea.setOnClickListener {
            player?.let { if (it.isPlaying) it.pause() else it.play() }
            scheduleHideControls()
        }

        binding.btnClose.setOnClickListener { finish() }
        binding.btnFavorite.setOnClickListener { toggleFavorite() }
        binding.btnPip.setOnClickListener { enterPip() }
        binding.btnEpg.setOnClickListener { toggleEpgPanel() }

        binding.btnPrevChannel.setOnClickListener {
            if (currentIndex > 0) playChannel(channelList[--currentIndex])
        }
        binding.btnNextChannel.setOnClickListener {
            if (currentIndex < channelList.size - 1) playChannel(channelList[++currentIndex])
        }

        // Velocidade (só VOD)
        binding.btnSpeed.setOnClickListener { cycleSpeed() }

        // SeekBar (só VOD)
        binding.seekBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val duration = player?.duration ?: 0L
                    if (duration > 0) {
                        val posMs = (progress.toLong() * duration) / 1000L
                        binding.timeText.text = "${formatMs(posMs)} / ${formatMs(duration)}"
                    }
                }
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {
                hideHandler.removeCallbacks(hideRunnable)
            }
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {
                val duration = player?.duration ?: 0L
                if (duration > 0) {
                    val progress = seekBar?.progress ?: 0
                    val posMs = (progress.toLong() * duration) / 1000L
                    player?.seekTo(posMs)
                }
                scheduleHideControls()
            }
        })
    }

    private fun toggleControls() {
        if (binding.controlsOverlay.visibility == View.VISIBLE) {
            hideControls()
        } else {
            showControls()
        }
    }

    private fun showControls() {
        binding.controlsOverlay.visibility = View.VISIBLE
        scheduleHideControls()
    }

    private fun hideControls() {
        binding.controlsOverlay.visibility = View.GONE
        hideHandler.removeCallbacks(hideRunnable)
    }

    private fun scheduleHideControls() {
        hideHandler.removeCallbacks(hideRunnable)
        hideHandler.postDelayed(hideRunnable, CONTROLS_TIMEOUT_MS)
    }

    // ── Navegação D-pad / Controle Remoto (Android TV e TV Box) ──────────────────

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        return when (keyCode) {
            // Play / Pause — botão OK/Enter do controle
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                player?.let { if (it.isPlaying) it.pause() else it.play() }
                showControls()
                true
            }
            // Retroceder 10s (VOD) ou canal anterior (Live)
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                if (currentChannel?.type != StreamType.LIVE) {
                    player?.seekTo((player!!.currentPosition - 10_000L).coerceAtLeast(0L))
                } else if (currentIndex > 0) {
                    playChannel(channelList[--currentIndex])
                }
                showControls()
                true
            }
            // Avançar 10s (VOD) ou próximo canal (Live)
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                if (currentChannel?.type != StreamType.LIVE) {
                    player?.seekTo(player!!.currentPosition + 10_000L)
                } else if (currentIndex < channelList.size - 1) {
                    playChannel(channelList[++currentIndex])
                }
                showControls()
                true
            }
            // Canal anterior (Live) / não faz nada em VOD
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_PAGE_UP,
            KeyEvent.KEYCODE_CHANNEL_UP -> {
                if (currentChannel?.type == StreamType.LIVE && currentIndex > 0)
                    playChannel(channelList[--currentIndex])
                true
            }
            // Próximo canal (Live)
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_PAGE_DOWN,
            KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                if (currentChannel?.type == StreamType.LIVE && currentIndex < channelList.size - 1)
                    playChannel(channelList[++currentIndex])
                true
            }
            // Voltar / fechar
            KeyEvent.KEYCODE_BACK -> { finish(); true }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    // ── Favorito ─────────────────────────────────────────────────────────────

    private fun toggleFavorite() {
        val ch = currentChannel ?: return
        val profileId = app.profileManager.activeProfileId
        val entry = com.infinityplayer.data.model.FavoriteEntry(
            contentId = ch.id,
            contentType = ch.type,
            name = ch.name,
            url = ch.url,
            logo = ch.logo,
            group = ch.group
        )
        val isFav = app.favoritesManager.toggle(profileId, entry)
        updateFavoriteIcon()
        Toast.makeText(
            this,
            if (isFav) getString(R.string.added_to_favorites) else getString(R.string.removed_from_favorites),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun updateFavoriteIcon() {
        val ch = currentChannel ?: return
        val isFav = app.favoritesManager.isFavorite(app.profileManager.activeProfileId, ch.id)
        binding.btnFavorite.setImageResource(
            if (isFav) android.R.drawable.btn_star_big_on
            else android.R.drawable.btn_star_big_off
        )
    }

    // ── EPG Panel ────────────────────────────────────────────────────────────

    private fun toggleEpgPanel() {
        binding.epgPanel.visibility =
            if (binding.epgPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
    }

    // ── SeekBar / Progresso (VOD) ────────────────────────────────────────────

    private fun updateSeekBar() {
        val p = player ?: return
        val duration = p.duration.takeIf { it > 0 } ?: return
        val position = p.currentPosition
        binding.seekBar.max = 1000
        binding.seekBar.progress = ((position.toFloat() / duration) * 1000).toInt()
        binding.timeText.text = "${formatMs(position)} / ${formatMs(duration)}"
    }

    private fun formatMs(ms: Long): String {
        val totalSeconds = ms / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
        else "%02d:%02d".format(minutes, seconds)
    }

    // ── Velocidade (VOD) ─────────────────────────────────────────────────────

    private val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    private var speedIndex = 2  // 1x

    private fun cycleSpeed() {
        speedIndex = (speedIndex + 1) % speeds.size
        val speed = speeds[speedIndex]
        player?.setPlaybackSpeed(speed)
        binding.btnSpeed.text = if (speed == 1f) "1×" else "${speed}×"
    }

    // ── Badges ───────────────────────────────────────────────────────────────

    private fun updateResolutionBadge() {
        val fmt = player?.videoFormat
        if (fmt != null) {
            val res = when {
                fmt.height >= 2160 -> "4K"
                fmt.height >= 1080 -> "FHD"
                fmt.height >= 720 -> "HD"
                else -> "${fmt.height}p"
            }
            binding.badgeResolution.text = res
            binding.badgeResolution.visibility = View.VISIBLE
            binding.badgeCodec.text = fmt.sampleMimeType?.removePrefix("video/")?.uppercase() ?: ""
            binding.badgeCodec.visibility = View.VISIBLE
        }
    }

    // ── PiP ──────────────────────────────────────────────────────────────────

    private fun enterPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPiP: Boolean, configuration: android.content.res.Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPiP, configuration)
        binding.controlsOverlay.visibility = if (isInPiP) View.GONE else View.VISIBLE
    }

    // ── Estados visuais ──────────────────────────────────────────────────────

    private fun showLoading(msg: String) {
        binding.loadingText.text = msg
        binding.loadingOverlay.visibility = View.VISIBLE
        binding.errorOverlay.visibility = View.GONE
    }

    private fun hideLoading() {
        binding.loadingOverlay.visibility = View.GONE
    }

    private fun showError(msg: String) {
        binding.loadingOverlay.visibility = View.GONE
        binding.errorText.text = msg
        binding.errorOverlay.visibility = View.VISIBLE
        binding.btnRetry.setOnClickListener { playCurrentChannel() }
    }

    // ── Fullscreen ───────────────────────────────────────────────────────────

    private fun enableFullscreen() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.insetsController?.let {
                    it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                    it.systemBarsBehavior =
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            } else {
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = (
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                )
            }
        } catch (_: Exception) { /* ignora falhas de insets em emuladores */ }
    }

    // ── Histórico ────────────────────────────────────────────────────────────

    private fun saveHistory() {
        val ch = currentChannel ?: return
        val posMs = player?.currentPosition ?: 0L
        val durMs = player?.duration?.takeIf { it > 0 } ?: 0L
        val entry = com.infinityplayer.data.model.HistoryEntry(
            contentId = ch.id,
            contentType = ch.type,
            name = ch.name,
            url = ch.url,
            logo = ch.logo,
            positionMs = posMs,
            durationMs = durMs
        )
        app.historyManager.record(app.profileManager.activeProfileId, entry)
    }

    // ── Limpeza ──────────────────────────────────────────────────────────────

    private fun releasePlayer() {
        hideHandler.removeCallbacks(hideRunnable)
        liveWatchdogHandler.removeCallbacks(liveWatchdogRunnable)
        player?.apply {
            removeListener(playerListener)
            stop()
            release()
        }
        player = null
    }

    companion object {
        const val EXTRA_CHANNEL = "extra_channel"
        const val EXTRA_CHANNEL_LIST = "extra_channel_list"
    }
}
