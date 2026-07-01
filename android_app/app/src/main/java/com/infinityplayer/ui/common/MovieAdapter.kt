package com.infinityplayer.ui.common

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.infinityplayer.R
import com.infinityplayer.data.model.VodItem

/** Adapter de grade de filmes/séries — espelho do MovieCard do Kivy */
class MovieAdapter(
    private val onClick: (VodItem) -> Unit
) : ListAdapter<VodItem, MovieAdapter.VH>(DIFF) {

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val poster: ImageView = view.findViewById(R.id.moviePoster)
        val title: TextView = view.findViewById(R.id.movieTitle)
        val meta: TextView = view.findViewById(R.id.movieMeta)
        val rating: TextView = view.findViewById(R.id.movieRating)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = VH(
        LayoutInflater.from(parent.context).inflate(R.layout.item_movie, parent, false)
    )

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)
        holder.title.text = item.name
        holder.meta.text = buildString {
            if (item.year.isNotEmpty()) append(item.year)
            if (item.genre.isNotEmpty()) {
                if (isNotEmpty()) append(" · ")
                append(item.genre)
            }
        }

        if (item.rating.isNotEmpty() && item.rating != "0") {
            holder.rating.text = "★ ${item.rating}"
            holder.rating.visibility = View.VISIBLE
        } else {
            holder.rating.visibility = View.GONE
        }

        Glide.with(holder.itemView)
            .load(item.poster.ifEmpty { null })
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .override(180, 270)    // proporção poster: limita resolução ao card
            .placeholder(R.drawable.bg_card)
            .error(R.drawable.bg_card)
            .centerCrop()
            .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(150))
            .into(holder.poster)

        holder.itemView.setOnClickListener { onClick(item) }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<VodItem>() {
            override fun areItemsTheSame(a: VodItem, b: VodItem) = a.id == b.id
            override fun areContentsTheSame(a: VodItem, b: VodItem) = a == b
        }
    }
}
