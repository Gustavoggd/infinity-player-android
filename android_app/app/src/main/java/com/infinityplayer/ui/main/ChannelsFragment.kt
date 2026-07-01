package com.infinityplayer.ui.main

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.core.widget.addTextChangedListener
import com.infinityplayer.InfinityApp
import com.infinityplayer.R
import com.infinityplayer.data.model.Channel
import com.infinityplayer.data.model.ProfileType
import com.infinityplayer.data.repository.M3UParser
import com.infinityplayer.data.repository.StalkerRepository
import com.infinityplayer.data.repository.XtreamRepository
import com.infinityplayer.databinding.FragmentChannelsBinding
import com.infinityplayer.ui.common.ChannelAdapter
import com.infinityplayer.ui.player.PlayerActivity
import kotlinx.coroutines.launch
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.infinityplayer.data.model.HistoryEntry

/**
 * Fragment de canais ao vivo — equivalente à PlaylistScreen do Kivy.
 * Carrega canais conforme o tipo do perfil ativo.
 */
@UnstableApi
class ChannelsFragment : Fragment() {

    private var _binding: FragmentChannelsBinding? = null
    private val binding get() = _binding!!
    private val app get() = requireActivity().application as InfinityApp

    private var allChannels: List<Channel> = emptyList()
    private var categories: List<String> = emptyList()
    private var selectedCategory: String = ""
    private var searchQuery: String = ""
    private lateinit var channelAdapter: ChannelAdapter
    private lateinit var categoryAdapter: CategoryAdapter

    // Mini player embutido (TV ao vivo)
    private var miniPlayer: ExoPlayer? = null
    private var miniPlayerChannel: Channel? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentChannelsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupRecyclerViews()
        loadChannels()

        binding.swipeRefresh.setOnRefreshListener { loadChannels() }
        binding.swipeRefresh.setColorSchemeResources(R.color.accent_gold)
        binding.btnRetry.setOnClickListener { loadChannels() }
        binding.btnRefresh.setOnClickListener { loadChannels() }

        binding.searchInput.addTextChangedListener { text ->
            searchQuery = text?.toString()?.trim() ?: ""
            filterChannels()
        }

        // Controles do mini player
        binding.btnCloseMiniPlayer.setOnClickListener { hideMiniPlayer() }
        binding.miniPlayerView.setOnClickListener { openFullScreen() }
        binding.btnMiniPlayerFullscreen.setOnClickListener { openFullScreen() }
    }

    private fun setupRecyclerViews() {
        // Grid adaptativo: 3 cols em phones, mais em tablets
        val spanCount = if (resources.displayMetrics.widthPixels > 900) 5 else 3
        channelAdapter = ChannelAdapter { channel -> onChannelClicked(channel) }
        binding.rvChannels.layoutManager = GridLayoutManager(requireContext(), spanCount)
        binding.rvChannels.adapter = channelAdapter

        categoryAdapter = CategoryAdapter { category ->
            selectedCategory = category
            filterChannels()
        }
        binding.rvCategories.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.rvCategories.adapter = categoryAdapter
    }

    private fun loadChannels() {
        val profile = app.profileManager.activeProfile ?: return
        showLoading()

        lifecycleScope.launch {
            val result = when (profile.type) {
                ProfileType.M3U -> M3UParser().parseUrl(profile.m3uUrl)
                ProfileType.XTREAM -> XtreamRepository(
                    profile.xtreamServer, profile.xtreamUser, profile.xtreamPass
                ).getLiveChannels()
                ProfileType.STALKER -> StalkerRepository(
                    profile.stalkerPortal, profile.stalkerMac
                ).getLiveChannels()
            }

            result.onSuccess { channels ->
                allChannels = channels
                categories = channels.map { it.group }.filter { it.isNotEmpty() }.distinct().sorted()
                categoryAdapter.submitList(listOf("Todos") + categories)
                filterChannels()
                hideLoading()
                binding.swipeRefresh.isRefreshing = false
                val profile = app.profileManager.activeProfile
                binding.headerProfileName.text = profile?.name?.ifEmpty { "TV ao Vivo" } ?: "TV ao Vivo"
                binding.headerChannelCount.text = "${channels.size} canais"
            }.onFailure { err ->
                showError(err.message ?: getString(R.string.error_load_playlist))
                binding.swipeRefresh.isRefreshing = false
            }
        }
    }

    private fun filterChannels() {
        val byCat = if (selectedCategory.isEmpty() || selectedCategory == "Todos") allChannels
                    else allChannels.filter { it.group == selectedCategory }
        val filtered = if (searchQuery.isEmpty()) byCat
                       else byCat.filter { it.name.contains(searchQuery, ignoreCase = true) }

        if (filtered.isEmpty()) {
            binding.emptyState.visibility = View.VISIBLE
            binding.rvChannels.visibility = View.GONE
        } else {
            binding.emptyState.visibility = View.GONE
            binding.rvChannels.visibility = View.VISIBLE
            channelAdapter.submitList(filtered)
        }
        binding.labelChannelCount.text = "${filtered.size} canais"
    }

    // ── Navegação de canal ──────────────────────────────────────────────────

    private fun onChannelClicked(channel: Channel) {
        if (miniPlayerChannel?.id == channel.id &&
            binding.miniPlayerPanel.visibility == View.VISIBLE
        ) {
            // Segunda vez no mesmo canal → abre tela cheia
            openFullScreen()
        } else {
            // Primeira vez ou canal diferente → exibe mini player
            showMiniPlayer(channel)
        }
    }

    private fun showMiniPlayer(channel: Channel) {
        recordHistory(channel)
        miniPlayerChannel = channel
        channelAdapter.setSelectedChannel(channel.id)

        binding.miniPlayerPanel.visibility = View.VISIBLE
        binding.miniPlayerChannelName.text = channel.name
        binding.miniPlayerLoading.visibility = View.VISIBLE

        // Cache da lista para navegação de canais no player full screen
        app.channelListCache = allChannels.filter {
            selectedCategory.isEmpty() || selectedCategory == "Todos" || it.group == selectedCategory
        }

        releaseMiniPlayer()

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36")
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setAllowCrossProtocolRedirects(true)

        val player = ExoPlayer.Builder(requireContext())
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(5_000, 30_000, 1_500, 3_000)
                    .build()
            )
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpDataSourceFactory))
            .build()

        var retryCount = 0
        val watchdogHandler = Handler(Looper.getMainLooper())
        val MINI_BUFFER_TIMEOUT_MS = 8_000L

        /** Cria MediaItem com MIME type explícito para HLS/MPEG-TS. */
        fun liveMediaItem(url: String): MediaItem {
            val mime = when {
                url.endsWith(".m3u8", ignoreCase = true) -> androidx.media3.common.MimeTypes.APPLICATION_M3U8
                url.endsWith(".ts",   ignoreCase = true) -> androidx.media3.common.MimeTypes.VIDEO_MP2T
                else -> null
            }
            return MediaItem.Builder().setUri(url).apply {
                if (mime != null) setMimeType(mime)
            }.build()
        }

        fun altUrl(url: String) = when {
            url.endsWith(".ts",   ignoreCase = true) -> url.dropLast(3) + ".m3u8"
            url.endsWith(".m3u8", ignoreCase = true) -> url.dropLast(5) + ".ts"
            else -> url
        }

        player.addListener(object : Player.Listener {
            fun scheduleWatchdog(tryUrl: String) {
                watchdogHandler.removeCallbacksAndMessages(null)
                watchdogHandler.postDelayed({
                    if (miniPlayer?.playbackState == Player.STATE_BUFFERING) {
                        retryCount++
                        val nextUrl = when (retryCount) {
                            1    -> altUrl(tryUrl)   // 1ª: tenta o formato alternativo
                            2    -> channel.url       // 2ª: volta à URL original
                            else -> null
                        }
                        if (nextUrl != null) {
                            miniPlayer?.apply {
                                setMediaItem(liveMediaItem(nextUrl))
                                prepare()
                                playWhenReady = true
                            }
                            scheduleWatchdog(nextUrl)
                        } else {
                            _binding?.miniPlayerLoading?.visibility = View.GONE
                        }
                    }
                }, MINI_BUFFER_TIMEOUT_MS)
            }

            override fun onPlaybackStateChanged(state: Int) {
                val b = _binding ?: return
                b.miniPlayerLoading.visibility =
                    if (state == Player.STATE_BUFFERING) View.VISIBLE else View.GONE
                if (state == Player.STATE_BUFFERING) scheduleWatchdog(channel.url)
                else watchdogHandler.removeCallbacksAndMessages(null)
            }
            override fun onPlayerError(error: PlaybackException) {
                // Cancela watchdog para evitar race condition
                watchdogHandler.removeCallbacksAndMessages(null)
                retryCount++
                val tryUrl = when (retryCount) {
                    1    -> altUrl(channel.url)  // 1ª: tenta formato alternativo
                    2    -> channel.url           // 2ª: URL original
                    else -> null
                }
                if (tryUrl != null) {
                    Handler(Looper.getMainLooper()).postDelayed({
                        miniPlayer?.apply {
                            setMediaItem(liveMediaItem(tryUrl))
                            prepare()
                            playWhenReady = true
                        }
                    }, 1_500)
                } else {
                    _binding?.miniPlayerLoading?.visibility = View.GONE
                }
            }
        })

        binding.miniPlayerView.player = player
        player.setMediaItem(liveMediaItem(channel.url))
        player.playWhenReady = true
        player.prepare()
        miniPlayer = player
    }

    private fun hideMiniPlayer() {
        binding.miniPlayerPanel.visibility = View.GONE
        miniPlayerChannel = null
        channelAdapter.setSelectedChannel("")
        releaseMiniPlayer()
    }

    private fun releaseMiniPlayer() {
        miniPlayer?.apply { stop(); release() }
        miniPlayer = null
        _binding?.miniPlayerView?.player = null
    }

    private fun openFullScreen() {
        val channel = miniPlayerChannel ?: return
        // Libera o mini player completamente para fechar a conexão HTTP
        // antes que PlayerActivity tente abrir a mesma URL.
        // (pause() não fecha a conexão; o servidor IPTV rejeita a 2ª)
        releaseMiniPlayer()
        startActivity(Intent(requireContext(), PlayerActivity::class.java).apply {
            putExtra(PlayerActivity.EXTRA_CHANNEL, channel)
        })
    }

    private fun recordHistory(channel: Channel) {
        val profileId = app.profileManager.activeProfileId
        app.historyManager.record(
            profileId,
            HistoryEntry(
                contentId = channel.id,
                contentType = channel.type,
                name = channel.name,
                url = channel.url,
                logo = channel.logo
            )
        )
    }

    private fun showLoading() {
        binding.loadingState.visibility = View.VISIBLE
        binding.errorState.visibility = View.GONE
        binding.emptyState.visibility = View.GONE
        binding.swipeRefresh.visibility = View.GONE
    }

    private fun hideLoading() {
        binding.loadingState.visibility = View.GONE
        binding.swipeRefresh.visibility = View.VISIBLE
    }

    private fun showError(msg: String) {
        binding.loadingState.visibility = View.GONE
        binding.swipeRefresh.visibility = View.GONE
        binding.errorState.visibility = View.VISIBLE
        binding.errorText.text = msg
    }

    override fun onPause() {
        super.onPause()
        miniPlayer?.pause()
    }

    override fun onResume() {
        super.onResume()
        val ch = miniPlayerChannel
        if (ch != null) {
            if (miniPlayer == null) showMiniPlayer(ch)
            else miniPlayer?.play()
        }
    }

    override fun onDestroyView() {
        releaseMiniPlayer()
        super.onDestroyView()
        _binding = null
    }
}
