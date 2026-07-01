package com.infinityplayer.ui.detail

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.infinityplayer.InfinityApp
import com.infinityplayer.R
import com.infinityplayer.data.model.Channel
import com.infinityplayer.data.model.Episode
import com.infinityplayer.data.model.ProfileType
import com.infinityplayer.data.model.StreamType
import com.infinityplayer.data.model.VodItem
import com.infinityplayer.data.repository.XtreamRepository
import com.infinityplayer.databinding.ActivityDetailBinding
import com.infinityplayer.databinding.BottomSheetEpisodesBinding
import com.infinityplayer.ui.player.PlayerActivity
import kotlinx.coroutines.launch

/**
 * Tela de detalhes de Filme ou Série — equivalente ao MovieDetailScreen do Kivy.
 * Exibe poster, título, rating, sinopse, diretor, elenco e botão de reprodução.
 */
class DetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDetailBinding
    private val app get() = application as InfinityApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        @Suppress("DEPRECATION")
        val vod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            intent.getParcelableExtra(EXTRA_VOD, VodItem::class.java)
        else intent.getParcelableExtra(EXTRA_VOD)

        if (vod == null) { finish(); return }

        bindVod(vod)
    }

    private fun bindVod(vod: VodItem) {
        Glide.with(this).load(vod.poster.ifEmpty { null })
            .placeholder(R.drawable.bg_card).into(binding.detailPoster)

        binding.detailTitle.text = vod.name
        binding.detailMeta.text = buildString {
            if (vod.year.isNotEmpty()) append(vod.year)
            if (vod.duration.isNotEmpty()) { if (isNotEmpty()) append(" · "); append(vod.duration) }
            if (vod.genre.isNotEmpty()) { if (isNotEmpty()) append(" · "); append(vod.genre) }
        }
        if (vod.rating.isNotEmpty() && vod.rating != "0") {
            binding.detailRating.text = "★ ${vod.rating}"
            binding.detailRating.visibility = View.VISIBLE
        }
        binding.detailPlot.text = vod.plot.ifEmpty { "Sem descrição disponível." }
        if (vod.director.isNotEmpty()) {
            binding.detailDirector.text = "Diretor: ${vod.director}"
            binding.detailDirector.visibility = View.VISIBLE
        }
        if (vod.actors.isNotEmpty()) {
            binding.detailActors.text = "Elenco: ${vod.actors}"
            binding.detailActors.visibility = View.VISIBLE
        }

        // Favorito
        val profileId = app.profileManager.activeProfileId
        updateFavIcon(vod, profileId)
        binding.btnFavorite.setOnClickListener {
            val entry = com.infinityplayer.data.model.FavoriteEntry(
                contentId = vod.id, contentType = vod.type,
                name = vod.name, url = vod.url, logo = vod.poster
            )
            app.favoritesManager.toggle(profileId, entry)
            updateFavIcon(vod, profileId)
        }

        // Reproduzir
        if (vod.type == StreamType.SERIES) binding.btnPlay.text = "Ver Episódios"
        binding.btnPlay.setOnClickListener {
            if (vod.type == StreamType.SERIES && vod.url.isEmpty()) {
                loadAndShowEpisodes(vod)
            } else {
                val ch = Channel(id = vod.id, name = vod.name, url = vod.url, logo = vod.poster, type = vod.type)
                startActivity(Intent(this, PlayerActivity::class.java).also {
                    it.putExtra(PlayerActivity.EXTRA_CHANNEL, ch)
                })
            }
        }

        binding.btnBack.setOnClickListener { finish() }
    }

    private fun loadAndShowEpisodes(vod: VodItem) {
        val profile = app.profileManager.activeProfile ?: return
        if (profile.type != ProfileType.XTREAM) {
            Toast.makeText(this, "Episódios disponíveis apenas em perfis Xtream", Toast.LENGTH_SHORT).show()
            return
        }
        binding.btnPlay.isEnabled = false
        lifecycleScope.launch {
            val result = XtreamRepository(profile.xtreamServer, profile.xtreamUser, profile.xtreamPass)
                .getSeriesEpisodes(vod.id)
            binding.btnPlay.isEnabled = true
            result.onSuccess { episodes ->
                if (episodes.isEmpty()) {
                    Toast.makeText(this@DetailActivity, "Nenhum episódio disponível", Toast.LENGTH_SHORT).show()
                    return@onSuccess
                }
                showEpisodesBottomSheet(vod, episodes)
            }
            result.onFailure {
                Toast.makeText(this@DetailActivity, "Erro ao carregar episódios: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showEpisodesBottomSheet(vod: VodItem, episodes: List<Episode>) {
        val dialog = BottomSheetDialog(this)
        val sheetBinding = BottomSheetEpisodesBinding.inflate(layoutInflater)
        dialog.setContentView(sheetBinding.root)

        sheetBinding.sheetSeriesTitle.text = vod.name

        // Agrupa por temporada
        val seasonMap: Map<Int, List<Episode>> = episodes
            .groupBy { it.season }
            .toSortedMap()
        val seasonNumbers = seasonMap.keys.toList()

        // Adapter de episódios
        val episodeAdapter = EpisodeAdapter { ep ->
            dialog.dismiss()
            val label = "T${ep.season} E${ep.episode.toString().padStart(2, '0')}"
            val ch = Channel(
                id = ep.id,
                name = "${vod.name} · $label",
                url = ep.url,
                logo = vod.poster,
                type = StreamType.SERIES_EPISODE
            )
            startActivity(Intent(this@DetailActivity, PlayerActivity::class.java).also {
                it.putExtra(PlayerActivity.EXTRA_CHANNEL, ch)
            })
        }

        sheetBinding.rvEpisodes.layoutManager = LinearLayoutManager(this)
        sheetBinding.rvEpisodes.adapter = episodeAdapter

        // Spinner de temporadas
        val seasonLabels = seasonNumbers.map { "Temporada $it" }
        val spinnerAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, seasonLabels)
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        sheetBinding.spinnerSeason.adapter = spinnerAdapter

        fun loadSeason(seasonNum: Int) {
            val eps = seasonMap[seasonNum] ?: emptyList()
            episodeAdapter.submitList(eps.map { ep ->
                ep.copy(title = cleanEpisodeTitle(vod.name, ep.title))
            })
        }

        sheetBinding.spinnerSeason.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                loadSeason(seasonNumbers[position])
            }
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        // Carrega primeira temporada
        loadSeason(seasonNumbers.first())
        dialog.show()
    }

    /** Remove o nome da série e padrões S01E01 redundantes do título do episódio. */
    private fun cleanEpisodeTitle(seriesName: String, rawTitle: String): String {
        var title = rawTitle.trim()
        // Remove prefixo com nome da série (case-insensitive)
        if (title.startsWith(seriesName, ignoreCase = true)) {
            title = title.drop(seriesName.length).trimStart(' ', '-', '–', '|', ':')
        }
        // Remove sufixo "S01 E01" / "S1E01" / "S01E01"
        title = title.replace(Regex("\\s*S\\d+\\s*E\\d+\\s*$", RegexOption.IGNORE_CASE), "").trim()
        return title.ifEmpty { rawTitle.trim() }
    }

    // ── Adapter interno de episódios ─────────────────────────────────────────

    private inner class EpisodeAdapter(
        private val onPlay: (Episode) -> Unit
    ) : ListAdapter<Episode, EpisodeAdapter.VH>(
        object : DiffUtil.ItemCallback<Episode>() {
            override fun areItemsTheSame(a: Episode, b: Episode) = a.id == b.id
            override fun areContentsTheSame(a: Episode, b: Episode) = a == b
        }
    ) {

        inner class VH(view: View) : RecyclerView.ViewHolder(view) {
            val number: TextView = view.findViewById(R.id.epNumber)
            val title: TextView = view.findViewById(R.id.epTitle)
            val duration: TextView = view.findViewById(R.id.epDuration)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = VH(
            LayoutInflater.from(parent.context).inflate(R.layout.item_episode, parent, false)
        )

        override fun onBindViewHolder(holder: VH, position: Int) {
            val ep = getItem(position)
            holder.number.text = ep.episode.toString().padStart(2, '0')
            holder.title.text = ep.title.ifEmpty { "Episódio ${ep.episode}" }
            if (ep.duration.isNotEmpty()) {
                holder.duration.text = ep.duration
                holder.duration.visibility = View.VISIBLE
            } else {
                holder.duration.visibility = View.GONE
            }
            holder.itemView.setOnClickListener { onPlay(ep) }
        }
    }

    private fun updateFavIcon(vod: VodItem, profileId: String) {
        val isFav = app.favoritesManager.isFavorite(profileId, vod.id)
        binding.btnFavorite.setImageResource(
            if (isFav) android.R.drawable.btn_star_big_on
            else android.R.drawable.btn_star_big_off
        )
    }

    companion object {
        const val EXTRA_VOD = "extra_vod"
    }
}
