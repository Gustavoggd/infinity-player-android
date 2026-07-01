package com.infinityplayer.ui.main

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.infinityplayer.InfinityApp
import com.infinityplayer.R
import com.infinityplayer.data.model.ProfileType
import com.infinityplayer.data.model.StreamType
import com.infinityplayer.data.model.VodItem
import com.infinityplayer.data.repository.M3UParser
import com.infinityplayer.data.repository.XtreamRepository
import com.infinityplayer.databinding.FragmentChannelsBinding
import com.infinityplayer.ui.common.MovieAdapter
import com.infinityplayer.ui.detail.DetailActivity
import kotlinx.coroutines.launch

/** Fragment de séries — equivalente à aba Séries do Kivy */
class SeriesFragment : Fragment() {
    private var _binding: FragmentChannelsBinding? = null
    private val binding get() = _binding!!
    private val app get() = requireActivity().application as InfinityApp
    private lateinit var adapter: MovieAdapter
    private var allItems: List<VodItem> = emptyList()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentChannelsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.categoryPanel.visibility = View.VISIBLE
        val spanCount = if (resources.displayMetrics.widthPixels > 900) 4 else 3
        adapter = MovieAdapter { item -> openDetail(item) }
        binding.rvChannels.layoutManager = GridLayoutManager(requireContext(), spanCount)
        binding.rvChannels.adapter = adapter

        val catAdapter = CategoryAdapter { cat ->
            val filtered = if (cat == "Todos") allItems else allItems.filter { it.genre == cat }
            adapter.submitList(filtered)
        }
        binding.rvCategories.layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.rvCategories.adapter = catAdapter

        binding.swipeRefresh.setColorSchemeResources(R.color.accent_gold)
        binding.swipeRefresh.setOnRefreshListener { loadItems() }
        binding.btnRetry.setOnClickListener { loadItems() }
        loadItems()

        binding.searchInput.addTextChangedListener { text ->
            val query = text?.toString()?.trim() ?: ""
            val filtered = if (query.isEmpty()) allItems else allItems.filter { it.name.contains(query, ignoreCase = true) }
            adapter.submitList(filtered)
        }
    }

    private fun loadItems() {
        val profile = app.profileManager.activeProfile ?: return
        showLoading()
        lifecycleScope.launch {
            val result: Result<List<VodItem>> = when (profile.type) {
                ProfileType.XTREAM -> XtreamRepository(
                    profile.xtreamServer, profile.xtreamUser, profile.xtreamPass
                ).getSeries()
                ProfileType.M3U -> M3UParser().parseUrl(profile.m3uUrl).map { channels ->
                    channels.filter { it.type == StreamType.SERIES }.map { ch ->
                        VodItem(id = ch.id, name = ch.name, url = ch.url, poster = ch.logo, genre = ch.group, type = StreamType.SERIES)
                    }
                }
                ProfileType.STALKER -> Result.success(emptyList())
            }
            result
                .onSuccess { items ->
                    allItems = items
                    adapter.submitList(items)
                    val cats = items.map { it.genre }.filter { it.isNotEmpty() }.distinct().sorted()
                    (binding.rvCategories.adapter as? CategoryAdapter)?.submitList(listOf("Todos") + cats)
                    hideLoading()
                    binding.swipeRefresh.isRefreshing = false
                }
                .onFailure {
                    showError(it.message ?: getString(R.string.error_load_playlist))
                    binding.swipeRefresh.isRefreshing = false
                }
        }
    }

    private fun openDetail(item: VodItem) {
        startActivity(Intent(requireContext(), DetailActivity::class.java).also {
            it.putExtra(DetailActivity.EXTRA_VOD, item)
        })
    }

    private fun showLoading() { binding.loadingState.visibility = View.VISIBLE; binding.swipeRefresh.visibility = View.GONE; binding.errorState.visibility = View.GONE }
    private fun hideLoading() { binding.loadingState.visibility = View.GONE; binding.swipeRefresh.visibility = View.VISIBLE }
    private fun showError(msg: String) { binding.loadingState.visibility = View.GONE; binding.swipeRefresh.visibility = View.GONE; binding.errorState.visibility = View.VISIBLE; binding.errorText.text = msg }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
