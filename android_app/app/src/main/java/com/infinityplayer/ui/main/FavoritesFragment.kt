package com.infinityplayer.ui.main

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.infinityplayer.InfinityApp
import com.infinityplayer.R
import com.infinityplayer.data.model.Channel
import com.infinityplayer.data.model.FavoriteEntry
import com.infinityplayer.data.model.StreamType
import com.infinityplayer.data.model.VodItem
import com.infinityplayer.databinding.FragmentChannelsBinding
import com.infinityplayer.ui.common.MovieAdapter
import com.infinityplayer.ui.detail.DetailActivity
import com.infinityplayer.ui.player.PlayerActivity

/** Fragment de favoritos — exibe Canais, Filmes e Séries favoritos com filtro e busca */
class FavoritesFragment : Fragment() {
    private var _binding: FragmentChannelsBinding? = null
    private val binding get() = _binding!!
    private val app get() = requireActivity().application as InfinityApp

    private var allFavorites: List<FavoriteEntry> = emptyList()
    private var selectedType: String = "Tudo"
    private var searchQuery: String = ""
    private lateinit var contentAdapter: MovieAdapter
    private lateinit var typeAdapter: CategoryAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentChannelsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val spanCount = if (resources.displayMetrics.widthPixels > 900) 4 else 3
        contentAdapter = MovieAdapter { item -> openContent(item) }
        binding.rvChannels.layoutManager = GridLayoutManager(requireContext(), spanCount)
        binding.rvChannels.adapter = contentAdapter

        typeAdapter = CategoryAdapter { type ->
            selectedType = type
            applyFilters()
        }
        binding.rvCategories.layoutManager =
            LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.rvCategories.adapter = typeAdapter
        typeAdapter.submitList(listOf("Tudo", "Canais", "Filmes", "Séries"))

        binding.swipeRefresh.isEnabled = false
        binding.btnRefresh.visibility = View.GONE
        binding.headerProfileName.text = "Favoritos"
        binding.headerChannelCount.text = ""

        binding.searchInput.addTextChangedListener { text ->
            searchQuery = text?.toString()?.trim() ?: ""
            applyFilters()
        }

        loadFavorites()
    }

    override fun onResume() {
        super.onResume()
        loadFavorites()
    }

    private fun loadFavorites() {
        val profileId = app.profileManager.activeProfileId
        allFavorites = app.favoritesManager.getAll(profileId)
        applyFilters()
    }

    private fun applyFilters() {
        val byType = when (selectedType) {
            "Canais" -> allFavorites.filter { it.contentType == StreamType.LIVE }
            "Filmes" -> allFavorites.filter { it.contentType == StreamType.MOVIE }
            "Séries" -> allFavorites.filter { it.contentType == StreamType.SERIES }
            else     -> allFavorites
        }
        val filtered = if (searchQuery.isEmpty()) byType
                       else byType.filter { it.name.contains(searchQuery, ignoreCase = true) }

        val items = filtered.map { fav ->
            VodItem(
                id = fav.contentId,
                name = fav.name,
                url = fav.url,
                poster = fav.logo,
                genre = fav.group,
                type = fav.contentType
            )
        }
        contentAdapter.submitList(items)

        val label = when (selectedType) {
            "Canais" -> if (items.size == 1) "canal" else "canais"
            "Filmes" -> if (items.size == 1) "filme" else "filmes"
            "Séries" -> if (items.size == 1) "série" else "séries"
            else     -> if (items.size == 1) "item" else "itens"
        }
        binding.labelChannelCount.text = "${items.size} $label"

        if (items.isEmpty()) {
            binding.emptyState.text = if (allFavorites.isEmpty())
                getString(R.string.favorites_empty)
            else
                "Nenhum resultado encontrado"
            binding.emptyState.visibility = View.VISIBLE
            binding.rvChannels.visibility = View.GONE
        } else {
            binding.emptyState.visibility = View.GONE
            binding.rvChannels.visibility = View.VISIBLE
        }
    }

    private fun openContent(item: VodItem) {
        if (item.type == StreamType.LIVE) {
            val channel = Channel(
                id = item.id, name = item.name, url = item.url,
                logo = item.poster, group = item.genre
            )
            app.channelListCache = listOf(channel)
            startActivity(Intent(requireContext(), PlayerActivity::class.java).apply {
                putExtra(PlayerActivity.EXTRA_CHANNEL, channel)
            })
        } else {
            startActivity(Intent(requireContext(), DetailActivity::class.java).apply {
                putExtra(DetailActivity.EXTRA_VOD, item)
            })
        }
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}

